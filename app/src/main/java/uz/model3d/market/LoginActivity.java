package uz.model3d.market;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.TranslateAnimation;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import uz.model3d.market.data.Seeder;
import uz.model3d.market.data.Session;
import uz.model3d.market.data.User;
import uz.model3d.market.ui.ToastBar;

/**
 * Yagona kirish oynasi: admin, sotuvchi va xaridor shu yerdan kiradi.
 * Rol bazadagi hisobga qarab aniqlanadi va tegishli oynaga yo'naltiriladi.
 */
public class LoginActivity extends BaseActivity {

    private EditText etUser, etPass;
    private Button btnLogin;
    private View progress;
    private int failedAttempts;
    // ponytail: xotiradagi cheklov (ilova qayta ochilsa nolga tushadi); oflayn ilova uchun yetarli
    private static int lockFailures;
    private static long lockedUntil;
    private static final int MAX_FAILURES = 5;
    private static final long LOCK_MS = 30_000;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_login);
        etUser = findViewById(R.id.et_username);
        etPass = findViewById(R.id.et_password);
        btnLogin = findViewById(R.id.btn_login);
        progress = findViewById(R.id.progress);

        ((CheckBox) findViewById(R.id.cb_show_password)).setOnCheckedChangeListener(
                new CompoundButton.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(CompoundButton b, boolean on) {
                        android.graphics.Typeface tf = etPass.getTypeface(); // setInputType shriftni monospace qiladi
                        etPass.setInputType(InputType.TYPE_CLASS_TEXT |
                                (on ? InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD : InputType.TYPE_TEXT_VARIATION_PASSWORD));
                        etPass.setTypeface(tf);
                        etPass.setSelection(etPass.getText().length());
                    }
                });

        btnLogin.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { attemptLogin(); }
        });
        etPass.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int id, KeyEvent e) {
                if (id == EditorInfo.IME_ACTION_DONE) { attemptLogin(); return true; }
                return false;
            }
        });
        findViewById(R.id.tv_register).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(LoginActivity.this, RegisterActivity.class));
            }
        });

        // Sinov hisoblari (admin hisobi bu ro'yxatda ko'rsatilmaydi — u alohida beriladi)
        ViewGroup list = findViewById(R.id.demo_list);
        if (!BuildConfig.DEBUG) ((View) list.getParent()).setVisibility(View.GONE); // release'da parollar ko'rinmasin
        addDemo(list, User.ROLE_SELLER, Seeder.SELLER_LOGIN, Seeder.SELLER_PASSWORD);
        addDemo(list, User.ROLE_SELLER, "dilnoza", "dilnoza123");
        addDemo(list, User.ROLE_BUYER, Seeder.BUYER_LOGIN, Seeder.BUYER_PASSWORD);

        String prefill = getIntent().getStringExtra("username");
        if (prefill != null) {
            etUser.setText(prefill);
            etPass.requestFocus();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        String prefill = intent.getStringExtra("username");
        if (prefill != null) {
            etUser.setText(prefill);
            etPass.setText("");
            etPass.requestFocus();
            ToastBar.success(this, "Hisob yaratildi", "Endi parolingiz bilan kiring");
        }
    }

    private void addDemo(ViewGroup parent, String role, final String login, final String pass) {
        View row = LayoutInflater.from(this).inflate(R.layout.item_demo_account, parent, false);
        TextView tvRole = row.findViewById(R.id.tv_role);
        tvRole.setText(User.roleTitle(role));
        tvRole.setBackground(pill(User.roleColor(role), dp(13)));
        ((TextView) row.findViewById(R.id.tv_login)).setText("login: " + login);
        ((TextView) row.findViewById(R.id.tv_pass)).setText("parol: " + pass);
        row.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                etUser.setText(login);
                etPass.setText(pass);
                Toast.makeText(LoginActivity.this, "Ma'lumotlar to'ldirildi", Toast.LENGTH_SHORT).show();
            }
        });
        parent.addView(row);
    }

    private void attemptLogin() {
        hideKeyboard();
        etUser.setError(null);
        etPass.setError(null);
        final String u = etUser.getText().toString().trim();
        final String p = etPass.getText().toString();
        if (u.isEmpty()) { etUser.setError("Loginni kiriting"); shake(etUser); return; }
        if (p.isEmpty()) { etPass.setError("Parolni kiriting"); shake(etPass); return; }
        long wait = lockedUntil - System.currentTimeMillis();
        if (wait > 0) {
            ToastBar.warning(this, "Juda ko'p urinish", ((wait + 999) / 1000) + " soniyadan keyin qayta urinib ko'ring");
            return;
        }

        setLoading(true);
        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
            @Override public void run() {
                setLoading(false);
                User user = db.authenticate(u, p);
                if (user == null) {
                    failedAttempts++;
                    if (++lockFailures >= MAX_FAILURES) {
                        lockFailures = 0;
                        lockedUntil = System.currentTimeMillis() + LOCK_MS;
                    }
                    shake(findViewById(R.id.btn_login));
                    ToastBar.error(LoginActivity.this, "Kirish rad etildi",
                            "Login yoki parol noto'g'ri" + (failedAttempts >= 3 ? " (" + failedAttempts + "-urinish)" : ""));
                    return;
                }
                if (user.blocked) {
                    ToastBar.warning(LoginActivity.this, "Hisob bloklangan",
                            "Administrator bilan bog'laning");
                    return;
                }
                lockFailures = 0;
                if (user.isAdmin() && Seeder.ADMIN_PASSWORD.equals(p)) {
                    // standart admin paroli ochiq (README/kod) — birinchi kirishda almashtirish majburiy
                    forceAdminPasswordChange(user);
                    return;
                }
                enter(user);
            }
        }, 450);
    }

    private void enter(User user) {
        Session.login(this, user.id);
        Toast.makeText(this, "Xush kelibsiz, " + user.fullName + "!", Toast.LENGTH_SHORT).show();
        openHome(this, user);
        finish();
    }

    private void forceAdminPasswordChange(final User user) {
        final View v = LayoutInflater.from(this).inflate(R.layout.dialog_change_password, null);
        v.findViewById(R.id.et_old).setVisibility(View.GONE);
        final android.app.AlertDialog d = new android.app.AlertDialog.Builder(this)
                .setTitle("Yangi admin paroli")
                .setMessage("Standart parol xavfsiz emas. Davom etish uchun yangi parol o'rnating.")
                .setView(v)
                .setCancelable(false)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, null)
                .create();
        d.setOnShowListener(new android.content.DialogInterface.OnShowListener() {
            @Override public void onShow(android.content.DialogInterface di) {
                d.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View b) {
                        EditText n1 = v.findViewById(R.id.et_new), n2 = v.findViewById(R.id.et_new2);
                        String p1 = n1.getText().toString(), p2 = n2.getText().toString();
                        if (p1.length() < 8) { n1.setError("Kamida 8 belgi"); return; }
                        if (p1.equals(Seeder.ADMIN_PASSWORD)) { n1.setError("Standart paroldan farq qilsin"); return; }
                        if (!p1.equals(p2)) { n2.setError("Parollar mos emas"); return; }
                        db.updateUser(user.id, user.fullName, user.username, user.role, user.blocked, p1);
                        d.dismiss();
                        enter(user);
                    }
                });
            }
        });
        d.show();
    }

    private void setLoading(boolean on) {
        btnLogin.setEnabled(!on);
        btnLogin.setText(on ? "Tekshirilmoqda..." : getString(R.string.btn_login));
        progress.setVisibility(on ? View.VISIBLE : View.GONE);
    }

    private void shake(View v) {
        TranslateAnimation a = new TranslateAnimation(0, dp(8), 0, 0);
        a.setDuration(60);
        a.setRepeatCount(5);
        a.setRepeatMode(TranslateAnimation.REVERSE);
        v.startAnimation(a);
    }
}
