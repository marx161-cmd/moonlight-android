package com.limelight;


import static com.limelight.StartExternalDisplayControlReceiver.requestFocusToExternalDisplayControl;
import static com.limelight.binding.input.KeyboardTranslator.getModifier;
import static com.limelight.utils.ExternalDisplayControlActivity.SECONDARY_SCREEN_NOTIFICATION_ID;
import static com.limelight.utils.ExternalDisplayControlActivity.closeExternalDisplayControl;
import static com.limelight.utils.ServerHelper.getActiveDisplay;
import static com.limelight.utils.ServerHelper.getSecondaryDisplay;

import com.limelight.binding.PlatformBinding;
import com.limelight.binding.audio.AndroidAudioRenderer;
import com.limelight.binding.input.ControllerHandler;
import com.limelight.binding.input.GameInputDevice;
import com.limelight.binding.input.KeyboardTranslator;
import com.limelight.binding.input.capture.InputCaptureManager;
import com.limelight.binding.input.capture.InputCaptureProvider;
import com.limelight.binding.input.touch.AbsoluteTouchContext;
import com.limelight.binding.input.touch.RelativeTouchContext;
import com.limelight.binding.input.driver.UsbDriverService;
import com.limelight.binding.input.evdev.EvdevListener;
import com.limelight.binding.input.touch.TouchContext;
import com.limelight.binding.input.touch.TrackpadContext;
import com.limelight.binding.input.virtual_controller.VirtualController;
import com.limelight.binding.input.virtual_controller.keyboard.KeyBoardController;
import com.limelight.binding.input.virtual_controller.keyboard.KeyBoardLayoutController;
import com.limelight.binding.video.CrashListener;
import com.limelight.binding.video.MediaCodecDecoderRenderer;
import com.limelight.binding.video.MediaCodecHelper;
import com.limelight.binding.video.PerfOverlayListener;
import com.limelight.nvstream.NvConnection;
import com.limelight.nvstream.NvConnectionListener;
import com.limelight.nvstream.StreamConfiguration;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.NvApp;
import com.limelight.nvstream.http.NvHTTP;
import com.limelight.nvstream.input.KeyboardPacket;
import com.limelight.nvstream.input.MouseButtonPacket;
import com.limelight.nvstream.jni.MoonBridge;
import com.limelight.preferences.GlPreferences;
import com.limelight.preferences.PreferenceConfiguration;
import com.limelight.profiles.ProfilesManager;
import com.limelight.ui.ExternalControllerView;
import com.limelight.ui.GameGestures;
import com.limelight.ui.StreamContainer;
import com.limelight.utils.Dialog;
import com.limelight.utils.ExternalDisplayControlActivity;
import com.limelight.utils.MouseModeOption;
import com.limelight.utils.PanZoomHandler;
import com.limelight.utils.PerformanceDataTracker;
import com.limelight.utils.ServerHelper;
import com.limelight.utils.ShortcutHelper;
import com.limelight.utils.SpinnerDialog;
import com.limelight.utils.UiHelper;
import com.limelight.vm.LocalVm;
import com.limelight.vm.VmConnection;

import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.app.AlertDialog;
import android.app.PictureInPictureParams;
import android.app.Service;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.widget.RemoteViews;
import androidx.core.app.NotificationCompat;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Outline;
import android.graphics.Point;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.hardware.input.InputManager;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.provider.Settings;
import android.os.IBinder;
import android.os.PersistableBundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Rational;
import android.view.Display;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.View;
import android.view.View.OnGenericMotionListener;
import android.view.View.OnSystemUiVisibilityChangeListener;
import android.view.View.OnTouchListener;
import android.view.ViewOutlineProvider;
import android.view.ViewParent;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.view.inputmethod.InputMethodManager;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.ImageButton;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.NotificationManagerCompat;
import androidx.preference.PreferenceManager;

import android.os.Looper;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Queue;
import java.util.ArrayDeque;

import java.io.ByteArrayInputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import android.view.SurfaceView;
import android.view.ViewGroup;


public class Game extends AppCompatActivity implements SurfaceHolder.Callback,
        OnGenericMotionListener, OnTouchListener, NvConnectionListener, EvdevListener,
        OnSystemUiVisibilityChangeListener, GameGestures, StreamContainer.InputCallbacks,
        ExternalControllerView.InputCallbacks,
        PerfOverlayListener, UsbDriverService.UsbDriverStateListener, View.OnKeyListener,
        com.limelight.ui.AnchorDragGestureRecognizer.Host {
    public static Game instance;

    private int lastButtonState = 0;

    // Only 2 touches are supported
    private final TouchContext[] touchContextMap = new TouchContext[2];
    private final TouchContext[] trackpadContextMap = new TouchContext[2];
    private PanZoomHandler panZoomHandler;
    private long threeFingerDownTime = 0;
    private long fourFingerDownTime = 0;
    private long fiveFingerDownTime = 0;

    private static final int REFERENCE_HORIZ_RES = 1280;
    private static final int REFERENCE_VERT_RES = 720;

    private static final int STYLUS_DOWN_DEAD_ZONE_DELAY = 100;
    private static final int STYLUS_DOWN_DEAD_ZONE_RADIUS = 20;

    private static final int STYLUS_UP_DEAD_ZONE_DELAY = 150;
    private static final int STYLUS_UP_DEAD_ZONE_RADIUS = 50;

    private static final int THREE_FINGER_TAP_THRESHOLD = 300;
    private static final int FOUR_FINGER_TAP_THRESHOLD = 300;
    private static final int FIVE_FINGER_TAP_THRESHOLD = 300;

    private Handler timerHandler;

    private ControllerHandler controllerHandler;
    private KeyboardTranslator keyboardTranslator;
    private VirtualController virtualController;

    private KeyBoardController keyBoardController;

    private KeyBoardLayoutController keyBoardLayoutController;

    private PreferenceConfiguration prefConfig;
    private SharedPreferences tombstonePrefs;

    private int displayWidth;
    private int displayHeight;
    private int currentOrientation;
    private boolean releaseOrientationLockOnConnect;
    private boolean pipOnConnect, videoMode, videoStart;

    public NvConnection conn;
    /** This "stream" is our own Fedora VM (com.limelight.vm): no network, no decoder, no comrade-only shortcuts. */
    public boolean localVm;
    private com.limelight.ui.AnchorDragGestureRecognizer anchorDragRecognizer;
    private SpinnerDialog spinner;
    private boolean displayedFailureDialog = false;
    private boolean connecting = false;
    public boolean connected = false;
    private boolean autoEnterPip = false;
    private boolean surfaceCreated = false;
    private boolean attemptedConnection = false;
    private int suppressPipRefCount = 0;
    private String pcName;
    private String appName;
    private NvApp app;
    private float desiredRefreshRate;

    private InputCaptureProvider inputCaptureProvider;
    private int modifierFlags = 0;
    private boolean grabbedInput = true;
    private boolean cursorVisible = false;
    private boolean isPanZoomMode = false;
    private boolean synthClickPending = false;
    private boolean pointerSwiping = false;
    private boolean waitingForAllModifiersUp = false;
    private int specialKeyCode = KeyEvent.KEYCODE_UNKNOWN;
    private StreamContainer streamContainer;
    private long synthTouchDownTime = 0;

    private boolean pendingDrag = false;
    private boolean isDragging = false;
    private float lastTouchDownX, lastTouchDownY;

    private long lastAbsTouchUpTime = 0;
    private long lastAbsTouchDownTime = 0;
    private float lastAbsTouchUpX, lastAbsTouchUpY;
    private float lastAbsTouchDownX, lastAbsTouchDownY;

    private boolean quitOnStop = false;
    private boolean isHidingOverlays;
    private boolean floatingButtonShown;
    private boolean overlayToggleZoomButtonShown;
    private TextView notificationOverlayView;
    private int requestedNotificationOverlayVisibility = View.GONE;
    private View performanceOverlayView;

    private TextView performanceOverlayLite;

    private TextView performanceOverlayBig;

    private MediaCodecDecoderRenderer decoderRenderer;
    private boolean reportedCrash;

    private WifiManager.WifiLock highPerfWifiLock;
    private WifiManager.WifiLock lowLatencyWifiLock;

    private boolean connectedToUsbDriverService = false;
    private ServiceConnection usbDriverServiceConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName componentName, IBinder iBinder) {
            UsbDriverService.UsbDriverBinder binder = (UsbDriverService.UsbDriverBinder) iBinder;
            binder.setListener(controllerHandler);
            binder.setStateListener(Game.this);
            binder.start();
            connectedToUsbDriverService = true;
        }

        @Override
        public void onServiceDisconnected(ComponentName componentName) {
            connectedToUsbDriverService = false;
        }
    };

    public static final String EXTRA_HOST = "Host";
    public static final String EXTRA_PORT = "Port";
    public static final String EXTRA_HTTPS_PORT = "HttpsPort";
    public static final String EXTRA_APP_NAME = "AppName";
    public static final String EXTRA_APP_UUID = "AppUUID";
    public static final String EXTRA_APP_ID = "AppId";
    public static final String EXTRA_UNIQUEID = "UniqueId";
    public static final String EXTRA_PC_UUID = "UUID";
    public static final String EXTRA_PC_NAME = "PcName";
    public static final String EXTRA_APP_HDR = "HDR";
    public static final String EXTRA_SERVER_CERT = "ServerCert";
    public static final String EXTRA_VDISPLAY = "VirtualDisplay";
    public static final String EXTRA_SERVER_COMMANDS = "ServerCommands";
    public static final String EXTRA_DISPLAY_ID = "DisplayID";
    public static final String EXTRA_RELEASE_ORIENTATION_LOCK = "ReleaseOrientationLock";
    // 2026-11-14 "video to phone" (scope.md): carried across the rotate relaunch
    public static final String EXTRA_PIP_ON_CONNECT = "PipOnConnect", EXTRA_VIDEO_MODE = "VideoMode";
    /** set by VideoToPhoneActivity -> ShortcutTrampoline: a fresh landscape stream that runs "Pixel: Video Landscape"
     * once connected (server commands need a connection), then enters PiP. */
    public static final String EXTRA_VIDEO_START = "VideoStart";
    /** rotateTo(): the next stream, started from onDestroy once this one is really gone. Game is singleTask: a
     * startActivity() while it still exists only reached the OLD instance, which then finished (2026-11-14). */
    private static Intent pendingRelaunch;

    public static final String CLIPBOARD_IDENTIFIER = "ArtemisStreaming";

    private String appUUID;
    private String host;
    private int port;
    private int httpsPort;
    private int appId;
    private String uniqueId;
    private X509Certificate serverCert;
    private boolean vDisplay;
    private ArrayList<String> serverCommands;

    private ViewParent rootView;
    private ClipboardManager clipboardManager;
    private boolean clipboardSyncRunning = false;

    private NvHTTP httpConn;

    public interface GameMenuCallbacks {
        void showMenu(GameInputDevice devic);
        void hideMenu();
        boolean isMenuOpen();
    }

    public GameMenuCallbacks gameMenuCallbacks;

    public boolean isInputOnly = true;
    public boolean allowChangeMouseMode = true;
    private boolean onExternelDisplay = false;
    private ImageButton floatingMenuButton;
    private ImageButton overlayToggleButton;
    private float floatingButtonDX, floatingButtonDY;
    private boolean isButtonMoving = false;
    private static final float CLICK_ACTION_THRESHOLD = 5;
    private float floatingButtonStartX, floatingButtonStartY;

    // Zoom button drag state
    private float zoomButtonDX, zoomButtonDY;
    private boolean isZoomButtonMoving = false;
    private float zoomButtonStartX, zoomButtonStartY;

    // Queue for batching commitText payloads
    private static final int UTF8_CHUNK_SIZE = 512;
    private final Queue<String> commitTextQueue = new ArrayDeque<>();
    private final Handler commitTextHandler = new Handler(Looper.getMainLooper());

    private final Runnable flushCommitTextQueue = new Runnable() {
        @Override
        public void run() {
            if (commitTextQueue.isEmpty()) {
                return;
            }
            String chunk = commitTextQueue.poll();
            if (conn != null) {
                conn.sendUtf8Text(chunk);
            }
            if (!commitTextQueue.isEmpty()) {
                commitTextHandler.postDelayed(this, 15);
            }
        }
    };

    private final Runnable backgroundPing = () -> {
        if (connected) {
            timerHandler.postDelayed(Game.this.backgroundPing, 20);
            MoonBridge.sendEmptyPayload();
        }
    };

    @SuppressLint({"MissingInflatedId", "ClickableViewAccessibility"})
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        instance = this;
        timerHandler = new Handler(Looper.getMainLooper());

        UiHelper.setLocale(this);

        // We don't want a title bar
        requestWindowFeature(Window.FEATURE_NO_TITLE);

        // Read the stream preferences
        prefConfig = PreferenceConfiguration.readPreferences(this);
        // 2026-11-14 (black-screen fix): the Dell Landscape instance is a SHARED landscape output (1920x1080). The
        // phone otherwise requests its native portrait res (1280x2856), which both resizes/flickers the shared Dell
        // output AND leaves the phone's decoder configured for portrait while the host sends landscape -> black.
        // Request the Dell's own 1920x1080 so client and host agree.
        if (DELL_LANDSCAPE_UUID.equalsIgnoreCase(getIntent().getStringExtra(EXTRA_PC_UUID))) {
            prefConfig.width = 1920;
            prefConfig.height = 1080;
        }
        // 2026-12-24 (owner: "patch diana then pls"): on comrade's Pixel instance ask for the size comrade wants
        // (the wallpaper shader's canvas: 1280x2856 or 1080x2410), so the host encodes that size and this phone scales
        // it to its screen. Host side head + per-client override follow the same value (~/bin/pixel-stream-fit).
        // <= PixelStreamSize.TIMEOUT_MS, any failure keeps the saved resolution.
        String pcUuid = getIntent().getStringExtra(EXTRA_PC_UUID);
        String pcHost = getIntent().getStringExtra(EXTRA_HOST);
        if (PixelStreamSize.PIXEL_HOST_UUID.equalsIgnoreCase(pcUuid) && pcHost != null) {
            long t0 = System.currentTimeMillis();
            int[] wanted = PixelStreamSize.fetchBounded(PixelStreamSize.urlFor(pcHost), PixelStreamSize.TIMEOUT_MS);
            long dt = System.currentTimeMillis() - t0;
            if (wanted != null) {
                LimeLog.info("PixelStreamSize: host wants " + wanted[0] + "x" + wanted[1] + " (saved "
                        + prefConfig.width + "x" + prefConfig.height + ", " + dt + " ms)");
                prefConfig.width = wanted[0];
                prefConfig.height = wanted[1];
            } else {
                LimeLog.info("PixelStreamSize: no answer in " + dt + " ms, keeping saved "
                        + prefConfig.width + "x" + prefConfig.height);
            }
        }
        localVm = LocalVm.UUID.equalsIgnoreCase(pcUuid);
        if (localVm) {
            // the VM draws straight into the SurfaceView, in the size of its display
            prefConfig.width = VmConnection.W;
            prefConfig.height = VmConnection.H;
            prefConfig.fps = 60;
            prefConfig.renderMode = 0;
            prefConfig.autoInvertVideoResolution = false;
            prefConfig.enableHdr = false;
            prefConfig.enablePerfOverlay = false;
            prefConfig.preventPacketLoss = false;
        }
        tombstonePrefs = Game.this.getSharedPreferences("DecoderTombstone", 0);

        if (prefConfig.fullScreen) {
            // Full-screen
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);

            // If we're going to use immersive mode, we want to have
            // the entire screen
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE |
                            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION |
                            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
        }

        getWindow().addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN);

        // Listen for UI visibility events
        getWindow().getDecorView().setOnSystemUiVisibilityChangeListener(this);

        // Change volume button behavior
        setVolumeControlStream(AudioManager.STREAM_MUSIC);

        // Inflate the content
        setContentView(R.layout.activity_game);

        clipboardManager = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);

        // Start the spinner
        spinner = SpinnerDialog.displayDialog(this, getResources().getString(R.string.conn_establishing_title),
                getResources().getString(R.string.conn_establishing_msg), true);


        Display currentDisplay = null;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            int displayId = getIntent().getIntExtra(EXTRA_DISPLAY_ID, Display.DEFAULT_DISPLAY);
            currentDisplay = getSystemService(DisplayManager.class).getDisplay(displayId);
        }

        if (currentDisplay == null) {
            currentDisplay = getWindowManager().getDefaultDisplay();
        }

        onExternelDisplay = currentDisplay.getDisplayId() != Display.DEFAULT_DISPLAY;

        boolean shouldInvertDecoderResolution = false;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                && onExternelDisplay
                && prefConfig.renderMode == 0 // For 3D we want to maintain configured resolution
        ) {
            Display.Mode currentMode = currentDisplay.getMode();
            displayWidth = currentMode.getPhysicalWidth();
            displayHeight = currentMode.getPhysicalHeight();
            prefConfig.width = displayWidth;
            prefConfig.height = displayHeight;
            prefConfig.fps = currentMode.getRefreshRate();
            prefConfig.videoScaleMode = PreferenceConfiguration.ScaleMode.STRETCH;
            prefConfig.enableFloatingButton = false;
            prefConfig.showOverlayZoomToggleButton = false;
            prefConfig.enablePip = false;
            currentOrientation = Configuration.ORIENTATION_LANDSCAPE;
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE);
        } else {
            if (prefConfig.renderMode != 0) {
                prefConfig.videoScaleMode = PreferenceConfiguration.ScaleMode.STRETCH;
            }

            if (prefConfig.autoOrientation) {
                currentOrientation = getResources().getConfiguration().orientation;
            } else {
                currentOrientation = Configuration.ORIENTATION_LANDSCAPE;
            }

            // 2026-11-14 (black-screen fix): the Dell Landscape output is landscape, but the phone starts portrait, so
            // autoInvertVideoResolution would invert the decoder res (1920x1080 -> 1080x1920) and never match the
            // host's landscape frames. Pin landscape for this host so the decoder is configured 1920x1080.
            if (DELL_LANDSCAPE_UUID.equalsIgnoreCase(getIntent().getStringExtra(EXTRA_PC_UUID))) {
                currentOrientation = Configuration.ORIENTATION_LANDSCAPE;
            }

            boolean portraitMode = currentOrientation == Configuration.ORIENTATION_PORTRAIT;
            shouldInvertDecoderResolution = portraitMode && prefConfig.autoInvertVideoResolution;

            displayWidth = shouldInvertDecoderResolution ? prefConfig.height : prefConfig.width;
            displayHeight = shouldInvertDecoderResolution ? prefConfig.width : prefConfig.height;

            // Enter landscape unless we're on a square screen
            setPreferredOrientationForActivity();
        }


        if (
                prefConfig.videoScaleMode == PreferenceConfiguration.ScaleMode.STRETCH ||
                        shouldIgnoreInsetsForResolution(displayWidth, displayHeight)
        ) {
            // Allow the activity to layout under notches if the fill-screen option
            // was turned on by the user or it's a full-screen native resolution
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                getWindow().getAttributes().layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
            }
            else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                getWindow().getAttributes().layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            }
        }

        //光标是否显示
        cursorVisible = prefConfig.enableMouseLocalCursor;

        // Listen for non-touch events on the game surface
        streamContainer = findViewById(R.id.streamContainer);
        streamContainer.init(this, prefConfig);
        streamContainer.setOnGenericMotionListener(this);
        streamContainer.setOnKeyListener(this);
        streamContainer.setInputCallbacks(this);
        streamContainer.setCommitTextEnabled(prefConfig.enableCommitText);

        rootView = streamContainer.getParent();

        //串流画面 顶部居中显示
        if(prefConfig.alignDisplayTopCenter){
            FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) streamContainer.getLayoutParams();
            params.gravity = Gravity.CENTER_HORIZONTAL|Gravity.TOP;
        }
        // Listen for touch events on the background touch view to enable trackpad mode
        // to work on areas outside of the StreamView itself. We use a separate View
        // for this rather than just handling it at the Activity level, because that
        // allows proper touch splitting, which the OSC relies upon.
        View backgroundTouchView = findViewById(R.id.backgroundTouchView);
        backgroundTouchView.setOnTouchListener(this);


        panZoomHandler = new PanZoomHandler(
                getApplicationContext(),
                this,
                streamContainer.getSurfaceView(),
                streamContainer,
                prefConfig
        );

        // Device-orientation-follow (physical rotation -> client + host VKMS) tried
        // and reverted 2026-08-21: reactions were "all over the place" live. Revisit
        // another day rather than debug further this session.

        // Restore previous zoom & pan if enabled and saved
        if (prefConfig.rememberZoomPan) {
            streamContainer.post(() -> panZoomHandler.setInitialZoomAndPan(
                    prefConfig.zoomScale,
                    prefConfig.panOffsetX,
                    prefConfig.panOffsetY
            ));
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // Request unbuffered input event dispatching for all input classes we handle here.
            // Without this, input events are buffered to be delivered in lock-step with VBlank,
            // artificially increasing input latency while streaming.
            streamContainer.requestUnbufferedDispatch(
                    InputDevice.SOURCE_CLASS_BUTTON | // Keyboards
                            InputDevice.SOURCE_CLASS_JOYSTICK | // Gamepads
                            InputDevice.SOURCE_CLASS_POINTER | // Touchscreens and mice (w/o pointer capture)
                            InputDevice.SOURCE_CLASS_POSITION | // Touchpads
                            InputDevice.SOURCE_CLASS_TRACKBALL // Mice (pointer capture)
            );
            backgroundTouchView.requestUnbufferedDispatch(
                    InputDevice.SOURCE_CLASS_BUTTON | // Keyboards
                            InputDevice.SOURCE_CLASS_JOYSTICK | // Gamepads
                            InputDevice.SOURCE_CLASS_POINTER | // Touchscreens and mice (w/o pointer capture)
                            InputDevice.SOURCE_CLASS_POSITION | // Touchpads
                            InputDevice.SOURCE_CLASS_TRACKBALL // Mice (pointer capture)
            );
        }

        notificationOverlayView = findViewById(R.id.notificationOverlay);

        performanceOverlayView = findViewById(R.id.performanceOverlay);

        performanceOverlayLite = findViewById(R.id.performanceOverlayLite);

        performanceOverlayBig = findViewById(R.id.performanceOverlayBig);

        inputCaptureProvider = InputCaptureManager.getInputCaptureProvider(this, this);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            streamContainer.setOnCapturedPointerListener(new View.OnCapturedPointerListener() {
                @Override
                public boolean onCapturedPointer(View view, MotionEvent motionEvent) {
//                    LimeLog.info("onCapturedPointer="+motionEvent.toString());
//                    LimeLog.info("onCapturedPointer-Device="+motionEvent.getDevice().toString());
                    return handleMotionEvent(view, motionEvent);
                }
            });
        }

        // Warn the user if they're on a metered connection
        ConnectivityManager connMgr = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        boolean isMetered = !localVm && connMgr.isActiveNetworkMetered();
        if (isMetered) {
            displayTransientMessage(getResources().getString(R.string.conn_metered));
        }

        // Make sure Wi-Fi is fully powered up
        WifiManager wifiMgr = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        try {
            highPerfWifiLock = wifiMgr.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "Moonlight High Perf Lock");
            highPerfWifiLock.setReferenceCounted(false);
            highPerfWifiLock.acquire();

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                lowLatencyWifiLock = wifiMgr.createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "Moonlight Low Latency Lock");
                lowLatencyWifiLock.setReferenceCounted(false);
                lowLatencyWifiLock.acquire();
            }
        } catch (SecurityException e) {
            // Some Samsung Galaxy S10+/S10e devices throw a SecurityException from
            // WifiLock.acquire() even though we have android.permission.WAKE_LOCK in our manifest.
            e.printStackTrace();
        }

        appName = Game.this.getIntent().getStringExtra(EXTRA_APP_NAME);
        pcName = Game.this.getIntent().getStringExtra(EXTRA_PC_NAME);

        host = Game.this.getIntent().getStringExtra(EXTRA_HOST);
        port = Game.this.getIntent().getIntExtra(EXTRA_PORT, NvHTTP.DEFAULT_HTTP_PORT);
        httpsPort = Game.this.getIntent().getIntExtra(EXTRA_HTTPS_PORT, 0); // 0 is treated as unknown
        appUUID = Game.this.getIntent().getStringExtra(EXTRA_APP_UUID);
        appId = Game.this.getIntent().getIntExtra(EXTRA_APP_ID, StreamConfiguration.INVALID_APP_ID);
        uniqueId = Game.this.getIntent().getStringExtra(EXTRA_UNIQUEID);
        vDisplay = Game.this.getIntent().getBooleanExtra(EXTRA_VDISPLAY, false);
        serverCommands = Game.this.getIntent().getStringArrayListExtra(EXTRA_SERVER_COMMANDS);
        releaseOrientationLockOnConnect = Game.this.getIntent().getBooleanExtra(EXTRA_RELEASE_ORIENTATION_LOCK, false);
        pipOnConnect = Game.this.getIntent().getBooleanExtra(EXTRA_PIP_ON_CONNECT, false);
        videoMode = Game.this.getIntent().getBooleanExtra(EXTRA_VIDEO_MODE, false);
        videoStart = Game.this.getIntent().getBooleanExtra(EXTRA_VIDEO_START, false);
        // 2026-11-14 (user: "force landscape for the dell on the pixel side"): the home launcher is portrait-locked,
        // so system auto-rotate won't flip us into the Dell Landscape stream. Force the activity itself to landscape
        // (setRequestedOrientation overrides the user rotation lock); the PiP/return-to-portrait dance still works.
        String connPcUuid = Game.this.getIntent().getStringExtra(EXTRA_PC_UUID);
        if (DELL_LANDSCAPE_UUID.equalsIgnoreCase(connPcUuid)) {
            currentOrientation = Configuration.ORIENTATION_LANDSCAPE;
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE);
        }
        boolean appSupportsHdr = Game.this.getIntent().getBooleanExtra(EXTRA_APP_HDR, false);
        byte[] derCertData = Game.this.getIntent().getByteArrayExtra(EXTRA_SERVER_CERT);

        app = new NvApp(appName != null ? appName : "app", appUUID, appId, appSupportsHdr);

        try {
            if (derCertData != null) {
                serverCert = (X509Certificate) CertificateFactory.getInstance("X.509")
                        .generateCertificate(new ByteArrayInputStream(derCertData));

                httpConn = new NvHTTP(new ComputerDetails.AddressTuple(host, port), httpsPort, uniqueId, serverCert, PlatformBinding.getCryptoProvider(this));
            }
        } catch (Exception e) {
            e.printStackTrace();
        }

        if (appId == StreamConfiguration.INVALID_APP_ID) {
            finish();
            return;
        }

        // Initialize the MediaCodec helper before creating the decoder
        GlPreferences glPrefs = GlPreferences.readPreferences(this);
        MediaCodecHelper.initialize(this, glPrefs.glRenderer);

        // Check if the user has enabled HDR
        boolean willStreamHdr = false;
        if (prefConfig.enableHdr) {
            if (onExternelDisplay) {
                // Enforce HDR on unsupported hardware can still enable 10bit streaming for better quality
                willStreamHdr = true;
            } else {
                // Start our HDR checklist
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    Display.HdrCapabilities hdrCaps = currentDisplay.getHdrCapabilities();

                    // We must now ensure our display is compatible with HDR10
                    if (hdrCaps != null) {
                        // getHdrCapabilities() returns null on Lenovo Lenovo Mirage Solo (vega), Android 8.0
                        for (int hdrType : hdrCaps.getSupportedHdrTypes()) {
                            if (hdrType == Display.HdrCapabilities.HDR_TYPE_HDR10) {
                                willStreamHdr = true;
                                break;
                            }
                        }
                    }

                    if (!willStreamHdr) {
                        // Nope, no HDR for us :(
                        Toast.makeText(this, "Display does not support HDR10", Toast.LENGTH_LONG).show();
                    }
                }
                else {
                    Toast.makeText(this, "HDR requires Android 7.0 or later", Toast.LENGTH_LONG).show();
                }
            }
        }

        // Check if the user has enabled performance stats overlay
        if (prefConfig.enablePerfOverlay) {
            performanceOverlayView.setVisibility(View.VISIBLE);
            if (prefConfig.enablePerfOverlayLite) {
                performanceOverlayLite.setVisibility(View.VISIBLE);
                if(prefConfig.enablePerfOverlayLiteDialog){
                    performanceOverlayLite.setOnClickListener(v -> showGameMenu(null));
                }
            } else {
                performanceOverlayBig.setVisibility(View.VISIBLE);
            }
            if (prefConfig.enablePerfOverlayBottom) {
                //performanceOverlayView.getLayoutParams().layout_gravity = Gravity.BOTTOM;
                FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) performanceOverlayView.getLayoutParams();
                params.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
                performanceOverlayView.setLayoutParams(params);
            }
        }

        decoderRenderer = new MediaCodecDecoderRenderer(
                this,
                prefConfig,
                new CrashListener() {
                    @Override
                    public void notifyCrash(Exception e) {
                        // The MediaCodec instance is going down due to a crash
                        // let's tell the user something when they open the app again

                        // We must use commit because the app will crash when we return from this function
                        tombstonePrefs.edit().putInt("CrashCount", tombstonePrefs.getInt("CrashCount", 0) + 1).commit();
                        reportedCrash = true;
                    }
                },
                tombstonePrefs.getInt("CrashCount", 0),
                connMgr.isActiveNetworkMetered(),
                willStreamHdr,
                shouldInvertDecoderResolution,
                glPrefs.glRenderer,
                this);

// --- Force tight thresholds (prefConfig.forceTightThresholds) ---
        try {
            boolean forceTight = false;
            if (prefConfig != null) {
                try {
                    java.lang.reflect.Field f = prefConfig.getClass().getDeclaredField("forceTightThresholds");
                    f.setAccessible(true);
                    Object v = f.get(prefConfig);
                    if (v instanceof Boolean) forceTight = (Boolean) v;
                } catch (Throwable ignored) {}
            }
            try { decoderRenderer.setForceTightThresholds(forceTight); } catch (Throwable ignored) {}
            if (forceTight) {
                LimeLog.info("ForceTightThresholds enabled: using vsync-based thresholds on all devices");
            }
        } catch (Throwable ignored) {}

// --- latency profile selection ---
        try {
            if (prefConfig != null && prefConfig.preferLowerDelays) {
                // Intermediate: more responsive than Balanced but not 0 µs
                decoderRenderer.setPreferLowerDelays(true);
                decoderRenderer.setPreferLowerDelaysTimeoutUs(500);  // 0.5 ms
                prefConfig.framePacing = PreferenceConfiguration.FRAME_PACING_BALANCED;
                LimeLog.info("PreferLowerDelays: preferLowerDelays=true, timeout=500us, pacing=BALANCED");
            } else {
                // Balanced default
                decoderRenderer.setPreferLowerDelays(false);
                decoderRenderer.setPreferLowerDelaysTimeoutUs(2000); // 2 ms
                prefConfig.framePacing = PreferenceConfiguration.FRAME_PACING_BALANCED;
                LimeLog.info("Balanced: preferLowerDelays=false, timeout=2000us, pacing=BALANCED");
            }
        } catch (Throwable ignored) {}

// Don't stream HDR if the decoder can't support it
        if (willStreamHdr && !decoderRenderer.isHevcMain10Hdr10Supported() && !decoderRenderer.isAv1Main10Supported()) {
            willStreamHdr = false;
            Toast.makeText(this, "Decoder does not support HDR10 profile", Toast.LENGTH_LONG).show();
        }
        // Display a message to the user if HEVC was forced on but we still didn't find a decoder
        if (prefConfig.videoFormat == PreferenceConfiguration.FormatOption.FORCE_HEVC && !decoderRenderer.isHevcSupported()) {
            Toast.makeText(this, "No HEVC decoder found", Toast.LENGTH_LONG).show();
        }

        // Display a message to the user if AV1 was forced on but we still didn't find a decoder
        if (prefConfig.videoFormat == PreferenceConfiguration.FormatOption.FORCE_AV1 && !decoderRenderer.isAv1Supported()) {
            Toast.makeText(this, "No AV1 decoder found", Toast.LENGTH_LONG).show();
        }

        // H.264 is always supported
        int supportedVideoFormats = MoonBridge.VIDEO_FORMAT_H264;
        if (decoderRenderer.isHevcSupported()) {
            supportedVideoFormats |= MoonBridge.VIDEO_FORMAT_H265;
            if (willStreamHdr && decoderRenderer.isHevcMain10Hdr10Supported()) {
                supportedVideoFormats |= MoonBridge.VIDEO_FORMAT_H265_MAIN10;
            }
        }
        if (decoderRenderer.isAv1Supported()) {
            supportedVideoFormats |= MoonBridge.VIDEO_FORMAT_AV1_MAIN8;
            if (willStreamHdr && decoderRenderer.isAv1Main10Supported()) {
                supportedVideoFormats |= MoonBridge.VIDEO_FORMAT_AV1_MAIN10;
            }
        }

        // 2026-11-14: the Dell Landscape output is shared with the Coffee Lake Dell appliance (i5-9500 / UHD 630:
        // HEVC Main/Main10 QuickSync, NO AV1 hw decode), and AV1 10-bit black-screened the Pixel here. Force HEVC
        // 8-bit for this host by dropping the AV1 + 10-bit bits so the host picks H.265 -- hw-decodable on both.
        if (DELL_LANDSCAPE_UUID.equalsIgnoreCase(getIntent().getStringExtra(EXTRA_PC_UUID))) {
            supportedVideoFormats &= ~(MoonBridge.VIDEO_FORMAT_AV1_MAIN8 | MoonBridge.VIDEO_FORMAT_AV1_MAIN10
                    | MoonBridge.VIDEO_FORMAT_H265_MAIN10);
        }

        int gamepadMask = ControllerHandler.getAttachedControllerMask(this);
        if (!prefConfig.multiController) {
            // Always set gamepad 1 present for when multi-controller is
            // disabled for games that don't properly support detection
            // of gamepads removed and replugged at runtime.
            gamepadMask = 1;
        }
        if (prefConfig.onscreenController) {
            // If we're using OSC, always set at least gamepad 1.
            gamepadMask |= 1;
        }

        // Set to the optimal mode for streaming
        float displayRefreshRate = prepareDisplayForRendering(currentDisplay);
        LimeLog.info("Display refresh rate: "+displayRefreshRate);

        // If the user requested frame pacing using a capped FPS, we will need to change our
        // desired FPS setting here in accordance with the active display refresh rate.
        int roundedRefreshRate = Math.round(displayRefreshRate);
        float chosenFrameRate = prefConfig.fps;
        if (prefConfig.framePacing == PreferenceConfiguration.FRAME_PACING_CAP_FPS) {
            if (prefConfig.fps >= roundedRefreshRate) {
                if (prefConfig.fps > roundedRefreshRate + 3) {
                    // Use frame drops when rendering above the screen frame rate
                    prefConfig.framePacing = PreferenceConfiguration.FRAME_PACING_BALANCED;
                    LimeLog.info("Using drop mode for FPS > Hz");
                } else if (roundedRefreshRate <= 49) {
                    // Let's avoid clearly bogus refresh rates and fall back to legacy rendering
                    prefConfig.framePacing = PreferenceConfiguration.FRAME_PACING_BALANCED;
                    LimeLog.info("Bogus refresh rate: " + roundedRefreshRate);
                }
                else {
                    chosenFrameRate = roundedRefreshRate - 1;
                    LimeLog.info("Adjusting FPS target for screen to " + chosenFrameRate);
                }
            }
        }

        if (prefConfig.framePacingWarpFactor > 0) {
            chosenFrameRate *= prefConfig.framePacingWarpFactor;
        }

        StreamConfiguration config = new StreamConfiguration.Builder()
                .setResolution(
                        displayWidth,
                        displayHeight
                )
                .setLaunchRefreshRate(prefConfig.fps)
                .setRefreshRate(chosenFrameRate)
                .setVirtualDisplay(vDisplay)
                .setResolutionScaleFactor(prefConfig.resolutionScaleFactor)
                .setApp(app)
                .setEnableUltraLowLatency(prefConfig.enableUltraLowLatency)
                .setBitrate(isMetered ? prefConfig.meteredBitrate: prefConfig.bitrate)
                .setEnableSops(prefConfig.enableSops)
                .enableLocalAudioPlayback(prefConfig.playHostAudio)
                .setMaxPacketSize(1392)
                .setRemoteConfiguration(StreamConfiguration.STREAM_CFG_AUTO) // NvConnection will perform LAN and VPN detection
                .setSupportedVideoFormats(supportedVideoFormats)
                .setAttachedGamepadMask(gamepadMask)
                .setClientRefreshRateX100((int)(displayRefreshRate * 100))
                .setAudioConfiguration(prefConfig.audioConfiguration)
                .setColorSpace(decoderRenderer.getPreferredColorSpace())
                .setColorRange(decoderRenderer.getPreferredColorRange())
                .setPersistGamepadsAfterDisconnect(!prefConfig.multiController)
                .build();

        // Initialize the connection
        conn = localVm
                ? new VmConnection(getApplicationContext(), config, PlatformBinding.getCryptoProvider(this),
                        () -> streamContainer.getSurface())
                : new NvConnection(getApplicationContext(),
                new ComputerDetails.AddressTuple(host, port),
                httpsPort, uniqueId, config,
                PlatformBinding.getCryptoProvider(this), serverCert);
        controllerHandler = new ControllerHandler(this, conn, this, prefConfig);
        keyboardTranslator = new KeyboardTranslator(prefConfig);

        InputManager inputManager = (InputManager) getSystemService(Context.INPUT_SERVICE);
        inputManager.registerInputDeviceListener(keyboardTranslator, null);

        // Initialize trackpad contexts
        for (int i = 0; i < trackpadContextMap.length; i++) {
            trackpadContextMap[i] = new TrackpadContext(conn, i, prefConfig.trackpadSwapAxis, prefConfig.trackpadSensitivityX, prefConfig.trackpadSensitivityY);
        }

        if (Objects.equals(appUUID, NvApp.REMOTE_INPUT_UUID)) {
            // Force trackpad mode since we won't see anything on the screen
            isInputOnly = true;
            allowChangeMouseMode = false;
            applyMouseMode(2);
        } else {
            if (prefConfig.enableFullExDisplay && onExternelDisplay) {
                requestFocusToExternalDisplayControl(this);
                listenForExternalDisplayRemoval();
            }

            // Initialize touch contexts based on preferences
            // The mouse mode preference is also read in PreferenceConfiguration to set the boolean flags
            initMouseMode();
        }

        if (prefConfig.onscreenController) {
            // create virtual onscreen controller
            if (prefConfig.hideOSCWhenHasGamepad) {
                if (!controllerHandler.hasController()) {
                    initVirtualController();
                }
            } else {
                initVirtualController();
            }
        }

        //特殊按键屏幕布局
        if(prefConfig.enableKeyboard){
            initKeyboardController();
        }

        if (!decoderRenderer.isAvcSupported()) {
            if (spinner != null) {
                spinner.dismiss();
                spinner = null;
            }

            // If we can't find an AVC decoder, we can't proceed
            Dialog.displayDialog(this, getResources().getString(R.string.conn_error_title),
                    "This device or ROM doesn't support hardware accelerated H.264 playback.", true);
            return;
        }

        // The connection will be started when the surface gets created
        //streamContainer.getHolder().addCallback(this);

        streamContainer.setOnSurfaceAvailable(() -> {
            if (!attemptedConnection) {
                LimeLog.info("Surface is available, starting connection...");
                attemptedConnection = true;

                // Der Decoder erhält die jeweils aktive Oberfläche vom Container
                decoderRenderer.setRenderTarget(streamContainer.getSurface());

                // Starten Sie die NvConnection
                conn.start(new AndroidAudioRenderer(Game.this, prefConfig.playHostAudio),
                        decoderRenderer, Game.this);
            }
        });

        gameMenuCallbacks = new GameMenu(this);

        floatingMenuButton = findViewById(R.id.floatingMenuButton);
        updateFloatingButtonVisibility(prefConfig.enableBackMenu && prefConfig.enableFloatingButton);
        initFloatingButton();

        overlayToggleButton = findViewById(R.id.overlayToggleZoomButton);
        setupOverlayToggleButton();

        //fixed size + pacing without back-pressure on MTK
        try {
            View root = findViewById(android.R.id.content);
            // Niente getIdentifier: troviamo la prima SurfaceView nel layout
            SurfaceView streamSurfaceView = findFirstSurfaceViewFrom(root);

            if (streamSurfaceView != null) {
                // Avoid resizes/glitches that break the compositor
                int vw = (prefConfig != null && prefConfig.width > 0) ? prefConfig.width : displayWidth;
                int vh = (prefConfig != null && prefConfig.height > 0) ? prefConfig.height : displayHeight;
                try { streamSurfaceView.getHolder().setFixedSize(vw, vh); } catch (Throwable ignored) {}
                try { streamSurfaceView.setZOrderOnTop(false); } catch (Throwable ignored) {}
                try { streamSurfaceView.setZOrderMediaOverlay(false); } catch (Throwable ignored) {}

                // 2) setFrameRate via reflection (compat < 30)
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                    float displayHz = 60f;
                    try {
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                            displayHz = currentDisplay.getMode().getRefreshRate();
                        } else {
                            displayHz = currentDisplay.getRefreshRate();
                        }
                    } catch (Throwable ignored) {}

                    float targetFps = (prefConfig != null && prefConfig.fps > 0) ? prefConfig.fps : displayHz;

                    boolean isMTKDevice;
                    try {
                        String sum = (android.os.Build.MANUFACTURER + " " + android.os.Build.HARDWARE + " " + android.os.Build.BOARD)
                                .toLowerCase(java.util.Locale.US);
                        isMTKDevice = sum.contains("mtk") || sum.contains("mediatek");
                    } catch (Throwable t) { isMTKDevice = false; }

                    int compat = isMTKDevice
                            ? Surface.FRAME_RATE_COMPATIBILITY_DEFAULT
                            : Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE;

                    try {
                        java.lang.reflect.Method m = SurfaceView.class.getMethod("setFrameRate", float.class, int.class);
                        m.invoke(streamSurfaceView, Math.min(targetFps, displayHz), compat);
                    } catch (Throwable ignored) {}
                }
            }
        } catch (Throwable ignored) {}

        // Publish real IME visibility to Cybersyn so the host-side i3 keyboard-spacer
        // (cybersyn-hid-relay.py) only reacts to Diana's own keyboard, not whichever app
        // on the phone happens to have focus -- SpectreBoard is the system default IME, so
        // its own onStartInputView/onFinishInputView fire for every app, not just Diana.
        // WindowInsets on Diana's own root view only ever reflects Diana's own IME state.
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            try {
                View insetsRoot = findViewById(android.R.id.content);
                if (insetsRoot != null) {
                    insetsRoot.setOnApplyWindowInsetsListener((v, insets) -> {
                        boolean imeVisible = insets.isVisible(android.view.WindowInsets.Type.ime());
                        publishKeyboardVisibleToCybersyn(imeVisible);
                        return v.onApplyWindowInsets(insets);
                    });
                }
            } catch (Throwable ignored) {}
        }

        // kiosk-gestures (2026-08-30): AbsSwipeUpHandler.getHomeTarget() (crDroid
        // Launcher3/quickstep patch) rejects the real Home edge-swipe while this app is
        // kiosk-flagged and broadcasts KIOSK_HOME_GESTURE, explicitly targeted at our
        // package. Also doubles as a generic same-receiver remote-trigger surface --
        // MINIMIZE_TO_PIP/ROTATE_SCREEN added so SpectreBoard macro scripts (num-key
        // popup, ~/.termux/spectreboard/08_pixel/) can fire the same actions the
        // in-stream GameMenu exposes, without a new IPC path per action. See
        // ~/builds/android/kiosk-gestures/scope.md.
        try {
            IntentFilter kioskHomeFilter = new IntentFilter();
            kioskHomeFilter.addAction("com.termux.diana.KIOSK_HOME_GESTURE");
            kioskHomeFilter.addAction("com.termux.diana.MINIMIZE_TO_PIP");
            kioskHomeFilter.addAction("com.termux.diana.ROTATE_SCREEN");
            kioskHomeFilter.addAction(STREAM_CTRL_ACTION);   // the stream-control notification (2026-10-28)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                // RECEIVER_EXPORTED (not NOT_EXPORTED): this broadcast comes
                // from a genuinely different app/process (Launcher3/quickstep, or Termux),
                // not the system/self -- NOT_EXPORTED blocks exactly that, confirmed live
                // 2026-08-30 (manual test broadcast returned result=0, never reached
                // onReceive()).
                registerReceiver(kioskHomeGestureReceiver, kioskHomeFilter, Context.RECEIVER_EXPORTED);
            } else {
                registerReceiver(kioskHomeGestureReceiver, kioskHomeFilter);
            }
        } catch (Throwable ignored) {}
    }

    // kiosk-gestures (2026-08-30): relays the caught Home gesture to comrade over the
    // already-live keyboard-passthrough channel, as an unused chord (Super+Ctrl+M) rather
    // than inventing a new IPC path. i3 binds this chord to open the Pixel menu. VK codes
    // are the same Win32 table VK_LWIN (0x5B) already uses above; VK_M is 0x4D.
    private static final short VK_M = 0x4D;
    // kiosk-gestures (2026-08-30): shared by the broadcast receiver below (from the
    // quickstep patch, real Home swipe -- not yet reliably firing, see scope.md) and
    // GameMenu's "Pixel Menu" option (manual, confirmed working end-to-end live) so both
    // paths stay in sync rather than duplicating the relay sequence.
    public void openPixelMenu() {
        if (conn == null) return;
        if (localVm) {                                    // Fedora: the Meta key alone = Plasma's own home / launcher
            conn.sendKeyboardInput(VK_LWIN, com.limelight.nvstream.input.KeyboardPacket.KEY_DOWN, (byte) 0, (byte) 0);
            conn.sendKeyboardInput(VK_LWIN, com.limelight.nvstream.input.KeyboardPacket.KEY_UP, (byte) 0, (byte) 0);
            return;
        }
        // Explicit real down/up events for each modifier, held across the M keystroke --
        // NOT the single-event modifier-byte parameter. Confirmed live 2026-08-30: the
        // modifier byte alone (one sendKeyboardInput call, CTRL|META in the modifier
        // arg) reached Diana's own log fine but never registered as a held Super/Ctrl on
        // the X side, so i3's bindsym never saw it. This mirrors the already-proven
        // WINDOW_MOVE pattern a few hundred lines below (onAnchorDragStart/End), which
        // sends VK_LWIN as its own real keydown/keyup rather than a modifier byte.
        byte noModifier = (byte) 0;
        conn.sendKeyboardInput(VK_LWIN, com.limelight.nvstream.input.KeyboardPacket.KEY_DOWN, noModifier, (byte) 0);
        conn.sendKeyboardInput((short) com.limelight.binding.input.KeyboardTranslator.VK_LCONTROL,
                com.limelight.nvstream.input.KeyboardPacket.KEY_DOWN, noModifier, (byte) 0);
        conn.sendKeyboardInput(VK_M, com.limelight.nvstream.input.KeyboardPacket.KEY_DOWN, noModifier, (byte) 0);
        conn.sendKeyboardInput(VK_M, com.limelight.nvstream.input.KeyboardPacket.KEY_UP, noModifier, (byte) 0);
        conn.sendKeyboardInput((short) com.limelight.binding.input.KeyboardTranslator.VK_LCONTROL,
                com.limelight.nvstream.input.KeyboardPacket.KEY_UP, noModifier, (byte) 0);
        conn.sendKeyboardInput(VK_LWIN, com.limelight.nvstream.input.KeyboardPacket.KEY_UP, noModifier, (byte) 0);
    }

    // kiosk-gestures (2026-09-01): left/right edge-swipe -> next workspace on whatever
    // output currently has focus (i3 `workspace next_on_output`, restricted implicitly by
    // focus rather than a hardcoded output name). Same Super+Ctrl+<key> relay pattern as
    // openPixelMenu() above -- VK_N is 0x4E, an otherwise-unused chord.
    private static final short VK_N = 0x4E;
    public void switchWorkspace() {
        if (conn == null || localVm) return;
        byte noModifier = (byte) 0;
        conn.sendKeyboardInput(VK_LWIN, com.limelight.nvstream.input.KeyboardPacket.KEY_DOWN, noModifier, (byte) 0);
        conn.sendKeyboardInput((short) com.limelight.binding.input.KeyboardTranslator.VK_LCONTROL,
                com.limelight.nvstream.input.KeyboardPacket.KEY_DOWN, noModifier, (byte) 0);
        conn.sendKeyboardInput(VK_N, com.limelight.nvstream.input.KeyboardPacket.KEY_DOWN, noModifier, (byte) 0);
        conn.sendKeyboardInput(VK_N, com.limelight.nvstream.input.KeyboardPacket.KEY_UP, noModifier, (byte) 0);
        conn.sendKeyboardInput((short) com.limelight.binding.input.KeyboardTranslator.VK_LCONTROL,
                com.limelight.nvstream.input.KeyboardPacket.KEY_UP, noModifier, (byte) 0);
        conn.sendKeyboardInput(VK_LWIN, com.limelight.nvstream.input.KeyboardPacket.KEY_UP, noModifier, (byte) 0);
    }

    private final BroadcastReceiver kioskHomeGestureReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            // android.util.Log, not LimeLog -- LimeLog wraps java.util.logging, which does
            // NOT reach logcat without an explicit FileHandler. Diagnostic only.
            String action = intent.getAction();
            android.util.Log.i("KioskHomeGesture", "onReceive action=" + action + " conn=" + (conn != null));
            if ("com.termux.diana.MINIMIZE_TO_PIP".equals(action)) {
                minimizeKioskToPip();
                return;
            }
            if ("com.termux.diana.ROTATE_SCREEN".equals(action)) {
                rotateScreen();
                return;
            }
            if (STREAM_CTRL_ACTION.equals(action)) {
                onStreamControl(intent.getIntExtra(STREAM_CTRL_EXTRA, -1));
                return;
            }
            openPixelMenu();
        }
    };

    // ---- STREAM-CONTROL NOTIFICATION (2026-10-28, scope.md): an ongoing notification with a custom
    // layout, promoted into the crDroid island pill (ongoing + a progress value), whose 8 buttons run the
    // same methods as the in-stream menu. Posted on every resume, removed when the stream activity that
    // owns it is destroyed -- rotateScreen() starts a NEW Game before finishing the old one, so only the
    // current owner may cancel it.
    private static final String STREAM_CTRL_ACTION = "com.termux.diana.STREAM_CTRL";
    private static final String STREAM_CTRL_EXTRA = "cmd";
    private static final String STREAM_CTRL_CHANNEL = "stream_controls";
    private static final int STREAM_CTRL_ID = 0x5d01;
    private static Game streamCtrlOwner;
    private static final int[] STREAM_CTRL_VIEWS = {R.id.sc_controller, R.id.sc_special, R.id.sc_hud,
            R.id.sc_disconnect, R.id.sc_spacer, R.id.sc_upload, R.id.sc_fetch, R.id.sc_rotate, R.id.sc_video};
    private static final int SC_ON = 0xFF7CFFB2, SC_OFF = 0xFFE6E6E6;

    private void onStreamControl(int cmd) {
        switch (cmd) {
            case 0: toggleVirtualController(); break;
            case 1: toggleKeyboardController(); break;
            case 2: toggleHUD(); break;
            case 3: minimizeKioskToPip(); return;         // = the menu's "Disconnect" (user 10-28: PiP; Quit Session ends it)
            case 4: toggleImeSpacerSuppression(); break;
            case 5: sendClipboard(true); break;
            case 6: getClipboard(0); break;
            case 7: rotateScreen(); return;               // relaunches Game; the new one re-posts
            case 8: toggleVideoToPhone(); return;         // 2026-11-14: landscape + desktop video on this output + PiP
            default: return;
        }
        postStreamControls();                             // toggles: show the new state
    }

    private RemoteViews streamControlViews() {
        RemoteViews v = new RemoteViews(getPackageName(), R.layout.notification_stream_controls);
        if (localVm) {                                    // these four only mean something to comrade
            for (int id : new int[]{R.id.sc_spacer, R.id.sc_upload, R.id.sc_fetch, R.id.sc_video}) v.setViewVisibility(id, View.GONE);
        }
        for (int i = 0; i < STREAM_CTRL_VIEWS.length; i++) {
            Intent intent = new Intent(STREAM_CTRL_ACTION).setPackage(getPackageName()).putExtra(STREAM_CTRL_EXTRA, i);
            v.setOnClickPendingIntent(STREAM_CTRL_VIEWS[i], PendingIntent.getBroadcast(this, i, intent,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        }
        // toggles are tinted while on
        v.setTextColor(R.id.sc_controller, prefConfig.onscreenController && virtualController != null ? SC_ON : SC_OFF);
        v.setTextColor(R.id.sc_special, keyBoardController != null && keyBoardController.shown ? SC_ON : SC_OFF);
        v.setTextColor(R.id.sc_hud, prefConfig.enablePerfOverlay ? SC_ON : SC_OFF);
        v.setTextColor(R.id.sc_spacer, prefConfig.suppressImeSpacer ? SC_OFF : SC_ON);   // on = the host spacer works
        v.setTextViewText(R.id.sc_video, videoMode ? "\u25C0 Video back" : "\u25B6 Video to phone");
        v.setTextColor(R.id.sc_video, videoMode ? SC_ON : SC_OFF);
        return v;
    }

    private void postStreamControls() {
        try {
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm == null) return;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                nm.createNotificationChannel(new NotificationChannel(STREAM_CTRL_CHANNEL,
                        "Stream controls", NotificationManager.IMPORTANCE_LOW));
            }
            NotificationCompat.Builder b = new NotificationCompat.Builder(this, STREAM_CTRL_CHANNEL)
                    .setSmallIcon(R.drawable.app_icon)
                    .setContentTitle("Diana")
                    .setOngoing(true)
                    .setOnlyAlertOnce(true)
                    .setShowWhen(false)
                    .setSilent(true)
                    .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                    .setCategory(NotificationCompat.CATEGORY_STATUS)
                    .setStyle(new NotificationCompat.DecoratedCustomViewStyle())
                    .setCustomContentView(streamControlViews())
                    .setCustomBigContentView(streamControlViews())
                    // ongoing + a progress value = promoted into the crDroid island (ShaderEditor v119's recipe)
                    .setProgress(100, 100, false);
            nm.notify(STREAM_CTRL_ID, b.build());
            streamCtrlOwner = this;
            DianaShelf.ownerChanged();                    // shelf shows the new state / the new owner
        } catch (Throwable t) {
            android.util.Log.w("StreamControls", "post failed", t);
        }
    }

    private void cancelStreamControls() {
        if (streamCtrlOwner != this) return;
        streamCtrlOwner = null;
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) nm.cancel(STREAM_CTRL_ID);
        DianaShelf.ownerChanged();                        // shelf: no stream any more (or Rotate's new Game re-posts)
    }

    // ---- DIANA SHELF (2026-12-25, SHELF_STATE.md): the pull-out overlay calls the SAME code as the notification
    // buttons (onStreamControl) and as GameMenu; these are only the doors into it, no new behaviour.
    /** The Game that owns the stream controls right now, or null when no stream runs. */
    static Game shelfOwner() { return streamCtrlOwner; }
    /** Exactly what a tap on notification button [cmd] runs (0..8, see onStreamControl). */
    void shelfStreamControl(int cmd) { onStreamControl(cmd); }
    /** The on/off state the notification tints, per cmd (0 controller, 1 special keys, 2 HUD, 4 spacer, 8 video). */
    boolean shelfToggleOn(int cmd) {
        switch (cmd) {
            case 0: return prefConfig != null && prefConfig.onscreenController && virtualController != null;
            case 1: return keyBoardController != null && keyBoardController.shown;
            case 2: return prefConfig != null && prefConfig.enablePerfOverlay;
            case 4: return prefConfig != null && !prefConfig.suppressImeSpacer;
            case 8: return videoMode;
            default: return false;
        }
    }
    /** GameMenu's "ALL" equivalent (today on vol-up while streaming, handleStreamVolumeKey). */
    void shelfGatherHere() { publishCybersynFifo("cybersyn/comrade/action", "script:i3-gather-here"); }
    /** GameMenu's own special-key list dialog (Esc, F11, Alt+F4, Win, the i3 keys, his imported shortcuts). */
    void shelfSpecialKeysMenu() {
        if (gameMenuCallbacks instanceof GameMenu) ((GameMenu) gameMenuCallbacks).showSpecialKeysMenu();
    }

    private Boolean lastPublishedKeyboardVisible = null;
    private Boolean pendingKeyboardVisible = null;
    private final android.os.Handler keyboardVisibleDebounceHandler =
        new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable keyboardVisibleDebounceRunnable = () -> {
        if (pendingKeyboardVisible == null) return;
        boolean settled = pendingKeyboardVisible;
        pendingKeyboardVisible = null;
        if (lastPublishedKeyboardVisible != null && lastPublishedKeyboardVisible == settled) {
            return;
        }
        lastPublishedKeyboardVisible = settled;
        sendKeyboardVisibleFifo(settled);
    };

    private void publishKeyboardVisibleToCybersyn(boolean visible) {
        // Profiles that already negotiate a shorter stream height (top-pinned, black
        // padding left for the keyboard) don't need the host to also carve out its own
        // i3 spacer -- that just eats a second helping of vertical space on top of what
        // the client already reserved. Let those profiles opt out entirely.
        if (localVm || prefConfig.suppressImeSpacer) {
            return;
        }

        // WindowInsets can report several true/false flips during a single IME show/hide
        // animation (observed live: multiple rapid spawn/kill cycles on the host-side spacer
        // per keyboard summon, occasionally racing xdotool into timing out entirely and
        // leaving the spacer window opaque). Debounce to the settled state after 200ms of
        // quiet instead of publishing every intermediate callback.
        pendingKeyboardVisible = visible;
        keyboardVisibleDebounceHandler.removeCallbacks(keyboardVisibleDebounceRunnable);
        keyboardVisibleDebounceHandler.postDelayed(keyboardVisibleDebounceRunnable, 200);
    }

    private void sendKeyboardVisibleFifo(boolean visible) {
        publishCybersynFifo("cybersyn/hid/keyboard_visible", visible ? "1" : "0");
    }

    /** Shared writer into Cybersyn's ingest FIFO -- same mechanism as SpectreBoard's
     * CybersynFifo.kt / the cybersyn-send wrapper, same file, same shared UID 1000. */
    private void publishCybersynFifo(String topic, String payload) { publishFifo(topic, payload); }

    static void publishFifo(String topic, String payload) {
        new Thread(() -> {
            try {
                // O_RDWR so open() never blocks even while Cybersyn's reader is respawning
                // (a plain O_WRONLY open on a FIFO blocks until a reader attaches); we only
                // ever write.
                java.io.FileDescriptor fd = android.system.Os.open(
                    "/data/data/com.termux/files/usr/tmp/cybersyn-pub.fifo",
                    android.system.OsConstants.O_RDWR, 0);
                try {
                    byte[] line = (topic + "\t" + payload + "\n")
                        .getBytes(java.nio.charset.StandardCharsets.UTF_8);
                    android.system.Os.write(fd, line, 0, line.length);
                } finally {
                    android.system.Os.close(fd);
                }
            } catch (Throwable ignored) {
                // Cybersyn down / FIFO absent -- these are momentary state pushes, nothing to retry.
            }
        }).start();
    }

    @SuppressLint("ClickableViewAccessibility")
    private void setupOverlayToggleButton() {
        if (overlayToggleButton != null) {
            if (prefConfig.showOverlayZoomToggleButton) {
                overlayToggleButton.setVisibility(View.VISIBLE);

                // Set initial appearance based on current state
                updateZoomButtonAppearance();

                // Touch listener for drag and click
                overlayToggleButton.setOnTouchListener((view, event) -> {
                    switch (event.getAction()) {
                        case MotionEvent.ACTION_DOWN:
                            zoomButtonStartX = event.getRawX();
                            zoomButtonStartY = event.getRawY();
                            zoomButtonDX = view.getX() - event.getRawX();
                            zoomButtonDY = view.getY() - event.getRawY();
                            isZoomButtonMoving = false;
                            return true;
                        case MotionEvent.ACTION_MOVE:
                            float newX = event.getRawX() + zoomButtonDX;
                            float newY = event.getRawY() + zoomButtonDY;

                            // Check if it's a move or just a tap
                            if (Math.abs(event.getRawX() - zoomButtonStartX) > CLICK_ACTION_THRESHOLD ||
                                    Math.abs(event.getRawY() - zoomButtonStartY) > CLICK_ACTION_THRESHOLD) {
                                isZoomButtonMoving = true;
                            }

                            // Ensure the button stays within screen bounds
                            if (newX < 0) newX = 0;
                            if (newY < 0) newY = 0;

                            int maxOffsetX = getWindow().getDecorView().getWidth() - view.getWidth();
                            if (newX > maxOffsetX) {
                                newX = maxOffsetX;
                            }

                            int maxOffsetY = getWindow().getDecorView().getHeight() - view.getHeight();
                            if (newY > maxOffsetY) {
                                newY = maxOffsetY;
                            }

                            view.setX(newX);
                            view.setY(newY);
                            return true;
                        case MotionEvent.ACTION_UP:
                            if (!isZoomButtonMoving) {
                                // It's a click event, toggle zoom mode
                                toggleZoomMode();
                                updateZoomButtonAppearance();
                            }
                            isZoomButtonMoving = false;
                            return true;
                        default:
                            return false;
                    }
                });
            } else {
                overlayToggleButton.setVisibility(View.GONE);
            }
        }
    }

    private void updateZoomButtonAppearance() {
        if (overlayToggleButton != null) {
            // Change background based on pan/zoom mode state
            overlayToggleButton.setBackgroundResource(isPanZoomMode ?
                    R.drawable.floating_menu_button_active : R.drawable.floating_menu_button);
            // No need for alpha changes since the color indicates the state
            overlayToggleButton.setAlpha(1.0f);
        }
    }

    private void listenForExternalDisplayRemoval() {
        DisplayManager displayManager = (DisplayManager) getSystemService(Context.DISPLAY_SERVICE);
        displayManager.registerDisplayListener(new DisplayManager.DisplayListener() {
            @Override
            public void onDisplayAdded(int displayId) {
            }

            @Override
            public void onDisplayRemoved(int displayId) {
                if (getSecondaryDisplay(getBaseContext()) == null) {
                    handleDisplayRemoved();
                    finish();
                }
            }

            @Override
            public void onDisplayChanged(int displayId) {
            }
        }, null);
    }

    private void handleDisplayRemoved() {
        NotificationManagerCompat.from(getBaseContext()).cancel(SECONDARY_SCREEN_NOTIFICATION_ID);
        closeExternalDisplayControl();
    }

    @SuppressLint("ClickableViewAccessibility")
    private void initFloatingButton() {
        // Touch listener for drag and click
        if (floatingMenuButton != null) {
            floatingMenuButton.setOnTouchListener((view, event) -> {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        floatingButtonStartX = event.getRawX();
                        floatingButtonStartY = event.getRawY();
                        floatingButtonDX = view.getX() - event.getRawX();
                        floatingButtonDY = view.getY() - event.getRawY();
                        isButtonMoving = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float newX = event.getRawX() + floatingButtonDX;
                        float newY = event.getRawY() + floatingButtonDY;

                        // Check if it's a move or just a tap
                        if (Math.abs(event.getRawX() - floatingButtonStartX) > CLICK_ACTION_THRESHOLD ||
                                Math.abs(event.getRawY() - floatingButtonStartY) > CLICK_ACTION_THRESHOLD) {
                            isButtonMoving = true;
                        }

                        // Ensure the button stays within screen bounds
                        if (newX < 0) newX = 0;
                        if (newY < 0) newY = 0;

                        int maxOffsetX = getWindow().getDecorView().getWidth() - view.getWidth();
                        if (newX > maxOffsetX) {
                            newX = maxOffsetX;
                        }

                        int maxOffsetY = getWindow().getDecorView().getHeight() - view.getHeight();
                        if (newY > maxOffsetY) {
                            newY = maxOffsetY;
                        }

                        view.setX(newX);
                        view.setY(newY);
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!isButtonMoving) {
                            // It's a click event, show menu
                            showGameMenu(null);
                        }
                        isButtonMoving = false;
                        return true;
                    default:
                        return false;
                }
            });
        }
    }

    private void initKeyboardController(){
        keyBoardController = new KeyBoardController(conn,(FrameLayout)rootView, this);
        keyBoardController.refreshLayout();
        keyBoardController.show();
    }

    public Boolean isKeyboardLayoutVisible() {
        return keyBoardLayoutController != null && keyBoardLayoutController.shown;
    }

    private void initVirtualController(){
        virtualController = new VirtualController(controllerHandler, (FrameLayout)rootView, this);
        virtualController.refreshLayout();
        virtualController.show();
    }

    private void initkeyBoardLayoutController(){
        keyBoardLayoutController = new KeyBoardLayoutController((FrameLayout)rootView, this, prefConfig);
        keyBoardLayoutController.refreshLayout();
        keyBoardLayoutController.show();
    }

    //显示隐藏虚拟特殊按键
    public void toggleKeyboardController(){
        if (keyBoardController==null) {
            initKeyboardController();
            return;
        }
        keyBoardController.toggleVisibility();
    }

    public void toggleFullKeyboard() {
        if (isOnExternalDisplay()) {
            ExternalDisplayControlActivity.toggleFullKeyboard();
            return;
        }
        if (keyBoardLayoutController == null) {
            initkeyBoardLayoutController();
            return;
        }
        keyBoardLayoutController.toggleVisibility();
    }

    //显示隐藏虚拟手柄控制器
    public void toggleVirtualController(){
        if (virtualController==null) {
            initVirtualController();
            prefConfig.onscreenController=true;
            return;
        }
        prefConfig.onscreenController= virtualController.switchShowHide() != 0;
    }

    private void setPreferredOrientationForActivity() {
        Display display = getActiveDisplay(Game.this, prefConfig);

        // For semi-square displays, we use more complex logic to determine which orientation to use (if any)
        if (PreferenceConfiguration.isSquarishScreen(display)) {
            int desiredOrientation = Configuration.ORIENTATION_UNDEFINED;

            // OSC doesn't properly support portrait displays, so don't use it in portrait mode by default
            if (prefConfig.onscreenController) {
                desiredOrientation = Configuration.ORIENTATION_LANDSCAPE;
            }

            // For native resolution, we will lock the orientation to the one that matches the specified resolution
            if (PreferenceConfiguration.isNativeResolution(prefConfig.width, prefConfig.height)) {
                if (displayWidth > displayHeight) {
                    desiredOrientation = Configuration.ORIENTATION_LANDSCAPE;
                }
                else {
                    desiredOrientation = Configuration.ORIENTATION_PORTRAIT;
                }
            }

            if (desiredOrientation == Configuration.ORIENTATION_LANDSCAPE) {
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE);
            }
            else if (desiredOrientation == Configuration.ORIENTATION_PORTRAIT) {
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT);
            }
            else {
                // If we don't have a reason to lock to portrait or landscape, allow any orientation
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_FULL_USER);
            }
        }
        else {
            // Lock to current orientation
            if (currentOrientation == Configuration.ORIENTATION_LANDSCAPE) {
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE);
            } else {
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT);
            }
        }
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);

        // Set requested orientation for possible new screen size
        setPreferredOrientationForActivity();

        if (virtualController != null) {
            // Refresh layout of OSC for possible new screen size
            virtualController.refreshLayout();
        }

        if(keyBoardController != null){
            keyBoardController.refreshLayout();
        }

        if(keyBoardLayoutController != null){
            keyBoardLayoutController.refreshLayout();
        }

        // Hide on-screen overlays in PiP mode
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (isInPictureInPictureMode()) {
                isHidingOverlays = true;

                floatingButtonShown = floatingMenuButton.isShown();

                if (floatingButtonShown) {
                    floatingMenuButton.setVisibility(View.GONE);
                }

                overlayToggleZoomButtonShown = overlayToggleButton != null && overlayToggleButton.isShown();

                if (overlayToggleZoomButtonShown) {
                    overlayToggleButton.setVisibility(View.GONE);
                }

                if (virtualController != null) {
                    virtualController.hide();
                }

                if (keyBoardController != null && keyBoardController.shown) {
                    keyBoardController.hide(true);
                }

                if (keyBoardLayoutController!=null && keyBoardLayoutController.shown) {
                    keyBoardLayoutController.hide(true);
                }

                hideGameMenu();

                performanceOverlayView.setVisibility(View.GONE);
                notificationOverlayView.setVisibility(View.GONE);

                // Disable sensors while in PiP mode
                controllerHandler.disableSensors();

                // Update GameManager state to indicate we're in PiP (still gaming, but interruptible)
                UiHelper.notifyStreamEnteringPiP(this);
            }
            else {
                isHidingOverlays = false;

                if (floatingButtonShown) {
                    floatingMenuButton.setVisibility(View.VISIBLE);
                }

                if (overlayToggleZoomButtonShown) {
                    overlayToggleButton.setVisibility(View.VISIBLE);
                }

                // Restore overlays to previous state when leaving PiP

                if (virtualController != null) {
                    virtualController.show();
                }

                if (keyBoardController != null && keyBoardController.shown) {
                    keyBoardController.show();
                }

                if(keyBoardLayoutController!=null && keyBoardLayoutController.shown){
                    keyBoardLayoutController.show();
                }

                if (prefConfig.enablePerfOverlay) {
                    performanceOverlayView.setVisibility(View.VISIBLE);
                }

                notificationOverlayView.setVisibility(requestedNotificationOverlayVisibility);

                // Enable sensors again after exiting PiP
                controllerHandler.enableSensors();

                // Update GameManager state to indicate we're out of PiP (gaming, non-interruptible)
                UiHelper.notifyStreamExitingPiP(this);
            }
        }
    }

    @TargetApi(Build.VERSION_CODES.O)
    private PictureInPictureParams getPictureInPictureParams(boolean autoEnter) {
        View view;
        Rect hint;
        if (prefConfig.videoScaleMode == PreferenceConfiguration.ScaleMode.FIT && streamContainer.getScaleX() == 1) {
            view = streamContainer;
        } else {
            view = (View)rootView;
        }

        int[] viewLocation = new int[2];

        view.getLocationOnScreen(viewLocation);

        int left = viewLocation[0];
        int top = viewLocation[1];
        int width = view.getWidth();
        int height = view.getHeight();
        Rational aspectRatio = new Rational(width, height);
        hint = new Rect(left, top, left + width, top + height);

        PictureInPictureParams.Builder builder =
                new PictureInPictureParams.Builder()
                        .setAspectRatio(aspectRatio)
                        .setSourceRectHint(hint);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(autoEnter);
            builder.setSeamlessResizeEnabled(true);
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (appName != null) {
                builder.setTitle(appName);
                if (pcName != null) {
                    builder.setSubtitle(pcName);
                }
            }
            else if (pcName != null) {
                builder.setTitle(pcName);
            }
        }

        return builder.build();
    }

    public void updatePipAutoEnter() {
        if (!prefConfig.enablePip || isOnExternalDisplay()) {
            return;
        }

        boolean autoEnter = connected && suppressPipRefCount == 0;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            setPictureInPictureParams(getPictureInPictureParams(autoEnter));
        }
        else {
            autoEnterPip = autoEnter;
        }
    }

    public void setMetaKeyCaptureState(boolean enabled) {
        // This uses custom APIs present on some Samsung devices to allow capture of
        // meta key events while streaming.
        try {
            Class<?> semWindowManager = Class.forName("com.samsung.android.view.SemWindowManager");
            Method getInstanceMethod = semWindowManager.getMethod("getInstance");
            Object manager = getInstanceMethod.invoke(null);

            if (manager != null) {
                Class<?>[] parameterTypes = new Class<?>[2];
                parameterTypes[0] = ComponentName.class;
                parameterTypes[1] = boolean.class;
                Method requestMetaKeyEventMethod = semWindowManager.getDeclaredMethod("requestMetaKeyEvent", parameterTypes);
                requestMetaKeyEventMethod.invoke(manager, this.getComponentName(), enabled);
            }
            else {
                LimeLog.warning("SemWindowManager.getInstance() returned null");
            }
        } catch (ClassNotFoundException | NoSuchMethodException | InvocationTargetException |
                 IllegalAccessException e) {
            e.printStackTrace();
        }
    }

    @Override
    public void onUserLeaveHint() {
        super.onUserLeaveHint();

        // PiP is only supported on Oreo and later, and we don't need to manually enter PiP on
        // Android S and later. On Android R, we will use onPictureInPictureRequested() instead.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            if (autoEnterPip && !isOnExternalDisplay()) {
                try {
                    // This has thrown all sorts of weird exceptions on Samsung devices
                    // running Oreo. Just eat them and close gracefully on leave, rather
                    // than crashing.
                    enterPictureInPictureMode(getPictureInPictureParams(false));
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }
        }
    }

    @Override
    @TargetApi(Build.VERSION_CODES.R)
    public boolean onPictureInPictureRequested() {
        // Enter PiP when requested unless we're on Android 12 which supports auto-enter.
        if (autoEnterPip && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            enterPictureInPictureMode(getPictureInPictureParams(false));
        }
        return true;
    }

    // PiP-triggered rotation (both a client-side rotateScreen() attempt and a
    // host-side VKMS-follow-via-MQTT attempt) tried and reverted 2026-08-21 -- neither
    // behaved reliably live. Revisit another day; PiP itself works fine unmodified.

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);

        // We can't guarantee the state of modifiers keys which may have
        // lifted while focus was not on us. Clear the modifier state.
        this.modifierFlags = 0;

        // With Android native pointer capture, capture is lost when focus is lost,
        // so it must be requested again when focus is regained.
        inputCaptureProvider.onWindowFocusChanged(hasFocus);
    }

    private boolean isRefreshRateEqualMatch(float refreshRate) {
        return refreshRate >= prefConfig.fps &&
                refreshRate <= prefConfig.fps + 3;
    }

    private boolean isRefreshRateGoodMatch(float refreshRate) {
        return refreshRate >= prefConfig.fps &&
                Math.round(refreshRate) % prefConfig.fps <= 3;
    }

    private boolean shouldIgnoreInsetsForResolution(int width, int height) {
        // Never ignore insets for non-native resolutions
        if (!PreferenceConfiguration.isNativeResolution(width, height)) {
            return false;
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Display display = getActiveDisplay(Game.this, prefConfig);
            for (Display.Mode candidate : display.getSupportedModes()) {
                // Ignore insets if this is an exact match for the display resolution
                if ((width == candidate.getPhysicalWidth() && height == candidate.getPhysicalHeight()) ||
                        (height == candidate.getPhysicalWidth() && width == candidate.getPhysicalHeight())) {
                    return true;
                }
            }
        }

        return false;
    }

    private boolean mayReduceRefreshRate() {
        return prefConfig.framePacing == PreferenceConfiguration.FRAME_PACING_CAP_FPS ||
                prefConfig.framePacing == PreferenceConfiguration.FRAME_PACING_MAX_SMOOTHNESS ||
                (prefConfig.framePacing == PreferenceConfiguration.FRAME_PACING_BALANCED && prefConfig.reduceRefreshRate);
    }

    public boolean isOnExternalDisplay() {
        return onExternelDisplay;
    }

    private float prepareDisplayForRendering(Display currentDisplay) {
        WindowManager.LayoutParams windowLayoutParams = getWindow().getAttributes();
        float displayRefreshRate;

        // On M, we can explicitly set the optimal display mode
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Display.Mode bestMode = currentDisplay.getMode();
            boolean isNativeResolutionStream = PreferenceConfiguration.isNativeResolution(prefConfig.width, prefConfig.height);
            boolean refreshRateIsGood = isRefreshRateGoodMatch(bestMode.getRefreshRate());
            boolean refreshRateIsEqual = isRefreshRateEqualMatch(bestMode.getRefreshRate());

            LimeLog.info("Current display mode: "+bestMode.getPhysicalWidth()+"x"+
                    bestMode.getPhysicalHeight()+"x"+bestMode.getRefreshRate());

            for (Display.Mode candidate : currentDisplay.getSupportedModes()) {
                boolean refreshRateReduced = candidate.getRefreshRate() < bestMode.getRefreshRate();
                boolean resolutionReduced = candidate.getPhysicalWidth() < bestMode.getPhysicalWidth() ||
                        candidate.getPhysicalHeight() < bestMode.getPhysicalHeight();
                boolean resolutionFitsStream = candidate.getPhysicalWidth() >= prefConfig.width &&
                        candidate.getPhysicalHeight() >= prefConfig.height;

                LimeLog.info("Examining display mode: "+candidate.getPhysicalWidth()+"x"+
                        candidate.getPhysicalHeight()+"x"+candidate.getRefreshRate());

                if (candidate.getPhysicalWidth() > 4096 && prefConfig.width <= 4096) {
                    // Avoid resolutions options above 4K to be safe
                    continue;
                }

                // On non-4K streams, we force the resolution to never change unless it's above
                // 60 FPS, which may require a resolution reduction due to HDMI bandwidth limitations,
                // or it's a native resolution stream.
                if (prefConfig.width < 3840 && prefConfig.fps <= 60 && !isNativeResolutionStream) {
                    if (currentDisplay.getMode().getPhysicalWidth() != candidate.getPhysicalWidth() ||
                            currentDisplay.getMode().getPhysicalHeight() != candidate.getPhysicalHeight()) {
                        continue;
                    }
                }

                // Make sure the resolution doesn't regress unless if it's over 60 FPS
                // where we may need to reduce resolution to achieve the desired refresh rate.
                if (resolutionReduced && !(prefConfig.fps > 60 && resolutionFitsStream)) {
                    continue;
                }

                if (mayReduceRefreshRate() && refreshRateIsEqual && !isRefreshRateEqualMatch(candidate.getRefreshRate())) {
                    // If we had an equal refresh rate and this one is not, skip it. In min latency
                    // mode, we want to always prefer the highest frame rate even though it may cause
                    // microstuttering.
                    continue;
                }
                else if (refreshRateIsGood) {
                    // We've already got a good match, so if this one isn't also good, it's not
                    // worth considering at all.
                    if (!isRefreshRateGoodMatch(candidate.getRefreshRate())) {
                        continue;
                    }

                    if (mayReduceRefreshRate()) {
                        // User asked for the lowest possible refresh rate, so don't raise it if we
                        // have a good match already
                        if (candidate.getRefreshRate() > bestMode.getRefreshRate()) {
                            continue;
                        }
                    }
                    else {
                        // User asked for the highest possible refresh rate, so don't reduce it if we
                        // have a good match already
                        if (refreshRateReduced) {
                            continue;
                        }
                    }
                }
                else if (!isRefreshRateGoodMatch(candidate.getRefreshRate())) {
                    // We didn't have a good match and this match isn't good either, so just don't
                    // reduce the refresh rate.
                    if (refreshRateReduced) {
                        continue;
                    }
                } else {
                    // We didn't have a good match and this match is good. Prefer this refresh rate
                    // even if it reduces the refresh rate. Lowering the refresh rate can be beneficial
                    // when streaming a 60 FPS stream on a 90 Hz device. We want to select 60 Hz to
                    // match the frame rate even if the active display mode is 90 Hz.
                }

                bestMode = candidate;
                refreshRateIsGood = isRefreshRateGoodMatch(candidate.getRefreshRate());
                refreshRateIsEqual = isRefreshRateEqualMatch(candidate.getRefreshRate());
            }

            LimeLog.info("Best display mode: "+bestMode.getPhysicalWidth()+"x"+
                    bestMode.getPhysicalHeight()+"x"+bestMode.getRefreshRate());

            // Only apply new window layout parameters if we've actually changed the display mode
            if (currentDisplay.getMode().getModeId() != bestMode.getModeId()) {
                // If we only changed refresh rate and we're on an OS that supports Surface.setFrameRate()
                // use that instead of using preferredDisplayModeId to avoid the possibility of triggering
                // bugs that can cause the system to switch from 4K60 to 4K24 on Chromecast 4K.
                if (prefConfig.enforceDisplayMode ||
                        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                        currentDisplay.getMode().getPhysicalWidth() != bestMode.getPhysicalWidth() ||
                        currentDisplay.getMode().getPhysicalHeight() != bestMode.getPhysicalHeight()) {
                    // Apply the display mode change
                    windowLayoutParams.preferredDisplayModeId = bestMode.getModeId();
                    getWindow().setAttributes(windowLayoutParams);
                }
                else {
                    LimeLog.info("Using setFrameRate() instead of preferredDisplayModeId due to matching resolution");
                }
            }
            else {
                LimeLog.info("Current display mode is already the best display mode");
            }

            displayRefreshRate = bestMode.getRefreshRate();
        }
        // On L, we can at least tell the OS that we want a refresh rate
        else {
            float bestRefreshRate = currentDisplay.getRefreshRate();
            for (float candidate : currentDisplay.getSupportedRefreshRates()) {
                LimeLog.info("Examining refresh rate: "+candidate);

                if (candidate > bestRefreshRate) {
                    // Ensure the frame rate stays around 60 Hz for <= 60 FPS streams
                    if (prefConfig.fps <= 60) {
                        if (candidate >= 63) {
                            continue;
                        }
                    }

                    bestRefreshRate = candidate;
                }
            }

            LimeLog.info("Selected refresh rate: "+bestRefreshRate);
            windowLayoutParams.preferredRefreshRate = bestRefreshRate;
            displayRefreshRate = bestRefreshRate;

            // Apply the refresh rate change
            getWindow().setAttributes(windowLayoutParams);
        }

        // Until Marshmallow, we can't ask for a 4K display mode, so we'll
        // need to hint the OS to provide one.
        boolean aspectRatioMatch = false;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            // We'll calculate whether we need to scale by aspect ratio. If not, we'll use
            // setFixedSize so we can handle 4K properly. The only known devices that have
            // >= 4K screens have exactly 4K screens, so we'll be able to hit this good path
            // on these devices. On Marshmallow, we can start changing to 4K manually but no
            // 4K devices run 6.0 at the moment.
            Point screenSize = new Point(0, 0);
            currentDisplay.getSize(screenSize);

            double screenAspectRatio = ((double)screenSize.y) / screenSize.x;
            double streamAspectRatio = ((double)displayHeight) / displayWidth;
            if (Math.abs(screenAspectRatio - streamAspectRatio) < 0.001|| isOnExternalDisplay()) {
                LimeLog.info("Stream has compatible aspect ratio with output display");
                aspectRatioMatch = true;
            }
        }

        // Don't do setFixedSize since it might not update the view dimensions correctly when entering PiP mode
        if (!(prefConfig.videoScaleMode == PreferenceConfiguration.ScaleMode.STRETCH || aspectRatioMatch)) {
            // Set the surface to scale based on the aspect ratio of the stream
            streamContainer.setDesiredAspectRatio((double)displayWidth / (double)displayHeight);
            streamContainer.setFillDisplay(prefConfig.videoScaleMode == PreferenceConfiguration.ScaleMode.FILL);
            LimeLog.info("surfaceChanged-->"+(double)displayWidth / (double)displayHeight);
            LimeLog.info("scaleMode-->"+prefConfig.videoScaleMode);
        }

        // Set the desired refresh rate that will get passed into setFrameRate() later
        desiredRefreshRate = displayRefreshRate;

        if (getPackageManager().hasSystemFeature(PackageManager.FEATURE_TELEVISION) ||
                getPackageManager().hasSystemFeature(PackageManager.FEATURE_LEANBACK)
                || isOnExternalDisplay()) {// TVs may take a few moments to switch refresh rates, and we can probably assume
            // it will be eventually activated.
            // external displays cant be compared with displaymanager currents display refreshrate
            // TODO: Improve this
            return displayRefreshRate;
        }
        else {
            // Use the lower of the current refresh rate and the selected refresh rate.
            // The preferred refresh rate may not actually be applied (ex: Battery Saver mode).
            return Math.min(currentDisplay.getRefreshRate(), displayRefreshRate);
        }
    }

    @SuppressLint("InlinedApi")
    private final Runnable hideSystemUi = new Runnable() {
        @Override
        public void run() {
            // In multi-window mode on N+, we need to drop our layout flags or we'll
            // be drawing underneath the system UI.
            if (!prefConfig.fullScreen || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInMultiWindowMode())) {
                Game.this.getWindow().getDecorView().setSystemUiVisibility(
                        View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
            }
            else {
                // Use immersive mode. Non-sticky (SYSTEM_UI_FLAG_IMMERSIVE, not
                // _STICKY) deliberately: sticky mode makes the first edge swipe only
                // transiently peek the hidden system bars/gesture nav rather than
                // firing the actual back/home action, requiring a second swipe to
                // commit it. Every session here is kiosk-locked (engageKiosk() on
                // every onResume, see below) and kiosk already fully suppresses the
                // status/nav bars its own way (cmd statusbar send-disable-flag), so
                // sticky's "peek before commit" safety net serves no purpose and just
                // adds gesture latency.
                Game.this.getWindow().getDecorView().setSystemUiVisibility(
                        View.SYSTEM_UI_FLAG_LAYOUT_STABLE |
                                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION |
                                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN |
                                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION |
                                View.SYSTEM_UI_FLAG_FULLSCREEN |
                                View.SYSTEM_UI_FLAG_IMMERSIVE);
            }
        }
    };

    private void hideSystemUi(int delay) {
        Handler h = getWindow().getDecorView().getHandler();
        if (h != null) {
            h.removeCallbacks(hideSystemUi);
            h.postDelayed(hideSystemUi, delay);
        }
    }

    @Override
    @TargetApi(Build.VERSION_CODES.N)
    public void onMultiWindowModeChanged(boolean isInMultiWindowMode) {
        super.onMultiWindowModeChanged(isInMultiWindowMode);

        // In multi-window, we don't want to use the full-screen layout
        // flag. It will cause us to collide with the system UI.
        // This function will also be called for PiP so we can cover
        // that case here too.
        if (isInMultiWindowMode) {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            decoderRenderer.notifyVideoBackground();
        }
        else {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            decoderRenderer.notifyVideoForeground();
        }

        // Correct the system UI visibility flags
        hideSystemUi(50);
    }

    @Override
    protected void onDestroy() {
        stopGyroMouse();
        cancelStreamControls();
        super.onDestroy();

        if (pendingRelaunch != null) {                   // rotateTo(): the new stream, now that this one is gone
            final Intent next = new Intent(pendingRelaunch).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            pendingRelaunch = null;
            final android.content.Context app = getApplicationContext();
            new Handler(Looper.getMainLooper()).postDelayed(() -> app.startActivity(next), 300);
        }

        instance = null;
        timerHandler.removeCallbacksAndMessages(null);

        try { unregisterReceiver(kioskHomeGestureReceiver); } catch (Throwable ignored) {}

        if (prefConfig.enableFullExDisplay) handleDisplayRemoved();

        if (controllerHandler != null) {
            controllerHandler.destroy();
        }
        if (keyboardTranslator != null) {
            InputManager inputManager = (InputManager) getSystemService(Context.INPUT_SERVICE);
            inputManager.unregisterInputDeviceListener(keyboardTranslator);
        }

        if (lowLatencyWifiLock != null) {
            lowLatencyWifiLock.release();
        }
        if (highPerfWifiLock != null) {
            highPerfWifiLock.release();
        }

        // Save zoom/pan before other cleanup
        if (prefConfig != null && prefConfig.rememberZoomPan && panZoomHandler != null) {
            SharedPreferences basePrefs = PreferenceManager.getDefaultSharedPreferences(this);
            basePrefs.edit()
                    .putFloat("number_zoom_scale", panZoomHandler.getScaleFactor())
                    .putFloat("number_pan_offset_x", panZoomHandler.getChildX())
                    .putFloat("number_pan_offset_y", panZoomHandler.getChildY())
                    .apply();
        }

        if (connectedToUsbDriverService) {
            // Unbind from the discovery service
            unbindService(usbDriverServiceConnection);
        }

        // Destroy the capture provider
        inputCaptureProvider.destroy();
        streamContainer.onDestroy();
    }

    @Override
    protected void onResume() {
        super.onResume();
        engageKiosk();
        postStreamControls();
    }

    @Override
    protected void onPause() {
        stopGyroMouse();
        if (isFinishing()) {
            // Stop any further input device notifications before we lose focus (and pointer capture)
            if (controllerHandler != null) {
                controllerHandler.stop();
            }

            // Ungrab input to prevent further input device notifications
            setInputGrabState(false);
        }

        disengageKiosk();

        super.onPause();
    }

    // kiosk-gestures (2026-08-30): Diana already runs same-UID-as-Termux/rooted, so it
    // engages/disengages its own kiosk state directly on foreground/background rather than
    // through a Cybersyn app_foreground rule (that trigger type never actually existed in
    // Cybersyn's engine -- see ~/builds/android/kiosk-gestures/scope.md and
    // ~/builds/android/artemis-patch/scope.md for the full history). Mirrors exactly what
    // the old, never-functional kiosk-artemis.yaml's action/exit_action did. Runs on every
    // onResume/onPause (including PiP transitions, which do fire onPause), not just real
    // app open/close -- commands are idempotent so this self-heals rather than needing to
    // be exactly once.
    private void runRootShell(String command) {
        try {
            Runtime.getRuntime().exec(new String[]{"su", "-c", command});
        } catch (Throwable ignored) {}
    }

    // kiosk-gestures (2026-08-30) follow-up: the power->Home relay (Cybersyn's
    // PowerHomeRelayTrigger profile, external_trigger "power_short" -> key.send
    // KEYCODE_HOME) must not be globally active -- Cybersyn has no real "is Diana
    // foreground" check of its own (app_foreground never existed in its engine, see
    // scope.md), so an always-on profile would relay Home on every power press in
    // every app, all the time. Instead Diana enables/disables that ONE profile itself,
    // exactly when it enables/disables kiosk -- same broadcast `cybersynctl profile
    // enable/disable` uses (com.termux.cybersyn.action.SET_PROFILE_ENABLED on
    // AutomationCliReceiver), just fired via root shell instead of adb.
    private void setPowerHomeRelayEnabled(boolean enabled) {
        runRootShell(
                "am broadcast -a com.termux.cybersyn.action.SET_PROFILE_ENABLED "
                + "-n com.termux.cybersyn/.core.external.AutomationCliReceiver "
                + "--es com.termux.cybersyn.extra.PROFILE_NAME \"PowerHomeRelayTrigger\" "
                + "--ez com.termux.cybersyn.extra.ENABLED " + enabled);
    }

    private void engageKiosk() {
        runRootShell(
                "echo performance > /sys/class/devfreq/codec_3p_freq/governor 2>/dev/null || true; "
                + "settings put global policy_control \"immersive.full=" + getPackageName() + "\"; "
                // 2026-11-27 (user): kiosk should only block HOME + RECENTS. The quick-settings and
                // notification-peek flags were removed so the QS panel and heads-up notifications work
                // while streaming; statusbar-expansion was already allowed (shade opens on a pull).
                + "cmd statusbar send-disable-flag home recents");
        setPowerHomeRelayEnabled(true);
    }

    private void disengageKiosk() {
        runRootShell(
                "cmd statusbar send-disable-flag none; "
                + "settings delete global policy_control 2>/dev/null || true; "
                + "echo powersave > /sys/class/devfreq/codec_3p_freq/governor 2>/dev/null || true");
        setPowerHomeRelayEnabled(false);
    }

    @Override
    protected void onStop() {
        super.onStop();

        SpinnerDialog.closeDialogs(this);
        Dialog.closeDialogs();

        if (virtualController != null) {
            virtualController.hide();
        }
        if (keyBoardController != null) {
            keyBoardController.hide();
        }

        if(keyBoardLayoutController!=null){
            keyBoardLayoutController.hide();
        }

        if (conn != null) {
            int videoFormat = decoderRenderer.getActiveVideoFormat();

            displayedFailureDialog = true;
            stopConnection();
            String message = null;
            String selectedVideoFormat = "";

            int averageEndToEndLat = decoderRenderer.getAverageEndToEndLatency();
            int averageDecoderLat = decoderRenderer.getAverageDecoderLatency();

            if (averageEndToEndLat > 0) {
                message = getResources().getString(R.string.conn_client_latency) + " " + averageEndToEndLat + " ms";
                if (averageDecoderLat > 0) {
                    message += " (" + getResources().getString(R.string.conn_client_latency_hw) + " " + averageDecoderLat + " ms)";
                }
            } else if (averageDecoderLat > 0) {
                message = getResources().getString(R.string.conn_hardware_latency) + " " + averageDecoderLat + " ms";
            }

            // Add the video codec to the post-stream toast
            selectedVideoFormat += " [";

            if ((videoFormat & MoonBridge.VIDEO_FORMAT_MASK_H264) != 0) {
                selectedVideoFormat += "H.264";
            } else if ((videoFormat & MoonBridge.VIDEO_FORMAT_MASK_H265) != 0) {
                selectedVideoFormat += "HEVC";
            } else if ((videoFormat & MoonBridge.VIDEO_FORMAT_MASK_AV1) != 0) {
                selectedVideoFormat += "AV1";
            }
            else {
                selectedVideoFormat += "UNKNOWN";
            }

            if ((videoFormat & MoonBridge.VIDEO_FORMAT_MASK_10BIT) != 0) {
                selectedVideoFormat += " HDR";
            }

            selectedVideoFormat += "]";

            if (message != null) {
                message += selectedVideoFormat;
            }

            if (message != null) {
                if (prefConfig.enableLatencyToast) {
                    Toast.makeText(this, message, Toast.LENGTH_LONG).show();
                }
            }

            // Clear the tombstone count if we terminated normally
            if (!reportedCrash && tombstonePrefs.getInt("CrashCount", 0) != 0) {
                tombstonePrefs.edit()
                        .putInt("CrashCount", 0)
                        .putInt("LastNotifiedCrashCount", 0)
                        .apply();
            }
            if(prefConfig.enablePerfLogging && decoderRenderer.performanceWasTracked()) {
                new PerformanceDataTracker().savePerformanceStatistics(
                        getBaseContext(),
                        Build.MODEL,
                        Build.VERSION.SDK_INT + "",
                        BuildConfig.VERSION_NAME,
                        selectedVideoFormat,
                        decoderRenderer.getMinDecoderLatency(),
                        decoderRenderer.getMinDecoderLatencyFullLog(),
                        String.valueOf((prefConfig.bitrate / 1000)),
                        displayWidth + "x" + displayHeight,
                        prefConfig.fps + " hz",
                        decoderRenderer.getAverageDecoderLatency() + " ms",
                        PreferenceConfiguration.getSelectedFramePacingName(getBaseContext()),
                        formatCurrentTime(System.currentTimeMillis())
                );
            }

        }

        finish();
    }

    public static String formatCurrentTime(long currentTimeMillis) {
        SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm");
        Date date = new Date(currentTimeMillis);
        return dateFormat.format(date);
    }

    private void setInputGrabState(boolean grab) {
        // Grab/ungrab the mouse cursor
        if (grab) {
            inputCaptureProvider.enableCapture();

            // Enabling capture may hide the cursor again, so
            // we will need to show it again.
            if (cursorVisible) {
                inputCaptureProvider.showCursor();
            }
        }
        else {
            inputCaptureProvider.disableCapture();
        }

        // Grab/ungrab system keyboard shortcuts
        setMetaKeyCaptureState(grab);

        grabbedInput = grab;
    }

    private final Runnable toggleGrab = new Runnable() {
        @Override
        public void run() {
            setInputGrabState(!grabbedInput);
        }
    };

    // Returns true if the key stroke was consumed
    private boolean handleSpecialKeys(int androidKeyCode, boolean down) {
        int modifierMask = 0;
        int nonModifierKeyCode = KeyEvent.KEYCODE_UNKNOWN;

        if (androidKeyCode == KeyEvent.KEYCODE_CTRL_LEFT ||
                androidKeyCode == KeyEvent.KEYCODE_CTRL_RIGHT) {
            modifierMask = KeyboardPacket.MODIFIER_CTRL;
        }
        else if (androidKeyCode == KeyEvent.KEYCODE_SHIFT_LEFT ||
                androidKeyCode == KeyEvent.KEYCODE_SHIFT_RIGHT) {
            modifierMask = KeyboardPacket.MODIFIER_SHIFT;
        }
        else if (androidKeyCode == KeyEvent.KEYCODE_ALT_LEFT ||
                androidKeyCode == KeyEvent.KEYCODE_ALT_RIGHT) {
            modifierMask = KeyboardPacket.MODIFIER_ALT;
        }
        else if (androidKeyCode == KeyEvent.KEYCODE_META_LEFT ||
                androidKeyCode == KeyEvent.KEYCODE_META_RIGHT) {
            modifierMask = KeyboardPacket.MODIFIER_META;
        }
        else {
            nonModifierKeyCode = androidKeyCode;
        }

        if (down) {
            this.modifierFlags |= modifierMask;
        }
        else {
            this.modifierFlags &= ~modifierMask;
        }

        // Handle the special combos on the key up
        if (waitingForAllModifiersUp || specialKeyCode != KeyEvent.KEYCODE_UNKNOWN) {
            if (specialKeyCode == androidKeyCode) {
                // If this is a key up for the special key itself, eat that because the host never saw the original key down
                return true;
            }
            else if (modifierFlags != 0) {
                // While we're waiting for modifiers to come up, eat all key downs and allow all key ups to pass
                return down;
            }
            else {
                // When all modifiers are up, perform the special action
                switch (specialKeyCode) {
                    // Toggle input grab
                    case KeyEvent.KEYCODE_Z:
                        Handler h = getWindow().getDecorView().getHandler();
                        if (h != null) {
                            h.postDelayed(toggleGrab, 250);
                        }
                        break;

                    // Quit
                    case KeyEvent.KEYCODE_Q:
                        finish();
                        break;

                    // Toggle cursor visibility
                    case KeyEvent.KEYCODE_C:
                        if (!grabbedInput) {
                            inputCaptureProvider.enableCapture();
                            grabbedInput = true;
                        }
                        cursorVisible = !cursorVisible;
                        if (cursorVisible) {
                            inputCaptureProvider.showCursor();
                        } else {
                            inputCaptureProvider.hideCursor();
                        }
                        break;

                    default:
                        break;
                }

                // Reset special key state
                specialKeyCode = KeyEvent.KEYCODE_UNKNOWN;
                waitingForAllModifiersUp = false;
            }
        }
        // Check if Ctrl+Alt+Shift is down when a non-modifier key is pressed
        else if ((modifierFlags & (KeyboardPacket.MODIFIER_CTRL | KeyboardPacket.MODIFIER_ALT | KeyboardPacket.MODIFIER_SHIFT)) ==
                (KeyboardPacket.MODIFIER_CTRL | KeyboardPacket.MODIFIER_ALT | KeyboardPacket.MODIFIER_SHIFT) &&
                (down && nonModifierKeyCode != KeyEvent.KEYCODE_UNKNOWN)) {
            switch (androidKeyCode) {
                case KeyEvent.KEYCODE_Z:
                case KeyEvent.KEYCODE_Q:
                case KeyEvent.KEYCODE_C:
                    // Remember that a special key combo was activated, so we can consume all key
                    // events until the modifiers come up
                    specialKeyCode = androidKeyCode;
                    waitingForAllModifiersUp = true;
                    return true;

                default:
                    // This isn't a special combo that we consume on the client side
                    return false;
            }
        }

        // Not a special combo
        return false;
    }

    // We cannot simply use modifierFlags for all key event processing, because
    // some IMEs will not generate real key events for pressing Shift. Instead
    // they will simply send key events with isShiftPressed() returning true,
    // and we will need to send the modifier flag ourselves.
    private byte getModifierState(KeyEvent event) {
        // Start with the global modifier state to ensure we cover the case
        // detailed in https://github.com/moonlight-stream/moonlight-android/issues/840
        byte modifier = getModifierState();
        if (event.isShiftPressed()) {
            modifier |= KeyboardPacket.MODIFIER_SHIFT;
        }
        if (event.isCtrlPressed()) {
            modifier |= KeyboardPacket.MODIFIER_CTRL;
        }
        if (event.isAltPressed()) {
            modifier |= KeyboardPacket.MODIFIER_ALT;
        }
        if (event.isMetaPressed()) {
            modifier |= KeyboardPacket.MODIFIER_META;
        }
        return modifier;
    }

    private byte getModifierState() {
        return (byte) modifierFlags;
    }

    // Volume keys while streaming (user 2026-10-15): vol-down HELD = gyro mouse for as long
    // as it is held; vol-up = comrade's i3 "ALL" (gather every workspace onto the output the
    // pointer is on). Consumed here so they no longer change the phone volume at all.
    private GyroMouse gyroMouse;

    private boolean handleStreamVolumeKey(int keyCode, KeyEvent event, boolean down) {
        if (keyCode != KeyEvent.KEYCODE_VOLUME_DOWN && keyCode != KeyEvent.KEYCODE_VOLUME_UP) {
            return false;
        }
        if (!connected || conn == null || (localVm && keyCode == KeyEvent.KEYCODE_VOLUME_UP)) {
            return false;   // not streaming yet (or vol-up = a comrade shortcut): leave the keys to Android
        }
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            if (down && event.getRepeatCount() == 0) {
                if (gyroMouse == null) {
                    gyroMouse = new GyroMouse(this, (dx, dy) -> {
                        if (!connected || conn == null) return;
                        short sx = (short) dx, sy = (short) dy;
                        if (prefConfig.absoluteMouseMode) {
                            sendAbsoluteMouseMoveAsPosition(sx, sy);
                        } else {
                            conn.sendMouseMove(sx, sy);
                        }
                    });
                }
                gyroMouse.start();
            } else if (!down && gyroMouse != null) {
                gyroMouse.stop();
            }
        } else if (down && event.getRepeatCount() == 0) {
            publishCybersynFifo("cybersyn/comrade/action", "script:i3-gather-here");
        }
        return true;
    }

    private void stopGyroMouse() {
        if (gyroMouse != null) gyroMouse.stop();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (handleStreamVolumeKey(keyCode, event, true)) return true;
        return handleKeyDown(event) || super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean handleKeyDown(KeyEvent event) {
        // Pass-through virtual navigation keys
        if ((event.getFlags() & KeyEvent.FLAG_VIRTUAL_HARD_KEY) != 0) {
            return false;
        }

        int deviceId = event.getDeviceId();
        if (prefConfig.ignoreSynthEvents && deviceId <= 0) {
            return false;
        }

        // Handle a synthetic back button event that some Android OS versions
        // create as a result of a right-click. This event WILL repeat if
        // the right mouse button is held down, so we ignore those.
        int eventSource = event.getSource();
        if ((eventSource == InputDevice.SOURCE_MOUSE ||
                eventSource == InputDevice.SOURCE_MOUSE_RELATIVE) &&
                event.getKeyCode() == KeyEvent.KEYCODE_BACK) {

            // Send the right mouse button event if mouse back and forward
            // are disabled. If they are enabled, handleMotionEvent() will take
            // care of this.
            if (!prefConfig.mouseNavButtons) {
                conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_RIGHT);
            }

            // Always return true, otherwise the back press will be propagated
            // up to the parent and finish the activity.
            return true;
        }

        boolean handled = false;

        if (ControllerHandler.isGameControllerDevice(event.getDevice())) {
            // Always try the controller handler first, unless it's an alphanumeric keyboard device.
            // Otherwise, controller handler will eat keyboard d-pad events.
            handled = controllerHandler.handleButtonDown(event);
        }

        // Try the keyboard handler if it wasn't handled as a game controller
        if (!handled) {
            // Let this method take duplicate key down events
            if (handleSpecialKeys(event.getKeyCode(), true)) {
                return true;
            }

            // Pass through keyboard input if we're not grabbing
            if (!grabbedInput) {
                return false;
            }

            // We'll send it as a raw key event if we have a key mapping, otherwise we'll send it
            // as UTF-8 text (if it's a printable character).
            short translated = keyboardTranslator.translate(event.getKeyCode(), event.getScanCode(), deviceId);
            if (translated == 0) {
                if (prefConfig.backAsMeta && event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                    translated = 0x5b; // Meta key
                } else {
                    // Make sure it has a valid Unicode representation and it's not a dead character
                    // (which we don't support). If those are true, we can send it as UTF-8 text.
                    //
                    // NB: We need to be sure this happens before the getRepeatCount() check because
                    // UTF-8 events don't auto-repeat on the host side.
                    int unicodeChar = event.getUnicodeChar();
                    if ((unicodeChar & KeyCharacterMap.COMBINING_ACCENT) == 0 && (unicodeChar & KeyCharacterMap.COMBINING_ACCENT_MASK) != 0) {
                        conn.sendUtf8Text(""+(char)unicodeChar);
                        return true;
                    }

                    return false;
                }
            }

            // Eat repeat down events
            if (event.getRepeatCount() > 0) {
                return true;
            }

            conn.sendKeyboardInput(translated, KeyboardPacket.KEY_DOWN, getModifierState(event),
                    keyboardTranslator.hasNormalizedMapping(event.getKeyCode(), deviceId) ? 0 : MoonBridge.SS_KBE_FLAG_NON_NORMALIZED);
        }

        return true;
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (handleStreamVolumeKey(keyCode, event, false)) return true;
        return handleKeyUp(event) || super.onKeyUp(keyCode, event);
    }

    @Override
    public boolean handleKeyUp(KeyEvent event) {
        // Pass-through virtual navigation keys
        if ((event.getFlags() & KeyEvent.FLAG_VIRTUAL_HARD_KEY) != 0) {
            return false;
        }

        int deviceId = event.getDeviceId();
        if (prefConfig.ignoreSynthEvents && deviceId <= 0) {
            return false;
        }

        // Handle a synthetic back button event that some Android OS versions
        // create as a result of a right-click.
        int eventSource = event.getSource();
        if ((eventSource == InputDevice.SOURCE_MOUSE ||
                eventSource == InputDevice.SOURCE_MOUSE_RELATIVE) &&
                event.getKeyCode() == KeyEvent.KEYCODE_BACK) {

            // Send the right mouse button event if mouse back and forward
            // are disabled. If they are enabled, handleMotionEvent() will take
            // care of this.
            if (!prefConfig.mouseNavButtons) {
                conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_RIGHT);
            }

            // Always return true, otherwise the back press will be propagated
            // up to the parent and finish the activity.
            return true;
        }

        boolean handled = false;
        if (ControllerHandler.isGameControllerDevice(event.getDevice())) {
            // Always try the controller handler first, unless it's an alphanumeric keyboard device.
            // Otherwise, controller handler will eat keyboard d-pad events.
            handled = controllerHandler.handleButtonUp(event);
        }

        // Try the keyboard handler if it wasn't handled as a game controller
        if (!handled) {
            if (handleSpecialKeys(event.getKeyCode(), false)) {
                return true;
            }

            // Pass through keyboard input if we're not grabbing
            if (!grabbedInput) {
                return false;
            }

            short translated = keyboardTranslator.translate(event.getKeyCode(), event.getScanCode(), deviceId);
            if (translated == 0) {
                if (prefConfig.backAsMeta && event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                    translated = 0x5b; // Meta key
                } else {
                    // If we sent this event as UTF-8 on key down, also report that it was handled
                    // when we get the key up event for it.
                    int unicodeChar = event.getUnicodeChar();
                    return (unicodeChar & KeyCharacterMap.COMBINING_ACCENT) == 0 && (unicodeChar & KeyCharacterMap.COMBINING_ACCENT_MASK) != 0;
                }
            }

            conn.sendKeyboardInput(translated, KeyboardPacket.KEY_UP, getModifierState(event),
                    keyboardTranslator.hasNormalizedMapping(event.getKeyCode(), deviceId) ? 0 : MoonBridge.SS_KBE_FLAG_NON_NORMALIZED);
        }

        return true;
    }

    @Override
    public boolean onKeyMultiple(int keyCode, int repeatCount, KeyEvent event) {
        return handleKeyMultiple(event) || super.onKeyMultiple(keyCode, repeatCount, event);
    }

    public boolean handleKeyMultiple(KeyEvent event) {
        // We can receive keys from a software keyboard that don't correspond to any existing
        // KEYCODE value. Android will give those to us as an ACTION_MULTIPLE KeyEvent.
        //
        // Despite the fact that the Android docs say this is unused since API level 29, these
        // events are still sent as of Android 13 for the above case.
        //
        // For other cases of ACTION_MULTIPLE, we will not report those as handled so hopefully
        // they will be passed to us again as regular singular key events.
        if (event.getKeyCode() != KeyEvent.KEYCODE_UNKNOWN || event.getCharacters() == null) {
            return false;
        }

        conn.sendUtf8Text(event.getCharacters());
        return true;
    }

    public void sendKeys(short[] keys) {
        final byte[] modifier = {(byte) 0};

        for (short key : keys) {
            conn.sendKeyboardInput(key, KeyboardPacket.KEY_DOWN, modifier[0], (byte) 0);

            // Apply the modifier of the pressed key, e.g. CTRL first issues a CTRL event (without
            // modifier) and then sends the following keys with the CTRL modifier applied
            modifier[0] |= getModifier(key);
        }

        new Handler().postDelayed((() -> {
            for (int pos = keys.length - 1; pos >= 0; pos--) {
                short key = keys[pos];

                // Remove the keys modifier before releasing the key
                modifier[0] &= (byte) ~getModifier(key);

                conn.sendKeyboardInput(key, KeyboardPacket.KEY_UP, modifier[0], (byte) 0);
            }
        }), GameMenu.KEY_UP_DELAY);
    }

    public boolean handleFocusChange(boolean hasFocus) {
        if (connected && prefConfig.smartClipboardSync) {
            if (hasFocus) {
                return sendClipboard(false);
            } else {
                return getClipboard(0);
            }
        }

        return false;
    }

    // Method to get clipboard content
    private String getClipboardContent(boolean force) {
        // Check if there is any clipboard data
        if (clipboardManager.hasPrimaryClip()) {
            ClipDescription clipDescription = clipboardManager.getPrimaryClipDescription();
            if (!force && clipDescription != null) {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
                    PersistableBundle extras = clipDescription.getExtras();
                    if (extras != null && extras.getBoolean(CLIPBOARD_IDENTIFIER)) {
                        // We're getting the clipboard data we just set/read a while ago
                        return null;
                    }
                } else {
                    CharSequence clipLabel = clipDescription.getLabel();
                    if (clipLabel != null && clipLabel.equals(CLIPBOARD_IDENTIFIER)) {
                        // We're getting the clipboard data we set a while ago
                        return null;
                    }
                }
            }

            ClipData clipData = clipboardManager.getPrimaryClip();

            if (clipData != null && clipData.getItemCount() > 0) {
                // Get the first item from the clipboard data
                ClipData.Item item = clipData.getItemAt(0);

                // Mark the clip as visited
                if (clipDescription != null) {
                    ClipData clonedClip = cloneClipData(clipDescription, item);
                    clipboardManager.setPrimaryClip(clonedClip);
                }

                // Get the text data from the clipboard item
                CharSequence clipText = item.getText();
                if (clipText == null) {
                    return  null;
                }
                return clipText.toString();
            }
        }

        return null;
    }

    private static @NonNull ClipData cloneClipData(ClipDescription clipDescription, ClipData.Item item) {
        ClipDescription clonedDescription = new ClipDescription(clipDescription);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            PersistableBundle extras = clipDescription.getExtras();
            if (extras == null) {
                extras = new PersistableBundle();
            }
            extras.putBoolean(CLIPBOARD_IDENTIFIER, true);
            clonedDescription.setExtras(extras);
        }

        return new ClipData(clonedDescription, item);
    }

    public boolean sendClipboard(boolean force) {
        if (localVm) return false;                        // not wired to the VM yet
        if (httpConn == null) {
            LimeLog.warning("httpConn not ready, cannot send clipboard!");
            return false;
        }

        String clipboardText = getClipboardContent(force);
        if (clipboardText != null) {
            new Thread() {
                public void run() {
                    try {
                        if (!httpConn.sendClipboard(clipboardText)) {
                            if (prefConfig.smartClipboardSyncToast) {
                                Game.this.runOnUiThread(() -> Toast.makeText(Game.this, getString(R.string.clipboard_sync_unsupported), Toast.LENGTH_SHORT).show());
                            }
                        } else {
                            if (prefConfig.smartClipboardSyncToast) {
                                Game.this.runOnUiThread(() -> Toast.makeText(Game.this, getString(R.string.send_clipboard_success), Toast.LENGTH_SHORT).show());
                            }
                        }
                    } catch (Exception e) {
                        e.printStackTrace();
                        if (prefConfig.smartClipboardSyncToast) {
                            Game.this.runOnUiThread(() -> Toast.makeText(Game.this, getString(R.string.send_clipboard_failed) + e.getMessage(), Toast.LENGTH_SHORT).show());
                        }
                    }
                }
            }.start();

            return true;
        }

        return false;
    }

    public boolean getClipboard(int delay) {
        if (localVm) return false;
        if (httpConn == null) {
            LimeLog.warning("httpConn not ready, cannot get clipboard!");
            return false;
        }

        if (delay == 0 && gameMenuCallbacks != null && gameMenuCallbacks.isMenuOpen()) {
            return false;
        }

        new Thread() {
            public void run() {
                if (clipboardSyncRunning) {
                    return;
                }

                clipboardSyncRunning = true;
                try {
                    if (delay > 0) {
                        sleep(delay);
                    }
                    String clipboardContent = httpConn.getClipboard();
                    ClipData clipData = ClipData.newPlainText(CLIPBOARD_IDENTIFIER, clipboardContent);

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                        ClipDescription clipDescription = clipData.getDescription();
                        PersistableBundle newExtras = new PersistableBundle();
                        newExtras.putBoolean(CLIPBOARD_IDENTIFIER, true);
                        if (prefConfig.hideClipboardContent) {
                            // We don't know if the message is sensitive or not, to be safe mark them all as sensitive.
                            newExtras.putBoolean("android.content.extra.IS_SENSITIVE", true);
                        }
                        clipDescription.setExtras(newExtras);
                    }

                    clipboardManager.setPrimaryClip(clipData);
                    if (prefConfig.smartClipboardSyncToast) {
                        Game.this.runOnUiThread(() -> Toast.makeText(Game.this, getString(R.string.get_clipboard_success), Toast.LENGTH_SHORT).show());
                    }
                } catch (Exception e) {
                    e.printStackTrace();
                    if (prefConfig.smartClipboardSyncToast) {
                        Game.this.runOnUiThread(() -> Toast.makeText(Game.this, getString(R.string.get_clipboard_failed) + e.getMessage(), Toast.LENGTH_SHORT).show());
                    }
                }
                clipboardSyncRunning = false;
            }
        }.start();

        return true;
    }

    private TouchContext getTouchContext(int actionIndex, TouchContext[] inputContextMap)
    {
        if (actionIndex < inputContextMap.length) {
            return inputContextMap[actionIndex];
        }
        else {
            return null;
        }
    }

    @Override
    public void toggleKeyboard() {
        if (isOnExternalDisplay()) {
            ExternalDisplayControlActivity.toggleKeyboard();
        } else {
            LimeLog.info("Toggling keyboard overlay");
            InputMethodManager inputManager = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            inputManager.toggleSoftInput(0, 0);
        }
    }

    private byte getLiTouchTypeFromEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN:
                return MoonBridge.LI_TOUCH_EVENT_DOWN;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP:
                if ((event.getFlags() & MotionEvent.FLAG_CANCELED) != 0) {
                    return MoonBridge.LI_TOUCH_EVENT_CANCEL;
                }
                else {
                    return MoonBridge.LI_TOUCH_EVENT_UP;
                }

            case MotionEvent.ACTION_MOVE:
                return MoonBridge.LI_TOUCH_EVENT_MOVE;

            case MotionEvent.ACTION_CANCEL:
                // ACTION_CANCEL applies to *all* pointers in the gesture, so it maps to CANCEL_ALL
                // rather than CANCEL. For a single pointer cancellation, that's indicated via
                // FLAG_CANCELED on a ACTION_POINTER_UP.
                // https://developer.android.com/develop/ui/views/touch-and-input/gestures/multi
                return MoonBridge.LI_TOUCH_EVENT_CANCEL_ALL;

            case MotionEvent.ACTION_HOVER_ENTER:
            case MotionEvent.ACTION_HOVER_MOVE:
                return MoonBridge.LI_TOUCH_EVENT_HOVER;

            case MotionEvent.ACTION_HOVER_EXIT:
                return MoonBridge.LI_TOUCH_EVENT_HOVER_LEAVE;

            case MotionEvent.ACTION_BUTTON_PRESS:
            case MotionEvent.ACTION_BUTTON_RELEASE:
                return MoonBridge.LI_TOUCH_EVENT_BUTTON_ONLY;

            default:
                return -1;
        }
    }

    //灵敏度保存到集合 适配多个手指
    private Map<String,SensitivityBean> sensitivityMap=new HashMap<>();

    //修改移动的触控灵敏度（通过修改移动的距离实现） 默认使用右半边屏幕的时候开启
    private float[] getStreamViewRelativeSensitivityXY(MotionEvent event,float normalizedX,float normalizedY,int pointerIndex){
        float[] normalized=new float[2];
        normalized[0]=normalizedX;
        normalized[1]=normalizedY;

        //如果不是全局模式 并且 坐标 不在右边 则返回
        if(!prefConfig.touchSensitivityGlobal&&normalizedX<getResources().getDisplayMetrics().widthPixels/2){
            return normalized;
        }
        if (event.getActionMasked() == MotionEvent.ACTION_MOVE) {
            SensitivityBean bean=sensitivityMap.get(String.valueOf(event.getPointerId(pointerIndex)));
            if(bean==null){
                bean=new SensitivityBean();
            }
            if(bean.getLastAbsoluteX() !=-1){
                float dx=normalizedX- bean.getLastAbsoluteX();
                float dy=normalizedY- bean.getLastAbsoluteY();
                dx*=0.01f*prefConfig.touchSensitivityX;//灵敏度
                dy*=0.01f*prefConfig.touchSensitivityY;
                normalizedX= bean.getLastRelativelyX() +dx;
                normalizedY= bean.getLastRelativelyY() +dy;
            }
            if(prefConfig.touchSensitivityRotationAuto){
                if(normalizedX>= getInputReferenceWidth()){
                    normalizedX= getInputReferenceWidth()/2.0f;
                }
                if(normalizedY>= getInputReferenceHeight()){
                    normalizedY= getInputReferenceHeight()/2.0f;
                }
            }
            bean.setLastAbsoluteX(event.getX(pointerIndex));
            bean.setLastAbsoluteY(event.getY(pointerIndex));
            bean.setLastRelativelyX(normalizedX);
            bean.setLastRelativelyY(normalizedY);
            sensitivityMap.put(String.valueOf(event.getPointerId(pointerIndex)),bean);
        }
        //抬起的时候，恢复初始化状态
        if (event.getActionMasked() == MotionEvent.ACTION_UP||event.getActionMasked() == MotionEvent.ACTION_POINTER_UP) {
            sensitivityMap.remove(String.valueOf(event.getPointerId(pointerIndex)));
        }
        normalized[0]=normalizedX;
        normalized[1]=normalizedY;
        return normalized;
    }


    private View getInputReferenceView() {
        View surfaceView = streamContainer != null ? streamContainer.getSurfaceView() : null;
        if (surfaceView != null && surfaceView.getWidth() > 0 && surfaceView.getHeight() > 0) {
            return surfaceView;
        }
        return streamContainer;
    }

    private int getInputReferenceWidth() {
        View referenceView = getInputReferenceView();
        return referenceView != null && referenceView.getWidth() > 0 ? referenceView.getWidth() : streamContainer.getWidth();
    }

    private int getInputReferenceHeight() {
        View referenceView = getInputReferenceView();
        return referenceView != null && referenceView.getHeight() > 0 ? referenceView.getHeight() : streamContainer.getHeight();
    }

    private int getAbsoluteMouseReferenceWidth() {
        if (prefConfig.absoluteMouseHostOffsetEnable && prefConfig.absoluteMouseHostReferenceWidth > 0) {
            return prefConfig.absoluteMouseHostReferenceWidth;
        }
        return getInputReferenceWidth();
    }

    private int getAbsoluteMouseReferenceHeight() {
        if (prefConfig.absoluteMouseHostOffsetEnable && prefConfig.absoluteMouseHostReferenceHeight > 0) {
            return prefConfig.absoluteMouseHostReferenceHeight;
        }
        return getInputReferenceHeight();
    }

    private int applyAbsoluteMouseOffsetX(float x) {
        int eventX = Math.round(x);
        if (prefConfig.absoluteMouseHostOffsetEnable) {
            eventX += prefConfig.absoluteMouseHostOffsetX;
        }
        int referenceWidth = getAbsoluteMouseReferenceWidth();
        return Math.min(Math.max(eventX, 0), referenceWidth);
    }

    private int applyAbsoluteMouseOffsetY(float y) {
        int eventY = Math.round(y);
        if (prefConfig.absoluteMouseHostOffsetEnable) {
            eventY += prefConfig.absoluteMouseHostOffsetY;
        }
        int referenceHeight = getAbsoluteMouseReferenceHeight();
        return Math.min(Math.max(eventY, 0), referenceHeight);
    }

    private void sendAbsoluteMousePosition(float x, float y) {
        int sendX = applyAbsoluteMouseOffsetX(x);
        int sendY = applyAbsoluteMouseOffsetY(y);
        conn.sendMousePosition((short)sendX, (short)sendY,
                (short)getAbsoluteMouseReferenceWidth(), (short)getAbsoluteMouseReferenceHeight());
    }

    private void sendAbsoluteMouseMoveAsPosition(short deltaX, short deltaY) {
        conn.sendMouseMoveAsMousePosition(
                deltaX, deltaY,
                (short)getAbsoluteMouseReferenceWidth(), (short)getAbsoluteMouseReferenceHeight()
        );
    }

    private float[] getCoordinatesRelativeToStreamContainer(View touchedView, float viewRelativeX, float viewRelativeY) {
        View sourceView = touchedView != null ? touchedView : getInputReferenceView();
        View referenceView = getInputReferenceView();
        int[] sourceLoc = new int[2];
        int[] referenceLoc = new int[2];

        sourceView.getLocationOnScreen(sourceLoc);
        referenceView.getLocationOnScreen(referenceLoc);

        return new float[] {
                viewRelativeX + sourceLoc[0] - referenceLoc[0],
                viewRelativeY + sourceLoc[1] - referenceLoc[1]
        };
    }

    private float[] getStreamViewRelativeNormalizedXY(View view, MotionEvent event, int pointerIndex) {
        float normalizedX = event.getX(pointerIndex);
        float normalizedY = event.getY(pointerIndex);
        //开启自定义修改触控灵敏度 并且 数值不为100
        if(prefConfig.enableTouchSensitivity&&(prefConfig.touchSensitivityX !=100||prefConfig.touchSensitivityY!=100)){
            float[] normalized=getStreamViewRelativeSensitivityXY(event,normalizedX,normalizedY,pointerIndex);
            normalizedX=normalized[0];
            normalizedY=normalized[1];
        }
        float[] streamRelative = getCoordinatesRelativeToStreamContainer(view, normalizedX, normalizedY);
        normalizedX = streamRelative[0];
        normalizedY = streamRelative[1];

        normalizedX = Math.max(normalizedX, 0.0f);
        normalizedY = Math.max(normalizedY, 0.0f);

        normalizedX = Math.min(normalizedX, getInputReferenceWidth());
        normalizedY = Math.min(normalizedY, getInputReferenceHeight());

        normalizedX /= getInputReferenceWidth();
        normalizedY /= getInputReferenceHeight();

        return new float[] { normalizedX, normalizedY };
    }

    private float[] getNormalizedCoordinates(View streamView, float rawX, float rawY) {
        float scaleX = streamView.getScaleX();
        float scaleY = streamView.getScaleY();

        float normalizedX = (rawX - streamView.getX()) / scaleX;
        float normalizedY = (rawY - streamView.getY()) / scaleY;

        return new float[] { normalizedX, normalizedY };
    }

    private static float normalizeValueInRange(float value, InputDevice.MotionRange range) {
        return (value - range.getMin()) / range.getRange();
    }

    private static float getPressureOrDistance(MotionEvent event, int pointerIndex) {
        InputDevice dev = event.getDevice();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_HOVER_ENTER:
            case MotionEvent.ACTION_HOVER_MOVE:
            case MotionEvent.ACTION_HOVER_EXIT:
                // Hover events report distance
                if (dev != null) {
                    InputDevice.MotionRange distanceRange = dev.getMotionRange(MotionEvent.AXIS_DISTANCE, event.getSource());
                    if (distanceRange != null) {
                        return normalizeValueInRange(event.getAxisValue(MotionEvent.AXIS_DISTANCE, pointerIndex), distanceRange);
                    }
                }
                return 0.0f;

            default:
                // Other events report pressure
                return event.getPressure(pointerIndex);
        }
    }

    private static short getRotationDegrees(MotionEvent event, int pointerIndex) {
        InputDevice dev = event.getDevice();
        if (dev != null) {
            if (dev.getMotionRange(MotionEvent.AXIS_ORIENTATION, event.getSource()) != null) {
                short rotationDegrees = (short) Math.toDegrees(event.getOrientation(pointerIndex));
                if (rotationDegrees < 0) {
                    rotationDegrees += 360;
                }
                return rotationDegrees;
            }
        }
        return MoonBridge.LI_ROT_UNKNOWN;
    }

    private static float[] polarToCartesian(float r, float theta) {
        return new float[] { (float)(r * Math.cos(theta)), (float)(r * Math.sin(theta)) };
    }

    private static float cartesianToR(float[] point) {
        return (float)Math.sqrt(Math.pow(point[0], 2) + Math.pow(point[1], 2));
    }

    private float[] getStreamViewNormalizedContactArea(MotionEvent event, int pointerIndex) {
        float orientation;

        // If the orientation is unknown, we'll just assume it's at a 45 degree angle and scale it by
        // X and Y scaling factors evenly.
        if (event.getDevice() == null || event.getDevice().getMotionRange(MotionEvent.AXIS_ORIENTATION, event.getSource()) == null) {
            orientation = (float)(Math.PI / 4);
        }
        else {
            orientation = event.getOrientation(pointerIndex);
        }

        float contactAreaMajor, contactAreaMinor;
        switch (event.getActionMasked()) {
            // Hover events report the tool size
            case MotionEvent.ACTION_HOVER_ENTER:
            case MotionEvent.ACTION_HOVER_MOVE:
            case MotionEvent.ACTION_HOVER_EXIT:
                contactAreaMajor = event.getToolMajor(pointerIndex);
                contactAreaMinor = event.getToolMinor(pointerIndex);
                break;

            // Other events report contact area
            default:
                contactAreaMajor = event.getTouchMajor(pointerIndex);
                contactAreaMinor = event.getTouchMinor(pointerIndex);
                break;
        }

        // The contact area major axis is parallel to the orientation, so we simply convert
        // polar to cartesian coordinates using the orientation as theta.
        float[] contactAreaMajorCartesian = polarToCartesian(contactAreaMajor, orientation);

        // The contact area minor axis is perpendicular to the contact area major axis (and thus
        // the orientation), so rotate the orientation angle by 90 degrees.
        float[] contactAreaMinorCartesian = polarToCartesian(contactAreaMinor, (float)(orientation + (Math.PI / 2)));

        // Normalize the contact area to the stream view size
        contactAreaMajorCartesian[0] = Math.min(Math.abs(contactAreaMajorCartesian[0]), getInputReferenceWidth()) / getInputReferenceWidth();
        contactAreaMinorCartesian[0] = Math.min(Math.abs(contactAreaMinorCartesian[0]), getInputReferenceWidth()) / getInputReferenceWidth();
        contactAreaMajorCartesian[1] = Math.min(Math.abs(contactAreaMajorCartesian[1]), getInputReferenceHeight()) / getInputReferenceHeight();
        contactAreaMinorCartesian[1] = Math.min(Math.abs(contactAreaMinorCartesian[1]), getInputReferenceHeight()) / getInputReferenceHeight();

        // Convert the normalized values back into polar coordinates
        return new float[] { cartesianToR(contactAreaMajorCartesian), cartesianToR(contactAreaMinorCartesian) };
    }

    private boolean sendPenEventForPointer(View view, MotionEvent event, byte eventType, byte toolType, int pointerIndex) {
        byte penButtons = 0;
        if ((event.getButtonState() & MotionEvent.BUTTON_STYLUS_PRIMARY) != 0) {
            penButtons |= MoonBridge.LI_PEN_BUTTON_PRIMARY;
        }
        if ((event.getButtonState() & MotionEvent.BUTTON_STYLUS_SECONDARY) != 0) {
            penButtons |= MoonBridge.LI_PEN_BUTTON_SECONDARY;
        }

        byte tiltDegrees = MoonBridge.LI_TILT_UNKNOWN;
        InputDevice dev = event.getDevice();
        if (dev != null) {
            if (dev.getMotionRange(MotionEvent.AXIS_TILT, event.getSource()) != null) {
                tiltDegrees = (byte)Math.toDegrees(event.getAxisValue(MotionEvent.AXIS_TILT, pointerIndex));
            }
        }

        float[] normalizedCoords = getStreamViewRelativeNormalizedXY(view, event, pointerIndex);
        float[] normalizedContactArea = getStreamViewNormalizedContactArea(event, pointerIndex);
        return conn.sendPenEvent(eventType, toolType, penButtons,
                normalizedCoords[0], normalizedCoords[1],
                getPressureOrDistance(event, pointerIndex),
                normalizedContactArea[0], normalizedContactArea[1],
                getRotationDegrees(event, pointerIndex), tiltDegrees) != MoonBridge.LI_ERR_UNSUPPORTED;
    }

    private static byte convertToolTypeToStylusToolType(MotionEvent event, int pointerIndex) {
        switch (event.getToolType(pointerIndex)) {
            case MotionEvent.TOOL_TYPE_ERASER:
                return MoonBridge.LI_TOOL_TYPE_ERASER;
            case MotionEvent.TOOL_TYPE_STYLUS:
                return MoonBridge.LI_TOOL_TYPE_PEN;
            default:
                return MoonBridge.LI_TOOL_TYPE_UNKNOWN;
        }
    }

    private boolean trySendPenEvent(View view, MotionEvent event) {
        byte eventType = getLiTouchTypeFromEvent(event);
        if (eventType < 0) {
            return false;
        }

        if (event.getActionMasked() == MotionEvent.ACTION_MOVE) {
            // Move events may impact all active pointers
            boolean handledStylusEvent = false;
            for (int i = 0; i < event.getPointerCount(); i++) {
                byte toolType = convertToolTypeToStylusToolType(event, i);
                if (toolType == MoonBridge.LI_TOOL_TYPE_UNKNOWN) {
                    // Not a stylus pointer, so skip it
                    continue;
                }
                else {
                    // This pointer is a stylus, so we'll report that we handled this event
                    handledStylusEvent = true;
                }

                if (!sendPenEventForPointer(view, event, eventType, toolType, i)) {
                    // Pen events aren't supported by the host
                    return false;
                }
            }
            return handledStylusEvent;
        }
        else if (event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
            // Cancel impacts all active pointers
            return conn.sendPenEvent(MoonBridge.LI_TOUCH_EVENT_CANCEL_ALL, MoonBridge.LI_TOOL_TYPE_UNKNOWN, (byte)0,
                    0, 0, 0, 0, 0,
                    MoonBridge.LI_ROT_UNKNOWN, MoonBridge.LI_TILT_UNKNOWN) != MoonBridge.LI_ERR_UNSUPPORTED;
        }
        else {
            // Up, Down, and Hover events are specific to the action index
            byte toolType = convertToolTypeToStylusToolType(event, event.getActionIndex());
            if (toolType == MoonBridge.LI_TOOL_TYPE_UNKNOWN) {
                // Not a stylus event
                return false;
            }
            return sendPenEventForPointer(view, event, eventType, toolType, event.getActionIndex());
        }
    }

    private boolean sendTouchEventForPointer(View view, MotionEvent event, byte eventType, int pointerIndex) {
        float[] normalizedCoords = getStreamViewRelativeNormalizedXY(view, event, pointerIndex);
        float[] normalizedContactArea = getStreamViewNormalizedContactArea(event, pointerIndex);
        return conn.sendTouchEvent(eventType, event.getPointerId(pointerIndex),
                normalizedCoords[0], normalizedCoords[1],
                getPressureOrDistance(event, pointerIndex),
                normalizedContactArea[0], normalizedContactArea[1],
                getRotationDegrees(event, pointerIndex)) != MoonBridge.LI_ERR_UNSUPPORTED;
    }

    private boolean trySendTouchEvent(View view, MotionEvent event) {
        byte eventType = getLiTouchTypeFromEvent(event);
        if (eventType < 0) {
            return false;
        }

        if (event.getActionMasked() == MotionEvent.ACTION_MOVE) {
            // Move events may impact all active pointers
            for (int i = 0; i < event.getPointerCount(); i++) {
                if (!sendTouchEventForPointer(view, event, eventType, i)) {
                    return false;
                }
            }
            return true;
        }
        else if (event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
            // Cancel impacts all active pointers
            return conn.sendTouchEvent(MoonBridge.LI_TOUCH_EVENT_CANCEL_ALL, 0,
                    0, 0, 0, 0, 0,
                    MoonBridge.LI_ROT_UNKNOWN) != MoonBridge.LI_ERR_UNSUPPORTED;
        }
        else {
            // Up, Down, and Hover events are specific to the action index
            return sendTouchEventForPointer(view, event, eventType, event.getActionIndex());
        }
    }

    // Returns true if the event was consumed
    // NB: View is only present if called from a view callback
    public boolean handleMotionEvent(View view, MotionEvent event) {
        // Pass through mouse/touch/joystick input if we're not grabbing
        if (!grabbedInput) {
            return false;
        }

        int deviceId = event.getDeviceId();
        if (prefConfig.ignoreSynthEvents && deviceId <= 0) {
            return false;
        }

        int eventSource = event.getSource();
        int deviceSources = event.getDevice() != null ? event.getDevice().getSources() : 0;
        if ((eventSource & InputDevice.SOURCE_CLASS_JOYSTICK) != 0) {
            if (controllerHandler.handleMotionEvent(event)) {
                return true;
            }
        }
        else if ((deviceSources & InputDevice.SOURCE_CLASS_JOYSTICK) != 0 && controllerHandler.tryHandleTouchpadEvent(event)) {
            return true;
        }
        else if ((eventSource & InputDevice.SOURCE_CLASS_POINTER) != 0 ||
                (eventSource & InputDevice.SOURCE_CLASS_POSITION) != 0 ||
                eventSource == InputDevice.SOURCE_MOUSE_RELATIVE)
        {
            boolean hasActionButton = Build.VERSION.SDK_INT < Build.VERSION_CODES.M || (event.getActionButton() != 0);
            // This case is for mice and non-finger touch devices
            if (
                    eventSource == InputDevice.SOURCE_MOUSE ||
                            ((eventSource & InputDevice.SOURCE_CLASS_POSITION) != 0 && hasActionButton) || // SOURCE_TOUCHPAD
                            (eventSource == InputDevice.SOURCE_MOUSE_RELATIVE ||
                                    (event.getPointerCount() >= 1 &&
                                            (event.getToolType(0) == MotionEvent.TOOL_TYPE_MOUSE ||
                                                    event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS ||
                                                    event.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER)) ||
                                    eventSource == 12290) // 12290 = Samsung DeX mode desktop mouse
            ) {
                int buttonState = event.getButtonState();
                int changedButtons = buttonState ^ lastButtonState;

                // Two finger click
                if ((eventSource & InputDevice.SOURCE_CLASS_POSITION) != 0 &&
                        event.getPointerCount() == 2 &&
                        (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && event.getActionButton() == MotionEvent.BUTTON_PRIMARY)) {
                    if (event.getActionMasked() == MotionEvent.ACTION_BUTTON_PRESS) {
                        buttonState |= MotionEvent.BUTTON_SECONDARY;
                    }
                    else if (event.getActionMasked() == MotionEvent.ACTION_BUTTON_RELEASE) {
                        buttonState &= ~MotionEvent.BUTTON_SECONDARY;
                    }
                    // We may not pressing the primary button down from a previous event,
                    // so be sure to clear that bit out the button state.
                    buttonState &= ~MotionEvent.BUTTON_PRIMARY;
                    buttonState |= (lastButtonState & MotionEvent.BUTTON_PRIMARY);

                    changedButtons = buttonState ^ lastButtonState;
                }

                // Ignore mouse input if we're not capturing from our input source
                if (!inputCaptureProvider.isCapturingActive()) {
                    // We return true here because otherwise the events may end up causing
                    // Android to synthesize d-pad events.
                    return true;
                }

                // Always update the position before sending any button events. If we're
                // dealing with a stylus without hover support, our position might be
                // significantly different than before.
                if (inputCaptureProvider.eventHasRelativeMouseAxes(event)) {
                    // Send the deltas straight from the motion event
                    short deltaX = (short)inputCaptureProvider.getRelativeAxisX(event);
                    short deltaY = (short)inputCaptureProvider.getRelativeAxisY(event);

                    if (deltaX != 0 || deltaY != 0) {
                        if (prefConfig.absoluteMouseMode) {
                            // NB: view may be null, but we can unconditionally use streamView because we don't need to adjust
                            // relative axis deltas for the position of the streamView within the parent's coordinate system.
                            sendAbsoluteMouseMoveAsPosition(deltaX, deltaY);
                        }
                        else {
                            conn.sendMouseMove(deltaX, deltaY);
                        }
                    }
                }
                else if ((eventSource & InputDevice.SOURCE_CLASS_POSITION) != 0) {
                    // If this input device is not associated with the view itself (like a trackpad),
                    // we'll convert the device-specific coordinates to use to send the cursor position.
                    // This really isn't ideal but it's probably better than nothing.
                    //
                    // Trackpad on newer versions of Android (Oreo and later) should be caught by the
                    // relative axes case above. If we get here, we're on an older version that doesn't
                    // support pointer capture.
                    InputDevice device = event.getDevice();
                    if (device != null) {
                        InputDevice.MotionRange xRange = device.getMotionRange(MotionEvent.AXIS_X, eventSource);
                        InputDevice.MotionRange yRange = device.getMotionRange(MotionEvent.AXIS_Y, eventSource);

                        // All touchpads coordinate planes should start at (0, 0)
                        if (xRange != null && yRange != null && xRange.getMin() == 0 && yRange.getMin() == 0) {
                            int xMax = (int)xRange.getMax();
                            int yMax = (int)yRange.getMax();

                            // Touchpads must be smaller than (65535, 65535)
                            if (xMax <= Short.MAX_VALUE && yMax <= Short.MAX_VALUE) {
                                int rawX = (int)event.getX();
                                int rawY = (int)event.getY();
                                int sendX = rawX;
                                int sendY = rawY;
                                int refW = xMax;
                                int refH = yMax;

                                if (prefConfig.absoluteMouseHostOffsetEnable &&
                                        prefConfig.absoluteMouseHostReferenceWidth > 0 &&
                                        prefConfig.absoluteMouseHostReferenceHeight > 0) {
                                    sendX = rawX + prefConfig.absoluteMouseHostOffsetX;
                                    sendY = rawY + prefConfig.absoluteMouseHostOffsetY;
                                    refW = prefConfig.absoluteMouseHostReferenceWidth;
                                    refH = prefConfig.absoluteMouseHostReferenceHeight;
                                }

                                sendX = Math.min(Math.max(sendX, 0), refW);
                                sendY = Math.min(Math.max(sendY, 0), refH);

                                conn.sendMousePosition((short)sendX, (short)sendY,
                                        (short)refW, (short)refH);
                            }
                        }
                    }
                }
                else if (view != null && trySendPenEvent(view, event)) {
                    // If our host supports pen events, send it directly
                    return true;
                }
                else if (view != null) {
                    if (event.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER) {
                        // Handle trackpad two finger swipes when pointer is not captured by synthesizing a trackpad movement
                        // Android emulates trackpad  two finger swipes as one finger swipe on the screen
                        int eventAction = event.getActionMasked();
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && event.getClassification() == MotionEvent.CLASSIFICATION_TWO_FINGER_SWIPE) {
                            if (!pointerSwiping) {
                                pointerSwiping = true;
                                handleTouchInput(view, event, trackpadContextMap, false, prefConfig.trackpadSwapAxis, MotionEvent.ACTION_POINTER_DOWN, 1, 2);
                            }
                            return handleTouchInput(view, event, trackpadContextMap, false, prefConfig.trackpadSwapAxis, MotionEvent.ACTION_MOVE, 1, 2);
                        } else if (pointerSwiping && eventAction == MotionEvent.ACTION_UP) {
                            pointerSwiping = false;
                            synthClickPending = false;
                            handleTouchInput(view, event, trackpadContextMap, false, prefConfig.trackpadSwapAxis, MotionEvent.ACTION_POINTER_UP, 1, 2);
                            return true;
                        }

                        // Press & Hold / Double-Tap & Hold for Selection or Drag & Drop
                        double positionDelta = Math.sqrt(
                                Math.pow(event.getX() - lastTouchDownX, 2) +
                                        Math.pow(event.getY() - lastTouchDownY, 2)
                        );

                        if (synthClickPending &&
                                event.getEventTime() - synthTouchDownTime >= prefConfig.trackpadDragDropThreshold) {
                            if (positionDelta > 50) {
                                pendingDrag = false;
                            } else if (pendingDrag) {
                                pendingDrag = false;
                                isDragging = true;
                                if (prefConfig.trackpadDragDropVibration) {
                                    Vibrator vibrator = ((Vibrator) getSystemService(Context.VIBRATOR_SERVICE));
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                        vibrator.vibrate(VibrationEffect.createOneShot(20, 127));
                                    } else {
                                        vibrator.vibrate(20);
                                    }
                                }
                                conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_LEFT);
                                return true;
                            }
                        }

                        switch (eventAction) {
                            case MotionEvent.ACTION_HOVER_MOVE:
                            case MotionEvent.ACTION_MOVE:
                                updateMousePosition(view, event);
                                return true;
                            case MotionEvent.ACTION_HOVER_EXIT:
                            case MotionEvent.ACTION_DOWN:
                                pendingDrag = true;
                                synthClickPending = true;
                                lastTouchDownX = event.getX();
                                lastTouchDownY = event.getY();
                                synthTouchDownTime = event.getEventTime();
                                return true;
                            case MotionEvent.ACTION_HOVER_ENTER:
                            case MotionEvent.ACTION_UP:
                                if (synthClickPending) {
                                    long timeDiff = event.getEventTime() - synthTouchDownTime;

                                    if (eventSource == 12290) {
                                        // Special handle for DeX
                                        // DeX reports button secondary when tapping with two fingers
                                        // So there's no need to distinguish left/right click by time difference
                                        if (timeDiff < 120) {
                                            conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_LEFT);
                                            conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_LEFT);
                                        }
                                    } else {
                                        if (timeDiff < 20) {
                                            conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_LEFT);
                                            conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_LEFT);
                                        } else if (timeDiff < 120) {
                                            conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_RIGHT);
                                            conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_RIGHT);
                                        }
                                    }
                                    if (isDragging) {
                                        isDragging = false;
                                        conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_LEFT);
                                    }
                                    pendingDrag = false;
                                    synthClickPending = false;
                                }
                                return true;
                            case MotionEvent.ACTION_BUTTON_PRESS:
                            case MotionEvent.ACTION_BUTTON_RELEASE:
                                synthClickPending = false;
                            default:
                                break;
                        }
                    } else {
                        updateMousePosition(view, event);
                    }
                }

                if (event.getActionMasked() == MotionEvent.ACTION_SCROLL) {
                    // Send the vertical scroll packet
                    conn.sendMouseHighResScroll((short)(event.getAxisValue(MotionEvent.AXIS_VSCROLL) * 120));
                    conn.sendMouseHighResHScroll((short)(event.getAxisValue(MotionEvent.AXIS_HSCROLL) * 120));
                }

                if ((changedButtons & MotionEvent.BUTTON_PRIMARY) != 0) {
                    if ((buttonState & MotionEvent.BUTTON_PRIMARY) != 0) {
                        conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_LEFT);
                    }
                    else {
                        conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_LEFT);
                    }
                }

                // Mouse secondary or stylus primary is right click (stylus down is left click)
                if ((changedButtons & (MotionEvent.BUTTON_SECONDARY | MotionEvent.BUTTON_STYLUS_PRIMARY)) != 0) {
                    if ((buttonState & (MotionEvent.BUTTON_SECONDARY | MotionEvent.BUTTON_STYLUS_PRIMARY)) != 0) {
                        conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_RIGHT);
                    }
                    else {
                        conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_RIGHT);
                    }
                }

                // Mouse tertiary or stylus secondary is middle click
                if ((changedButtons & (MotionEvent.BUTTON_TERTIARY | MotionEvent.BUTTON_STYLUS_SECONDARY)) != 0) {
                    if ((buttonState & (MotionEvent.BUTTON_TERTIARY | MotionEvent.BUTTON_STYLUS_SECONDARY)) != 0) {
                        conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_MIDDLE);
                    }
                    else {
                        conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_MIDDLE);
                    }
                }

                if (prefConfig.mouseNavButtons) {
                    if ((changedButtons & MotionEvent.BUTTON_BACK) != 0) {
                        if ((buttonState & MotionEvent.BUTTON_BACK) != 0) {
                            conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_X1);
                        }
                        else {
                            conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_X1);
                        }
                    }

                    if ((changedButtons & MotionEvent.BUTTON_FORWARD) != 0) {
                        if ((buttonState & MotionEvent.BUTTON_FORWARD) != 0) {
                            conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_X2);
                        }
                        else {
                            conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_X2);
                        }
                    }
                }

                // Handle stylus presses
                if (event.getPointerCount() == 1 && event.getActionIndex() == 0) {
                    if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                        if (event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS) {
                            lastAbsTouchDownTime = event.getEventTime();
                            lastAbsTouchDownX = event.getX(0);
                            lastAbsTouchDownY = event.getY(0);

                            // Stylus is left click
                            conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_LEFT);
                        } else if (event.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER) {
                            lastAbsTouchDownTime = event.getEventTime();
                            lastAbsTouchDownX = event.getX(0);
                            lastAbsTouchDownY = event.getY(0);

                            // Eraser is right click
                            conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_RIGHT);
                        }
                    }
                    else if (event.getActionMasked() == MotionEvent.ACTION_UP || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                        if (event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS) {
                            lastAbsTouchUpTime = event.getEventTime();
                            lastAbsTouchUpX = event.getX(0);
                            lastAbsTouchUpY = event.getY(0);

                            // Stylus is left click
                            conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_LEFT);
                        } else if (event.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER) {
                            lastAbsTouchUpTime = event.getEventTime();
                            lastAbsTouchUpX = event.getX(0);
                            lastAbsTouchUpY = event.getY(0);

                            // Eraser is right click
                            conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_RIGHT);
                        }
                    }
                }

                lastButtonState = buttonState;
            }
            // This case is for fingers
            else {
                if (eventSource == InputDevice.SOURCE_TOUCHPAD) {
                    return handleTouchInput(view, event, trackpadContextMap, false);
                } else {
                    if (virtualController != null &&
                            (virtualController.getControllerMode() == VirtualController.ControllerMode.MoveButtons ||
                                    virtualController.getControllerMode() == VirtualController.ControllerMode.ResizeButtons)) {
                        // Ignore presses when the virtual controller is being configured
                        return true;
                    }

                    if (isPanZoomMode) {
                        // panning the streamView
                        panZoomHandler.handleTouchEvent(event);
                        return true;
                    }

                    // If touch is disabled or not initialized, we'll try panning the streamView
                    if (touchContextMap[0] == null) {
                        return true;
                    }

                    if (prefConfig.enableMultiTouchGestures || !prefConfig.enableMultiTouchScreen) {
                        int pointerCount = event.getPointerCount();
                        if (pointerCount > 2) {
                            int eventAction = event.getActionMasked();
                            if (
                                    (
                                            eventAction == MotionEvent.ACTION_POINTER_DOWN
                                                    || eventAction == MotionEvent.ACTION_POINTER_UP
                                                    || eventAction == MotionEvent.ACTION_UP
                                    )
                                            && handleMultiTouchGesture(event, eventAction, pointerCount, view)
                            ) {
                                return true;
                            }
                        }
                    }

                    if (prefConfig.enableMultiTouchScreen && !prefConfig.touchscreenTrackpad && trySendTouchEvent(view, event)) {
                        // If this host supports touch events and absolute touch is enabled,
                        // send it directly as a touch event.
                        return true;
                    }

                    return handleTouchInput(view, event, touchContextMap, true);
                }
            }

            // Handled a known source
            return true;
        }

        // Unknown class
        return false;
    }

    private boolean handleTouchInput(View touchedView, MotionEvent event, TouchContext[] inputContextMap, boolean isTouchScreen) {
        // Actual invert logic is handled within the touch context
        return handleTouchInput(touchedView, event, inputContextMap, isTouchScreen, false, event.getActionMasked(), event.getActionIndex(), event.getPointerCount());
    }

    private boolean handleTouchInput(View touchedView, MotionEvent event, TouchContext[] inputContextMap, boolean isTouchScreen, boolean invertAxis, int eventAction, int actionIndex, int pointerCount) {
        TouchContext context = getTouchContext(actionIndex, inputContextMap);
        if (context == null) {
            return false;
        }

        if (isTouchScreen) {
            View referenceView = getInputReferenceView();
            for (TouchContext touchContext : inputContextMap) {
                if (touchContext instanceof AbsoluteTouchContext) {
                    ((AbsoluteTouchContext) touchContext).setTargetView(referenceView);
                }
            }
        }

        int actualActionIndex = event.getActionIndex();
        int actualPointerCount = event.getPointerCount();

        boolean shouldDuplicateMovement = actualPointerCount < pointerCount;

        if (eventAction == MotionEvent.ACTION_MOVE) {
            // ACTION_MOVE is special because it always has actionIndex == 0
            // We'll call the move handlers for all indexes manually

            // First process the historical events
            for (int i = 0; i < event.getHistorySize(); i++) {
                for (TouchContext aTouchContextMap : inputContextMap) {
                    if (aTouchContextMap.getActionIndex() < pointerCount)
                    {
                        int aActionIndex = shouldDuplicateMovement ? 0 : aTouchContextMap.getActionIndex();
                        int historicalX = (int)event.getHistoricalX(aActionIndex, i);
                        int historicalY = (int)event.getHistoricalY(aActionIndex, i);
                        if (isTouchScreen) {
                            float[] streamCoords = getCoordinatesRelativeToStreamContainer(touchedView, historicalX, historicalY);
                            historicalX = (int)streamCoords[0];
                            historicalY = (int)streamCoords[1];
                        }

                        // Invert axis again since synthetic events are not inverted
                        // Invert twice could correct the direction
                        // Blame Android for this problem
                        // some devices report inverted axis when trackpad pointer is captured
                        // but not when they're simulated as swipes on the screen
                        if (invertAxis) {
                            aTouchContextMap.touchMoveEvent(
                                    historicalY,
                                    historicalX,
                                    event.getHistoricalEventTime(i)
                            );
                        } else {
                            aTouchContextMap.touchMoveEvent(
                                    historicalX,
                                    historicalY,
                                    event.getHistoricalEventTime(i)
                            );
                        }
                    }
                }
            }

            // Now process the current values
            for (TouchContext aTouchContextMap : inputContextMap) {
                if (aTouchContextMap.getActionIndex() < pointerCount)
                {
                    int aActionIndex = shouldDuplicateMovement ? 0 : aTouchContextMap.getActionIndex();
                    int currentX = (int)event.getX(aActionIndex);
                    int currentY = (int)event.getY(aActionIndex);
                    if (isTouchScreen) {
                        float[] streamCoords = getCoordinatesRelativeToStreamContainer(touchedView, currentX, currentY);
                        currentX = (int)streamCoords[0];
                        currentY = (int)streamCoords[1];
                    }

                    // Invert axis again since synthetic events are not inverted
                    if (invertAxis) {
                        aTouchContextMap.touchMoveEvent(
                                currentY,
                                currentX,
                                event.getEventTime()
                        );
                    } else {
                        aTouchContextMap.touchMoveEvent(
                                currentX,
                                currentY,
                                event.getEventTime());
                    }
                }
            }

            return true;
        }

        int eventX = (int)event.getX(actualActionIndex);
        int eventY = (int)event.getY(actualActionIndex);

        // Handle view scaling
        if (isTouchScreen) {
            float[] streamCoords = getCoordinatesRelativeToStreamContainer(touchedView, eventX, eventY);
            eventX = (int)streamCoords[0];
            eventY = (int)streamCoords[1];
        }

        switch (eventAction)
        {
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_DOWN:
                for (TouchContext touchContext : inputContextMap) {
                    touchContext.setPointerCount(pointerCount);
                }
                context.touchDownEvent(eventX, eventY, event.getEventTime(), true);
                break;
            case MotionEvent.ACTION_POINTER_UP:
            case MotionEvent.ACTION_UP:
                if (prefConfig.touchscreenTrackpad) {
                    if (pointerCount == 1 &&
                            (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || (event.getFlags() & MotionEvent.FLAG_CANCELED) == 0)) {
                        // All fingers up
                        long currentEventTime = event.getEventTime();
                        if (currentEventTime - threeFingerDownTime < THREE_FINGER_TAP_THRESHOLD) {
                            // This is a 3 finger tap to bring up the keyboard
                            toggleKeyboard();
                            return true;
                        } else if (currentEventTime - fourFingerDownTime < FOUR_FINGER_TAP_THRESHOLD) {
                            // kiosk-gestures (2026-09-01): fallback trigger for the floating i3
                            // Pixel Menu, since the real Home-edge-swipe -> openPixelMenu() path
                            // is still unreliable (see ~/builds/android/kiosk-gestures/scope.md).
                            // Touch-mode toggle (formerly here) moved to the spread-corner tap,
                            // see AnchorDragGestureRecognizer.
                            openPixelMenu();
                            return true;
                        } else if (currentEventTime - fiveFingerDownTime < FIVE_FINGER_TAP_THRESHOLD) {
                            if(prefConfig.enableBackMenu) {
                                showGameMenu(null);
                            }
                            return true;
                        }
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && (event.getFlags() & MotionEvent.FLAG_CANCELED) != 0) {
                    context.cancelTouch();
                }
                else {
                    context.touchUpEvent(eventX, eventY, event.getEventTime());
                }

                for (TouchContext touchContext : inputContextMap) {
                    touchContext.setPointerCount(pointerCount - 1);
                }
                if (actionIndex == 0 && pointerCount > 1 && !context.isCancelled()) {
                    // The original secondary touch now becomes primary
                    int pointer1X = (int)event.getX(1);
                    int pointer1Y = (int)event.getY(1);
                    if (isTouchScreen) {
                        float[] streamCoords = getCoordinatesRelativeToStreamContainer(touchedView, pointer1X, pointer1Y);
                        pointer1X = (int)streamCoords[0];
                        pointer1Y = (int)streamCoords[1];
                    }
                    context.touchDownEvent(
                            pointer1X,
                            pointer1Y,
                            event.getEventTime(), false);
                }
                break;
            case MotionEvent.ACTION_CANCEL:
                for (TouchContext aTouchContext : inputContextMap) {
                    aTouchContext.cancelTouch();
                    aTouchContext.setPointerCount(0);
                }
                break;
            default:
                return false;
        }

        return true;
    }

    private boolean handleMultiTouchGesture(MotionEvent event, int eventAction, int pointerCount, View view) {

        if (eventAction == MotionEvent.ACTION_POINTER_DOWN) {
            if (pointerCount == 3) {
                threeFingerDownTime = event.getEventTime();
            } else if (pointerCount == 4) {
                threeFingerDownTime = 0;
                fourFingerDownTime = event.getEventTime();
            } else if (pointerCount == 5) {
                threeFingerDownTime = 0;
                fourFingerDownTime = 0;
                fiveFingerDownTime = event.getEventTime();
            }
        }

        switch (eventAction) {
            case MotionEvent.ACTION_POINTER_UP:
            case MotionEvent.ACTION_UP:
                long currentEventTime = event.getEventTime();
                if (pointerCount >= 5 && fiveFingerDownTime > 0 && currentEventTime - fiveFingerDownTime < FIVE_FINGER_TAP_THRESHOLD) {
                    if(prefConfig.enableBackMenu) {
                        showGameMenu(null);
                    }
                    fiveFingerDownTime = 0;
                    break;
                } else if (pointerCount == 4 && fourFingerDownTime > 0 && currentEventTime - fourFingerDownTime < FOUR_FINGER_TAP_THRESHOLD) {
                    openPixelMenu();
                    fourFingerDownTime = 0;
                    break;
                } else if (pointerCount == 3 && threeFingerDownTime > 0 && currentEventTime - threeFingerDownTime < THREE_FINGER_TAP_THRESHOLD) {
                    toggleKeyboard();
                    threeFingerDownTime = 0;
                    break;
                }
                threeFingerDownTime = 0;
                fourFingerDownTime = 0;
                fiveFingerDownTime = 0;

                cancelStaleTouchState(event, view);
                return false;
            default:
                return false;
        }

        cancelStaleTouchState(event, view);
        return true;
    }

    private void cancelStaleTouchState(MotionEvent event, View view) {
        MotionEvent cancelEvent = MotionEvent.obtain(event);
        cancelEvent.setAction(MotionEvent.ACTION_CANCEL);
        view.dispatchTouchEvent(cancelEvent);
        cancelEvent.recycle();
        for (TouchContext aTouchContext : touchContextMap) {
            aTouchContext.cancelTouch();
            aTouchContext.setPointerCount(0);
        }
    }

    @Override
    public boolean onGenericMotionEvent(MotionEvent event) {
        return handleMotionEvent(null, event) || super.onGenericMotionEvent(event);

    }

    private void updateMousePosition(View touchedView, MotionEvent event) {
        float[] streamCoords = getCoordinatesRelativeToStreamContainer(touchedView, event.getX(0), event.getY(0));
        float eventX = streamCoords[0];
        float eventY = streamCoords[1];

        if (event.getPointerCount() == 1 && event.getActionIndex() == 0 &&
                (event.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER ||
                        event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS))
        {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                case MotionEvent.ACTION_HOVER_ENTER:
                case MotionEvent.ACTION_HOVER_EXIT:
                case MotionEvent.ACTION_HOVER_MOVE:
                    if (event.getEventTime() - lastAbsTouchUpTime <= STYLUS_UP_DEAD_ZONE_DELAY &&
                            Math.sqrt(Math.pow(eventX - lastAbsTouchUpX, 2) + Math.pow(eventY - lastAbsTouchUpY, 2)) <= STYLUS_UP_DEAD_ZONE_RADIUS) {
                        // Enforce a small deadzone between touch up and hover or touch down to allow more precise double-clicking
                        return;
                    }
                    break;

                case MotionEvent.ACTION_MOVE:
                case MotionEvent.ACTION_UP:
                    if (event.getEventTime() - lastAbsTouchDownTime <= STYLUS_DOWN_DEAD_ZONE_DELAY &&
                            Math.sqrt(Math.pow(eventX - lastAbsTouchDownX, 2) + Math.pow(eventY - lastAbsTouchDownY, 2)) <= STYLUS_DOWN_DEAD_ZONE_RADIUS) {
                        // Enforce a small deadzone between touch down and move or touch up to allow more precise double-clicking
                        return;
                    }
                    break;
            }
        }

        // We may get values slightly outside our view region on ACTION_HOVER_ENTER and ACTION_HOVER_EXIT.
        // Normalize these to the view size. We can't just drop them because we won't always get an event
        // right at the boundary of the view, so dropping them would result in our cursor never really
        // reaching the sides of the screen.
        eventX = Math.min(Math.max(eventX, 0), getInputReferenceWidth());
        eventY = Math.min(Math.max(eventY, 0), getInputReferenceHeight());

        sendAbsoluteMousePosition(eventX, eventY);
    }

    @Override
    public boolean onGenericMotion(View view, MotionEvent event) {
        return handleMotionEvent(view, event);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouch(View view, MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_DOWN) {
            // Tell the OS not to buffer input events for us
            //
            // NB: This is still needed even when we call the newer requestUnbufferedDispatch()!
            view.requestUnbufferedDispatch(event);
        }

        // Anchor-drag pre-filter: hold one finger, drag a second to move/resize the
        // remote window (Super+drag on comrade). Consumes the gesture itself so it
        // isn't also forwarded to the stream as cursor/touch input.
        if (anchorDragRecognizer == null) {
            anchorDragRecognizer = new com.limelight.ui.AnchorDragGestureRecognizer(
                    this, view, getResources().getDisplayMetrics().density);
        }
        if (anchorDragRecognizer.onTouch(event)) {
            return true;
        }

        return handleMotionEvent(view, event);
    }

    // --- AnchorDragGestureRecognizer.Host: wired straight to this Activity's own
    // NvConnection (no daemon/overlay indirection). WINDOW_MOVE holds Super + relative
    // mouse move (i3 Mod+drag); LEFT/RIGHT_CLICK_DRAG hold the matching mouse button.
    private static final short VK_LWIN = 0x5B;

    @Override
    public void onAnchorDragStart(com.limelight.ui.AnchorDragGestureRecognizer.Action action) {
        if (conn == null) return;
        switch (action) {
            case WINDOW_MOVE:
                conn.sendKeyboardInput(VK_LWIN, com.limelight.nvstream.input.KeyboardPacket.KEY_DOWN, (byte) 0, (byte) 0);
                break;
            case LEFT_CLICK_DRAG:
                conn.sendMouseButtonDown(com.limelight.nvstream.input.MouseButtonPacket.BUTTON_LEFT);
                break;
            case RIGHT_CLICK_DRAG:
                conn.sendMouseButtonDown(com.limelight.nvstream.input.MouseButtonPacket.BUTTON_RIGHT);
                break;
        }
    }

    @Override
    public void onAnchorDragMove(com.limelight.ui.AnchorDragGestureRecognizer.Action action, float dx, float dy) {
        if (conn != null) conn.sendMouseMove((short) dx, (short) dy);
    }

    @Override
    public boolean isNativeTouchscreenModeActive() {
        return prefConfig.enableMultiTouchScreen && !prefConfig.touchscreenTrackpad;
    }

    // kiosk-gestures (2026-09-01): spread-corner tap (top-right + bottom-left) took over
    // the touch-mode toggle formerly on plain 4-finger tap, which now opens the Pixel
    // Menu instead -- see the 4-finger-tap call sites above.
    @Override
    public void onSpreadTap() {
        toggleTouchMode();
    }

    @Override
    public void onAnchorDragEnd(com.limelight.ui.AnchorDragGestureRecognizer.Action action) {
        if (conn == null) return;
        switch (action) {
            case WINDOW_MOVE:
                conn.sendKeyboardInput(VK_LWIN, com.limelight.nvstream.input.KeyboardPacket.KEY_UP, (byte) 0, (byte) 0);
                break;
            case LEFT_CLICK_DRAG:
                conn.sendMouseButtonUp(com.limelight.nvstream.input.MouseButtonPacket.BUTTON_LEFT);
                break;
            case RIGHT_CLICK_DRAG:
                conn.sendMouseButtonUp(com.limelight.nvstream.input.MouseButtonPacket.BUTTON_RIGHT);
                break;
        }
    }

    @Override
    public void stageStarting(final String stage) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (spinner != null) {
                    spinner.setMessage(getResources().getString(R.string.conn_starting) + " " + stage);
                }
            }
        });
    }

    @Override
    public void stageComplete(String stage) {
    }

    private void stopConnection() {
        if (connecting || connected) {
            connecting = connected = false;
            updatePipAutoEnter();

            controllerHandler.stop();

            // Update GameManager state to indicate we're no longer in game
            UiHelper.notifyStreamEnded(this);

            // Stop may take a few hundred ms to do some network I/O to tell
            // the server we're going away and clean up. Let it run in a separate
            // thread to keep things smooth for the UI. Inside moonlight-common,
            // we prevent another thread from starting a connection before and
            // during the process of stopping this one.
            new Thread() {
                public void run() {
                    conn.stop();
                    if (httpConn != null && quitOnStop) {
                        try {
                            sleep(1000);
                            httpConn.quitApp();
                            Game.this.runOnUiThread(() -> Toast.makeText(Game.this, Game.this.getResources().getString(R.string.applist_quit_success) + " " + appName, Toast.LENGTH_LONG).show());
                        } catch (Exception e) {
                            Game.this.runOnUiThread(() -> Toast.makeText(Game.this, e.getMessage(), Toast.LENGTH_LONG).show());
                        }
                    }
                }
            }.start();
        }
    }

    @Override
    public boolean stageFailed(final String stage, final int portFlags, final int errorCode) {
        // Perform a connection test if the failure could be due to a blocked port
        // This does network I/O, so don't do it on the main thread.
        final int portTestResult = MoonBridge.testClientConnectivity(ServerHelper.CONNECTION_TEST_SERVER, 443, portFlags);

        if (errorCode == 0 && portFlags != 0 && (portTestResult == MoonBridge.ML_TEST_RESULT_INCONCLUSIVE || portTestResult == 0)) {
            spinner.setMessage(getResources().getString(R.string.unlocking_or_starting));
            return true;
        }

        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (spinner != null) {
                    spinner.dismiss();
                    spinner = null;
                }

                if (!displayedFailureDialog) {
                    displayedFailureDialog = true;
                    LimeLog.severe(stage + " failed: " + errorCode);

                    // If video initialization failed and the surface is still valid, display extra information for the user
                    Surface currentSurface = streamContainer.getSurface();
                    if (stage.contains("video") && currentSurface != null && currentSurface.isValid()) {
                        Toast.makeText(Game.this, getResources().getText(R.string.video_decoder_init_failed), Toast.LENGTH_LONG).show();
                    }

                    String dialogText = getResources().getString(R.string.conn_error_msg) + " " + stage +" (error "+errorCode+")";

                    switch (errorCode) {
                        case 403: {
                            dialogText += "\n\n" + getResources().getString(R.string.error_msg_permission_denied) + " (" + getResources().getString(R.string.permission_launch_app) + ")";
                            break;
                        }
                        case -408: {
                            dialogText += "\n\n" + getResources().getString(R.string.error_msg_timeout);
                            break;
                        }
                        default: {
                            // do nothing
                        }
                    }

                    if (portFlags != 0) {
                        dialogText += "\n\n" + getResources().getString(R.string.check_ports_msg) + "\n" +
                                MoonBridge.stringifyPortFlags(portFlags, "\n");
                    }

                    if (portTestResult != MoonBridge.ML_TEST_RESULT_INCONCLUSIVE && portTestResult != 0)  {
                        dialogText += "\n\n" + getResources().getString(R.string.nettest_text_blocked);
                    }

                    Dialog.displayDialog(Game.this, getResources().getString(R.string.conn_error_title), dialogText, true);
                    finishSecondScreen();
                }
            }
        });

        return false;
    }

    private void finishSecondScreen() {
        // Otherwise screen stays connected but not working with no way of quitting it
        if (prefConfig.enableFullExDisplay) {
            Handler h = new Handler();
            h.postDelayed(new Runnable() {
                @Override
                public void run() {
                    finish();
                }
            }, 2000);
        }
    }

    @Override
    public void connectionTerminated(final int errorCode) {
        // Perform a connection test if the failure could be due to a blocked port
        // This does network I/O, so don't do it on the main thread.
        final int portFlags = MoonBridge.getPortFlagsFromTerminationErrorCode(errorCode);
        final int portTestResult = MoonBridge.testClientConnectivity(ServerHelper.CONNECTION_TEST_SERVER,443, portFlags);

        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                // Let the display go to sleep now
                getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

                // Stop processing controller input
                controllerHandler.stop();
                timerHandler.removeCallbacksAndMessages(null);

                // Ungrab input
                setInputGrabState(false);

                if (!displayedFailureDialog) {
                    displayedFailureDialog = true;
                    LimeLog.severe("Connection terminated: " + errorCode);
                    stopConnection();

                    // Display the error dialog if it was an unexpected termination.
                    // Otherwise, just finish the activity immediately.
                    if (errorCode != MoonBridge.ML_ERROR_GRACEFUL_TERMINATION) {
                        String message;

                        if (portTestResult != MoonBridge.ML_TEST_RESULT_INCONCLUSIVE && portTestResult != 0) {
                            // If we got a blocked result, that supersedes any other error message
                            message = getResources().getString(R.string.nettest_text_blocked);
                        }
                        else {
                            switch (errorCode) {
                                case MoonBridge.ML_ERROR_NO_VIDEO_TRAFFIC:
                                    message = getResources().getString(R.string.no_video_received_error);
                                    break;

                                case MoonBridge.ML_ERROR_NO_VIDEO_FRAME:
                                    message = getResources().getString(R.string.no_frame_received_error);
                                    break;

                                case MoonBridge.ML_ERROR_UNEXPECTED_EARLY_TERMINATION:
                                case MoonBridge.ML_ERROR_PROTECTED_CONTENT:
                                    message = getResources().getString(R.string.early_termination_error);
                                    break;

                                case MoonBridge.ML_ERROR_FRAME_CONVERSION:
                                    message = getResources().getString(R.string.frame_conversion_error);
                                    break;

                                default:
                                    String errorCodeString;
                                    // We'll assume large errors are hex values
                                    if (Math.abs(errorCode) > 1000) {
                                        errorCodeString = Integer.toHexString(errorCode);
                                    }
                                    else {
                                        errorCodeString = Integer.toString(errorCode);
                                    }
                                    message = getResources().getString(R.string.conn_terminated_msg) + "\n\n" +
                                            getResources().getString(R.string.error_code_prefix) + " " + errorCodeString;
                                    break;
                            }
                        }

                        if (portFlags != 0) {
                            message += "\n\n" + getResources().getString(R.string.check_ports_msg) + "\n" +
                                    MoonBridge.stringifyPortFlags(portFlags, "\n");
                        }

                        Dialog.displayDialog(Game.this, getResources().getString(R.string.conn_terminated_title),
                                message, true);
                    }
                    else {
                        finish();
                    }
                }
            }
        });
    }

    @Override
    public void connectionStatusUpdate(final int connectionStatus) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (prefConfig.disableWarnings) {
                    return;
                }

                if (connectionStatus == MoonBridge.CONN_STATUS_POOR) {
                    if (prefConfig.bitrate > 5000) {
                        notificationOverlayView.setText(getResources().getString(R.string.slow_connection_msg));
                    }
                    else {
                        notificationOverlayView.setText(getResources().getString(R.string.poor_connection_msg));
                    }

                    requestedNotificationOverlayVisibility = View.VISIBLE;
                }
                else if (connectionStatus == MoonBridge.CONN_STATUS_OKAY) {
                    requestedNotificationOverlayVisibility = View.GONE;
                }

                if (!isHidingOverlays) {
                    notificationOverlayView.setVisibility(requestedNotificationOverlayVisibility);
                }
            }
        });
    }

    @Override
    public void connectionStarted() {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (spinner != null) {
                    spinner.dismiss();
                    spinner = null;
                }

                connected = true;
                connecting = false;

                if (releaseOrientationLockOnConnect) {
                    releaseOrientationLockOnConnect = false;
                    releaseSystemOrientationLock();
                }
                updatePipAutoEnter();
                // 2026-11-14 (user: auto-PiP ~5 s after JOINING a Dell stream so the decoder has settled and
                // won't crash/stop -- only on connect, never on a fullscreen/stash/unfullscreen transition).
                String connUuid = Game.this.getIntent().getStringExtra(EXTRA_PC_UUID);
                boolean isDell = DELL_LANDSCAPE_UUID.equalsIgnoreCase(connUuid)
                        || DELL_PORTRAIT_UUID.equalsIgnoreCase(connUuid);
                final int DELL_PIP_SETTLE_MS = 5000;
                if (videoStart) {                         // "Video to phone": the Dell landscape stream, then PiP
                    videoStart = false;
                    pipOnConnect = false;
                    videoMode = true;
                    releaseOrientationLockOnConnect = false;
                    postStreamControls();
                    timerHandler.postDelayed(() -> {
                        minimizeKioskToPip();
                        forceSystemOrientation(false);         // the PiP keeps the landscape picture; the phone
                        releaseSystemOrientationLock();        // itself goes back to portrait / auto-rotate
                    }, DELL_PIP_SETTLE_MS);
                } else if (pipOnConnect) {                // "video to phone": straight into the docked PiP
                    pipOnConnect = false;
                    timerHandler.postDelayed(Game.this::minimizeKioskToPip, DELL_PIP_SETTLE_MS);
                } else if (isDell) {                      // plain join of a Dell stream: settle, then drop into PiP
                    timerHandler.postDelayed(Game.this::minimizeKioskToPip, DELL_PIP_SETTLE_MS);
                }

                // Hide the mouse cursor now after a short delay.
                // Doing it before dismissing the spinner seems to be undone
                // when the spinner gets displayed. On Android Q, even now
                // is too early to capture. We will delay a second to allow
                // the spinner to dismiss before capturing.
                timerHandler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        setInputGrabState(true);
                    }
                }, 500);

                // Keep the display on
                getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

                // Update GameManager state to indicate we're in game
                UiHelper.notifyStreamConnected(Game.this);

                // Sync local clipboard to host
                handleFocusChange(true);

                // Ensure overlay toggle button visibility is properly set
                setupOverlayToggleButton();

                hideSystemUi(1000);

                if (prefConfig.preventPacketLoss) {
                    timerHandler.postDelayed(backgroundPing, 1000);
                }
            }
        });

        if (prefConfig.usbDriver) {
            // Start the USB driver
            bindService(new Intent(this, UsbDriverService.class),
                    usbDriverServiceConnection, Service.BIND_AUTO_CREATE);
        }

        // Report this shortcut being used (off the main thread to prevent ANRs)
        ComputerDetails computer = new ComputerDetails();
        computer.name = pcName;
        computer.uuid = Game.this.getIntent().getStringExtra(EXTRA_PC_UUID);
        ShortcutHelper shortcutHelper = new ShortcutHelper(this);
        shortcutHelper.reportComputerShortcutUsed(computer);
        if (appName != null) {
            // This may be null if launched from the "Resume Session" PC context menu item
            shortcutHelper.reportGameLaunched(computer, app);
        }
    }

    @Override
    public void displayMessage(final String message) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                Toast.makeText(Game.this, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    @Override
    public void displayTransientMessage(final String message) {
        if (!prefConfig.disableWarnings) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    Toast.makeText(Game.this, message, Toast.LENGTH_LONG).show();
                }
            });
        }
    }

    @Override
    public void rumble(short controllerNumber, short lowFreqMotor, short highFreqMotor) {
        if (prefConfig.enableRumble) {
            LimeLog.info(String.format((Locale)null, "Rumble on gamepad %d: %04x %04x", controllerNumber, lowFreqMotor, highFreqMotor));
            controllerHandler.handleRumble(controllerNumber, lowFreqMotor, highFreqMotor);
        }
    }

    @Override
    public void rumbleTriggers(short controllerNumber, short leftTrigger, short rightTrigger) {
        LimeLog.info(String.format((Locale)null, "Rumble on gamepad triggers %d: %04x %04x", controllerNumber, leftTrigger, rightTrigger));

        controllerHandler.handleRumbleTriggers(controllerNumber, leftTrigger, rightTrigger);
    }

    @Override
    public void setHdrMode(boolean enabled, byte[] hdrMetadata) {
        LimeLog.info("Display HDR mode: " + (enabled ? "enabled" : "disabled"));
        decoderRenderer.setHdrMode(enabled, hdrMetadata);
    }

    @Override
    public void setMotionEventState(short controllerNumber, byte motionType, short reportRateHz) {
        controllerHandler.handleSetMotionEventState(controllerNumber, motionType, reportRateHz);
    }

    @Override
    public void setControllerLED(short controllerNumber, byte r, byte g, byte b) {
        controllerHandler.handleSetControllerLED(controllerNumber, r, g, b);
    }

    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
        if (!surfaceCreated) {
            throw new IllegalStateException("Surface changed before creation!");
        }

        LimeLog.info("surfaceChanged-->"+width+" x "+height + "----"+displayWidth+" x "+displayHeight);

        panZoomHandler.handleSurfaceChange();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (!isInPictureInPictureMode()) {
                updatePipAutoEnter();
            }
        }
    }

    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        float desiredFrameRate;

        surfaceCreated = true;

        // Android will pick the lowest matching refresh rate for a given frame rate value, so we want
        // to report the true FPS value if refresh rate reduction is enabled. We also report the true
        // FPS value if there's no suitable matching refresh rate. In that case, Android could try to
        // select a lower refresh rate that avoids uneven pull-down (ex: 30 Hz for a 60 FPS stream on
        // a display that maxes out at 50 Hz).
        if (mayReduceRefreshRate() || desiredRefreshRate < prefConfig.fps) {
            desiredFrameRate = prefConfig.fps;
        }
        else {
            // Otherwise, we will pretend that our frame rate matches the refresh rate we picked in
            // prepareDisplayForRendering(). This will usually be the highest refresh rate that our
            // frame rate evenly divides into, which ensures the lowest possible display latency.
            desiredFrameRate = desiredRefreshRate;
        }

        // Tell the OS about our frame rate to allow it to adapt the display refresh rate appropriately
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // We want to change frame rate even if it's not seamless, since prepareDisplayForRendering()
            // will not set the display mode on S+ if it only differs by the refresh rate. It depends
            // on us to trigger the frame rate switch here.
            holder.getSurface().setFrameRate(desiredFrameRate,
                    Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE,
                    Surface.CHANGE_FRAME_RATE_ALWAYS);
        }
        else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            holder.getSurface().setFrameRate(desiredFrameRate,
                    Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE);
        }
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
        if (!surfaceCreated) {
            throw new IllegalStateException("Surface destroyed before creation!");
        }

        if (attemptedConnection) {
            // Let the decoder know immediately that the surface is gone
            decoderRenderer.prepareForStop();

            if (connected) {
                stopConnection();
            }
        }
    }

    @Override
    public void mouseMove(int deltaX, int deltaY) {
        conn.sendMouseMove((short) deltaX, (short) deltaY);
    }

    @Override
    public void mouseButtonEvent(int buttonId, boolean down) {
        byte buttonIndex;

        switch (buttonId)
        {
            case EvdevListener.BUTTON_LEFT:
                buttonIndex = MouseButtonPacket.BUTTON_LEFT;
                break;
            case EvdevListener.BUTTON_MIDDLE:
                buttonIndex = MouseButtonPacket.BUTTON_MIDDLE;
                break;
            case EvdevListener.BUTTON_RIGHT:
                buttonIndex = MouseButtonPacket.BUTTON_RIGHT;
                break;
            case EvdevListener.BUTTON_X1:
                buttonIndex = MouseButtonPacket.BUTTON_X1;
                break;
            case EvdevListener.BUTTON_X2:
                buttonIndex = MouseButtonPacket.BUTTON_X2;
                break;
            default:
                LimeLog.warning("Unhandled button: "+buttonId);
                return;
        }

        if (down) {
            conn.sendMouseButtonDown(buttonIndex);
        }
        else {
            conn.sendMouseButtonUp(buttonIndex);
        }
    }

    @Override
    public void mouseVScroll(byte amount) {
        conn.sendMouseScroll(amount);
    }

    @Override
    public void mouseHScroll(byte amount) {
        conn.sendMouseHScroll(amount);
    }

    @Override
    public void keyboardEvent(boolean buttonDown, short keyCode) {
        short keyMap = keyboardTranslator.translate(keyCode, 0, -1);
        if (keyMap != 0) {
            // handleSpecialKeys() takes the Android keycode
            if (handleSpecialKeys(keyCode, buttonDown)) {
                return;
            }

            if (buttonDown) {
                conn.sendKeyboardInput(keyMap, KeyboardPacket.KEY_DOWN, getModifierState(), (byte)0);
            }
            else {
                conn.sendKeyboardInput(keyMap, KeyboardPacket.KEY_UP, getModifierState(), (byte)0);
            }
        }
    }

    @Override
    public void onSystemUiVisibilityChange(int visibility) {
        // Don't do anything if we're not connected
        if (!connected) {
            return;
        }

        // This flag is set for all devices
        if ((visibility & View.SYSTEM_UI_FLAG_FULLSCREEN) == 0) {
            hideSystemUi(2000);
        }
        else if ((visibility & View.SYSTEM_UI_FLAG_HIDE_NAVIGATION) == 0) {
            hideSystemUi(2000);
        }
    }

    @Override
    public void onPerfUpdate(final String text) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if(prefConfig.enablePerfOverlayLite){
                    performanceOverlayLite.setText(text);
                }else{
                    performanceOverlayBig.setText(text);
                }
            }
        });
    }

    @Override
    public void onUsbPermissionPromptStarting() {
        // Disable PiP auto-enter while the USB permission prompt is on-screen. This prevents
        // us from entering PiP while the user is interacting with the OS permission dialog.
        suppressPipRefCount++;
        updatePipAutoEnter();
    }

    @Override
    public void onUsbPermissionPromptCompleted() {
        suppressPipRefCount--;
        updatePipAutoEnter();
    }

    @Override
    public boolean onKey(View view, int keyCode, KeyEvent keyEvent) {
        switch (keyEvent.getAction()) {
            case KeyEvent.ACTION_DOWN:
                return handleKeyDown(keyEvent);
            case KeyEvent.ACTION_UP:
                return handleKeyUp(keyEvent);
            case KeyEvent.ACTION_MULTIPLE:
                return handleKeyMultiple(keyEvent);
            default:
                return false;
        }
    }

    @Override
    public void onBackPressed() {
        // kiosk-gestures (2026-09-01): rewired from showGameMenu() (still reachable via
        // 5-finger tap) to workspace-switching. Legacy dispatch (enableOnBackInvokedCallback=
        // false, see manifest) means this fires identically for the left/right edge-swipe
        // and the hardware/controller back button, with no left-vs-right info -- one action
        // either way (next_on_output), not a real prev/next pair. See scope.md.
        if(prefConfig.enableBackMenu){
            switchWorkspace();
            return;
        }
        super.onBackPressed();
    }

    public void sendExecServerCmd(int cmdId) {
        conn.sendExecServerCmd(cmdId);
    }

    public ArrayList<String> getServerCmds() {
        return serverCommands;
    }

    public boolean isZoomModeEnabled() {
        return isPanZoomMode;
    }
    public void toggleZoomMode() {
        this.isPanZoomMode = !this.isPanZoomMode;
        if (this.isPanZoomMode) {
            Toast.makeText(this, getString(R.string.pan_zoom_mode_enabled), Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(this, getString(R.string.pan_zoom_mode_disabled), Toast.LENGTH_SHORT).show();
        }
        updateZoomButtonAppearance();

        if (ExternalDisplayControlActivity.instance != null) {
            ExternalDisplayControlActivity.instance.toggleZoomMode(false);
        }
    }

    /**
     * Rotate the stream. This used to just flip the Activity's own
     * setRequestedOrientation() mid-stream, which never worked properly --
     * it reshapes the window but doesn't renegotiate stream resolution with
     * the host, and a prior attempt at live physical-rotation-follow (client
     * + host VKMS reacting together while connected) was tried and reverted
     * 2026-08-21 for being "all over the place" live.
     *
     * Instead: disconnect cleanly, flip the host's VKMS layout via the
     * matching Apollo server_cmd (Diana: pixel-hi <-> pixel-hi-landscape,
     * see display-vkms-appliance.sh), force the device into the target
     * orientation, then reconnect fresh -- Game.onCreate() reads the
     * device's *current* orientation once at connect time
     * (setPreferredOrientationForActivity()), so the new stream negotiates
     * the right resolution from the start instead of resizing mid-stream.
     * The forced system rotation lock is released once the new stream's
     * connectionStarted() fires. Safe now that the host-side VKMS geometry
     * (2026-08-27) uses a fixed anchor that never overlaps regardless of
     * which orientation MOBILE is in -- see display-vkms-appliance.sh.
     */
    public void rotateScreen() {
        final boolean toLandscape = currentOrientation != Configuration.ORIENTATION_LANDSCAPE;
        rotateTo(toLandscape, toLandscape ? "Pixel: Pixel Hi Landscape" : "Pixel: Pixel Hi", false, videoMode && toLandscape);
    }

    /** "Video to phone" (2026-11-14, scope.md; user: "a shortcut that does the whole dance"): comrade's
     * stream-video-landscape (server_cmd) turns this output landscape and moves the playing video onto it fullscreen,
     * then the stream reconnects landscape and drops into the docked PiP. Second press = everything back, portrait. */
    private boolean sendServerCmdByName(String name) {
        int i = serverCommands == null ? -1 : serverCommands.indexOf(name);
        if (i < 0) { LimeLog.warning("server cmd \"" + name + "\" not found in serverCommands"); return false; }
        sendExecServerCmd(i);
        return true;
    }

    /** VideoToPhoneActivity: toggle on the running stream (if any). */
    static boolean toggleVideoOnRunningStream() {
        final Game g = instance;
        if (g == null || !g.connected) return false;
        g.runOnUiThread(g::toggleVideoToPhone);
        return true;
    }

    // "Video to phone" v2 (2026-11-14, user: "do video mode and have it attach to the landscape dell"): the phone joins
    // the Apollo Dell Landscape stream (Apollo serves several viewers at once; the Dells keep theirs), comrade puts the
    // playing video fullscreen on that head (relay script video-to-dell, works without any stream), then PiP.
    static final String DELL_LANDSCAPE_UUID = "a59864fb-a1fa-4c1a-b45b-833b171afea0", DELL_LANDSCAPE_APP = "Desktop";
    static final String DELL_PORTRAIT_UUID = "1ef1f977-2c5f-40d7-ba7f-c23b906a96c5";

    void toggleVideoToPhone() {
        if (videoMode) {                                  // back: video out of fullscreen, rotation free, stream ends
            publishCybersynFifo("cybersyn/comrade/action", "script:video-to-dell off");
            videoMode = false;
            releaseSystemOrientationLock();
            disconnect();
        } else {
            startVideoMode(this);
        }
    }

    /** From anywhere (VideoToPhoneActivity, the stream-control button): no stream needed beforehand. */
    static void startVideoMode(android.content.Context ctx) {
        publishFifo("cybersyn/comrade/action", "script:video-to-dell on");
        try {
            android.provider.Settings.System.putInt(ctx.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0);
            android.provider.Settings.System.putInt(ctx.getContentResolver(), Settings.System.USER_ROTATION, Surface.ROTATION_90);
        } catch (SecurityException e) {
            LimeLog.warning("startVideoMode: WRITE_SETTINGS denied: " + e.getMessage());
        }
        Intent i = new Intent(ctx, ShortcutTrampoline.class)
                .putExtra(AppView.UUID_EXTRA, DELL_LANDSCAPE_UUID)
                .putExtra(EXTRA_APP_NAME, DELL_LANDSCAPE_APP)
                .putExtra(EXTRA_VIDEO_START, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Game running = instance;
        if (running != null) {                            // singleTask: replace the open stream via onDestroy
            pendingRelaunch = i;
            running.runOnUiThread(running::disconnect);
        } else {
            new Handler(Looper.getMainLooper()).postDelayed(() -> ctx.startActivity(i), 250);   // let the rotation land
        }
    }

    boolean isVideoMode() { return videoMode; }

    private void rotateTo(final boolean toLandscape, String targetCmdName, boolean pipAfter, boolean video) {
        if (serverCommands != null) {
            int cmdIndex = serverCommands.indexOf(targetCmdName);
            if (cmdIndex >= 0) {
                sendExecServerCmd(cmdIndex);
            } else {
                LimeLog.warning("rotateScreen: server cmd \"" + targetCmdName + "\" not found in serverCommands");
            }
        }

        if (toLandscape == (currentOrientation == Configuration.ORIENTATION_LANDSCAPE)) {
            // already in that orientation: the host side is enough, no reconnect
            videoMode = video;
            postStreamControls();
            if (pipAfter) timerHandler.postDelayed(this::minimizeKioskToPip, 1200);   // let the window move first
            return;
        }

        forceSystemOrientation(toLandscape);

        final Intent relaunch = new Intent(getIntent());
        relaunch.putExtra(EXTRA_RELEASE_ORIENTATION_LOCK, true);
        relaunch.putExtra(EXTRA_PIP_ON_CONNECT, pipAfter);
        relaunch.putExtra(EXTRA_VIDEO_MODE, video);

        // Give the display service a beat to actually apply the forced
        // rotation before the new Activity reads Configuration.orientation.
        pendingRelaunch = relaunch;                      // started from onDestroy (see pendingRelaunch)
        new Handler(Looper.getMainLooper()).postDelayed(this::disconnect, 250);
    }

    /** Force the physical device's own display rotation (not just this
     * Activity's window) to the target orientation, ahead of a reconnect
     * that needs to read it. Requires WRITE_SETTINGS; Diana runs as
     * android.uid.system (platform-signed) so this is auto-granted --
     * not yet confirmed live on-device, logs and no-ops on SecurityException
     * rather than crashing if that assumption is wrong. */
    private void forceSystemOrientation(boolean landscape) {
        try {
            Settings.System.putInt(getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0);
            Settings.System.putInt(getContentResolver(), Settings.System.USER_ROTATION,
                    landscape ? Surface.ROTATION_90 : Surface.ROTATION_0);
        } catch (SecurityException e) {
            LimeLog.warning("forceSystemOrientation: WRITE_SETTINGS denied: " + e.getMessage());
        }
    }

    /** Re-enable auto-rotate once the post-rotateScreen() reconnect has
     * actually connected -- called from connectionStarted() when
     * releaseOrientationLockOnConnect is set. */
    private void releaseSystemOrientationLock() {
        try {
            Settings.System.putInt(getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 1);
        } catch (SecurityException e) {
            LimeLog.warning("releaseSystemOrientationLock: WRITE_SETTINGS denied: " + e.getMessage());
        }
    }

    /**
     * Initializes and applies the appropriate mouse mode based on user preferences
     * and whether the app is running in secondary display mode (such as Samsung DeX).
     *
     * Behavior:
     * - If the app is in secondary display mode:
     *   - Applies the user's saved mouse mode if it's one of the supported modes:
     *     "Trackpad Natural", "Trackpad Gaming", or "Disabled".
     *   - Otherwise, defaults to applying the "Trackpad Natural" mode.
     *
     * - If the app is not in secondary display mode:
     *   - Applies the user's saved mouse mode as is.
     *
     * This ensures the correct input mode is applied depending on the environment,
     * improving compatibility with desktop-like multi-display modes.
     */
    private void initMouseMode() {
        String[] mouseModes = getResources().getStringArray(R.array.mouse_mode_names);

        String savedMouseModeIndexStr = ProfilesManager.getInstance()
                .getOverlayingSharedPreferences(this)
                .getString("mouse_mode_list", "0");

        int savedMouseModeIndex;
        try {
            savedMouseModeIndex = Integer.parseInt(savedMouseModeIndexStr);
        } catch (NumberFormatException e) {
            savedMouseModeIndex = 0;
        }

        String savedMouseModeString = (savedMouseModeIndex >= 0 && savedMouseModeIndex < mouseModes.length)
                ? mouseModes[savedMouseModeIndex]
                : null;

        String natural = getString(R.string.mouse_mode_track_pad_natural);
        String gaming = getString(R.string.mouse_mode_track_pad_gaming);
        String disabled = getString(R.string.mouse_mode_disabled);

        int naturalIndex = 2; //fallback natural mode for secondary screen
        for (int i = 0; i < mouseModes.length; i++) {
            if (mouseModes[i].equals(natural)) {
                naturalIndex = i;
                break;
            }
        }
        // We only want to temporary override the mouse mode to work with external, but not store it
        if (isOnExternalDisplay()) {
            if (savedMouseModeString != null &&
                    (savedMouseModeString.equals(natural) ||
                            savedMouseModeString.equals(gaming) ||
                            savedMouseModeString.equals(disabled))) {
                applyMouseMode(savedMouseModeIndex);
            } else {
                applyMouseMode(naturalIndex);
            }
        } else {
            applyMouseMode(savedMouseModeIndex);
        }
    }

    /**
     * Displays a dialog allowing the user to select a mouse input mode.
     *
     * Behavior:
     * - On regular displays, all available mouse modes are shown.
     * - On secondary displays (e.g. Samsung DeX), only a limited set of modes are allowed:
     *   "Trackpad Natural", "Trackpad Gaming", and "Disabled".
     * - An additional option to toggle the local mouse cursor is always included.
     *
     * When the user selects a mode:
     * - If it's the toggle option, the local mouse cursor mode is toggled.
     * - Otherwise, the selected mode is applied and saved to shared preferences.
     *
     * @param context The context to use to decide where to show the dialog.
     */
    public void selectMouseMode(Context context){
        String[] allModes = getResources().getStringArray(R.array.mouse_mode_names);

        Set<String> allowedLabels = new HashSet<>(Arrays.asList(
                getString(R.string.mouse_mode_track_pad_natural),
                getString(R.string.mouse_mode_track_pad_gaming),
                getString(R.string.mouse_mode_disabled)
        ));

        List<MouseModeOption> options = new ArrayList<>();

        for (int i = 0; i < allModes.length; i++) {
            String label = allModes[i];
            boolean isAllowed = !isOnExternalDisplay() || allowedLabels.contains(label);
            if (isAllowed) {
                options.add(new MouseModeOption(i, label));
            }
        }

        options.add(new MouseModeOption(-1, getString(R.string.toggle_local_mouse_cursor)));

        String[] labels = new String[options.size()];
        for (int i = 0; i < options.size(); i++) {
            labels[i] = options.get(i).label;
        }
        final MouseModeOption[] optionArray = options.toArray(new MouseModeOption[0]);

        new AlertDialog.Builder(context)
                .setTitle(getString(R.string.game_menu_select_mouse_mode))
                .setItems(labels, (dialog, which) -> {
                    dialog.dismiss();
                    MouseModeOption selected = optionArray[which];
                    if (selected.index == -1) {
                        toggleMouseLocalCursor();
                    } else {
                        applyMouseMode(selected.index);
                        if (prefConfig.rememberMouseMode) {
                            ProfilesManager.getInstance().getOverlayingSharedPreferences(this)
                                    .edit()
                                    .putString("mouse_mode_list", String.valueOf(selected.index))
                                    .apply();
                        }
                    }
                })
                .create()
                .show();
    }

    //本地鼠标光标切换
    private void toggleMouseLocalCursor(){
        if (!grabbedInput) {
            inputCaptureProvider.enableCapture();
            grabbedInput = true;
        }
        cursorVisible = !cursorVisible;
        if (cursorVisible) {
            inputCaptureProvider.showCursor();
        } else {
            inputCaptureProvider.hideCursor();
        }
    }

    /** 4-finger tap: toggle between multi-touch and trackpad (natural) mode, reusing
     * applyMouseMode()'s existing touchContextMap rebuild -- session-only, not persisted,
     * since this is a quick gesture toggle, not a settings change. */
    private void toggleTouchMode() {
        applyMouseMode(prefConfig.touchscreenTrackpad ? 0 : 2);
    }

    private void applyMouseMode(int mode) {
        switch (mode) {
            case 0: // Multi-touch
                prefConfig.enableMultiTouchScreen = true;
                prefConfig.touchscreenTrackpad = false;
                break;
            case 1: // Normal mouse
            case 5: // Normal mouse with swapped buttons
                prefConfig.enableMultiTouchScreen = false;
                prefConfig.touchscreenTrackpad = false;
                break;
            case 2: // Trackpad (natural)
            case 3: // Trackpad (gaming)
                prefConfig.enableMultiTouchScreen = false;
                prefConfig.touchscreenTrackpad = true;
                break;
            case 4: // Touch mouse disabled
                break;
            default:
                break;
        }

        //Initialize touch contexts
        for (int i = 0; i < touchContextMap.length; i++) {
            if (touchContextMap[i] != null) touchContextMap[i].cancelTouch();
            if (mode == 4) {
                // Touch mouse disabled
                touchContextMap[i] = null;
            } else if (!prefConfig.touchscreenTrackpad) {
                touchContextMap[i] = new AbsoluteTouchContext(
                        conn, i, getInputReferenceView(), mode == 5,
                        prefConfig.absoluteMouseHostOffsetEnable,
                        prefConfig.absoluteMouseHostOffsetX,
                        prefConfig.absoluteMouseHostOffsetY,
                        getAbsoluteMouseReferenceWidth(),
                        getAbsoluteMouseReferenceHeight()
                );
            } else if (mode == 3) {
                touchContextMap[i] = new RelativeTouchContext(conn, i, REFERENCE_HORIZ_RES, REFERENCE_VERT_RES, streamContainer, prefConfig);
            } else {
                touchContextMap[i] = new TrackpadContext(conn, i);
            }
        }

        // Always exit zoom mode if mouse mode has changed
        isPanZoomMode = false;
        updateZoomButtonAppearance();
    }

    public void toggleHUD() {
        prefConfig.enablePerfOverlay = !prefConfig.enablePerfOverlay;
        if (prefConfig.enablePerfOverlay) {
            performanceOverlayView.setVisibility(View.VISIBLE);
            if(prefConfig.enablePerfOverlayLite){
                performanceOverlayLite.setVisibility(View.VISIBLE);
            }else{
                performanceOverlayBig.setVisibility(View.VISIBLE);
            }
        } else {
            performanceOverlayView.setVisibility(View.GONE);
        }
    }

    //切换触控灵敏度开关
    public void switchTouchSensitivity(){
        prefConfig.enableTouchSensitivity = !prefConfig.enableTouchSensitivity;
    }

    // For profiles that already negotiate a shorter stream height for the keyboard --
    // stops publishing IME visibility, so the host never spawns its own i3 spacer too.
    public void toggleImeSpacerSuppression() {
        prefConfig.suppressImeSpacer = !prefConfig.suppressImeSpacer;
    }

    public boolean isImeSpacerSuppressed() {
        return prefConfig.suppressImeSpacer;
    }

    public void disconnect() {
        if (prefConfig.smartClipboardSync) {
            getClipboard(-1);
        }
        finish();
    }

    // kiosk-gestures (2026-08-30): originally repurposed disconnect() itself for this,
    // which broke rotateScreen() -- it also calls disconnect() internally, as the second
    // half of a relaunch-for-rotation dance (start a new Game activity, then disconnect()
    // the old one). Repurposing it made the OLD instance try to enter PiP instead of
    // finishing while the NEW instance was starting on top of it, which is what was
    // flashing the stream shut on every start. Separate method instead, wired only from
    // GameMenu's "Disconnect" option -- disconnect() itself is untouched/original again.
    public void minimizeKioskToPip() {
        disengageKiosk();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                enterPictureInPictureMode(getPictureInPictureParams(false));
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }

    public void quit() {
        Context context;
        if (isOnExternalDisplay() && ExternalDisplayControlActivity.instance != null) {
            context = ExternalDisplayControlActivity.instance;
        } else {
            context = this;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle(R.string.game_dialog_title_quit_confirm);
        builder.setMessage(R.string.game_dialog_message_quit_confirm);

        builder.setPositiveButton(getString(R.string.yes), (dialog, which) -> {
            quitOnStop = true;
            dialog.dismiss();
            finish();
        });

        builder.setNegativeButton(getString(R.string.no), (dialog, which) -> dialog.dismiss());

        AlertDialog dialog = builder.create();
        dialog.show();
    }

    @Override
    public void showGameMenu(GameInputDevice device) {
        if(isOnExternalDisplay()) {
            ExternalDisplayControlActivity.toggleGameMenu();
        } else {
            if (gameMenuCallbacks != null) {
                gameMenuCallbacks.showMenu(device);
            }
        }
    }

    public void hideGameMenu() {
        if (gameMenuCallbacks != null) {
            gameMenuCallbacks.hideMenu();
        }
    }

    private void updateFloatingButtonVisibility(boolean show) {
        floatingMenuButton.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    public void toggleFloatingButtonVisibility() {
        if (floatingMenuButton != null) {
            updateFloatingButtonVisibility(floatingMenuButton.getVisibility() == View.GONE);
        }
    }


    // 设置surfaceView的圆角 setSurfaceviewCorner(UiHelper.dpToPx(this,24));
    private void setSurfaceviewCorner(final float radius) {

        streamContainer.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                Rect rect = new Rect();
                view.getGlobalVisibleRect(rect);
                int leftMargin = 0;
                int topMargin = 0;
                Rect selfRect = new Rect(leftMargin, topMargin, rect.right - rect.left - leftMargin, rect.bottom - rect.top - topMargin);
                outline.setRoundRect(selfRect, radius);
            }
        });
        streamContainer.setClipToOutline(true);
    }

    @Override
    public boolean handleCommitText(CharSequence text) {
        if (!prefConfig.enableCommitText || conn == null) {
            return false;
        }
        String s = text.toString();
        // 2026-12-14: long commits (SpectreBoard clipboard entries, dictation) went
        // through the host's per-key typing, which dropped/scrambled characters and
        // turned line breaks into Enter. Put them on the host clipboard and paste.
        if (httpConn != null && (s.length() > PASTE_VIA_CLIPBOARD_MIN || s.indexOf('\n') >= 0)) {
            pasteViaHostClipboard(s);
            return true;
        }
        enqueueCommitText(s);
        return true;
    }

    private static final int PASTE_VIA_CLIPBOARD_MIN = 30;

    private void pasteViaHostClipboard(String s) {
        new Thread(() -> {
            boolean ok;
            try {
                ok = httpConn.sendClipboard(s);
            } catch (Exception e) {
                LimeLog.warning("pasteViaHostClipboard: " + e);
                ok = false;
            }
            final boolean pasted = ok;
            runOnUiThread(() -> {
                if (pasted) {
                    sendKeys(new short[]{KeyboardTranslator.VK_LCONTROL, KeyboardTranslator.VK_V});
                } else {
                    enqueueCommitText(s);
                }
            });
        }).start();
    }

    @Override
    public boolean handleDeleteSurroundingText(int beforeLength, int afterLength) {
        if (!prefConfig.enableCommitText || conn == null) {
            return false;
        }
        // Send backspace events for deleted preceding characters
        if (beforeLength > 0) {
            short backspaceCode = keyboardTranslator.translate(KeyEvent.KEYCODE_DEL, 0, -1);
            for (int i = 0; i < beforeLength; i++) {
                conn.sendKeyboardInput(backspaceCode, com.limelight.nvstream.input.KeyboardPacket.KEY_DOWN, (byte)0, (byte)0);
                conn.sendKeyboardInput(backspaceCode, com.limelight.nvstream.input.KeyboardPacket.KEY_UP, (byte)0, (byte)0);
            }
        }
        return true;
    }

    private void enqueueCommitText(String text) {
        if (text == null || text.isEmpty()) {
            return;
        }
        byte[] utf8 = text.getBytes(StandardCharsets.UTF_8);
        int offset = 0;
        while (offset < utf8.length) {
            int end = Math.min(offset + UTF8_CHUNK_SIZE, utf8.length);
            // Ensure we don't cut inside a multi-byte sequence
            while (end < utf8.length && (utf8[end] & 0xC0) == 0x80) {
                end--; // step back until we are at start of code point
            }
            String chunk = new String(utf8, offset, end - offset, StandardCharsets.UTF_8);
            commitTextQueue.add(chunk);
            offset = end;
        }
        // Kick off flushing if not already scheduled
        if (commitTextQueue.size() == 1) {
            commitTextHandler.post(flushCommitTextQueue);
        }
    }

    /** Helper ricorsivo per trovare la prima SurfaceView nel layout corrente */
    private SurfaceView findFirstSurfaceViewFrom(View v) {
        if (v instanceof SurfaceView) return (SurfaceView) v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                SurfaceView found = findFirstSurfaceViewFrom(g.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

}
