package uz.model3d.market.gl;

import android.annotation.SuppressLint;
import android.content.Context;
import android.opengl.GLSurfaceView;
import android.os.Handler;
import android.os.Looper;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Interaktiv 3D ko'ruvchi: bir barmoq bilan aylantirish, ikki barmoq bilan kattalashtirish,
 * ikki marta bosish — boshlang'ich holatga qaytarish.
 */
public class ModelViewerView extends GLSurfaceView {

    public interface Listener {
        void onModelLoaded(int triangles, int vertices);
        void onModelError(String message);
    }

    private static final ExecutorService loader = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ModelRenderer renderer;
    private final ScaleGestureDetector scaleDetector;
    private final GestureDetector gestureDetector;
    private Listener listener;
    private float lastX, lastY;
    private int loadToken;

    public ModelViewerView(Context context, boolean darkBackground) {
        super(context);
        setEGLContextClientVersion(2);
        setPreserveEGLContextOnPause(true);
        renderer = new ModelRenderer(darkBackground
                ? new float[]{0.067f, 0.094f, 0.153f}
                : new float[]{0.925f, 0.933f, 0.965f});
        setRenderer(renderer);
        setRenderMode(RENDERMODE_CONTINUOUSLY);

        scaleDetector = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector d) {
                float z = renderer.zoom * d.getScaleFactor();
                renderer.zoom = Math.max(0.4f, Math.min(5f, z));
                return true;
            }
        });
        gestureDetector = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDoubleTap(MotionEvent e) {
                renderer.reset();
                return true;
            }
        });
    }

    public void setListener(Listener l) { this.listener = l; }

    public ModelRenderer renderer() { return renderer; }

    public void loadModel(final File file) {
        final int token = ++loadToken;
        loader.execute(new Runnable() {
            @Override public void run() {
                try {
                    if (file == null || !file.exists()) throw new java.io.IOException("Model fayli topilmadi");
                    final Mesh m = ModelLoader.load(file);
                    renderer.setMesh(m);
                    main.post(new Runnable() {
                        @Override public void run() {
                            if (token == loadToken && listener != null) listener.onModelLoaded(m.triangleCount, m.vertexCountSource);
                        }
                    });
                } catch (final Throwable t) {
                    main.post(new Runnable() {
                        @Override public void run() {
                            if (token == loadToken && listener != null) {
                                // IOException xabarlari o'zimizniki (o'zbekcha); boshqalari (NumberFormatException va h.k.)
                                // foydalanuvchiga xom Java matni bo'lib chiqmasin
                                String msg = t instanceof OutOfMemoryError ? "Model juda katta"
                                        : t instanceof java.io.IOException && t.getMessage() != null ? t.getMessage()
                                        : "Fayl buzilgan yoki noto'g'ri formatda";
                                listener.onModelError(msg);
                            }
                        }
                    });
                }
            }
        });
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
        scaleDetector.onTouchEvent(e);
        gestureDetector.onTouchEvent(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                lastX = e.getX(); lastY = e.getY();
                renderer.dragging = true;
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_POINTER_UP:
                lastX = e.getX(); lastY = e.getY();
                break;
            case MotionEvent.ACTION_MOVE:
                if (!scaleDetector.isInProgress() && e.getPointerCount() == 1) {
                    float dx = e.getX() - lastX, dy = e.getY() - lastY;
                    float density = getResources().getDisplayMetrics().density;
                    renderer.yaw += dx / density * 0.5f;
                    renderer.pitch = Math.max(-85f, Math.min(85f, renderer.pitch + dy / density * 0.5f));
                }
                lastX = e.getX(); lastY = e.getY();
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                renderer.dragging = false;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                break;
        }
        return true;
    }
}
