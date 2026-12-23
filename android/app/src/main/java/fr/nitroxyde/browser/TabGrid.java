package fr.nitroxyde.browser;

import android.annotation.SuppressLint;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Sélecteur d'onglets plein écran : cartes avec aperçu de la page, toucher pour ouvrir, glisser sur le côté pour fermer. */
final class TabGrid {
    private final MainActivity a;
    private FrameLayout layer;

    TabGrid(MainActivity a) { this.a = a; }

    boolean isOpen() { return layer != null && layer.getVisibility() == View.VISIBLE; }

    void show() {
        a.captureThumb(a.cur);
        if (layer == null) {
            layer = new FrameLayout(a);
            layer.setClickable(true);
            a.top.addView(layer, new FrameLayout.LayoutParams(-1, -1));
        }
        build();
        layer.setVisibility(View.VISIBLE);
        layer.setAlpha(0f);
        layer.setScaleX(1.05f); layer.setScaleY(1.05f);
        layer.animate().alpha(1).scaleX(1).scaleY(1).setDuration(220).setInterpolator(new DecelerateInterpolator()).start();
    }

    void hide() {
        if (!isOpen()) return;
        layer.animate().alpha(0).scaleX(1.04f).scaleY(1.04f).setDuration(170).withEndAction(() -> { layer.setVisibility(View.GONE); layer.removeAllViews(); }).start();
    }

    private void build() {
        Themes th = a.th;
        layer.removeAllViews();
        layer.setBackgroundColor(th.bg);
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);

        // En-tête : nombre d'onglets, « Tout fermer »
        LinearLayout head = new LinearLayout(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(a.dp(20), a.dp(18), a.dp(12), a.dp(8));
        TextView title = new TextView(a);
        int n = a.tabs.size();
        title.setText(n + (n > 1 ? " onglets" : " onglet"));
        title.setTextColor(th.tx);
        title.setTextSize(22);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        if (n > 1) {
            TextView all = new TextView(a);
            all.setText("Tout fermer");
            all.setTextColor(th.dim);
            all.setTextSize(14);
            all.setPadding(a.dp(12), a.dp(10), a.dp(12), a.dp(10));
            all.setOnClickListener(v -> a.dialog().setTitle("Fermer les " + n + " onglets ?").setPositiveButton("Fermer", (d, w) -> { a.closeAll(); hide(); }).setNegativeButton("Annuler", null).show());
            head.addView(all);
        }
        col.addView(head);

        // Grille de cartes, 2 par ligne
        ScrollView sv = new ScrollView(a);
        sv.setClipToPadding(false);
        LinearLayout grid = new LinearLayout(a);
        grid.setOrientation(LinearLayout.VERTICAL);
        int pad = a.dp(12), gap = a.dp(12);
        grid.setPadding(pad, a.dp(4), pad, a.dp(96));
        int screenW = a.getResources().getDisplayMetrics().widthPixels;
        int cardW = (screenW - pad * 2 - gap) / 2, thumbH = Math.round(cardW * 1.25f);
        for (int i = 0; i < n; i += 2) {
            LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.addView(card(i, cardW, thumbH), new LinearLayout.LayoutParams(cardW, -2));
            if (i + 1 < n) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(cardW, -2);
                lp.leftMargin = gap;
                row.addView(card(i + 1, cardW, thumbH), lp);
            }
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
            rp.bottomMargin = gap;
            grid.addView(row, rp);
        }
        sv.addView(grid);
        FrameLayout body = new FrameLayout(a);
        body.addView(sv, new FrameLayout.LayoutParams(-1, -1));

        // Bouton « Nouvel onglet » en bas, au pouce
        LinearLayout nb = new LinearLayout(a);
        nb.setGravity(Gravity.CENTER);
        nb.setPadding(a.dp(22), 0, a.dp(26), 0);
        GradientDrawable nbg = new GradientDrawable();
        nbg.setColor(th.ac);
        nbg.setCornerRadius(a.dp(28));
        nb.setBackground(nbg);
        nb.setElevation(a.dp(6));
        ImageView plus = new ImageView(a);
        plus.setImageResource(R.drawable.ic_plus);
        plus.setColorFilter(th.bg);
        nb.addView(plus, new LinearLayout.LayoutParams(a.dp(20), a.dp(20)));
        TextView nt = new TextView(a);
        nt.setText("Nouvel onglet");
        nt.setTextColor(th.bg);
        nt.setTextSize(15);
        nt.setTypeface(Typeface.DEFAULT_BOLD);
        nt.setPadding(a.dp(10), 0, 0, 0);
        nb.addView(nt);
        nb.setOnClickListener(v -> { a.openTab(MainActivity.NEWTAB, true); hide(); });
        body.addView(nb, new FrameLayout.LayoutParams(-2, a.dp(56), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL) {{ bottomMargin = a.dp(22); }});
        col.addView(body, new LinearLayout.LayoutParams(-1, 0, 1f));
        layer.addView(col, new FrameLayout.LayoutParams(-1, -1));

        int curRow = a.cur / 2;   // l'onglet ouvert visible
        sv.post(() -> sv.scrollTo(0, Math.max(0, curRow * (thumbH + a.dp(56) + gap) - a.dp(40))));
    }

    @SuppressLint("ClickableViewAccessibility")
    private View card(int i, int w, int h) {
        Themes th = a.th;
        MainActivity.Tab t = a.tabs.get(i);
        boolean on = i == a.cur;
        LinearLayout c = new LinearLayout(a);
        c.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(th.bar);
        bg.setCornerRadius(a.dp(18));
        bg.setStroke(on ? a.dp(2) : a.dp(1), on ? th.ac : th.line);
        c.setBackground(bg);
        c.setClipToOutline(true);
        c.setElevation(on ? a.dp(6) : a.dp(1));

        // Ligne du haut : icône du site, titre, fermer
        LinearLayout top = new LinearLayout(a);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(a.dp(12), 0, 0, 0);
        String u = t.wv.getUrl();
        boolean local = u == null || u.startsWith(MainActivity.ASSETS);
        String name = local ? (u != null && u.startsWith(MainActivity.SETTINGS) ? "Réglages" : "Nouvel onglet") : TextUtils.isEmpty(t.title) ? MainActivity.host(u) : t.title;
        if (t.icon != null) {
            ImageView ic = new ImageView(a);
            ic.setImageBitmap(t.icon);
            top.addView(ic, new LinearLayout.LayoutParams(a.dp(16), a.dp(16)));
        } else {
            TextView l = new TextView(a);
            l.setText(name.substring(0, 1).toUpperCase(java.util.Locale.ROOT));
            l.setTextColor(th.bg);
            l.setTextSize(10);
            l.setGravity(Gravity.CENTER);
            l.setTypeface(Typeface.DEFAULT_BOLD);
            GradientDrawable lb = new GradientDrawable();
            lb.setColor(th.ac);
            lb.setCornerRadius(a.dp(5));
            l.setBackground(lb);
            top.addView(l, new LinearLayout.LayoutParams(a.dp(16), a.dp(16)));
        }
        TextView tt = new TextView(a);
        tt.setText(name);
        tt.setTextColor(th.tx);
        tt.setTextSize(13);
        tt.setSingleLine(true);
        tt.setEllipsize(TextUtils.TruncateAt.END);
        tt.setPadding(a.dp(8), 0, 0, 0);
        top.addView(tt, new LinearLayout.LayoutParams(0, -2, 1f));
        ImageButton x = new ImageButton(a);
        x.setImageResource(R.drawable.ic_close);
        x.setColorFilter(th.dim);
        x.setBackground(null);
        x.setPadding(a.dp(11), a.dp(11), a.dp(11), a.dp(11));
        x.setContentDescription("Fermer l'onglet");
        x.setOnClickListener(v -> close(c, t, 1));
        top.addView(x, new LinearLayout.LayoutParams(a.dp(40), a.dp(40)));
        c.addView(top);

        // Aperçu de la page (haut de la page, à la largeur de la carte)
        ImageView pv = new ImageView(a);
        pv.setBackgroundColor(th.field);
        Bitmap b = t.thumb;
        if (b != null) {
            pv.setImageBitmap(b);
            pv.setScaleType(ImageView.ScaleType.MATRIX);
            Matrix m = new Matrix();
            float s = (float) w / b.getWidth();
            m.setScale(s, s);
            pv.setImageMatrix(m);
        } else {
            pv.setImageResource(local ? R.mipmap.ic_launcher : R.drawable.ic_reload);
            pv.setScaleType(ImageView.ScaleType.CENTER);
            if (!local) pv.setColorFilter(th.dim);
        }
        c.addView(pv, new LinearLayout.LayoutParams(-1, h));

        // Toucher : ouvrir ; glisser sur le côté : fermer
        final int slop = ViewConfiguration.get(a).getScaledTouchSlop();
        final float[] st = new float[3];   // x de départ, y de départ, glissement en cours (0/1)
        c.setOnTouchListener((v, e) -> {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN: st[0] = e.getRawX(); st[1] = e.getRawY(); st[2] = 0; v.setPressed(true); return true;
                    case MotionEvent.ACTION_MOVE: {
                        float dx = e.getRawX() - st[0], dy = e.getRawY() - st[1];
                        if (st[2] == 0 && Math.abs(dy) > slop && Math.abs(dy) > Math.abs(dx)) { v.setPressed(false); v.getParent().requestDisallowInterceptTouchEvent(false); return false; }   // défilement vertical
                        if (st[2] == 0 && Math.abs(dx) > slop * 2) { st[2] = 1; v.getParent().requestDisallowInterceptTouchEvent(true); }
                        if (st[2] == 1) { v.setTranslationX(dx); v.setAlpha(1 - Math.min(.8f, Math.abs(dx) / w)); }
                        return true;
                    }
                    case MotionEvent.ACTION_UP: {
                        v.setPressed(false);
                        float dx = e.getRawX() - st[0];
                        if (st[2] == 1) {
                            if (Math.abs(dx) > w * .35f) close(c, t, dx > 0 ? 1 : -1);
                            else v.animate().translationX(0).alpha(1).setDuration(160).start();
                        } else open(t);
                        return true;
                    }
                    case MotionEvent.ACTION_CANCEL: v.setPressed(false); v.animate().translationX(0).alpha(1).setDuration(160).start(); return true;
                    default: return false;
                }
        });
        return c;
    }

    private void open(MainActivity.Tab t) {
        int i = a.tabs.indexOf(t);
        if (i >= 0) a.select(i);
        hide();
    }

    private void close(View card, MainActivity.Tab t, int dir) {
        card.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        card.animate().translationX(dir * card.getWidth() * 1.2f).alpha(0).setDuration(170).withEndAction(() -> {
                int i = a.tabs.indexOf(t);
                if (i >= 0) a.closeTab(i);
                build();   // la grille se recompose
        }).start();
    }
}
