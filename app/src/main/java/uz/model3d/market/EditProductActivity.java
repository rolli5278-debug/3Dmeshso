package uz.model3d.market;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;

import java.io.File;

import uz.model3d.market.data.Product;
import uz.model3d.market.data.Seeder;
import uz.model3d.market.data.User;
import uz.model3d.market.gl.ModelLoader;
import uz.model3d.market.ui.ToastBar;
import uz.model3d.market.util.FileUtil;
import uz.model3d.market.util.ImageLoader;

/** Sotuvchi kartochka yaratadi/tahrirlaydi: 3D model fayli, rasm, narx, kategoriya va tavsif. */
public class EditProductActivity extends BaseActivity {

    private static final int REQ_IMAGE = 11, REQ_MODEL = 12;

    private User user;
    private Product product;      // tahrirlash rejimida mavjud kartochka
    private String newImagePath, newModelPath, newModelName;
    private long newModelSize;
    private boolean dirty;

    private ImageView ivPreview, ivChangeImage;
    private View imageHint, btnPreviewModel, lblPrice;
    private TextView tvModelName, tvModelMeta;
    private EditText etTitle, etPrice, etDesc;
    private Switch swFree;
    private Spinner spCategory;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        user = requireUser(null);
        if (user == null) return;
        if (!user.isSeller() && !user.isAdmin()) { finish(); return; }
        long id = getIntent().getLongExtra("id", -1);
        if (id > 0) {
            product = db.getProduct(id, user.id);
            if (product == null || (product.sellerId != user.id && !user.isAdmin())) { finish(); return; }
        }
        setContentView(R.layout.activity_edit_product);
        setupToolbar(getString(product == null ? R.string.new_card : R.string.edit_card),
                product == null ? "3D modelingizni joylang" : product.title, true);

        ivPreview = findViewById(R.id.iv_preview);
        ivChangeImage = findViewById(R.id.iv_change_image);
        imageHint = findViewById(R.id.pick_image_hint);
        btnPreviewModel = findViewById(R.id.btn_preview_model);
        tvModelName = findViewById(R.id.tv_model_name);
        tvModelMeta = findViewById(R.id.tv_model_meta);
        etTitle = findViewById(R.id.et_title);
        etPrice = findViewById(R.id.et_price);
        etDesc = findViewById(R.id.et_description);
        swFree = findViewById(R.id.sw_free);
        spCategory = findViewById(R.id.sp_category);
        lblPrice = findViewById(R.id.lbl_price);

        ArrayAdapter<String> ca = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, Seeder.CATEGORIES);
        ca.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spCategory.setAdapter(ca);

        swFree.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean free) {
                etPrice.setVisibility(free ? View.GONE : View.VISIBLE);
                lblPrice.setVisibility(free ? View.GONE : View.VISIBLE);
                dirty = true;
            }
        });

        findViewById(R.id.pick_image).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pick("image/*", REQ_IMAGE); }
        });
        findViewById(R.id.pick_model).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pick("*/*", REQ_MODEL); }
        });
        btnPreviewModel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String path = newModelPath != null ? newModelPath : product != null ? product.modelPath : null;
                String name = newModelName != null ? newModelName : product != null ? product.modelName : "";
                if (path == null) return;
                String ext = FileUtil.extension(name);
                if (!"obj".equals(ext) && !"stl".equals(ext)) {
                    ToastBar.info(EditProductActivity.this, "3D ko'rish mavjud emas", "Faqat OBJ va STL ko'rsatiladi");
                    return;
                }
                Intent i = new Intent(EditProductActivity.this, ViewerActivity.class);
                i.putExtra("path", path);
                i.putExtra("title", etTitle.getText().toString().isEmpty() ? name : etTitle.getText().toString());
                startActivity(i);
            }
        });
        findViewById(R.id.btn_save).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { save(); }
        });

        TextWatcher markDirty = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) { dirty = true; }
        };
        etTitle.addTextChangedListener(markDirty);
        etPrice.addTextChangedListener(markDirty);
        etDesc.addTextChangedListener(markDirty);

        if (product != null) fillFromProduct();
        else swFree.setChecked(false);
        dirty = false;

        if (savedInstanceState != null) {
            // ekran burilganda tanlangan (hali saqlanmagan) fayllar yo'qolmasin
            newImagePath = savedInstanceState.getString("newImage");
            newModelPath = savedInstanceState.getString("newModel");
            newModelName = savedInstanceState.getString("newModelName");
            newModelSize = savedInstanceState.getLong("newModelSize");
            dirty = savedInstanceState.getBoolean("dirty");
            if (newImagePath != null) showImage(newImagePath);
            if (newModelPath != null) showModel(newModelName, newModelSize);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("newImage", newImagePath);
        out.putString("newModel", newModelPath);
        out.putString("newModelName", newModelName);
        out.putLong("newModelSize", newModelSize);
        out.putBoolean("dirty", dirty);
    }

    private void fillFromProduct() {
        etTitle.setText(product.title);
        etDesc.setText(product.description);
        swFree.setChecked(product.isFree());
        if (!product.isFree()) etPrice.setText(String.valueOf(product.price));
        for (int i = 0; i < Seeder.CATEGORIES.length; i++)
            if (Seeder.CATEGORIES[i].equals(product.category)) spCategory.setSelection(i);
        showImage(product.imagePath);
        showModel(product.modelName, product.modelSize);
    }

    private void pick(String mime, int req) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType(mime);
        try {
            startActivityForResult(i, req);
        } catch (Exception e) {
            Intent g = new Intent(Intent.ACTION_GET_CONTENT);
            g.addCategory(Intent.CATEGORY_OPENABLE);
            g.setType(mime);
            try {
                startActivityForResult(Intent.createChooser(g, "Fayl tanlang"), req);
            } catch (Exception e2) {
                ToastBar.error(this, "Fayl tanlab bo'lmadi", "Qurilmada fayl menejeri topilmadi");
            }
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        final String name = FileUtil.displayName(this, uri);
        if (req == REQ_MODEL && !FileUtil.isModelFile(name)) {
            ToastBar.error(this, "Noto'g'ri fayl", "\"" + name + "\" — 3D model emas. OBJ, STL, GLB, FBX, PLY... tanlang");
            return;
        }
        final boolean isImage = req == REQ_IMAGE;
        final CharSequence prevMeta = tvModelMeta.getText();
        if (!isImage) tvModelMeta.setText("Nusxalanmoqda...");
        new Thread(new Runnable() {
            @Override public void run() {
                File f = null;
                String err = null;
                try {
                    String ext = FileUtil.extension(name);
                    if (isImage && ext.isEmpty()) ext = "jpg";
                    f = FileUtil.copyUriToDir(EditProductActivity.this, uri, isImage ? "images" : "models", ext);
                    if (!isImage && ("obj".equals(ext) || "stl".equals(ext))) {
                        try {
                            ModelLoader.load(f); // buzuq OBJ/STL kartochkaga tushmasin
                        } catch (Throwable t) {
                            FileUtil.deleteQuietly(f.getAbsolutePath());
                            f = null;
                            err = t instanceof OutOfMemoryError ? "Model juda katta"
                                    : "Model fayli buzilgan yoki noto'g'ri formatda";
                        }
                    }
                } catch (Exception e) {
                    err = e.getMessage();
                }
                final File file = f;
                final String error = err;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (file == null) {
                            if (!isImage) tvModelMeta.setText(prevMeta); // "Nusxalanmoqda..." qolib ketmasin
                            ToastBar.error(EditProductActivity.this, "Fayl qabul qilinmadi", error);
                            return;
                        }
                        dirty = true;
                        if (isImage) {
                            FileUtil.deleteQuietly(newImagePath);
                            newImagePath = file.getAbsolutePath();
                            showImage(newImagePath);
                        } else {
                            FileUtil.deleteQuietly(newModelPath);
                            newModelPath = file.getAbsolutePath();
                            newModelName = name;
                            newModelSize = file.length();
                            showModel(name, newModelSize);
                            if (etTitle.getText().toString().trim().isEmpty()) {
                                String base = name.contains(".") ? name.substring(0, name.lastIndexOf('.')) : name;
                                etTitle.setText(base.replace('_', ' '));
                            }
                        }
                    }
                });
            }
        }).start();
    }

    private void showImage(String path) {
        if (path == null) return;
        ivPreview.setVisibility(View.VISIBLE);
        ivChangeImage.setVisibility(View.VISIBLE);
        imageHint.setVisibility(View.INVISIBLE);
        ImageLoader.load(ivPreview, path, getResources().getDisplayMetrics().widthPixels);
    }

    private void showModel(String name, long size) {
        tvModelName.setText(name);
        String ext = FileUtil.extension(name).toUpperCase();
        boolean previewable = "OBJ".equals(ext) || "STL".equals(ext);
        tvModelMeta.setText(ext + " • " + FileUtil.humanSize(size) + (previewable ? " • 3D ko'rish mumkin" : ""));
        btnPreviewModel.setVisibility(View.VISIBLE);
    }

    private void save() {
        hideKeyboard();
        String title = etTitle.getText().toString().trim();
        String desc = etDesc.getText().toString().trim();
        boolean free = swFree.isChecked();
        long price = 0;
        String imagePath = newImagePath != null ? newImagePath : product != null ? product.imagePath : null;
        String modelPath = newModelPath != null ? newModelPath : product != null ? product.modelPath : null;

        if (imagePath == null) { ToastBar.warning(this, "Rasm tanlanmagan", "Kartochka uchun rasm tanlang"); return; }
        if (modelPath == null) { ToastBar.warning(this, "3D model tanlanmagan", "Model faylini tanlang (OBJ, STL...)"); return; }
        if (title.length() < 3) { etTitle.setError("Nom kamida 3 belgi"); etTitle.requestFocus(); return; }
        if (!free) {
            try {
                price = Long.parseLong(etPrice.getText().toString().trim());
            } catch (NumberFormatException e) {
                price = -1;
            }
            if (price <= 0) { etPrice.setError("Narxni kiriting yoki \"Bepul\"ni yoqing"); etPrice.requestFocus(); return; }
            if (price < 1000) { etPrice.setError("Minimal narx 1 000 so'm"); etPrice.requestFocus(); return; }
        }

        Product p = product != null ? product : new Product();
        if (product == null) p.sellerId = user.id;
        p.title = title;
        p.description = desc;
        p.price = price;
        p.category = (String) spCategory.getSelectedItem();
        if (newImagePath != null) {
            if (product != null) FileUtil.deleteQuietly(product.imagePath);
            p.imagePath = newImagePath;
        }
        if (newModelPath != null) {
            if (product != null) FileUtil.deleteQuietly(product.modelPath);
            p.modelPath = newModelPath;
            p.modelName = newModelName;
            p.modelSize = newModelSize;
        }
        db.saveProduct(p);
        ImageLoader.evict(p.imagePath);
        newImagePath = null;
        newModelPath = null;
        dirty = false;
        android.widget.Toast.makeText(this, product == null ? "Kartochka yaratildi!" : "O'zgarishlar saqlandi",
                android.widget.Toast.LENGTH_SHORT).show();
        finish();
    }

    @Override
    public void onBackPressed() {
        if (!dirty && newImagePath == null && newModelPath == null) { super.onBackPressed(); return; }
        new AlertDialog.Builder(this)
                .setTitle("O'zgarishlar saqlanmagan")
                .setMessage("Chiqsangiz kiritilgan ma'lumotlar yo'qoladi.")
                .setNegativeButton("Qolish", null)
                .setPositiveButton("Chiqish", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        FileUtil.deleteQuietly(newImagePath);
                        FileUtil.deleteQuietly(newModelPath);
                        newImagePath = null;
                        newModelPath = null;
                        dirty = false;
                        EditProductActivity.super.onBackPressed();
                    }
                })
                .show();
    }
}
