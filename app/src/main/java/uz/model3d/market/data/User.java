package uz.model3d.market.data;

/** Foydalanuvchi modeli (admin, sotuvchi yoki xaridor). */
public class User {
    public static final String ROLE_ADMIN = "admin";
    public static final String ROLE_SELLER = "seller";
    public static final String ROLE_BUYER = "buyer";

    public long id;
    public String fullName;
    public String username;
    public String role;
    public boolean blocked;
    public long createdAt;

    public boolean isAdmin() { return ROLE_ADMIN.equals(role); }
    public boolean isSeller() { return ROLE_SELLER.equals(role); }
    public boolean isBuyer() { return ROLE_BUYER.equals(role); }

    public String initials() {
        if (fullName == null || fullName.trim().isEmpty()) {
            return username == null || username.isEmpty() ? "?" : username.substring(0, 1).toUpperCase();
        }
        String[] parts = fullName.trim().split("\\s+");
        String s = parts[0].substring(0, 1);
        if (parts.length > 1) s += parts[1].substring(0, 1);
        return s.toUpperCase();
    }

    public static String roleTitle(String role) {
        if (ROLE_ADMIN.equals(role)) return "Admin";
        if (ROLE_SELLER.equals(role)) return "Sotuvchi";
        return "Xaridor";
    }

    public static int roleColor(String role) {
        if (ROLE_ADMIN.equals(role)) return 0xFFDC2626;
        if (ROLE_SELLER.equals(role)) return 0xFF7C3AED;
        return 0xFF0891B2;
    }
}
