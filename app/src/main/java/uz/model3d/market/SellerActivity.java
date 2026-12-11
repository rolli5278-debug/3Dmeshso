package uz.model3d.market;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

import uz.model3d.market.data.Product;
import uz.model3d.market.data.User;
import uz.model3d.market.ui.SnackBar;
import uz.model3d.market.util.FileUtil;
import uz.model3d.market.util.Fmt;
import uz.model3d.market.util.ImageLoader;

/** Sotuvchi paneli: statistika, o'z kartochkalari ro'yxati va yangi kartochka yaratish. */
public class SellerActivity extends BaseActivity {

    private User user;
    private final List<Product> items = new ArrayList<>();
    private Adapter adapter;
    private View empty;
    private long lastBack;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        user = requireUser(User.ROLE_SELLER);
        if (user == null) return;
        setContentView(R.layout.activity_seller);
        setupToolbar("Sotuvchi paneli", user.fullName, false);

        empty = findViewById(R.id.empty_seller);
        BuyerActivity.setEmpty(empty, R.drawable.ic_store, getString(R.string.empty_seller), getString(R.string.empty_seller_sub));
        ListView lv = findViewById(R.id.list);
        adapter = new Adapter();
        lv.setAdapter(adapter);
        lv.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> p, View v, int pos, long id) { openDetail(items.get(pos)); }
        });
        findViewById(R.id.fab).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { newCard(); }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (user != null) load();
    }

    private void load() {
        items.clear();
        items.addAll(db.productsBySeller(user.id));
        adapter.notifyDataSetChanged();
        empty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
        long[] s = db.sellerStats(user.id);
        ((TextView) findViewById(R.id.tv_stat_cards)).setText(String.valueOf(s[0]));
        ((TextView) findViewById(R.id.tv_stat_sales)).setText(String.valueOf(s[1]));
        ((TextView) findViewById(R.id.tv_stat_revenue)).setText(Fmt.money(s[2]));
    }

    private void newCard() {
        startActivity(new Intent(this, EditProductActivity.class));
    }

    private void openDetail(Product p) {
        Intent i = new Intent(this, ProductDetailActivity.class);
        i.putExtra("id", p.id);
        startActivity(i);
    }

    private void edit(Product p) {
        Intent i = new Intent(this, EditProductActivity.class);
        i.putExtra("id", p.id);
        startActivity(i);
    }

    private void confirmDelete(final Product p) {
        new AlertDialog.Builder(this)
                .setTitle("Kartochkani o'chirish")
                .setMessage("\"" + p.title + "\" o'chiriladi. Agar uni sotib olganlar bo'lsa, " +
                        "ularning yuklamalarida saqlanib qoladi. Davom etasizmi?")
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        if (db.deleteProduct(p.id)) { // sotilgan bo'lsa fayllar xaridorlar uchun qoladi
                            FileUtil.deleteQuietly(p.modelPath);
                            FileUtil.deleteQuietly(p.imagePath);
                        }
                        load();
                        SnackBar.show(SellerActivity.this, "Kartochka o'chirildi");
                    }
                })
                .show();
    }

    private void showItemMenu(View anchor, final Product p) {
        PopupMenu pm = new PopupMenu(this, anchor);
        pm.getMenuInflater().inflate(R.menu.menu_product_item, pm.getMenu());
        pm.getMenu().findItem(R.id.pm_toggle).setTitle(p.active ? "Katalogdan yashirish" : "Katalogda ko'rsatish");
        pm.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            @Override public boolean onMenuItemClick(MenuItem item) {
                int id = item.getItemId();
                if (id == R.id.pm_view) openDetail(p);
                else if (id == R.id.pm_edit) edit(p);
                else if (id == R.id.pm_toggle) {
                    db.setProductActive(p.id, !p.active);
                    load();
                    SnackBar.show(SellerActivity.this, !p.active ? "Kartochka katalogda ko'rsatildi" : "Kartochka katalogdan yashirildi",
                            "Bekor qilish", new Runnable() {
                                @Override public void run() { db.setProductActive(p.id, p.active); load(); }
                            });
                } else if (id == R.id.pm_delete) confirmDelete(p);
                return true;
            }
        });
        pm.show();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_seller, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.action_add) { newCard(); return true; }
        if (id == R.id.action_change_password) { showChangePasswordDialog(user.id); return true; }
        if (id == R.id.action_about) { showAbout(); return true; }
        if (id == R.id.action_logout) { confirmLogout(); return true; }
        return super.onOptionsItemSelected(item);
    }

    @Override
    public void onBackPressed() {
        long now = System.currentTimeMillis();
        if (now - lastBack < 2000) { super.onBackPressed(); return; }
        lastBack = now;
        Toast.makeText(this, "Chiqish uchun yana bir marta bosing", Toast.LENGTH_SHORT).show();
    }

    private class Adapter extends BaseAdapter {
        @Override public int getCount() { return items.size(); }
        @Override public Object getItem(int i) { return items.get(i); }
        @Override public long getItemId(int i) { return items.get(i).id; }

        @Override
        public View getView(int pos, View v, ViewGroup parent) {
            if (v == null) v = LayoutInflater.from(SellerActivity.this).inflate(R.layout.item_seller_product, parent, false);
            final Product p = items.get(pos);
            ImageLoader.load((ImageView) v.findViewById(R.id.iv_image), p.imagePath, dp(140));
            ((TextView) v.findViewById(R.id.tv_title)).setText(p.title);
            ((TextView) v.findViewById(R.id.tv_price)).setText(Fmt.price(p.price));
            TextView status = v.findViewById(R.id.tv_status);
            status.setText(p.active ? "Faol" : "Yashirin");
            status.setTextColor(getColor(p.active ? R.color.success : R.color.text_secondary));
            int sales = db.salesOf(p.id);
            ((TextView) v.findViewById(R.id.tv_meta)).setText(p.extension().toUpperCase() + " • " + p.downloads
                    + " yuklash • " + sales + " sotuv");
            v.setAlpha(p.active ? 1f : 0.6f);
            final View more = v.findViewById(R.id.btn_more);
            more.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View view) { showItemMenu(more, p); }
            });
            return v;
        }
    }
}
