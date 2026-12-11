package uz.model3d.market.ui;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.TextView;

import uz.model3d.market.R;

/**
 * Material uslubidagi Snackbar: ekran pastida chiqadigan xabar, ixtiyoriy amal tugmasi bilan.
 * Oflayn ishlashi uchun tashqi kutubxonasiz, faqat Android SDK yordamida yozilgan.
 */
public final class SnackBar {
    public static final int SHORT = 2200;
    public static final int LONG = 3800;

    private static View current;
    private static final Handler handler = new Handler(Looper.getMainLooper());
    private static Runnable hideTask;

    private SnackBar() {}

    public static void show(Activity a, CharSequence text) {
        show(a, text, null, null, SHORT, 0);
    }

    public static void show(Activity a, CharSequence text, String action, final Runnable onAction) {
        show(a, text, action, onAction, LONG, 0);
    }

    /**
     * @param bottomOffsetPx pastki panel (masalan bottom navigation) balandligi
     */
    public static void show(Activity a, CharSequence text, String action, final Runnable onAction,
                            int duration, int bottomOffsetPx) {
        if (a == null || a.isFinishing()) return;
        final FrameLayout root = a.findViewById(android.R.id.content);
        if (root == null) return;
        dismissNow();

        final View v = LayoutInflater.from(a).inflate(R.layout.view_snackbar, root, false);
        TextView tv = v.findViewById(R.id.snackbar_text);
        TextView act = v.findViewById(R.id.snackbar_action);
        tv.setText(text);
        if (action != null) {
            act.setVisibility(View.VISIBLE);
            act.setText(action);
            act.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View view) {
                    dismiss();
                    if (onAction != null) onAction.run();
                }
            });
        }
        int m = dp(a, 12);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        lp.setMargins(m, m, m, m + bottomOffsetPx);
        root.addView(v, lp);
        current = v;

        // pastga surib yopish (swipe-to-dismiss)
        v.setOnTouchListener(new View.OnTouchListener() {
            float downY;
            @Override public boolean onTouch(View view, android.view.MotionEvent e) {
                switch (e.getActionMasked()) {
                    case android.view.MotionEvent.ACTION_DOWN: downY = e.getRawY(); return true;
                    case android.view.MotionEvent.ACTION_MOVE:
                        view.setTranslationY(Math.max(0, e.getRawY() - downY)); return true;
                    case android.view.MotionEvent.ACTION_UP:
                    case android.view.MotionEvent.ACTION_CANCEL:
                        if (view.getTranslationY() > view.getHeight() / 3f) dismiss();
                        else view.animate().translationY(0).setDuration(150).start();
                        return true;
                }
                return false;
            }
        });

        v.setAlpha(0f);
        v.post(new Runnable() {
            @Override public void run() {
                v.setTranslationY(v.getHeight() + dp(v.getContext(), 24));
                v.setAlpha(1f);
                v.animate().translationY(0).setDuration(250).setInterpolator(new DecelerateInterpolator()).start();
            }
        });
        hideTask = new Runnable() { @Override public void run() { dismiss(); } };
        handler.postDelayed(hideTask, duration);
    }

    public static void dismiss() {
        final View v = current;
        if (v == null) return;
        current = null;
        if (hideTask != null) handler.removeCallbacks(hideTask);
        v.animate().translationY(v.getHeight() + dp(v.getContext(), 24)).alpha(0f).setDuration(200)
                .withEndAction(new Runnable() {
                    @Override public void run() {
                        ViewGroup p = (ViewGroup) v.getParent();
                        if (p != null) p.removeView(v);
                    }
                }).start();
    }

    private static void dismissNow() {
        if (hideTask != null) handler.removeCallbacks(hideTask);
        if (current != null) {
            ViewGroup p = (ViewGroup) current.getParent();
            if (p != null) p.removeView(current);
            current = null;
        }
    }

    static int dp(android.content.Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }
}
