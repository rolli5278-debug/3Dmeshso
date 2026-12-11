package uz.model3d.market.data;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.List;

import uz.model3d.market.util.Hash;

/**
 * Oflayn ma'lumotlar bazasi (SQLite). Internet talab qilinmaydi:
 * foydalanuvchilar, kartochkalar, savatcha va yuklamalar shu yerda saqlanadi.
 */
public class Db extends SQLiteOpenHelper {
    private static final String NAME = "market3d.db";
    private static final int VERSION = 2; // v2: products.deleted (sotilgan kartochka arxivlanadi)
    private static Db instance;

    public static synchronized Db get(Context ctx) {
        if (instance == null) instance = new Db(ctx.getApplicationContext());
        return instance;
    }

    private Db(Context ctx) {
        super(ctx, NAME, null, VERSION);
    }

    @Override
    public void onConfigure(SQLiteDatabase db) {
        db.setForeignKeyConstraintsEnabled(true);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE users (id INTEGER PRIMARY KEY AUTOINCREMENT, full_name TEXT NOT NULL, " +
                "username TEXT NOT NULL UNIQUE COLLATE NOCASE, pass_hash TEXT NOT NULL, salt TEXT NOT NULL, " +
                "role TEXT NOT NULL, blocked INTEGER NOT NULL DEFAULT 0, created INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE products (id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "seller_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE, title TEXT NOT NULL, " +
                "description TEXT, price INTEGER NOT NULL DEFAULT 0, category TEXT, image_path TEXT, " +
                "model_path TEXT, model_name TEXT, model_size INTEGER DEFAULT 0, active INTEGER NOT NULL DEFAULT 1, " +
                "downloads INTEGER NOT NULL DEFAULT 0, deleted INTEGER NOT NULL DEFAULT 0, created INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE cart (user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE, " +
                "product_id INTEGER NOT NULL REFERENCES products(id) ON DELETE CASCADE, added INTEGER NOT NULL, " +
                "PRIMARY KEY(user_id, product_id))");
        db.execSQL("CREATE TABLE library (user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE, " +
                "product_id INTEGER NOT NULL REFERENCES products(id) ON DELETE CASCADE, price INTEGER NOT NULL, " +
                "created INTEGER NOT NULL, PRIMARY KEY(user_id, product_id))");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldV, int newV) {
        if (oldV == 1) {
            // Ma'lumotlarni saqlab qolgan holda yangi ustun qo'shiladi
            db.execSQL("ALTER TABLE products ADD COLUMN deleted INTEGER NOT NULL DEFAULT 0");
            return;
        }
        db.execSQL("DROP TABLE IF EXISTS library");
        db.execSQL("DROP TABLE IF EXISTS cart");
        db.execSQL("DROP TABLE IF EXISTS products");
        db.execSQL("DROP TABLE IF EXISTS users");
        onCreate(db);
    }

    public void wipeAll() {
        SQLiteDatabase db = getWritableDatabase();
        db.execSQL("DELETE FROM library");
        db.execSQL("DELETE FROM cart");
        db.execSQL("DELETE FROM products");
        db.execSQL("DELETE FROM users");
        db.execSQL("DELETE FROM sqlite_sequence");
    }

    // ===================== USERS =====================

    private static final String USER_COLS = "id, full_name, username, role, blocked, created";

    private static User readUser(Cursor c) {
        User u = new User();
        u.id = c.getLong(0);
        u.fullName = c.getString(1);
        u.username = c.getString(2);
        u.role = c.getString(3);
        u.blocked = c.getInt(4) != 0;
        u.createdAt = c.getLong(5);
        return u;
    }

    public int userCount() {
        Cursor c = getReadableDatabase().rawQuery("SELECT COUNT(*) FROM users", null);
        try { return c.moveToFirst() ? c.getInt(0) : 0; } finally { c.close(); }
    }

    public boolean usernameExists(String username, long exceptId) {
        Cursor c = getReadableDatabase().rawQuery("SELECT id FROM users WHERE username = ? AND id <> ?",
                new String[]{username, String.valueOf(exceptId)});
        try { return c.moveToFirst(); } finally { c.close(); }
    }

    public long createUser(String fullName, String username, String password, String role) {
        String salt = Hash.newSalt();
        ContentValues v = new ContentValues();
        v.put("full_name", fullName);
        v.put("username", username);
        v.put("salt", salt);
        v.put("pass_hash", Hash.password(password, salt));
        v.put("role", role);
        v.put("blocked", 0);
        v.put("created", System.currentTimeMillis());
        return getWritableDatabase().insert("users", null, v);
    }

    /** Login tekshiruvi. Natija: foydalanuvchi yoki null (login/parol xato). */
    public User authenticate(String username, String password) {
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT " + USER_COLS + ", pass_hash, salt FROM users WHERE username = ?", new String[]{username});
        try {
            if (!c.moveToFirst()) return null;
            String hash = c.getString(6), salt = c.getString(7);
            if (!Hash.verify(password, salt, hash)) return null;
            User u = readUser(c);
            if (Hash.needsRehash(hash)) { // eski formatdagi xeshni yangisiga o'tkazish
                String newSalt = Hash.newSalt();
                ContentValues v = new ContentValues();
                v.put("salt", newSalt);
                v.put("pass_hash", Hash.password(password, newSalt));
                getWritableDatabase().update("users", v, "id = ?", new String[]{String.valueOf(u.id)});
            }
            return u;
        } finally {
            c.close();
        }
    }

    public User getUser(long id) {
        Cursor c = getReadableDatabase().rawQuery("SELECT " + USER_COLS + " FROM users WHERE id = ?",
                new String[]{String.valueOf(id)});
        try { return c.moveToFirst() ? readUser(c) : null; } finally { c.close(); }
    }

    public List<User> listUsers(String query, String roleFilter, boolean onlyBlocked) {
        StringBuilder sql = new StringBuilder("SELECT " + USER_COLS + " FROM users WHERE 1=1");
        List<String> args = new ArrayList<>();
        if (query != null && !query.trim().isEmpty()) {
            sql.append(" AND (full_name LIKE ? OR username LIKE ?)");
            String q = "%" + query.trim() + "%";
            args.add(q); args.add(q);
        }
        if (roleFilter != null) { sql.append(" AND role = ?"); args.add(roleFilter); }
        if (onlyBlocked) sql.append(" AND blocked = 1");
        sql.append(" ORDER BY CASE role WHEN 'admin' THEN 0 WHEN 'seller' THEN 1 ELSE 2 END, full_name COLLATE NOCASE");
        Cursor c = getReadableDatabase().rawQuery(sql.toString(), args.toArray(new String[0]));
        List<User> out = new ArrayList<>();
        try { while (c.moveToNext()) out.add(readUser(c)); } finally { c.close(); }
        return out;
    }

    public void updateUser(long id, String fullName, String username, String role, boolean blocked, String newPasswordOrNull) {
        ContentValues v = new ContentValues();
        v.put("full_name", fullName);
        v.put("username", username);
        v.put("role", role);
        v.put("blocked", blocked ? 1 : 0);
        if (newPasswordOrNull != null && !newPasswordOrNull.isEmpty()) {
            String salt = Hash.newSalt();
            v.put("salt", salt);
            v.put("pass_hash", Hash.password(newPasswordOrNull, salt));
        }
        getWritableDatabase().update("users", v, "id = ?", new String[]{String.valueOf(id)});
    }

    public void setBlocked(long id, boolean blocked) {
        ContentValues v = new ContentValues();
        v.put("blocked", blocked ? 1 : 0);
        getWritableDatabase().update("users", v, "id = ?", new String[]{String.valueOf(id)});
    }

    public boolean changePassword(long id, String oldPass, String newPass) {
        User u = getUser(id);
        if (u == null || authenticate(u.username, oldPass) == null) return false;
        updateUser(id, u.fullName, u.username, u.role, u.blocked, newPass);
        return true;
    }

    public void deleteUser(long id) {
        getWritableDatabase().delete("users", "id = ?", new String[]{String.valueOf(id)});
    }

    public int countAdmins() {
        Cursor c = getReadableDatabase().rawQuery("SELECT COUNT(*) FROM users WHERE role='admin' AND blocked=0", null);
        try { return c.moveToFirst() ? c.getInt(0) : 0; } finally { c.close(); }
    }

    // ===================== PRODUCTS =====================

    private static final String PRODUCT_SELECT =
            "SELECT p.id, p.seller_id, u.full_name, p.title, p.description, p.price, p.category, p.image_path, " +
            "p.model_path, p.model_name, p.model_size, p.active, p.downloads, p.created";

    private static Product readProduct(Cursor c) {
        Product p = new Product();
        p.id = c.getLong(0);
        p.sellerId = c.getLong(1);
        p.sellerName = c.getString(2);
        p.title = c.getString(3);
        p.description = c.getString(4);
        p.price = c.getLong(5);
        p.category = c.getString(6);
        p.imagePath = c.getString(7);
        p.modelPath = c.getString(8);
        p.modelName = c.getString(9);
        p.modelSize = c.getLong(10);
        p.active = c.getInt(11) != 0;
        p.downloads = c.getInt(12);
        p.createdAt = c.getLong(13);
        return p;
    }

    public long saveProduct(Product p) {
        ContentValues v = new ContentValues();
        v.put("seller_id", p.sellerId);
        v.put("title", p.title);
        v.put("description", p.description);
        v.put("price", p.price);
        v.put("category", p.category);
        v.put("image_path", p.imagePath);
        v.put("model_path", p.modelPath);
        v.put("model_name", p.modelName);
        v.put("model_size", p.modelSize);
        v.put("active", p.active ? 1 : 0);
        SQLiteDatabase db = getWritableDatabase();
        if (p.id > 0) {
            db.update("products", v, "id = ?", new String[]{String.valueOf(p.id)});
            return p.id;
        }
        v.put("downloads", p.downloads);
        v.put("created", p.createdAt > 0 ? p.createdAt : System.currentTimeMillis());
        p.id = db.insert("products", null, v);
        return p.id;
    }

    public Product getProduct(long id, long viewerId) {
        Cursor c = getReadableDatabase().rawQuery(PRODUCT_SELECT +
                " FROM products p JOIN users u ON u.id = p.seller_id WHERE p.id = ?", new String[]{String.valueOf(id)});
        try {
            if (!c.moveToFirst()) return null;
            Product p = readProduct(c);
            fillBuyerState(p, viewerId);
            return p;
        } finally {
            c.close();
        }
    }

    private void fillBuyerState(Product p, long viewerId) {
        if (viewerId <= 0) return;
        p.inCart = exists("SELECT 1 FROM cart WHERE user_id=? AND product_id=?", viewerId, p.id);
        p.owned = exists("SELECT 1 FROM library WHERE user_id=? AND product_id=?", viewerId, p.id);
    }

    private boolean exists(String sql, long a, long b) {
        Cursor c = getReadableDatabase().rawQuery(sql, new String[]{String.valueOf(a), String.valueOf(b)});
        try { return c.moveToFirst(); } finally { c.close(); }
    }

    public static final int SORT_NEW = 0, SORT_CHEAP = 1, SORT_EXPENSIVE = 2, SORT_POPULAR = 3, SORT_NAME = 4;
    public static final int PRICE_ALL = 0, PRICE_FREE = 1, PRICE_PAID = 2;

    /** Xaridor katalogi: faqat faol kartochkalar va bloklanmagan sotuvchilar. */
    public List<Product> catalog(long viewerId, String query, int priceFilter, String category, int sort) {
        StringBuilder sql = new StringBuilder(PRODUCT_SELECT +
                ", EXISTS(SELECT 1 FROM cart c WHERE c.user_id=? AND c.product_id=p.id)" +
                ", EXISTS(SELECT 1 FROM library l WHERE l.user_id=? AND l.product_id=p.id)" +
                " FROM products p JOIN users u ON u.id = p.seller_id WHERE p.active = 1 AND u.blocked = 0");
        List<String> args = new ArrayList<>();
        args.add(String.valueOf(viewerId));
        args.add(String.valueOf(viewerId));
        if (query != null && !query.trim().isEmpty()) {
            sql.append(" AND (p.title LIKE ? OR p.description LIKE ? OR u.full_name LIKE ? OR p.category LIKE ?)");
            String q = "%" + query.trim() + "%";
            args.add(q); args.add(q); args.add(q); args.add(q);
        }
        if (priceFilter == PRICE_FREE) sql.append(" AND p.price = 0");
        else if (priceFilter == PRICE_PAID) sql.append(" AND p.price > 0");
        if (category != null) { sql.append(" AND p.category = ?"); args.add(category); }
        switch (sort) {
            case SORT_CHEAP: sql.append(" ORDER BY p.price ASC, p.id DESC"); break;
            case SORT_EXPENSIVE: sql.append(" ORDER BY p.price DESC, p.id DESC"); break;
            case SORT_POPULAR: sql.append(" ORDER BY p.downloads DESC, p.id DESC"); break;
            case SORT_NAME: sql.append(" ORDER BY p.title COLLATE NOCASE ASC"); break;
            default: sql.append(" ORDER BY p.created DESC, p.id DESC");
        }
        Cursor c = getReadableDatabase().rawQuery(sql.toString(), args.toArray(new String[0]));
        List<Product> out = new ArrayList<>();
        try {
            while (c.moveToNext()) {
                Product p = readProduct(c);
                p.inCart = c.getInt(14) != 0;
                p.owned = c.getInt(15) != 0;
                out.add(p);
            }
        } finally {
            c.close();
        }
        return out;
    }

    public List<Product> productsBySeller(long sellerId) {
        return queryProducts(" WHERE p.seller_id = ? AND p.deleted = 0 ORDER BY p.created DESC, p.id DESC", String.valueOf(sellerId));
    }

    public List<Product> allProducts() {
        return queryProducts(" WHERE p.deleted = 0 ORDER BY p.created DESC, p.id DESC");
    }

    private List<Product> queryProducts(String where, String... args) {
        Cursor c = getReadableDatabase().rawQuery(PRODUCT_SELECT +
                " FROM products p JOIN users u ON u.id = p.seller_id" + where, args);
        List<Product> out = new ArrayList<>();
        try { while (c.moveToNext()) out.add(readProduct(c)); } finally { c.close(); }
        return out;
    }

    public void setProductActive(long id, boolean active) {
        ContentValues v = new ContentValues();
        v.put("active", active ? 1 : 0);
        getWritableDatabase().update("products", v, "id = ?", new String[]{String.valueOf(id)});
    }

    /**
     * Kartochkani o'chiradi. Agar uni kimdir sotib olgan bo'lsa, xaridorlar yuklamalarini
     * yo'qotmasligi uchun kartochka faqat arxivlanadi (katalog va ro'yxatlardan yo'qoladi).
     * @return true — yozuv butunlay o'chirildi (fayllarni ham o'chirish mumkin),
     *         false — arxivlandi (fayllar xaridorlar uchun saqlanishi shart)
     */
    public boolean deleteProduct(long id) {
        SQLiteDatabase db = getWritableDatabase();
        String[] a = {String.valueOf(id)};
        if (scalarLong("SELECT COUNT(*) FROM library WHERE product_id = ?", a[0]) == 0) {
            db.delete("products", "id = ?", a);
            return true;
        }
        ContentValues v = new ContentValues();
        v.put("deleted", 1);
        v.put("active", 0);
        db.update("products", v, "id = ?", a);
        db.delete("cart", "product_id = ?", a);
        return false;
    }

    /** Sotuvchining kamida bitta modeli sotilganmi (bunday hisobni o'chirish xaridlarni yo'qotadi). */
    public boolean sellerHasSales(long sellerId) {
        return scalarLong("SELECT COUNT(*) FROM library l JOIN products p ON p.id = l.product_id " +
                "WHERE p.seller_id = ?", String.valueOf(sellerId)) > 0;
    }

    public void incrementDownloads(long productId) {
        getWritableDatabase().execSQL("UPDATE products SET downloads = downloads + 1 WHERE id = ?",
                new Object[]{productId});
    }

    // ===================== CART =====================

    public boolean addToCart(long userId, long productId) {
        ContentValues v = new ContentValues();
        v.put("user_id", userId);
        v.put("product_id", productId);
        v.put("added", System.currentTimeMillis());
        return getWritableDatabase().insertWithOnConflict("cart", null, v, SQLiteDatabase.CONFLICT_IGNORE) != -1;
    }

    public void removeFromCart(long userId, long productId) {
        getWritableDatabase().delete("cart", "user_id = ? AND product_id = ?",
                new String[]{String.valueOf(userId), String.valueOf(productId)});
    }

    /** Savatcha. available=false: kartochka yashirilgan/arxivlangan yoki sotuvchi bloklangan. */
    public List<Product> cart(long userId) {
        Cursor c = getReadableDatabase().rawQuery(PRODUCT_SELECT +
                ", (p.active = 1 AND p.deleted = 0 AND u.blocked = 0)" +
                " FROM products p JOIN users u ON u.id = p.seller_id" +
                " JOIN cart c ON c.product_id = p.id AND c.user_id = ? ORDER BY c.added DESC",
                new String[]{String.valueOf(userId)});
        List<Product> list = new ArrayList<>();
        try {
            while (c.moveToNext()) {
                Product p = readProduct(c);
                p.inCart = true;
                p.available = c.getInt(14) != 0;
                list.add(p);
            }
        } finally {
            c.close();
        }
        return list;
    }

    public int cartCount(long userId) {
        Cursor c = getReadableDatabase().rawQuery("SELECT COUNT(*) FROM cart WHERE user_id = ?",
                new String[]{String.valueOf(userId)});
        try { return c.moveToFirst() ? c.getInt(0) : 0; } finally { c.close(); }
    }

    /**
     * Savatchadagi mavjud modellarni sotib olish (oflayn test to'lov).
     * Mavjud bo'lmaganlari sotib olinmaydi va savatchada qoladi (foydalanuvchi ko'rib, o'chiradi).
     */
    public int checkout(long userId) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        int n = 0;
        try {
            List<Product> items = cart(userId);
            for (Product p : items) {
                if (!p.available) continue;
                ContentValues v = new ContentValues();
                v.put("user_id", userId);
                v.put("product_id", p.id);
                v.put("price", p.price);
                v.put("created", System.currentTimeMillis());
                if (db.insertWithOnConflict("library", null, v, SQLiteDatabase.CONFLICT_IGNORE) != -1) n++;
                db.delete("cart", "user_id = ? AND product_id = ?",
                        new String[]{String.valueOf(userId), String.valueOf(p.id)});
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        return n;
    }

    // ===================== LIBRARY =====================

    public void addToLibrary(long userId, long productId, long price) {
        ContentValues v = new ContentValues();
        v.put("user_id", userId);
        v.put("product_id", productId);
        v.put("price", price);
        v.put("created", System.currentTimeMillis());
        getWritableDatabase().insertWithOnConflict("library", null, v, SQLiteDatabase.CONFLICT_IGNORE);
        removeFromCart(userId, productId);
    }

    public List<Product> library(long userId) {
        List<Product> list = queryProducts(" JOIN library l ON l.product_id = p.id AND l.user_id = ?" +
                " ORDER BY l.created DESC", String.valueOf(userId));
        for (Product p : list) p.owned = true;
        return list;
    }

    public int libraryCount(long userId) {
        Cursor c = getReadableDatabase().rawQuery("SELECT COUNT(*) FROM library WHERE user_id = ?",
                new String[]{String.valueOf(userId)});
        try { return c.moveToFirst() ? c.getInt(0) : 0; } finally { c.close(); }
    }

    public long spentBy(long userId) {
        return scalarLong("SELECT IFNULL(SUM(price),0) FROM library WHERE user_id = ?", String.valueOf(userId));
    }

    // ===================== STATS =====================

    /** [kartochkalar, sotuvlar soni, daromad] */
    public long[] sellerStats(long sellerId) {
        String id = String.valueOf(sellerId);
        long cards = scalarLong("SELECT COUNT(*) FROM products WHERE seller_id = ? AND deleted = 0", id);
        long sales = scalarLong("SELECT COUNT(*) FROM library l JOIN products p ON p.id = l.product_id " +
                "WHERE p.seller_id = ? AND l.price > 0", id);
        long revenue = scalarLong("SELECT IFNULL(SUM(l.price),0) FROM library l JOIN products p ON p.id = l.product_id " +
                "WHERE p.seller_id = ?", id);
        return new long[]{cards, sales, revenue};
    }

    public int salesOf(long productId) {
        return (int) scalarLong("SELECT COUNT(*) FROM library WHERE product_id = ? AND price > 0", String.valueOf(productId));
    }

    public long scalarLong(String sql, String... args) {
        Cursor c = getReadableDatabase().rawQuery(sql, args);
        try { return c.moveToFirst() ? c.getLong(0) : 0; } finally { c.close(); }
    }
}
