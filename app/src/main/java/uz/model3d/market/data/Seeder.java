package uz.model3d.market.data;

import android.content.Context;

import java.io.File;

import uz.model3d.market.util.FileUtil;

/**
 * Oflayn sinov uchun boshlang'ich ma'lumotlar: admin, sotuvchilar, xaridor va demo 3D modellar.
 */
public final class Seeder {
    private Seeder() {}

    public static final String ADMIN_LOGIN = "admin";
    public static final String ADMIN_PASSWORD = "Admin#2026";
    public static final String SELLER_LOGIN = "sotuvchi";
    public static final String SELLER_PASSWORD = "sotuvchi123";
    public static final String BUYER_LOGIN = "xaridor";
    public static final String BUYER_PASSWORD = "xaridor123";

    public static final String[] CATEGORIES = {
            "Mebel", "Arxitektura", "Dekor", "Texnika", "Transport", "Tabiat", "O'yinlar", "Boshqa"
    };

    private static final Object[][] DEMO = {
            // asset, title, price, category, seller(1/2), description
            {"chair", "Zamonaviy stul", 0L, "Mebel", 1,
                    "Minimalistik uslubdagi yog'och stul. Interyer sahnalari va arxvizualizatsiya uchun mos. Real o'lchamlarda modellashtirilgan, past poligonli."},
            {"house", "Kichik qishloq uyi", 89000L, "Arxitektura", 1,
                    "Mo'rili kichik uy modeli. O'yin sahnalari, landshaft va bolalar ilovalari uchun. Toza geometriya, 3D bosib chiqarishga tayyor."},
            {"vase", "Klassik sopol vaza", 25000L, "Dekor", 2,
                    "Silliq yuzali dekorativ vaza. Lathe usulida 56 segment bilan yaratilgan. Render va 3D printer uchun mos."},
            {"gear", "Tishli g'ildirak (14 tish)", 0L, "Texnika", 2,
                    "Mexanik loyihalar uchun 14 tishli shesternya. Markazida o'q teshigi bor. STL ga eksport qilib bosib chiqarish mumkin."},
            {"rocket", "Kosmik raketa", 120000L, "Transport", 1,
                    "To'rt qanotli multfilm uslubidagi raketa. Animatsiya, o'yinlar va ta'lim materiallari uchun ideal."},
            {"tree", "Low-poly archa", 0L, "Tabiat", 2,
                    "Uch qavatli low-poly archa daraxti. Mobil o'yinlar va stilizatsiyalangan sahnalar uchun yengil model."},
            {"pawn", "Shaxmat piyodasi", 15000L, "O'yinlar", 1,
                    "Klassik shaxmat piyodasi. Shaxmat to'plamini yaratish yoki 3D bosib chiqarish uchun tayyor model."},
            {"donut", "Donut (Torus)", 0L, "Boshqa", 2,
                    "Matematik torus shakli. Blender o'rganuvchilar va material sinovlari uchun ajoyib boshlang'ich model."},
            {"crystal", "Sehrli kristall", 45000L, "O'yinlar", 1,
                    "Ikosaedr asosidagi qirrali kristall. Fantastik o'yinlar, bonuslar va effektlar uchun."},
    };

    public static synchronized void seedIfNeeded(Context c) {
        if (Session.isSeeded(c) && Db.get(c).userCount() > 0) return;
        seed(c);
    }

    public static synchronized void reset(Context c) {
        Db.get(c).wipeAll();
        File models = FileUtil.dir(c, "models");
        File images = FileUtil.dir(c, "images");
        deleteChildren(models);
        deleteChildren(images);
        Session.setSeeded(c, false);
        seed(c);
    }

    private static void deleteChildren(File d) {
        File[] fs = d.listFiles();
        if (fs != null) for (File f : fs) f.delete();
    }

    private static void seed(Context c) {
        Db db = Db.get(c);
        if (db.userCount() == 0) {
            db.createUser("Bosh administrator", ADMIN_LOGIN, ADMIN_PASSWORD, User.ROLE_ADMIN);
            long s1 = db.createUser("Aziz Karimov", SELLER_LOGIN, SELLER_PASSWORD, User.ROLE_SELLER);
            long s2 = db.createUser("Dilnoza Rahimova", "dilnoza", "dilnoza123", User.ROLE_SELLER);
            long b1 = db.createUser("Jasur Aliyev", BUYER_LOGIN, BUYER_PASSWORD, User.ROLE_BUYER);
            db.createUser("Malika Yusupova", "malika", "malika123", User.ROLE_BUYER);

            long now = System.currentTimeMillis();
            int i = 0;
            for (Object[] d : DEMO) {
                String asset = (String) d[0];
                try {
                    File model = FileUtil.copyAssetToDir(c, "demo/" + asset + ".obj", "models", "demo_" + asset + ".obj");
                    File image = FileUtil.copyAssetToDir(c, "demo/" + asset + ".png", "images", "demo_" + asset + ".png");
                    Product p = new Product();
                    p.sellerId = ((Integer) d[4]) == 1 ? s1 : s2;
                    p.title = (String) d[1];
                    p.price = (Long) d[2];
                    p.category = (String) d[3];
                    p.description = (String) d[5];
                    p.modelPath = model.getAbsolutePath();
                    p.modelName = asset + ".obj";
                    p.modelSize = model.length();
                    p.imagePath = image.getAbsolutePath();
                    p.downloads = (DEMO.length - i) * 7 % 40 + 3;
                    p.createdAt = now - (i * 3600_000L * 20);
                    db.saveProduct(p);
                } catch (Exception e) {
                    e.printStackTrace();
                }
                i++;
            }
            // xaridorga bitta sotib olingan model (namuna uchun)
            java.util.List<Product> all = db.allProducts();
            for (Product p : all) {
                if (p.price > 0 && p.title.startsWith("Shaxmat")) db.addToLibrary(b1, p.id, p.price);
            }
        }
        Session.setSeeded(c, true);
    }
}
