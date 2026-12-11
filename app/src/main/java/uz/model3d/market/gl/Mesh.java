package uz.model3d.market.gl;

/** GPU ga yuklanadigan uchburchaklar to'plami: pozitsiyalar va normallar (x,y,z ketma-ket). */
public class Mesh {
    public final float[] positions;
    public final float[] normals;
    public final int triangleCount;
    public final int vertexCountSource;
    public final float radius; // normallashtirilgandan keyingi chegaraviy sfera radiusi
    public final float minY;   // modelning eng past nuqtasi (pol to'ri uchun)

    public Mesh(float[] positions, float[] normals, int vertexCountSource) {
        this.positions = positions;
        this.normals = normals;
        this.triangleCount = positions.length / 9;
        this.vertexCountSource = vertexCountSource;
        this.radius = normalize(positions);
        float my = 0;
        for (int i = 1; i < positions.length; i += 3) if (positions[i] < my) my = positions[i];
        this.minY = my;
    }

    /** Modelni markazga keltirib, eng katta o'lchamini 2 birlikka moslaydi. */
    private static float normalize(float[] p) {
        if (p.length == 0) return 1f;
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, minZ = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;
        for (int i = 0; i < p.length; i += 3) {
            float x = p[i], y = p[i + 1], z = p[i + 2];
            if (x < minX) minX = x; if (x > maxX) maxX = x;
            if (y < minY) minY = y; if (y > maxY) maxY = y;
            if (z < minZ) minZ = z; if (z > maxZ) maxZ = z;
        }
        float cx = (minX + maxX) / 2f, cy = (minY + maxY) / 2f, cz = (minZ + maxZ) / 2f;
        float size = Math.max(maxX - minX, Math.max(maxY - minY, maxZ - minZ));
        float s = size > 0 ? 2f / size : 1f;
        float r2 = 0;
        for (int i = 0; i < p.length; i += 3) {
            p[i] = (p[i] - cx) * s;
            p[i + 1] = (p[i + 1] - cy) * s;
            p[i + 2] = (p[i + 2] - cz) * s;
            float d = p[i] * p[i] + p[i + 1] * p[i + 1] + p[i + 2] * p[i + 2];
            if (d > r2) r2 = d;
        }
        return (float) Math.sqrt(r2);
    }
}
