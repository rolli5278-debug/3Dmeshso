package uz.model3d.market;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import java.io.File;

import uz.model3d.market.data.Product;
import uz.model3d.market.data.Session;
import uz.model3d.market.data.User;
import uz.model3d.market.gl.ModelViewerView;
import uz.model3d.market.ui.SnackBar;
import uz.model3d.market.ui.ToastBar;
import uz.model3d.market.util.FileUtil;
import uz.model3d.market.util.Fmt;
import uz.model3d.market.util.ImageLoader;

/** Kartochka tafsilotlari: rasm / interaktiv 3D ko'rinish, narx, tavsif va rolga mos amallar. */
public class ProductDetailActivity extends BaseActivity implements ModelViewerView.Listener {

    private User user;
    private Product p;
    private long productId;
    private ModelViewerView viewer;
    private TextView segPhoto, seg3d, tvViewerMsg;
    private View viewerHolder;
    private ImageView ivImage;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        user = requireUser(null);
        if (user == null) return;
        productId = getIntent().getLongExtra("id", -1);
        p = db.getProduct(productId, user.id);
        if (p == null) {
            finish();
            return;
        }
        setContentView(R.layout.activity_product_detail);
        setupToolbar(p.title, p.category, true);

        ivImage = findViewById(R.id.iv_image);
        viewerHolder = findViewById(R.id.viewer_holder);
        tvViewerMsg = findViewById(R.id.tv_viewer_msg);
        segPhoto = findViewById(R.id.seg_photo);
        seg3d = findViewById(R.id.seg_3d);
        smallStartIcon(segPhoto, dp(16));
        smallStartIcon(seg3d, dp(16));
        segPhoto.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showPhoto(); }
        });
        seg3d.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { show3d(); }
        });
        findViewById(R.id.btn_fullscreen).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openFullscreen(); }
        });
        bind();
        if (p.imagePath == null || !new File(p.imagePath).exists()) show3d(); else showPhoto();
    }

    private void bind() {
        ImageLoader.load(ivImage, p.imagePath, getResources().getDisplayMetrics().widthPixels);
        ((TextView) findViewById(R.id.tv_title)).setText(p.title);
        ((TextView) findViewById(R.id.tv_price)).setText(Fmt.price(p.price));
        ((TextView) findViewById(R.id.tv_category)).setText(p.category == null ? "Boshqa" : p.category);
        ((TextView) findViewById(R.id.tv_downloads)).setText(p.downloads + " marta yuklangan • " + Fmt.date(p.createdAt));
        ((TextView) findViewById(R.id.tv_seller)).setText(p.sellerName);
        String sellerInitial = p.sellerName == null || p.sellerName.isEmpty() ? "?" : p.sellerName.substring(0, 1).toUpperCase();
        ((TextView) findViewById(R.id.tv_seller_avatar)).setText(sellerInitial);
        ((TextView) findViewById(R.id.tv_description)).setText(
                p.description == null || p.description.trim().isEmpty() ? "Tavsif kiritilmagan." : p.description);
        ((TextView) findViewById(R.id.tv_file_name)).setText(p.modelName);
        ((TextView) findViewById(R.id.tv_file_meta)).setText(p.extension().toUpperCase() + " • " + FileUtil.humanSize(p.modelSize)
                + (p.isPreviewable() ? " • 3D ko'rish mavjud" : " • 3D ko'rish: faqat OBJ/STL"));
        if (!p.active) {
            getActionBar().setSubtitle("Faolsiz (katalogda ko'rinmaydi)");
        }
        bindActions();
    }

    private void bindActions() {
        Button primary = findViewById(R.id.btn_primary);
        Button secondary = findViewById(R.id.btn_secondary);
        secondary.setText(R.string.view_3d);
        secondary.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openFullscreen(); }
        });

        if (user.isAdmin()) {
            primary.setText(p.active ? "Faolsizlantirish" : "Faollashtirish");
            primary.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    db.setProductActive(p.id, !p.active);
                    p.active = !p.active;
                    getActionBar().setSubtitle(p.active ? p.category : "Faolsiz (katalogda ko'rinmaydi)");
                    bindActions();
                    SnackBar.show(ProductDetailActivity.this, p.active ? "Kartochka faollashtirildi" : "Kartochka katalogdan yashirildi",
                            null, null, SnackBar.SHORT, actionBarHeight());
                }
            });
        } else if (user.id == p.sellerId) {
            primary.setText(R.string.edit);
            primary.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Intent i = new Intent(ProductDetailActivity.this, EditProductActivity.class);
                    i.putExtra("id", p.id);
                    startActivity(i);
                }
            });
        } else if (user.isBuyer()) {
            if (p.owned || p.isFree()) {
                primary.setText(p.owned ? "Qayta yuklab olish" : "Bepul yuklab olish");
                primary.setBackgroundResource(R.drawable.bg_button_success);
                primary.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        downloadProduct(p, user, 0, new Runnable() {
                            @Override public void run() { refresh(); }
                        });
                    }
                });
            } else if (p.inCart) {
                primary.setText("Savatchada ✓  Ochish");
                primary.setBackgroundResource(R.drawable.bg_button_primary);
                primary.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Intent i = new Intent(ProductDetailActivity.this, BuyerActivity.class);
                        i.putExtra("tab", 1);
                        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                        startActivity(i);
                        finish();
                    }
                });
            } else {
                primary.setText("Savatchaga • " + Fmt.money(p.price));
                primary.setBackgroundResource(R.drawable.bg_button_primary);
                primary.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        db.addToCart(user.id, p.id);
                        p.inCart = true;
                        bindActions();
                        SnackBar.show(ProductDetailActivity.this, "Savatchaga qo'shildi", "Savatcha", new Runnable() {
                            @Override public void run() {
                                Intent i = new Intent(ProductDetailActivity.this, BuyerActivity.class);
                                i.putExtra("tab", 1);
                                i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                                startActivity(i);
                                finish();
                            }
                        }, SnackBar.LONG, actionBarHeight());
                    }
                });
            }
        } else {
            // boshqa sotuvchining kartochkasi
            primary.setText("Faqat ko'rish");
            primary.setEnabled(false);
        }
    }

    /** Snackbar pastki tugmalar panelini yopmasligi uchun. */
    private int actionBarHeight() {
        return findViewById(R.id.action_bar).getHeight();
    }

    private void refresh() {
        Product np = db.getProduct(productId, user.id);
        if (np != null) { p = np; bind(); }
    }

    private void showPhoto() {
        segPhoto.setSelected(true);
        seg3d.setSelected(false);
        ivImage.setVisibility(View.VISIBLE);
        viewerHolder.setVisibility(View.GONE);
        tvViewerMsg.setVisibility(View.GONE);
        if (viewer != null) viewer.onPause();
    }

    private void show3d() {
        segPhoto.setSelected(false);
        seg3d.setSelected(true);
        ivImage.setVisibility(View.GONE);
        viewerHolder.setVisibility(View.VISIBLE);
        if (!p.isPreviewable()) {
            tvViewerMsg.setVisibility(View.VISIBLE);
            tvViewerMsg.setText("." + p.extension().toUpperCase() + " formati uchun 3D ko'rish mavjud emas.\nFaylni yuklab olib, 3D dasturda oching.");
            return;
        }
        if (viewer == null) {
            viewer = new ModelViewerView(this, false);
            viewer.setListener(this);
            ((FrameLayout) viewerHolder).addView(viewer, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            tvViewerMsg.setVisibility(View.VISIBLE);
            tvViewerMsg.setText(R.string.loading_model);
            viewer.loadModel(new File(p.modelPath));
        } else {
            viewer.onResume();
        }
    }

    private void openFullscreen() {
        if (!p.isPreviewable()) {
            ToastBar.info(this, "3D ko'rish mavjud emas", "Faqat OBJ va STL formatlari ko'rsatiladi");
            return;
        }
        Intent i = new Intent(this, ViewerActivity.class);
        i.putExtra("path", p.modelPath);
        i.putExtra("title", p.title);
        startActivity(i);
    }

    @Override
    public void onModelLoaded(int triangles, int vertices) {
        tvViewerMsg.setVisibility(View.GONE);
        SnackBar.show(this, triangles + " ta uchburchak yuklandi • aylantirish uchun suring",
                null, null, SnackBar.SHORT, actionBarHeight());
    }

    @Override
    public void onModelError(String message) {
        tvViewerMsg.setVisibility(View.VISIBLE);
        tvViewerMsg.setText("Modelni ko'rsatib bo'lmadi:\n" + message);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (user != null && p != null) {
            if (Session.current(this) == null) { finish(); return; }
            refresh();
        }
        if (viewer != null && seg3d != null && seg3d.isSelected()) viewer.onResume();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (viewer != null) viewer.onPause();
    }
}
