package uz.model3d.market.util;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Parollarni xeshlash: PBKDF2-HMAC-SHA256 (tuz bilan).
 * Saqlash formati: "pbkdf2$&lt;iteratsiya&gt;$&lt;hex&gt;". Eski versiyadagi (SHA-256 × 2000) xeshlar ham
 * tekshiriladi va muvaffaqiyatli kirishda yangi formatga o'tkaziladi ({@link #needsRehash}).
 */
public final class Hash {
    private Hash() {}

    /** ponytail: mobil qurilmada ~0.1–0.3 s; kuchliroq qurilmalar uchun oshirish mumkin (eski xeshlar ishlayveradi). */
    static final int ITERATIONS = 40_000;
    private static final String PREFIX = "pbkdf2$";
    private static final SecureRandom RANDOM = new SecureRandom();

    public static String newSalt() {
        byte[] b = new byte[16];
        RANDOM.nextBytes(b);
        return hex(b);
    }

    /** Yangi parol uchun saqlanadigan xesh. */
    public static String password(String password, String salt) {
        return PREFIX + ITERATIONS + "$" + hex(pbkdf2(password, salt, ITERATIONS));
    }

    /** Parol to'g'rimi (vaqt bo'yicha teng solishtirish bilan). */
    public static boolean verify(String password, String salt, String stored) {
        if (password == null || password.isEmpty() || stored == null) return false;
        byte[] expected, actual;
        if (stored.startsWith(PREFIX)) {
            String[] parts = stored.split("\\$");
            if (parts.length != 3) return false;
            int iter;
            try { iter = Integer.parseInt(parts[1]); } catch (NumberFormatException e) { return false; }
            expected = unhex(parts[2]);
            actual = pbkdf2(password, salt, iter);
        } else {
            expected = unhex(stored);
            actual = legacySha256(password, salt);
        }
        return expected != null && MessageDigest.isEqual(expected, actual);
    }

    /** Xesh eski formatda yoki kamroq iteratsiyada saqlanganmi. */
    public static boolean needsRehash(String stored) {
        return stored == null || !stored.startsWith(PREFIX + ITERATIONS + "$");
    }

    /** Tasodifiy vaqtinchalik parol (admin "Parolni tiklash" uchun). */
    public static String randomPassword(int length) {
        final String abc = "abcdefghjkmnpqrstuvwxyzABCDEFGHJKMNPQRSTUVWXYZ23456789";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < length; i++) sb.append(abc.charAt(RANDOM.nextInt(abc.length())));
        return sb.toString();
    }

    private static byte[] pbkdf2(String password, String salt, int iterations) {
        return pbkdf2(password.getBytes(StandardCharsets.UTF_8), salt.getBytes(StandardCharsets.UTF_8), iterations);
    }

    /**
     * PBKDF2-HMAC-SHA256, 32 bayt (bitta blok). SecretKeyFactory "PBKDF2WithHmacSHA256" faqat API 26+ da bor,
     * minSdk 24 bo'lgani uchun Mac orqali yozilgan.
     */
    static byte[] pbkdf2(byte[] password, byte[] salt, int iterations) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(password, "HmacSHA256"));
            mac.update(salt);
            byte[] u = mac.doFinal(new byte[]{0, 0, 0, 1});
            byte[] t = u.clone();
            for (int i = 1; i < iterations; i++) {
                u = mac.doFinal(u);
                for (int j = 0; j < t.length; j++) t[j] ^= u[j];
            }
            return t;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static byte[] legacySha256(String password, String salt) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest((salt + ":" + password).getBytes(StandardCharsets.UTF_8));
            for (int i = 0; i < 2000; i++) d = md.digest(d);
            return d;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format("%02x", x & 0xff));
        return sb.toString();
    }

    private static byte[] unhex(String s) {
        if (s == null || s.length() % 2 != 0) return null;
        byte[] out = new byte[s.length() / 2];
        for (int i = 0; i < out.length; i++) {
            int hi = Character.digit(s.charAt(2 * i), 16), lo = Character.digit(s.charAt(2 * i + 1), 16);
            if (hi < 0 || lo < 0) return null;
            out[i] = (byte) (hi * 16 + lo);
        }
        return out;
    }
}
