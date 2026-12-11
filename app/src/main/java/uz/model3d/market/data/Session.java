package uz.model3d.market.data;

import android.content.Context;
import android.content.SharedPreferences;

/** Joriy kirgan foydalanuvchini eslab qoladi. */
public final class Session {
    private static final String PREFS = "session";
    private Session() {}

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static void login(Context c, long userId) {
        prefs(c).edit().putLong("user_id", userId).apply();
    }

    public static void logout(Context c) {
        prefs(c).edit().remove("user_id").apply();
    }

    public static long userId(Context c) {
        return prefs(c).getLong("user_id", -1);
    }

    /** Joriy foydalanuvchi (bloklangan yoki o'chirilgan bo'lsa null). */
    public static User current(Context c) {
        long id = userId(c);
        if (id <= 0) return null;
        User u = Db.get(c).getUser(id);
        if (u == null || u.blocked) {
            logout(c);
            return null;
        }
        return u;
    }

    public static boolean isSeeded(Context c) {
        return prefs(c).getBoolean("seeded_v1", false);
    }

    public static void setSeeded(Context c, boolean v) {
        prefs(c).edit().putBoolean("seeded_v1", v).apply();
    }
}
