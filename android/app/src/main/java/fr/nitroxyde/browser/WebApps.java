package fr.nitroxyde.browser;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.inputmethod.EditorInfo;
import android.webkit.CookieManager;
import android.webkit.WebView;
import android.widget.EditText;
import android.widget.LinearLayout;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Applis web : un site (YouTube Music, Discord…) installé sur l'écran d'accueil et ouvert en plein écran,
 * sans barre de navigateur, comme une appli. Lit le manifeste du site (nom, couleurs, icône) quand il en a un.
 */
final class WebApps {
    private WebApps() { }

    /** Une appli installée */
    static final class App {
        String id, name, start, theme = "", bg = "";
        JSONObject json() {
            try { return new JSONObject().put("id", id).put("name", name).put("start", start).put("theme", theme).put("bg", bg); } catch (Exception e) { return new JSONObject(); }
        }
        static App from(JSONObject o) {
            App a = new App();
            a.id = o.optString("id"); a.name = o.optString("name"); a.start = o.optString("start"); a.theme = o.optString("theme"); a.bg = o.optString("bg");
            return a;
        }
    }

    static App find(Context c, String id) {
        JSONArray a = new Store(c).list("webapps");
        for (int i = 0; i < a.length(); i++) { JSONObject o = a.optJSONObject(i); if (o != null && id.equals(o.optString("id"))) return App.from(o); }
        return null;
    }

    static void save(Context c, App app) {
        Store s = new Store(c);
        JSONArray a = s.list("webapps"), out = new JSONArray();
        for (int i = 0; i < a.length(); i++) { JSONObject o = a.optJSONObject(i); if (o != null && !app.id.equals(o.optString("id"))) out.put(o); }
        out.put(app.json());
        s.list("webapps", out);
    }

    static File iconFile(Context c, String id) { File d = new File(c.getFilesDir(), "webapps"); d.mkdirs(); return new File(d, id + ".png"); }

    static Bitmap icon(Context c, String id) {
        File f = iconFile(c, id);
        return f.exists() ? BitmapFactory.decodeFile(f.getPath()) : null;
    }

    // ================= Installation depuis le menu ⋮ =================
    private static final String PROBE_JS = "(function(){var m=document.querySelector('link[rel=\"manifest\"]');"
            + "var ic=[].map.call(document.querySelectorAll('link[rel~=\"icon\"],link[rel~=\"apple-touch-icon\"],link[rel=\"apple-touch-icon-precomposed\"]'),function(l){return {h:l.href,s:(l.sizes&&l.sizes.value)||'',r:l.rel}});"
            + "var tc=document.querySelector('meta[name=\"theme-color\"]');var an=document.querySelector('meta[name=\"application-name\"],meta[name=\"apple-mobile-web-app-title\"]');"
            + "return JSON.stringify({m:m?m.href:'',t:document.title||'',tc:tc?tc.content:'',an:an?an.content:'',ic:ic,u:location.href,bg:getComputedStyle(document.body||document.documentElement).backgroundColor});})()";

    /** Lit le site affiché puis propose l'installation (nom modifiable, aperçu de l'icône) */
    static void install(MainActivity a, WebView w, Bitmap favicon) {
        a.toast("Préparation de l'appli…");
        String ua = w.getSettings().getUserAgentString();
        w.evaluateJavascript(PROBE_JS, res -> {
            String json;
            try { Object v = new JSONTokener(res).nextValue(); json = v instanceof String ? (String) v : "{}"; } catch (Exception e) { json = "{}"; }
            final String page = json;
            new Thread(() -> {
                Draft d = discover(page, ua, favicon);
                a.runOnUiThread(() -> confirm(a, d));
            }, "nx-webapp").start();
        });
    }

    /** Ce qu'on a trouvé sur le site */
    static final class Draft { App app = new App(); Bitmap src; boolean maskable; }

    static Draft discover(String pageJson, String ua, Bitmap favicon) {
        Draft d = new Draft();
        JSONObject p;
        try { p = new JSONObject(pageJson); } catch (Exception e) { p = new JSONObject(); }
        String pageUrl = p.optString("u");
        d.app.start = pageUrl;
        d.app.name = !p.optString("an").isEmpty() ? p.optString("an") : p.optString("t");
        d.app.theme = p.optString("tc");
        d.app.bg = p.optString("bg");
        List<String[]> cands = new ArrayList<>();   // { adresse, taille, maskable ? "1" : "" }
        String mUrl = p.optString("m");
        if (!mUrl.isEmpty()) {
            try {
                JSONObject m = new JSONObject(fetchText(mUrl, ua));
                String nm = m.optString("short_name", "");
                if (nm.isEmpty() || nm.length() < 3) nm = m.optString("name", nm);
                if (!nm.isEmpty()) d.app.name = nm;
                String su = m.optString("start_url", "");
                if (!su.isEmpty()) {
                    String abs = new URL(new URL(mUrl), su).toString();
                    // l'adresse de départ doit rester sur le même site que la page
                    if (sameSite(Uri.parse(abs).getHost(), Uri.parse(pageUrl).getHost())) d.app.start = abs;
                }
                if (!m.optString("theme_color").isEmpty()) d.app.theme = m.optString("theme_color");
                if (!m.optString("background_color").isEmpty()) d.app.bg = m.optString("background_color");
                JSONArray icons = m.optJSONArray("icons");
                if (icons != null) for (int i = 0; i < icons.length(); i++) {
                    JSONObject o = icons.optJSONObject(i);
                    if (o == null || o.optString("src").isEmpty() || o.optString("type").contains("svg") || o.optString("src").toLowerCase(Locale.ROOT).endsWith(".svg")) continue;
                    String abs = new URL(new URL(mUrl), o.optString("src")).toString();
                    cands.add(new String[] { abs, String.valueOf(maxSize(o.optString("sizes"))), o.optString("purpose").contains("maskable") ? "1" : "" });
                }
            } catch (Exception ignored) { }
        }
        JSONArray ic = p.optJSONArray("ic");
        if (ic != null) for (int i = 0; i < ic.length(); i++) {
            JSONObject o = ic.optJSONObject(i);
            if (o == null || o.optString("h").isEmpty() || o.optString("h").toLowerCase(Locale.ROOT).contains(".svg")) continue;
            int s = maxSize(o.optString("s"));
            if (s == 0 && o.optString("r").contains("apple")) s = 180;
            cands.add(new String[] { o.optString("h"), String.valueOf(s), "" });
        }
        // la meilleure d'abord : adaptable (maskable) et grande, puis la plus proche de 512 px
        cands.sort((x, y) -> Float.compare(score(y), score(x)));
        for (String[] c : cands) {
            if (Integer.parseInt(c[1]) > 0 && Integer.parseInt(c[1]) < 48) continue;
            Bitmap b = fetchBitmap(c[0], ua);
            if (b != null && b.getWidth() >= 48) { d.src = b; d.maskable = !c[2].isEmpty(); break; }
        }
        d.app.start = startUrl(d.app.start);
        if (d.src == null && favicon != null && favicon.getWidth() >= 48) d.src = favicon;
        if (TextUtils.isEmpty(d.app.name)) d.app.name = Uri.parse(pageUrl).getHost();
        d.app.name = d.app.name.trim();
        if (d.app.name.length() > 30) d.app.name = d.app.name.substring(0, 30).trim();
        d.app.id = Integer.toHexString((Uri.parse(d.app.start).getHost() + Uri.parse(d.app.start).getPath()).hashCode());
        return d;
    }

    private static float score(String[] c) {
        int s = Integer.parseInt(c[1]);
        float v = s == 0 ? 100 : (s >= 192 ? 1000 - Math.abs(512 - s) * .5f : s);
        return v + (c[2].isEmpty() ? 0 : 600);
    }

    private static int maxSize(String sizes) {
        int best = 0;
        for (String s : sizes.toLowerCase(Locale.ROOT).split("\\s+")) {
            if (s.equals("any")) return 512;
            int x = s.indexOf('x');
            if (x > 0) try { best = Math.max(best, Integer.parseInt(s.substring(0, x))); } catch (Exception ignored) { }
        }
        return best;
    }

    /**
     * Adresse de départ sans paramètres de suivi (utm_…). Indispensable pour Spotify : son manifeste donne
     * « /?utm_source=pwa_install », adresse pour laquelle il sert toujours sa version ordinateur, même à un téléphone.
     */
    static String startUrl(String u) {
        String c = u == null ? null : Blocker.clean(u);
        return c == null ? u : c;
    }

    static boolean sameSite(String a, String b) {
        if (a == null || b == null) return false;
        return base(a).equals(base(b));
    }

    /** Domaine principal (exemple.com, ou exemple.co.uk) */
    static String base(String host) {
        String[] p = host.toLowerCase(Locale.ROOT).split("\\.");
        if (p.length <= 2) return host.toLowerCase(Locale.ROOT);
        String last2 = p[p.length - 2] + "." + p[p.length - 1];
        boolean cc = p[p.length - 1].length() == 2 && (p[p.length - 2].length() <= 3 && p[p.length - 2].matches("co|com|net|org|gov|ac|edu|gouv"));
        return cc ? p[p.length - 3] + "." + last2 : last2;
    }

    private static HttpURLConnection open(String u, String ua) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(u).openConnection();
        h.setConnectTimeout(6000); h.setReadTimeout(8000);
        h.setInstanceFollowRedirects(true);
        if (ua != null) h.setRequestProperty("User-Agent", ua);
        String ck = CookieManager.getInstance().getCookie(u);
        if (ck != null) h.setRequestProperty("Cookie", ck);
        return h;
    }

    static String fetchText(String u, String ua) throws Exception {
        HttpURLConnection h = open(u, ua);
        try (InputStream in = h.getInputStream()) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[8192]; int n;
            while ((n = in.read(b)) > 0 && o.size() < 512 * 1024) o.write(b, 0, n);
            return o.toString("UTF-8");
        } finally { h.disconnect(); }
    }

    static Bitmap fetchBitmap(String u, String ua) {
        HttpURLConnection h = null;
        try {
            h = open(u, ua);
            try (InputStream in = h.getInputStream()) { return BitmapFactory.decodeStream(in); }
        } catch (Exception e) { return null; }
        finally { if (h != null) h.disconnect(); }
    }

    /** Couleur CSS (#rgb, #rrggbb, rgb(…), rgba(…)) ; def si illisible ou transparente */
    static int color(String css, int def) {
        if (css == null) return def;
        String s = css.trim().toLowerCase(Locale.ROOT);
        try {
            if (s.startsWith("#")) {
                if (s.length() == 4) s = "#" + s.charAt(1) + s.charAt(1) + s.charAt(2) + s.charAt(2) + s.charAt(3) + s.charAt(3);
                if (s.length() == 9) s = "#" + s.substring(7) + s.substring(1, 7);   // #rrggbbaa (CSS) → #aarrggbb
                int c = Color.parseColor(s);
                return Color.alpha(c) < 200 ? def : c;
            }
            if (s.startsWith("rgb")) {
                String[] v = s.substring(s.indexOf('(') + 1, s.indexOf(')')).split("[,\\s/]+");
                float al = v.length > 3 ? Float.parseFloat(v[3]) : 1;
                if (al < .8f) return def;
                return Color.rgb(Math.round(Float.parseFloat(v[0])), Math.round(Float.parseFloat(v[1])), Math.round(Float.parseFloat(v[2])));
            }
            int c = Color.parseColor(s);   // noms simples : black, white…
            return Color.alpha(c) < 200 ? def : c;
        } catch (Exception e) { return def; }
    }

    static boolean light(int c) { return (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000 > 150; }

    // ================= Icône adaptative (le lanceur lui donne sa forme : rond, carré arrondi…) =================
    static Bitmap adaptive(Draft d) {
        int S = 432;   // 108 dp à 4×
        Bitmap out = Bitmap.createBitmap(S, S, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        Bitmap src = d.src;
        if (src == null) {   // pas d'icône : initiale sur la couleur du site
            int bg = color(d.app.theme, color(d.app.bg, 0xFF1B2333));
            c.drawColor(bg);
            p.setColor(light(bg) ? 0xFF111111 : Color.WHITE);
            p.setTextSize(S * .3f);
            p.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            p.setTextAlign(Paint.Align.CENTER);
            String l = d.app.name.isEmpty() ? "?" : d.app.name.substring(0, 1).toUpperCase(Locale.ROOT);
            Rect r = new Rect(); p.getTextBounds(l, 0, 1, r);
            c.drawText(l, S / 2f, S / 2f + r.height() / 2f, p);
            return out;
        }
        int corner = src.getPixel(1, 1), corner2 = src.getPixel(src.getWidth() - 2, src.getHeight() - 2);
        boolean opaque = Color.alpha(corner) > 230 && Color.alpha(corner2) > 230;
        float k;
        int bg;
        if (d.maskable) { k = 90f / 108; bg = Color.alpha(corner) > 200 ? corner | 0xFF000000 : color(d.app.bg, Color.WHITE); }   // zone sûre (80 %) = partie visible
        else if (opaque) { k = 78f / 108; bg = corner | 0xFF000000; }      // icône carrée pleine : elle remplit la forme
        else { k = 58f / 108; bg = color(d.app.bg, Color.WHITE); }  // logo détouré : posé sur la couleur du site
        c.drawColor(bg);
        float sz = S * k, o = (S - sz) / 2;
        c.drawBitmap(src, null, new RectF(o, o, o + sz, o + sz), p);
        return out;
    }

    /** Aperçu (forme ronde arrondie) pour le panneau d'installation */
    static Bitmap preview(Bitmap adaptive) {
        int S = adaptive.getWidth(), vis = Math.round(S * 72f / 108), o = (S - vis) / 2;
        Bitmap out = Bitmap.createBitmap(vis, vis, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Path clip = new Path(); clip.addRoundRect(new RectF(0, 0, vis, vis), vis * .3f, vis * .3f, Path.Direction.CW);
        c.clipPath(clip);
        c.drawBitmap(adaptive, new Rect(o, o, o + vis, o + vis), new RectF(0, 0, vis, vis), new Paint(Paint.FILTER_BITMAP_FLAG));
        return out;
    }

    static void confirm(MainActivity a, Draft d) {
        if (a.isFinishing()) return;
        Bitmap ad = adaptive(d);
        Sheet s = new Sheet(a).header(preview(ad), "Installer l'appli", Uri.parse(d.app.start).getHost());
        s.text("Elle s'ouvrira depuis ton écran d'accueil en plein écran, sans barre d'adresse, comme une vraie appli. Ta connexion au site est conservée et la musique continue écran éteint.");
        EditText name = new EditText(a);
        name.setText(d.app.name);
        name.setSingleLine(true);
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        name.setImeOptions(EditorInfo.IME_ACTION_DONE);
        name.setTextColor(a.th.tx);
        name.setHintTextColor(a.th.dim);
        name.setHint("Nom de l'appli");
        name.setTextSize(16);
        name.setGravity(Gravity.CENTER_VERTICAL);
        name.setPadding(a.dp(16), 0, a.dp(16), 0);
        GradientDrawable nb = new GradientDrawable();
        nb.setCornerRadius(a.dp(14));
        nb.setColor(MainActivity.withAlpha(a.th.tx, 14));
        nb.setStroke(a.dp(1), MainActivity.withAlpha(a.th.ac, 90));
        name.setBackground(nb);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, a.dp(50));
        lp.setMargins(a.dp(20), 0, a.dp(20), a.dp(10));
        s.add(name, lp);
        s.row(R.drawable.ic_install, "Ajouter à l'écran d'accueil", null, () -> {
            String n = name.getText().toString().trim();
            if (!n.isEmpty()) d.app.name = n;
            pin(a, d, ad);
        });
        s.show();
    }

    static void pin(MainActivity a, Draft d, Bitmap adaptive) {
        try {
            Bitmap raw = d.src != null ? d.src : preview(adaptive);
            try (FileOutputStream f = new FileOutputStream(iconFile(a, d.app.id))) { raw.compress(Bitmap.CompressFormat.PNG, 100, f); }
            save(a, d.app);
            ShortcutManager sm = a.getSystemService(ShortcutManager.class);
            if (sm == null || !sm.isRequestPinShortcutSupported()) { a.toast("Ton écran d'accueil ne permet pas d'ajouter d'appli"); return; }
            ShortcutInfo info = new ShortcutInfo.Builder(a, "webapp-" + d.app.id)
                    .setShortLabel(d.app.name)
                    .setLongLabel(d.app.name)
                    .setIcon(Icon.createWithAdaptiveBitmap(adaptive))
                    .setIntent(launchIntent(a, d.app))
                    .build();
            boolean existing = false;
            for (ShortcutInfo x : sm.getPinnedShortcuts()) if (x.getId().equals(info.getId())) existing = true;
            if (existing) sm.updateShortcuts(java.util.Collections.singletonList(info));   // déjà installée : icône et nom mis à jour, et on la repose si elle a été retirée
            sm.requestPinShortcut(info, null);
        } catch (Exception e) { a.toast("Installation impossible"); }
    }

    static Intent launchIntent(Context c, App app) {
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("nxapp://" + app.id), c, WebAppActivity.class);
        i.putExtra("url", app.start).putExtra("name", app.name).putExtra("theme", app.theme).putExtra("bg", app.bg);
        return i;
    }
}
