package uz.model3d.market.util;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Locale;
import java.util.UUID;

/** Fayllar bilan ishlash: tanlangan fayllarni nusxalash va "Yuklamalar" papkasiga eksport qilish. */
public final class FileUtil {
    private FileUtil() {}

    public static final String[] MODEL_EXT = {"obj", "stl", "glb", "gltf", "fbx", "ply", "3ds", "dae", "blend", "zip"};

    public static File dir(Context c, String name) {
        File d = new File(c.getFilesDir(), name);
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static String displayName(Context c, Uri uri) {
        String name = null;
        Cursor cur = null;
        try {
            cur = c.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
            if (cur != null && cur.moveToFirst()) name = cur.getString(0);
        } catch (Exception ignored) {
        } finally {
            if (cur != null) cur.close();
        }
        if (name == null) {
            name = uri.getLastPathSegment();
            if (name == null) name = "fayl";
            int s = name.lastIndexOf('/');
            if (s >= 0) name = name.substring(s + 1);
        }
        return name;
    }

    public static String extension(String name) {
        if (name == null) return "";
        int i = name.lastIndexOf('.');
        return i >= 0 ? name.substring(i + 1).toLowerCase(Locale.ROOT) : "";
    }

    public static boolean isModelFile(String name) {
        String e = extension(name);
        for (String x : MODEL_EXT) if (x.equals(e)) return true;
        return false;
    }

    /** Uri dagi faylni ilovaning ichki papkasiga nusxalaydi. */
    public static File copyUriToDir(Context c, Uri uri, String dirName, String ext) throws IOException {
        File out = new File(dir(c, dirName), UUID.randomUUID().toString() + (ext.isEmpty() ? "" : "." + ext));
        InputStream in = c.getContentResolver().openInputStream(uri);
        if (in == null) throw new IOException("Faylni ochib bo'lmadi");
        try {
            copy(in, new FileOutputStream(out));
        } finally {
            in.close();
        }
        return out;
    }

    public static File copyAssetToDir(Context c, String asset, String dirName, String fileName) throws IOException {
        File out = new File(dir(c, dirName), fileName);
        InputStream in = c.getAssets().open(asset);
        try {
            copy(in, new FileOutputStream(out));
        } finally {
            in.close();
        }
        return out;
    }

    /** Nusxalaydi va ikkala oqimni ham yopadi. */
    public static void copy(InputStream in, OutputStream out) throws IOException {
        try {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        } finally {
            try { in.close(); } finally { out.close(); }
        }
    }

    public static void deleteQuietly(String path) {
        if (path == null) return;
        try {
            File f = new File(path);
            if (f.exists()) f.delete();
        } catch (Exception ignored) {
        }
    }

    /**
     * Modelni telefonning umumiy "Download/3D Market" papkasiga saqlaydi.
     * Android 10+ da MediaStore orqali (ruxsat talab qilinmaydi), eski versiyalarda ilova papkasiga.
     * @return foydalanuvchiga ko'rsatiladigan manzil
     */
    public static String exportToDownloads(Context c, File src, String displayName) throws IOException {
        String safeName = displayName.replaceAll("[\\\\/:*?\"<>|]", "_");
        if (Build.VERSION.SDK_INT >= 29) {
            ContentResolver cr = c.getContentResolver();
            Uri coll = MediaStore.Downloads.EXTERNAL_CONTENT_URI;
            String rel = Environment.DIRECTORY_DOWNLOADS + "/3D Market/";
            // Qayta yuklashda mavjud fayl ustidan yoziladi: aks holda MediaStore "nom.obj (1)" yaratadi
            // va kengaytma buziladi.
            Uri uri = null;
            Cursor cur = cr.query(coll, new String[]{MediaStore.MediaColumns._ID},
                    MediaStore.MediaColumns.DISPLAY_NAME + "=? AND " + MediaStore.MediaColumns.RELATIVE_PATH + "=?",
                    new String[]{safeName, rel}, null);
            if (cur != null) {
                try { if (cur.moveToFirst()) uri = ContentUris.withAppendedId(coll, cur.getLong(0)); } finally { cur.close(); }
            }
            boolean created = uri == null;
            if (created) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.DISPLAY_NAME, safeName);
                v.put(MediaStore.MediaColumns.MIME_TYPE, mimeFor(safeName));
                v.put(MediaStore.MediaColumns.RELATIVE_PATH, rel);
                v.put(MediaStore.MediaColumns.IS_PENDING, 1);
                uri = cr.insert(coll, v);
                if (uri == null) throw new IOException("Yuklamalar papkasiga yozib bo'lmadi");
            }
            try {
                OutputStream os = cr.openOutputStream(uri, "wt");
                if (os == null) throw new IOException("Yuklamalar papkasiga yozib bo'lmadi");
                copy(new FileInputStream(src), os);
            } catch (IOException e) {
                if (created) cr.delete(uri, null, null); // yarim yozilgan "pending" yozuv qolmasin
                throw e;
            }
            ContentValues done = new ContentValues();
            done.put(MediaStore.MediaColumns.IS_PENDING, 0);
            cr.update(uri, done, null, null);
            return "Download/3D Market/" + safeName;
        } else {
            File base = c.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
            if (base == null) base = dir(c, "downloads");
            File d = new File(base, "3D Market");
            if (!d.exists()) d.mkdirs();
            File out = new File(d, safeName);
            copy(new FileInputStream(src), new FileOutputStream(out));
            return out.getAbsolutePath();
        }
    }

    private static String mimeFor(String name) {
        String e = extension(name);
        if ("obj".equals(e)) return "model/obj";
        if ("stl".equals(e)) return "model/stl";
        if ("glb".equals(e)) return "model/gltf-binary";
        if ("gltf".equals(e)) return "model/gltf+json";
        if ("zip".equals(e)) return "application/zip";
        return "application/octet-stream";
    }

    public static String humanSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
    }
}
