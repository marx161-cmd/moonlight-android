package com.limelight.vm;

import android.app.Activity;
import android.crosvm.ICrosvmAndroidDisplayService;
import android.graphics.Color;
import android.os.Bundle;
import android.os.DeadObjectException;
import android.util.Log;
import android.view.Gravity;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.FrameLayout;
import android.widget.TextView;

/** First version: shows the picture of our own Fedora VM. No input yet. Full screen or as a freeform window. */
public class VmActivity extends Activity implements SurfaceHolder.Callback {
    private static final String TAG = "FedoraVm";
    /** Size of the VM's display, as set in vm.sh. */
    private static final int W = 1280, H = 2856;

    private SurfaceView view;
    private TextView status;
    private volatile Surface surface;
    private volatile ICrosvmAndroidDisplayService display;
    private volatile boolean closed;
    private Thread link;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        view = new SurfaceView(this);
        view.setSurfaceLifecycle(SurfaceView.SURFACE_LIFECYCLE_FOLLOWS_ATTACHMENT);
        view.getHolder().setFixedSize(W, H);
        view.getHolder().addCallback(this);
        status = new TextView(this);
        status.setTextColor(Color.LTGRAY);
        status.setGravity(Gravity.CENTER);
        status.setText("Waiting for the Fedora VM…\n(start it in Termux: fedora-vm)");
        FrameLayout root = new FrameLayout(this) {
            /** Keep the VM's shape in any window size. */
            @Override
            protected void onMeasure(int ws, int hs) {
                int w = MeasureSpec.getSize(ws), h = MeasureSpec.getSize(hs);
                float k = Math.min(w / (float) W, h / (float) H);
                view.setLayoutParams(new LayoutParams(Math.round(W * k), Math.round(H * k), Gravity.CENTER));
                super.onMeasure(ws, hs);
            }
        };
        root.setBackgroundColor(Color.BLACK);
        root.addView(view);
        root.addView(status, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        setContentView(root);
        getWindow().getAttributes().layoutInDisplayCutoutMode =
                android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        getWindow().setDecorFitsSystemWindows(false);
    }

    @Override
    public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        WindowInsetsController c = getWindow().getInsetsController();
        if (!focus || c == null || isInMultiWindowMode()) return;
        c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        c.hide(WindowInsets.Type.systemBars());
    }

    @Override
    public void surfaceCreated(SurfaceHolder h) {
        surface = h.getSurface();
        if (link != null && link.isAlive()) return;
        link = new Thread(this::link, "vm-display");
        link.start();
    }

    /** Waits for the VM, hands over the surface, and does it again if the VM restarts. */
    private void link() {
        try {
            ICrosvmAndroidDisplayService d = VmDisplay.await();
            Surface s = surface;
            if (closed || s == null || !s.isValid()) return;
            d.asBinder().linkToDeath(() -> {
                display = null;
                runOnUiThread(() -> {
                    status.setVisibility(View.VISIBLE);
                    if (!closed && surface != null) { link = new Thread(this::link, "vm-display"); link.start(); }
                });
            }, 0);
            VmDisplay.attach(d, s);
            display = d;
            Log.i(TAG, "surface handed to the VM");
            runOnUiThread(() -> status.setVisibility(View.GONE));
        } catch (Exception e) {
            Log.e(TAG, "display link failed", e);
            runOnUiThread(() -> status.setText("No picture from the VM:\n" + e));
        }
    }

    @Override
    public void surfaceChanged(SurfaceHolder h, int f, int w, int hh) {
        Log.i(TAG, "surface " + w + "x" + hh);
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder h) {
        surface = null;
        ICrosvmAndroidDisplayService d = display;
        display = null;
        if (d == null) return;
        try {
            d.removeSurface(false);
        } catch (DeadObjectException e) {
            Log.w(TAG, "VM already gone");
        } catch (Exception e) {
            Log.e(TAG, "removeSurface", e);
        }
    }

    @Override
    protected void onDestroy() {
        closed = true;
        super.onDestroy();
    }
}
