package uz.model3d.market;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.ViewFlipper;

import java.util.ArrayList;
import java.util.List;

import uz.model3d.market.data.Db;
import uz.model3d.market.data.Product;
import uz.model3d.market.data.Seeder;
import uz.model3d.market.data.User;
import uz.model3d.market.ui.SnackBar;
import uz.model3d.market.ui.ToastBar;
import uz.model3d.market.util.Fmt;
import uz.model3d.market.util.ImageLoader;

/** Xaridor oynasi: Katalog, Savatcha, Yuklamalar va Profil (pastki navigatsiya bilan). */
public class BuyerActivity extends BaseActivity {

    private static final int TAB_CATALOG = 0, TAB_CART = 1, TAB_LIBRARY = 2, TAB_PROFILE = 3;
    private static final String[] SORTS = {"Yangilari", "Arzonroq", "Qimmatroq", "Ommabop", "Nomi (A-Z)"};

    private User user;
    private ViewFlipper flipper;
    private View[] navItems;
    private TextView cartBadge;
    private int tab = TAB_CATALOG;

    // katalog
    private EditText etSearch;
    private TextView chipAll, chipFree, chipPaid, tvResultCount;
    private Spinner spCategory, spSort;
    private int priceFilter = Db.PRICE_ALL;
    private final List<Product> catalog = new ArrayList<>();
    private ProductGridAdapter gridAdapter;
    private View emptyCatalog;

    // savatcha / yuklamalar
    private final List<Product> cart = new ArrayList<>();
    private final List<Product> library = new ArrayList<>();
    private RowAdapter cartAdapter, libraryAdapter;
    private View emptyCart, emptyLibrary, cartSummary;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable searchTask;
    private AlertDialog checkoutDialog;
    private long lastBack;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        user = requireUser(User.ROLE_BUYER);
        if (user == null) return;
        setContentView(R.layout.activity_buyer);
        setupToolbar(getString(R.string.app_name), "Salom, " + user.fullName.split(" ")[0] + "!", false);

        flipper = findViewById(R.id.flipper);
        cartBadge = findViewById(R.id.cart_badge);
        navItems = new View[]{findViewById(R.id.nav_catalog), findViewById(R.id.nav_cart),
                findViewById(R.id.nav_library), findViewById(R.id.nav_profile)};
        for (int i = 0; i < navItems.length; i++) {
            final int idx = i;
            navItems[i].setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { selectTab(idx); }
            });
        }

        initCatalog();
        initCart();
        initLibrary();
        initProfile();
        selectTab(savedInstanceState != null ? savedInstanceState.getInt("tab", TAB_CATALOG) : TAB_CATALOG);
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("tab", tab);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        int t = intent.getIntExtra("tab", -1);
        if (t >= 0 && flipper != null) selectTab(t);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (user == null) return;
        refreshAll();
    }

    @Override
    protected void onDestroy() {
        // Ekran burilganda (yoki yopilganda) kechiktirilgan to'lov eski oynaga murojaat qilmasligi kerak:
        // aks holda Dialog.dismiss() "not attached to window manager" bilan ilovani yopadi.
        handler.removeCallbacksAndMessages(null);
        if (checkoutDialog != null && checkoutDialog.isShowing()) checkoutDialog.dismiss();
        checkoutDialog = null;
        super.onDestroy();
    }

    private void refreshAll() {
        loadCatalog();
        loadCart();
        loadLibrary();
        bindProfile();
    }

    // ------------------------------------------------------------ navigation
    private void selectTab(int t) {
        tab = t;
        flipper.setDisplayedChild(t);
        for (int i = 0; i < navItems.length; i++) navItems[i].setSelected(i == t);
        String[] titles = {getString(R.string.app_name), getString(R.string.tab_cart),
                getString(R.string.tab_library), getString(R.string.tab_profile)};
        getActionBar().setTitle(titles[t]);
        getActionBar().setSubtitle(t == TAB_CATALOG ? "Salom, " + user.fullName.split(" ")[0] + "!" : null);
        hideKeyboard();
        SnackBar.dismiss();
    }

    private int navHeight() {
        return findViewById(R.id.bottom_nav).getHeight();
    }

    @Override
    public void onBackPressed() {
        if (tab != TAB_CATALOG) { selectTab(TAB_CATALOG); return; }
        long now = System.currentTimeMillis();
        if (now - lastBack < 2000) { super.onBackPressed(); return; }
        lastBack = now;
        Toast.makeText(this, "Chiqish uchun yana bir marta bosing", Toast.LENGTH_SHORT).show();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_buyer, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.action_cart) { selectTab(TAB_CART); return true; }
        if (id == R.id.action_logout) { confirmLogout(); return true; }
        return super.onOptionsItemSelected(item);
    }

    // ------------------------------------------------------------ catalog
    private void initCatalog() {
        etSearch = findViewById(R.id.et_search);
        chipAll = findViewById(R.id.chip_all);
        chipFree = findViewById(R.id.chip_free);
        chipPaid = findViewById(R.id.chip_paid);
        spCategory = findViewById(R.id.sp_category);
        spSort = findViewById(R.id.sp_sort);
        tvResultCount = findViewById(R.id.tv_result_count);
        emptyCatalog = findViewById(R.id.empty_catalog);
        setEmpty(emptyCatalog, R.drawable.ic_search, getString(R.string.empty_catalog), getString(R.string.empty_catalog_sub));

        View.OnClickListener chip = new View.OnClickListener() {
            @Override public void onClick(View v) {
                priceFilter = v == chipFree ? Db.PRICE_FREE : v == chipPaid ? Db.PRICE_PAID : Db.PRICE_ALL;
                updateChips();
                loadCatalog();
            }
        };
        chipAll.setOnClickListener(chip);
        chipFree.setOnClickListener(chip);
        chipPaid.setOnClickListener(chip);
        updateChips();

        List<String> cats = new ArrayList<>();
        cats.add("Barcha kategoriyalar");
        for (String c : Seeder.CATEGORIES) cats.add(c);
        ArrayAdapter<String> ca = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, cats);
        ca.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spCategory.setAdapter(ca);
        ArrayAdapter<String> sa = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, SORTS);
        sa.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spSort.setAdapter(sa);
        AdapterView.OnItemSelectedListener reload = new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View v, int pos, long id) { loadCatalog(); }
            @Override public void onNothingSelected(AdapterView<?> p) {}
        };
        spCategory.setOnItemSelectedListener(reload);
        spSort.setOnItemSelectedListener(reload);

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                if (searchTask != null) handler.removeCallbacks(searchTask);
                searchTask = new Runnable() { @Override public void run() { loadCatalog(); } };
                handler.postDelayed(searchTask, 250);
            }
        });

        GridView grid = findViewById(R.id.grid);
        gridAdapter = new ProductGridAdapter();
        grid.setAdapter(gridAdapter);
        grid.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                openDetail(catalog.get(pos));
            }
        });
    }

    private void updateChips() {
        chipAll.setSelected(priceFilter == Db.PRICE_ALL);
        chipFree.setSelected(priceFilter == Db.PRICE_FREE);
        chipPaid.setSelected(priceFilter == Db.PRICE_PAID);
    }

    private void loadCatalog() {
        if (gridAdapter == null) return;
        int ci = spCategory.getSelectedItemPosition();
        String cat = ci > 0 ? Seeder.CATEGORIES[ci - 1] : null;
        int sort = Math.max(0, spSort.getSelectedItemPosition());
        catalog.clear();
        catalog.addAll(db.catalog(user.id, etSearch.getText().toString(), priceFilter, cat, sort));
        gridAdapter.notifyDataSetChanged();
        tvResultCount.setText(catalog.size() + " ta model topildi");
        emptyCatalog.setVisibility(catalog.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void openDetail(Product p) {
        Intent i = new Intent(this, ProductDetailActivity.class);
        i.putExtra("id", p.id);
        startActivity(i);
    }

    private void quickAction(final Product p) {
        if (p.owned || p.isFree()) {
            downloadProduct(p, user, navHeight(), new Runnable() {
                @Override public void run() { loadCatalog(); loadLibrary(); }
            });
        } else if (p.inCart) {
            selectTab(TAB_CART);
        } else {
            db.addToCart(user.id, p.id);
            p.inCart = true;
            gridAdapter.notifyDataSetChanged();
            loadCart();
            SnackBar.show(this, "\"" + p.title + "\" savatchaga qo'shildi", "Savatcha", new Runnable() {
                @Override public void run() { selectTab(TAB_CART); }
            }, SnackBar.LONG, navHeight());
        }
    }

    private class ProductGridAdapter extends BaseAdapter {
        @Override public int getCount() { return catalog.size(); }
        @Override public Object getItem(int i) { return catalog.get(i); }
        @Override public long getItemId(int i) { return catalog.get(i).id; }

        @Override
        public View getView(int pos, View v, ViewGroup parent) {
            if (v == null) {
                v = LayoutInflater.from(BuyerActivity.this).inflate(R.layout.item_product, parent, false);
                smallStartIcon((TextView) v.findViewById(R.id.tv_3d_badge), dp(12));
            }
            final Product p = catalog.get(pos);
            ImageLoader.load((ImageView) v.findViewById(R.id.iv_image), p.imagePath, dp(200));
            ((TextView) v.findViewById(R.id.tv_title)).setText(p.title);
            ((TextView) v.findViewById(R.id.tv_seller)).setText(p.sellerName);
            ((TextView) v.findViewById(R.id.tv_price)).setText(Fmt.price(p.price));
            TextView badge = v.findViewById(R.id.tv_price_badge);
            if (p.owned) {
                badge.setText("✓ Sizda bor");
                badge.setBackgroundResource(R.drawable.bg_badge_3d);
            } else if (p.isFree()) {
                badge.setText("BEPUL");
                badge.setBackgroundResource(R.drawable.bg_badge_free);
            } else {
                badge.setText(p.category);
                badge.setBackgroundResource(R.drawable.bg_badge_price);
            }
            ((TextView) v.findViewById(R.id.tv_3d_badge)).setText(p.extension().toUpperCase());
            ImageView quick = v.findViewById(R.id.btn_quick);
            if (p.owned || p.isFree()) quick.setImageResource(R.drawable.ic_download);
            else if (p.inCart) quick.setImageResource(R.drawable.ic_check);
            else quick.setImageResource(R.drawable.ic_add);
            quick.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View view) { quickAction(p); }
            });
            return v;
        }
    }

    // ------------------------------------------------------------ cart
    private void initCart() {
        emptyCart = findViewById(R.id.empty_cart);
        cartSummary = findViewById(R.id.cart_summary);
        setEmpty(emptyCart, R.drawable.ic_cart, getString(R.string.empty_cart), getString(R.string.empty_cart_sub));
        ListView lv = findViewById(R.id.list_cart);
        cartAdapter = new RowAdapter(cart, true);
        lv.setAdapter(cartAdapter);
        lv.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> p, View v, int pos, long id) { openDetail(cart.get(pos)); }
        });
        findViewById(R.id.btn_checkout).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showCheckout(); }
        });
    }

    private void loadCart() {
        cart.clear();
        cart.addAll(db.cart(user.id));
        cartAdapter.notifyDataSetChanged();
        ((TextView) findViewById(R.id.tv_cart_total)).setText(Fmt.money(availableTotal()));
        ((TextView) findViewById(R.id.tv_cart_count)).setText(availableCount() + " ta model • " + getString(R.string.total));
        findViewById(R.id.btn_checkout).setEnabled(availableCount() > 0);
        boolean empty = cart.isEmpty();
        emptyCart.setVisibility(empty ? View.VISIBLE : View.GONE);
        cartSummary.setVisibility(empty ? View.GONE : View.VISIBLE);
        cartBadge.setVisibility(empty ? View.GONE : View.VISIBLE);
        cartBadge.setText(String.valueOf(cart.size()));
    }

    /** Faqat hozir sotib olish mumkin bo'lgan modellar hisoblanadi. */
    private int availableCount() {
        int n = 0;
        for (Product p : cart) if (p.available) n++;
        return n;
    }

    private long availableTotal() {
        long total = 0;
        for (Product p : cart) if (p.available) total += p.price;
        return total;
    }

    private void removeFromCart(final Product p) {
        db.removeFromCart(user.id, p.id);
        loadCart();
        loadCatalog();
        SnackBar.show(this, "Savatchadan olib tashlandi", "Qaytarish", new Runnable() {
            @Override public void run() {
                db.addToCart(user.id, p.id);
                loadCart();
                loadCatalog();
            }
        }, SnackBar.LONG, navHeight());
    }

    private void showCheckout() {
        final int count = availableCount();
        if (count == 0) {
            ToastBar.warning(this, "Sotib olib bo'lmaydi", "Savatchadagi modellar hozir sotuvda emas");
            return;
        }
        final long total = availableTotal();
        final View v = LayoutInflater.from(this).inflate(R.layout.dialog_checkout, null);
        ((TextView) v.findViewById(R.id.tv_holder)).setText(user.fullName.toUpperCase());
        ((TextView) v.findViewById(R.id.tv_items)).setText(count + " ta model");
        ((TextView) v.findViewById(R.id.tv_total)).setText(Fmt.money(total));
        final AlertDialog d = checkoutDialog = new AlertDialog.Builder(this)
                .setTitle("To'lovni tasdiqlash")
                .setView(v)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton("To'lash", null)
                .create();
        d.setOnShowListener(new DialogInterface.OnShowListener() {
            @Override public void onShow(DialogInterface di) {
                d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View b) {
                        v.findViewById(R.id.progress_box).setVisibility(View.VISIBLE);
                        d.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
                        d.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);
                        d.setCancelable(false);
                        handler.postDelayed(new Runnable() {
                            @Override public void run() {
                                if (isFinishing() || isDestroyed()) return;
                                int n = db.checkout(user.id);
                                d.dismiss();
                                checkoutDialog = null;
                                refreshAll();
                                if (n == 0) {
                                    ToastBar.warning(BuyerActivity.this, "To'lov amalga oshmadi",
                                            "Modellar sotuvdan olingan. Savatchani tekshiring");
                                    return;
                                }
                                selectTab(TAB_LIBRARY);
                                ToastBar.success(BuyerActivity.this, "To'lov muvaffaqiyatli!",
                                        n + " ta model yuklamalarga qo'shildi");
                            }
                        }, 1500);
                    }
                });
            }
        });
        d.show();
    }

    // ------------------------------------------------------------ library
    private void initLibrary() {
        emptyLibrary = findViewById(R.id.empty_library);
        setEmpty(emptyLibrary, R.drawable.ic_download, getString(R.string.empty_library), getString(R.string.empty_library_sub));
        ListView lv = findViewById(R.id.list_library);
        libraryAdapter = new RowAdapter(library, false);
        lv.setAdapter(libraryAdapter);
        lv.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> p, View v, int pos, long id) { openDetail(library.get(pos)); }
        });
    }

    private void loadLibrary() {
        library.clear();
        library.addAll(db.library(user.id));
        libraryAdapter.notifyDataSetChanged();
        emptyLibrary.setVisibility(library.isEmpty() ? View.VISIBLE : View.GONE);
    }

    /** Savatcha va yuklamalar ro'yxati uchun umumiy adapter. */
    private class RowAdapter extends BaseAdapter {
        final List<Product> data;
        final boolean isCart;

        RowAdapter(List<Product> data, boolean isCart) { this.data = data; this.isCart = isCart; }

        @Override public int getCount() { return data.size(); }
        @Override public Object getItem(int i) { return data.get(i); }
        @Override public long getItemId(int i) { return data.get(i).id; }

        @Override
        public View getView(int pos, View v, ViewGroup parent) {
            if (v == null) v = LayoutInflater.from(BuyerActivity.this).inflate(R.layout.item_cart, parent, false);
            final Product p = data.get(pos);
            ImageLoader.load((ImageView) v.findViewById(R.id.iv_image), p.imagePath, dp(120));
            ((TextView) v.findViewById(R.id.tv_title)).setText(p.title);
            ((TextView) v.findViewById(R.id.tv_sub)).setText(p.sellerName + " • " + p.extension().toUpperCase());
            TextView price = v.findViewById(R.id.tv_price);
            ImageView act = v.findViewById(R.id.btn_action);
            v.setAlpha(isCart && !p.available ? 0.55f : 1f);
            price.setTextColor(getColor(isCart && !p.available ? R.color.error : R.color.primary));
            if (isCart) {
                price.setText(p.available ? Fmt.price(p.price) : "Sotuvda emas • to'lovga kirmaydi");
                act.setImageResource(R.drawable.ic_delete);
                act.setColorFilter(getColor(R.color.error));
                act.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View view) { removeFromCart(p); }
                });
            } else {
                price.setText(p.isFree() ? "Bepul • yuklab olingan" : "Sotib olingan");
                act.setImageResource(R.drawable.ic_download);
                act.setColorFilter(getColor(R.color.primary));
                act.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View view) { downloadProduct(p, user, navHeight(), null); }
                });
            }
            return v;
        }
    }

    // ------------------------------------------------------------ profile
    private void initProfile() {
        findViewById(R.id.row_change_password).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showChangePasswordDialog(user.id); }
        });
        findViewById(R.id.row_about).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showAbout(); }
        });
        findViewById(R.id.row_logout).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { confirmLogout(); }
        });
    }

    private void bindProfile() {
        ((TextView) findViewById(R.id.tv_avatar)).setText(user.initials());
        ((TextView) findViewById(R.id.tv_profile_name)).setText(user.fullName);
        ((TextView) findViewById(R.id.tv_profile_login)).setText("@" + user.username);
        ((TextView) findViewById(R.id.tv_profile_role)).setText(User.roleTitle(user.role));
        ((TextView) findViewById(R.id.tv_stat1)).setText(String.valueOf(db.libraryCount(user.id)));
        ((TextView) findViewById(R.id.tv_stat1_label)).setText("Modellarim");
        ((TextView) findViewById(R.id.tv_stat2)).setText(String.valueOf(db.cartCount(user.id)));
        ((TextView) findViewById(R.id.tv_stat2_label)).setText("Savatchada");
        ((TextView) findViewById(R.id.tv_stat3)).setText(Fmt.shortMoney(db.spentBy(user.id)));
        ((TextView) findViewById(R.id.tv_stat3_label)).setText("Sarflangan");
    }

    // ------------------------------------------------------------ helpers
    static void setEmpty(View empty, int icon, String title, String sub) {
        ((ImageView) empty.findViewById(R.id.empty_icon)).setImageResource(icon);
        ((TextView) empty.findViewById(R.id.empty_title)).setText(title);
        ((TextView) empty.findViewById(R.id.empty_sub)).setText(sub);
    }
}
