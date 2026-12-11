package uz.model3d.market.gl;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

/** OBJ va STL (ASCII / binar) formatidagi 3D modellarni o'qiydi. */
public final class ModelLoader {
    private ModelLoader() {}

    public static final int MAX_TRIANGLES = 1_500_000;

    public static Mesh load(File f) throws IOException {
        String n = f.getName().toLowerCase();
        if (n.endsWith(".stl")) return loadStl(f);
        if (n.endsWith(".obj")) return loadObj(f);
        throw new IOException("Qo'llab-quvvatlanmaydigan format");
    }

    // ---------------- OBJ ----------------
    public static Mesh loadObj(File f) throws IOException {
        FloatList v = new FloatList(1 << 14);
        FloatList vn = new FloatList(1 << 10);
        IntList faceV = new IntList(1 << 15);   // har bir uchburchak uchun 3 ta vertex indeksi
        IntList faceN = new IntList(1 << 15);   // mos normal indekslari (-1 = yo'q)
        BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"), 1 << 16);
        try {
            String line;
            int[] tmpV = new int[64], tmpN = new int[64];
            while ((line = r.readLine()) != null) {
                int len = line.length();
                if (len < 2) continue;
                char c0 = line.charAt(0), c1 = line.charAt(1);
                if (c0 == 'v' && c1 == ' ') {
                    String[] t = split(line);
                    if (t.length >= 4) {
                        v.add(parse(t[1])); v.add(parse(t[2])); v.add(parse(t[3]));
                    }
                } else if (c0 == 'v' && c1 == 'n') {
                    String[] t = split(line);
                    if (t.length >= 4) {
                        vn.add(parse(t[1])); vn.add(parse(t[2])); vn.add(parse(t[3]));
                    }
                } else if (c0 == 'f' && c1 == ' ') {
                    String[] t = split(line);
                    int k = 0;
                    int nv = v.size / 3, nn = vn.size / 3;
                    for (int i = 1; i < t.length && k < 64; i++) {
                        String s = t[i];
                        if (s.isEmpty()) continue;
                        String[] parts = s.split("/");
                        int vi = Integer.parseInt(parts[0]);
                        vi = vi < 0 ? nv + vi : vi - 1;
                        int ni = -1;
                        if (parts.length >= 3 && !parts[2].isEmpty()) {
                            ni = Integer.parseInt(parts[2]);
                            ni = ni < 0 ? nn + ni : ni - 1;
                        }
                        tmpV[k] = vi; tmpN[k] = ni; k++;
                    }
                    for (int i = 1; i + 1 < k; i++) { // fan triangulyatsiya
                        faceV.add(tmpV[0]); faceV.add(tmpV[i]); faceV.add(tmpV[i + 1]);
                        faceN.add(tmpN[0]); faceN.add(tmpN[i]); faceN.add(tmpN[i + 1]);
                    }
                    if (faceV.size / 3 > MAX_TRIANGLES) break;
                }
            }
        } finally {
            r.close();
        }
        int tris = faceV.size / 3;
        int nv = v.size / 3;
        if (tris == 0 || nv == 0) throw new IOException("Modelda yuzalar topilmadi");
        float[] vp = v.data;

        // har bir uchburchakning yuzasi normali
        float[] fn = new float[tris * 3];
        for (int t = 0; t < tris; t++) {
            int a = faceV.data[t * 3], b = faceV.data[t * 3 + 1], c = faceV.data[t * 3 + 2];
            if (a < 0 || b < 0 || c < 0 || a >= nv || b >= nv || c >= nv) continue;
            faceNormal(vp, a, b, c, fn, t * 3);
        }

        // normal yo'q bo'lsa — burchak chegarali (crease 45°) silliq normallar
        boolean needSmooth = false;
        for (int i = 0; i < faceN.size; i++) if (faceN.data[i] < 0) { needSmooth = true; break; }
        int[] start = null, list = null;
        if (needSmooth) {
            int[] count = new int[nv + 1];
            for (int i = 0; i < faceV.size; i++) { int vi = faceV.data[i]; if (vi >= 0 && vi < nv) count[vi + 1]++; }
            for (int i = 0; i < nv; i++) count[i + 1] += count[i];
            start = count.clone();
            list = new int[faceV.size];
            int[] fill = new int[nv];
            for (int i = 0; i < faceV.size; i++) {
                int vi = faceV.data[i];
                if (vi < 0 || vi >= nv) continue;
                list[start[vi] + fill[vi]++] = i / 3;
            }
        }
        final float crease = 0.707f;
        float[] pos = new float[tris * 9];
        float[] nor = new float[tris * 9];
        int o = 0;
        for (int t = 0; t < tris; t++) {
            for (int k = 0; k < 3; k++) {
                int vi = faceV.data[t * 3 + k];
                if (vi < 0 || vi >= nv) vi = 0;
                pos[o] = vp[vi * 3]; pos[o + 1] = vp[vi * 3 + 1]; pos[o + 2] = vp[vi * 3 + 2];
                int ni = faceN.data[t * 3 + k];
                float nx, ny, nz;
                if (ni >= 0 && ni < vn.size / 3) {
                    nx = vn.data[ni * 3]; ny = vn.data[ni * 3 + 1]; nz = vn.data[ni * 3 + 2];
                } else if (start == null) {
                    nx = fn[t * 3]; ny = fn[t * 3 + 1]; nz = fn[t * 3 + 2];
                } else {
                    float fx = fn[t * 3], fy = fn[t * 3 + 1], fz = fn[t * 3 + 2];
                    nx = 0; ny = 0; nz = 0;
                    for (int j = start[vi]; j < start[vi + 1]; j++) {
                        int ft = list[j];
                        float gx = fn[ft * 3], gy = fn[ft * 3 + 1], gz = fn[ft * 3 + 2];
                        if (gx * fx + gy * fy + gz * fz >= crease) { nx += gx; ny += gy; nz += gz; }
                    }
                    if (nx == 0 && ny == 0 && nz == 0) { nx = fx; ny = fy; nz = fz; }
                }
                float l = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
                if (l > 1e-12f) { nx /= l; ny /= l; nz /= l; }
                nor[o] = nx; nor[o + 1] = ny; nor[o + 2] = nz;
                o += 3;
            }
        }
        return new Mesh(pos, nor, nv);
    }

    private static void faceNormal(float[] p, int a, int b, int c, float[] out, int o) {
        float ux = p[b * 3] - p[a * 3], uy = p[b * 3 + 1] - p[a * 3 + 1], uz = p[b * 3 + 2] - p[a * 3 + 2];
        float wx = p[c * 3] - p[a * 3], wy = p[c * 3 + 1] - p[a * 3 + 1], wz = p[c * 3 + 2] - p[a * 3 + 2];
        float nx = uy * wz - uz * wy, ny = uz * wx - ux * wz, nz = ux * wy - uy * wx;
        float l = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (l > 1e-20f) { nx /= l; ny /= l; nz /= l; }
        out[o] = nx; out[o + 1] = ny; out[o + 2] = nz;
    }

    // ---------------- STL ----------------
    public static Mesh loadStl(File f) throws IOException {
        long size = f.length();
        InputStream in = new BufferedInputStream(new FileInputStream(f), 1 << 16);
        try {
            byte[] header = new byte[84];
            int read = readFully(in, header);
            boolean binary = false;
            if (read == 84) {
                long n = ByteBuffer.wrap(header, 80, 4).order(ByteOrder.LITTLE_ENDIAN).getInt() & 0xffffffffL;
                binary = 84 + n * 50 == size;
            }
            if (binary) {
                int n = ByteBuffer.wrap(header, 80, 4).order(ByteOrder.LITTLE_ENDIAN).getInt();
                if (n > MAX_TRIANGLES) n = MAX_TRIANGLES;
                float[] pos = new float[n * 9];
                float[] nor = new float[n * 9];
                byte[] rec = new byte[50];
                ByteBuffer bb = ByteBuffer.wrap(rec).order(ByteOrder.LITTLE_ENDIAN);
                for (int t = 0; t < n; t++) {
                    if (readFully(in, rec) < 50) break;
                    bb.position(12);
                    for (int k = 0; k < 9; k++) pos[t * 9 + k] = bb.getFloat();
                }
                computeFlatNormals(pos, nor);
                return new Mesh(pos, nor, n * 3);
            }
        } finally {
            in.close();
        }
        // ASCII STL
        FloatList p = new FloatList(1 << 14);
        BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"), 1 << 16);
        try {
            String line;
            while ((line = r.readLine()) != null) {
                line = line.trim();
                if (line.startsWith("vertex")) {
                    String[] t = split(line);
                    if (t.length >= 4) { p.add(parse(t[1])); p.add(parse(t[2])); p.add(parse(t[3])); }
                    if (p.size / 9 > MAX_TRIANGLES) break;
                }
            }
        } finally {
            r.close();
        }
        int tris = p.size / 9;
        if (tris == 0) throw new IOException("STL faylida uchburchaklar topilmadi");
        float[] pos = new float[tris * 9];
        System.arraycopy(p.data, 0, pos, 0, pos.length);
        float[] nor = new float[pos.length];
        computeFlatNormals(pos, nor);
        return new Mesh(pos, nor, tris * 3);
    }

    private static void computeFlatNormals(float[] pos, float[] nor) {
        for (int t = 0; t + 8 < pos.length; t += 9) {
            float ux = pos[t + 3] - pos[t], uy = pos[t + 4] - pos[t + 1], uz = pos[t + 5] - pos[t + 2];
            float wx = pos[t + 6] - pos[t], wy = pos[t + 7] - pos[t + 1], wz = pos[t + 8] - pos[t + 2];
            float nx = uy * wz - uz * wy, ny = uz * wx - ux * wz, nz = ux * wy - uy * wx;
            float l = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (l > 1e-20f) { nx /= l; ny /= l; nz /= l; }
            for (int k = 0; k < 3; k++) { nor[t + k * 3] = nx; nor[t + k * 3 + 1] = ny; nor[t + k * 3 + 2] = nz; }
        }
    }

    private static int readFully(InputStream in, byte[] b) throws IOException {
        int off = 0;
        while (off < b.length) {
            int n = in.read(b, off, b.length - off);
            if (n < 0) break;
            off += n;
        }
        return off;
    }

    private static String[] split(String s) {
        return s.trim().split("\\s+");
    }

    private static float parse(String s) {
        try { return Float.parseFloat(s); } catch (NumberFormatException e) { return 0f; }
    }

    static final class FloatList {
        float[] data; int size;
        FloatList(int cap) { data = new float[cap]; }
        void add(float f) {
            if (size == data.length) { float[] n = new float[data.length * 2]; System.arraycopy(data, 0, n, 0, size); data = n; }
            data[size++] = f;
        }
    }

    static final class IntList {
        int[] data; int size;
        IntList(int cap) { data = new int[cap]; }
        void add(int v) {
            if (size == data.length) { int[] n = new int[data.length * 2]; System.arraycopy(data, 0, n, 0, size); data = n; }
            data[size++] = v;
        }
    }
}
