package fr.nitroxyde.browser;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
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
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

/** Nitroxyde Browser pour Android : onglets, barre d'adresse en bas, thèmes, musique, bloqueur, nouvel onglet animé. */
public class MainActivity extends Activity implements Music.Listener {
    static final String ASSETS = "file:///android_asset/";
    static final String NEWTAB = ASSETS + "newtab.html";
    static final String[][] ENGINES = {
        { "duckduckgo", "DuckDuckGo", "https://duckduckgo.com/?q=" }, { "google", "Google", "https://www.google.com/search?q=" },
        { "brave", "Brave", "https://search.brave.com/search?q=" }, { "ecosia", "Ecosia", "https://www.ecosia.org/search?q=" },
        { "startpage", "Startpage", "https://www.startpage.com/do/search?q=" } };
    static final String SITE = "https://www.nitroxyde.fr";

    static final class Tab { WebView wv; String title = "Nouvel onglet"; boolean desktop; }

    Store store;
    Music music;
    Themes th;
    final List<Tab> tabs = new ArrayList<>();
    int cur = -1;
    volatile boolean adblock;
    String baseUA;

    LinearLayout root, bar, urlBox, findBar;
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
    final Handler ui = new Handler(Looper.getMainLooper());

    // ================= Cycle de vie =================
    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        store = new Store(this);
        adblock = store.bool("adblock", true);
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
        ui.postDelayed(this::checkUpdate, 4000);
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); handleIntent(i); }

    void handleIntent(Intent i) {
        if (i == null) return;
        String u = null;
 if (Intent.ACTION_VIEW.equals(i.getAction()) && i.getData() != null) u = i.getData().toString();
        else if (Intent.ACTION_WEB_SEARCH.equals(i.getAction())) { String q = i.getStringExtra("query"); if (q != null) u = resolve(q); }
        if (u != null) { openTab(u, true); i.setAction(null); }
    }

    @Override protected void onPause() {
 super.onPause();
        music.suspend(true);
 JSONArray a = new JSONArray();
        for (Tab t : tabs) { String u = t.wv.getUrl(); a.put(u == null || u.startsWith(ASSETS) ? NEWTAB : u); }
        store.list("tabs", a);
        store.put("tab", cur);
        CookieManager.getInstance().flush();
 for (Tab t : tabs) t.wv.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        for (Tab t : tabs) t.wv.onResume();
 music.suspend(false);
    }

    @Override protected void onDestroy() { music.destroy(); for (Tab t : tabs) t.wv.destroy(); super.onDestroy(); }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
 if (intro != null) { endIntro(); return; }
        if (customView != null) { hideCustom(); return; }
        if (findBar.getVisibility() == View.VISIBLE) { closeFind(); return; }
 if (url.hasFocus()) { url.clearFocus(); return; }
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

 webHost = new FrameLayout(this);
 root.addView(webHost, new LinearLayout.LayoutParams(-1, 0, 1f));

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
        findText.addTextChangedListener(new android.text.TextWatcher() {
     public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
     public void onTextChanged(CharSequence s, int a, int b, int c) { WebView w = web(); if (w != null) w.findAllAsync(s.toString()); }
     public void afterTextChanged(android.text.Editable e) { }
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

        bar = new LinearLayout(this);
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
        url.setHint("Rechercher ou saisir une adresse");
        url.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        url.setImeOptions(EditorInfo.IME_ACTION_GO);
 url.setSelectAllOnFocus(true);
        url.setPadding(dp(8), 0, dp(4), 0);
 url.setOnEditorActionListener((v, id, ev) -> {
     boolean go = id == EditorInfo.IME_ACTION_GO || (ev != null && ev.getKeyCode() == KeyEvent.KEYCODE_ENTER && ev.getAction() == KeyEvent.ACTION_DOWN);
     if (go && url.getText().toString().trim().length() > 0) { navigate(url.getText().toString()); return true; }
     return false;
        });
        url.setOnFocusChangeListener((v, has) -> { if (has) { WebView w = web(); String u = w == null ? null : w.getUrl(); url.setText(u == null || u.startsWith(ASSETS) ? "" : u); url.selectAll(); } else showUrl(); });
 urlBox.addView(url, new LinearLayout.LayoutParams(0, dp(44), 1f));
        reloadBtn = iconButton(R.drawable.ic_reload, "Actualiser");
 reloadBtn.setLayoutParams(new LinearLayout.LayoutParams(dp(38), dp(38)));
        reloadBtn.setPadding(dp(9), dp(9), dp(9), dp(9));
        reloadBtn.setOnClickListener(v -> { WebView w = web(); if (w == null) return; if (progress.getScaleX() > 0 && progress.getScaleX() < 1) w.stopLoading(); else w.reload(); });
        urlBox.addView(reloadBtn);
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(0, dp(44), 1f);
 ulp.setMargins(dp(2), 0, dp(6), 0);
        bar.addView(urlBox, ulp);

        tabsBtn = new TextView(this);
        tabsBtn.setGravity(Gravity.CENTER);
        tabsBtn.setTypeface(Typeface.DEFAULT_BOLD);
        tabsBtn.setTextSize(13);
 tabsBtn.setContentDescription("Onglets");
        tabsBtn.setOnClickListener(v -> showTabs());
        tabsBtn.setOnLongClickListener(v -> { openTab(NEWTAB, true); return true; });
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(dp(28), dp(28));
        tlp.setMargins(dp(8), 0, dp(8), 0);
        bar.addView(tabsBtn, tlp);

        menuBtn = iconButton(R.drawable.ic_menu, "Menu");
 menuBtn.setOnClickListener(v -> showMenu());
        bar.addView(menuBtn);
 root.addView(bar, new LinearLayout.LayoutParams(-1, -2));

 // Plein écran (vidéos) et intro des thèmes spéciaux : par-dessus tout
        FrameLayout top = new FrameLayout(this);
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
        GradientDrawable box = new GradientDrawable();
        box.setColor(th.field);
 box.setCornerRadius(dp(22));
        box.setStroke(dp(1), th.special ? withAlpha(th.ac, 110) : th.line);
        urlBox.setBackground(box);
        url.setTextColor(th.tx);
        url.setHintTextColor(th.dim);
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
 for (Tab t : tabs) t.wv.setBackgroundColor(th.bg);
        showUrl();
        refreshNewtabs();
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

    void load(WebView wv, String u) {
 if (u.startsWith(NEWTAB)) wv.loadUrl(NEWTAB + "#" + Uri.encode(state().toString()));
        else wv.loadUrl(u);
    }

    void select(int i) {
 if (i < 0 || i >= tabs.size()) return;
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

    /** Liste des onglets : toucher pour y aller, croix pour fermer */
    void showTabs() {
 AlertDialog[] dlg = new AlertDialog[1];
 LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(8), dp(8), dp(8), dp(8));
 for (int i = 0; i < tabs.size(); i++) {
     final int idx = i;
     Tab t = tabs.get(i);
     LinearLayout row = new LinearLayout(this);
     row.setOrientation(LinearLayout.HORIZONTAL);
     row.setGravity(Gravity.CENTER_VERTICAL);
     row.setPadding(dp(14), dp(6), dp(4), dp(6));
     GradientDrawable bg = new GradientDrawable();
     bg.setCornerRadius(dp(14));
     bg.setColor(i == cur ? withAlpha(th.ac, 40) : withAlpha(th.tx, 12));
     if (i == cur) bg.setStroke(dp(1), th.ac);
     row.setBackground(bg);
     LinearLayout txt = new LinearLayout(this);
     txt.setOrientation(LinearLayout.VERTICAL);
     TextView a = new TextView(this), b = new TextView(this);
     String u = t.wv.getUrl();
            boolean home = u == null || u.startsWith(ASSETS);
            a.setText(home ? "Nouvel onglet" : TextUtils.isEmpty(t.title) ? u : t.title);
     a.setTextColor(th.tx); a.setTextSize(15); a.setSingleLine(true); a.setEllipsize(TextUtils.TruncateAt.END);
     b.setText(home ? "Accueil Nitroxyde" : host(u));
     b.setTextColor(th.dim); b.setTextSize(12); b.setSingleLine(true); b.setEllipsize(TextUtils.TruncateAt.END);
     txt.addView(a); txt.addView(b);
     row.addView(txt, new LinearLayout.LayoutParams(0, -2, 1f));
     ImageButton x = iconButton(R.drawable.ic_close, "Fermer l'onglet");
     x.setColorFilter(th.dim);
     x.setOnClickListener(v -> { dlg[0].dismiss(); closeTab(idx); if (tabs.size() > 1) showTabs(); });
            row.addView(x);
     row.setOnClickListener(v -> { select(idx); dlg[0].dismiss(); });
     LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
     lp.setMargins(0, 0, 0, dp(6));
     list.addView(row, lp);
        }
        ScrollView sv = new ScrollView(this);
 sv.addView(list);
 AlertDialog.Builder b = dialog().setTitle(tabs.size() + (tabs.size() > 1 ? " onglets" : " onglet")).setView(sv)
     .setPositiveButton("Nouvel onglet", (d, w) -> openTab(NEWTAB, true));
 if (tabs.size() > 1) b.setNeutralButton("Tout fermer", (d, w) -> { while (tabs.size() > 1) closeTab(tabs.size() - 1); closeTab(0); });
        dlg[0] = b.show();
    }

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
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true);

        wv.setWebViewClient(new WebViewClient() {
     @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
  Uri u = req.getUrl();
         String sc = u.getScheme() == null ? "" : u.getScheme().toLowerCase();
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
  if (view == web()) { progress.setScaleX(.08f); progress.setAlpha(1); showUrl(); closeFind(); }
     }
     @Override public void onPageFinished(WebView view, String u) {
  if (view == web()) { progress.animate().alpha(0).setDuration(300).withEndAction(() -> progress.setScaleX(0)).start(); showUrl(); }
  if (u != null && u.startsWith("http")) store.addHistory(view.getTitle(), u);
     }
 });

 wv.setWebChromeClient(new WebChromeClient() {
     @Override public void onProgressChanged(WebView view, int p) { if (view == web() && p < 100) { progress.setAlpha(1); progress.animate().scaleX(Math.max(.08f, p / 100f)).setDuration(150).start(); } }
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
     if (u.startsWith("blob:") || u.startsWith("data:")) { toast("Ce type de téléchargement n'est pas encore pris en charge"); return; }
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
        boolean home = u == null || u.startsWith(ASSETS);
 url.setText(home ? "" : host(u));
        lockIcon.setImageResource(home ? R.drawable.ic_shield : R.drawable.ic_lock);
        lockIcon.setColorFilter(home ? th.ac : u.startsWith("https") ? th.dim : Color.parseColor("#ff8a8a"));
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
        w.loadUrl(resolve(text));
        url.clearFocus();
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(url.getWindowToken(), 0);
        w.requestFocus();
    }

    // ================= Nouvel onglet : état transmis dans l'ancre, commandes reçues par des liens nx:… =================
    JSONObject state() {
 JSONObject o = new JSONObject();
 try {
            o.put("theme", th.id).put("engine", engine()[1]).put("anim", store.bool("anim", true)).put("blocked", Blocker.blocked);
     o.put("shortcuts", store.shortcuts());
     JSONObject m = new JSONObject();
     m.put("has", music.hasTracks()).put("playing", music.isPlaying()).put("title", music.title()).put("artist", music.artist()).put("theme", music.isThemeTrack());
     o.put("music", m);
     JSONArray themes = new JSONArray();
     for (int i = 0; i < Themes.IDS.length; i++) themes.put(new JSONArray().put(Themes.IDS[i]).put(Themes.NAMES[i]));
     o.put("themes", themes);
        } catch (Exception ignored) { }
        return o;
    }

    void refreshNewtabs() {
        String js = "window.nxState&&nxState(" + state() + ")";
        for (Tab t : tabs) { String u = t.wv.getUrl(); if (u != null && u.startsWith(ASSETS)) t.wv.evaluateJavascript(js, null); }
    }

    @Override public void onMusicChanged() { ui.post(this::refreshNewtabs); }

    void handleNx(WebView view, Uri u) {
        String what = u.getSchemeSpecificPart();
        int q = what.indexOf('?');
        String cmd = q < 0 ? what : what.substring(0, q);
 Uri args = Uri.parse("nx://x" + (q < 0 ? "" : what.substring(q)));
        switch (cmd) {
     case "search": { String s = args.getQueryParameter("q"); if (s != null && !s.trim().isEmpty()) view.loadUrl(resolve(s)); break; }
     case "open": { String s = args.getQueryParameter("u"); if (s != null && s.startsWith("http")) view.loadUrl(s); break; }
     case "theme": setTheme(args.getQueryParameter("id"), true); break;
     case "music": if ("next".equals(args.getQueryParameter("op"))) music.next(); else music.toggle(); break;
     case "add": {
         String t = args.getQueryParameter("t"), s = args.getQueryParameter("u");
  if (s != null && !s.trim().isEmpty()) {
      String link = resolve(s);
      if (link.startsWith("http")) { JSONArray a = store.shortcuts(); Store.add(a, t == null || t.trim().isEmpty() ? host(link) : t.trim(), link); store.list("shortcuts", a); }
  }
         refreshNewtabs();
         break;
     }
     case "del": {
         try { int i = Integer.parseInt(args.getQueryParameter("i")); JSONArray a = store.shortcuts(); a.remove(i); store.list("shortcuts", a); } catch (Exception ignored) { }
  refreshNewtabs();
  break;
     }
     case "menu": showMenu(); break;
        }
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
        SubMenu mu = m.addSubMenu(0, 0, 0, "Musique" + (music.isPlaying() ? " · " + music.title() : ""));
 mu.add(1, 20, 0, music.isPlaying() ? "Pause" : "Lecture");
        if (!music.isThemeTrack()) mu.add(1, 21, 0, "Piste suivante");
        mu.add(1, 22, 0, "Lancer au démarrage").setCheckable(true).setChecked(store.bool("musicStart", false));
        SubMenu tm = m.addSubMenu(0, 0, 0, "Thème : " + Themes.name(th.id));
 for (int i = 0; i < Themes.IDS.length; i++) tm.add(2, 100 + i, 0, Themes.NAMES[i]).setCheckable(true).setChecked(Themes.IDS[i].equals(th.id));
        tm.setGroupCheckable(2, true, true);
        m.add(0, 30, 0, "Fond animé sur le nouvel onglet").setCheckable(true).setChecked(store.bool("anim", true));
        SubMenu em = m.addSubMenu(0, 0, 0, "Moteur : " + engine()[1]);
 for (int i = 0; i < ENGINES.length; i++) em.add(3, 200 + i, 0, ENGINES[i][1]).setCheckable(true).setChecked(ENGINES[i][0].equals(engine()[0]));
 em.setGroupCheckable(3, true, true);
        m.add(0, 31, 0, "Bloquer pubs et traceurs (" + Blocker.blocked + ")").setCheckable(true).setChecked(adblock);
 m.add(0, 32, 0, "Effacer les données de navigation");
        m.add(0, 33, 0, "Rechercher une mise à jour");
        m.add(0, 34, 0, "À propos de Nitroxyde");
        pm.setOnMenuItemClickListener(this::onMenu);
 pm.show();
    }

    boolean onMenu(MenuItem it) {
 int id = it.getItemId();
 WebView w = web();
 String u = w == null ? null : w.getUrl();
        if (id >= 100 && id < 100 + Themes.IDS.length) { setTheme(Themes.IDS[id - 100], true); return true; }
 if (id >= 200 && id < 200 + ENGINES.length) { store.put("engine", ENGINES[id - 200][0]); refreshNewtabs(); toast("Moteur : " + ENGINES[id - 200][1]); return true; }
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
     case 22: store.put("musicStart", !store.bool("musicStart", false)); return true;
     case 30: store.put("anim", !store.bool("anim", true)); refreshNewtabs(); return true;
     case 31: adblock = !adblock; store.put("adblock", adblock); toast(adblock ? "Bloqueur activé" : "Bloqueur désactivé"); if (w != null) w.reload(); return true;
     case 32: clearData(); return true;
     case 33: checkUpdate(true); return true;
     case 34: about(); return true;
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

    void about() {
 String v = "?";
        try { v = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception ignored) { }
 dialog().setTitle("Nitroxyde Browser " + v)
     .setMessage("Navigateur rapide et personnalisable, version Android.\n\nThèmes TRON, Matrix et Outrun, musique de fond, bloqueur de publicités et de traceurs, liens nettoyés.\n\nnitroxyde.fr")
     .setPositiveButton("OK", null).setNeutralButton("Site web", (d, i) -> openTab(SITE, true)).show();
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
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(findText.getWindowToken(), 0);
    }

    void share(String u, String title) {
 Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, u);
        if (title != null) i.putExtra(Intent.EXTRA_SUBJECT, title);
        startActivity(Intent.createChooser(i, "Partager"));
    }
    void copy(String s) {
 ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("lien", s));
 toast("Lien copié");
    }
    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    // ================= Mises à jour : champ « android » de version.json, au plus une fois par jour =================
    void checkUpdate() { checkUpdate(false); }

    void checkUpdate(boolean manual) {
        long last = store.num("updateCheck", 0) * 1000L;
 if (!manual && System.currentTimeMillis() - last < 20 * 3600 * 1000L) return;
        new Thread(() -> {
     try {
         HttpURLConnection c = (HttpURLConnection) new URL(SITE + "/version.json").openConnection();
  c.setConnectTimeout(8000); c.setReadTimeout(8000);
  String body;
  try (InputStream in = c.getInputStream(); Scanner sc = new Scanner(in, "UTF-8").useDelimiter("\\A")) { body = sc.hasNext() ? sc.next() : "{}"; }
         JSONObject j = new JSONObject(body), an = j.optJSONObject("android");
  store.put("updateCheck", (int) (System.currentTimeMillis() / 1000));
         String mine = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
  if (an == null || newer(an.optString("version"), mine) <= 0) { if (manual) ui.post(() -> toast("Nitroxyde est à jour (" + mine + ")")); return; }
  String v = an.optString("version"), link = an.optString("page", SITE + "/telecharger");
  if (!manual && v.equals(store.str("updateSkip", ""))) return;
  ui.post(() -> dialog().setTitle("Nitroxyde " + v + " est disponible")
      .setMessage("Une nouvelle version de l'application est prête. Télécharge-la puis ouvre le fichier pour mettre à jour : tes réglages sont conservés.")
      .setPositiveButton("Télécharger", (d, i) -> openTab(link, true))
      .setNegativeButton("Plus tard", (d, i) -> store.put("updateSkip", v)).show());
     } catch (Exception e) { if (manual) ui.post(() -> toast("Vérification impossible (hors ligne ?)")); }
        }).start();
    }

    static int newer(String a, String b) {
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < 3; i++) {
            int p = i < x.length ? parse(x[i]) : 0, q = i < y.length ? parse(y[i]) : 0;
     if (p != q) return p - q;
        }
 return 0;
    }
    static int parse(String s) { try { return Integer.parseInt(s.replaceAll("\\D.*", "")); } catch (Exception e) { return 0; } }
}
