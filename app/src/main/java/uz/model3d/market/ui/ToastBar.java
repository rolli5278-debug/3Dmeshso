package uz.model3d.market.ui;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import uz.model3d.market.R;

/**
 * ToastBar — ekran yuqorisida chiqadigan rangli bildirishnoma paneli
 * (muvaffaqiyat / xato / ma'lumot / ogohlantirish). Avtomatik yopiladi, X bilan ham yopiladi.
 */
public final class ToastBar {
    public static final int SUCCESS = 0, ERROR = 1, INFO = 2, WARNING = 3;

    private static View current;
    private static final Handler handler = new Handler(Looper.getMainLooper());
    private static Runnable hideTask;

    private ToastBar() {}

    public static void success(Activity a, String title, String text) { show(a, SUCCESS, title, text); }
    public static void error(Activity a, String title, String text) { show(a, ERROR, title, text); }
    public static void info(Activity a, String title, String text) { show(a, INFO, title, text); }
    public static void warning(Activity a, String title, String text) { show(a, WARNING, title, text); }

    public static void show(Activity a, int type, String title, String text) {
        if (a == null || a.isFinishing()) return;
        FrameLayout root = a.findViewById(android.R.id.content);
        if (root == null) return;
        hideNow();

        final View v = LayoutInflater.from(a).inflate(R.layout.view_toastbar, root, false);
        ImageView icon = v.findViewById(R.id.toastbar_icon);
        TextView t1 = v.findViewById(R.id.toastbar_title);
        TextView t2 = v.findViewById(R.id.toastbar_text);
        switch (type) {
            case SUCCESS: v.setBackgroundResource(R.drawable.bg_toastbar_success); icon.setImageResource(R.drawable.ic_check_circle); break;
            case ERROR: v.setBackgroundResource(R.drawable.bg_toastbar_error); icon.setImageResource(R.drawable.ic_warning); break;
            case WARNING: v.setBackgroundResource(R.drawable.bg_toastbar_warning); icon.setImageResource(R.drawable.ic_warning); break;
            default: v.setBackgroundResource(R.drawable.bg_toastbar_info); icon.setImageResource(R.drawable.ic_info);
        }
        t1.setText(title);
        if (text == null || text.isEmpty()) t2.setVisibility(View.GONE); else t2.setText(text);
        v.findViewById(R.id.toastbar_close).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) { hide(); }
        });

        int m = SnackBar.dp(a, 12);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
        lp.setMargins(m, m + SnackBar.dp(a, 4), m, m);
        root.addView(v, lp);
        current = v;
        v.setAlpha(0f);
        v.post(new Runnable() {
            @Override public void run() {
                v.setTranslationY(-v.getHeight() - SnackBar.dp(v.getContext(), 24));
                v.setAlpha(1f);
                v.animate().translationY(0).setDuration(380).setInterpolator(new OvershootInterpolator(1.1f)).start();
            }
        });
        hideTask = new Runnable() { @Override public void run() { hide(); } };
        handler.postDelayed(hideTask, type == ERROR ? 3600 : 2800);
    }

    public static void hide() {
        final View v = current;
        if (v == null) return;
        current = null;
        if (hideTask != null) handler.removeCallbacks(hideTask);
        v.animate().translationY(-v.getHeight() - SnackBar.dp(v.getContext(), 24)).alpha(0f).setDuration(220)
                .withEndAction(new Runnable() {
                    @Override public void run() {
                        ViewGroup p = (ViewGroup) v.getParent();
                        if (p != null) p.removeView(v);
                    }
                }).start();
    }

    private static void hideNow() {
        if (hideTask != null) handler.removeCallbacks(hideTask);
        if (current != null) {
            ViewGroup p = (ViewGroup) current.getParent();
            if (p != null) p.removeView(current);
            current = null;
        }
    }
}
