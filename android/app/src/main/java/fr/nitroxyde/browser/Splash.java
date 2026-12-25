package fr.nitroxyde.browser;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Camera;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ComposeShader;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * Écran de démarrage (le même que sur PC) : le logo tourne en 3D pendant que l'appli se prépare.
 * Si la connexion est lente ou absente, il s'arrête, se balance, des ondes « recherche du réseau » apparaissent,
 * l'appli réessaie toute seule et propose « Ouvrir quand même ».
 */
@SuppressLint("ViewConstructor")
final class Splash extends FrameLayout {
    static final int BG = 0xFF07080B, AC = 0xFFA9C8FF, WARN = 0xFFFFB45C, OK = 0xFF6EE7A8;
    private static final long MIN_MS = 1400, SLOW_MS = 1500, SLOW_SHOW_MS = 2600, MAX_SLOW_MS = 12000, MAX_OFF_MS = 30000, MAX_LOAD_MS = 7000;
    private static final int RETRY_S = 4;
    private static final String[] TIPS = {
        "Le bloqueur de pubs et de traceurs est actif dès le premier onglet.",
        "Glisse la barre d'adresse sur le côté pour passer d'un onglet à l'autre.",
        "Tire une page vers le bas pour l'actualiser.",
        "Les thèmes TRON, Matrix et Outrun ont chacun leur fond animé et leur musique.",
        "La barre d'adresse peut aller en haut ou en bas : menu ⋮ ou Réglages.",
        "Nitroxyde existe aussi sur ordinateur : nitroxyde.fr",
    };

    private final MainActivity a;
    private final Coin coin;
    private final Bars bars;
    private final TextView label, detail, go;
    private final Paint bgPaint = new Paint();
    private boolean done;
    private String net0 = "probing";
    private long t0, slowSince, offSince, holdUntil;
    private int tipI = new Random().nextInt(TIPS.length), countdown;
    private boolean detailLocked;
    private Runnable onDone;
    private ConnectivityManager.NetworkCallback netCb;
    private boolean probing;

    Splash(MainActivity a) { this(a, false); }

    /** offline : ouvert parce qu'il n'y a pas de réseau → directement l'animation « recherche du réseau » */
    Splash(MainActivity a, boolean offline) {
        super(a);
        this.a = a;
        setWillNotDraw(false);
        setClickable(true);   // les touchers ne traversent pas vers la page
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        coin = new Coin(a);
        col.addView(coin, new LinearLayout.LayoutParams(-1, a.dp(230)));

        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER);
        bars = new Bars(a);
        bars.setVisibility(GONE);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(a.dp(18), a.dp(15));
        bp.rightMargin = a.dp(9);
        row.addView(bars, bp);
        label = new TextView(a);
        label.setTextColor(0xFFEEF2F7);
        label.setTextSize(16);
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        label.setText("Démarrage");
        row.addView(label);
        col.addView(row, new LinearLayout.LayoutParams(-1, -2) {{ topMargin = a.dp(6); }});

        detail = new TextView(a);
        detail.setTextColor(0xFF7B828C);
        detail.setTextSize(13);
        detail.setGravity(Gravity.CENTER);
        detail.setLineSpacing(0, 1.15f);
        detail.setMinLines(2);
        detail.setText(TIPS[tipI++ % TIPS.length]);
        col.addView(detail, new LinearLayout.LayoutParams(-1, -2) {{ topMargin = a.dp(8); leftMargin = a.dp(36); rightMargin = a.dp(36); }});

        go = new TextView(a);
        go.setText("Ouvrir quand même");
        go.setTextColor(0xFFEEF2F7);
        go.setTextSize(14);
        go.setGravity(Gravity.CENTER);
        go.setPadding(a.dp(22), 0, a.dp(22), 0);
        GradientDrawable gb = new GradientDrawable();
        gb.setColor(0x14FFFFFF); gb.setStroke(a.dp(1), 0x30FFFFFF); gb.setCornerRadius(a.dp(24));
        go.setBackground(gb);
        go.setVisibility(INVISIBLE);
        go.setOnClickListener(v -> { a.buzz(v); finish(); });
        col.addView(go, new LinearLayout.LayoutParams(-2, a.dp(44)) {{ topMargin = a.dp(18); }});
        addView(col, new LayoutParams(-1, -2, Gravity.CENTER));

        TextView ver = new TextView(a);
        ver.setText("Nitroxyde " + Updater.installed(a));
        ver.setTextColor(0x40FFFFFF);
        ver.setTextSize(11);
        addView(ver, new LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL) {{ bottomMargin = a.dp(22); }});
        if (offline) {
            coin.startNet();
            net0 = "off";
            offSince = SystemClock.uptimeMillis();
            label.setText("Pas de connexion internet");
            detail.setText("Vérifie ton Wi-Fi ou tes données mobiles.");
            detailLocked = true;
            bars.setVisibility(VISIBLE);
            go.setVisibility(VISIBLE);
        }
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        bgPaint.setShader(new RadialGradient(w / 2f, h * .40f, Math.max(w, h) * .75f, new int[] { 0xFF121B2F, 0xFF0A0C12, BG }, new float[] { 0, .46f, 1 }, Shader.TileMode.CLAMP));
    }

    @Override protected void onDraw(Canvas c) { c.drawPaint(bgPaint); }

    // ================= Déroulement : prêt + connexion suffisante, puis fondu =================
    void start(Runnable onDone) {
        this.onDone = onDone;
        t0 = SystemClock.uptimeMillis();
        postDelayed(this::tick, 200);
        postDelayed(this::nextTip, 3600);
        postDelayed(() -> { if ("probing".equals(net0)) { net0 = "slow"; slowSince = SystemClock.uptimeMillis(); set("slow", "Connexion lente", "Le réseau met du temps à répondre…", 0); } }, 1200);
        if ("off".equals(net0)) t0 -= MIN_MS;   // ouvert hors ligne : dès que le réseau revient, on ouvre (après le bref « Connexion rétablie »)
        probeAsync();
        watchNet();
    }

    /** Le système signale le retour du réseau : on revérifie tout de suite au lieu d'attendre la prochaine tentative */
    private void watchNet() {
        try {
            ConnectivityManager cm = (ConnectivityManager) a.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return;
            netCb = new ConnectivityManager.NetworkCallback() {
                @Override public void onAvailable(Network n) { postDelayed(() -> { if (!done && !"ok".equals(net0)) probeAsync(); }, 600); }
            };
            cm.registerDefaultNetworkCallback(netCb);
        } catch (Exception e) { netCb = null; }
    }

    boolean isDone() { return done; }

    /** Bouton retour pendant l'écran : ouvre quand même si la connexion pose problème */
    boolean back() { if (!"ok".equals(net0) && !"probing".equals(net0)) finish(); return true; }

    private void tick() {
        if (done) return;
        long now = SystemClock.uptimeMillis();
        boolean ready = a.pageReady();
        if (now >= holdUntil) {
            if (now - t0 > MAX_LOAD_MS && ("ok".equals(net0) || "probing".equals(net0))) { finish(); return; }
            if ("ok".equals(net0) && ready && now - t0 >= MIN_MS) { finish(); return; }
            if ("slow".equals(net0) && now - slowSince > SLOW_SHOW_MS && (ready || now - slowSince > MAX_SLOW_MS)) { finish(); return; }
            if ("off".equals(net0) && now - offSince > MAX_OFF_MS) { finish(); return; }
        }
        postDelayed(this::tick, 200);
    }

    private void probeAsync() {
        if (probing) return;   // une seule vÃ©rification Ã  la fois
        probing = true;
        Thread th = new Thread(() -> {
            String r = probe();
            post(() -> { probing = false; onProbe(r); });
        }, "nx-probe");
        th.setDaemon(true);
        th.start();
    }

    /** "ok", "slow" (réponse lente ou délai dépassé) ou "off" (aucun réseau) */
    @SuppressWarnings("deprecation")
    private String probe() {
        ConnectivityManager cm = (ConnectivityManager) a.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm != null && cm.getActiveNetwork() == null) return "off";
        long s = SystemClock.elapsedRealtime();
        HttpURLConnection h = null;
        try {
            h = (HttpURLConnection) new URL(Updater.URL_VERSION + "?ping=" + s).openConnection();
            h.setRequestMethod("HEAD");
            h.setConnectTimeout(4000); h.setReadTimeout(4000);
            h.setUseCaches(false);
            h.getResponseCode();
            return SystemClock.elapsedRealtime() - s > SLOW_MS ? "slow" : "ok";
        } catch (SocketTimeoutException e) { return "slow"; }
        catch (Exception e) { return "off"; }
        finally { if (h != null) h.disconnect(); }
    }

    private void onProbe(String r) {
        if (done) return;
        long now = SystemClock.uptimeMillis();
        if (r.equals("ok")) {
            String was = net0; net0 = "ok";
            if (was.equals("off")) { set("ok", "Connexion rétablie", "C'est reparti !", 0); holdUntil = now + 1100; }
            else if (was.equals("slow")) set("load", "Démarrage", null, 0);   // fausse alerte : réponse juste un peu tardive
        } else if (r.equals("slow")) {
            if (!net0.equals("slow")) { net0 = "slow"; slowSince = now; }
            set("slow", "Connexion lente", "Tes onglets chargent, encore un instant…", 0);
        } else {
            if (!net0.equals("off")) { net0 = "off"; offSince = now; }
            set("off", "Pas de connexion internet", "Vérifie ton Wi-Fi ou tes données mobiles.", RETRY_S);
            postDelayed(() -> { if (!done) probeAsync(); }, RETRY_S * 1000L + 300);
        }
    }

    private void set(String mode, String status, String det, int retryIn) {
        if (status != null) label.setText(status);
        countdown++;
        boolean net = mode.equals("slow") || mode.equals("off");
        if (mode.equals("load")) { coin.want(false, false); bars.setVisibility(GONE); go.setVisibility(INVISIBLE); detailLocked = false; if (det != null) detail.setText(det); return; }
        if (mode.equals("ok")) { coin.want(coin.wantNet, true); bars.ok = true; detailLocked = true; detail.setText(det); go.setVisibility(INVISIBLE); return; }
        coin.want(net, false);
        bars.ok = false;
        bars.setVisibility(VISIBLE);
        go.setVisibility(VISIBLE);
        detailLocked = true;
        if (retryIn > 0) {
            final int my = countdown;
            final int[] n = { retryIn };
            Runnable r = new Runnable() {
                @Override public void run() {
                    if (my != countdown || done) return;
                    detail.setText(n[0] > 0 ? det + "\nNouvelle tentative dans " + n[0] + " s." : det + "\nNouvelle tentative…");
                    if (n[0]-- > 0) postDelayed(this, 1000);
                }
            };
            r.run();
        } else if (det != null) detail.setText(det);
    }

    private void nextTip() {
        if (done) return;
        if (!detailLocked) detail.animate().alpha(0).setDuration(300).withEndAction(() -> {
            if (!detailLocked) detail.setText(TIPS[tipI++ % TIPS.length]);
            detail.animate().alpha(1).setDuration(300).start();
        }).start();
        postDelayed(this::nextTip, 3600);
    }

    void finish() {
        if (done) return;
        done = true;
        if (netCb != null) {
            try { ((ConnectivityManager) a.getSystemService(Context.CONNECTIVITY_SERVICE)).unregisterNetworkCallback(netCb); } catch (Exception ignored) {}
            netCb = null;
        }
        animate().alpha(0).scaleX(1.04f).scaleY(1.04f).setDuration(280).withEndAction(() -> {
            if (getParent() != null) ((FrameLayout) getParent()).removeView(this);
            coin.stop();
        }).start();
        if (onDone != null) onDone.run();
    }

    // ================= Le logo en 3D, sa comète en orbite, les ondes réseau =================
    static final class Coin extends View {
        // images clés : instant (0-1), angle, décalage vertical (dp, vers le bas), échelle, courbe (cubic-bezier) vers la clé suivante
        private static final float[][] SPIN = {
            { 0f, 0, 0, 1, .45f, 0, .55f, 1 }, { .10f, -16, 3, .96f, .3f, .05f, .25f, 1 }, { .52f, 374, -13, 1.05f, .4f, 0, .45f, 1 },
            { .64f, 356, 1, .985f, 0, 0, .58f, 1 }, { .74f, 360, 0, 1, 0, 0, 1, 1 }, { 1f, 360, 0, 1, 0, 0, 1, 1 } };
        private static final float[][] SWAY = {
            { 0f, 0, 0, 1, .42f, 0, .58f, 1 }, { .25f, 13, -5, 1, .42f, 0, .58f, 1 }, { .75f, -13, 4, 1, .42f, 0, .58f, 1 }, { 1f, 0, 0, 1, 0, 0, 1, 1 } };
        private static final long SPIN_MS = 2400, SWAY_MS = 3400, PING_MS = 2700, ORBIT_MS = 1900;
        private static final int LAYERS = 11;

        private final float d;
        private Bitmap logo;
        private BitmapShader logoShader;
        private final Paint face = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        private final Paint[] edge = new Paint[LAYERS];
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), halo = new Paint(Paint.ANTI_ALIAS_FLAG), shade = new Paint(Paint.ANTI_ALIAS_FLAG), sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
        private RadialGradient haloBlue, haloWarm, haloOk;
        private final Camera cam = new Camera();
        private final Matrix m = new Matrix();
        private final Path path = new Path();
        private final float[] pose = new float[3], pt = new float[3];
        private final List<float[]> sparks = new ArrayList<>();
        private final Random rnd = new Random();
        private boolean net, ok, running = true;
        volatile boolean wantNet;
        private long modeStart = SystemClock.uptimeMillis(), last = modeStart;

        Coin(Context c) {
            super(c);
            d = c.getResources().getDisplayMetrics().density;
            try (InputStream in = c.getAssets().open("shared/logo.png")) { logo = BitmapFactory.decodeStream(in); } catch (Exception ignored) { }
            if (logo != null) logoShader = new BitmapShader(logo, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            for (int k = 0; k < LAYERS; k++) {   // tranche : du bleu nuit (derrière) au bleu clair (devant)
                float f = k / (float) (LAYERS - 1);
                edge[k] = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
                edge[k].setColorFilter(new PorterDuffColorFilter(Color.rgb(Math.round(28 + f * 120), Math.round(38 + f * 140), Math.round(70 + f * 170)), PorterDuff.Mode.SRC_IN));
            }
            cam.setLocation(0, 0, -760 * d / 72f);
            shade.setShader(new RadialGradient(0, 0, 1, new int[] { 0xC8000000, 0x00000000 }, null, Shader.TileMode.CLAMP));
        }

        void want(boolean n, boolean good) { wantNet = n; ok = good; }
        void startNet() { wantNet = true; net = true; modeStart = SystemClock.uptimeMillis(); }
        void stop() { running = false; }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            float r = Math.min(w * .5f, 230 * d);
            haloBlue = new RadialGradient(0, 0, r, new int[] { 0x3AA9C8FF, 0x10A9C8FF, 0 }, new float[] { 0, .55f, 1 }, Shader.TileMode.CLAMP);
            haloWarm = new RadialGradient(0, 0, r, new int[] { 0x26FFB45C, 0x08FFB45C, 0 }, new float[] { 0, .55f, 1 }, Shader.TileMode.CLAMP);
            haloOk = new RadialGradient(0, 0, r, new int[] { 0x336EE7A8, 0x086EE7A8, 0 }, new float[] { 0, .55f, 1 }, Shader.TileMode.CLAMP);
        }

        @Override protected void onDraw(Canvas c) {
            if (logo == null) return;
            long now = SystemClock.uptimeMillis();
            float dt = Math.min(64, now - last); last = now;
            // changement d'animation quand le logo est au repos, de face (aucun à-coup)
            float ph;
            if (!net) { ph = ((now - modeStart) % SPIN_MS) / (float) SPIN_MS; if (wantNet && (ph > .76f || ph < .01f)) { net = true; modeStart = now; ph = 0; } }
            else { ph = ((now - modeStart) % SWAY_MS) / (float) SWAY_MS; if (!wantNet && (ph < .04f || ph > .96f)) { net = false; modeStart = now; ph = 0; } }
            evaluate(net ? SWAY : SPIN, ph, pose);
            float theta = pose[0], lift = pose[1] * d, sc = pose[2];

            float W = getWidth(), H = getHeight(), cx = W / 2f, cy = H * .5f;
            float lw = Math.min(W * .64f, 250 * d), lh = lw * logo.getHeight() / logo.getWidth();
            float rx = lw * .68f, ry = rx * .25f;

            // halo (pulse à l'arrivée du tour)
            float pulse = net ? 1 : ph < .52f ? 0 : ph < .66f ? (ph - .52f) / .14f : Math.max(0, 1 - (ph - .66f) / .34f);
            halo.setShader(ok ? haloOk : net ? haloWarm : haloBlue);
            halo.setAlpha(Math.round(255 * (.75f + .25f * pulse)));
            c.save(); c.translate(cx, cy); c.scale(1 + .08f * pulse, (210f / 330f) * (1 + .08f * pulse)); c.drawCircle(0, 0, Math.min(W * .5f, 230 * d), halo); c.restore();

            // ondes « recherche du réseau »
            if (net) {
                for (int k = 0; k < 3; k++) {
                    float q = (((now - modeStart) / (float) PING_MS) + k / 3f) % 1f;
                    float s = .38f + .94f * bez(.2f, .6f, .35f, 1, q), al = q < .18f ? q / .18f * .85f : .85f * (1 - (q - .18f) / .82f);
                    float ew = lw * (300f / 236f) * s, eh = lw * (84f / 236f) * s;
                    int col = ok ? OK : WARN;
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(5 * d); p.setColor(col); p.setAlpha(Math.round(al * 60));
                    c.drawOval(cx - ew / 2, cy - eh / 2, cx + ew / 2, cy + eh / 2, p);
                    p.setStrokeWidth(1.5f * d); p.setAlpha(Math.round(al * 255));
                    c.drawOval(cx - ew / 2, cy - eh / 2, cx + ew / 2, cy + eh / 2, p);
                }
                p.setStyle(Paint.Style.FILL);
            }

            if (!net) orbit(c, now, cx, cy, rx, ry, false, dt);

            // ombre au sol : s'amincit quand le logo est de profil, s'estompe quand il monte
            float cos = (float) Math.cos(Math.toRadians(theta)), up = Math.max(0, -lift / d);
            float sw = lw * .42f * Math.max(.2f, Math.abs(cos)) * (1 - up * .012f);
            shade.setAlpha(Math.round(255 * Math.max(.25f, .78f - up * .03f)));
            c.save(); c.translate(cx, cy + lh / 2 + 22 * d); c.scale(sw, 10 * d); c.drawCircle(0, 0, 1, shade); c.restore();

            // pièce : tranche puis face visible, dans l'ordre de profondeur
            int faceAlpha = net ? 158 : 255;
            face.setAlpha(faceAlpha);
            float y = cy + lift;
            if (cos >= 0) {
                for (int k = 0; k < LAYERS; k++) layer(c, theta, -5.5f + k * 11f / (LAYERS - 1), false, edge[k], cx, y, sc, lw, lh, faceAlpha);
                layer(c, theta, 6, false, face, cx, y, sc, lw, lh, faceAlpha);
                if (!net && ph > .60f && ph < .86f) shine(c, theta, cx, y, sc, lw, lh, (ph - .60f) / .24f);
            } else {
                for (int k = LAYERS - 1; k >= 0; k--) layer(c, theta, -5.5f + k * 11f / (LAYERS - 1), false, edge[k], cx, y, sc, lw, lh, faceAlpha);
                layer(c, theta, -6, true, face, cx, y, sc, lw, lh, faceAlpha);
            }

            if (!net) orbit(c, now, cx, cy, rx, ry, true, dt);
            if (running) postInvalidateOnAnimation();
        }

        /** Une couche du logo à la profondeur z (dp, positif = vers l'écran) ; face arrière retournée pour se lire à l'endroit */
        private void layer(Canvas c, float theta, float z, boolean backFace, Paint paint, float cx, float cy, float sc, float lw, float lh, int alpha) {
            matrix(theta, z, backFace, cx, cy, sc, lw, lh);
            paint.setAlpha(alpha);
            c.drawBitmap(logo, m, paint);
        }

        private void matrix(float theta, float z, boolean backFace, float cx, float cy, float sc, float lw, float lh) {
            cam.save();
            cam.rotateY(theta);
            cam.translate(0, 0, -z * d);
            if (backFace) cam.rotateY(180);
            cam.getMatrix(m);
            cam.restore();
            m.preTranslate(-lw / 2, -lh / 2);
            m.preScale(lw / logo.getWidth(), lh / logo.getHeight());
            m.postScale(sc, sc);
            m.postTranslate(cx, cy);
        }

        /** Reflet qui balaie la face avant, à la forme du logo */
        private void shine(Canvas c, float theta, float cx, float cy, float sc, float lw, float lh, float t) {
            float e = bez(.4f, 0, .2f, 1, t), bw = logo.getWidth(), x = -bw * .35f + e * bw * 1.7f, band = bw * .16f;
            LinearGradient g = new LinearGradient(x - band, 0, x + band, logo.getHeight() * .35f, new int[] { 0x00FFFFFF, 0xD0FFFFFF, 0x00FFFFFF }, null, Shader.TileMode.CLAMP);
            sheen.setShader(new ComposeShader(logoShader, g, PorterDuff.Mode.SRC_IN));
            matrix(theta, 6.4f, false, cx, cy, sc, lw, lh);
            c.save(); c.concat(m); c.drawRect(0, 0, bw, logo.getHeight(), sheen); c.restore();
        }

        /** Comète en orbite : moitié arrière (sous le logo) ou moitié avant (par-dessus) */
        private void orbit(Canvas c, long now, float cx, float cy, float rx, float ry, boolean front, float dt) {
            float tilt = (float) Math.toRadians(-7), ct = (float) Math.cos(tilt), st = (float) Math.sin(tilt);
            path.reset();
            for (int i = 0; i <= 48; i++) {
                double an = (front ? 0 : Math.PI) + i / 48.0 * Math.PI;
                float x = (float) (rx * Math.cos(an)), yy = (float) (ry * Math.sin(an));
                if (i == 0) path.moveTo(cx + x * ct - yy * st, cy + x * st + yy * ct); else path.lineTo(cx + x * ct - yy * st, cy + x * st + yy * ct);
            }
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(d); p.setColor(AC); p.setAlpha(front ? 26 : 13);
            c.drawPath(path, p);
            p.setStyle(Paint.Style.FILL);
            double a0 = now / (double) ORBIT_MS * Math.PI * 2;
            int TR = 34;
            for (int i = TR; i >= 0; i--) {
                double an = a0 - i * .045;
                boolean isFront = Math.sin(an) > 0;
                if (isFront != front) continue;
                float depth = (float) ((Math.sin(an) + 1) / 2), life = 1 - i / (float) TR;
                float x = (float) (rx * Math.cos(an)), yy = (float) (ry * Math.sin(an)), px = cx + x * ct - yy * st, py = cy + x * st + yy * ct;
                float size = (.5f + depth * .9f) * (.4f + life * 2.1f) * d * .9f;
                if (i == 0) {
                    p.setColor(AC); p.setAlpha(Math.round(40 + depth * 40)); c.drawCircle(px, py, size * 4.5f, p);
                    p.setAlpha(Math.round(90 + depth * 60)); c.drawCircle(px, py, size * 2.2f, p);
                    p.setColor(Color.WHITE); p.setAlpha(255); c.drawCircle(px, py, size, p);
                    if (rnd.nextFloat() < .45f) sparks.add(new float[] { px, py, (rnd.nextFloat() - .5f) * .03f * d, (rnd.nextFloat() - .3f) * .03f * d, 1, front ? 1 : 0, depth });
                } else {
                    p.setColor(AC); p.setAlpha(Math.round(255 * life * life * (.35f + depth * .5f))); c.drawCircle(px, py, size, p);
                }
            }
            for (Iterator<float[]> it = sparks.iterator(); it.hasNext(); ) {
                float[] s = it.next();
                if ((s[5] == 1) != front) continue;
                s[4] -= dt / 700f;
                if (s[4] <= 0) { it.remove(); continue; }
                s[0] += s[2] * dt; s[1] += s[3] * dt;
                p.setColor(0xFFD6E5FF); p.setAlpha(Math.round(255 * s[4] * (.3f + s[6] * .5f)));
                c.drawCircle(s[0], s[1], (.4f + s[6] * .7f) * d, p);
            }
        }

        private static void evaluate(float[][] k, float ph, float[] out) {
            for (int i = 0; i < k.length - 1; i++) {
                if (ph <= k[i + 1][0]) {
                    float span = k[i + 1][0] - k[i][0], t = span <= 0 ? 1 : (ph - k[i][0]) / span, e = bez(k[i][4], k[i][5], k[i][6], k[i][7], t);
                    for (int j = 0; j < 3; j++) out[j] = k[i][j + 1] + (k[i + 1][j + 1] - k[i][j + 1]) * e;
                    return;
                }
            }
            for (int j = 0; j < 3; j++) out[j] = k[k.length - 1][j + 1];
        }

        /** Courbe d'accélération CSS cubic-bezier(x1, y1, x2, y2) en x */
        static float bez(float x1, float y1, float x2, float y2, float x) {
            if (x <= 0) return 0;
            if (x >= 1) return 1;
            float lo = 0, hi = 1, t = x;
            for (int i = 0; i < 20; i++) {
                float u = 1 - t, bx = 3 * u * u * t * x1 + 3 * u * t * t * x2 + t * t * t;
                if (Math.abs(bx - x) < 1e-4f) break;
                if (bx < x) lo = t; else hi = t;
                t = (lo + hi) / 2;
            }
            float u = 1 - t;
            return 3 * u * u * t * y1 + 3 * u * t * t * y2 + t * t * t;
        }
    }

    /** Petites barres de réseau qui s'allument tour à tour (recherche du signal) */
    static final class Bars extends View {
        boolean ok;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float d;
        Bars(Context c) { super(c); d = c.getResources().getDisplayMetrics().density; }
        @Override protected void onDraw(Canvas c) {
            float w = 3 * d, gap = 2 * d, H = getHeight();
            long now = SystemClock.uptimeMillis();
            for (int i = 0; i < 4; i++) {
                float h = H * (i + 1) / 4f, q = ((now - i * 200) % 1600) / 1600f;
                float al = q < .3f ? .22f + .78f * q / .3f : q < .6f ? 1 : .22f + .78f * (1 - (q - .6f) / .4f);
                p.setColor(ok ? OK : WARN);
                p.setAlpha(Math.round(255 * (ok ? 1 : Math.max(.22f, al))));
                float x = i * (w + gap);
                c.drawRoundRect(x, H - h, x + w, H, d, d, p);
            }
            if (getVisibility() == VISIBLE) postInvalidateOnAnimation();
        }
    }
}
