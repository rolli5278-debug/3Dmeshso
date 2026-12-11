package uz.model3d.market;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.animation.OvershootInterpolator;

import uz.model3d.market.data.Seeder;
import uz.model3d.market.data.Session;
import uz.model3d.market.data.User;

/** Ishga tushish oynasi: demo ma'lumotlarni tayyorlaydi va kerakli oynaga yo'naltiradi. */
public class SplashActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_splash);
        View logo = findViewById(R.id.splash_logo);
        logo.setScaleX(0.6f);
        logo.setScaleY(0.6f);
        logo.setAlpha(0f);
        logo.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(600)
                .setInterpolator(new OvershootInterpolator()).start();

        final long start = System.currentTimeMillis();
        new Thread(new Runnable() {
            @Override public void run() {
                Seeder.seedIfNeeded(getApplicationContext());
                long wait = Math.max(0, 1100 - (System.currentTimeMillis() - start));
                new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
                    @Override public void run() { route(); }
                }, wait);
            }
        }).start();
    }

    private void route() {
        if (isFinishing()) return;
        User u = Session.current(this);
        if (u != null) {
            BaseActivity.openHome(this, u);
        } else {
            startActivity(new Intent(this, LoginActivity.class));
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        }
        finish();
    }
}
