package fr.nitroxyde.browser;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.app.NotificationManager;
import android.app.role.RoleManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Bitmap;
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
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MenuItem;
import android.view.SubMenu;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.GeolocationPermissions;
import android.webkit.PermissionRequest;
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
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import androidx.webkit.WebSettingsCompat;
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

    static final class Tab { WebView wv; String title = "Nouvel onglet"; boolean desktop; Bitmap icon, thumb; }

    Store store;
    Music music;
    Themes th;
    final List<Tab> tabs = new ArrayList<>();
    int cur = -1;
    volatile boolean adblock;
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
        if (store.bool("musicStart", false)) music.play();

        Updater.schedule(this);   // vérification en arrière-plan, même appli fermée
        if (Build.VERSION.SDK_INT >= 33 && !store.bool("notifAsked", false) && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            store.put("notifAsked", true);
            ui.postDelayed(() -> requestPermissions(new String[] { "android.permission.POST_NOTIFICATIONS" }, 3), 1500);
        }
    }   // la recherche de mise à jour se fait dans onResume (à chaque retour dans l'appli, au plus une fois par heure)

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
        FrameLayout pageArea = new FrameLayout(this);
        webHost = new FrameLayout(this);
        refresh = new SwipeRefreshLayout(this);
        refresh.addView(webHost, new ViewGroup.LayoutParams(-1, -1));
        refresh.setOnRefreshListener(() -> { WebView w = web(); if (w != null) { buzz(refresh); w.reload(); } else refresh.setRefreshing(false); });
        // seulement en haut d'une page web (pas sur le nouvel onglet ni les réglages)
        refresh.setOnChildScrollUpCallback((p, ch) -> { WebView w = web(); String u = w == null ? null : w.getUrl(); return u == null || u.startsWith(ASSETS) || w.getScrollY() > 0 || w.canScrollVertically(-1); });
        pageArea.addView(refresh, new FrameLayout.LayoutParams(-1, -1));
        sugBox = new LinearLayout(this);
        sugBox.setOrientation(LinearLayout.VERTICAL);
        sugBox.setPadding(0, dp(6), 0, dp(4));
        sugBox.setVisibility(View.GONE);
        sugBox.setElevation(dp(8));
        pageArea.addView(sugBox, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        root.addView(pageArea, new LinearLayout.LayoutParams(-1, 0, 1f));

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
        root.addView(findBar, new LinearLayout.LayoutParams(-1, dp(48)));

        // Chargement : fine ligne lumineuse au-dessus de la barre
        progress = new View(this);
        progress.setPivotX(0);
        progress.setScaleX(0);
        root.addView(progress, new LinearLayout.LayoutParams(-1, dp(2)));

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
                if (progress.getScaleX() > 0 && progress.getScaleX() < 1) w.stopLoading(); else w.reload();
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
        root.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        // Plein écran (vidéos) et intro des thèmes spéciaux : par-dessus tout
        top = new FrameLayout(this);
        top.addView(root, new FrameLayout.LayoutParams(-1, -1));
        fullHost = new FrameLayout(this);
        fullHost.setBackgroundColor(Color.BLACK);
        fullHost.setVisibility(View.GONE);
        top.addView(fullHost, new FrameLayout.LayoutParams(-1, -1));
        setContentView(top);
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
        sb.setCornerRadii(new float[] { dp(18), dp(18), dp(18), dp(18), 0, 0, 0, 0 });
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
        getWindow().setStatusBarColor(th.bg);
        getWindow().setNavigationBarColor(th.bar);
        getWindow().getDecorView().setSystemUiVisibility(th.light ? View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0);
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
        progress.setScaleX(0);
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

    AlertDialog.Builder dialog() {
        return new AlertDialog.Builder(this, th.light ? android.R.style.Theme_Material_Light_Dialog_Alert : android.R.style.Theme_Material_Dialog_Alert);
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
        if (baseUA == null) baseUA = s.getUserAgentString().replace("; wv", "").replaceAll("Version/\\d+\\.\\d+ ", "");
        s.setUserAgentString(baseUA);
        CookieManager.getInstance().setAcceptCookie(true);
        applySiteSettings(wv);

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
                    if (!adblock || req.isForMainFrame()) return null;
                    String sc = req.getUrl().getScheme();
                    return sc != null && sc.startsWith("http") ? Blocker.check(req.getUrl()) : null;
                }
                @Override public void onPageStarted(WebView view, String u, Bitmap favicon) {
                    if (view == web()) { progress.animate().cancel(); progress.setScaleX(.08f); progress.setAlpha(1); showUrl(); closeFind(); }
                }
                @Override public void onPageFinished(WebView view, String u) {
                    refresh.setRefreshing(false);
                    if (view == web()) ui.postDelayed(() -> { if (view == web()) captureThumb(cur); }, 900);
                    if (view == web()) { progress.animate().cancel(); progress.animate().scaleX(1).alpha(0).setDuration(300).withEndAction(() -> progress.setScaleX(0)).start(); showUrl(); }
                    if (u != null && u.startsWith("http")) store.addHistory(view.getTitle(), u);
                }
        });

        wv.setWebChromeClient(new WebChromeClient() {
                @Override public void onProgressChanged(WebView view, int p) { if (view == web() && p < 100) { progress.setAlpha(1); progress.animate().scaleX(Math.max(.08f, p / 100f)).setDuration(150).start(); } }
                @Override public void onReceivedIcon(WebView view, Bitmap icon) { t.icon = icon; }
                @Override public void onReceivedTitle(WebView view, String title) {
                    t.title = title;
                    String u = view.getUrl();
                    if (u != null && u.startsWith("http")) store.updateHistoryTitle(u, title);
                }
                @Override public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, Message resultMsg) {
                    if (!isUserGesture) return false;   // pop-ups ouvertes sans clic : bloquées
                    openTab(null, true, resultMsg);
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
        String[] items = image ? new String[] { "Ouvrir l'image dans un nouvel onglet", "Télécharger l'image", "Copier l'adresse de l'image", "Partager" }
                : new String[] { "Ouvrir dans un nouvel onglet", "Ouvrir en arrière-plan", "Copier le lien", "Partager" };
        dialog().setTitle(link.length() > 90 ? link.substring(0, 90) + "…" : link).setItems(items, (d, w) -> {
                if (w == 0) openTab(link, true);
                else if (w == 1) { if (image) download(link, baseUA, null, null); else { openTab(link, false); toast("Ouvert en arrière-plan"); } }
                else if (w == 2) copy(link);
                else share(link, null);
        }).show();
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
        // le plus pertinent en bas, au plus près du pouce et de la barre
        for (int i = rows.size() - 1; i >= 0; i--) sugBox.addView(rows.get(i));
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
            o.put("musicStart", store.bool("musicStart", false)).put("adblock", adblock).put("suggest", store.bool("suggest", true));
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
            case "anim": case "musicStart": case "suggest": store.put(k, on); break;
            case "adblock": adblock = on; store.put(k, on); break;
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
    void playIntro(String id) {
        endIntro();
        intro = new WebView(this);
        intro.setBackgroundColor(Color.BLACK);
        intro.getSettings().setJavaScriptEnabled(true);
        intro.setWebChromeClient(new WebChromeClient() {
                @Override public void onReceivedTitle(WebView view, String title) { if ("fin".equals(title)) endIntro(); }
        });
        fullHost.addView(intro, new FrameLayout.LayoutParams(-1, -1));
        fullHost.setVisibility(View.VISIBLE);
        intro.loadUrl(ASSETS + "shared/intro.html#" + id);
        ui.postDelayed(this::endIntro, 6500);
    }

    void endIntro() {
        if (intro == null) return;
        WebView v = intro;
        intro = null;
        v.animate().alpha(0).setDuration(250).withEndAction(() -> {
                fullHost.removeView(v); v.destroy();
                if (customView == null && intro == null) fullHost.setVisibility(View.GONE);
        }).start();
    }

    // ================= Menu =================
    void showMenu() {
        PopupMenu pm = new PopupMenu(this, menuBtn);
        Menu m = pm.getMenu();
        WebView w = web();
        String u = w == null ? null : w.getUrl();
        boolean webPage = u != null && u.startsWith("http");
        Tab t = cur >= 0 ? tabs.get(cur) : null;

        if (update != null) m.add(0, 40, 0, "Installer Nitroxyde " + update.version);
        m.add(0, 1, 0, "Nouvel onglet");
        if (webPage) m.add(0, 2, 0, store.isBookmarked(u) ? "Retirer des favoris" : "Ajouter aux favoris");
        m.add(0, 3, 0, "Favoris");
        m.add(0, 4, 0, "Historique");
        m.add(0, 5, 0, "Téléchargements");
        if (webPage) {
            m.add(0, 6, 0, "Rechercher dans la page");
            m.add(0, 7, 0, "Partager");
            m.add(0, 8, 0, "Version pour ordinateur").setCheckable(true).setChecked(t != null && t.desktop);
            m.add(0, 9, 0, "Ajouter au nouvel onglet");
        }
        if (music.hasTracks()) {
            SubMenu mu = m.addSubMenu(0, 0, 0, "Musique" + (music.isPlaying() ? " · " + music.title() : ""));
            mu.add(1, 20, 0, music.isPlaying() ? "Pause" : "Lecture");
            if (!music.isThemeTrack()) { mu.add(1, 21, 0, "Piste suivante"); mu.add(1, 23, 0, "Piste précédente"); }
        }
        SubMenu tm = m.addSubMenu(0, 0, 0, "Thème : " + Themes.name(th.id));
        for (int i = 0; i < Themes.IDS.length; i++) tm.add(2, 100 + i, 0, Themes.NAMES[i]).setCheckable(true).setChecked(Themes.IDS[i].equals(th.id));
        tm.setGroupCheckable(2, true, true);
        m.add(0, 31, 0, "Bloquer pubs et traceurs").setCheckable(true).setChecked(adblock);
        m.add(0, 35, 0, "Réglages");
        pm.setOnMenuItemClickListener(this::onMenu);
        pm.show();
    }

    boolean onMenu(MenuItem it) {
        int id = it.getItemId();
        WebView w = web();
        String u = w == null ? null : w.getUrl();
        if (id >= 100 && id < 100 + Themes.IDS.length) { setTheme(Themes.IDS[id - 100], true); return true; }
        switch (id) {
            case 1: openTab(NEWTAB, true); return true;
            case 2: toast(store.toggleBookmark(w.getTitle(), u) ? "Ajouté aux favoris" : "Retiré des favoris"); return true;
            case 3: showSaved("bookmarks", "Favoris"); return true;
            case 4: showSaved("history", "Historique"); return true;
            case 5: try { startActivity(new Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)); } catch (Exception e) { toast("Ouvre l'appli Fichiers puis Téléchargements"); } return true;
            case 6: openFind(); return true;
            case 7: share(u, w.getTitle()); return true;
            case 8: {
                Tab t = tabs.get(cur);
                t.desktop = !t.desktop;
                w.getSettings().setUserAgentString(t.desktop ? baseUA.replaceAll("\\(Linux; Android[^)]*\\)", "(X11; Linux x86_64)").replace(" Mobile", "") : baseUA);
                w.reload();
                return true;
            }
            case 9: { JSONArray a = store.shortcuts(); Store.add(a, TextUtils.isEmpty(w.getTitle()) ? host(u) : w.getTitle(), u); store.list("shortcuts", a); toast("Ajouté au nouvel onglet"); return true; }
            case 20: music.toggle(); return true;
            case 21: music.next(); return true;
            case 23: music.prev(); return true;
            case 31: setOption("adblock", adblock ? "0" : "1"); toast(adblock ? "Bloqueur activé" : "Bloqueur désactivé"); if (w != null) w.reload(); return true;
            case 35: openSettings(); return true;
            case 40: install(update); return true;
        }
        return false;
    }

    void showSaved(String key, String title) {
        JSONArray a = store.list(key);
        if (a.length() == 0) { toast(key.equals("bookmarks") ? "Aucun favori pour l'instant" : "Historique vide"); return; }
        int n = Math.min(a.length(), 200);
        String[] items = new String[n];
        for (int i = 0; i < n; i++) { JSONObject o = a.optJSONObject(i); String t = o.optString("t"); items[i] = (TextUtils.isEmpty(t) ? o.optString("u") : t) + "\n" + host(o.optString("u")); }
        AlertDialog.Builder b = dialog().setTitle(title).setItems(items, (d, i) -> { WebView w = web(); if (w != null) w.loadUrl(a.optJSONObject(i).optString("u")); });
        if (key.equals("history")) b.setNeutralButton("Tout effacer", (d, i) -> { store.list("history", new JSONArray()); toast("Historique effacé"); });
        b.setNegativeButton("Fermer", null).show();
    }

    void clearData() {
        dialog().setTitle("Effacer les données de navigation ?")
                .setMessage("Historique, cookies, cache et données des sites. Tes favoris, raccourcis et réglages sont conservés.")
                .setPositiveButton("Effacer", (d, i) -> {
                store.list("history", new JSONArray());
                CookieManager.getInstance().removeAllCookies(null);
                WebStorage.getInstance().deleteAllData();
                for (Tab t : tabs) { t.wv.clearCache(true); t.wv.clearHistory(); }
                toast("Données effacées");
        }).setNegativeButton("Annuler", null).show();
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

    void offerUpdate(Updater.Info i) {
        if (isFinishing() || downloading) return;
        dialog().setTitle("Nitroxyde " + i.version + " est disponible")
                .setMessage((i.notes.isEmpty() ? "" : i.notes + "\n\n") + "La mise à jour se télécharge (" + Math.max(1, Math.round(i.size / 1048576f)) + " Mo) puis s'installe par-dessus : tes onglets, favoris et réglages sont conservés.")
                .setPositiveButton("Mettre à jour", (d, w) -> install(i))
                .setNegativeButton("Plus tard", null).show();
    }

    boolean canInstall() { return getPackageManager().canRequestPackageInstalls(); }

    /** Télécharge l'APK, vérifie son empreinte SHA-256, puis ouvre l'installateur d'Android */
    void install(Updater.Info i) {
        if (i == null) { checkUpdate(true); return; }
        if (downloading) return;
        if (!canInstall()) {   // Android demande une fois l'accord « installer des applis inconnues » pour Nitroxyde
            dialog().setTitle("Une autorisation, une seule fois")
                    .setMessage("Pour s'installer lui-même, Nitroxyde a besoin de l'option « Autoriser cette source ». Active-la sur l'écran suivant puis reviens : la mise à jour continuera toute seule.")
                    .setPositiveButton("Continuer", (d, w) -> {
                    awaitingInstallPermission = i;
                    try { startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName()))); }
                    catch (Exception e) { awaitingInstallPermission = null; openTab(SITE + "/telecharger#android", true); }
            })
                    .setNegativeButton("Annuler", null).show();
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

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(24), dp(8), dp(24), dp(4));
        ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        pb.setMax(1000);
        pb.setIndeterminate(true);
        pb.setProgressTintList(ColorStateList.valueOf(th.ac));
        pb.setIndeterminateTintList(ColorStateList.valueOf(th.ac));
        TextView st = new TextView(this);
        st.setTextColor(th.light ? Color.DKGRAY : Color.LTGRAY);
        st.setTextSize(13);
        st.setPadding(0, dp(8), 0, 0);
        st.setText("Connexion…");
        box.addView(pb);
        box.addView(st);
        AlertDialog dlg = dialog().setTitle("Téléchargement de Nitroxyde " + i.version).setView(box).setCancelable(false)
                .setNegativeButton("Annuler", (d, w) -> { dm.remove(id); downloading = false; }).show();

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
                if (total > 0 && got > 0) { pb.setIndeterminate(false); pb.setProgress((int) (got * 1000 / total)); st.setText(String.format(Locale.FRANCE, "%.1f / %.1f Mo", got / 1048576f, total / 1048576f)); }
                if (status == DownloadManager.STATUS_SUCCESSFUL) {
                    st.setText("Vérification du fichier…");
                    pb.setIndeterminate(true);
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
        dialog().setTitle("Mise à jour impossible").setMessage(why)
                .setPositiveButton("Réessayer", (d, w) -> install(update))
                .setNeutralButton("Depuis le site", (d, w) -> openTab(SITE + "/telecharger#android", true))
                .setNegativeButton("Fermer", null).show();
    }
}
