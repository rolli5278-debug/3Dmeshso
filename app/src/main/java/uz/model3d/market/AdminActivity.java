package uz.model3d.market;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupMenu;
import android.widget.RadioGroup;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.ViewFlipper;

import java.util.ArrayList;
import java.util.List;

import uz.model3d.market.data.Product;
import uz.model3d.market.data.Seeder;
import uz.model3d.market.data.Session;
import uz.model3d.market.data.User;
import uz.model3d.market.ui.SnackBar;
import uz.model3d.market.ui.ToastBar;
import uz.model3d.market.util.FileUtil;
import uz.model3d.market.util.Fmt;
import uz.model3d.market.util.ImageLoader;

/** Admin paneli: barcha foydalanuvchilarni va kartochkalarni boshqarish, statistika. */
public class AdminActivity extends BaseActivity {

    private User me;
    private ViewFlipper flipper;
    private TextView[] tabs;
    private int tab;
    private View fab;

    private final List<User> users = new ArrayList<>();
    private UserAdapter userAdapter;
    private EditText etSearch;
    private TextView[] filters;
    private int filter; // 0 hammasi,1 admin,2 seller,3 buyer,4 bloklangan

    private final List<Product> products = new ArrayList<>();
    private ProductAdapter productAdapter;
    private View emptyProducts;
    private long lastBack;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        me = requireUser(User.ROLE_ADMIN);
        if (me == null) return;
        setContentView(R.layout.activity_admin);
        setupToolbar("Admin paneli", me.fullName, false);

        flipper = findViewById(R.id.flipper);
        fab = findViewById(R.id.fab);
        tabs = new TextView[]{findViewById(R.id.tab_users), findViewById(R.id.tab_products), findViewById(R.id.tab_stats)};
        for (int i = 0; i < tabs.length; i++) {
            final int idx = i;
            tabs[i].setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { selectTab(idx); }
            });
        }
        fab.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showUserDialog(null); }
        });

        // foydalanuvchilar
        etSearch = findViewById(R.id.et_user_search);
        etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) { loadUsers(); }
        });
        filters = new TextView[]{findViewById(R.id.f_all), findViewById(R.id.f_admin), findViewById(R.id.f_seller),
                findViewById(R.id.f_buyer), findViewById(R.id.f_blocked)};
        for (int i = 0; i < filters.length; i++) {
            final int idx = i;
            filters[i].setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { filter = idx; updateFilters(); loadUsers(); }
            });
        }
        updateFilters();
        ListView lvUsers = findViewById(R.id.list_users);
        userAdapter = new UserAdapter();
        lvUsers.setAdapter(userAdapter);
        lvUsers.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> p, View v, int pos, long id) { showUserActions(users.get(pos)); }
        });

        // kartochkalar
        emptyProducts = findViewById(R.id.empty_admin_products);
        BuyerActivity.setEmpty(emptyProducts, R.drawable.ic_cube, "Kartochkalar yo'q", "Sotuvchilar hali model joylamagan");
        ListView lvProducts = findViewById(R.id.list_products);
        productAdapter = new ProductAdapter();
        lvProducts.setAdapter(productAdapter);
        lvProducts.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> p, View v, int pos, long id) { openProduct(products.get(pos)); }
        });

        selectTab(savedInstanceState != null ? savedInstanceState.getInt("tab", 0) : 0);
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("tab", tab);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (me == null) return;
        if (Session.current(this) == null) { logout(); return; }
        reloadAll();
    }

    private void reloadAll() {
        loadUsers();
        loadProducts();
        loadStats();
    }

    private void selectTab(int t) {
        tab = t;
        flipper.setDisplayedChild(t);
        for (int i = 0; i < tabs.length; i++) tabs[i].setSelected(i == t);
        // scale=0 bo'lsa ham FAB o'z joyidagi bosishlarni "yutadi" (pastki kartochka menyusi ochilmaydi),
        // shuning uchun yashirilganda GONE qilinadi.
        fab.animate().cancel();
        if (t == 0) {
            fab.setVisibility(View.VISIBLE);
            fab.animate().scaleX(1f).scaleY(1f).setDuration(150).start();
        } else {
            fab.animate().scaleX(0f).scaleY(0f).setDuration(150).withEndAction(new Runnable() {
                @Override public void run() { if (tab != 0) fab.setVisibility(View.GONE); }
            }).start();
        }
        fab.setEnabled(t == 0);
        if (t == 2) loadStats();
        hideKeyboard();
    }

    // ------------------------------------------------------------ users
    private void updateFilters() {
        for (int i = 0; i < filters.length; i++) filters[i].setSelected(i == filter);
    }

    private void loadUsers() {
        String role = filter == 1 ? User.ROLE_ADMIN : filter == 2 ? User.ROLE_SELLER : filter == 3 ? User.ROLE_BUYER : null;
        users.clear();
        users.addAll(db.listUsers(etSearch.getText().toString(), role, filter == 4));
        userAdapter.notifyDataSetChanged();
        ((TextView) findViewById(R.id.tv_users_count)).setText(users.size() + " ta foydalanuvchi");
    }

    private void showUserActions(final User u) {
        final boolean self = u.id == me.id;
        String[] actions = {"Tahrirlash", u.blocked ? "Blokdan chiqarish" : "Bloklash", "Parolni tiklash", "O'chirish"};
        new AlertDialog.Builder(this)
                .setTitle(u.fullName + " (@" + u.username + ")")
                .setItems(actions, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        switch (which) {
                            case 0: showUserDialog(u); break;
                            case 1:
                                if (self) { ToastBar.warning(AdminActivity.this, "Ruxsat yo'q", "O'zingizni bloklay olmaysiz"); return; }
                                db.setBlocked(u.id, !u.blocked);
                                loadUsers();
                                SnackBar.show(AdminActivity.this, u.blocked ? "@" + u.username + " blokdan chiqarildi" : "@" + u.username + " bloklandi",
                                        "Bekor qilish", new Runnable() {
                                            @Override public void run() { db.setBlocked(u.id, u.blocked); loadUsers(); }
                                        });
                                break;
                            case 2: resetPassword(u); break;
                            case 3: confirmDeleteUser(u, self); break;
                        }
                    }
                })
                .show();
    }

    private void resetPassword(final User u) {
        final String pass = uz.model3d.market.util.Hash.randomPassword(10);
        new AlertDialog.Builder(this)
                .setTitle("Parolni tiklash")
                .setMessage("@" + u.username + " uchun yangi vaqtinchalik parol:\n\n" + pass + "\n\nTasdiqlaysizmi?")
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton("Tiklash", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        db.updateUser(u.id, u.fullName, u.username, u.role, u.blocked, pass);
                        ToastBar.success(AdminActivity.this, "Parol tiklandi", "Yangi parol: " + pass);
                    }
                })
                .show();
    }

    private void confirmDeleteUser(final User u, boolean self) {
        if (self) { ToastBar.warning(this, "Ruxsat yo'q", "O'z hisobingizni o'chira olmaysiz"); return; }
        if (u.isSeller() && db.sellerHasSales(u.id)) {
            // o'chirish xaridorlarning sotib olgan modellarini ham o'chirib yuboradi
            ToastBar.warning(this, "O'chirib bo'lmaydi", "Bu sotuvchining modellari sotilgan. Hisobni bloklang");
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Foydalanuvchini o'chirish")
                .setMessage("@" + u.username + " va unga tegishli barcha kartochkalar, savatcha va yuklamalar o'chiriladi.")
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        for (Product p : db.productsBySeller(u.id)) {
                            FileUtil.deleteQuietly(p.modelPath);
                            FileUtil.deleteQuietly(p.imagePath);
                        }
                        db.deleteUser(u.id);
                        reloadAll();
                        ToastBar.success(AdminActivity.this, "O'chirildi", "@" + u.username + " tizimdan o'chirildi");
                    }
                })
                .show();
    }

    /** Foydalanuvchi qo'shish (u == null) yoki tahrirlash. */
    private void showUserDialog(final User u) {
        final View v = LayoutInflater.from(this).inflate(R.layout.dialog_user_edit, null);
        final EditText etName = v.findViewById(R.id.et_full_name);
        final EditText etUser = v.findViewById(R.id.et_username);
        final EditText etPass = v.findViewById(R.id.et_password);
        final RadioGroup rg = v.findViewById(R.id.rg_role);
        final Switch swBlocked = v.findViewById(R.id.sw_blocked);
        if (u != null) {
            etName.setText(u.fullName);
            etUser.setText(u.username);
            rg.check(u.isAdmin() ? R.id.rb_admin : u.isSeller() ? R.id.rb_seller : R.id.rb_buyer);
            swBlocked.setChecked(u.blocked);
        } else {
            rg.check(R.id.rb_buyer);
            ((TextView) v.findViewById(R.id.tv_password_hint)).setText("Kamida 6 belgi");
        }
        final AlertDialog d = new AlertDialog.Builder(this)
                .setTitle(u == null ? "Yangi foydalanuvchi" : "Foydalanuvchini tahrirlash")
                .setView(v)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, null)
                .create();
        d.setOnShowListener(new DialogInterface.OnShowListener() {
            @Override public void onShow(DialogInterface di) {
                d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View b) {
                        String name = etName.getText().toString().trim();
                        String login = etUser.getText().toString().trim();
                        String pass = etPass.getText().toString();
                        int rid = rg.getCheckedRadioButtonId();
                        String role = rid == R.id.rb_admin ? User.ROLE_ADMIN : rid == R.id.rb_seller ? User.ROLE_SELLER : User.ROLE_BUYER;
                        boolean blocked = swBlocked.isChecked();
                        if (name.length() < 3) { etName.setError("Kamida 3 belgi"); return; }
                        if (!login.matches("[A-Za-z0-9_]{3,20}")) { etUser.setError("3-20 belgi: lotin harf, raqam, _"); return; }
                        if (db.usernameExists(login, u == null ? -1 : u.id)) { etUser.setError("Bu login band"); return; }
                        if ((u == null || !pass.isEmpty()) && pass.length() < 6) { etPass.setError("Kamida 6 belgi"); return; }
                        if (u != null && u.id == me.id && (blocked || !User.ROLE_ADMIN.equals(role))) {
                            ToastBar.warning(AdminActivity.this, "Ruxsat yo'q", "O'z admin huquqingizni olib tashlay olmaysiz");
                            return;
                        }
                        if (u == null) {
                            long id = db.createUser(name, login, pass, role);
                            if (blocked && id > 0) db.setBlocked(id, true);
                            ToastBar.success(AdminActivity.this, "Foydalanuvchi qo'shildi", "@" + login + " • " + User.roleTitle(role));
                        } else {
                            db.updateUser(u.id, name, login, role, blocked, pass.isEmpty() ? null : pass);
                            ToastBar.success(AdminActivity.this, "Saqlandi", "@" + login + " ma'lumotlari yangilandi");
                            if (u.id == me.id) {
                                me = db.getUser(me.id);
                                getActionBar().setSubtitle(me.fullName);
                            }
                        }
                        d.dismiss();
                        reloadAll();
                    }
                });
            }
        });
        d.show();
    }

    private class UserAdapter extends BaseAdapter {
        @Override public int getCount() { return users.size(); }
        @Override public Object getItem(int i) { return users.get(i); }
        @Override public long getItemId(int i) { return users.get(i).id; }

        @Override
        public View getView(int pos, View v, ViewGroup parent) {
            if (v == null) {
                v = LayoutInflater.from(AdminActivity.this).inflate(R.layout.item_user, parent, false);
                smallStartIcon((TextView) v.findViewById(R.id.tv_blocked), dp(13));
            }
            User u = users.get(pos);
            ((TextView) v.findViewById(R.id.tv_avatar)).setText(u.initials());
            ((TextView) v.findViewById(R.id.tv_name)).setText(u.fullName + (u.id == me.id ? " (siz)" : ""));
            ((TextView) v.findViewById(R.id.tv_login)).setText("@" + u.username + " • " + Fmt.date(u.createdAt));
            TextView role = v.findViewById(R.id.tv_role);
            role.setText(User.roleTitle(u.role));
            role.setBackground(pill(User.roleColor(u.role), dp(11)));
            v.findViewById(R.id.tv_blocked).setVisibility(u.blocked ? View.VISIBLE : View.GONE);
            v.setAlpha(u.blocked ? 0.65f : 1f);
            return v;
        }
    }

    // ------------------------------------------------------------ products
    private void loadProducts() {
        products.clear();
        products.addAll(db.allProducts());
        productAdapter.notifyDataSetChanged();
        emptyProducts.setVisibility(products.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void openProduct(Product p) {
        Intent i = new Intent(this, ProductDetailActivity.class);
        i.putExtra("id", p.id);
        startActivity(i);
    }

    private void showProductMenu(View anchor, final Product p) {
        PopupMenu pm = new PopupMenu(this, anchor);
        pm.getMenuInflater().inflate(R.menu.menu_product_item, pm.getMenu());
        pm.getMenu().findItem(R.id.pm_toggle).setTitle(p.active ? "Katalogdan yashirish" : "Faollashtirish");
        pm.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            @Override public boolean onMenuItemClick(MenuItem item) {
                int id = item.getItemId();
                if (id == R.id.pm_view) openProduct(p);
                else if (id == R.id.pm_edit) {
                    Intent i = new Intent(AdminActivity.this, EditProductActivity.class);
                    i.putExtra("id", p.id);
                    startActivity(i);
                } else if (id == R.id.pm_toggle) {
                    db.setProductActive(p.id, !p.active);
                    loadProducts();
                    SnackBar.show(AdminActivity.this, p.active ? "Kartochka yashirildi" : "Kartochka faollashtirildi");
                } else if (id == R.id.pm_delete) {
                    new AlertDialog.Builder(AdminActivity.this)
                            .setTitle("Kartochkani o'chirish")
                            .setMessage("\"" + p.title + "\" (" + p.sellerName + ") o'chirilsinmi?\n\n" +
                                    "Sotib olganlar bo'lsa, ularning yuklamalarida saqlanib qoladi.")
                            .setNegativeButton(R.string.cancel, null)
                            .setPositiveButton(R.string.delete, new DialogInterface.OnClickListener() {
                                @Override public void onClick(DialogInterface d, int w) {
                                    if (db.deleteProduct(p.id)) {
                                        FileUtil.deleteQuietly(p.modelPath);
                                        FileUtil.deleteQuietly(p.imagePath);
                                    }
                                    reloadAll();
                                    SnackBar.show(AdminActivity.this, "Kartochka o'chirildi");
                                }
                            }).show();
                }
                return true;
            }
        });
        pm.show();
    }

    private class ProductAdapter extends BaseAdapter {
        @Override public int getCount() { return products.size(); }
        @Override public Object getItem(int i) { return products.get(i); }
        @Override public long getItemId(int i) { return products.get(i).id; }

        @Override
        public View getView(int pos, View v, ViewGroup parent) {
            if (v == null) v = LayoutInflater.from(AdminActivity.this).inflate(R.layout.item_seller_product, parent, false);
            final Product p = products.get(pos);
            ImageLoader.load((ImageView) v.findViewById(R.id.iv_image), p.imagePath, dp(140));
            ((TextView) v.findViewById(R.id.tv_title)).setText(p.title);
            ((TextView) v.findViewById(R.id.tv_price)).setText(Fmt.price(p.price));
            TextView status = v.findViewById(R.id.tv_status);
            status.setText(p.active ? "Faol" : "Yashirin");
            status.setTextColor(getColor(p.active ? R.color.success : R.color.text_secondary));
            ((TextView) v.findViewById(R.id.tv_meta)).setText(p.sellerName + " • " + p.downloads + " yuklash");
            v.setAlpha(p.active ? 1f : 0.6f);
            final View more = v.findViewById(R.id.btn_more);
            more.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View view) { showProductMenu(more, p); }
            });
            return v;
        }
    }

    // ------------------------------------------------------------ stats
    private void loadStats() {
        LinearLayout box = findViewById(R.id.stats_container);
        box.removeAllViews();
        long usersAll = db.scalarLong("SELECT COUNT(*) FROM users");
        long admins = db.scalarLong("SELECT COUNT(*) FROM users WHERE role='admin'");
        long sellers = db.scalarLong("SELECT COUNT(*) FROM users WHERE role='seller'");
        long buyers = db.scalarLong("SELECT COUNT(*) FROM users WHERE role='buyer'");
        long blocked = db.scalarLong("SELECT COUNT(*) FROM users WHERE blocked=1");
        long prods = db.scalarLong("SELECT COUNT(*) FROM products WHERE deleted=0");
        long active = db.scalarLong("SELECT COUNT(*) FROM products WHERE active=1 AND deleted=0");
        long free = db.scalarLong("SELECT COUNT(*) FROM products WHERE price=0 AND deleted=0");
        long sales = db.scalarLong("SELECT COUNT(*) FROM library WHERE price>0");
        long revenue = db.scalarLong("SELECT IFNULL(SUM(price),0) FROM library");
        long downloads = db.scalarLong("SELECT IFNULL(SUM(downloads),0) FROM products");
        long inCarts = db.scalarLong("SELECT COUNT(*) FROM cart");

        addStat(box, R.drawable.ic_people, "Foydalanuvchilar", String.valueOf(usersAll),
                admins + " admin\n" + sellers + " sotuvchi\n" + buyers + " xaridor");
        addStat(box, R.drawable.ic_block, "Bloklanganlar", String.valueOf(blocked), "");
        addStat(box, R.drawable.ic_cube, "Kartochkalar", String.valueOf(prods),
                active + " faol\n" + free + " bepul\n" + (prods - free) + " pullik");
        addStat(box, R.drawable.ic_cart, "Sotuvlar", String.valueOf(sales), inCarts + " ta savatchada");
        addStat(box, R.drawable.ic_stats, "Umumiy aylanma", Fmt.money(revenue), "test to'lovlar");
        addStat(box, R.drawable.ic_download, "Yuklab olishlar", String.valueOf(downloads), "");
    }

    private void addStat(LinearLayout box, int icon, String label, String value, String extra) {
        View v = LayoutInflater.from(this).inflate(R.layout.item_stat, box, false);
        ((ImageView) v.findViewById(R.id.iv_icon)).setImageResource(icon);
        ((TextView) v.findViewById(R.id.tv_label)).setText(label);
        ((TextView) v.findViewById(R.id.tv_value)).setText(value);
        ((TextView) v.findViewById(R.id.tv_extra)).setText(extra);
        box.addView(v);
    }

    // ------------------------------------------------------------ menu
    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_admin, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.action_refresh) {
            reloadAll();
            Toast.makeText(this, "Yangilandi", Toast.LENGTH_SHORT).show();
            return true;
        }
        if (id == R.id.action_change_password) { showChangePasswordDialog(me.id); return true; }
        if (id == R.id.action_logout) { confirmLogout(); return true; }
        if (id == R.id.action_reset_demo) {
            new AlertDialog.Builder(this)
                    .setTitle(R.string.reset_demo)
                    .setMessage("Barcha foydalanuvchilar, kartochkalar va xaridlar o'chirilib, boshlang'ich sinov ma'lumotlari tiklanadi. " +
                            "Admin paroli ham standart holatga qaytadi.")
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton("Tiklash", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface d, int w) {
                            Seeder.reset(getApplicationContext());
                            User admin = db.authenticate(Seeder.ADMIN_LOGIN, Seeder.ADMIN_PASSWORD);
                            if (admin == null) { logout(); return; }
                            Session.login(AdminActivity.this, admin.id);
                            me = admin;
                            ImageLoader.evict(null);
                            reloadAll();
                            ToastBar.success(AdminActivity.this, "Tiklandi", "Sinov ma'lumotlari qayta yaratildi");
                        }
                    })
                    .show();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    public void onBackPressed() {
        if (tab != 0) { selectTab(0); return; }
        long now = System.currentTimeMillis();
        if (now - lastBack < 2000) { super.onBackPressed(); return; }
        lastBack = now;
        Toast.makeText(this, "Chiqish uchun yana bir marta bosing", Toast.LENGTH_SHORT).show();
    }
}
