package fr.nitroxyde.browser;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.ActivityManager;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Outline;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.GeolocationPermissions;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Une appli web installée (YouTube Music, Discord…) : le site en plein écran, sans barre d'adresse.
 * Chaque appli a sa propre fenêtre dans les applis récentes, avec son nom, son icône et sa couleur.
 * La lecture audio continue écran éteint ou appli en arrière-plan (notification de lecture, boutons des écouteurs).
 */
public final class WebAppActivity extends Activity {
    /** Applis ouvertes, par identifiant (le service de lecture leur transmet les commandes) */
    static final Map<String, WebAppActivity> LIVE = new HashMap<>();

    // Au début de chaque page : la page se croit toujours visible (la lecture ne s'arrête pas en arrière-plan),
    // se sait installée (pas de bandeau « installer l'appli »), et signale ce qu'elle joue à l'appli.
    private static final String APP_JS = "(function(){if(window.__nxApp)return;window.__nxApp=1;"
            + "try{var D=Document.prototype,df=function(k,v){Object.defineProperty(D,k,{get:function(){return v},configurable:true})};"
            + "df('hidden',false);df('webkitHidden',false);df('visibilityState','visible');df('webkitVisibilityState','visible');}catch(e){}"
            + "var stop=function(e){if(e.target===document||e.target===window)e.stopImmediatePropagation()};"
            + "['visibilitychange','webkitvisibilitychange'].forEach(function(t){document.addEventListener(t,stop,true);window.addEventListener(t,stop,true)});"
            + "window.addEventListener('blur',stop,true);"
            + "try{var mm=window.matchMedia.bind(window);window.matchMedia=function(q){var r=mm(q);if(/display-mode\\s*:\\s*(standalone|fullscreen|minimal-ui)/.test(q)){try{Object.defineProperty(r,'matches',{value:/standalone/.test(q)})}catch(e){}}"
            + "else if(/display-mode\\s*:\\s*browser/.test(q)){try{Object.defineProperty(r,'matches',{value:false})}catch(e){}}return r};navigator.standalone=true;}catch(e){}"
            + "if(window.top!==window)return;"
            + "var H={},ms=navigator.mediaSession;"
    // WebView n'a pas l'API Media Session : on la fournit, le site y range titre, pochette et boutons précédent / suivant
            + "if(!ms){window.MediaMetadata=window.MediaMetadata||function(o){o=o||{};this.title=o.title||'';this.artist=o.artist||'';this.album=o.album||'';this.artwork=o.artwork||[]};"
            + "ms={metadata:null,playbackState:'none',setActionHandler:function(a,h){H[a]=h},setPositionState:function(){},setMicrophoneActive:function(){},setCameraActive:function(){}};"
            + "try{Object.defineProperty(Navigator.prototype,'mediaSession',{get:function(){return ms},configurable:true})}catch(e){}}"
            + "else if(ms.setActionHandler){var o=ms.setActionHandler.bind(ms);ms.setActionHandler=function(a,h){H[a]=h;try{o(a,h)}catch(e){}}}"
            + "var media=function(){var m=[].slice.call(document.querySelectorAll('video,audio'));return m.filter(function(x){return !x.paused})[0]||m.filter(function(x){return x.currentSrc})[0]};"
            + "window.__nxCtl=function(a){var m=media();"
            + "if(a==='play'){if(H.play)H.play({action:'play'});else if(m)m.play()}"
            + "else if(a==='pause'){if(H.pause)H.pause({action:'pause'});else if(m)m.pause()}"
            + "else if(H[a])H[a]({action:a});"
            + "else if(m&&a==='seekforward')m.currentTime+=10;else if(m&&a==='seekbackward')m.currentTime-=10;"
            + "setTimeout(send,120)};"
            + "var last='',send=function(){var m=media(),p=!!(m&&!m.paused&&!m.ended),md=ms&&ms.metadata,art='';"
            + "if(md&&md.artwork&&md.artwork.length)art=md.artwork[md.artwork.length-1].src;"
            + "var s=JSON.stringify([p,md&&md.title?md.title:document.title.replace(/\\s*[-|·]\\s*YouTube( Music)?$/,''),md?md.artist||'':'',art,!!(H.nexttrack),!!(H.previoustrack)]);"
            + "if(s!==last){last=s;try{__nxMedia.state(s)}catch(e){}}};"
            + "['play','playing','pause','ended','emptied','loadedmetadata'].forEach(function(t){document.addEventListener(t,function(){setTimeout(send,80)},true)});"
            + "setInterval(send,2000);})()";

    private final Handler ui = new Handler(Looper.getMainLooper());
    private Store store;
    private WebView wv;
    private FrameLayout root, full;
    private View splash, customView;
    private WebChromeClient.CustomViewCallback customCb;
    private ValueCallback<Uri[]> fileCb;
    String id, name, start;
    int theme, bg;
    Bitmap icon;
    private boolean shown, resumed;
    // lecture en cours (signalée par la page)
    boolean playing, canNext, canPrev;
    String mTitle = "", mArtist = "", mArt = "";

    @SuppressLint("SetJavaScriptEnabled")
    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        store = new Store(this);
        if (!read(getIntent())) { finish(); return; }
        LIVE.put(id, this);

        getWindow().addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(bg));
        applyBars(theme);
        setTaskDescription(new ActivityManager.TaskDescription(name, icon, theme | 0xFF000000));

        root = new FrameLayout(this);
        root.setBackgroundColor(bg);
        wv = newWebView();
        root.addView(wv, new FrameLayout.LayoutParams(-1, -1));
        root.addView(splash = buildSplash(), new FrameLayout.LayoutParams(-1, -1));
        full = new FrameLayout(this);
        full.setBackgroundColor(Color.BLACK);
        full.setVisibility(View.GONE);
        root.addView(full, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);

        wv.loadUrl(start);
        ui.postDelayed(this::hideSplash, 7000);   // sécurité : jamais d'écran d'ouverture bloqué
    }

    /** Appli à ouvrir : enregistrée dans l'appli, sinon reconstruite à partir du raccourci */
    private boolean read(Intent i) {
        Uri d = i.getData();
        if (d == null || d.getHost() == null) return false;
        id = d.getHost();
        WebApps.App app = WebApps.find(this, id);
        if (app == null) {
            app = new WebApps.App();
            app.id = id; app.start = i.getStringExtra("url"); app.name = i.getStringExtra("name");
            app.theme = i.getStringExtra("theme"); app.bg = i.getStringExtra("bg");
            if (app.start == null || !app.start.startsWith("http")) return false;
            if (app.name == null) app.name = Uri.parse(app.start).getHost();
        }
        name = app.name; start = WebApps.startUrl(app.start);   // répare aussi les applis installées avant la 1.6.2
        bg = WebApps.color(app.bg, 0xFF0F0F12);
        theme = WebApps.color(app.theme, bg);
        icon = WebApps.icon(this, id);
        return true;
    }

    @SuppressWarnings("deprecation")
    private void applyBars(int c) {
        getWindow().setStatusBarColor(c);
        getWindow().setNavigationBarColor(bg);
        int f = 0;
        if (WebApps.light(c)) f |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        if (WebApps.light(bg)) f |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        if (customView == null) getWindow().getDecorView().setSystemUiVisibility(f);
    }

    /** Écran d'ouverture : l'icône de l'appli sur sa couleur, le temps que la page s'affiche */
    private View buildSplash() {
        FrameLayout s = new FrameLayout(this);
        s.setBackgroundColor(bg);
        s.setClickable(true);
        if (icon != null) {
            ImageView iv = new ImageView(this);
            iv.setImageBitmap(icon);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int sz = dp(96);
            iv.setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), v.getWidth() * .24f); }
            });
            iv.setClipToOutline(true);
            s.addView(iv, new FrameLayout.LayoutParams(sz, sz, Gravity.CENTER));
            iv.setScaleX(.92f); iv.setScaleY(.92f); iv.setAlpha(0f);
            iv.animate().scaleX(1).scaleY(1).alpha(1).setDuration(260).start();
        }
        return s;
    }

    private void hideSplash() {
        if (shown || splash == null) return;
        shown = true;
        View s = splash;
        s.animate().alpha(0).setDuration(220).withEndAction(() -> { root.removeView(s); splash = null; }).start();
    }

    int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    // ================= Le site =================
    @SuppressLint({ "SetJavaScriptEnabled", "AddJavascriptInterface" })
    private WebView newWebView() {
        WebView w = new AppWebView(this);
        w.setBackgroundColor(bg);
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setSupportZoom(false);
        s.setSupportMultipleWindows(true);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        s.setAllowFileAccess(false);
        s.setOffscreenPreRaster(true);   // défilement plus fluide : la page est préparée au-delà de l'écran
        s.setTextZoom(store.num("zoom", 100));
        s.setUserAgentString(s.getUserAgentString().replace("; wv", "").replaceAll("Version/\\d+\\.\\d+ ", "") + " Nitroxyde/" + Updater.installed(this));   // moteur Chrome + notre nom, comme Edge ou Opera
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(w, !store.bool("cookies3", false));
        w.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        w.addJavascriptInterface(new Object() {
            @JavascriptInterface public void state(String json) { ui.post(() -> onMedia(json)); }
        }, "__nxMedia");
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            try { WebViewCompat.addDocumentStartJavaScript(w, APP_JS, Collections.singleton("*")); } catch (Exception ignored) { }
        }
        
        final Blocker.Page page = new Blocker.Page();
        Blocker.init(this, store);
 Blocker.attach(w, page);
 w.setWebViewClient(new WebViewClient() {
     @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                Uri u = req.getUrl();
                String sc = u.getScheme() == null ? "" : u.getScheme().toLowerCase(Locale.ROOT);
                if (sc.equals("http") || sc.equals("https")) {
                    if (!req.isForMainFrame() || inApp(u)) return false;
                    openInBrowser(u);   // lien vers un autre site : ouvert dans Nitroxyde
                    return true;
                }
                if (sc.equals("about") || sc.equals("data") || sc.equals("blob") || sc.equals("javascript")) return false;
                try {
                    Intent i = Intent.parseUri(u.toString(), Intent.URI_INTENT_SCHEME);
                    i.addCategory(Intent.CATEGORY_BROWSABLE); i.setComponent(null); i.setSelector(null);
                    startActivity(i);
                } catch (Exception ignored) { }
                return true;
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
                if (req.isForMainFrame()) { page.host = Blocker.host(req.getUrl()); return null; }
         return Blocker.check(req.getUrl(), page);
            }
            @Override public void onPageCommitVisible(WebView view, String url) { ui.postDelayed(WebAppActivity.this::hideSplash, 120); }
            @Override public void onPageFinished(WebView view, String url) {
                if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) view.evaluateJavascript(APP_JS, null);
                hideSplash();
                // couleur de la barre d'état : celle que la page annonce (elle peut changer d'une page à l'autre)
                view.evaluateJavascript("(function(){var m=document.querySelector('meta[name=\"theme-color\"]');return m?m.content:''})()", v -> {
                    String c = v == null ? "" : v.replace("\"", "");
                    if (!c.isEmpty()) applyBars(WebApps.color(c, theme));
                });
            }
            @Override public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                String u = view.getUrl();
                root.removeView(view);
                view.destroy();
                wv = newWebView();
                root.addView(wv, 0, new FrameLayout.LayoutParams(-1, -1));
                wv.loadUrl(u == null ? start : u);
                return true;
            }
        });
        w.setWebChromeClient(new WebChromeClient() {
            @Override public void onProgressChanged(WebView view, int p) { if (p >= 85) ui.postDelayed(WebAppActivity.this::hideSplash, 150); }
            @Override public void onShowCustomView(View v, CustomViewCallback cb) { showCustom(v, cb); }
            @Override public void onHideCustomView() { hideCustom(); }
            // fenêtre ouverte par la page (connexion, partage…) : dans l'appli si c'est le même site, sinon dans Nitroxyde
            @Override public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, Message msg) {
                if (!isUserGesture) return false;
                WebView tmp = new WebView(WebAppActivity.this);
                tmp.setWebViewClient(new WebViewClient() {
                    @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                        Uri u = r.getUrl();
                        if (inApp(u)) wv.loadUrl(u.toString()); else openInBrowser(u);
                        v.destroy();
                        return true;
                    }
                    @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) { v.destroy(); return true; }   // fenêtre relais : ne pas faire tomber l'appli
                });
                ((WebView.WebViewTransport) msg.obj).setWebView(tmp);
                msg.sendToTarget();
                return true;
            }
            @Override public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> cb, FileChooserParams params) {
                if (fileCb != null) fileCb.onReceiveValue(null);
                fileCb = cb;
                try { startActivityForResult(params.createIntent(), 7); } catch (Exception e) { fileCb = null; return false; }
                return true;
            }
            @Override public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback cb) { cb.invoke(origin, false, false); }
            @Override public void onPermissionRequest(PermissionRequest r) { r.deny(); }
        });
        w.setDownloadListener((u, ua, disposition, mime, length) -> openInBrowser(Uri.parse(u)));
        return w;
    }

    /**
     * Le moteur web met en pause les vidéos d'une fenêtre cachée (YouTube Music lit sa musique dans une vidéo).
     * Pendant la lecture, la page continue de se croire affichée quand l'appli passe en arrière-plan ou que l'écran s'éteint.
     */
    @SuppressLint("ViewConstructor")
    final class AppWebView extends WebView {
        AppWebView(android.content.Context c) { super(c); }
        @Override protected void onWindowVisibilityChanged(int v) { super.onWindowVisibilityChanged(v != View.VISIBLE && playing ? View.VISIBLE : v); }
    }

    /** Reste dans l'appli : même site, ou page de connexion (Google, Microsoft, Apple…) */
    private boolean inApp(Uri u) {
        String h = u.getHost();
        if (h == null) return false;
        h = h.toLowerCase(Locale.ROOT);
        String home = Uri.parse(start).getHost();
        if (WebApps.sameSite(h, home)) return true;
        if (h.startsWith("accounts.") || h.startsWith("login.") || h.startsWith("auth.") || h.startsWith("consent.") || h.startsWith("signin.") || h.contains("oauth")) return true;
        // YouTube et Google partagent leurs connexions
        String b = WebApps.base(home == null ? "" : home);
        return (b.equals("youtube.com") || b.equals("google.com")) && (h.endsWith("google.com") || h.endsWith("youtube.com") || h.endsWith("gstatic.com"));
    }

    private void openInBrowser(Uri u) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, u, this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) { }
    }

    // ================= Lecture en arrière-plan =================
    private void onMedia(String json) {
        try {
            org.json.JSONArray a = new org.json.JSONArray(json);
            boolean was = playing;
            playing = a.optBoolean(0);
            mTitle = a.optString(1); mArtist = a.optString(2); mArt = a.optString(3);
            canNext = a.optBoolean(4); canPrev = a.optBoolean(5);
            // pendant la lecture, la page garde la priorité même invisible (elle ne sera pas mise en pause par le système)
            if (Build.VERSION.SDK_INT >= 26) wv.setRendererPriorityPolicy(playing ? WebView.RENDERER_PRIORITY_IMPORTANT : WebView.RENDERER_PRIORITY_BOUND, !playing);
            if (playing || was || MediaService.owner == this) MediaService.update(this);
            if (!playing && !resumed) wv.onPause();   // en pause et invisible : la page peut dormir
        } catch (Exception ignored) { }
    }

    /** Commande venue de la notification, de l'écran verrouillé ou des écouteurs */
    void control(String action) {
        if ("play".equals(action) && !resumed) wv.onResume();
        wv.evaluateJavascript("window.__nxCtl&&__nxCtl('" + action + "')", null);
    }

    // ================= Plein écran (vidéos) =================
    @SuppressWarnings("deprecation")
    private void showCustom(View v, WebChromeClient.CustomViewCallback cb) {
        if (customView != null) { cb.onCustomViewHidden(); return; }
        customView = v; customCb = cb;
        full.addView(v, new FrameLayout.LayoutParams(-1, -1));
        full.setVisibility(View.VISIBLE);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    private void hideCustom() {
        if (customView == null) return;
        full.removeView(customView);
        full.setVisibility(View.GONE);
        customView = null;
        if (customCb != null) customCb.onCustomViewHidden();
        customCb = null;
        applyBars(theme);
    }

    // ================= Cycle de vie =================
    @Override public void onBackPressed() {
        if (customView != null) { hideCustom(); return; }
        if (wv.canGoBack()) { wv.goBack(); return; }
        moveTaskToBack(true);   // comme une appli : retour à l'écran d'accueil, la lecture continue
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        wv.onResume();
    }

    @Override protected void onPause() {
        super.onPause();
        resumed = false;
        CookieManager.getInstance().flush();
        if (!playing) wv.onPause();   // musique en cours : la page continue de tourner
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);   // appli déjà ouverte : on la retrouve telle quelle
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == 7 && fileCb != null) { fileCb.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res, data)); fileCb = null; }
    }

    @Override protected void onDestroy() {
        if (id != null && LIVE.get(id) == this) LIVE.remove(id);
        if (MediaService.owner == this) MediaService.stop(this);
        if (wv != null) {
            ViewGroup p = (ViewGroup) wv.getParent();
            if (p != null) p.removeView(wv);
            wv.destroy();
        }
        super.onDestroy();
    }
}
