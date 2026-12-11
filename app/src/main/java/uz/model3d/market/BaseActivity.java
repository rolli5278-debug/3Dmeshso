package uz.model3d.market;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.Toolbar;

import uz.model3d.market.data.Db;
import uz.model3d.market.data.Session;
import uz.model3d.market.data.User;
import uz.model3d.market.ui.SnackBar;
import uz.model3d.market.ui.ToastBar;

/** Barcha oynalar uchun umumiy yordamchi metodlar: Toolbar, dialoglar, chiqish va h.k. */
public abstract class BaseActivity extends Activity {

    protected Db db;

    @Override
    protected void onCreate(android.os.Bundle b) {
        super.onCreate(b);
        db = Db.get(this);
    }

    /** Toolbar ni ActionBar sifatida o'rnatadi; back=true bo'lsa orqaga strelka qo'shiladi. */
    protected Toolbar setupToolbar(CharSequence title, CharSequence subtitle, boolean back) {
        Toolbar tb = findViewById(R.id.toolbar);
        setActionBar(tb);
        // Activity.onPostCreate() oyna sarlavhasini (android:label) qayta yozadi, shuning uchun
        // sarlavha Activity va ActionBar orqali beriladi (tb.setTitle yetarli emas).
        setTitle(title);
        getActionBar().setTitle(title);
        getActionBar().setSubtitle(subtitle);
        if (back) {
            tb.setNavigationIcon(R.drawable.ic_arrow_back);
            tb.setNavigationContentDescription("Orqaga");
            tb.setNavigationOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { onBackPressed(); }
            });
        }
        return tb;
    }

    /** Joriy foydalanuvchini tekshiradi; kerakli rol bo'lmasa login oynasiga qaytaradi. */
    protected User requireUser(String role) {
        User u = Session.current(this);
        if (u == null || (role != null && !role.equals(u.role))) {
            Session.logout(this);
            Intent i = new Intent(this, LoginActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(i);
            finish();
            return null;
        }
        return u;
    }

    public static void openHome(Activity a, User u) {
        Class<?> c = u.isAdmin() ? AdminActivity.class : u.isSeller() ? SellerActivity.class : BuyerActivity.class;
        Intent i = new Intent(a, c);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        a.startActivity(i);
        a.overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }

    protected void confirmLogout() {
        new AlertDialog.Builder(this)
                .setTitle("Chiqish")
                .setMessage("Hisobdan chiqmoqchimisiz?")
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.logout, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { logout(); }
                })
                .show();
    }

    protected void logout() {
        Session.logout(this);
        Toast.makeText(this, "Hisobdan chiqdingiz", Toast.LENGTH_SHORT).show();
        Intent i = new Intent(this, LoginActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(i);
        finish();
    }

    protected void showChangePasswordDialog(final long userId) {
        final View v = LayoutInflater.from(this).inflate(R.layout.dialog_change_password, null);
        final AlertDialog d = new AlertDialog.Builder(this)
                .setTitle(R.string.change_password)
                .setView(v)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, null)
                .create();
        d.setOnShowListener(new DialogInterface.OnShowListener() {
            @Override public void onShow(DialogInterface di) {
                d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View b) {
                        EditText o = v.findViewById(R.id.et_old), n1 = v.findViewById(R.id.et_new), n2 = v.findViewById(R.id.et_new2);
                        String a = o.getText().toString(), p1 = n1.getText().toString(), p2 = n2.getText().toString();
                        if (p1.length() < 6) { n1.setError("Kamida 6 belgi"); return; }
                        if (!p1.equals(p2)) { n2.setError("Parollar mos emas"); return; }
                        if (!db.changePassword(userId, a, p1)) { o.setError("Joriy parol noto'g'ri"); return; }
                        d.dismiss();
                        ToastBar.success(BaseActivity.this, "Parol yangilandi", "Keyingi kirishda yangi paroldan foydalaning");
                    }
                });
            }
        });
        d.show();
    }

    protected void showAbout() {
        new AlertDialog.Builder(this)
                .setTitle("3D Market haqida")
                .setMessage("3D modellar savdosi uchun mobil ilova (oflayn sinov versiyasi 1.0).\n\n" +
                        "• Sotuvchi: 3D model, rasm, narx va tavsif bilan kartochka yaratadi\n" +
                        "• Xaridor: katalogni ko'radi, 3D ko'rinishda aylantiradi, savatchaga soladi, bepul modellarni darhol yuklaydi\n" +
                        "• Admin: barcha foydalanuvchi va kartochkalarni boshqaradi\n\n" +
                        "Barcha ma'lumotlar telefonning o'zida (SQLite) saqlanadi, internet talab qilinmaydi. " +
                        "3D ko'rish: OBJ va STL formatlari (OpenGL ES 2.0).")
                .setPositiveButton("OK", null)
                .show();
    }

    /**
     * Modelni telefon xotirasidagi "Download/3D Market" papkasiga yuklab oladi.
     * Bepul model bo'lsa avtomatik "Yuklamalar" ro'yxatiga qo'shiladi.
     */
    protected void downloadProduct(final uz.model3d.market.data.Product p, final User user,
                                   final int snackOffsetPx, final Runnable after) {
        if (!p.isFree() && !p.owned && (user == null || user.id != p.sellerId) && (user == null || !user.isAdmin())) {
            ToastBar.warning(this, "Avval sotib oling", "Bu pullik model: savatcha orqali xarid qiling");
            return;
        }
        final java.io.File src = new java.io.File(p.modelPath == null ? "" : p.modelPath);
        if (!src.exists()) {
            ToastBar.error(this, "Fayl topilmadi", "Model fayli qurilmada mavjud emas");
            return;
        }
        Toast.makeText(this, "Yuklab olinmoqda...", Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            @Override public void run() {
                String res, err = null;
                try {
                    String name = p.modelName != null ? p.modelName : src.getName();
                    String base = p.title.replaceAll("[^\\p{L}\\p{N} _-]", "").trim().replace(' ', '_');
                    if (base.isEmpty()) base = "model";
                    res = uz.model3d.market.util.FileUtil.exportToDownloads(BaseActivity.this, src,
                            base + "_" + p.id + "." + uz.model3d.market.util.FileUtil.extension(name));
                    if (user != null && user.isBuyer()) db.addToLibrary(user.id, p.id, p.isFree() ? 0 : p.price);
                    db.incrementDownloads(p.id);
                } catch (Exception e) {
                    res = null;
                    err = e.getMessage();
                }
                final String path = res, error = err;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (isFinishing()) return;
                        if (path != null) {
                            p.owned = true;
                            SnackBar.show(BaseActivity.this, "Saqlandi: " + path, "OK", null, SnackBar.LONG, snackOffsetPx);
                        } else {
                            ToastBar.error(BaseActivity.this, "Yuklab bo'lmadi", error);
                        }
                        if (after != null) after.run();
                    }
                });
            }
        }).start();
    }

    protected void snack(CharSequence text) {
        SnackBar.show(this, text);
    }

    protected void hideKeyboard() {
        View v = getCurrentFocus();
        if (v != null) {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
        }
    }

    public int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    /** TextView dagi chap ikonani kichik o'lchamga keltiradi (badge'lar uchun). */
    public static void smallStartIcon(TextView tv, int sizePx) {
        Drawable[] ds = tv.getCompoundDrawablesRelative();
        Drawable d = ds[0];
        if (d == null) return;
        d = d.mutate();
        d.setBounds(0, 0, sizePx, sizePx);
        tv.setCompoundDrawablesRelative(d, ds[1], ds[2], ds[3]);
    }

    /** Rangli yumaloq fon (rol badge'i va h.k.). */
    public static Drawable pill(int color, float radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radiusPx);
        return g;
    }
}
