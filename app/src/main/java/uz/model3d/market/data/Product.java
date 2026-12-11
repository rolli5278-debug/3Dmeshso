package uz.model3d.market.data;

/** 3D model kartochkasi. */
public class Product {
    public long id;
    public long sellerId;
    public String sellerName;
    public String title;
    public String description;
    public long price;          // so'mda, 0 = bepul
    public String category;
    public String imagePath;    // ichki xotiradagi rasm fayli
    public String modelPath;    // ichki xotiradagi 3D model fayli
    public String modelName;    // asl fayl nomi
    public long modelSize;
    public boolean active = true;
    public int downloads;
    public long createdAt;

    // xaridor uchun holatlar
    public boolean inCart;
    public boolean owned;
    public boolean available = true; // savatchada: hozir sotib olish mumkinmi

    public boolean isFree() { return price <= 0; }

    public String extension() {
        String n = modelName != null ? modelName : modelPath;
        if (n == null) return "";
        int i = n.lastIndexOf('.');
        return i >= 0 ? n.substring(i + 1).toLowerCase() : "";
    }

    public boolean isPreviewable() {
        String e = extension();
        return "obj".equals(e) || "stl".equals(e);
    }
}
