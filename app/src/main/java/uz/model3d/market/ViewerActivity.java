package uz.model3d.market;

import android.os.Bundle;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.io.File;
import java.util.Locale;

import uz.model3d.market.gl.ModelRenderer;
import uz.model3d.market.gl.ModelViewerView;
import uz.model3d.market.ui.SnackBar;

/** To'liq ekranli 3D ko'ruvchi (qorong'i fon, boshqaruv tugmalari). */
public class ViewerActivity extends BaseActivity implements ModelViewerView.Listener {

    private ModelViewerView viewer;
    private TextView tvMsg, tvStats, btnRotate;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_viewer);
        String title = getIntent().getStringExtra("title");
        String path = getIntent().getStringExtra("path");
        setupToolbar(title == null ? "3D ko'rish" : title, "3D ko'rish rejimi", true);

        tvMsg = findViewById(R.id.tv_viewer_msg);
        tvStats = findViewById(R.id.tv_stats);
        btnRotate = findViewById(R.id.btn_rotate);
        TextView btnColor = findViewById(R.id.btn_color);
        TextView btnReset = findViewById(R.id.btn_reset);
        for (TextView t : new TextView[]{btnRotate, btnColor, btnReset}) smallStartIcon(t, dp(18));

        viewer = new ModelViewerView(this, true);
        viewer.setListener(this);
        ((FrameLayout) findViewById(R.id.viewer_holder)).addView(viewer, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        btnRotate.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                ModelRenderer r = viewer.renderer();
                r.autoRotate = !r.autoRotate;
                btnRotate.setBackgroundResource(r.autoRotate ? R.drawable.bg_pill_active : R.drawable.bg_pill_dark);
                SnackBar.show(ViewerActivity.this, r.autoRotate ? "Avto aylanish yoqildi" : "Avto aylanish to'xtatildi");
            }
        });
        btnColor.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                viewer.renderer().colorIndex = (viewer.renderer().colorIndex + 1) % ModelRenderer.PALETTE.length;
            }
        });
        btnReset.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { viewer.renderer().reset(); }
        });

        tvMsg.setVisibility(View.VISIBLE);
        tvMsg.setText(R.string.loading_model);
        viewer.loadModel(path == null ? null : new File(path));
    }

    @Override
    public void onModelLoaded(int triangles, int vertices) {
        tvMsg.setVisibility(View.GONE);
        tvStats.setText(String.format(Locale.US, "%,d uchburchak  •  %,d tugun", triangles, vertices).replace(',', ' '));
        SnackBar.show(this, getString(R.string.viewer_hint), null, null, SnackBar.LONG, dp(110));
    }

    @Override
    public void onModelError(String message) {
        tvMsg.setVisibility(View.VISIBLE);
        tvMsg.setText("Modelni ko'rsatib bo'lmadi:\n" + message);
    }

    @Override
    protected void onResume() {
        super.onResume();
        viewer.onResume();
    }

    @Override
    protected void onPause() {
        super.onPause();
        viewer.onPause();
    }
}
