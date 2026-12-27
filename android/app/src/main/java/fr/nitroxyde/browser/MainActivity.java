package fr.nitroxyde.browser;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.DownloadManager;
import android.app.NotificationManager;
import android.app.role.RoleManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.GeolocationPermissions;
import android.webkit.PermissionRequest;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import androidx.webkit.WebSettingsCompat;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Scanner;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Nitroxyde Browser pour Android : onglets, barre d'adresse en bas, thèmes, musique, bloqueur, réglages, mises à jour. */
public class MainActivity extends Activity implements Music.Listener {
    static final String ASSETS = "file:///android_asset/";
    static final String NEWTAB = ASSETS + "newtab.html";
    static final String SETTINGS = ASSETS + "settings.html";
    static final String[][] ENGINES = {
        { "duckduckgo", "DuckDuckGo", "https://duckduckgo.com/?q=" }, { "google", "Google", "https://www.google.com/search?q=" },
        { "brave", "Brave", "https://search.brave.com/search?q=" }, { "ecosia", "Ecosia", "https://www.ecosia.org/search?q=" },
        { "startpage", "Startpage", "https://www.startpage.com/do/search?q=" }, { "qwant", "Qwant", "https://www.qwant.com/?q=" } };
    static final String SITE = "https://www.nitroxyde.fr";

    static final class Tab { WebView wv; String title = "Nouvel onglet"; boolean desktop, loading, loadedOnce; volatile boolean innerUp; final Blocker.Page page = new Blocker.Page(); boolean popup; Bitmap icon, thumb; }

    /**
     * Défilement des sites dont le contenu défile dans un bloc intérieur (et non la page) : le script signale si ce bloc
     * peut encore remonter. Sans ça, « tirer pour actualiser » prenait chaque geste vers le bas et on ne pouvait plus remonter.
     */
    static final String SCROLL_JS = "(function(){if(window.top!==window||window.__nxs)return;window.__nxs=1;var last=null,st=false;"
            + "function rep(){var r=document.scrollingElement||document.documentElement;var v=!!((r&&r.scrollTop>0)||(last&&last.isConnected&&last.scrollTop>0));"
            + "if(v!==st){st=v;try{__nxScroll.up(v)}catch(e){}}}"
            + "document.addEventListener('scroll',function(e){var t=e.target;last=(t===document||t===document.documentElement)?null:t;rep()},{capture:true,passive:true});})();";

    Store store;
    Music music;
    Themes th;
    final List<Tab> tabs = new ArrayList<>();
    int cur = -1;
    volatile boolean adblock;
    long lastPopup;
    String baseUA;
    final Handler ui = new Handler(Looper.getMainLooper());
    final ExecutorService bg = Executors.newSingleThreadExecutor();

    LinearLayout root, bar, urlBox, findBar, sugBox;
    FrameLayout top;
    SwipeRefreshLayout refresh;
    final TabGrid grid = new TabGrid(this);
    FrameLayout webHost, fullHost;
    EditText url, findText;
    TextView tabsBtn, findCount;
    ImageButton homeBtn, menuBtn, reloadBtn;
    ImageView lockIcon;
    View progress;
    View customView;
    WebChromeClient.CustomViewCallback customCb;
    ValueCallback<Uri[]> fileCb;
    WebView intro;
    Splash splash;         // écran de démarrage (null une fois effacé)
    Updater.Info pendingOffer;    // mise à jour trouvée pendant l'écran de démarrage : proposée juste après
    FrameLayout pageArea;

    // Mises à jour
    Updater.Info update;          // version plus récente trouvée en ligne
    boolean updChecking;
    String updError = "";
    Updater.Info awaitingInstallPermission;
    boolean downloading;

    // ================= Cycle de vie =================
    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        store = new Store(this);
        adblock = store.bool("adblock", true);
        Blocker.blocked = store.num("blocked", 0);
        Blocker.init(this, store);
        music = new Music(this);
        music.listener = this;
        th = Themes.get(store.str("theme", "dark"));
        music.setTheme(th.id);
        buildUi();
        applyTheme();

        JSONArray last = store.list("tabs");   // onglets de la dernière session
        for (int i = 0; i < last.length(); i++) openTab(last.optString(i), false);
        if (tabs.isEmpty()) openTab(NEWTAB, false);
        select(Math.max(0, Math.min(store.num("tab", 0), tabs.size() - 1)));
        handleIntent(getIntent());
        // Musique à l'ouverture (réglage activé par défaut), sauf si elle était en pause quand l'appli a été quittée
        if (store.bool("musicStart", true) && store.bool("musicOn", true)) music.play();
        Updater.schedule(this);   // vérification en arrière-plan, même appli fermée

        // Lancement : l'animation étoiles → logo se joue à chaque ouverture (désactivable dans les Réglages),
        // et toujours après l'installation ou une mise à jour. Sans connexion (hors installation / mise à jour),
        // c'est l'écran « recherche du réseau » qui s'affiche à la place.
        String ver = Updater.installed(this), seen = store.str("launchSeen", "");
        if (!ver.equals(seen)) {
            boolean known = !seen.isEmpty() || store.list("tabs").length() > 0 || !store.str("theme", "").isEmpty();
            store.put("launchSeen", ver);
            playIntro(known ? "update:" + ver : "first", "launch.html");
        } else if (!online()) {
            splash = new Splash(this, true);
            top.addView(splash, new FrameLayout.LayoutParams(-1, -1));
            applyTheme();
            splash.start(this::splashDone);
        } else if (saved == null && store.bool("launchAnim", true) && !Intent.ACTION_VIEW.equals(getIntent().getAction())) {   // pas pour un lien ouvert depuis une autre appli
            playIntro("boot", "launch.html");
        }
    }   // la recherche de mise à jour se fait dans onResume (à chaque retour dans l'appli, au plus une fois par heure)

    /** Une connexion réseau est-elle active ? (vérification instantanée) */
    boolean online() {
        android.net.ConnectivityManager cm = (android.net.ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        return cm == null || cm.getActiveNetwork() != null;
    }

    /** Fin de l'écran de démarrage : couleurs du thème, puis ce qui attendait (demande de notifications, mise à jour) */
    void splashDone() {
        splash = null;
        applyTheme();
        if (Build.VERSION.SDK_INT >= 33 && !store.bool("notifAsked", false) && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            store.put("notifAsked", true);
            ui.postDelayed(() -> requestPermissions(new String[] { "android.permission.POST_NOTIFICATIONS" }, 3), 900);
        }
        if (pendingOffer != null) { Updater.Info i = pendingOffer; pendingOffer = null; ui.postDelayed(() -> offerUpdate(i), 700); }
    }

    /** L'onglet affiché a fini de charger (l'écran de démarrage peut s'effacer) */
    boolean pageReady() {
        if (cur < 0 || cur >= tabs.size()) return true;
        Tab t = tabs.get(cur);
        return t.loadedOnce && !t.loading;
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); handleIntent(i); }

    void handleIntent(Intent i) {
        if (i == null || i.getAction() == null) return;
        String a = i.getAction(), u = null;
        if (Updater.ACTION.equals(a)) { Updater.cancelNotification(this); ui.postDelayed(() -> install(update), 300); }
        else if (Intent.ACTION_VIEW.equals(a) && i.getData() != null) u = i.getData().toString();
        else if (Intent.ACTION_WEB_SEARCH.equals(a)) { String q = i.getStringExtra("query"); if (q != null) u = resolve(q); }
        else if (Intent.ACTION_SEND.equals(a)) {   // texte partagé : son premier lien, sinon une recherche
            String t = i.getStringExtra(Intent.EXTRA_TEXT);
            if (t != null && !t.trim().isEmpty()) { Matcher m = Pattern.compile("https?://\\S+").matcher(t); u = m.find() ? m.group() : resolve(t); }
        }
        if (u != null) openTab(u, true);
        i.setAction(null);
    }

    @Override protected void onPause() {
        super.onPause();
        store.put("musicOn", music.isWanted());   // relancée à la prochaine ouverture seulement si elle jouait
        music.suspend(true);
        JSONArray a = new JSONArray();
        for (Tab t : tabs) { String u = t.wv.getUrl(); a.put(u == null || u.startsWith(ASSETS) ? NEWTAB : u); }
        store.list("tabs", a);
        store.put("tab", cur);
        store.put("blocked", Blocker.blocked);
        CookieManager.getInstance().flush();
        for (Tab t : tabs) t.wv.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        for (Tab t : tabs) t.wv.onResume();
        music.suspend(false);
        if (awaitingInstallPermission != null && canInstall()) { Updater.Info i = awaitingInstallPermission; awaitingInstallPermission = null; install(i); }
        refreshPages();   // notifications autorisées entre-temps, etc.
        checkUpdate(false);
    }

    @Override public void onRequestPermissionsResult(int req, String[] perms, int[] res) { super.onRequestPermissionsResult(req, perms, res); refreshPages(); }

    @Override protected void onDestroy() { music.destroy(); bg.shutdownNow(); for (Tab t : tabs) t.wv.destroy(); super.onDestroy(); }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        if (splash != null) { splash.back(); return; }
        if (intro != null) { endIntro(); return; }
        if (grid.isOpen()) { grid.hide(); return; }
        if (customView != null) { hideCustom(); return; }
        if (sugBox.getVisibility() == View.VISIBLE || url.hasFocus()) { url.clearFocus(); hideKeyboard(url); return; }
        if (findBar.getVisibility() == View.VISIBLE) { closeFind(); return; }
        WebView wv = web();
        if (wv != null && wv.canGoBack()) { wv.goBack(); return; }
        if (tabs.size() > 1) { closeTab(cur); return; }
        super.onBackPressed();
    }

    // ================= Interface : pages au-dessus, barre d'adresse en bas (au pouce) =================
    int dp(float v) { return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics())); }

    ImageButton iconButton(int res, String label) {
        ImageButton b = new ImageButton(this);
        b.setImageResource(res);
        b.setContentDescription(label);
        b.setBackground(null);
        b.setPadding(dp(10), dp(10), dp(10), dp(10));
        b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(44)));
        return b;
    }

    void buildUi() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);

        // Zone des pages : la page, et par-dessus (en bas) les suggestions de la barre d'adresse
        pageArea = new FrameLayout(this);
        webHost = new FrameLayout(this);
        refresh = new SwipeRefreshLayout(this);
        refresh.addView(webHost, new ViewGroup.LayoutParams(-1, -1));
        refresh.setOnRefreshListener(() -> { WebView w = web(); if (w != null) { buzz(refresh); w.reload(); } else refresh.setRefreshing(false); });
        // seulement en haut d'une page web (pas sur le nouvel onglet ni les réglages)
        refresh.setOnChildScrollUpCallback((p, ch) -> {
            WebView w = web();
            String u = w == null ? null : w.getUrl();
            return u == null || u.startsWith(ASSETS) || w.getScrollY() > 0 || w.canScrollVertically(-1) || tabs.get(cur).innerUp;
        });
        pageArea.addView(refresh, new FrameLayout.LayoutParams(-1, -1));
        sugBox = new LinearLayout(this);
        sugBox.setOrientation(LinearLayout.VERTICAL);
        sugBox.setPadding(0, dp(6), 0, dp(4));
        sugBox.setVisibility(View.GONE);
        sugBox.setElevation(dp(8));
        pageArea.addView(sugBox, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        // Chargement : fine ligne lumineuse collée à la barre d'adresse (par-dessus la page, sans prendre de place)
        progress = new View(this);
        progress.setPivotX(0);
        progress.setScaleX(0);
        progress.setAlpha(0);
        pageArea.addView(progress, new FrameLayout.LayoutParams(-1, dp(2.5f), Gravity.BOTTOM));

        // Recherche dans la page (masquée)
        findBar = new LinearLayout(this);
        findBar.setOrientation(LinearLayout.HORIZONTAL);
        findBar.setGravity(Gravity.CENTER_VERTICAL);
        findBar.setPadding(dp(10), 0, dp(4), 0);
        findBar.setVisibility(View.GONE);
        findText = new EditText(this);
        findText.setHint("Rechercher dans la page");
        findText.setSingleLine(true);
        findText.setBackground(null);
        findText.setTextSize(15);
        findText.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        findText.setOnEditorActionListener((v, id, ev) -> { WebView w = web(); if (w != null) w.findNext(true); return true; });
        findText.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { WebView w = web(); if (w != null) w.findAllAsync(s.toString()); }
            public void afterTextChanged(Editable e) { }
        });
        findCount = new TextView(this);
        findCount.setTextSize(13);
        findCount.setPadding(dp(6), 0, dp(6), 0);
        ImageButton up = iconButton(R.drawable.ic_up, "Précédent"), down = iconButton(R.drawable.ic_down, "Suivant"), fx = iconButton(R.drawable.ic_close, "Fermer");
        up.setOnClickListener(v -> { WebView w = web(); if (w != null) w.findNext(false); });
        down.setOnClickListener(v -> { WebView w = web(); if (w != null) w.findNext(true); });
        fx.setOnClickListener(v -> closeFind());
        findBar.addView(findText, new LinearLayout.LayoutParams(0, dp(48), 1f));
        findBar.addView(findCount); findBar.addView(up); findBar.addView(down); findBar.addView(fx);

        SwipeBar sbar = new SwipeBar(this);
        sbar.listener = new SwipeBar.Listener() {
            public boolean canSwipe() { return tabs.size() > 1 && !url.hasFocus() && !grid.isOpen(); }
            public void onDrag(float dx) { webHost.setTranslationX(dx * .6f); webHost.setAlpha(1 - Math.min(.5f, Math.abs(dx) / Math.max(1, webHost.getWidth()))); }
            public void onRelease(float dx, float vx) { swipeTab(dx, vx); }
        };
        bar = sbar;
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(4), dp(6), dp(4), dp(6));

        homeBtn = iconButton(R.drawable.ic_home, "Accueil");
        homeBtn.setOnClickListener(v -> { WebView w = web(); if (w != null) load(w, NEWTAB); });
        bar.addView(homeBtn);

        urlBox = new LinearLayout(this);
        urlBox.setOrientation(LinearLayout.HORIZONTAL);
        urlBox.setGravity(Gravity.CENTER_VERTICAL);
        urlBox.setPadding(dp(12), 0, dp(2), 0);
        lockIcon = new ImageView(this);
        lockIcon.setImageResource(R.drawable.ic_lock);
        urlBox.addView(lockIcon, new LinearLayout.LayoutParams(dp(15), dp(15)));
        url = new EditText(this);
        url.setSingleLine(true);
        url.setBackground(null);
        url.setTextSize(15);
        url.setHint("Recherche ou adresse");
        url.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        url.setImeOptions(EditorInfo.IME_ACTION_GO);
        url.setSelectAllOnFocus(true);
        url.setPadding(dp(8), 0, dp(4), 0);
        url.setOnEditorActionListener((v, id, ev) -> {
            boolean go = id == EditorInfo.IME_ACTION_GO || (ev != null && ev.getKeyCode() == KeyEvent.KEYCODE_ENTER && ev.getAction() == KeyEvent.ACTION_DOWN);
            if (go && url.getText().toString().trim().length() > 0) { navigate(url.getText().toString()); return true; }
            return false;
        });
        url.setOnFocusChangeListener((v, has) -> {
            if (has) { WebView w = web(); String u = w == null ? null : w.getUrl(); url.setText(u == null || u.startsWith(ASSETS) ? "" : u); url.selectAll(); }
            else { hideSuggestions(); showUrl(); }
        });
        url.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { if (url.hasFocus()) suggest(s.toString()); }
            public void afterTextChanged(Editable e) { }
        });
        urlBox.addView(url, new LinearLayout.LayoutParams(0, dp(44), 1f));
        reloadBtn = iconButton(R.drawable.ic_reload, "Actualiser");
        reloadBtn.setLayoutParams(new LinearLayout.LayoutParams(dp(38), dp(38)));
        reloadBtn.setPadding(dp(9), dp(9), dp(9), dp(9));
        reloadBtn.setOnClickListener(v -> {
            if (url.hasFocus()) { url.setText(""); return; }   // pendant la saisie : le bouton efface le champ
            WebView w = web(); if (w == null) return;
            Tab t = tabs.get(cur);
            if (t.loading) { w.stopLoading(); t.loading = false; endProgress(); } else w.reload();
        });
        urlBox.addView(reloadBtn);
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(0, dp(44), 1f);
        ulp.setMargins(dp(2), 0, dp(6), 0);
        bar.addView(urlBox, ulp);

        tabsBtn = new TextView(this);
        tabsBtn.setGravity(Gravity.CENTER);
        tabsBtn.setTypeface(Typeface.DEFAULT_BOLD);
        tabsBtn.setTextSize(13);
        tabsBtn.setContentDescription("Onglets");
        tabsBtn.setOnClickListener(v -> { buzz(v); grid.show(); });
        tabsBtn.setOnLongClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); openTab(NEWTAB, true); toast("Nouvel onglet"); return true; });
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(dp(28), dp(28));
        tlp.setMargins(dp(8), 0, dp(8), 0);
        bar.addView(tabsBtn, tlp);

        menuBtn = iconButton(R.drawable.ic_menu, "Menu");
        menuBtn.setOnClickListener(v -> showMenu());
        bar.addView(menuBtn);
        placeBar();

        // Plein écran (vidéos) et intro des thèmes spéciaux : par-dessus tout
        top = new FrameLayout(this);
        top.addView(root, new FrameLayout.LayoutParams(-1, -1));
        fullHost = new FrameLayout(this);
        fullHost.setBackgroundColor(Color.BLACK);
        fullHost.setVisibility(View.GONE);
        top.addView(fullHost, new FrameLayout.LayoutParams(-1, -1));
        setContentView(top);
    }

    /** Barre d'adresse en haut (par défaut) ou en bas, au choix (menu ⋮ ou Réglages) */
    boolean barTop() { return store.bool("barTop", true); }

    void placeBar() {
        boolean up = barTop();
        root.removeAllViews();
        LinearLayout.LayoutParams page = new LinearLayout.LayoutParams(-1, 0, 1f), fb = new LinearLayout.LayoutParams(-1, dp(48)), bl = new LinearLayout.LayoutParams(-1, -2);
        if (up) { root.addView(bar, bl); root.addView(findBar, fb); root.addView(pageArea, page); }
        else { root.addView(pageArea, page); root.addView(findBar, fb); root.addView(bar, bl); }
        ((FrameLayout.LayoutParams) progress.getLayoutParams()).gravity = up ? Gravity.TOP : Gravity.BOTTOM;
        ((FrameLayout.LayoutParams) sugBox.getLayoutParams()).gravity = up ? Gravity.TOP : Gravity.BOTTOM;
        progress.requestLayout();
        sugBox.requestLayout();
    }

    @SuppressWarnings("deprecation")
    void applyTheme() {
        root.setBackgroundColor(th.bg);
        webHost.setBackgroundColor(th.bg);
        bar.setBackgroundColor(th.bar);
        findBar.setBackgroundColor(th.bar);
        progress.setBackgroundColor(th.ac);
        refresh.setColorSchemeColors(th.ac);
        refresh.setProgressBackgroundColorSchemeColor(th.bar);
        GradientDrawable sb = new GradientDrawable();
        sb.setColor(th.bar);
        float r = dp(18);
        sb.setCornerRadii(barTop() ? new float[] { 0, 0, 0, 0, r, r, r, r } : new float[] { r, r, r, r, 0, 0, 0, 0 });
        sugBox.setBackground(sb);
        GradientDrawable box = new GradientDrawable();
        box.setColor(th.field);
        box.setCornerRadius(dp(22));
        box.setStroke(dp(1), th.special ? withAlpha(th.ac, 110) : th.line);
        urlBox.setBackground(box);
        url.setTextColor(th.tx);
        url.setHintTextColor(th.dim);
        url.setHighlightColor(withAlpha(th.ac, 90));
        findText.setTextColor(th.tx); findText.setHintTextColor(th.dim);
        findCount.setTextColor(th.dim);
        for (ImageButton b : new ImageButton[] { homeBtn, menuBtn, reloadBtn }) b.setColorFilter(th.tx);
        for (int i = 1; i < findBar.getChildCount(); i++) if (findBar.getChildAt(i) instanceof ImageButton) ((ImageButton) findBar.getChildAt(i)).setColorFilter(th.tx);
        GradientDrawable tb = new GradientDrawable();
        tb.setCornerRadius(dp(7));
        tb.setStroke(dp(2), th.tx);
        tabsBtn.setBackground(tb);
        tabsBtn.setTextColor(th.tx);
        if (splash != null) {   // écran de démarrage : barres système à sa couleur
            getWindow().setStatusBarColor(Splash.BG);
            getWindow().setNavigationBarColor(Splash.BG);
            getWindow().getDecorView().setSystemUiVisibility(0);
        } else {
            boolean up = barTop();
            getWindow().setStatusBarColor(up ? th.bar : th.bg);
            getWindow().setNavigationBarColor(up ? th.bg : th.bar);
            getWindow().getDecorView().setSystemUiVisibility(th.light ? View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0);
        }
        for (Tab t : tabs) { t.wv.setBackgroundColor(th.bg); applySiteSettings(t.wv); }   // l'assombrissement des sites dépend du thème
        showUrl();
        refreshPages();
    }

    static int withAlpha(int c, int a) { return Color.argb(a, Color.red(c), Color.green(c), Color.blue(c)); }

    void setTheme(String id, boolean withIntro) {
        th = Themes.get(id);
        store.put("theme", th.id);
        music.setTheme(th.id);
        applyTheme();
        if (withIntro && th.special) { playIntro(th.id); music.play(); }
    }

    // ================= Onglets =================
    WebView web() { return cur >= 0 && cur < tabs.size() ? tabs.get(cur).wv : null; }

    void openTab(String u, boolean show) { openTab(u, show, null); }

    void openTab(String u, boolean show, Message transport) {
        Tab t = new Tab();
        t.wv = newWebView(t);
        tabs.add(t);
        if (transport != null) { WebView.WebViewTransport tr = (WebView.WebViewTransport) transport.obj; tr.setWebView(t.wv); transport.sendToTarget(); }
        else load(t.wv, u == null || u.isEmpty() ? NEWTAB : u);
        if (show) select(tabs.size() - 1);
        updateTabsCount();
    }

    /** Pages locales (nouvel onglet, réglages) : l'état leur est transmis dans l'ancre de l'adresse */
    void load(WebView wv, String u) {
        if (u.startsWith(NEWTAB)) wv.loadUrl(NEWTAB + "#" + Uri.encode(state().toString()));
        else if (u.startsWith(SETTINGS)) wv.loadUrl(SETTINGS + "#" + Uri.encode(state().toString()));
        else wv.loadUrl(u);
    }

    void select(int i) {
        if (i < 0 || i >= tabs.size()) return;
        if (i != cur) captureThumb(cur);
        cur = i;
        webHost.removeAllViews();
        WebView wv = tabs.get(i).wv;
        if (wv.getParent() != null) ((ViewGroup) wv.getParent()).removeView(wv);
        webHost.addView(wv, new FrameLayout.LayoutParams(-1, -1));
        showUrl();
        updateTabsCount();
        Tab t = tabs.get(i);   // la barre de chargement reflète l'onglet affiché
        progress.animate().cancel();
        if (t.loading) { progress.setAlpha(1); progress.setScaleX(Math.max(.08f, wv.getProgress() / 100f)); }
        else { progress.setScaleX(0); progress.setAlpha(0); }
    }

    void closeTab(int i) {
        if (i < 0 || i >= tabs.size()) return;
        Tab t = tabs.remove(i);
        webHost.removeView(t.wv);
        t.wv.stopLoading();
        t.wv.destroy();
        if (tabs.isEmpty()) openTab(NEWTAB, false);
        int next = i == cur ? i : (i < cur ? cur - 1 : cur);
        select(Math.max(0, Math.min(next, tabs.size() - 1)));
    }

    void updateTabsCount() { tabsBtn.setText(tabs.size() > 99 ? "99+" : String.valueOf(tabs.size())); }

    /** Glissement sur la barre du bas : onglet suivant (vers la gauche) ou précédent (vers la droite) */
    void swipeTab(float dx, float vx) {
        int W = Math.max(1, webHost.getWidth());
        int dir = dx < -W * .22f || vx < -1800 ? 1 : dx > W * .22f || vx > 1800 ? -1 : 0, target = cur + dir;
        if (dir == 0 || target < 0 || target >= tabs.size()) { webHost.animate().translationX(0).alpha(1).setDuration(180).start(); return; }
        buzz(bar);
        webHost.animate().translationX(-dir * W).alpha(0).setDuration(130).withEndAction(() -> {
            select(target);
            webHost.setTranslationX(dir * W * .35f);
            webHost.animate().translationX(0).alpha(1).setDuration(200).start();
        }).start();
    }

    /** Aperçu de la page pour la grille des onglets (40 % de la taille, 16 bits : peu de mémoire) */
    void captureThumb(int i) {
        if (i < 0 || i >= tabs.size()) return;
        WebView w = tabs.get(i).wv;
        int W = w.getWidth(), H = w.getHeight();
        if (W == 0 || H == 0) return;
        try {
            Bitmap b = Bitmap.createBitmap(Math.round(W * .4f), Math.round(H * .4f), Bitmap.Config.RGB_565);
            Canvas cv = new Canvas(b);
            cv.scale(.4f, .4f);
            cv.translate(-w.getScrollX(), -w.getScrollY());
            w.draw(cv);
            tabs.get(i).thumb = b;
        } catch (Throwable ignored) { }
    }

    void closeAll() { while (tabs.size() > 1) closeTab(tabs.size() - 1); closeTab(0); }

    void buzz(View v) { v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); }

    /** Icône de l'appli (en-têtes des panneaux de mise à jour) */
    Bitmap appIcon() { try { return BitmapFactory.decodeResource(getResources(), R.mipmap.ic_launcher); } catch (Exception e) { return null; } }

    /** Barre de chargement : suit la progression tant que la page charge, et s'efface dès qu'elle a fini (même tard) */
    void setProgressOf(Tab t, int p) {
        if (!t.loading || p >= 100) { endProgress(); return; }
        progress.animate().cancel();
        progress.setAlpha(1);
        progress.animate().scaleX(Math.max(.08f, p / 100f)).setDuration(150).start();
    }

    void endProgress() {
        progress.animate().cancel();
        if (progress.getScaleX() <= 0 || progress.getAlpha() <= 0) { progress.setScaleX(0); progress.setAlpha(0); return; }
        progress.animate().scaleX(1).alpha(0).setDuration(260).withEndAction(() -> progress.setScaleX(0)).start();
    }

    // ================= WebView : réglages, navigation, bloqueur, téléchargements, plein écran =================
    @SuppressWarnings("SetJavaScriptEnabled")
    WebView newWebView(Tab t) {
        WebView wv = new WebView(this);
        wv.setBackgroundColor(th.bg);
        WebSettings s = wv.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setSupportMultipleWindows(true);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        s.setAllowFileAccess(false);
        // Identité « Chrome mobile » : sans la mention WebView, Google et d'autres acceptent la connexion
        if (baseUA == null) baseUA = s.getUserAgentString().replace("; wv", "").replaceAll("Version/\\d+\\.\\d+ ", "") + " Nitroxyde/" + Updater.installed(this);
        s.setUserAgentString(baseUA);
        CookieManager.getInstance().setAcceptCookie(true);
        applySiteSettings(wv);
        // défilement des blocs intérieurs : le script (injecté au début de chaque page) prévient l'appli
        wv.addJavascriptInterface(new Object() {
            @android.webkit.JavascriptInterface public void up(boolean v) { t.innerUp = v; }
        }, "__nxScroll");
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            try { WebViewCompat.addDocumentStartJavaScript(wv, SCROLL_JS, java.util.Collections.singleton("*")); } catch (Exception ignored) { }
        }

        Blocker.attach(wv, t.page);

 wv.setWebViewClient(new WebViewClient() {
     @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                Uri u = req.getUrl();
                String sc = u.getScheme() == null ? "" : u.getScheme().toLowerCase(Locale.ROOT);
                if (sc.equals("nx")) { String from = view.getUrl(); if (from != null && from.startsWith(ASSETS)) handleNx(view, u); return true; }
                if (sc.equals("http") || sc.equals("https")) {
                    String c = req.isForMainFrame() ? Blocker.clean(u.toString()) : null;
                    if (c != null) { view.loadUrl(c); return true; }
                    return false;
                }
                if (sc.equals("about") || sc.equals("data") || sc.equals("blob") || sc.equals("javascript") || sc.equals("file")) return false;
                openExternal(view, u.toString());
                return true;
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
                if (req.isForMainFrame()) {
      String from = t.page.host;
      t.page.host = Blocker.host(req.getUrl());
      if (!t.popup) return null;
      t.popup = false;
      if (!Blocker.active(from) || !Blocker.ad(req.getUrl(), from)) return null;
      Blocker.blocked++;   // fenêtre ouverte vers une régie : refermée aussitôt
      ui.post(() -> { int i = tabs.indexOf(t); if (i >= 0) { closeTab(i); toast("Pop-up publicitaire bloquée"); } });
      return Blocker.empty();
  }
         return Blocker.check(req.getUrl(), t.page);
            }
            @Override public void onPageStarted(WebView view, String u, Bitmap favicon) {
                t.loading = true;
                t.innerUp = false;
                if (view == web()) { progress.animate().cancel(); progress.setScaleX(.08f); progress.setAlpha(1); showUrl(); closeFind(); }
            }
            // La page a planté (manque de mémoire…) : seul l'onglet est recréé, l'appli continue
            @Override public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                String u = view.getUrl();
                int i = tabs.indexOf(t);
                if (view.getParent() != null) ((ViewGroup) view.getParent()).removeView(view);
                view.destroy();
                t.loading = false;
                t.wv = newWebView(t);
                load(t.wv, u == null || u.startsWith(ASSETS) ? NEWTAB : u);
                if (i == cur) { webHost.removeAllViews(); webHost.addView(t.wv, new FrameLayout.LayoutParams(-1, -1)); showUrl(); endProgress(); }
                toast("La page s'est arrêtée, elle a été rechargée");
                return true;
            }
            @Override public void onPageFinished(WebView view, String u) {
                t.loading = false;
                t.loadedOnce = true;
                if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT) && u != null && u.startsWith("http")) view.evaluateJavascript(SCROLL_JS, null);
                refresh.setRefreshing(false);
                if (view == web()) ui.postDelayed(() -> { if (view == web()) captureThumb(cur); }, 900);
                if (view == web()) { endProgress(); showUrl(); }
                if (u != null && u.startsWith("http")) store.addHistory(view.getTitle(), u);
            }
        });

        wv.setWebChromeClient(new WebChromeClient() {
            @Override public void onProgressChanged(WebView view, int p) { if (view == web()) setProgressOf(t, p); }
            @Override public void onReceivedIcon(WebView view, Bitmap icon) { t.icon = icon; }
            @Override public void onReceivedTitle(WebView view, String title) {
                t.title = title;
                String u = view.getUrl();
                if (u != null && u.startsWith("http")) store.updateHistoryTitle(u, title);
            }
            @Override public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, Message resultMsg) {
                if (!isUserGesture) return false;   // pop-ups ouvertes sans clic : bloquées
                long now = android.os.SystemClock.elapsedRealtime();
         if (Blocker.active(t.page.host) && now - lastPopup < 1000) return false;   // un appui = une seule fenêtre
  lastPopup = now;
  openTab(null, true, resultMsg);
         Tab n = tabs.get(tabs.size() - 1);
  n.page.host = t.page.host; n.popup = true;
                return true;
            }
            @Override public void onCloseWindow(WebView window) { for (int i = 0; i < tabs.size(); i++) if (tabs.get(i).wv == window) { closeTab(i); break; } }
            @Override public void onShowCustomView(View v, CustomViewCallback cb) { showCustom(v, cb); }
            @Override public void onHideCustomView() { hideCustom(); }
            @Override public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> cb, FileChooserParams params) {
                if (fileCb != null) fileCb.onReceiveValue(null);
                fileCb = cb;
                try { startActivityForResult(params.createIntent(), 7); } catch (Exception e) { fileCb = null; return false; }
                return true;
            }
            @Override public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback cb) { cb.invoke(origin, false, false); }
            @Override public void onPermissionRequest(PermissionRequest r) { r.deny(); }
        });

        wv.setFindListener((active, count, done) -> findCount.setText(count == 0 ? (findText.length() > 0 ? "0" : "") : (active + 1) + "/" + count));
        wv.setDownloadListener((u, ua, disposition, mime, length) -> download(u, ua, disposition, mime));
        wv.setOnLongClickListener(v -> {
            WebView.HitTestResult r = wv.getHitTestResult();
            String extra = r.getExtra();
            if (extra == null) return false;
            int type = r.getType();
            if (type == WebView.HitTestResult.SRC_ANCHOR_TYPE) { linkMenu(extra, false); return true; }
            if (type == WebView.HitTestResult.IMAGE_TYPE || type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE) { linkMenu(extra, true); return true; }
            return false;
        });
        return wv;
    }

    /** Réglages qui touchent l'affichage des sites : taille du texte, assombrissement, cookies tiers */
    void applySiteSettings(WebView wv) {
        WebSettings s = wv.getSettings();
        s.setTextZoom(store.num("zoom", 100));
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) WebSettingsCompat.setAlgorithmicDarkeningAllowed(s, store.bool("dark", false) && !th.light);
        s.setSafeBrowsingEnabled(true);   // Google Safe Browsing : alerte sur les sites de hameçonnage et de logiciels malveillants
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, !store.bool("cookies3", false));
    }

    void linkMenu(String link, boolean image) {
        Sheet s = new Sheet(this).header(null, image ? "Image" : "Lien", link.length() > 90 ? link.substring(0, 90) + "…" : link);
        if (image) {
            s.row(R.drawable.ic_plus, "Ouvrir l'image dans un nouvel onglet", null, () -> openTab(link, true));
            s.row(R.drawable.ic_down, "Télécharger l'image", null, () -> download(link, baseUA, null, null));
            s.row(R.drawable.ic_copy, "Copier l'adresse de l'image", null, () -> copy(link));
        } else {
            s.row(R.drawable.ic_plus, "Ouvrir dans un nouvel onglet", null, () -> openTab(link, true));
            s.row(R.drawable.ic_tabs, "Ouvrir en arrière-plan", null, () -> { openTab(link, false); toast("Ouvert en arrière-plan"); });
            s.row(R.drawable.ic_copy, "Copier le lien", null, () -> copy(link));
        }
        s.row(R.drawable.ic_share, "Partager", null, () -> share(link, null));
        s.show();
    }

    void openExternal(WebView view, String u) {
        try {
            Intent i = Intent.parseUri(u, Intent.URI_INTENT_SCHEME);
            i.addCategory(Intent.CATEGORY_BROWSABLE);
            i.setComponent(null); i.setSelector(null);
            try { startActivity(i); }
            catch (Exception e) {
                String fb = i.getStringExtra("browser_fallback_url");
                if (fb != null && fb.startsWith("http")) view.loadUrl(fb); else toast("Aucune application pour ouvrir ce lien");
            }
        } catch (Exception e) { toast("Lien non pris en charge"); }
    }

    void download(String u, String ua, String disposition, String mime) {
        try {
            if (u.startsWith("blob:") || u.startsWith("data:")) { toast("Ce type de téléchargement n'est pas pris en charge"); return; }
            String name = URLUtil.guessFileName(u, disposition, mime);
            DownloadManager.Request r = new DownloadManager.Request(Uri.parse(u));
            if (mime != null) r.setMimeType(mime);
            String cookies = CookieManager.getInstance().getCookie(u);
            if (cookies != null) r.addRequestHeader("Cookie", cookies);
            r.addRequestHeader("User-Agent", ua == null ? baseUA : ua);
            r.setTitle(name);
            r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name);
            ((DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE)).enqueue(r);
            toast("Téléchargement : " + name);
        } catch (Exception e) { toast("Téléchargement impossible"); }
    }

    @SuppressWarnings("deprecation")
    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == 7 && fileCb != null) { fileCb.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res, data)); fileCb = null; }
    }

    @SuppressWarnings("deprecation")
    void showCustom(View v, WebChromeClient.CustomViewCallback cb) {
        if (customView != null) { cb.onCustomViewHidden(); return; }
        customView = v; customCb = cb;
        fullHost.addView(v, new FrameLayout.LayoutParams(-1, -1));
        fullHost.setVisibility(View.VISIBLE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    void hideCustom() {
        if (customView == null) return;
        fullHost.removeView(customView);
        if (intro == null) fullHost.setVisibility(View.GONE);
        customView = null;
        if (customCb != null) customCb.onCustomViewHidden();
        customCb = null;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        applyTheme();
    }

    // ================= Barre d'adresse =================
    static String host(String u) {
        try { String h = Uri.parse(u).getHost(); return h == null ? u : h.replaceFirst("^www\\.", ""); } catch (Exception e) { return u; }
    }

    void showUrl() {
        if (url == null || url.hasFocus()) return;
        WebView w = web();
        String u = w == null ? null : w.getUrl();
        boolean local = u == null || u.startsWith(ASSETS);
        url.setText(local ? "" : host(u));
        url.setHint(u != null && u.startsWith(SETTINGS) ? "Réglages" : "Recherche ou adresse");
        lockIcon.setImageResource(local ? R.drawable.ic_shield : R.drawable.ic_lock);
        lockIcon.setColorFilter(local ? th.ac : u.startsWith("https") ? th.dim : Color.parseColor("#ff8a8a"));
    }

    String resolve(String q) {
        q = q.trim();
        if (q.matches("(?i)^[a-z][\\w+.-]*://.*") || q.startsWith("about:")) return q;
        if (q.matches("(?i)^(localhost|[\\w-]+(\\.[\\w-]+)+)(:\\d+)?(/.*)?$") && !q.contains(" ")) return "https://" + q;
        return engine()[2] + Uri.encode(q);
    }

    String[] engine() {
        String id = store.str("engine", "duckduckgo");
        for (String[] e : ENGINES) if (e[0].equals(id)) return e;
        return ENGINES[0];
    }

    void navigate(String text) {
        WebView w = web();
        if (w == null) return;
        hideSuggestions();
        w.loadUrl(resolve(text));
        url.clearFocus();
        hideKeyboard(url);
        w.requestFocus();
    }

    void hideKeyboard(View v) { ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(v.getWindowToken(), 0); }

    // ---- Suggestions pendant la saisie : favoris et historique (sur le téléphone), puis DuckDuckGo ----
    int sugSeq = 0;

    void suggest(String q) {
        final int seq = ++sugSeq;
        final String text = q.trim();
        if (text.isEmpty()) { hideSuggestions(); return; }
        // 1. favoris et historique, immédiatement
        LinkedHashMap<String, String[]> local = new LinkedHashMap<>();   // url → {titre, type}
        String low = text.toLowerCase(Locale.ROOT);
        for (String key : new String[] { "bookmarks", "history" }) {
            JSONArray a = store.list(key);
            for (int i = 0; i < a.length() && local.size() < 3; i++) {
                JSONObject o = a.optJSONObject(i);
                String u = o.optString("u"), t = o.optString("t");
                if (!local.containsKey(u) && (u.toLowerCase(Locale.ROOT).contains(low) || t.toLowerCase(Locale.ROOT).contains(low))) local.put(u, new String[] { t, key });
            }
        }
        renderSuggestions(text, local, new ArrayList<>());
        if (!store.bool("suggest", true) || text.length() > 80 || text.matches("(?i)^[a-z][\\w+.-]*://.*")) return;
        // 2. suggestions du moteur, en arrière-plan (la plus récente frappe gagne)
        ui.postDelayed(() -> {
            if (seq != sugSeq) return;
            bg.execute(() -> {
                List<String> remote = new ArrayList<>();
                try {
                    HttpURLConnection c = (HttpURLConnection) new URL("https://duckduckgo.com/ac/?type=list&q=" + Uri.encode(text)).openConnection();
                    c.setConnectTimeout(3000); c.setReadTimeout(3000);
                    try (InputStream in = c.getInputStream(); Scanner sc = new Scanner(in, "UTF-8").useDelimiter("\\A")) {
                        JSONArray arr = new JSONArray(sc.hasNext() ? sc.next() : "[]").optJSONArray(1);
                        for (int i = 0; arr != null && i < arr.length() && remote.size() < 5; i++) { String sgg = arr.optString(i); if (!sgg.equalsIgnoreCase(text)) remote.add(sgg); }
                    }
                } catch (Exception ignored) { }
                ui.post(() -> { if (seq == sugSeq && url.hasFocus()) renderSuggestions(text, local, remote); });
            });
        }, 120);
    }

    void renderSuggestions(String text, Map<String, String[]> local, List<String> remote) {
        sugBox.removeAllViews();
        List<View> rows = new ArrayList<>();
        for (String s : remote) rows.add(sugRow(R.drawable.ic_search, s, null, () -> navigate(s), () -> { url.setText(s); url.setSelection(s.length()); }));
        for (Map.Entry<String, String[]> e : local.entrySet()) {
            String u = e.getKey(), t = TextUtils.isEmpty(e.getValue()[0]) ? host(u) : e.getValue()[0];
            rows.add(sugRow(e.getValue()[1].equals("bookmarks") ? R.drawable.ic_star : R.drawable.ic_history, t, host(u), () -> navigate(u), null));
        }
        // le plus pertinent au plus près de la barre (en haut ou en bas selon sa place)
        if (barTop()) for (View r : rows) sugBox.addView(r);
        else for (int i = rows.size() - 1; i >= 0; i--) sugBox.addView(rows.get(i));
        sugBox.setVisibility(rows.isEmpty() ? View.GONE : View.VISIBLE);
    }

    View sugRow(int icon, String title, String sub, Runnable go, Runnable fill) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(18), 0, dp(6), 0);
        row.setMinimumHeight(dp(50));
        TypedValue tv = new TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
        row.setBackgroundResource(tv.resourceId);
        ImageView ic = new ImageView(this);
        ic.setImageResource(icon);
        ic.setColorFilter(th.dim);
        row.addView(ic, new LinearLayout.LayoutParams(dp(18), dp(18)));
        LinearLayout txt = new LinearLayout(this);
        txt.setOrientation(LinearLayout.VERTICAL);
        txt.setPadding(dp(16), 0, 0, 0);
        TextView a = new TextView(this);
        a.setText(title); a.setTextColor(th.tx); a.setTextSize(15); a.setSingleLine(true); a.setEllipsize(TextUtils.TruncateAt.END);
        txt.addView(a);
        if (sub != null) { TextView b = new TextView(this); b.setText(sub); b.setTextColor(th.dim); b.setTextSize(12); b.setSingleLine(true); txt.addView(b); }
        row.addView(txt, new LinearLayout.LayoutParams(0, -2, 1f));
        if (fill != null) {   // flèche : reprendre la suggestion dans le champ pour la compléter
            ImageButton f = iconButton(R.drawable.ic_arrow, "Compléter");
            f.setColorFilter(th.dim);
            f.setOnClickListener(v -> fill.run());
            row.addView(f);
        }
        row.setOnClickListener(v -> go.run());
        return row;
    }

    void hideSuggestions() { sugSeq++; sugBox.setVisibility(View.GONE); sugBox.removeAllViews(); }

    // ================= Pages locales : état transmis dans l'ancre, commandes reçues par des liens nx:… =================
    JSONObject state() {
        JSONObject o = new JSONObject();
        try {
            o.put("theme", th.id).put("themeName", Themes.name(th.id)).put("engine", engine()[1]).put("engineId", engine()[0]);
            o.put("anim", store.bool("anim", true)).put("blocked", Blocker.blocked).put("version", Updater.installed(this));
            o.put("shortcuts", store.shortcuts());
            o.put("musicStart", store.bool("musicStart", true)).put("adblock", adblock).put("suggest", store.bool("suggest", true));
            o.put("barTop", barTop()).put("launchAnim", store.bool("launchAnim", true));
            o.put("cookies3", store.bool("cookies3", false)).put("dark", store.bool("dark", false)).put("darkOk", WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)).put("zoom", store.num("zoom", 100));
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            o.put("notifs", nm == null || nm.areNotificationsEnabled());
            JSONObject m = new JSONObject();
            m.put("has", music.hasTracks()).put("playing", music.isPlaying()).put("title", music.title()).put("artist", music.artist()).put("theme", music.isThemeTrack());
            m.put("vol", music.volumePct()).put("index", music.trackIndex()).put("tracks", new JSONArray(music.trackNames()));
            o.put("music", m);
            JSONObject u = new JSONObject().put("checking", updChecking).put("error", updError);
            if (update != null) u.put("version", update.version).put("notes", update.notes);
            o.put("update", u);
            JSONArray themes = new JSONArray(), engines = new JSONArray();
            for (int i = 0; i < Themes.IDS.length; i++) themes.put(new JSONArray().put(Themes.IDS[i]).put(Themes.NAMES[i]));
            for (String[] e : ENGINES) engines.put(new JSONArray().put(e[0]).put(e[1]));
            o.put("themes", themes).put("engines", engines);
        } catch (Exception ignored) { }
        return o;
    }

    void refreshPages() {
        if (tabs.isEmpty()) return;
        String js = "window.nxState&&nxState(" + state() + ")";
        for (Tab t : tabs) { String u = t.wv.getUrl(); if (u != null && u.startsWith(ASSETS)) t.wv.evaluateJavascript(js, null); }
    }

    @Override public void onMusicChanged() { ui.post(this::refreshPages); }

    void handleNx(WebView view, Uri u) {
        String what = u.getSchemeSpecificPart();
        int q = what.indexOf('?');
        String cmd = q < 0 ? what : what.substring(0, q);
        Uri args = Uri.parse("nx://x" + (q < 0 ? "" : what.substring(q)));
        String a = args.getQueryParameter("v");
        switch (cmd) {
            case "search": { String s = args.getQueryParameter("q"); if (s != null && !s.trim().isEmpty()) view.loadUrl(resolve(s)); break; }
            case "open": { String s = args.getQueryParameter("u"); if (s != null && s.startsWith("http")) view.loadUrl(s); break; }
            case "theme": setTheme(args.getQueryParameter("id"), true); break;
            case "music": if ("next".equals(args.getQueryParameter("op"))) music.next(); else music.toggle(); break;
            case "track": try { music.playTrack(Integer.parseInt(args.getQueryParameter("i"))); } catch (Exception ignored) { } break;
            case "vol": try { music.setVolume(Integer.parseInt(a)); } catch (Exception ignored) { } break;
            case "set": setOption(args.getQueryParameter("k"), a); break;
            case "add": {
                String t = args.getQueryParameter("t"), s = args.getQueryParameter("u");
                if (s != null && !s.trim().isEmpty()) {
                    String link = resolve(s);
                    if (link.startsWith("http")) { JSONArray arr = store.shortcuts(); Store.add(arr, t == null || t.trim().isEmpty() ? host(link) : t.trim(), link); store.list("shortcuts", arr); }
                }
                refreshPages();
                break;
            }
            case "del": {
                try { int i = Integer.parseInt(args.getQueryParameter("i")); JSONArray arr = store.shortcuts(); arr.remove(i); store.list("shortcuts", arr); } catch (Exception ignored) { }
                refreshPages();
                break;
            }
            case "update": checkUpdate(true); break;
            case "install": install(update); break;
            case "clear": clearData(); break;
            case "notifs": askNotifications(); break;
            case "defaultBrowser": askDefaultBrowser(); break;
            case "menu": showMenu(); break;
            case "settings": openSettings(); break;
        }
    }

    void setOption(String k, String v) {
        if (k == null || v == null) return;
        boolean on = "1".equals(v);
        switch (k) {
            case "anim": case "musicStart": case "suggest": case "launchAnim": store.put(k, on); break;
            case "barTop": store.put(k, on); placeBar(); applyTheme(); break;
            case "adblock": adblock = Blocker.on = on; store.put(k, on); break;
            case "dark": case "cookies3": store.put(k, on); for (Tab t : tabs) applySiteSettings(t.wv); break;
            case "zoom": try { store.put("zoom", Math.max(50, Math.min(200, Integer.parseInt(v)))); } catch (Exception ignored) { } for (Tab t : tabs) applySiteSettings(t.wv); break;
            case "engine": for (String[] e : ENGINES) if (e[0].equals(v)) store.put("engine", v); break;
            default: return;
        }
        refreshPages();
    }

    void openSettings() {
        for (int i = 0; i < tabs.size(); i++) { String u = tabs.get(i).wv.getUrl(); if (u != null && u.startsWith(SETTINGS)) { select(i); refreshPages(); return; } }
        openTab(SETTINGS, true);
    }

    void askNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED && shouldShowRequestPermissionRationale("android.permission.POST_NOTIFICATIONS")) {
            requestPermissions(new String[] { "android.permission.POST_NOTIFICATIONS" }, 3);
            return;
        }
        try { startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName())); }
        catch (Exception e) { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))); }
    }

    void askDefaultBrowser() {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                RoleManager rm = (RoleManager) getSystemService(ROLE_SERVICE);
                if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_BROWSER)) {
                    if (rm.isRoleHeld(RoleManager.ROLE_BROWSER)) { toast("Nitroxyde est déjà ton navigateur par défaut"); return; }
                    startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_BROWSER), 9);
                    return;
                }
            }
            startActivity(new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS));
        } catch (Exception e) { toast("Ouvre Paramètres > Applications > Applications par défaut"); }
    }

    // ================= Intro des thèmes spéciaux (la même que sur PC) =================
    @SuppressWarnings("SetJavaScriptEnabled")
    void playIntro(String id) { playIntro(id, "intro.html"); }

    /** Animation plein écran : intro d'un thème spécial, ou animation de lancement (fondu final transparent vers le navigateur) */
    @SuppressWarnings("SetJavaScriptEnabled")   // page locale de l'appli
    void playIntro(String id, String file) {
        endIntro();
        boolean launch = file.equals("launch.html");
        intro = new WebView(this);
        intro.setBackgroundColor(launch ? 0xFF04050A : Color.BLACK);
        fullHost.setBackgroundColor(launch ? 0xFF04050A : Color.BLACK);
        intro.getSettings().setJavaScriptEnabled(true);
        final WebView me = intro;
        intro.setWebChromeClient(new WebChromeClient() {
            @Override public void onReceivedTitle(WebView view, String title) {
                if ("out".equals(title) && view == intro) { view.setBackgroundColor(Color.TRANSPARENT); fullHost.setBackgroundColor(Color.TRANSPARENT); applyTheme(); }
                if ("fin".equals(title) && view == intro) endIntro();
            }
        });
        fullHost.addView(intro, new FrameLayout.LayoutParams(-1, -1));
        fullHost.setVisibility(View.VISIBLE);
        if (launch) { getWindow().setStatusBarColor(0xFF04050A); getWindow().setNavigationBarColor(0xFF04050A); getWindow().getDecorView().setSystemUiVisibility(0); }
        intro.loadUrl(ASSETS + "shared/" + file + "#" + Uri.encode(id));
        ui.postDelayed(() -> { if (intro == me) endIntro(); }, launch ? 14000 : 9000);   // sécurité : l'animation se met en pause si l'appareil a un à-coup
    }

    void endIntro() {
        if (intro == null) return;
        WebView v = intro;
        intro = null;
        v.animate().alpha(0).setDuration(250).withEndAction(() -> {
            fullHost.removeView(v); v.destroy();
            if (customView == null && intro == null) { fullHost.setVisibility(View.GONE); fullHost.setBackgroundColor(Color.BLACK); }
        }).start();
        applyTheme();
    }

    // ================= Menu ⋮ : panneau aux couleurs du thème =================
    void showMenu() {
        WebView w = web();
        String u = w == null ? null : w.getUrl();
        boolean webPage = u != null && u.startsWith("http");
        Tab t = cur >= 0 ? tabs.get(cur) : null;
        Sheet s = new Sheet(this);

        // Actions rapides
        LinearLayout q = s.hrow(false);
        q.setPadding(dp(10), dp(2), dp(10), dp(12));
        boolean saved = webPage && store.isBookmarked(u);
        q.addView(quick(s, R.drawable.ic_plus, "Nouvel onglet", true, false, () -> openTab(NEWTAB, true)), new LinearLayout.LayoutParams(0, -2, 1f));
        q.addView(quick(s, R.drawable.ic_star, saved ? "En favori" : "Favori", webPage, saved, () -> toast(store.toggleBookmark(w.getTitle(), u) ? "Ajouté aux favoris" : "Retiré des favoris")), new LinearLayout.LayoutParams(0, -2, 1f));
        q.addView(quick(s, R.drawable.ic_share, "Partager", webPage, false, () -> share(u, w.getTitle())), new LinearLayout.LayoutParams(0, -2, 1f));
        q.addView(quick(s, R.drawable.ic_search, "Dans la page", webPage, false, this::openFind), new LinearLayout.LayoutParams(0, -2, 1f));

        // Mise à jour disponible : bandeau mis en avant
        if (update != null) {
            Updater.Info i = update;
            LinearLayout b = s.rowView(R.drawable.ic_update, "Nitroxyde " + i.version + " est disponible", "Touche pour voir les nouveautés", null, () -> { s.dismiss(); offerUpdate(i); });
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(dp(18));
            g.setColor(withAlpha(th.ac, 40));
            g.setStroke(dp(1), withAlpha(th.ac, 90));
            GradientDrawable mask = new GradientDrawable();
            mask.setCornerRadius(dp(18));
            mask.setColor(Color.WHITE);
            b.setBackground(s.ripple(g, mask));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.setMargins(dp(14), 0, dp(14), dp(8));
            s.add(b, lp);
        }

        // Thèmes : pastilles d'aperçu
        s.section("Thème");
        LinearLayout tr = s.hrow(false);
        tr.setPadding(dp(10), 0, dp(10), dp(6));
        for (int i = 0; i < Themes.IDS.length; i++) tr.addView(swatch(s, Themes.IDS[i], Themes.NAMES[i]), new LinearLayout.LayoutParams(0, -2, 1f));

        // Musique
        if (music.hasTracks()) {
            LinearLayout ctl = new LinearLayout(this);
            boolean playing = music.isPlaying();
            ImageButton pp = iconButton(playing ? R.drawable.ic_pause : R.drawable.ic_play, playing ? "Pause" : "Lecture");
            pp.setColorFilter(th.tx);
            final boolean[] st = { playing };
            pp.setOnClickListener(x -> { buzz(x); music.toggle(); st[0] = !st[0]; pp.setImageResource(st[0] ? R.drawable.ic_pause : R.drawable.ic_play); });
            ctl.addView(pp);
            if (!music.isThemeTrack()) {
                ImageButton nx = iconButton(R.drawable.ic_next, "Piste suivante");
                nx.setColorFilter(th.tx);
                nx.setOnClickListener(x -> { buzz(x); music.next(); });
                ctl.addView(nx);
            }
            s.add(s.rowView(R.drawable.ic_music, music.title(), music.isThemeTrack() ? "Musique du thème" : "Musique · " + music.artist(), ctl, null));
        }

        s.divider();
        s.row(R.drawable.ic_star, "Favoris", null, () -> showSaved("bookmarks", "Favoris"));
        s.row(R.drawable.ic_history, "Historique", null, () -> showSaved("history", "Historique"));
        s.row(R.drawable.ic_down, "Téléchargements", null, () -> { try { startActivity(new Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)); } catch (Exception e) { toast("Ouvre l'appli Fichiers puis Téléchargements"); } });
        if (webPage && t != null) {
            s.toggle(R.drawable.ic_desktop, "Version pour ordinateur", null, t.desktop, on -> {
                t.desktop = on;
                w.getSettings().setUserAgentString(on ? baseUA.replaceAll("\\(Linux; Android[^)]*\\)", "(X11; Linux x86_64)").replace(" Mobile", "").replaceAll(host(u).endsWith("whatsapp.com") ? " Nitroxyde/\\S+" : "$^", "") : baseUA);   // WhatsApp Web refuse tout nom ajouté après « Chrome »
                w.reload();
            });
            s.row(R.drawable.ic_install, "Installer l'appli", "Sur l'écran d'accueil, en plein écran", () -> WebApps.install(this, w, t.icon));
            s.row(R.drawable.ic_home, "Ajouter au nouvel onglet", null, () -> { JSONArray a = store.shortcuts(); Store.add(a, TextUtils.isEmpty(w.getTitle()) ? host(u) : w.getTitle(), u); store.list("shortcuts", a); toast("Ajouté au nouvel onglet"); });
        }
        s.toggle(R.drawable.ic_up, "Barre d'adresse en haut", "Sinon, en bas de l'écran", barTop(), on -> setOption("barTop", on ? "1" : "0"));
        s.toggle(R.drawable.ic_shield, "Bloquer pubs et traceurs", Blocker.blocked > 0 ? String.format(Locale.FRANCE, "%,d bloqués jusqu'ici", Blocker.blocked) : null, adblock, on -> {
            setOption("adblock", on ? "1" : "0");
            WebView x = web();
            String xu = x == null ? null : x.getUrl();
            if (xu != null && xu.startsWith("http")) x.reload();
        });
        if (adblock && webPage) {   // un site s'affiche mal : on coupe le bloqueur seulement ici
     String site = Filters.root(Blocker.host(Uri.parse(u)));
     s.toggle(R.drawable.ic_shield, "Bloquer sur " + site, "À couper si ce site s'affiche mal", Blocker.active(site), on -> {
         java.util.Set<String> o = new java.util.TreeSet<>(Blocker.off);
  if (on) o.remove(site); else o.add(site);
         o.remove("");
         store.put("adblockOff", TextUtils.join(" ", o));
         Blocker.readOff(store);
  w.reload();
            });
        }
        s.row(R.drawable.ic_settings, "Réglages", null, this::openSettings);
        s.show();
    }

    /** Action rapide du menu : grosse icône et petit libellé */
    View quick(Sheet s, int icon, String label, boolean enabled, boolean active, Runnable r) {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setGravity(Gravity.CENTER_HORIZONTAL);
        FrameLayout tile = new FrameLayout(this);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(18));
        g.setColor(active ? withAlpha(th.ac, 55) : withAlpha(th.tx, 15));
        GradientDrawable mask = new GradientDrawable();
        mask.setCornerRadius(dp(18));
        mask.setColor(Color.WHITE);
        tile.setBackground(s.ripple(g, mask));
        ImageView ic = new ImageView(this);
        ic.setImageResource(icon);
        ic.setColorFilter(active ? th.ac : th.tx);
        tile.addView(ic, new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
        v.addView(tile, new LinearLayout.LayoutParams(dp(60), dp(52)));
        TextView l = new TextView(this);
        l.setText(label);
        l.setTextColor(th.dim);
        l.setTextSize(12);
        l.setSingleLine(true);
        l.setPadding(0, dp(6), 0, 0);
        v.addView(l);
        if (!enabled) v.setAlpha(.35f);
        else tile.setOnClickListener(x -> { buzz(x); s.dismiss(); r.run(); });
        return v;
    }

    /** Pastille d'aperçu d'un thème (fond, barre et accent du thème) */
    View swatch(Sheet s, String id, String name) {
        Themes t = Themes.get(id);
        boolean on = id.equals(th.id);
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setGravity(Gravity.CENTER_HORIZONTAL);
        v.setPadding(0, dp(4), 0, dp(4));
        FrameLayout ring = new FrameLayout(this);
        GradientDrawable rg = new GradientDrawable();
        rg.setShape(GradientDrawable.OVAL);
        rg.setStroke(dp(2), on ? th.ac : Color.TRANSPARENT);
        ring.setBackground(rg);
        ring.setPadding(dp(4), dp(4), dp(4), dp(4));
        View dot = new View(this);
        GradientDrawable dg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[] { t.bar, t.bg, withAlpha(t.ac, 150) });
        dg.setShape(GradientDrawable.OVAL);
        dg.setStroke(dp(1.5f), t.special ? t.ac : withAlpha(t.tx, 60));
        dot.setBackground(dg);
        ring.addView(dot, new FrameLayout.LayoutParams(-1, -1));
        if (on) {
            ImageView ck = new ImageView(this);
            ck.setImageResource(R.drawable.ic_check);
            ck.setColorFilter(t.special ? t.ac : t.tx);
            FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER);
            ring.addView(ck, cp);
        }
        v.addView(ring, new LinearLayout.LayoutParams(dp(52), dp(52)));
        TextView l = new TextView(this);
        l.setText(name.split(" ·")[0]);
        l.setTextColor(on ? th.tx : th.dim);
        l.setTextSize(12);
        l.setSingleLine(true);
        l.setPadding(0, dp(6), 0, 0);
        v.addView(l);
        v.setOnClickListener(x -> { buzz(x); s.dismiss(); if (!on) ui.postDelayed(() -> setTheme(id, true), 200); });
        return v;
    }

    void showSaved(String key, String title) {
        JSONArray a = store.list(key);
        if (a.length() == 0) { toast(key.equals("bookmarks") ? "Aucun favori pour l'instant" : "Historique vide"); return; }
        int n = Math.min(a.length(), 200);
        boolean bm = key.equals("bookmarks");
        Sheet s = new Sheet(this).header(null, title, a.length() + (bm ? " favori" : " page") + (a.length() > 1 ? "s" : ""));
        for (int i = 0; i < n; i++) {
            JSONObject o = a.optJSONObject(i);
            String u = o.optString("u"), t = o.optString("t");
            s.row(bm ? R.drawable.ic_star : R.drawable.ic_history, TextUtils.isEmpty(t) ? host(u) : t, host(u), () -> { WebView w = web(); if (w != null) w.loadUrl(u); });
        }
        if (!bm) s.buttons("Tout effacer", () -> { store.list("history", new JSONArray()); toast("Historique effacé"); }, null, null);
        s.show();
    }

    void clearData() {
        new Sheet(this).header(null, "Effacer les données de navigation ?", null)
                .text("Historique, cookies, cache et données des sites. Tes favoris, raccourcis et réglages sont conservés.")
                .buttons("Annuler", null, "Effacer", () -> {
            store.list("history", new JSONArray());
            CookieManager.getInstance().removeAllCookies(null);
            WebStorage.getInstance().deleteAllData();
            for (Tab t : tabs) { t.wv.clearCache(true); t.wv.clearHistory(); }
            toast("Données effacées");
        }).show();
    }

    void openFind() {
        findBar.setVisibility(View.VISIBLE);
        findText.setText("");
        findCount.setText("");
        findText.requestFocus();
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(findText, InputMethodManager.SHOW_IMPLICIT);
    }
    void closeFind() {
        if (findBar.getVisibility() != View.VISIBLE) return;
        findBar.setVisibility(View.GONE);
        WebView w = web(); if (w != null) w.clearMatches();
        hideKeyboard(findText);
    }

    void share(String u, String title) {
        Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, u);
        if (title != null) i.putExtra(Intent.EXTRA_SUBJECT, title);
        startActivity(Intent.createChooser(i, "Partager"));
    }
    void copy(String s) {
        ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("lien", s));
        if (Build.VERSION.SDK_INT < 33) toast("Lien copié");   // Android 13+ affiche déjà sa propre confirmation
    }
    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    // ================= Mises à jour =================
    /** Vérifie en ligne (au plus une fois par heure, sauf demande) ; à l'ouverture, propose la nouvelle version une fois */
    void checkUpdate(boolean manual) {
        long last = store.num("updCheck", 0) * 1000L;
        if (updChecking || (!manual && System.currentTimeMillis() - last < 3600 * 1000L && update == null)) return;
        if (!manual && update != null) return;   // déjà trouvée : le menu et les réglages la proposent
        updChecking = true; updError = "";
        refreshPages();
        bg.execute(() -> {
            Updater.Info i = null; String err = "";
            try { i = Updater.fetch(this); } catch (Exception e) { err = "Vérification impossible (hors ligne ?)"; }
            final Updater.Info found = i; final String error = err;
            ui.post(() -> {
                updChecking = false; updError = error; update = found;
                if (error.isEmpty()) store.put("updCheck", (int) (System.currentTimeMillis() / 1000));
                refreshPages();
                if (manual && found == null) toast(error.isEmpty() ? "Nitroxyde est à jour (" + Updater.installed(this) + ")" : error);
                if (found != null && (manual || !found.version.equals(store.str("updOffered", "")))) { store.put("updOffered", found.version); offerUpdate(found); }
            });
        });
    }

    /** Nouvelle version : panneau avec l'icône, les nouveautés en liste et la taille du téléchargement */
    void offerUpdate(Updater.Info i) {
        if (isFinishing() || downloading || i == null) return;
        if (splash != null) { pendingOffer = i; return; }
        Sheet s = new Sheet(this);
        s.header(appIcon(), "Nouvelle version disponible", "Nitroxyde " + i.version + " · tu as la " + Updater.installed(this));
        List<String> pts = Updater.points(i.notes);
        if (!pts.isEmpty()) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(16), dp(12), dp(16), dp(12));
            GradientDrawable cg = new GradientDrawable();
            cg.setCornerRadius(dp(18));
            cg.setColor(th.field);
            cg.setStroke(dp(1), withAlpha(th.tx, 16));
            card.setBackground(cg);
            TextView nh = new TextView(this);
            nh.setText("Nouveautés");
            nh.setTextColor(th.ac);
            nh.setTextSize(12.5f);
            nh.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            nh.setPadding(0, 0, 0, dp(6));
            card.addView(nh);
            for (String p : pts) {
                LinearLayout row = new LinearLayout(this);
                row.setPadding(0, dp(3), 0, dp(3));
                View dot = new View(this);
                GradientDrawable dg = new GradientDrawable();
                dg.setShape(GradientDrawable.OVAL);
                dg.setColor(th.ac);
                dot.setBackground(dg);
                LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(dp(6), dp(6));
                dl.setMargins(0, dp(8), dp(12), 0);
                row.addView(dot, dl);
                TextView tv = new TextView(this);
                tv.setText(p);
                tv.setTextColor(th.tx);
                tv.setTextSize(14.5f);
                tv.setLineSpacing(0, 1.12f);
                row.addView(tv, new LinearLayout.LayoutParams(0, -2, 1f));
                card.addView(row);
            }
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-1, -2);
            cl.setMargins(dp(18), 0, dp(18), dp(12));
            s.add(card, cl);
        }
        s.add(infoLine(R.drawable.ic_shield, Math.max(1, Math.round(i.size / 1048576f)) + " Mo · installée par-dessus : onglets, favoris et réglages conservés"));
        s.buttons("Plus tard", null, "Mettre à jour", () -> install(i));
        s.show();
    }

    /** Petite ligne d'information avec icône */
    View infoLine(int icon, String text) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(22), 0, dp(22), dp(10));
        ImageView ic = new ImageView(this);
        ic.setImageResource(icon);
        ic.setColorFilter(th.dim);
        LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(dp(15), dp(15));
        il.rightMargin = dp(10);
        row.addView(ic, il);
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(th.dim);
        tv.setTextSize(12.5f);
        row.addView(tv, new LinearLayout.LayoutParams(0, -2, 1f));
        return row;
    }

    boolean canInstall() { return getPackageManager().canRequestPackageInstalls(); }

    /** Télécharge l'APK, vérifie son empreinte SHA-256, puis ouvre l'installateur d'Android */
    void install(Updater.Info i) {
        if (i == null) { checkUpdate(true); return; }
        if (downloading) return;
        if (!canInstall()) {   // Android demande une fois l'accord « installer des applis inconnues » pour Nitroxyde
            new Sheet(this).header(appIcon(), "Une autorisation, une seule fois", null)
                    .text("Pour s'installer lui-même, Nitroxyde a besoin de l'option « Autoriser cette source ». Active-la sur l'écran suivant puis reviens : la mise à jour continuera toute seule.")
                    .buttons("Annuler", null, "Continuer", () -> {
                awaitingInstallPermission = i;
                try { startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName()))); }
                catch (Exception e) { awaitingInstallPermission = null; openTab(SITE + "/telecharger#android", true); }
            }).show();
            return;
        }
        String name = "Nitroxyde-" + i.version.replaceAll("[^\\d.]", "") + ".apk";
        File dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), file = new File(dir, name);
        if (dir != null) { File[] old = dir.listFiles(); if (old != null) for (File f : old) if (f.getName().startsWith("Nitroxyde-")) f.delete(); }   // anciennes versions

        DownloadManager dm = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
        DownloadManager.Request r = new DownloadManager.Request(Uri.parse(i.file));
        r.setTitle("Nitroxyde " + i.version);
        r.setDescription("Mise à jour de l'application");
        r.setMimeType("application/vnd.android.package-archive");
        r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE);
        r.setDestinationInExternalFilesDir(this, Environment.DIRECTORY_DOWNLOADS, name);
        final long id = dm.enqueue(r);
        downloading = true;

        // Panneau de progression aux couleurs du thème : barre animée, Mo reçus, vitesse
        Sheet dlg = new Sheet(this).cancelable(false);
        dlg.header(appIcon(), "Mise à jour en cours", "Nitroxyde " + i.version);
        FrameLayout track = new FrameLayout(this);
        GradientDrawable tg = new GradientDrawable();
        tg.setCornerRadius(dp(4));
        tg.setColor(withAlpha(th.tx, 26));
        track.setBackground(tg);
        track.setClipToOutline(true);
        View fill = new View(this);
        GradientDrawable fg = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[] { withAlpha(th.ac, 150), th.ac });
        fg.setCornerRadius(dp(4));
        fill.setBackground(fg);
        track.addView(fill, new FrameLayout.LayoutParams(-1, -1));
        fill.setPivotX(0);
        fill.setScaleX(.3f);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-1, dp(8));
        tl.setMargins(dp(22), dp(4), dp(22), dp(10));
        dlg.add(track, tl);
        // en attendant la taille : un segment qui va et vient
        ValueAnimator wait = ValueAnimator.ofFloat(-.3f, 1f);
        wait.setDuration(1100);
        wait.setRepeatCount(ValueAnimator.INFINITE);
        wait.addUpdateListener(an -> fill.setTranslationX((float) an.getAnimatedValue() * track.getWidth()));
        wait.start();
        TextView st = new TextView(this);
        st.setTextColor(th.dim);
        st.setTextSize(13);
        st.setPadding(dp(22), 0, dp(22), dp(6));
        st.setText("Connexion…");
        dlg.add(st);
        dlg.buttons("Annuler", () -> { wait.cancel(); dm.remove(id); downloading = false; }, null, null);
        dlg.onDismiss(wait::cancel);
        dlg.show();
        final long[] speed = { SystemClock.elapsedRealtime(), 0, 0 };   // instant, octets, vitesse lissée

        Runnable poll = new Runnable() {
            @Override public void run() {
                if (!downloading) return;
                int status = -1; long got = 0, total = i.size;
                try (Cursor c = dm.query(new DownloadManager.Query().setFilterById(id))) {
                    if (c != null && c.moveToFirst()) {
                        status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
                        got = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
                        long t = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
                        if (t > 0) total = t;
                    }
                } catch (Exception ignored) { }
                if (total > 0 && got > 0) {
                    if (wait.isRunning()) { wait.cancel(); fill.setTranslationX(0); }
                    fill.animate().scaleX(Math.min(1f, got / (float) total)).setDuration(380).start();
                    long now = SystemClock.elapsedRealtime();
                    if (now - speed[0] >= 900) { long bps = (got - speed[1]) * 1000 / Math.max(1, now - speed[0]); speed[2] = speed[2] == 0 ? bps : (speed[2] * 2 + bps) / 3; speed[0] = now; speed[1] = got; }
                    st.setText(String.format(Locale.FRANCE, "%.1f Mo sur %.1f Mo", got / 1048576f, total / 1048576f) + (speed[2] > 0 ? String.format(Locale.FRANCE, " · %.1f Mo/s", speed[2] / 1048576f) : ""));
                }
                if (status == DownloadManager.STATUS_SUCCESSFUL) {
                    st.setText("Vérification du fichier…");
                    fill.animate().scaleX(1).setDuration(200).start();
                    bg.execute(() -> {
                        boolean ok;
                        try { ok = Updater.sha256(file).equalsIgnoreCase(i.sha256); } catch (Exception e) { ok = false; }
                        final boolean valid = ok;
                        ui.post(() -> {
                            downloading = false;
                            dlg.dismiss();
                            if (!valid) { file.delete(); failUpdate("Le fichier téléchargé est incomplet ou altéré : il n'a pas été installé."); return; }
                            Uri apk = dm.getUriForDownloadedFile(id);
                            try {
                                startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(apk, "application/vnd.android.package-archive")
                                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK));
                            } catch (Exception e) { failUpdate("L'installateur d'Android n'a pas pu s'ouvrir."); }
                        });
                    });
                    return;
                }
                if (status == DownloadManager.STATUS_FAILED || status == -1) {   // échec, ou téléchargement supprimé depuis la notification
                    downloading = false; dlg.dismiss(); dm.remove(id);
                    failUpdate("Le téléchargement a échoué. Vérifie ta connexion.");
                    return;
                }
                ui.postDelayed(this, 400);
            }
        };
        ui.postDelayed(poll, 400);
    }

    void failUpdate(String why) {
        new Sheet(this).header(null, "Mise à jour impossible", null).text(why)
                .row(R.drawable.ic_down, "Télécharger depuis le site", "nitroxyde.fr/telecharger", () -> openTab(SITE + "/telecharger#android", true))
                .buttons("Fermer", null, "Réessayer", () -> install(update)).show();
    }
}
