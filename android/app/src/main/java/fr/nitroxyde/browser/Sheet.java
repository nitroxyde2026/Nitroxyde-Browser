package fr.nitroxyde.browser;

import android.animation.ObjectAnimator;
import android.annotation.SuppressLint;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Panneau qui monte du bas de l'écran, aux couleurs du thème : remplace les menus et fenêtres d'Android (trop « de base »).
 * Se ferme en touchant à côté, avec le bouton retour ou en le faisant glisser vers le bas.
*/
final class Sheet {
    interface Toggle { void on(boolean on); }

    final MainActivity a;
    final Themes th;
    final Dialog dlg;
    final LinearLayout box, body;
    private final FrameLayout root;
    private final ColorDrawable dim;
    private final ScrollView scroll;
    private Runnable onDismiss;
    private boolean closing;

    @SuppressLint("ClickableViewAccessibility")
    Sheet(MainActivity a) {
        this.a = a;
        th = a.th;
        dlg = new Dialog(a);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(th.bar);
        float r = a.dp(26);
        bg.setCornerRadii(new float[] { r, r, r, r, 0, 0, 0, 0 });
        bg.setStroke(a.dp(1), th.special ? MainActivity.withAlpha(th.ac, 70) : MainActivity.withAlpha(th.tx, 18));
        box.setBackground(bg);
        box.setPadding(0, 0, 0, a.dp(14));

        // Poignée : on peut tirer le panneau vers le bas pour le fermer
        FrameLayout grip = new FrameLayout(a);
        View pill = new View(a);
        GradientDrawable pg = new GradientDrawable();
        pg.setColor(MainActivity.withAlpha(th.tx, 60));
        pg.setCornerRadius(a.dp(2));
        pill.setBackground(pg);
        grip.addView(pill, new FrameLayout.LayoutParams(a.dp(38), a.dp(4), Gravity.CENTER));
        box.addView(grip, new LinearLayout.LayoutParams(-1, a.dp(24)));
        final float[] y0 = new float[1];
        final VelocityTracker[] vt = new VelocityTracker[1];
        grip.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: y0[0] = e.getRawY(); vt[0] = VelocityTracker.obtain(); vt[0].addMovement(e); return true;
                case MotionEvent.ACTION_MOVE: if (vt[0] != null) vt[0].addMovement(e); box.setTranslationY(Math.max(0, e.getRawY() - y0[0])); return true;
                case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL: {
                    float dy = e.getRawY() - y0[0], vy = 0;
                    if (vt[0] != null) { vt[0].addMovement(e); vt[0].computeCurrentVelocity(1000); vy = vt[0].getYVelocity(); vt[0].recycle(); vt[0] = null; }
                    if (dy > box.getHeight() * .28f || vy > 1400) dismiss(); else box.animate().translationY(0).setDuration(160).start();
                    return true;
                }
                default: return false;
            }
        });

        scroll = new ScrollView(a);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setVerticalScrollBarEnabled(false);
        body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(body, new FrameLayout.LayoutParams(-1, -2));
        box.addView(scroll, new LinearLayout.LayoutParams(-1, -2));

        // Fenêtre plein écran transparente : voile sombre animé + panneau en bas ; toucher le voile referme
        root = new FrameLayout(a);
        dim = new ColorDrawable(0x8C000000);
        dim.setAlpha(0);
        root.setBackground(dim);
        root.setOnClickListener(v -> { if (cancelable) dismiss(); });
        box.setClickable(true);
        root.addView(box, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        dlg.setContentView(root, new ViewGroup.LayoutParams(-1, -1));
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(-1, -1);
            w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            w.setStatusBarColor(Color.TRANSPARENT);
            w.setNavigationBarColor(th.bar);
            w.setWindowAnimations(0);
        }
        dlg.setCanceledOnTouchOutside(false);
        dlg.setOnDismissListener(d -> { if (onDismiss != null) onDismiss.run(); });
        // touche « retour » : on referme avec l'animation
        dlg.setOnKeyListener((d, code, ev) -> {
            if (code == android.view.KeyEvent.KEYCODE_BACK && ev.getAction() == android.view.KeyEvent.ACTION_UP && dlg.isShowing()) { if (cancelable) dismiss(); return true; }
            return code == android.view.KeyEvent.KEYCODE_BACK;
        });
    }

    private boolean cancelable = true;

    Sheet cancelable(boolean c) { cancelable = c; return this; }

    Sheet onDismiss(Runnable r) { onDismiss = r; return this; }

    /** Hauteur maximale (le reste défile) : 85 % de l'écran */
    private void limitHeight() {
        int max = Math.round(a.getResources().getDisplayMetrics().heightPixels * .85f);
        box.measure(View.MeasureSpec.makeMeasureSpec(a.getResources().getDisplayMetrics().widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        if (box.getMeasuredHeight() > max) scroll.setLayoutParams(new LinearLayout.LayoutParams(-1, max - a.dp(40)));
    }

    @SuppressLint("ClickableViewAccessibility")
    Sheet show() {
        if (a.isFinishing()) return this;
        limitHeight();
        dlg.show();
        box.setAlpha(0);
        box.post(() -> {
            box.setTranslationY(box.getHeight());
            box.setAlpha(1);
            box.animate().translationY(0).setDuration(280).setInterpolator(new DecelerateInterpolator(2.4f)).start();
            ObjectAnimator.ofInt(dim, "alpha", 0, 255).setDuration(240).start();
        });
        return this;
    }

    void dismiss() {
        if (closing || !dlg.isShowing()) return;
        closing = true;
        ObjectAnimator.ofInt(dim, "alpha", dim.getAlpha(), 0).setDuration(190).start();
        box.animate().translationY(box.getHeight()).setDuration(190).setInterpolator(new AccelerateInterpolator(1.4f)).withEndAction(() -> { try { dlg.dismiss(); } catch (Exception ignored) { } }).start();
    }

    boolean isShowing() { return dlg.isShowing() && !closing; }

    // ================= Contenu =================
    Sheet add(View v) { body.addView(v); return this; }

    Sheet add(View v, LinearLayout.LayoutParams lp) { body.addView(v, lp); return this; }

    /** En-tête : icône (facultative), titre, sous-titre */
    Sheet header(Bitmap icon, String title, String sub) {
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(a.dp(22), a.dp(4), a.dp(22), a.dp(14));
        if (icon != null) {
            ImageView ic = new ImageView(a);
            ic.setImageBitmap(icon);
            ic.setClipToOutline(true);
            GradientDrawable ib = new GradientDrawable();
            ib.setCornerRadius(a.dp(14));
            ib.setColor(th.bg);
            ic.setBackground(ib);
            ic.setElevation(a.dp(6));
            if (android.os.Build.VERSION.SDK_INT >= 28) { ic.setOutlineAmbientShadowColor(th.ac); ic.setOutlineSpotShadowColor(th.ac); }   // ombre teintée (Android 9+)
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(a.dp(54), a.dp(54));
            lp.rightMargin = a.dp(16);
            row.addView(ic, lp);
        }
        LinearLayout t = new LinearLayout(a);
        t.setOrientation(LinearLayout.VERTICAL);
        TextView h = new TextView(a);
        h.setText(title);
        h.setTextColor(th.tx);
        h.setTextSize(19);
        h.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.addView(h);
        if (sub != null) {
            TextView s = new TextView(a);
            s.setText(sub);
            s.setTextColor(th.dim);
            s.setTextSize(13.5f);
            s.setPadding(0, a.dp(2), 0, 0);
            t.addView(s);
        }
        row.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        return add(row);
    }

    Sheet title(String title) { return header(null, title, null); }

    Sheet text(String s) {
        TextView v = new TextView(a);
        v.setText(s);
        v.setTextColor(th.dim);
        v.setTextSize(14.5f);
        v.setLineSpacing(0, 1.2f);
        v.setPadding(a.dp(22), 0, a.dp(22), a.dp(12));
        return add(v);
    }

    /** Petit titre de section */
    Sheet section(String s) {
        TextView v = new TextView(a);
        v.setText(s.toUpperCase(java.util.Locale.FRANCE));
        v.setTextColor(th.dim);
        v.setTextSize(11.5f);
        v.setLetterSpacing(.08f);
        v.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        v.setPadding(a.dp(22), a.dp(10), a.dp(22), a.dp(6));
        return add(v);
    }

    Sheet divider() {
        View v = new View(a);
        v.setBackgroundColor(MainActivity.withAlpha(th.tx, 18));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Math.max(1, a.dp(.7f)));
        lp.setMargins(a.dp(20), a.dp(6), a.dp(20), a.dp(6));
        return add(v, lp);
    }

    /** Effet de toucher aux couleurs du thème */
    Drawable ripple(Drawable content, Drawable mask) { return new RippleDrawable(ColorStateList.valueOf(MainActivity.withAlpha(th.tx, 34)), content, mask); }

    /** Ligne de menu : icône, libellé, détail facultatif, élément à droite facultatif */
    LinearLayout rowView(int icon, String label, String detail, View trailing, Runnable click) {
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(a.dp(22), 0, a.dp(14), 0);
        row.setMinimumHeight(a.dp(detail == null ? 52 : 60));
        row.setBackground(ripple(null, new ColorDrawable(Color.WHITE)));
        if (icon != 0) {
            ImageView ic = new ImageView(a);
            ic.setImageResource(icon);
            ic.setColorFilter(th.tx);
            ic.setAlpha(.9f);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(a.dp(21), a.dp(21));
            lp.rightMargin = a.dp(18);
            row.addView(ic, lp);
        }
        LinearLayout t = new LinearLayout(a);
        t.setOrientation(LinearLayout.VERTICAL);
        TextView l = new TextView(a);
        l.setText(label);
        l.setTextColor(th.tx);
        l.setTextSize(15.5f);
        l.setSingleLine(true);
        l.setEllipsize(TextUtils.TruncateAt.END);
        t.addView(l);
        if (detail != null) {
            TextView d = new TextView(a);
            d.setText(detail);
            d.setTextColor(th.dim);
            d.setTextSize(12.5f);
            d.setSingleLine(true);
            d.setEllipsize(TextUtils.TruncateAt.END);
            t.addView(d);
        }
        row.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        if (trailing != null) row.addView(trailing);
        if (click != null) row.setOnClickListener(v -> click.run());
        return row;
    }

    Sheet row(int icon, String label, String detail, Runnable click) { return add(rowView(icon, label, detail, null, () -> { dismiss(); click.run(); })); }

    /** Ligne avec interrupteur (reste ouverte : l'interrupteur s'anime) */
    Sheet toggle(int icon, String label, String detail, boolean on, Toggle t) {
        final boolean[] st = { on };
        FrameLayout sw = switchView(on);
        add(rowView(icon, label, detail, sw, () -> { st[0] = !st[0]; setSwitch(sw, st[0], true); a.buzz(sw); t.on(st[0]); }));
        return this;
    }

    FrameLayout switchView(boolean on) {
        FrameLayout sw = new FrameLayout(a);
        sw.setLayoutParams(new LinearLayout.LayoutParams(a.dp(44), a.dp(26)));
        View knob = new View(a);
        GradientDrawable k = new GradientDrawable();
        k.setShape(GradientDrawable.OVAL);
        knob.setBackground(k);
        sw.addView(knob, new FrameLayout.LayoutParams(a.dp(20), a.dp(20), Gravity.CENTER_VERTICAL));
        setSwitch(sw, on, false);
        return sw;
    }

    void setSwitch(FrameLayout sw, boolean on, boolean anim) {
        GradientDrawable track = new GradientDrawable();
        track.setCornerRadius(a.dp(13));
        track.setColor(on ? th.ac : MainActivity.withAlpha(th.tx, 40));
        sw.setBackground(track);
        View knob = sw.getChildAt(0);
        ((GradientDrawable) knob.getBackground()).setColor(on ? onAccent(th.ac) : th.tx);
        float x = on ? a.dp(21) : a.dp(3);
        if (anim) knob.animate().translationX(x).setDuration(160).start(); else knob.setTranslationX(x);
    }

    /** Couleur lisible sur l'accent (texte sombre sur accent clair, blanc sinon) */
    static int onAccent(int ac) {
        double l = (0.2126 * Color.red(ac) + 0.7152 * Color.green(ac) + 0.0722 * Color.blue(ac)) / 255;
        return l > .55 ? 0xFF0B0D12 : Color.WHITE;
    }

    /** Boutons en bas : secondaire (contour) et principal (rempli, couleur du thème) */
    Sheet buttons(String second, Runnable s, String primary, Runnable p) {
        LinearLayout row = new LinearLayout(a);
        row.setPadding(a.dp(18), a.dp(8), a.dp(18), a.dp(4));
        if (second != null) row.addView(button(second, false, s), new LinearLayout.LayoutParams(0, a.dp(50), 1f));
        if (second != null && primary != null) row.addView(new View(a), new LinearLayout.LayoutParams(a.dp(10), 1));
        if (primary != null) row.addView(button(primary, true, p), new LinearLayout.LayoutParams(0, a.dp(50), 1f));
        return add(row);
    }

    TextView button(String label, boolean primary, Runnable click) {
        TextView b = new TextView(a);
        b.setText(label);
        b.setGravity(Gravity.CENTER);
        b.setTextSize(15);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(a.dp(25));
        if (primary) { g.setColor(th.ac); b.setTextColor(onAccent(th.ac)); b.setElevation(a.dp(3)); }
        else { g.setColor(MainActivity.withAlpha(th.tx, 14)); b.setTextColor(th.tx); }
        GradientDrawable mask = new GradientDrawable();
        mask.setCornerRadius(a.dp(25));
        mask.setColor(Color.WHITE);
        b.setBackground(ripple(g, mask));
        b.setOnClickListener(v -> { a.buzz(v); dismiss(); if (click != null) click.run(); });
        return b;
    }

    /** Rangée défilante horizontale (pastilles de thèmes, actions rapides) */
    LinearLayout hrow(boolean scrollable) {
        LinearLayout r = new LinearLayout(a);
        r.setPadding(a.dp(14), 0, a.dp(14), a.dp(4));
        if (!scrollable) { add(r); return r; }
        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setOverScrollMode(View.OVER_SCROLL_NEVER);
        hs.addView(r);
        add(hs);
        return r;
    }
}
