package com.limelight;

import android.annotation.SuppressLint;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;
import android.util.TypedValue;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.limelight.binding.input.KeyboardTranslator;

import java.util.ArrayList;

import com.limelight.vm.VmActivity;

/**
 * DIANA SHELF (2026-12-25, SHELF_STATE.md in the project root). A pull-out panel from the right edge, a real overlay
 * window (TYPE_APPLICATION_OVERLAY) owned by Diana, with normal buttons. The window part is a copy of ShaderEditor's
 * WallpaperShelf (v156: same flags, gravity, width, slide, Panel look, row / section helpers, colours); NO shared code
 * with it (owner decision 12-25 13:24). Opened / closed only by the TOGGLE_SHELF broadcast (ShelfReceiver), never by an
 * Activity: an Activity over the stream would pause Game.
 * Content: the stream notification's nine buttons (each calls Game.onStreamControl(cmd), the SAME switch the
 * notification's PendingIntents reach), the i3 part (Pixel Menu = Game.openPixelMenu(), Super+Ctrl+M), and the
 * existing GameMenu points (each its existing Game method). With no stream: one line "no stream is running".
 * Closes on its x, a tap outside, Back, screen off, and after the buttons that leave the stream view
 * (Disconnect = PiP, Rotate, Video to phone, Quit, the special-keys dialog). Main thread only.
 */
public final class DianaShelf {
    private static final String TAG = "DianaShelf";
    static final int TEAL = 0xFF66FFE8, RED = 0xFFFF0062, DIM = 0x9966FFE8, GLASS = 0xD9060A0C;
    private static final int WIDTH_DP = 288;
    private static final long SLIDE_MS = 180, REFRESH_MS = 250;

    private static DianaShelf current;

    public static void toggle(Context context) {
        if (current != null) {
            current.close();
        } else {
            show(context);
        }
    }

    public static void setOpen(Context context, boolean open) {
        if (open && current == null) {
            show(context);
        } else if (!open && current != null) {
            current.close();
        }
    }

    /** From Game: the stream-control owner changed or its state changed (post / cancel of the notification). */
    public static void ownerChanged() {
        if (current != null) {
            current.main.post(current::rebuild);
        }
    }

    private static void show(Context any) {
        Context app = any.getApplicationContext();
        if (!Settings.canDrawOverlays(app)) {
            Log.w(TAG, "no overlay permission: appops set " + app.getPackageName() + " SYSTEM_ALERT_WINDOW allow");
            return;
        }
        DianaShelf s = new DianaShelf(new ContextThemeWrapper(app, android.R.style.Theme_DeviceDefault));
        if (s.attach()) {
            current = s;
        }
    }

    // ---- instance -------------------------------------------------------------------------------------------------

    private final Context c;
    private final WindowManager wm;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Root root;
    private final LinearLayout panel;
    private final LinearLayout content;
    private final TextView live;
    private final WindowManager.LayoutParams lp;
    private boolean closing;
    private final BroadcastReceiver screenOff = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            close();
        }
    };

    private DianaShelf(Context c) {
        this.c = c;
        wm = c.getSystemService(WindowManager.class);

        root = new Root(c);
        panel = new LinearLayout(c);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(new Panel(density()));
        panel.setPadding(dp(14), dp(10), dp(12), dp(10));

        LinearLayout head = new LinearLayout(c);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text("diana", RED, 15);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView x = text("✕", TEAL, 18);
        x.setPadding(dp(12), dp(2), dp(4), dp(2));
        x.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            close();
        });
        head.addView(x);
        panel.addView(head);

        ScrollView body = new MaxScroll(c, (int) (c.getResources().getDisplayMetrics().heightPixels * 0.78f) - dp(110));
        body.setVerticalScrollBarEnabled(false);
        content = new LinearLayout(c);
        content.setOrientation(LinearLayout.VERTICAL);
        body.addView(content);
        panel.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        View rule = new View(c);
        rule.setBackgroundColor(0x4466FFE8);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                Math.max(1, dp(1) / 2));
        rl.topMargin = dp(6);
        rl.bottomMargin = dp(6);
        panel.addView(rule, rl);
        live = text("…", DIM, 11);
        panel.addView(live);

        root.addView(panel, new FrameLayout.LayoutParams(dp(WIDTH_DP), ViewGroup.LayoutParams.WRAP_CONTENT));

        lp = new WindowManager.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
        lp.setTitle("DianaShelf");
    }

    private boolean attach() {
        try {
            wm.addView(root, lp);
        } catch (RuntimeException e) {
            Log.e(TAG, "addView failed", e);
            return false;
        }
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            c.registerReceiver(screenOff, new IntentFilter(Intent.ACTION_SCREEN_OFF), Context.RECEIVER_NOT_EXPORTED);
        } else {
            c.registerReceiver(screenOff, new IntentFilter(Intent.ACTION_SCREEN_OFF));
        }
        Log.i(TAG, "open (stream " + (Game.shelfOwner() != null ? "running" : "not running") + ")");
        panel.setTranslationX(dp(WIDTH_DP));
        panel.animate().translationX(0).setDuration(SLIDE_MS).start();
        rebuild();
        return true;
    }

    private void close() {
        if (closing) {
            return;
        }
        closing = true;
        if (current == this) {
            current = null;
        }
        main.removeCallbacksAndMessages(null);
        try {
            c.unregisterReceiver(screenOff);
        } catch (RuntimeException ignored) {
            // not registered
        }
        Log.i(TAG, "close");
        panel.animate().cancel();
        panel.animate().translationX(panel.getWidth() > 0 ? panel.getWidth() : dp(WIDTH_DP))
                .setDuration(SLIDE_MS)
                .withEndAction(() -> {
                    try {
                        wm.removeView(root);
                    } catch (RuntimeException ignored) {
                        // already gone
                    }
                }).start();
    }

    // ---- content --------------------------------------------------------------------------------------------------

    private void rebuild() {
        if (closing) {
            return;
        }
        content.removeAllViews();
        // The Fedora VM's screen is in front: its controls, not those of a stream waiting in a small window
        final VmActivity vm = VmActivity.front();
        if (vm != null) {
            live.setText("Fedora VM on this phone");
            content.addView(section("fedora"));
            content.addView(row("Disconnect", RED, false, () -> {
                close();
                vm.disconnect();
            }));
            return;
        }
        final Game g = Game.shelfOwner();
        if (g == null || g.isFinishing()) {
            content.addView(label("no stream is running"));
            live.setText("no stream");
            return;
        }
        live.setText(g.connected ? "stream running" : "stream connecting…");

        // the stream notification's nine buttons, same order, same switch (Game.onStreamControl)
        content.addView(section("stream"));
        stream(g, 0, "Controller", true, false);
        stream(g, 1, "Special keys", true, false);
        stream(g, 2, "Perf overlay", true, false);
        stream(g, 3, "Disconnect (PiP)", false, true);
        stream(g, 4, "KB spacer", true, false);
        stream(g, 5, "Upload clip", false, false);
        stream(g, 6, "Fetch clip", false, false);
        stream(g, 7, "Rotate", false, true);
        boolean video = g.shelfToggleOn(8);
        stream(g, 8, video ? "Video back" : "Video to phone", true, true);

        // the i3 menu: what the menu entry / 4-finger tap does today (Super+Ctrl+M -> Pixel Menu on comrade)
        content.addView(section("i3"));
        content.addView(row("Pixel Menu", TEAL, false, () -> keys(g, g::openPixelMenu)));
        content.addView(row("Next workspace", TEAL, false, () -> keys(g, g::switchWorkspace)));
        content.addView(row("ALL: workspaces here", TEAL, false, g::shelfGatherHere));

        // the existing GameMenu points (each its existing Game method)
        content.addView(section("menu"));
        content.addView(row("Keyboard", TEAL, false, () -> withFocus(g, g::toggleKeyboard)));
        content.addView(row("Full virtual keyboard", TEAL, false, () -> withFocus(g, g::toggleFullKeyboard)));
        content.addView(row("Zoom mode", TEAL, g.isZoomModeEnabled(), () -> withFocus(g, g::toggleZoomMode)));
        if (g.allowChangeMouseMode) {
            content.addView(row("Mouse mode…", TEAL, false, () -> {
                close();
                withFocus(g, () -> g.selectMouseMode(g));
            }));
        }
        content.addView(row("Touch sensitivity", TEAL, false, () -> withFocus(g, g::switchTouchSensitivity)));
        content.addView(row("Floating button", TEAL, false, () -> withFocus(g, g::toggleFloatingButtonVisibility)));
        content.addView(row("Task manager", TEAL, false, () -> keys(g, () -> g.sendKeys(new short[]{
                KeyboardTranslator.VK_LCONTROL, KeyboardTranslator.VK_LSHIFT, KeyboardTranslator.VK_ESCAPE}))));
        content.addView(row("Special-key list…", TEAL, false, () -> {
            close();
            withFocus(g, g::shelfSpecialKeysMenu);
        }));
        ArrayList<String> cmds = g.getServerCmds();
        if (cmds != null && !cmds.isEmpty()) {
            content.addView(section("server commands"));
            for (int i = 0; i < cmds.size(); i++) {
                final int idx = i;
                content.addView(row("> " + cmds.get(i), TEAL, false, () -> keys(g, () -> g.sendExecServerCmd(idx))));
            }
        }
        content.addView(row("Quit session", RED, false, () -> {
            close();
            g.quit();
        }));
    }

    /** One notification button: Game.onStreamControl(cmd); toggles show their state with the red bar. */
    private void stream(Game g, int cmd, String name, boolean toggle, boolean leaves) {
        boolean on = toggle && g.shelfToggleOn(cmd);
        content.addView(row(name, TEAL, on, () -> {
            Log.i(TAG, "stream control " + cmd + " (" + name + ")");
            if (leaves) {
                close();
            }
            g.shelfStreamControl(cmd);
        }));
    }

    /** Key chords need the live connection (Game.sendKeys has no null check). */
    private void keys(Game g, Runnable r) {
        if (g.conn == null) {
            live.setText("not connected yet");
            return;
        }
        r.run();
    }

    /** GameMenu's runWithGameFocus, bounded: the overlay is not focusable, so Game keeps focus; wait up to 2 s. */
    private void withFocus(Game g, Runnable r) {
        withFocus(g, r, 20);
    }

    private void withFocus(Game g, Runnable r, int tries) {
        if (g.isFinishing()) {
            return;
        }
        if (!g.hasWindowFocus() && tries > 0) {
            main.postDelayed(() -> withFocus(g, r, tries - 1), 100);
            return;
        }
        r.run();
    }

    // ---- views (copied from ShaderEditor WallpaperShelf) ----------------------------------------------------------

    private TextView text(String s, int color, float sp) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        return t;
    }

    private TextView label(String s) {
        TextView t = text(s, DIM, 12);
        t.setPadding(dp(4), dp(8), dp(4), dp(2));
        return t;
    }

    private TextView section(String s) {
        TextView t = text(s, RED, 12);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(dp(4), dp(14), dp(4), dp(2));
        return t;
    }

    private View row(String s, int color, boolean bar, Runnable tap) {
        TextView t = text(s, color, 15);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setPadding(dp(10), dp(9), dp(6), dp(9));
        if (bar) {
            t.setBackground(new RedBar(dp(3)));
        }
        t.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            tap.run();
            if (!closing) {
                main.postDelayed(this::rebuild, REFRESH_MS);   // show the new on/off state
            }
        });
        return t;
    }

    private float density() {
        return c.getResources().getDisplayMetrics().density;
    }

    private int dp(int v) {
        return Math.round(v * density());
    }

    /** Window content: a tap outside the panel closes the shelf; Back closes it. */
    @SuppressLint("ViewConstructor")
    private final class Root extends FrameLayout {
        Root(Context context) {
            super(context);
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent ev) {
            if (ev.getActionMasked() == MotionEvent.ACTION_OUTSIDE) {
                close();
                return true;
            }
            return super.dispatchTouchEvent(ev);
        }

        @Override
        public boolean dispatchKeyEvent(KeyEvent ev) {
            if (ev.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                if (ev.getAction() == KeyEvent.ACTION_UP) {
                    close();
                }
                return true;
            }
            return super.dispatchKeyEvent(ev);
        }
    }

    /** ScrollView that never grows past [max] px. */
    @SuppressLint("ViewConstructor")
    private static final class MaxScroll extends ScrollView {
        private final int max;

        MaxScroll(Context context, int max) {
            super(context);
            this.max = Math.max(max, 1);
        }

        @Override
        protected void onMeasure(int w, int h) {
            super.onMeasure(w, MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST));
        }
    }

    /** ShaderEditor's shelf panel (termux-float skin/CutPanel): dark glass, two cut corners, thin red border. */
    private static final class Panel extends Drawable {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final float cut;

        Panel(float density) {
            cut = 14 * density;
            fill.setColor(GLASS);
            stroke.setColor(RED);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(Math.max(1f, density));
        }

        @Override
        protected void onBoundsChange(Rect b) {
            float h = stroke.getStrokeWidth() / 2;
            float l = b.left + h, t = b.top + h, r = b.right - h, bt = b.bottom - h;
            path.reset();
            path.moveTo(l + cut, t);
            path.lineTo(r, t);
            path.lineTo(r, bt - cut);
            path.lineTo(r - cut, bt);
            path.lineTo(l, bt);
            path.lineTo(l, t + cut);
            path.close();
        }

        @Override
        public void draw(Canvas canvas) {
            canvas.drawPath(path, fill);
            canvas.drawPath(path, stroke);
        }

        @Override
        public void setAlpha(int a) {
            fill.setAlpha(a);
            stroke.setAlpha(a);
        }

        @Override
        public void setColorFilter(ColorFilter cf) {
            fill.setColorFilter(cf);
            stroke.setColorFilter(cf);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /** Red bar on the left of an active row (the dock's look). */
    private static final class RedBar extends Drawable {
        private final Paint p = new Paint();
        private final int w;

        RedBar(int w) {
            this.w = w;
            p.setColor(RED);
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            canvas.drawRect(b.left, b.top + b.height() * 0.2f, b.left + w, b.bottom - b.height() * 0.2f, p);
        }

        @Override
        public void setAlpha(int a) {
            p.setAlpha(a);
        }

        @Override
        public void setColorFilter(ColorFilter cf) {
            p.setColorFilter(cf);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
