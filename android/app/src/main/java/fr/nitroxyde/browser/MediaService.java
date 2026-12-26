package fr.nitroxyde.browser;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.drawable.Icon;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

/**
 * Lecture d'une appli web en arrière-plan : notification de lecture (pochette, titre, boutons),
 * commandes de l'écran verrouillé et des écouteurs Bluetooth. Le service garde l'appli en vie pendant la lecture.
 */
public final class MediaService extends Service {
    static final String CH = "lecture";
    @SuppressLint("StaticFieldLeak")   // remis à null à l'arrêt du service et à la fermeture de l'appli web
    static WebAppActivity owner;   // appli dont on affiche la lecture
    private static MediaService self;
    private static String artUrl = "";
    private static Bitmap art;

    private MediaSession session;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable idleStop = () -> { if (owner == null || !owner.playing) stop(this); };

    /** L'appli signale un changement (lecture, pause, morceau) */
    static void update(WebAppActivity a) {
        owner = a;
        if (!a.mArt.equals(artUrl)) {   // nouvelle pochette : téléchargée à part
            artUrl = a.mArt; art = null;
            final String u = artUrl;
            if (!u.startsWith("http")) art = a.icon;
            else new Thread(() -> {
                Bitmap b = shrink(WebApps.fetchBitmap(u, null));
                new Handler(Looper.getMainLooper()).post(() -> { if (u.equals(artUrl)) { art = b; if (self != null) self.refresh(); } });
            }, "nx-art").start();
        }
        if (self != null) { self.refresh(); return; }
        if (!a.playing) return;
        try {
            Intent i = new Intent(a, MediaService.class);
            if (Build.VERSION.SDK_INT >= 26) a.startForegroundService(i); else a.startService(i);
        } catch (Exception ignored) { }   // démarrage refusé par le système (rare) : la lecture continue sans notification
    }

    static void stop(Context c) {
        owner = null;
        if (self != null) { self.stopForeground(true); self.stopSelf(); }
    }

    @Override public void onCreate() {
        super.onCreate();
        self = this;
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null && nm.getNotificationChannel(CH) == null) {
            NotificationChannel ch = new NotificationChannel(CH, "Lecture des applis web", NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
        session = new MediaSession(this, "nitroxyde-webapp");
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { send("play"); }
            @Override public void onPause() { send("pause"); }
            @Override public void onSkipToNext() { send("nexttrack"); }
            @Override public void onSkipToPrevious() { send("previoustrack"); }
            @Override public void onFastForward() { send("seekforward"); }
            @Override public void onRewind() { send("seekbackward"); }
            @Override public void onStop() { send("pause"); }
        });
        session.setActive(true);
    }

    private void send(String a) { if (owner != null) owner.control(a); }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String act = intent == null ? null : intent.getAction();
        if (act != null) send(act);
        refresh();
        return START_NOT_STICKY;
    }

    /** Notification et écran verrouillé à jour ; en pause depuis 10 min, le service s'arrête */
    void refresh() {
        WebAppActivity a = owner;
        if (a == null) { stopForeground(true); stopSelf(); return; }
        boolean p = a.playing;
        String title = a.mTitle.isEmpty() ? a.name : a.mTitle;
        String sub = a.mArtist.isEmpty() ? a.name : a.mArtist;
        Bitmap cover = art != null ? art : shrink(a.icon);

        MediaMetadata.Builder md = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, sub)
                .putString(MediaMetadata.METADATA_KEY_ALBUM, a.name);
        if (cover != null) md.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, cover);
        session.setMetadata(md.build());
        long acts = PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_STOP;
        if (a.canNext) acts |= PlaybackState.ACTION_SKIP_TO_NEXT;
        if (a.canPrev) acts |= PlaybackState.ACTION_SKIP_TO_PREVIOUS;
        session.setPlaybackState(new PlaybackState.Builder().setActions(acts)
                .setState(p ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED, PlaybackState.PLAYBACK_POSITION_UNKNOWN, p ? 1 : 0).build());

        Notification.Builder n = new Notification.Builder(this, CH)
                .setSmallIcon(R.drawable.ic_music)
                .setContentTitle(title)
                .setContentText(sub)
                .setSubText(a.name)
                .setLargeIcon(cover)
                .setOngoing(p)
                .setShowWhen(false)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setColor(a.theme)
                .setContentIntent(PendingIntent.getActivity(this, 1, WebApps.launchIntent(this, app(a)), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        int i = 0;
        int[] compact = new int[3];
        if (a.canPrev) { n.addAction(action(R.drawable.ic_prev, "Précédent", "previoustrack")); compact[i] = i; i++; }
        n.addAction(action(p ? R.drawable.ic_pause : R.drawable.ic_play, p ? "Pause" : "Lecture", p ? "pause" : "play")); compact[i] = i; i++;
        if (a.canNext) { n.addAction(action(R.drawable.ic_next, "Suivant", "nexttrack")); compact[i] = i; i++; }
        int[] cv = new int[i];
        System.arraycopy(compact, 0, cv, 0, i);
        n.setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(cv));

        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(7, n.build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            else startForeground(7, n.build());
        } catch (Exception e) { stopSelf(); return; }
        ui.removeCallbacks(idleStop);
        if (!p) ui.postDelayed(idleStop, 10 * 60 * 1000L);
    }

    static Bitmap shrink(Bitmap b) {
        if (b == null || Math.max(b.getWidth(), b.getHeight()) <= 384) return b;
        float k = 384f / Math.max(b.getWidth(), b.getHeight());
        return Bitmap.createScaledBitmap(b, Math.round(b.getWidth() * k), Math.round(b.getHeight() * k), true);
    }

    private static WebApps.App app(WebAppActivity a) {
        WebApps.App x = new WebApps.App();
        x.id = a.id; x.name = a.name; x.start = a.start;
        return x;
    }

    private Notification.Action action(int icon, String label, String act) {
        Intent i = new Intent(this, MediaService.class).setAction(act);
        PendingIntent pi = PendingIntent.getService(this, act.hashCode(), i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Action.Builder(Icon.createWithResource(this, icon), label, pi).build();
    }

    /** L'appli a été retirée des applis récentes : la lecture s'arrête */
    @Override public void onTaskRemoved(Intent root) {
        if (owner != null && root != null && root.getData() != null && owner.id.equals(root.getData().getHost())) { owner.control("pause"); stop(this); }
        super.onTaskRemoved(root);
    }

    @Override public void onDestroy() {
        ui.removeCallbacks(idleStop);
        if (session != null) session.release();
        self = null;
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
