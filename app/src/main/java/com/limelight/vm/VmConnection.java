package com.limelight.vm;

import android.content.Context;
import android.crosvm.ICrosvmAndroidDisplayService;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;
import android.view.Surface;

import com.limelight.nvstream.NvConnection;
import com.limelight.nvstream.NvConnectionListener;
import com.limelight.nvstream.StreamConfiguration;
import com.limelight.nvstream.av.audio.AudioRenderer;
import com.limelight.nvstream.av.video.VideoDecoderRenderer;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.LimelightCryptoProvider;
import com.limelight.nvstream.input.KeyboardPacket;
import com.limelight.nvstream.input.MouseButtonPacket;
import com.limelight.nvstream.jni.MoonBridge;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.function.Supplier;

/**
 * The "stream" from our own Fedora VM: Game uses it exactly like a connection to a computer, but nothing goes over the
 * network. Picture: the VM draws into Game's surface itself (VmDisplay). Input: evdev events through vminput (root) into
 * crosvm's virtual touchscreen, keyboard, mouse and pointer. NOT wired yet: sound, game controllers, pen (falls back to touch).
 */
public final class VmConnection extends NvConnection {
    private static final String TAG = "FedoraVm";
    private static final String VM = "/data/local/tmp/ownvm";
    /** Size of the VM's display and touchscreen, as set in vm.sh. */
    public static final int W = 1280, H = 2856;

    private static final int TOUCH = 0, KEY = 1, MOUSE = 2, PTR = 3;            // vminput's devices
    private static final int EV_SYN = 0, EV_KEY = 1, EV_REL = 2, EV_ABS = 3;
    private static final int ABS_X = 0, ABS_Y = 1, MT_SLOT = 0x2f, MT_X = 0x35, MT_Y = 0x36, MT_ID = 0x39, BTN_TOUCH = 0x14a;

    private final Supplier<Surface> surface;
    private final HandlerThread thread = new HandlerThread("vm-input");
    private Handler out;
    private volatile boolean stopped;
    private volatile ICrosvmAndroidDisplayService display;
    private Process feed;
    private OutputStream pipe;

    public VmConnection(Context c, StreamConfiguration config, LimelightCryptoProvider crypto, Supplier<Surface> surface) {
        super(c, new ComputerDetails.AddressTuple(LocalVm.ADDRESS, 1), 0, "fedora-vm", config, crypto, null);
        this.surface = surface;
        thread.start();
        out = new Handler(thread.getLooper());
    }

    // ---- start / stop ----------------------------------------------------------------------------------------------

    @Override
    public void start(AudioRenderer audio, VideoDecoderRenderer video, NvConnectionListener listener) {
        new Thread(() -> {
            final String stage = "Fedora";
            listener.stageStarting(stage);
            try {
                // starts the VM (about 30 s) and Plasma only if they do not run yet
                int rc = new ProcessBuilder("su", "-c", "/system/bin/sh " + VM + "/vm.sh show >/dev/null 2>&1 </dev/null").start().waitFor();
                if (stopped) return;
                if (rc != 0) throw new IOException("the VM did not start (vm.sh show: " + rc + ")");
                ICrosvmAndroidDisplayService d = VmDisplay.await();
                synchronized (this) {
                    Surface s = surface.get();
                    if (stopped || s == null || !s.isValid()) return;
                    VmDisplay.attach(d, s);
                    display = d;
                    feed = new ProcessBuilder("su", "-c", "exec " + VM + "/vminput feed " + VM + "/run").start();
                    pipe = feed.getOutputStream();
                }
                d.asBinder().linkToDeath(() -> {
                    if (stopped) return;
                    listener.displayMessage("The Fedora VM has ended");
                    listener.connectionTerminated(MoonBridge.ML_ERROR_GRACEFUL_TERMINATION);
                }, 0);
                Log.i(TAG, "surface handed to the VM");
                listener.stageComplete(stage);
                listener.connectionStarted();
            } catch (Exception e) {
                Log.e(TAG, "start failed", e);
                if (stopped) return;
                listener.displayMessage("Fedora: " + e.getMessage());
                listener.stageFailed(stage, 0, -1);
            }
        }, "vm-start").start();
    }

    /** The VM keeps running, it only loses its picture. */
    @Override
    public void stop() {
        ICrosvmAndroidDisplayService d;
        synchronized (this) {
            stopped = true;
            d = display;
            display = null;
        }
        if (d != null) {
            try {
                d.removeSurface(false);
            } catch (Exception e) {
                Log.w(TAG, "removeSurface", e);
            }
        }
        out.post(() -> {
            try {
                if (pipe != null) pipe.close();       // vminput sees the end and lets go of every held key and finger
            } catch (IOException ignored) {
                // it is gone already
            }
            thread.quitSafely();
        });
    }

    // ---- events ----------------------------------------------------------------------------------------------------

    /** Triples of type, code, value for one device; the closing SYN is added here. */
    private void send(int dev, int... e) {
        ByteBuffer b = ByteBuffer.allocate((e.length / 3 + 1) * 12).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < e.length; i += 3) rec(b, dev, e[i], e[i + 1], e[i + 2]);
        rec(b, dev, EV_SYN, 0, 0);
        out.post(() -> {
            OutputStream p = pipe;
            if (p == null) return;
            try {
                p.write(b.array());
                p.flush();
            } catch (IOException x) {
                pipe = null;
                if (!stopped) Log.e(TAG, "input lost", x);
            }
        });
    }

    private static void rec(ByteBuffer b, int dev, int type, int code, int value) {
        b.putShort((short) dev).putShort((short) type).putShort((short) code).putShort((short) 0).putInt(value);
    }

    private static int clamp(float v, int size) {
        return Math.max(0, Math.min(size - 1, Math.round(v * size)));
    }

    // touch
    private final boolean[] finger = new boolean[10];
    private int fingers;

    @Override
    public synchronized int sendTouchEvent(byte type, int id, float x, float y, float pressure, float major, float minor, short rotation) {
        if (type == MoonBridge.LI_TOUCH_EVENT_CANCEL_ALL) {
            for (int i = 0; i < finger.length; i++) lift(i);
            return 0;
        }
        if (id < 0 || id >= finger.length) return 0;
        int px = clamp(x, W), py = clamp(y, H);
        switch (type) {
            case MoonBridge.LI_TOUCH_EVENT_DOWN:
                if (finger[id]) lift(id);
                finger[id] = true;
                if (fingers++ == 0) {
                    send(TOUCH, EV_ABS, MT_SLOT, id, EV_ABS, MT_ID, id, EV_ABS, MT_X, px, EV_ABS, MT_Y, py,
                            EV_KEY, BTN_TOUCH, 1, EV_ABS, ABS_X, px, EV_ABS, ABS_Y, py);
                } else {
                    send(TOUCH, EV_ABS, MT_SLOT, id, EV_ABS, MT_ID, id, EV_ABS, MT_X, px, EV_ABS, MT_Y, py);
                }
                break;
            case MoonBridge.LI_TOUCH_EVENT_MOVE:
                if (finger[id]) send(TOUCH, EV_ABS, MT_SLOT, id, EV_ABS, MT_X, px, EV_ABS, MT_Y, py);
                break;
            case MoonBridge.LI_TOUCH_EVENT_UP:
            case MoonBridge.LI_TOUCH_EVENT_CANCEL:
                lift(id);
                break;
            default:                                   // hovering: a touchscreen has none
                break;
        }
        return 0;
    }

    private void lift(int id) {
        if (!finger[id]) return;
        finger[id] = false;
        if (--fingers == 0) send(TOUCH, EV_ABS, MT_SLOT, id, EV_ABS, MT_ID, -1, EV_KEY, BTN_TOUCH, 0);
        else send(TOUCH, EV_ABS, MT_SLOT, id, EV_ABS, MT_ID, -1);
    }

    @Override
    public int sendPenEvent(byte type, byte tool, byte buttons, float x, float y, float pressure, float major, float minor,
                            short rotation, byte tilt) {
        return MoonBridge.LI_ERR_UNSUPPORTED;          // Game then sends it as touch
    }

    // mouse + pointer
    private int posX = W / 2, posY = H / 2, refW = W, refH = H, wheel, hwheel;

    @Override
    public void sendMouseMove(short dx, short dy) {
        send(MOUSE, EV_REL, 0, dx, EV_REL, 1, dy);
    }

    @Override
    public synchronized void sendMousePosition(short x, short y, short w, short h) {
        if (w <= 0 || h <= 0) return;
        refW = w;
        refH = h;
        posX = Math.max(0, Math.min(w, x));
        posY = Math.max(0, Math.min(h, y));
        send(PTR, EV_ABS, ABS_X, posX * 65535 / w, EV_ABS, ABS_Y, posY * 65535 / h);
    }

    @Override
    public synchronized void sendMouseMoveAsMousePosition(short dx, short dy, short w, short h) {
        if (w <= 0 || h <= 0) return;
        sendMousePosition((short) Math.max(0, Math.min(w, posX * w / refW + dx)),
                (short) Math.max(0, Math.min(h, posY * h / refH + dy)), w, h);
    }

    private void button(byte b, int down) {
        int code;
        switch (b) {
            case MouseButtonPacket.BUTTON_LEFT: code = 0x110; break;
            case MouseButtonPacket.BUTTON_RIGHT: code = 0x111; break;
            case MouseButtonPacket.BUTTON_MIDDLE: code = 0x112; break;
            case MouseButtonPacket.BUTTON_X1: code = 0x113; break;
            case MouseButtonPacket.BUTTON_X2: code = 0x114; break;
            default: return;
        }
        send(MOUSE, EV_KEY, code, down);
    }

    @Override
    public void sendMouseButtonDown(byte b) { button(b, 1); }

    @Override
    public void sendMouseButtonUp(byte b) { button(b, 0); }

    @Override
    public void sendMouseScroll(byte clicks) { sendMouseHighResScroll((short) (clicks * 120)); }

    @Override
    public void sendMouseHScroll(byte clicks) { sendMouseHighResHScroll((short) (clicks * 120)); }

    @Override
    public synchronized void sendMouseHighResScroll(short v) {
        wheel += v;
        int n = wheel / 120;
        wheel -= n * 120;
        if (n != 0) send(MOUSE, EV_REL, 11, v, EV_REL, 8, n);
        else send(MOUSE, EV_REL, 11, v);
    }

    @Override
    public synchronized void sendMouseHighResHScroll(short v) {
        hwheel += v;
        int n = hwheel / 120;
        hwheel -= n * 120;
        if (n != 0) send(MOUSE, EV_REL, 12, v, EV_REL, 6, n);
        else send(MOUSE, EV_REL, 12, v);
    }

    // keyboard
    private static final int L_CTRL = 29, L_SHIFT = 42, L_ALT = 56, R_ALT = 100, L_META = 125;
    private final boolean[] held = new boolean[256];

    @Override
    public synchronized void sendKeyboardInput(short keyMap, byte direction, byte modifier, byte flags) {
        int code = VmKeys.fromVk(keyMap & 0xff);
        if (code == 0) {
            Log.w(TAG, "no key for VK 0x" + Integer.toHexString(keyMap & 0xffff));
            return;
        }
        if (direction == KeyboardPacket.KEY_UP) {
            held[code] = false;
            send(KEY, EV_KEY, code, 0);
            return;
        }
        // a modifier that came only as a flag (touch keyboards) and not as a key of its own: hold it around this key
        int ctrl = need(modifier, KeyboardPacket.MODIFIER_CTRL, code, L_CTRL, 97);
        int shift = need(modifier, KeyboardPacket.MODIFIER_SHIFT, code, L_SHIFT, 54);
        int alt = need(modifier, KeyboardPacket.MODIFIER_ALT, code, L_ALT, R_ALT);
        int meta = need(modifier, KeyboardPacket.MODIFIER_META, code, L_META, 126);
        int[] mods = {ctrl, shift, alt, meta};
        for (int m : mods) if (m != 0) send(KEY, EV_KEY, m, 1);
        send(KEY, EV_KEY, code, held[code] ? 2 : 1);
        held[code] = true;
        for (int m : mods) if (m != 0) send(KEY, EV_KEY, m, 0);
    }

    private int need(byte modifier, byte flag, int code, int left, int right) {
        return (modifier & flag) == 0 || held[left] || held[right] || code == left || code == right ? 0 : left;
    }

    /** Types text key by key. The VM's keyboard layout is "us, altgr-intl", which also has the umlauts. */
    @Override
    public synchronized void sendUtf8Text(String text) {
        for (int i = 0; i < text.length(); i++) {
            int k = VmKeys.fromChar(text.charAt(i));
            if (k == 0) {
                Log.w(TAG, "no key for character U+" + Integer.toHexString(text.charAt(i)));
                continue;
            }
            int code = k & 0xff;
            if ((k & VmKeys.ALTGR) != 0) send(KEY, EV_KEY, R_ALT, 1);
            if ((k & VmKeys.SHIFT) != 0) send(KEY, EV_KEY, L_SHIFT, 1);
            send(KEY, EV_KEY, code, 1);
            send(KEY, EV_KEY, code, 0);
            if ((k & VmKeys.SHIFT) != 0) send(KEY, EV_KEY, L_SHIFT, 0);
            if ((k & VmKeys.ALTGR) != 0) send(KEY, EV_KEY, R_ALT, 0);
        }
    }

    // ---- things a VM on this phone does not have (yet) -------------------------------------------------------------

    @Override
    public void sendExecServerCmd(int cmdId) {}

    @Override
    public void sendControllerInput(short n, short mask, int buttons, byte lt, byte rt, short lx, short ly, short rx, short ry) {}

    @Override
    public int sendControllerArrivalEvent(byte n, short mask, byte type, int buttons, short caps) { return MoonBridge.LI_ERR_UNSUPPORTED; }

    @Override
    public int sendControllerTouchEvent(byte n, byte type, int id, float x, float y, float p) { return MoonBridge.LI_ERR_UNSUPPORTED; }

    @Override
    public int sendControllerMotionEvent(byte n, byte type, float x, float y, float z) { return MoonBridge.LI_ERR_UNSUPPORTED; }

    @Override
    public void sendControllerBatteryEvent(byte n, byte state, byte percent) {}
}
