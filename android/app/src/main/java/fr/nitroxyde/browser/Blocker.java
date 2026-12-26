package fr.nitroxyde.browser;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Uri;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;

import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Bloqueur : domaines de régies et de traceurs, éléments masqués et pubs vidéo YouTube. Mêmes listes que le navigateur PC, prises à la
 * source et renouvelées chaque jour (chaque semaine en données mobiles). La petite liste ci-dessous protège tant qu'elles ne sont pas là.
 */
final class Blocker {
    private static final Set<String> HOSTS = new HashSet<>(Arrays.asList(
            "doubleclick.net", "googlesyndication.com", "googleadservices.com", "googletagservices.com", "google-analytics.com", "adservice.google.com",
            "hotjar.com", "scorecardresearch.com", "taboola.com", "outbrain.com", "adnxs.com", "adsrvr.org", "criteo.com", "criteo.net",
            "amazon-adsystem.com", "pubmatic.com", "rubiconproject.com", "openx.net", "moatads.com", "quantserve.com", "clarity.ms",
            "mixpanel.com", "fullstory.com", "mouseflow.com", "crazyegg.com", "mc.yandex.ru", "adform.net", "casalemedia.com", "bidswitch.net",
            "smartadserver.com", "teads.tv", "ads-twitter.com", "analytics.tiktok.com", "ads.linkedin.com", "advertising.com", "2mdn.net",
            "serving-sys.com", "everesttech.net", "demdex.net", "krxd.net", "bluekai.com",
            "googletagmanager.com", "app-measurement.com", "applovin.com", "unityads.unity3d.com", "inmobi.com", "mopub.com", "adcolony.com",
            "vungle.com", "chartboost.com", "startappservice.com", "popads.net", "propellerads.com", "exoclick.com", "outbrainimg.com", "taboolasyndication.com"));

    static final String[] LISTS = {
     "https://easylist.to/easylist/easylist.txt", "https://easylist.to/easylist/easyprivacy.txt",
     "https://easylist-downloads.adblockplus.org/liste_fr.txt", "https://filters.adtidy.org/extension/ublock/filters/16.txt",
     "https://ublockorigin.github.io/uAssetsCDN/filters/filters.min.txt", "https://ublockorigin.github.io/uAssetsCDN/filters/privacy.min.txt",
     "https://ublockorigin.github.io/uAssetsCDN/filters/badware.min.txt", "https://ublockorigin.github.io/uAssetsCDN/filters/quick-fixes.min.txt",
     "https://ublockorigin.github.io/uAssetsCDN/filters/unbreak.min.txt",
     "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=hosts&showintro=0&mimetype=plaintext",
     "https://cdn.jsdelivr.net/gh/hagezi/dns-blocklists@latest/adblock/light.txt" };
    private static final long DAY = 86400000L;

    static int blocked = 0;
    static volatile boolean on = true;      // réglage « Bloquer pubs et traceurs »
    static volatile Set<String> off = Collections.emptySet();           // sites où l'utilisateur l'a coupé
    private static volatile Filters filters;
    private static boolean started;

    /** Page affichée par une WebView : ses requêtes arrivent sur d'autres fils, où l'on ne peut pas lire son adresse */
    static final class Page { volatile String host = ""; }

    // ---------------- Listes ----------------
    static void init(Context c, Store s) {
        on = s.bool("adblock", true);
 readOff(s);
 synchronized (Blocker.class) { if (started) return; started = true; }
        Context app = c.getApplicationContext();
        Thread th = new Thread(() -> {
            try (DataInputStream i = new DataInputStream(new BufferedInputStream(new FileInputStream(compiled(app)), 65536))) { filters = Filters.load(i); } catch (IOException ignored) { }
     refresh(app);
        }, "nx-filtres");
        th.setPriority(Thread.MIN_PRIORITY);
 th.start();
    }
    static void readOff(Store s) { off = new HashSet<>(Arrays.asList(s.str("adblockOff", "").split(" "))); }
    static int rules() { Filters f = filters; return f == null ? 0 : f.rules; }

    private static File dir(Context c) { File d = new File(c.getFilesDir(), "filtres"); d.mkdirs(); return d; }
    private static File compiled(Context c) { return new File(dir(c), "filtres.bin"); }

    /** Télécharge les listes si elles ont vieilli. Une liste indisponible garde sa copie précédente. */
    static synchronized void refresh(Context c) {
        File bin = compiled(c);
        ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
        long max = cm != null && cm.isActiveNetworkMetered() ? 7 * DAY : DAY, age = System.currentTimeMillis() - bin.lastModified();
        if (bin.exists() && age >= 0 && age < max) return;
 int ok = 0;
 for (int i = 0; i < LISTS.length; i++) if (download(LISTS[i], new File(dir(c), i + ".txt"))) ok++;
        if (ok < 6) return;   // hors ligne ou presque : nouvel essai à la prochaine ouverture
        try {
     Filters f = new Filters();
     for (int i = 0; i < LISTS.length; i++) {
  File x = new File(dir(c), i + ".txt");
         if (x.exists()) try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(x), "UTF-8"), 65536)) { f.read(r); }
     }
     f.finish();
     for (String h : new String[] { "exemple-nx.fr", "www.google.com", "www.youtube.com", "fr.wikipedia.org" }) if (f.blocks(h, "/", "autre-nx.fr")) return;   // liste du jour abîmée : on garde l'ancienne
     File tmp = new File(dir(c), "filtres.tmp");
     try (DataOutputStream o = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(tmp), 65536))) { f.save(o); }
     if (tmp.renameTo(bin)) filters = f;
        } catch (IOException ignored) { }
    }
    private static boolean download(String url, File out) {
        File tmp = new File(out.getPath() + ".tmp");
        HttpURLConnection h = null;
        try {
     h = (HttpURLConnection) new URL(url).openConnection();
     h.setConnectTimeout(15000); h.setReadTimeout(30000);
     if (h.getResponseCode() != 200) return false;
     long n = 0;
     try (InputStream i = h.getInputStream(); OutputStream o = new FileOutputStream(tmp)) { byte[] b = new byte[32768]; for (int r; (r = i.read(b)) > 0; n += r) o.write(b, 0, r); }
     return n > 1000 && tmp.renameTo(out);
        } catch (IOException e) { return false; } finally { if (h != null) h.disconnect(); }
    }

    // ---------------- Requêtes ----------------
    static boolean active(String page) {
        if (!on) return false;
        Set<String> o = off;
 if (page != null && !page.isEmpty()) for (String h : Filters.up(page)) if (o.contains(h)) return false;
        return true;
    }
    static String host(Uri u) { String h = u == null ? null : u.getHost(); return h == null ? "" : h.toLowerCase(java.util.Locale.ROOT); }

    static boolean ad(Uri u, String page) {
        String h = host(u);
        if (h.isEmpty()) return false;
        Filters f = filters;
        if (f != null) return f.blocks(h, u.getEncodedPath(), page);
        for (String x : Filters.up(h)) if (HOSTS.contains(x)) return true;
        return false;
    }

    /** Requête vers une régie connue : réponse vide, rien n'est téléchargé. */
    static WebResourceResponse check(Uri u, Page p) {
        String sc = u.getScheme();
        if (sc == null || !sc.startsWith("http") || !active(p.host) || !ad(u, p.host)) return null;
        blocked++;
 return empty();
    }
    static WebResourceResponse empty() { return new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(new byte[0])); }

    // ---------------- Pages : éléments masqués et pubs vidéo ----------------
    static void attach(WebView w, Page p) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return;
        w.addJavascriptInterface(new Object() {
     @JavascriptInterface public String site(String host) {
         Filters f = filters;
  if (f == null || host == null || host.isEmpty() || !active(p.host) || !active(host)) return "";
         return f.siteCss(host);
            }
     @JavascriptInterface public String page(String host, String tokens) {
         Filters f = filters;
         if (f == null || host == null || host.isEmpty() || tokens == null || tokens.length() > 400000 || !active(p.host) || !active(host)) return "";
         return f.genericCss(host, tokens);
     }
            @JavascriptInterface public boolean video(String host) { return active(p.host) && active(host); }
 }, "__nxAds");
        try {
     WebViewCompat.addDocumentStartJavaScript(w, YT_JS, new HashSet<>(Arrays.asList("https://youtube.com", "https://*.youtube.com", "https://*.youtube-nocookie.com")));
     WebViewCompat.addDocumentStartJavaScript(w, HIDE_JS, Collections.singleton("*"));
 } catch (Exception ignored) { }
    }

    /** YouTube : les annonces sont retirées des données du lecteur avant qu'il ne les lise */
    static final String YT_JS = "(function(){var A=window.__nxAds;try{if(!A||!A.video(location.hostname))return}catch(e){return}"
     + "var K=['adPlacements','adSlots','playerAds','adBreakHeartbeatParams'];"
     + "function cut(o,n){try{if(o&&typeof o==='object'){if(Array.isArray(o)){if(!n&&o.length<60)o.forEach(function(x){cut(x,1)})}"
     + "else{K.forEach(function(k){if(k in o)delete o[k]});if(o.playerResponse)cut(o.playerResponse,1)}}}catch(e){}return o}"
     + "JSON.parse=new Proxy(JSON.parse,{apply:function(f,t,a){return cut(Reflect.apply(f,t,a))}});"
            + "Response.prototype.json=new Proxy(Response.prototype.json,{apply:function(f,t,a){return Reflect.apply(f,t,a).then(function(o){return cut(o)})}});"
     + "['ytInitialPlayerResponse','playerResponse'].forEach(function(k){var v;try{Object.defineProperty(window,k,{configurable:true,get:function(){return v},set:function(x){v=cut(x)}})}catch(e){}})"
     + "})();";

    /** Masquage : règles du site dès le début, puis règles générales selon les classes et identifiants réellement présents */
    static final String HIDE_JS = "(function(){var A=window.__nxAds,H=location.hostname;if(!A||!H||!/^http/.test(location.protocol))return;"
     + "function css(t){if(!t)return;var s=document.createElement('style');s.textContent=t;(document.head||document.documentElement).appendChild(s)}"
     + "var first;try{first=A.site(H)}catch(e){return}"
     + "if(first){if(document.documentElement)css(first);else new MutationObserver(function(m,o){if(document.documentElement){o.disconnect();css(first)}}).observe(document,{childList:true})}"
     + "var seen=new Set(),q=[],tm=0;"
     + "function one(e,out){var i=e.id;if(i&&typeof i==='string'&&!seen.has('#'+i)){seen.add('#'+i);out.push('#'+i)}var c=e.classList;if(c)for(var j=0;j<c.length;j++){var k='.'+c[j];if(!seen.has(k)){seen.add(k);out.push(k)}}}"
     + "function scan(l){var out=[];l.forEach(function(x){if(x.nodeType!==1)return;one(x,out);var n=x.querySelectorAll('[id],[class]');for(var i=0;i<n.length;i++)one(n[i],out)});if(out.length)try{css(A.page(H,out.join('\\n')))}catch(e){}}"
            + "function go(){scan([document.documentElement]);new MutationObserver(function(ms){for(var i=0;i<ms.length;i++){var a=ms[i].addedNodes;for(var j=0;j<a.length;j++)if(a[j].nodeType===1)q.push(a[j])}"
     + "if(q.length&&!tm)tm=setTimeout(function(){tm=0;var l=q;q=[];scan(l)},150)}).observe(document.documentElement,{childList:true,subtree:true})}"
     + "if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',go,{once:true});else go()})();";

    /** Liens nettoyés : paramètres de suivi retirés (utm_, fbclid, gclid…). Renvoie null si rien à changer. */
    static String clean(String url) {
        if (url == null || !url.contains("?")) return null;
        Uri u = Uri.parse(url);
        if (u.isOpaque() || u.getQueryParameterNames().isEmpty()) return null;
        boolean changed = false;
        Uri.Builder b = u.buildUpon().clearQuery();
        for (String k : u.getQueryParameterNames()) {
            if (k.matches("(?i)^(utm_[a-z_]+|fbclid|gclid|msclkid|igshid|mc_eid|yclid)$")) { changed = true; continue; }
            for (String v : u.getQueryParameters(k)) b.appendQueryParameter(k, v);
        }
        return changed ? b.build().toString() : null;
    }
}
