package uz.model3d.market.gl;

import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;
import android.os.SystemClock;
import android.util.Log;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/** OpenGL ES 2.0 renderer: modelni yoritish (key/fill/rim), aylanish, masshtab va pol to'ri bilan chizadi. */
public class ModelRenderer implements GLSurfaceView.Renderer {
    private static final String TAG = "ModelRenderer";

    private static final String VS =
            "uniform mat4 uMVP;\n" +
            "uniform mat3 uNormalMat;\n" +
            "attribute vec3 aPos;\n" +
            "attribute vec3 aNor;\n" +
            "varying vec3 vN;\n" +
            "void main() {\n" +
            "  vN = uNormalMat * aNor;\n" +
            "  gl_Position = uMVP * vec4(aPos, 1.0);\n" +
            "}\n";

    private static final String FS =
            "precision mediump float;\n" +
            "uniform vec3 uColor;\n" +
            "varying vec3 vN;\n" +
            "void main() {\n" +
            "  vec3 n = normalize(vN);\n" +
            "  if (!gl_FrontFacing) n = -n;\n" +
            "  vec3 L1 = normalize(vec3(0.45, 0.75, 0.55));\n" +
            "  vec3 L2 = normalize(vec3(-0.65, 0.15, 0.45));\n" +
            "  vec3 L3 = normalize(vec3(0.0, 0.3, -1.0));\n" +
            "  float d = 0.28 + 0.62 * max(dot(n, L1), 0.0) + 0.25 * max(dot(n, L2), 0.0) + 0.18 * max(dot(n, L3), 0.0);\n" +
            "  vec3 h = normalize(L1 + vec3(0.0, 0.0, 1.0));\n" +
            "  float s = pow(max(dot(n, h), 0.0), 32.0) * 0.35;\n" +
            "  gl_FragColor = vec4(uColor * d + vec3(s), 1.0);\n" +
            "}\n";

    private static final String LINE_VS =
            "uniform mat4 uMVP;\n" +
            "attribute vec3 aPos;\n" +
            "varying float vFade;\n" +
            "void main() {\n" +
            "  vFade = 1.0 - clamp(length(aPos.xz) / 2.2, 0.0, 1.0);\n" +
            "  gl_Position = uMVP * vec4(aPos, 1.0);\n" +
            "}\n";

    private static final String LINE_FS =
            "precision mediump float;\n" +
            "uniform vec4 uColor;\n" +
            "varying float vFade;\n" +
            "void main() { gl_FragColor = vec4(uColor.rgb, uColor.a * vFade); }\n";

    public static final float[][] PALETTE = {
            {0.42f, 0.45f, 0.95f}, {0.93f, 0.55f, 0.20f}, {0.85f, 0.85f, 0.88f},
            {0.20f, 0.70f, 0.50f}, {0.90f, 0.30f, 0.35f}, {0.25f, 0.27f, 0.32f}
    };

    private final float[] proj = new float[16], view = new float[16], model = new float[16];
    private final float[] mvp = new float[16], tmp = new float[16], normal3 = new float[9];
    private final float[] bg;

    private int program, lineProgram;
    private int[] vbo = new int[2];
    private int gridVbo, gridCount;
    private boolean hasBuffers;

    private volatile Mesh pending;
    private Mesh current;
    private boolean needUpload;

    public volatile float yaw = 30f, pitch = 18f, zoom = 1f;
    public volatile boolean autoRotate = true;
    public volatile boolean dragging;
    public volatile int colorIndex = 0;
    public volatile boolean showGrid = true;
    private long lastTime;
    private float aspect = 1f;

    public ModelRenderer(float[] backgroundRgb) {
        this.bg = backgroundRgb;
    }

    public void setMesh(Mesh m) {
        pending = m;
    }

    public void reset() {
        yaw = 30f; pitch = 18f; zoom = 1f;
    }

    @Override
    public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        GLES20.glClearColor(bg[0], bg[1], bg[2], 1f);
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        program = buildProgram(VS, FS);
        lineProgram = buildProgram(LINE_VS, LINE_FS);
        hasBuffers = false;
        needUpload = current != null;
        buildGrid();
        lastTime = SystemClock.uptimeMillis();
    }

    @Override
    public void onSurfaceChanged(GL10 gl, int w, int h) {
        GLES20.glViewport(0, 0, w, h);
        aspect = h > 0 ? (float) w / h : 1f;
    }

    @Override
    public void onDrawFrame(GL10 gl) {
        Mesh p = pending;
        if (p != null) {
            pending = null;
            current = p;
            needUpload = true;
        }
        if (needUpload && current != null) upload(current);

        long now = SystemClock.uptimeMillis();
        float dt = Math.min(0.1f, (now - lastTime) / 1000f);
        lastTime = now;
        if (autoRotate && !dragging) yaw = (yaw + 24f * dt) % 360f;

        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
        // Kamera masofasi modelning chegaraviy sferasiga qarab: 40° ko'rish burchagida
        // radius*3.2 masofa modelni zaxira bilan sig'diradi; tor (portret) kadrda kenglik hal qiladi.
        float r = current != null ? current.radius : 1f;
        float dist = r * 3.2f / Math.min(1f, aspect) / zoom;
        Matrix.perspectiveM(proj, 0, 40f, aspect, 0.05f, 50f);
        Matrix.setLookAtM(view, 0, 0, 0, dist, 0, 0, 0, 0, 1, 0);
        Matrix.setIdentityM(model, 0);
        Matrix.rotateM(model, 0, pitch, 1, 0, 0);
        Matrix.rotateM(model, 0, yaw, 0, 1, 0);
        Matrix.multiplyMM(tmp, 0, view, 0, model, 0);
        Matrix.multiplyMM(mvp, 0, proj, 0, tmp, 0);

        if (showGrid && current != null) drawGrid();
        if (hasBuffers && current != null) drawMesh();
    }

    private void drawMesh() {
        GLES20.glUseProgram(program);
        int aPos = GLES20.glGetAttribLocation(program, "aPos");
        int aNor = GLES20.glGetAttribLocation(program, "aNor");
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(program, "uMVP"), 1, false, mvp, 0);
        // model matritsasining 3x3 qismi (faqat aylanish)
        normal3[0] = model[0]; normal3[1] = model[1]; normal3[2] = model[2];
        normal3[3] = model[4]; normal3[4] = model[5]; normal3[5] = model[6];
        normal3[6] = model[8]; normal3[7] = model[9]; normal3[8] = model[10];
        GLES20.glUniformMatrix3fv(GLES20.glGetUniformLocation(program, "uNormalMat"), 1, false, normal3, 0);
        float[] c = PALETTE[Math.abs(colorIndex) % PALETTE.length];
        GLES20.glUniform3f(GLES20.glGetUniformLocation(program, "uColor"), c[0], c[1], c[2]);

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vbo[0]);
        GLES20.glEnableVertexAttribArray(aPos);
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 0, 0);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vbo[1]);
        GLES20.glEnableVertexAttribArray(aNor);
        GLES20.glVertexAttribPointer(aNor, 3, GLES20.GL_FLOAT, false, 0, 0);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, current.triangleCount * 3);
        GLES20.glDisableVertexAttribArray(aPos);
        GLES20.glDisableVertexAttribArray(aNor);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
    }

    private void drawGrid() {
        if (gridVbo == 0) return;
        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA);
        GLES20.glUseProgram(lineProgram);
        // to'rni model ostiga tushiramiz
        float[] gm = new float[16], gmvp = new float[16];
        System.arraycopy(model, 0, gm, 0, 16);
        Matrix.translateM(gm, 0, 0, current.minY - 0.01f, 0);
        Matrix.multiplyMM(tmp, 0, view, 0, gm, 0);
        Matrix.multiplyMM(gmvp, 0, proj, 0, tmp, 0);
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(lineProgram, "uMVP"), 1, false, gmvp, 0);
        boolean dark = bg[0] < 0.4f;
        GLES20.glUniform4f(GLES20.glGetUniformLocation(lineProgram, "uColor"),
                dark ? 0.8f : 0.35f, dark ? 0.82f : 0.38f, dark ? 0.9f : 0.5f, dark ? 0.35f : 0.45f);
        int aPos = GLES20.glGetAttribLocation(lineProgram, "aPos");
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, gridVbo);
        GLES20.glEnableVertexAttribArray(aPos);
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 0, 0);
        GLES20.glDrawArrays(GLES20.GL_LINES, 0, gridCount);
        GLES20.glDisableVertexAttribArray(aPos);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        GLES20.glDisable(GLES20.GL_BLEND);
    }

    private void buildGrid() {
        int n = 17;
        float half = 2.0f, step = 2 * half / (n - 1);
        float[] g = new float[n * 4 * 3];
        int o = 0;
        for (int i = 0; i < n; i++) {
            float t = -half + i * step;
            g[o++] = -half; g[o++] = 0; g[o++] = t;  g[o++] = half; g[o++] = 0; g[o++] = t;
            g[o++] = t; g[o++] = 0; g[o++] = -half;  g[o++] = t; g[o++] = 0; g[o++] = half;
        }
        gridCount = n * 4;
        int[] b = new int[1];
        GLES20.glGenBuffers(1, b, 0);
        gridVbo = b[0];
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, gridVbo);
        FloatBuffer fb = fb(g);
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, g.length * 4, fb, GLES20.GL_STATIC_DRAW);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
    }

    private void upload(Mesh m) {
        if (hasBuffers) GLES20.glDeleteBuffers(2, vbo, 0);
        GLES20.glGenBuffers(2, vbo, 0);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vbo[0]);
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, m.positions.length * 4, fb(m.positions), GLES20.GL_STATIC_DRAW);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vbo[1]);
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, m.normals.length * 4, fb(m.normals), GLES20.GL_STATIC_DRAW);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        hasBuffers = true;
        needUpload = false;
    }

    private static FloatBuffer fb(float[] a) {
        FloatBuffer f = ByteBuffer.allocateDirect(a.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        f.put(a).position(0);
        return f;
    }

    private static int buildProgram(String vs, String fs) {
        int v = compile(GLES20.GL_VERTEX_SHADER, vs);
        int f = compile(GLES20.GL_FRAGMENT_SHADER, fs);
        int p = GLES20.glCreateProgram();
        GLES20.glAttachShader(p, v);
        GLES20.glAttachShader(p, f);
        GLES20.glLinkProgram(p);
        int[] ok = new int[1];
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0);
        if (ok[0] == 0) Log.e(TAG, "link: " + GLES20.glGetProgramInfoLog(p));
        return p;
    }

    private static int compile(int type, String src) {
        int s = GLES20.glCreateShader(type);
        GLES20.glShaderSource(s, src);
        GLES20.glCompileShader(s);
        int[] ok = new int[1];
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) Log.e(TAG, "shader: " + GLES20.glGetShaderInfoLog(s));
        return s;
    }
}
