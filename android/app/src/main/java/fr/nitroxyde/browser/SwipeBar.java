package fr.nitroxyde.browser;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.ViewConfiguration;
import android.widget.LinearLayout;

/**
 * Barre du bas qui détecte un glissement horizontal (pour passer à l'onglet voisin) sans gêner les touchers :
 * tant que le doigt ne part pas franchement sur le côté, les boutons et le champ d'adresse reçoivent le toucher.
 */
final class SwipeBar extends LinearLayout {
    interface Listener {
        boolean canSwipe();
        void onDrag(float dx);
        void onRelease(float dx, float vx);
    }

    Listener listener;
    private float x0, y0;
    private boolean drag;
    private final int slop;
    private VelocityTracker vt;

    SwipeBar(Context c) {
        super(c);
        slop = ViewConfiguration.get(c).getScaledTouchSlop() * 2;
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
            x0 = e.getRawX(); y0 = e.getRawY(); drag = false;
            if (vt != null) vt.recycle();
            vt = VelocityTracker.obtain();
            vt.addMovement(e);
            break;
            case MotionEvent.ACTION_MOVE:
            if (vt != null) vt.addMovement(e);
            float dx = e.getRawX() - x0, dy = e.getRawY() - y0;
            if (!drag && listener != null && listener.canSwipe() && Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy) * 1.5f) {
                drag = true;
                getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            }
            break;
            default:
            break;
        }
        return false;
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (!drag) return super.onTouchEvent(e);
        if (vt != null) vt.addMovement(e);
        float dx = e.getRawX() - x0;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
            listener.onDrag(dx);
            break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
            float vx = 0;
            if (vt != null) { vt.computeCurrentVelocity(1000); vx = vt.getXVelocity(); vt.recycle(); vt = null; }
            drag = false;
            listener.onRelease(dx, vx);
            break;
            default:
            break;
        }
        return true;
    }
}
