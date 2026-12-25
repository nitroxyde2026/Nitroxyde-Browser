package fr.nitroxyde.browser;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;

import java.util.ArrayList;
import java.util.List;

/**
 * Musique de fond : les pistes livrées avec le navigateur (assets/music) et la musique propre à chaque thème spécial
 * (assets/themes/<thème>/), en boucle. Elle s'efface poliment : pause quand une vidéo ou une autre appli joue du son
 * (focus audio), et quand Nitroxyde passe en arrière-plan.
 */
final class Music implements AudioManager.OnAudioFocusChangeListener {
    interface Listener { void onMusicChanged(); }

    private final Context ctx;
    private final AudioManager am;
    private final List<String> tracks = new ArrayList<>();
    private MediaPlayer mp;
    private String current = "";
    private boolean wanted;     // l'utilisateur veut de la musique
    private boolean suspended;  // appli en arrière-plan
    private boolean lostFocus;         // une vidéo ou une autre appli joue
    private int index = 0;
    private float volume = 0.35f;
    private AudioFocusRequest focus;
    Listener listener;

    Music(Context c) {
        ctx = c;
        am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        try {
            String[] names = c.getAssets().list("music");
            if (names != null) for (String n : names) if (n.matches("(?i).+\\.(mp3|ogg|m4a)$")) tracks.add("music/" + n);
        } catch (Exception ignored) { }
        java.util.Collections.sort(tracks);
        for (int i = 0; i < tracks.size(); i++) if (tracks.get(i).contains("Seismic Souls")) index = i;   // piste par défaut, comme sur PC
        store = new Store(c);
        String saved = store.str("musicTrack", "");
        for (int i = 0; i < tracks.size(); i++) if (tracks.get(i).equals(saved)) index = i;   // dernière piste écoutée
        volume = store.num("musicVol", 35) / 100f;
    }
    private final Store store;

    // ---- Playlist et volume (page Réglages) ----
    List<String> trackNames() {
        List<String> out = new ArrayList<>();
        for (String t : tracks) { String n = t.substring(t.lastIndexOf('/') + 1); out.add(n.substring(0, n.lastIndexOf('.'))); }
        return out;
    }
    int trackIndex() { return isThemeTrack() ? -1 : Math.floorMod(index, Math.max(1, tracks.size())); }
    int volumePct() { return Math.round(volume * 100); }
    void setVolume(int pct) {
        volume = Math.max(0, Math.min(100, pct)) / 100f;
        store.put("musicVol", Math.round(volume * 100));
        if (mp != null) mp.setVolume(volume, volume);
    }
    void playTrack(int i) {
        if (isThemeTrack() || i < 0 || i >= tracks.size()) return;
        index = i;
        store.put("musicTrack", tracks.get(i));
        release();
        wanted = true; start(); notifyChange();
    }
    void prev() { if (!tracks.isEmpty()) playTrack(Math.floorMod(index - 1, tracks.size())); }

    /** Piste du thème spécial (premier fichier audio de assets/themes/<id>/), sinon chaîne vide */
    private String themeTrack(String theme) {
        try {
            String[] names = ctx.getAssets().list("themes/" + theme);
            if (names != null) { java.util.Arrays.sort(names); for (String n : names) if (n.matches("(?i).+\\.(mp3|ogg|m4a)$")) return "themes/" + theme + "/" + n; }
        } catch (Exception ignored) { }
        return "";
    }

    private String theme = "dark";
    void setTheme(String id) {
        theme = id;
        String want = target();
        if (!want.equals(current) && mp != null) { release(); if (wanted) start(); }
        notifyChange();
    }
    private String target() {
        String t = themeTrack(theme);
        if (!t.isEmpty()) return t;
        return tracks.isEmpty() ? "" : tracks.get(Math.floorMod(index, tracks.size()));
    }

    boolean isPlaying() { return mp != null && mp.isPlaying(); }
    boolean isThemeTrack() { return !themeTrack(theme).isEmpty(); }
    boolean hasTracks() { return !target().isEmpty(); }

    /** « Titre - Artiste.mp3 » → titre ; artiste() pour la suite */
    String title() { String n = name(); int i = n.lastIndexOf(" - "); return i > 0 ? n.substring(0, i) : n; }
    String artist() { String n = name(); int i = n.lastIndexOf(" - "); return i > 0 ? n.substring(i + 3) : ""; }
    private String name() {
        String t = target();
        if (t.isEmpty()) return "";
        String n = t.substring(t.lastIndexOf('/') + 1);
        int d = n.lastIndexOf('.');
        return d > 0 ? n.substring(0, d) : n;
    }

    boolean isWanted() { return wanted; }
    void toggle() { if (wanted && isPlaying()) pause(); else play(); }
    void play() { wanted = true; start(); notifyChange(); }
    void pause() { wanted = false; if (mp != null && mp.isPlaying()) mp.pause(); abandonFocus(); notifyChange(); }
    void next() {
        if (isThemeTrack() || tracks.isEmpty()) return;
        index = (index + 1) % tracks.size();
        store.put("musicTrack", tracks.get(index));
        release();
        wanted = true; start(); notifyChange();
    }

    /** Appli en arrière-plan / au premier plan */
    void suspend(boolean s) {
        suspended = s;
        if (s) { if (mp != null && mp.isPlaying()) mp.pause(); }
        else if (wanted) start();
    }

    private void start() {
        if (suspended || lostFocus) return;
        String t = target();
        if (t.isEmpty()) return;
        if (!requestFocus()) return;
        try {
            if (mp == null || !t.equals(current)) {
                release();
                mp = new MediaPlayer();
                mp.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
                try (AssetFileDescriptor fd = ctx.getAssets().openFd(t)) { mp.setDataSource(fd.getFileDescriptor(), fd.getStartOffset(), fd.getLength()); }
                mp.setLooping(true);
                mp.setVolume(volume, volume);
                mp.prepare();
                current = t;
            }
            mp.start();
        } catch (Exception e) { release(); }
    }

    private void release() {
        if (mp != null) { try { mp.release(); } catch (Exception ignored) { } mp = null; }
        current = "";
    }

    private boolean requestFocus() {
        if (focus == null) focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setOnAudioFocusChangeListener(this).build();
        return am.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
    }
    private void abandonFocus() { if (focus != null) am.abandonAudioFocusRequest(focus); }

    @Override public void onAudioFocusChange(int change) {
        if (change == AudioManager.AUDIOFOCUS_GAIN) { lostFocus = false; if (mp != null) mp.setVolume(volume, volume); if (wanted && !suspended) start(); }
        else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) { if (mp != null) mp.setVolume(volume * .3f, volume * .3f); }
        else { lostFocus = change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT; if (mp != null && mp.isPlaying()) mp.pause(); if (change == AudioManager.AUDIOFOCUS_LOSS) wanted = false; }
        notifyChange();
    }

    void destroy() { release(); abandonFocus(); }
    private void notifyChange() { if (listener != null) listener.onMusicChanged(); }
}
