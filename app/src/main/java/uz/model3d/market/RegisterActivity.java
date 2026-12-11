package uz.model3d.market;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;

import uz.model3d.market.data.User;
import uz.model3d.market.ui.ToastBar;

/** Ro'yxatdan o'tish: faqat xaridor yoki sotuvchi (admin hisobini faqat admin yaratadi). */
public class RegisterActivity extends BaseActivity {

    private String role = User.ROLE_BUYER;
    private View optBuyer, optSeller;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_register);
        setupToolbar(getString(R.string.register_title), null, true);

        optBuyer = findViewById(R.id.opt_buyer);
        optSeller = findViewById(R.id.opt_seller);
        View.OnClickListener pick = new View.OnClickListener() {
            @Override public void onClick(View v) {
                role = v == optSeller ? User.ROLE_SELLER : User.ROLE_BUYER;
                updateRole();
            }
        };
        optBuyer.setOnClickListener(pick);
        optSeller.setOnClickListener(pick);
        updateRole();

        findViewById(R.id.btn_register).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { register(); }
        });
    }

    private void updateRole() {
        optBuyer.setSelected(User.ROLE_BUYER.equals(role));
        optSeller.setSelected(User.ROLE_SELLER.equals(role));
    }

    private void register() {
        hideKeyboard();
        EditText etName = findViewById(R.id.et_full_name);
        EditText etUser = findViewById(R.id.et_username);
        EditText etPass = findViewById(R.id.et_password);
        EditText etPass2 = findViewById(R.id.et_password2);
        String name = etName.getText().toString().trim();
        String user = etUser.getText().toString().trim();
        String p1 = etPass.getText().toString();
        String p2 = etPass2.getText().toString();

        if (name.length() < 3) { etName.setError("Ism kamida 3 belgi"); etName.requestFocus(); return; }
        if (!user.matches("[A-Za-z0-9_]{3,20}")) {
            etUser.setError("3-20 belgi: lotin harflari, raqam yoki _"); etUser.requestFocus(); return;
        }
        if (db.usernameExists(user, -1)) { etUser.setError("Bu login band"); etUser.requestFocus(); return; }
        if (p1.length() < 6) { etPass.setError("Parol kamida 6 belgi"); etPass.requestFocus(); return; }
        if (!p1.equals(p2)) { etPass2.setError("Parollar mos emas"); etPass2.requestFocus(); return; }

        long id = db.createUser(name, user, p1, role);
        if (id <= 0) {
            ToastBar.error(this, "Xatolik", "Hisob yaratilmadi, qayta urinib ko'ring");
            return;
        }
        Intent i = new Intent(this, LoginActivity.class);
        i.putExtra("username", user);
        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(i);
        finish();
    }
}
