package uz.model3d.market.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;

import org.junit.Test;

public class HashTest {
    private static byte[] b(String s) { return s.getBytes(StandardCharsets.UTF_8); }

    /** Standart PBKDF2-HMAC-SHA256 test vektorlari (P="password", S="salt", 32 bayt). */
    @Test public void pbkdf2KnownVectors() {
        assertEquals("120fb6cffcf8b32c43e7225256c4f837a86548c92ccc35480805987cb70be17b",
                Hash.hex(Hash.pbkdf2(b("password"), b("salt"), 1)));
        assertEquals("c5e478d59288c841aa530db6845c4c8d962893a001ce4e11a4963873aa98134a",
                Hash.hex(Hash.pbkdf2(b("password"), b("salt"), 4096)));
    }

    @Test public void verifyNewFormat() {
        String salt = Hash.newSalt();
        String stored = Hash.password("parol123", salt);
        assertTrue(Hash.verify("parol123", salt, stored));
        assertFalse(Hash.verify("parol124", salt, stored));
        assertFalse(Hash.verify("", salt, stored));
        assertFalse(Hash.needsRehash(stored));
    }

    /** v1 bazasidagi eski xesh (SHA-256 × 2000) hali ham tekshiriladi va qayta xeshlashni talab qiladi. */
    @Test public void verifyLegacyFormat() throws Exception {
        String salt = "00112233445566778899aabbccddeeff";
        java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
        byte[] d = md.digest(b(salt + ":xaridor123"));
        for (int i = 0; i < 2000; i++) d = md.digest(d);
        String legacy = Hash.hex(d);
        assertTrue(Hash.verify("xaridor123", salt, legacy));
        assertFalse(Hash.verify("xaridor12", salt, legacy));
        assertTrue(Hash.needsRehash(legacy));
    }

    @Test public void randomPasswordShape() {
        String p = Hash.randomPassword(10);
        assertEquals(10, p.length());
        assertTrue(p.matches("[A-Za-z0-9]+"));
    }
}
