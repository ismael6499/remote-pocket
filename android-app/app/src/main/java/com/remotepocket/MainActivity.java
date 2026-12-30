package com.remotepocket;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.annotation.SuppressLint;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import android.content.pm.ActivityInfo;
import android.graphics.Color;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.reflect.TypeToken;
import com.remotepocket.model.Device;
import com.remotepocket.network.UdpDiscovery;
import com.remotepocket.network.UpdateManager;
import com.remotepocket.network.WebSocketManager;
import com.remotepocket.ui.DeviceManagerDialog;
import com.remotepocket.ui.FloatingScrollBarView;
import com.remotepocket.ui.FloatingShortcutsBarView;
import com.remotepocket.ui.H264PlayerView;
import com.remotepocket.ui.LogViewerDialog;
import com.remotepocket.ui.PcKeyboardDialog;
import com.remotepocket.ui.SystemSheet;
import com.remotepocket.ui.TextHistoryDialog;
import com.remotepocket.ui.TouchpadView;
import com.remotepocket.util.AppLogger;
import com.remotepocket.util.AppSettings;
import com.remotepocket.util.TextHistoryItem;
import com.remotepocket.util.TextHistoryManager;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

public class MainActivity extends AppCompatActivity {
    private static final String PREFS_NAME = "remote_pocket_prefs";
    private static final String KEY_SAVED_DEVICES = "saved_devices";
    private static final String KEY_LAST_DEVICE_HOST = "last_device_host";
    private static final String KEY_SCREEN_FPS = "screen_fps";

    private final List<Device> knownDevices = new ArrayList<>();
    private Device currentDevice;

    private final OkHttpClient httpClient = new OkHttpClient();

    private WebSocketManager webSocketManager;
    private UdpDiscovery udpDiscovery;
    private UpdateManager updateManager;

    private TextView txtDeviceName, txtDeviceStatus, txtTouchpadHint;
    private View viewStatusDot;
    private ImageView imgScreenPreview;
    private H264PlayerView h264PlayerView;
    private boolean isH264Active = false;
    private TouchpadView touchpadView;
    private FloatingScrollBarView floatingScrollBar;
    private FloatingShortcutsBarView floatingShortcutsBar;
    private LinearLayout layoutClipboardBanner;
    private TextView txtClipboardPreview;
    private TextView txtPerfHud;
    private long lastRttMs = 0L;
    private long lastServerStatsMs = 0L;
    private final java.util.concurrent.atomic.AtomicInteger localHudFrames = new java.util.concurrent.atomic.AtomicInteger();
    private final java.util.concurrent.atomic.AtomicInteger localHudDeltas = new java.util.concurrent.atomic.AtomicInteger();
    private final java.util.concurrent.atomic.AtomicInteger localHudFulls = new java.util.concurrent.atomic.AtomicInteger();
    private final java.util.concurrent.atomic.AtomicLong localHudBytes = new java.util.concurrent.atomic.AtomicLong();
    private final Runnable localHudTickRunnable = new Runnable() {
        @Override
        public void run() {
            if (!AppSettings.isShowPerfHud(MainActivity.this)) return;
            long now = android.os.SystemClock.uptimeMillis();
            int f = localHudFrames.getAndSet(0);
            int d = localHudDeltas.getAndSet(0);
            int full = localHudFulls.getAndSet(0);
            long b = localHudBytes.getAndSet(0L);
            if (txtPerfHud != null && (now - lastServerStatsMs) > 2200L) {
                int kbps = (int) Math.round((b * 8.0) / 1000.0);
                int h = (screenCanvasBmp != null && !screenCanvasBmp.isRecycled()) ? screenCanvasBmp.getHeight() : 0;
                txtPerfHud.setText(getString(R.string.perf_hud_local_format,
                        f, kbps, h, lastRttMs, d, full));
            }
            handler.postDelayed(this, 1000L);
        }
    };
    private final Runnable hudPingRunnable = new Runnable() {
        @Override
        public void run() {
            if (AppSettings.isShowPerfHud(MainActivity.this) && webSocketManager != null && webSocketManager.isConnected()) {
                webSocketManager.sendPing();
                handler.postDelayed(this, 2500L);
            }
        }
    };
    private String pendingPcClipboardText = "";
    private final Runnable hideClipboardBannerRunnable = () -> {
        if (layoutClipboardBanner != null) {
            layoutClipboardBanner.animate().alpha(0f).setDuration(220).withEndAction(() -> {
                layoutClipboardBanner.setVisibility(View.GONE);
                layoutClipboardBanner.setAlpha(1f);
            }).start();
        }
    };
    private Button btnDoubleClick, btnScrollUp, btnScrollDown;
    private Button tabTrackpad, tabScreen;
    private LinearLayout layoutTypingInput;
    private EditText editTypingText;
    private MaterialButton btnTextHistory, btnTypingBksp, btnSendTyping;
    private FloatingActionButton fabKeyboard;
    private final Handler keyRepeatHandler = new Handler(Looper.getMainLooper());

    private LinearLayout layoutScreenControls;
    private TextView btnToggleFollow, btnZoomLevel, btnFpsSelector, btnEnterFullscreen, btnMonitorSelector;
    private TextView btnMonitorMode;
    private TextView btnFullscreenMonitor, btnFullscreenMonitorMode;
    private View dividerMonitorMode;
    private LinearLayout layoutFullscreenTopBar;
    private ImageButton btnExitFullscreen;
    private LinearLayout headerLayout, layoutTabs, layoutMouseButtons;
    private FrameLayout containerMain;
    private boolean isFullscreen = false;
    private int currentFps = 30;
    private int monitorCount = 1;
    private int currentMonitorIndex = 0;
    private int lastSeparateMonitorIndex = 0;
    private int primaryMonitorIndex = 0;
    private boolean hasAppliedStartupMonitorMode = false;
    private final List<String> monitorNames = new ArrayList<>();
    private final List<Integer> monitorDisplayNumbers = new ArrayList<>();

    private View btnCollapseScreenControls, btnExpandScreenControls;
    private View btnCollapseFullscreenControls, btnExpandFullscreenControls;
    private boolean isScreenControlsCollapsed = false;
    private boolean isFullscreenControlsCollapsed = false;

    private final Runnable fadeFullscreenControlsRunnable = () -> {
        if (layoutFullscreenTopBar != null && isFullscreen && !isFullscreenControlsCollapsed) {
            layoutFullscreenTopBar.animate().alpha(0.20f).setDuration(400).start();
        }
    };

    private final Handler handler = new Handler(Looper.getMainLooper());
    private int devTapCount = 0;
    private long lastDevTapTime = 0;
    private boolean isAppInForeground = false;
    private final Runnable reconnectRunnable = new Runnable() {
        @Override
        public void run() {
            if (isAppInForeground && currentDevice != null && !webSocketManager.isConnected() && !webSocketManager.isConnecting()) {
                AppLogger.i("MainActivity", "Auto-reconnecting to " + currentDevice.getHost() + ":" + currentDevice.getPort());
                String savedPin = getSavedPinForDevice(currentDevice);
                webSocketManager.connect(currentDevice, savedPin, true);
            }
        }
    };

    private void resetFullscreenControlsFade() {
        handler.removeCallbacks(fadeFullscreenControlsRunnable);
        if (layoutFullscreenTopBar != null) {
            layoutFullscreenTopBar.animate().alpha(1.0f).setDuration(150).start();
        }
        if (isFullscreen && !isFullscreenControlsCollapsed) {
            handler.postDelayed(fadeFullscreenControlsRunnable, 3500);
        }
    }

    private final Runnable fadeFabKeyboardRunnable = () -> {
        if (fabKeyboard != null) {
            fabKeyboard.animate().alpha(0.20f).setDuration(400).start();
        }
    };

    private void resetFabKeyboardFade() {
        handler.removeCallbacks(fadeFabKeyboardRunnable);
        if (fabKeyboard != null) {
            fabKeyboard.animate().alpha(1.0f).setDuration(150).start();
            handler.postDelayed(fadeFabKeyboardRunnable, 3000);
        }
    }

    private final Runnable fadeExpandScreenControlsRunnable = () -> {
        if (btnExpandScreenControls != null && btnExpandScreenControls.getVisibility() == View.VISIBLE && !isFullscreen) {
            btnExpandScreenControls.animate().alpha(0.20f).setDuration(400).start();
        }
    };

    private void resetExpandScreenControlsFade() {
        handler.removeCallbacks(fadeExpandScreenControlsRunnable);
        if (btnExpandScreenControls != null) {
            btnExpandScreenControls.animate().alpha(1.0f).setDuration(150).start();
            if (btnExpandScreenControls.getVisibility() == View.VISIBLE && !isFullscreen) {
                handler.postDelayed(fadeExpandScreenControlsRunnable, 3000);
            }
        }
    }

    private void scheduleAutoReconnect() {
        if (!isAppInForeground || currentDevice == null) return;
        handler.removeCallbacks(reconnectRunnable);
        handler.postDelayed(reconnectRunnable, 1200);
    }

    private boolean isScreenMode = true;
    private DeviceManagerDialog deviceDialog;
    private TextHistoryDialog activeTextHistoryDialog;
    private OnBackPressedCallback backPressedCallback;
    private boolean wasImeVisible = false;
    private final Gson gson = new Gson();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        initViews();
        initManagers();
        lastSeparateMonitorIndex = AppSettings.getLastSeparateMonitorIndex(this);
        applyAppSettings(false);
        loadSavedDevices();
        setupListeners();

        boolean startInScreenMode = !AppSettings.VIEW_MODE_TRACKPAD.equals(AppSettings.getStartupViewMode(this));
        if (startInScreenMode && AppSettings.MONITOR_MODE_SPAN.equals(AppSettings.getDefaultMonitorMode(this))) {
            touchpadView.prepareForSpanMode(AppSettings.getSpanInitialZoom(this), AppSettings.isFollowCursorDefault(this));
        } else if (startInScreenMode) {
            touchpadView.prepareForSingleMode(AppSettings.getSingleInitialZoom(this), AppSettings.isFollowCursorDefault(this));
        }
        switchMode(startInScreenMode);

        if (startInScreenMode && AppSettings.isStartFullscreen(this) && containerMain != null) {
            containerMain.post(this::enterFullscreen);
        }

        // Handle Back button: dismiss keyboard/dialog/fullscreen before passing back to system
        backPressedCallback = new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (activePcKeyboardDialog != null && activePcKeyboardDialog.isShowing()) {
                    activePcKeyboardDialog.dismiss();
                } else if (layoutTypingInput != null && layoutTypingInput.getVisibility() == View.VISIBLE) {
                    hideNormalKeyboard();
                } else if (isFullscreen) {
                    exitFullscreen();
                } else {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                    setEnabled(true);
                }
            }
        };
        getOnBackPressedDispatcher().addCallback(this, backPressedCallback);

        View rootLayout = findViewById(R.id.rootLayout);
        if (rootLayout != null) {
            ViewCompat.setOnApplyWindowInsetsListener(rootLayout, (v, insets) -> {
                boolean imeVisible = insets.isVisible(WindowInsetsCompat.Type.ime());
                if (wasImeVisible && !imeVisible
                        && layoutTypingInput != null
                        && layoutTypingInput.getVisibility() == View.VISIBLE
                        && (activeTextHistoryDialog == null || !activeTextHistoryDialog.isShowing())) {
                    hideNormalKeyboard();
                }
                wasImeVisible = imeVisible;
                return insets;
            });
        }

        // Start initial auto-discovery on launch
        startUdpDiscovery();
    }

    private void initViews() {
        headerLayout = findViewById(R.id.headerLayout);
        layoutTabs = findViewById(R.id.layoutTabs);
        layoutMouseButtons = findViewById(R.id.layoutMouseButtons);
        containerMain = findViewById(R.id.containerMain);

        txtDeviceName = findViewById(R.id.txtDeviceName);
        txtDeviceStatus = findViewById(R.id.txtDeviceStatus);
        txtTouchpadHint = findViewById(R.id.txtTouchpadHint);
        viewStatusDot = findViewById(R.id.viewStatusDot);
        imgScreenPreview = findViewById(R.id.imgScreenPreview);
        h264PlayerView = findViewById(R.id.h264PlayerView);
        touchpadView = findViewById(R.id.touchpadView);
        floatingScrollBar = findViewById(R.id.floatingScrollBar);
        floatingShortcutsBar = findViewById(R.id.floatingShortcutsBar);
        layoutClipboardBanner = findViewById(R.id.layoutClipboardBanner);
        txtClipboardPreview = findViewById(R.id.txtClipboardPreview);
        txtPerfHud = findViewById(R.id.txtPerfHud);
        btnDoubleClick = findViewById(R.id.btnDoubleClick);
        btnScrollUp = findViewById(R.id.btnScrollUp);
        btnScrollDown = findViewById(R.id.btnScrollDown);
        tabTrackpad = findViewById(R.id.tabTrackpad);
        tabScreen = findViewById(R.id.tabScreen);
        layoutTypingInput = findViewById(R.id.layoutTypingInput);
        editTypingText = findViewById(R.id.editTypingText);
        btnTextHistory = findViewById(R.id.btnTextHistory);
        btnTypingBksp = findViewById(R.id.btnTypingBksp);
        btnSendTyping = findViewById(R.id.btnSendTyping);
        fabKeyboard = findViewById(R.id.fabKeyboard);

        layoutScreenControls = findViewById(R.id.layoutScreenControls);
        btnToggleFollow = findViewById(R.id.btnToggleFollow);
        btnZoomLevel = findViewById(R.id.btnZoomLevel);
        btnFpsSelector = findViewById(R.id.btnFpsSelector);
        btnEnterFullscreen = findViewById(R.id.btnEnterFullscreen);
        btnMonitorSelector = findViewById(R.id.btnMonitorSelector);
        btnMonitorMode = findViewById(R.id.btnMonitorMode);
        dividerMonitorMode = findViewById(R.id.dividerMonitorMode);
        btnExitFullscreen = findViewById(R.id.btnExitFullscreen);
        btnFullscreenMonitor = findViewById(R.id.btnFullscreenMonitor);
        btnFullscreenMonitorMode = findViewById(R.id.btnFullscreenMonitorMode);
        layoutFullscreenTopBar = findViewById(R.id.layoutFullscreenTopBar);
        btnCollapseScreenControls = findViewById(R.id.btnCollapseScreenControls);
        btnExpandScreenControls = findViewById(R.id.btnExpandScreenControls);
        btnCollapseFullscreenControls = findViewById(R.id.btnCollapseFullscreenControls);
        btnExpandFullscreenControls = findViewById(R.id.btnExpandFullscreenControls);
    }

    private final java.util.concurrent.ExecutorService frameDecoderExecutor = java.util.concurrent.Executors.newSingleThreadExecutor();
    private final java.util.concurrent.atomic.AtomicReference<byte[]> latestFrameRef = new java.util.concurrent.atomic.AtomicReference<>();
    private final java.util.concurrent.atomic.AtomicBoolean isDecodingFrame = new java.util.concurrent.atomic.AtomicBoolean(false);
    // Persistent canvas Bitmap for dirty-rect ('RPKD') compositing + pooled tile decoder
    private Bitmap screenCanvasBmp = null;
    private android.graphics.Canvas screenCanvas = null;
    private Bitmap tileDecodeBmp = null;
    private int lastBaseFrameW = 0;
    private int lastBaseFrameH = 0;
    private final Object canvasLock = new Object();
    private final BitmapFactory.Options boundsOptions = new BitmapFactory.Options();
    private final BitmapFactory.Options fullDecodeOptions = new BitmapFactory.Options();
    private final BitmapFactory.Options tileDecodeOptions = new BitmapFactory.Options();
    private final android.graphics.Rect roiSrcRect = new android.graphics.Rect();
    private final android.graphics.Rect roiDstRect = new android.graphics.Rect();
    private final android.graphics.Paint smoothDrawPaint = new android.graphics.Paint(
            android.graphics.Paint.FILTER_BITMAP_FLAG | android.graphics.Paint.ANTI_ALIAS_FLAG);

    private void drainAndDecodeFrames() {
        try {
            boundsOptions.inJustDecodeBounds = true;
            fullDecodeOptions.inMutable = true;
            fullDecodeOptions.inSampleSize = 1;
            fullDecodeOptions.inPreferredConfig = Bitmap.Config.ARGB_8888;
            tileDecodeOptions.inMutable = true;
            tileDecodeOptions.inSampleSize = 1;
            tileDecodeOptions.inPreferredConfig = Bitmap.Config.ARGB_8888;

            byte[] packet;
            while ((packet = latestFrameRef.getAndSet(null)) != null) {
                if (!isScreenMode) break;
                if (packet.length > 20 && packet[0] == 'R' && packet[1] == 'P' && packet[2] == 'K' && packet[3] == 'V') {
                    final int curX = (packet[4] & 0xFF) | ((packet[5] & 0xFF) << 8);
                    final int curY = (packet[6] & 0xFF) | ((packet[7] & 0xFF) << 8);
                    final int scrW = (packet[8] & 0xFF) | ((packet[9] & 0xFF) << 8);
                    final int scrH = (packet[10] & 0xFF) | ((packet[11] & 0xFF) << 8);
                    final int roiX = (packet[12] & 0xFF) | ((packet[13] & 0xFF) << 8);
                    final int roiY = (packet[14] & 0xFF) | ((packet[15] & 0xFF) << 8);
                    final int roiW = (packet[16] & 0xFF) | ((packet[17] & 0xFF) << 8);
                    final int roiH = (packet[18] & 0xFF) | ((packet[19] & 0xFF) << 8);
                    if (screenCanvasBmp == null || screenCanvasBmp.isRecycled() || screenCanvas == null || scrW <= 0 || scrH <= 0) {
                        continue;
                    }
                    boundsOptions.outWidth = 0;
                    boundsOptions.outHeight = 0;
                    BitmapFactory.decodeByteArray(packet, 20, packet.length - 20, boundsOptions);
                    boolean tileMatches = (tileDecodeBmp != null && !tileDecodeBmp.isRecycled()
                            && boundsOptions.outWidth == tileDecodeBmp.getWidth()
                            && boundsOptions.outHeight == tileDecodeBmp.getHeight());
                    tileDecodeOptions.inBitmap = tileMatches ? tileDecodeBmp : null;
                    Bitmap tile = null;
                    try {
                        tile = BitmapFactory.decodeByteArray(packet, 20, packet.length - 20, tileDecodeOptions);
                    } catch (IllegalArgumentException mismatch) {
                        tileDecodeOptions.inBitmap = null;
                        tile = BitmapFactory.decodeByteArray(packet, 20, packet.length - 20, tileDecodeOptions);
                    }
                    if (tile != null) {
                        tileDecodeBmp = tile;
                        final Bitmap finalTile = tile;
                        runOnUiThread(() -> {
                            synchronized (canvasLock) {
                                if (screenCanvas != null && screenCanvasBmp != null && !screenCanvasBmp.isRecycled() && !finalTile.isRecycled()) {
                                    // If base canvas is lower-res than native desktop, upscale it once so 1:1 ROI stays razor sharp!
                                    if (scrW * (long) scrH <= 4096L * 2160L
                                            && (screenCanvasBmp.getWidth() < scrW || screenCanvasBmp.getHeight() < scrH)) {
                                        Bitmap nativeCanvas = Bitmap.createBitmap(scrW, scrH, Bitmap.Config.ARGB_8888);
                                        android.graphics.Canvas nc = new android.graphics.Canvas(nativeCanvas);
                                        roiSrcRect.set(0, 0, screenCanvasBmp.getWidth(), screenCanvasBmp.getHeight());
                                        roiDstRect.set(0, 0, scrW, scrH);
                                        nc.drawBitmap(screenCanvasBmp, roiSrcRect, roiDstRect, smoothDrawPaint);
                                        screenCanvasBmp = nativeCanvas;
                                        screenCanvas = nc;
                                        if (imgScreenPreview != null) {
                                            imgScreenPreview.setImageBitmap(screenCanvasBmp);
                                        }
                                    }
                                    float sx = screenCanvasBmp.getWidth() / (float) scrW;
                                    float sy = screenCanvasBmp.getHeight() / (float) scrH;
                                    roiSrcRect.set(0, 0, finalTile.getWidth(), finalTile.getHeight());
                                    roiDstRect.set(
                                            Math.round(roiX * sx),
                                            Math.round(roiY * sy),
                                            Math.round((roiX + roiW) * sx),
                                            Math.round((roiY + roiH) * sy));
                                    screenCanvas.drawBitmap(finalTile, roiSrcRect, roiDstRect, smoothDrawPaint);
                                    if (imgScreenPreview != null) {
                                        imgScreenPreview.invalidate();
                                    }
                                }
                            }
                            if (touchpadView != null) {
                                touchpadView.updateServerCursorPosition(curX, curY, scrW, scrH);
                            }
                        });
                    }
                    continue;
                }

                if (packet.length > 20 && packet[0] == 'R' && packet[1] == 'P' && packet[2] == 'K' && packet[3] == 'D') {
                    final int curX = (packet[4] & 0xFF) | ((packet[5] & 0xFF) << 8);
                    final int curY = (packet[6] & 0xFF) | ((packet[7] & 0xFF) << 8);
                    final int scrW = (packet[8] & 0xFF) | ((packet[9] & 0xFF) << 8);
                    final int scrH = (packet[10] & 0xFF) | ((packet[11] & 0xFF) << 8);
                    final int dstX = (packet[12] & 0xFF) | ((packet[13] & 0xFF) << 8);
                    final int dstY = (packet[14] & 0xFF) | ((packet[15] & 0xFF) << 8);
                    final int dstW = (packet[16] & 0xFF) | ((packet[17] & 0xFF) << 8);
                    final int dstH = (packet[18] & 0xFF) | ((packet[19] & 0xFF) << 8);
                    if (screenCanvasBmp == null || screenCanvasBmp.isRecycled() || screenCanvas == null) {
                        continue; // Wait for next full keyframe
                    }
                    // Strictly check exact WxH before reusing inBitmap to prevent row-stride shear
                    boundsOptions.outWidth = 0;
                    boundsOptions.outHeight = 0;
                    BitmapFactory.decodeByteArray(packet, 20, packet.length - 20, boundsOptions);
                    boolean tileMatches = (tileDecodeBmp != null && !tileDecodeBmp.isRecycled()
                            && boundsOptions.outWidth == tileDecodeBmp.getWidth()
                            && boundsOptions.outHeight == tileDecodeBmp.getHeight());
                    tileDecodeOptions.inBitmap = tileMatches ? tileDecodeBmp : null;
                    Bitmap tile = null;
                    try {
                        tile = BitmapFactory.decodeByteArray(packet, 20, packet.length - 20, tileDecodeOptions);
                    } catch (IllegalArgumentException mismatch) {
                        tileDecodeOptions.inBitmap = null;
                        tile = BitmapFactory.decodeByteArray(packet, 20, packet.length - 20, tileDecodeOptions);
                    }
                    if (tile != null) {
                        tileDecodeBmp = tile;
                        final Bitmap finalTile = tile;
                        runOnUiThread(() -> {
                            synchronized (canvasLock) {
                                if (screenCanvas != null && screenCanvasBmp != null && !screenCanvasBmp.isRecycled() && !finalTile.isRecycled()) {
                                    float sx = (lastBaseFrameW > 0) ? (screenCanvasBmp.getWidth() / (float) lastBaseFrameW) : 1f;
                                    float sy = (lastBaseFrameH > 0) ? (screenCanvasBmp.getHeight() / (float) lastBaseFrameH) : 1f;
                                    if (Math.abs(sx - 1f) < 0.01f && Math.abs(sy - 1f) < 0.01f) {
                                        screenCanvas.drawBitmap(finalTile, dstX, dstY, null);
                                    } else {
                                        roiSrcRect.set(0, 0, finalTile.getWidth(), finalTile.getHeight());
                                        roiDstRect.set(
                                                Math.round(dstX * sx),
                                                Math.round(dstY * sy),
                                                Math.round((dstX + dstW) * sx),
                                                Math.round((dstY + dstH) * sy));
                                        screenCanvas.drawBitmap(finalTile, roiSrcRect, roiDstRect, smoothDrawPaint);
                                    }
                                    if (imgScreenPreview != null) {
                                        imgScreenPreview.invalidate();
                                    }
                                }
                            }
                            if (touchpadView != null) {
                                touchpadView.updateServerCursorPosition(curX, curY, scrW, scrH);
                            }
                        });
                    }
                    continue;
                }

                int offset = 0;
                int curX = -1, curY = -1, scrW = 1920, scrH = 1080;
                if (packet.length > 12 && packet[0] == 'R' && packet[1] == 'P' && packet[2] == 'K' && packet[3] == 'T') {
                    curX = (packet[4] & 0xFF) | ((packet[5] & 0xFF) << 8);
                    curY = (packet[6] & 0xFF) | ((packet[7] & 0xFF) << 8);
                    scrW = (packet[8] & 0xFF) | ((packet[9] & 0xFF) << 8);
                    scrH = (packet[10] & 0xFF) | ((packet[11] & 0xFF) << 8);
                    offset = 12;
                }

                // Strictly check exact WxH before reusing inBitmap to eliminate diagonal stride corruption
                boundsOptions.outWidth = 0;
                boundsOptions.outHeight = 0;
                BitmapFactory.decodeByteArray(packet, offset, packet.length - offset, boundsOptions);
                if (boundsOptions.outWidth > 0 && boundsOptions.outHeight > 0) {
                    lastBaseFrameW = boundsOptions.outWidth;
                    lastBaseFrameH = boundsOptions.outHeight;
                }

                Bitmap bmp = null;
                boolean replacedBitmap = false;
                synchronized (canvasLock) {
                    boolean isLowResBase = (scrW > 0 && scrH > 0
                            && boundsOptions.outWidth > 0 && boundsOptions.outHeight > 0
                            && (boundsOptions.outWidth < scrW || boundsOptions.outHeight < scrH));
                    boolean hasNativeCanvas = (screenCanvasBmp != null && !screenCanvasBmp.isRecycled()
                            && screenCanvasBmp.getWidth() == scrW && screenCanvasBmp.getHeight() == scrH);
                    if (isLowResBase && hasNativeCanvas && AppSettings.isSmartViewport(MainActivity.this)) {
                        // Decode base keyframe into scratch and blit smoothly onto persistent native 1:1 canvas
                        boolean tileMatches = (tileDecodeBmp != null && !tileDecodeBmp.isRecycled()
                                && boundsOptions.outWidth == tileDecodeBmp.getWidth()
                                && boundsOptions.outHeight == tileDecodeBmp.getHeight());
                        tileDecodeOptions.inBitmap = tileMatches ? tileDecodeBmp : null;
                        Bitmap baseSmall = null;
                        try {
                            baseSmall = BitmapFactory.decodeByteArray(packet, offset, packet.length - offset, tileDecodeOptions);
                        } catch (IllegalArgumentException mismatch) {
                            tileDecodeOptions.inBitmap = null;
                            baseSmall = BitmapFactory.decodeByteArray(packet, offset, packet.length - offset, tileDecodeOptions);
                        }
                        if (baseSmall != null) {
                            tileDecodeBmp = baseSmall;
                            roiSrcRect.set(0, 0, baseSmall.getWidth(), baseSmall.getHeight());
                            roiDstRect.set(0, 0, scrW, scrH);
                            screenCanvas.drawBitmap(baseSmall, roiSrcRect, roiDstRect, smoothDrawPaint);
                            bmp = screenCanvasBmp;
                        }
                    } else {
                        boolean exactMatch = (screenCanvasBmp != null && !screenCanvasBmp.isRecycled()
                                && boundsOptions.outWidth == screenCanvasBmp.getWidth()
                                && boundsOptions.outHeight == screenCanvasBmp.getHeight());
                        fullDecodeOptions.inBitmap = exactMatch ? screenCanvasBmp : null;
                        try {
                            bmp = BitmapFactory.decodeByteArray(packet, offset, packet.length - offset, fullDecodeOptions);
                        } catch (IllegalArgumentException mismatch) {
                            fullDecodeOptions.inBitmap = null;
                            bmp = BitmapFactory.decodeByteArray(packet, offset, packet.length - offset, fullDecodeOptions);
                        }
                        if (bmp != null && (bmp != screenCanvasBmp || screenCanvas == null)) {
                            screenCanvasBmp = bmp;
                            screenCanvas = new android.graphics.Canvas(screenCanvasBmp);
                            replacedBitmap = true;
                        }
                    }
                }
                if (bmp != null) {
                    final Bitmap finalBmp = screenCanvasBmp;
                    final boolean needSetBitmap = replacedBitmap;
                    final int finalCurX = curX;
                    final int finalCurY = curY;
                    final int finalScrW = scrW;
                    final int finalScrH = scrH;
                    runOnUiThread(() -> {
                        if (imgScreenPreview != null && !finalBmp.isRecycled()) {
                            if (needSetBitmap) {
                                imgScreenPreview.setImageBitmap(finalBmp);
                            }
                            imgScreenPreview.invalidate();
                        }
                        if (touchpadView != null) {
                            touchpadView.updateServerCursorPosition(finalCurX, finalCurY, finalScrW, finalScrH);
                        }
                    });
                }
            }
        } catch (Exception ignored) {
        } finally {
            isDecodingFrame.set(false);
            if (latestFrameRef.get() != null && isDecodingFrame.compareAndSet(false, true)) {
                frameDecoderExecutor.execute(this::drainAndDecodeFrames);
            }
        }
    }

    private void initManagers() {
        webSocketManager = new WebSocketManager();
        touchpadView.setWebSocketManager(webSocketManager);
        if (floatingScrollBar != null) {
            floatingScrollBar.setWebSocketManager(webSocketManager);
        }
        if (floatingShortcutsBar != null) {
            floatingShortcutsBar.setWebSocketManager(webSocketManager);
        }
        if (containerMain != null) {
            containerMain.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
                if ((right - left) != (oldRight - oldLeft) || (bottom - top) != (oldBottom - oldTop)) {
                    if (floatingScrollBar != null) floatingScrollBar.clampToParent();
                    if (floatingShortcutsBar != null) floatingShortcutsBar.clampToParent();
                }
            });
        }
        touchpadView.setZoomTarget(imgScreenPreview);
        if (h264PlayerView != null) {
            touchpadView.setSecondaryZoomTarget(h264PlayerView);
        }
        touchpadView.setOnZoomChangeListener(this::updateScreenControlsUi);
        touchpadView.setOnViewportChangeListener((enabled, x, y, w, h) -> {
            if (webSocketManager != null && webSocketManager.isConnected()) {
                webSocketManager.sendViewport(enabled, x, y, w, h);
            }
        });
        udpDiscovery = new UdpDiscovery(this);
        updateManager = new UpdateManager(this);

        webSocketManager.setConnectionListener(new WebSocketManager.ConnectionListener() {
            @Override
            public void onConnected() {
                handler.removeCallbacks(reconnectRunnable);
                updateConnectionUi(true);
                touchpadView.resyncCursorToNextFrame();
                webSocketManager.sendGetMonitors();
                webSocketManager.sendShowPcCursor(AppSettings.isShowPcCursor(MainActivity.this));
                webSocketManager.sendScreenQuality(AppSettings.getScreenQualityMode(MainActivity.this));
                webSocketManager.sendProgressiveSharpness(AppSettings.isProgressiveSharpness(MainActivity.this));
                webSocketManager.sendStreamCodec(AppSettings.getStreamCodec(MainActivity.this));
                webSocketManager.sendH264Bitrate(AppSettings.getH264BitrateKbps(MainActivity.this));
                if (touchpadView != null) {
                    touchpadView.setSmartViewportEnabled(AppSettings.isSmartViewport(MainActivity.this));
                }
                if (AppSettings.isShowPerfHud(MainActivity.this)) {
                    handler.removeCallbacks(hudPingRunnable);
                    handler.post(hudPingRunnable);
                    handler.removeCallbacks(localHudTickRunnable);
                    handler.postDelayed(localHudTickRunnable, 1000L);
                }
                if (isScreenMode) {
                    webSocketManager.startScreenStream();
                    webSocketManager.sendScreenFps(currentFps);
                }
                if (currentDevice != null) {
                    updateManager.checkForUpdates(currentDevice, true);
                    prefetchDeviceStatus(currentDevice);
                }
            }

            @Override
            public void onDisconnected() {
                updateConnectionUi(false);
                if (isAppInForeground) {
                    scheduleAutoReconnect();
                }
            }

            @Override
            public void onScreenFrame(byte[] packet) {
                if (!isScreenMode || packet == null || packet.length == 0) return;

                // Hardware H.264 stream ('RPH1'): feed straight in-order to MediaCodec TextureView
                if (packet.length > 12 && packet[0] == 'R' && packet[1] == 'P' && packet[2] == 'H' && packet[3] == '1') {
                    boolean isKf = (packet[4] & 0x01) != 0;
                    localHudFrames.incrementAndGet();
                    localHudBytes.addAndGet(packet.length);
                    if (isKf) localHudFulls.incrementAndGet();
                    else localHudDeltas.incrementAndGet();
                    if (!isH264Active) {
                        isH264Active = true;
                        runOnUiThread(() -> {
                            if (imgScreenPreview != null) imgScreenPreview.setVisibility(View.GONE);
                            if (h264PlayerView != null) h264PlayerView.setVisibility(View.VISIBLE);
                        });
                    }
                    if (h264PlayerView != null) {
                        h264PlayerView.feedH264Packet(packet);
                    }
                    return;
                }

                if (isH264Active) {
                    isH264Active = false;
                    runOnUiThread(() -> {
                        if (h264PlayerView != null) {
                            h264PlayerView.setVisibility(View.GONE);
                            h264PlayerView.resetDecoder();
                        }
                        if (imgScreenPreview != null) imgScreenPreview.setVisibility(View.VISIBLE);
                    });
                }

                byte[] prev = latestFrameRef.get();
                    boolean isDeltaOrRoi = packet.length > 20 && packet[0] == 'R' && packet[1] == 'P' && packet[2] == 'K' && (packet[3] == 'D' || packet[3] == 'V');
                    boolean prevIsFull = prev != null && prev.length > 12 && prev[0] == 'R' && prev[1] == 'P' && prev[2] == 'K' && prev[3] == 'T';
                    if (isDeltaOrRoi && prevIsFull) {
                        return;
                    }
                    localHudFrames.incrementAndGet();
                    localHudBytes.addAndGet(packet.length);
                    if (isDeltaOrRoi) localHudDeltas.incrementAndGet();
                    else localHudFulls.incrementAndGet();
                    latestFrameRef.set(packet);
                    if (isDecodingFrame.compareAndSet(false, true)) {
                        frameDecoderExecutor.execute(MainActivity.this::drainAndDecodeFrames);
                    }
            }

            @Override
            public void onError(String error) {
                updateConnectionUi(false);
                if (isAppInForeground) {
                    scheduleAutoReconnect();
                }
            }

            @Override
            public void onAuthFailed(String reason) {
                handler.removeCallbacks(reconnectRunnable);
                updateConnectionUi(false);
                txtDeviceStatus.setText(R.string.pin_dialog_wrong);
                txtDeviceStatus.setTextColor(ContextCompat.getColor(MainActivity.this, R.color.accent_coral));
                viewStatusDot.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(MainActivity.this, R.color.accent_coral)));
                AppLogger.w("MainActivity", "Authentication failed (4401): " + reason);
                if (isAppInForeground && currentDevice != null) {
                    promptForPin(currentDevice, true);
                }
            }

            @Override
            public void onClipboardContent(String text) {
                if (activeTextHistoryDialog != null && activeTextHistoryDialog.isShowing()) {
                    activeTextHistoryDialog.setPcClipboardText(text);
                }
            }

            @Override
            public void onClipboardChanged(String preview, String text) {
                if (!AppSettings.isAutoClipboardSync(MainActivity.this) || text == null || text.isEmpty()) return;
                pendingPcClipboardText = text;
                if (layoutClipboardBanner != null && txtClipboardPreview != null) {
                    String displayPreview = (preview != null && !preview.isEmpty()) ? preview : text;
                    txtClipboardPreview.setText(getString(R.string.clipboard_banner_title, displayPreview));
                    handler.removeCallbacks(hideClipboardBannerRunnable);
                    layoutClipboardBanner.setAlpha(1f);
                    layoutClipboardBanner.setVisibility(View.VISIBLE);
                    handler.postDelayed(hideClipboardBannerRunnable, 6500L);
                }
            }

            @Override
            public void onCursorShape(String shape) {
                if (touchpadView != null) {
                    touchpadView.setCursorShape(shape);
                }
            }

            @Override
            public void onPong(long rttMs) {
                lastRttMs = rttMs;
            }

            @Override
            public void onStreamStats(JsonObject st) {
                if (txtPerfHud == null || !AppSettings.isShowPerfHud(MainActivity.this) || st == null) return;
                lastServerStatsMs = android.os.SystemClock.uptimeMillis();
                int fps = st.has("fps") ? st.get("fps").getAsInt() : 0;
                int kbps = st.has("kbps") ? st.get("kbps").getAsInt() : 0;
                int h = st.has("height") ? st.get("height").getAsInt() : 0;
                int q = st.has("quality") ? st.get("quality").getAsInt() : 0;
                String mode = st.has("qualityMode") ? st.get("qualityMode").getAsString() : "auto";
                String engine = st.has("engine") ? st.get("engine").getAsString() : "GDI-Delta";
                int capMs = st.has("captureMs") ? st.get("captureMs").getAsInt() : 0;
                int encMs = st.has("encodeMs") ? st.get("encodeMs").getAsInt() : 0;
                int deltas = st.has("deltas") ? st.get("deltas").getAsInt() : 0;
                int fulls = st.has("fulls") ? st.get("fulls").getAsInt() : 0;
                int dropped = st.has("dropped") ? st.get("dropped").getAsInt() : 0;
                txtPerfHud.setText(getString(R.string.perf_hud_format,
                        fps, kbps, h, q, mode, engine, capMs, encMs, lastRttMs, deltas, fulls, dropped));
            }

            @Override
            public void onMonitorsInfo(JsonObject monitorsJson) {
                handleMonitorsInfo(monitorsJson);
            }

            @Override
            public void onDeviceInfo(JsonObject deviceInfoJson) {
                if (deviceInfoJson != null) {
                    String hostKey = currentDevice != null && currentDevice.getHost() != null ? currentDevice.getHost() : "default";
                    SharedPreferences prefs = getSharedPreferences("remote_pocket_prefs", MODE_PRIVATE);
                    SharedPreferences.Editor editor = prefs.edit();

                    if (deviceInfoJson.has("brightness") && !deviceInfoJson.get("brightness").isJsonNull()) {
                        editor.putInt("pref_device_brightness_" + hostKey, deviceInfoJson.get("brightness").getAsInt());
                    }
                    if (deviceInfoJson.has("audio") && !deviceInfoJson.get("audio").isJsonNull()) {
                        JsonObject audioObj = deviceInfoJson.getAsJsonObject("audio");
                        if (audioObj.has("volume") && !audioObj.get("volume").isJsonNull()) {
                            editor.putInt("pref_device_volume_" + hostKey, audioObj.get("volume").getAsInt());
                        }
                    }
                    if (deviceInfoJson.has("screenOffApp") && !deviceInfoJson.get("screenOffApp").isJsonNull()) {
                        editor.putBoolean("pref_device_screen_off_" + hostKey, deviceInfoJson.get("screenOffApp").getAsBoolean());
                    }
                    if (deviceInfoJson.has("keyboardLayout") && !deviceInfoJson.get("keyboardLayout").isJsonNull()) {
                        detectedPcKeyboardLayout = deviceInfoJson.get("keyboardLayout").getAsString();
                        editor.putString("pref_device_keyboard_layout_" + hostKey, detectedPcKeyboardLayout);
                        if (activePcKeyboardDialog != null && activePcKeyboardDialog.isShowing()) {
                            activePcKeyboardDialog.setDetectedLayout(detectedPcKeyboardLayout);
                        }
                    }
                    editor.apply();
                }
            }
        });
    }

    private void prefetchDeviceStatus(Device device) {
        if (device == null) return;
        new Thread(() -> {
            try {
                Request.Builder reqBuilder = new Request.Builder().url(device.getBaseHttpUrl() + "/api/status");
                String pin = getSavedPinForDevice(device);
                if (pin != null && !pin.isEmpty()) {
                    reqBuilder.addHeader("x-pin", pin);
                }
                Request req = reqBuilder.build();
                Response resp = httpClient.newCall(req).execute();
                if (resp.isSuccessful() && resp.body() != null) {
                    JsonObject obj = gson.fromJson(resp.body().string(), JsonObject.class);
                    SharedPreferences prefs = getSharedPreferences("remote_pocket_prefs", MODE_PRIVATE);
                    SharedPreferences.Editor editor = prefs.edit();
                    String hostKey = device.getHost() != null ? device.getHost() : "default";
                    if (obj.has("brightness") && !obj.get("brightness").isJsonNull()) {
                        editor.putInt("pref_device_brightness_" + hostKey, obj.get("brightness").getAsInt());
                    }
                    if (obj.has("audio") && !obj.get("audio").isJsonNull()) {
                        JsonObject audioObj = obj.getAsJsonObject("audio");
                        if (audioObj.has("volume") && !audioObj.get("volume").isJsonNull()) {
                            editor.putInt("pref_device_volume_" + hostKey, audioObj.get("volume").getAsInt());
                        }
                    }
                    if (obj.has("screenOffApp") && !obj.get("screenOffApp").isJsonNull()) {
                        editor.putBoolean("pref_device_screen_off_" + hostKey, obj.get("screenOffApp").getAsBoolean());
                    }
                    if (obj.has("keyboardLayout") && !obj.get("keyboardLayout").isJsonNull()) {
                        detectedPcKeyboardLayout = obj.get("keyboardLayout").getAsString();
                        editor.putString("pref_device_keyboard_layout_" + hostKey, detectedPcKeyboardLayout);
                    }
                    editor.apply();
                }
            } catch (Exception ignored) {}
        }).start();
    }

    private boolean isManualDragActive = false;

    private void cycleDevice(boolean forward) {
        if (knownDevices == null || knownDevices.isEmpty()) return;
        if (knownDevices.size() == 1) {
            // Only 1 device known - subtle horizontal bounce to indicate no other PCs
            View card = findViewById(R.id.btnDeviceSelector);
            if (card != null) {
                card.animate().translationX(forward ? -dpToPx(12) : dpToPx(12)).setDuration(80).withEndAction(() -> {
                    card.animate().translationX(0f).setDuration(80).start();
                }).start();
            }
            return;
        }

        int currentIndex = -1;
        if (currentDevice != null) {
            for (int i = 0; i < knownDevices.size(); i++) {
                if (knownDevices.get(i).getHost().equals(currentDevice.getHost())
                        && knownDevices.get(i).getPort() == currentDevice.getPort()) {
                    currentIndex = i;
                    break;
                }
            }
        }

        int nextIndex;
        if (forward) {
            nextIndex = (currentIndex + 1) % knownDevices.size();
        } else {
            nextIndex = (currentIndex - 1 + knownDevices.size()) % knownDevices.size();
        }

        Device target = knownDevices.get(nextIndex);
        View card = findViewById(R.id.btnDeviceSelector);
        if (card != null) {
            card.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        }

        float exitTranslation = forward ? -dpToPx(40) : dpToPx(40);
        float enterTranslation = forward ? dpToPx(40) : -dpToPx(40);

        View textContainer = txtDeviceName.getParent() instanceof View ? (View) txtDeviceName.getParent() : txtDeviceName;
        textContainer.animate().translationX(exitTranslation).alpha(0.2f).setDuration(110).withEndAction(() -> {
            textContainer.setTranslationX(enterTranslation);
            selectDevice(target);
            textContainer.animate().translationX(0f).alpha(1f).setDuration(140).start();
        }).start();
    }

    @SuppressLint("ClickableViewAccessibility")
    private void setupDeviceSelectorSwipe() {
        View card = findViewById(R.id.btnDeviceSelector);
        if (card == null) return;

        final int touchSlop = ViewConfiguration.get(this).getScaledTouchSlop();
        final int swipeThreshold = dpToPx(38);

        card.setOnTouchListener(new View.OnTouchListener() {
            private float startX = 0f;
            private float startY = 0f;
            private boolean isSwiping = false;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = event.getRawX();
                        startY = event.getRawY();
                        isSwiping = false;
                        return true;

                    case MotionEvent.ACTION_MOVE:
                        float dx = event.getRawX() - startX;
                        float dy = event.getRawY() - startY;
                        if (!isSwiping && Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy) * 1.3f) {
                            isSwiping = true;
                        }
                        if (isSwiping) {
                            View textContainer = txtDeviceName.getParent() instanceof View ? (View) txtDeviceName.getParent() : txtDeviceName;
                            textContainer.setTranslationX(dx * 0.35f);
                            return true;
                        }
                        break;

                    case MotionEvent.ACTION_UP:
                        float totalDx = event.getRawX() - startX;
                        float totalDy = event.getRawY() - startY;
                        View textContainer = txtDeviceName.getParent() instanceof View ? (View) txtDeviceName.getParent() : txtDeviceName;
                        textContainer.setTranslationX(0f);

                        if (isSwiping && Math.abs(totalDx) >= swipeThreshold) {
                            cycleDevice(totalDx < 0);
                            return true;
                        }

                        if (!isSwiping && Math.hypot(totalDx, totalDy) < touchSlop * 2) {
                            handleDeviceSelectorTap();
                            return true;
                        }
                        break;

                    case MotionEvent.ACTION_CANCEL:
                        View tc = txtDeviceName.getParent() instanceof View ? (View) txtDeviceName.getParent() : txtDeviceName;
                        tc.setTranslationX(0f);
                        isSwiping = false;
                        break;
                }
                return false;
            }
        });
    }

    private void handleDeviceSelectorTap() {
        long now = System.currentTimeMillis();
        if (now - lastDevTapTime > 2500) {
            devTapCount = 0;
        }
        lastDevTapTime = now;
        devTapCount++;

        if (devTapCount >= 4 && devTapCount < 7) {
            int remaining = 7 - devTapCount;
            Toast.makeText(this, getString(R.string.dev_settings_steps_remaining, remaining), Toast.LENGTH_SHORT).show();
        } else if (devTapCount == 7) {
            devTapCount = 0;
            Toast.makeText(this, R.string.dev_settings_unlocked, Toast.LENGTH_SHORT).show();
            new com.remotepocket.ui.DeveloperSettingsDialog(this, null).show();
        } else {
            View card = findViewById(R.id.btnDeviceSelector);
            if (card != null) {
                card.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            }
            showDeviceManagerDialog();
        }
    }

    private void setupListeners() {
        // Device Selector: Swipe horizontally to switch PCs directly, tap to open manager dialog
        setupDeviceSelectorSwipe();

        // Refresh Discovery (Single tap = Fresh force scan, Long press = Diagnostics Logs)
        findViewById(R.id.btnRefreshDiscovery).setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            startUdpDiscovery(true);
        });

        View.OnLongClickListener openLogsLongClick = v -> {
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            showLogViewerDialog();
            return true;
        };
        findViewById(R.id.btnDeviceSelector).setOnLongClickListener(openLogsLongClick);
        txtDeviceStatus.setOnLongClickListener(openLogsLongClick);
        txtDeviceName.setOnLongClickListener(openLogsLongClick);
        viewStatusDot.setOnLongClickListener(openLogsLongClick);
        View arrowView = findViewById(R.id.btnDeviceSelectorArrow);
        if (arrowView != null) arrowView.setOnLongClickListener(openLogsLongClick);
        findViewById(R.id.btnRefreshDiscovery).setOnLongClickListener(openLogsLongClick);

        // Open System Controls Sheet
        findViewById(R.id.btnOpenSystemSheet).setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            SystemSheet sheet = new SystemSheet(this, currentDevice, webSocketManager);
            sheet.setMonitorInfo(currentMonitorIndex, lastSeparateMonitorIndex, monitorCount, monitorNames);
            sheet.setOnAppSettingsChangedListener(() -> applyAppSettings(true));
            sheet.show();
        });

        // Tabs
        tabTrackpad.setOnClickListener(v -> switchMode(false));
        tabScreen.setOnClickListener(v -> switchMode(true));

        // Screen Zoom & Follow Controls
        if (btnToggleFollow != null) {
            btnToggleFollow.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                touchpadView.toggleFollowCursor();
            });
        }
        if (btnZoomLevel != null) {
            btnZoomLevel.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                touchpadView.cycleZoomLevel();
            });
        }
        if (btnFpsSelector != null) {
            btnFpsSelector.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                if (currentFps == 30) currentFps = 60;
                else if (currentFps == 60) currentFps = 2;
                else if (currentFps == 2) currentFps = 15;
                else currentFps = 30;

                getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                        .putInt(KEY_SCREEN_FPS, currentFps)
                        .apply();
                updateFpsUi();
                if (webSocketManager.isConnected()) {
                    webSocketManager.sendScreenFps(currentFps);
                }
            });
        }
        if (btnEnterFullscreen != null) {
            btnEnterFullscreen.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                enterFullscreen();
            });
        }
        if (btnExitFullscreen != null) {
            btnExitFullscreen.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                exitFullscreen();
            });
        }

        View btnCopyBanner = findViewById(R.id.btnCopyClipboardBanner);
        if (btnCopyBanner != null) {
            btnCopyBanner.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                if (pendingPcClipboardText != null && !pendingPcClipboardText.isEmpty()) {
                    android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("PC Clipboard", pendingPcClipboardText));
                    }
                    Toast.makeText(this, R.string.toast_pc_clipboard_copied, Toast.LENGTH_SHORT).show();
                }
                handler.removeCallbacks(hideClipboardBannerRunnable);
        handler.removeCallbacks(hudPingRunnable);
                if (layoutClipboardBanner != null) layoutClipboardBanner.setVisibility(View.GONE);
            });
        }
        View btnDismissBanner = findViewById(R.id.btnDismissClipboardBanner);
        if (btnDismissBanner != null) {
            btnDismissBanner.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                handler.removeCallbacks(hideClipboardBannerRunnable);
        handler.removeCallbacks(hudPingRunnable);
                if (layoutClipboardBanner != null) layoutClipboardBanner.setVisibility(View.GONE);
            });
        }

        View.OnClickListener monitorClickListener = v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            cycleOrSelectMonitor();
        };
        View.OnLongClickListener monitorLongClickListener = v -> {
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            showMonitorSelectionDialog();
            return true;
        };

        if (btnMonitorSelector != null) {
            btnMonitorSelector.setOnClickListener(monitorClickListener);
            btnMonitorSelector.setOnLongClickListener(monitorLongClickListener);
        }
        if (btnFullscreenMonitor != null) {
            btnFullscreenMonitor.setOnClickListener(monitorClickListener);
            btnFullscreenMonitor.setOnLongClickListener(monitorLongClickListener);
        }

        View.OnClickListener monitorModeClickListener = v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            toggleMonitorMode();
        };
        if (btnMonitorMode != null) {
            btnMonitorMode.setOnClickListener(monitorModeClickListener);
        }
        if (btnFullscreenMonitorMode != null) {
            btnFullscreenMonitorMode.setOnClickListener(monitorModeClickListener);
        }

        // Screen Controls Collapse / Expand (Normal Mode)
        if (btnCollapseScreenControls != null) {
            btnCollapseScreenControls.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                isScreenControlsCollapsed = true;
                if (layoutScreenControls != null) layoutScreenControls.setVisibility(View.GONE);
                if (btnExpandScreenControls != null) {
                    btnExpandScreenControls.setVisibility(View.VISIBLE);
                    resetExpandScreenControlsFade();
                }
            });
        }
        if (btnExpandScreenControls != null) {
            btnExpandScreenControls.setOnTouchListener((v, event) -> {
                resetExpandScreenControlsFade();
                return false;
            });
            btnExpandScreenControls.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                isScreenControlsCollapsed = false;
                handler.removeCallbacks(fadeExpandScreenControlsRunnable);
                if (btnExpandScreenControls != null) btnExpandScreenControls.setVisibility(View.GONE);
                if (layoutScreenControls != null) layoutScreenControls.setVisibility(View.VISIBLE);
            });
        }

        // Fullscreen Controls Collapse / Expand
        if (btnCollapseFullscreenControls != null) {
            btnCollapseFullscreenControls.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                isFullscreenControlsCollapsed = true;
                handler.removeCallbacks(fadeFullscreenControlsRunnable);
                if (layoutFullscreenTopBar != null) layoutFullscreenTopBar.setVisibility(View.GONE);
                if (btnExpandFullscreenControls != null) btnExpandFullscreenControls.setVisibility(View.VISIBLE);
            });
        }
        if (btnExpandFullscreenControls != null) {
            btnExpandFullscreenControls.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                isFullscreenControlsCollapsed = false;
                if (btnExpandFullscreenControls != null) btnExpandFullscreenControls.setVisibility(View.GONE);
                if (btnExitFullscreen != null) btnExitFullscreen.setVisibility(View.VISIBLE);
                if (layoutFullscreenTopBar != null) {
                    layoutFullscreenTopBar.setAlpha(1.0f);
                    layoutFullscreenTopBar.setVisibility(View.VISIBLE);
                }
                resetFullscreenControlsFade();
            });
        }

        if (layoutFullscreenTopBar != null) {
            layoutFullscreenTopBar.setOnTouchListener((v, event) -> {
                resetFullscreenControlsFade();
                return false;
            });
        }

        // Mouse Action Buttons
        findViewById(R.id.btnLeftClick).setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            webSocketManager.sendMouseClick("left");
            if (touchpadView != null) touchpadView.triggerClickFeedback("left");
        });
        findViewById(R.id.btnMiddleClick).setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            webSocketManager.sendMouseClick("middle");
            if (touchpadView != null) touchpadView.triggerClickFeedback("middle");
        });
        findViewById(R.id.btnRightClick).setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            webSocketManager.sendMouseClick("right");
            if (touchpadView != null) touchpadView.triggerClickFeedback("right");
        });
        Button btnDragHold = findViewById(R.id.btnDragHold);
        btnDragHold.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            isManualDragActive = !isManualDragActive;
            if (isManualDragActive) {
                btnDragHold.setText(R.string.btn_drag_held);
                btnDragHold.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(this, R.color.accent_indigo)));
                webSocketManager.sendMouseDown("left");
            } else {
                btnDragHold.setText(R.string.btn_drag_hold);
                btnDragHold.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(this, R.color.btn_surface)));
                webSocketManager.sendMouseUp("left");
            }
        });
        findViewById(R.id.btnDoubleClick).setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            webSocketManager.sendMouseDoubleClick("left");
            if (touchpadView != null) touchpadView.triggerClickFeedback("double");
        });
        findViewById(R.id.btnScrollUp).setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            webSocketManager.sendMouseScroll(120);
        });
        findViewById(R.id.btnScrollDown).setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            webSocketManager.sendMouseScroll(-120);
        });

        // Sent text history (Tap opens history list, Long-press quickly restores last sent text)
        if (btnTextHistory != null) {
            btnTextHistory.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                showTextHistoryDialog();
            });
            btnTextHistory.setOnLongClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                restoreLastSentText();
                return true;
            });
        }

        // Direct PC Backspace with touch-and-hold auto-repeat (Google Remote Desktop style)
        if (btnTypingBksp != null) {
            setupRepeatKey(btnTypingBksp, () -> {
                if (webSocketManager != null && webSocketManager.isConnected()) {
                    webSocketManager.sendKeyPress("backspace");
                }
            });
        }

        // Dynamic Send / Enter typing button
        if (btnSendTyping != null) {
            updateSendEnterButtonState(editTypingText != null && editTypingText.getText().length() > 0);
            btnSendTyping.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                if (editTypingText != null && editTypingText.getText().length() > 0) {
                    sendEnteredText();
                } else if (webSocketManager != null && webSocketManager.isConnected()) {
                    webSocketManager.sendKeyPress("enter");
                }
            });
        }

        if (editTypingText != null) {
            editTypingText.setPrivateImeOptions("");
            editTypingText.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                    updateSendEnterButtonState(s != null && s.length() > 0);
                }

                @Override
                public void afterTextChanged(Editable s) {}
            });

            editTypingText.setOnEditorActionListener((v, actionId, event) -> {
                if (actionId == EditorInfo.IME_ACTION_SEND) {
                    sendEnteredText();
                    return true;
                }
                return false;
            });
        }

        // Draggable Floating Keyboard Action Button (FAB)
        setupDraggableFab();
    }

    private PcKeyboardDialog activePcKeyboardDialog = null;
    private String detectedPcKeyboardLayout = "ESP";

    private final Handler fabLongPressHandler = new Handler(Looper.getMainLooper());
    private boolean isFabLongPressed = false;
    private boolean hasFabMoved = false;
    private boolean isFabCustomPositioned = false;
    private float fabKeyboardShiftUp = 0f;

    private final Runnable fabLongPressRunnable = new Runnable() {
        @Override
        public void run() {
            if (!hasFabMoved && fabKeyboard != null) {
                isFabLongPressed = true;
                fabKeyboard.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                onKeyboardFabLongPressed();
            }
        }
    };

    private void setupDraggableFab() {
        resetFabKeyboardFade();

        fabKeyboard.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            View parent = (View) v.getParent();
            if (parent != null && parent.getWidth() > 0 && parent.getHeight() > 0) {
                if (isFabCustomPositioned) {
                    int margin = (int) (8 * getResources().getDisplayMetrics().density);
                    float minX = margin;
                    float maxX = Math.max(minX, parent.getWidth() - v.getWidth() - margin);
                    float minY = margin;
                    float maxY = Math.max(minY, parent.getHeight() - v.getHeight() - margin - currentKeyboardInsetPx);
                    float curX = v.getX();
                    float curY = v.getY();
                    if (curX < minX || curX > maxX || curY < minY || curY > maxY) {
                        v.setX(Math.max(minX, Math.min(curX, maxX)));
                        v.setY(Math.max(minY, Math.min(curY, maxY)));
                    }
                }
            }
        });

        fabKeyboard.setOnTouchListener(new View.OnTouchListener() {
            private float dX, dY;
            private float startX, startY;
            private static final int CLICK_DRAG_TOLERANCE = 10;

            @Override
            public boolean onTouch(View view, MotionEvent event) {
                resetFabKeyboardFade();
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        dX = view.getX() - event.getRawX();
                        dY = view.getY() - event.getRawY();
                        startX = event.getRawX();
                        startY = event.getRawY();
                        isFabLongPressed = false;
                        hasFabMoved = false;
                        fabLongPressHandler.removeCallbacks(fabLongPressRunnable);
                        fabLongPressHandler.postDelayed(fabLongPressRunnable, 450);
                        return true;

                    case MotionEvent.ACTION_MOVE:
                        float diffX = Math.abs(event.getRawX() - startX);
                        float diffY = Math.abs(event.getRawY() - startY);
                        if (diffX > CLICK_DRAG_TOLERANCE || diffY > CLICK_DRAG_TOLERANCE) {
                            hasFabMoved = true;
                            isFabCustomPositioned = true;
                            fabKeyboardShiftUp = 0f;
                            fabLongPressHandler.removeCallbacks(fabLongPressRunnable);
                        }
                        if (!isFabLongPressed) {
                            float targetX = event.getRawX() + dX;
                            float targetY = event.getRawY() + dY;
                            View parent = (View) view.getParent();
                            if (parent != null) {
                                int margin = (int) (8 * getResources().getDisplayMetrics().density);
                                float minX = margin;
                                float maxX = Math.max(minX, parent.getWidth() - view.getWidth() - margin);
                                float minY = margin;
                                float maxY = Math.max(minY, parent.getHeight() - view.getHeight() - margin - currentKeyboardInsetPx);
                                targetX = Math.max(minX, Math.min(targetX, maxX));
                                targetY = Math.max(minY, Math.min(targetY, maxY));
                            }
                            view.setX(targetX);
                            view.setY(targetY);
                            
                        }
                        return true;

                    case MotionEvent.ACTION_UP:
                        fabLongPressHandler.removeCallbacks(fabLongPressRunnable);
                        if (!isFabLongPressed && !hasFabMoved) {
                            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                            onKeyboardFabClicked();
                        }
                        resetFabKeyboardFade();
                        return true;

                    case MotionEvent.ACTION_CANCEL:
                        fabLongPressHandler.removeCallbacks(fabLongPressRunnable);
                        isFabLongPressed = false;
                        hasFabMoved = false;
                        resetFabKeyboardFade();
                        return true;

                    default:
                        return false;
                }
            }
        });
    }

    private void setupRepeatKey(View view, Runnable action) {
        Runnable repeatRunnable = new Runnable() {
            @Override
            public void run() {
                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                action.run();
                keyRepeatHandler.postDelayed(this, 65);
            }
        };

        view.setOnTouchListener((v, event) -> {
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    action.run();
                    keyRepeatHandler.removeCallbacks(repeatRunnable);
                    keyRepeatHandler.postDelayed(repeatRunnable, 380);
                    v.setPressed(true);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float x = event.getX();
                    float y = event.getY();
                    if (x < 0 || x > v.getWidth() || y < 0 || y > v.getHeight()) {
                        keyRepeatHandler.removeCallbacks(repeatRunnable);
                        v.setPressed(false);
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    keyRepeatHandler.removeCallbacks(repeatRunnable);
                    v.setPressed(false);
                    return true;
            }
            return false;
        });
    }

    private void onKeyboardFabClicked() {
        if (activePcKeyboardDialog != null && activePcKeyboardDialog.isShowing()) {
            activePcKeyboardDialog.dismiss();
            activePcKeyboardDialog = null;
        } else if (layoutTypingInput.getVisibility() == View.VISIBLE) {
            hideNormalKeyboard();
        } else {
            showNormalKeyboard();
        }
    }

    private void onKeyboardFabLongPressed() {
        if (activePcKeyboardDialog != null && activePcKeyboardDialog.isShowing()) {
            activePcKeyboardDialog.dismiss();
            activePcKeyboardDialog = null;
            showNormalKeyboard();
        } else if (layoutTypingInput.getVisibility() == View.VISIBLE) {
            hideNormalKeyboard();
            showPcKeyboard();
        } else {
            showPcKeyboard();
        }
    }

    private void showNormalKeyboard() {
        if (activePcKeyboardDialog != null && activePcKeyboardDialog.isShowing()) {
            activePcKeyboardDialog.dismiss();
            activePcKeyboardDialog = null;
        }
        if (layoutMouseButtons != null) {
            layoutMouseButtons.setVisibility(View.GONE);
        }
        boolean isMultiScreen = (currentMonitorIndex == -1 || monitorCount > 1);
        if (!isMultiScreen && touchpadView != null && touchpadView.getCurrentScale() > 1.05f) {
            savedScaleBeforeKeyboard = touchpadView.getCurrentScale();
            touchpadView.resetZoom();
        }
        layoutTypingInput.setVisibility(View.VISIBLE);
        editTypingText.requestFocus();
        editTypingText.post(() -> {
            if (layoutTypingInput != null && layoutTypingInput.getVisibility() == View.VISIBLE && editTypingText != null) {
                editTypingText.requestFocus();
                InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) {
                    imm.showSoftInput(editTypingText, InputMethodManager.SHOW_IMPLICIT);
                }
            }
        });
    }

    private void hideNormalKeyboard() {
        layoutTypingInput.setVisibility(View.GONE);
        wasImeVisible = false;
        if (editTypingText != null) {
            editTypingText.clearFocus();
        }
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(editTypingText.getWindowToken(), 0);
        }
        if (!isFullscreen && (activePcKeyboardDialog == null || !activePcKeyboardDialog.isShowing())) {
            if (layoutMouseButtons != null) {
                layoutMouseButtons.setVisibility(View.VISIBLE);
            }
        }
    }

    private int currentKeyboardInsetPx = 0;
    private boolean isScreenAutoFitWithKeyboard = true;
    private float savedScaleBeforeKeyboard = 1.0f;

    public void setKeyboardBottomInset(int insetPx) {
        this.currentKeyboardInsetPx = insetPx;
        boolean isMultiScreen = (currentMonitorIndex == -1 || monitorCount > 1);
        if (insetPx > 0 && isScreenAutoFitWithKeyboard && !isMultiScreen) {
            if (touchpadView != null && touchpadView.getCurrentScale() > 1.05f) {
                savedScaleBeforeKeyboard = touchpadView.getCurrentScale();
                touchpadView.resetZoom();
            }
        }
        applyScreenLayoutInsets();
        updateFabPositionForKeyboardInset(insetPx);
    }

    private void updateFabPositionForKeyboardInset(int insetPx) {
        if (fabKeyboard == null) return;
        View parent = (View) fabKeyboard.getParent();
        if (parent == null || parent.getHeight() <= 0) return;

        int margin = dpToPx(16);
        int fabHeight = fabKeyboard.getHeight() > 0 ? fabKeyboard.getHeight() : dpToPx(56);

        if (insetPx > 0) {
            float keyboardTopY = parent.getHeight() - insetPx;
            float maxAllowedY = keyboardTopY - fabHeight - margin;
            if (fabKeyboardShiftUp == 0f && fabKeyboard.getY() > maxAllowedY) {
                fabKeyboardShiftUp = fabKeyboard.getY() - maxAllowedY;
                fabKeyboard.animate().translationY(fabKeyboard.getTranslationY() - fabKeyboardShiftUp).setDuration(200).start();
            }
            fabKeyboard.bringToFront();
            resetFabKeyboardFade();
        } else {
            if (fabKeyboardShiftUp > 0f) {
                float restoreTranslationY = fabKeyboard.getTranslationY() + fabKeyboardShiftUp;
                if (!isFabCustomPositioned) {
                    restoreTranslationY = 0f;
                }
                fabKeyboard.animate().translationY(restoreTranslationY).setDuration(200).start();
                fabKeyboardShiftUp = 0f;
            } else if (!isFabCustomPositioned && fabKeyboard.getTranslationY() != 0f) {
                fabKeyboard.animate().translationY(0f).setDuration(200).start();
            }
            resetFabKeyboardFade();
        }
    }

    public void setScreenAutoFitWithKeyboard(boolean autoFit) {
        this.isScreenAutoFitWithKeyboard = autoFit;
        boolean isMultiScreen = (currentMonitorIndex == -1 || monitorCount > 1);
        if (autoFit && currentKeyboardInsetPx > 0 && !isMultiScreen) {
            if (touchpadView != null && touchpadView.getCurrentScale() > 1.05f) {
                savedScaleBeforeKeyboard = touchpadView.getCurrentScale();
                touchpadView.resetZoom();
            }
        }
        applyScreenLayoutInsets();
    }

    public boolean isScreenAutoFitWithKeyboard() {
        return isScreenAutoFitWithKeyboard;
    }

    private void applyScreenLayoutInsets() {
        if (containerMain == null) return;
        androidx.constraintlayout.widget.ConstraintLayout.LayoutParams clp =
                (androidx.constraintlayout.widget.ConstraintLayout.LayoutParams) containerMain.getLayoutParams();
        int bottomInset = isScreenAutoFitWithKeyboard ? currentKeyboardInsetPx : 0;

        if (isFullscreen) {
            clp.setMargins(0, 0, 0, bottomInset);
            clp.goneBottomMargin = bottomInset;
            clp.goneTopMargin = 0;
            clp.goneStartMargin = 0;
            clp.goneEndMargin = 0;
        } else {
            int margin16 = dpToPx(16);
            int margin4 = dpToPx(4);
            int effectiveBottomMargin = Math.max(margin16, bottomInset);
            clp.setMargins(margin16, margin4, margin16, effectiveBottomMargin);
            clp.goneBottomMargin = bottomInset > 0 ? bottomInset : margin16;
            clp.goneTopMargin = margin4;
            clp.goneStartMargin = margin16;
            clp.goneEndMargin = margin16;
        }
        containerMain.setLayoutParams(clp);
        containerMain.requestLayout();

        if (touchpadView != null) {
            touchpadView.post(() -> {
                touchpadView.resyncCursorFromServer();
                touchpadView.invalidate();
            });
        }
    }

    private void showPcKeyboard() {
        hideNormalKeyboard();
        if (layoutMouseButtons != null) {
            layoutMouseButtons.setVisibility(View.GONE);
        }
        if (activePcKeyboardDialog != null && activePcKeyboardDialog.isShowing()) {
            activePcKeyboardDialog.dismiss();
        }
        activePcKeyboardDialog = new PcKeyboardDialog(this, webSocketManager);
        if (detectedPcKeyboardLayout != null) {
            activePcKeyboardDialog.setDetectedLayout(detectedPcKeyboardLayout);
        }
        activePcKeyboardDialog.setOnHeightChangeListener(heightPx -> {
            setKeyboardBottomInset(heightPx);
        });
        activePcKeyboardDialog.setOnScreenFitToggleListener(isScreenAutoFitWithKeyboard, isAutoFit -> {
            setScreenAutoFitWithKeyboard(isAutoFit);
        });
        activePcKeyboardDialog.setOnSwitchToNormalKeyboard(() -> {
            activePcKeyboardDialog = null;
            setKeyboardBottomInset(0);
            showNormalKeyboard();
        });
        activePcKeyboardDialog.setOnDismissListener(dialog -> {
            activePcKeyboardDialog = null;
            if (!isFullscreen && (layoutTypingInput == null || layoutTypingInput.getVisibility() != View.VISIBLE)) {
                if (layoutMouseButtons != null) {
                    layoutMouseButtons.setVisibility(View.VISIBLE);
                }
            }
            setKeyboardBottomInset(0);
        });
        activePcKeyboardDialog.show();
    }

    private void restoreLastSentText() {
        TextHistoryItem lastItem = TextHistoryManager.getInstance(this).getLastSentItem();
        if (lastItem != null && lastItem.getText() != null && !lastItem.getText().isEmpty()) {
            editTypingText.setText(lastItem.getText());
            editTypingText.setSelection(lastItem.getText().length());
            editTypingText.requestFocus();
        } else {
            Toast.makeText(this, R.string.toast_no_history_to_restore, Toast.LENGTH_SHORT).show();
        }
    }

    private void showTextHistoryDialog() {
        TextHistoryDialog dialog = new TextHistoryDialog(this, new TextHistoryDialog.OnTextActionListener() {
            @Override
            public void onRestoreText(String text) {
                showNormalKeyboard();
                editTypingText.setText(text);
                editTypingText.setSelection(text.length());
                editTypingText.requestFocus();
            }

            @Override
            public void onResendText(String text) {
                if (text != null && !text.isEmpty()) {
                    TextHistoryManager.getInstance(MainActivity.this).recordSentText(text);
                    if (text.length() > 25 || text.contains("\n") || text.contains("\r")) {
                        webSocketManager.sendPaste(text);
                    } else {
                        webSocketManager.sendTypeText(text);
                    }
                }
            }
        });
        activeTextHistoryDialog = dialog;
        dialog.setOnDismissListener(d -> {
            if (activeTextHistoryDialog == dialog) {
                activeTextHistoryDialog = null;
            }
        });
        dialog.show();
        if (webSocketManager != null && webSocketManager.isConnected()) {
            webSocketManager.sendGetClipboard();
        }
    }

    private void updateSendEnterButtonState(boolean hasText) {
        if (btnSendTyping == null) return;
        int fixedWidth = dpToPx(72);
        btnSendTyping.setMinWidth(fixedWidth);
        btnSendTyping.setMinimumWidth(fixedWidth);
        ViewGroup.LayoutParams lp = btnSendTyping.getLayoutParams();
        if (lp != null && lp.width != fixedWidth) {
            lp.width = fixedWidth;
            btnSendTyping.setLayoutParams(lp);
        }
        // Height, width and background color remain strictly identical to avoid visual jarring
        btnSendTyping.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(this, R.color.accent_indigo)));
        btnSendTyping.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        btnSendTyping.setStrokeWidth(0);
        if (hasText) {
            btnSendTyping.setText(R.string.btn_send_text);
            btnSendTyping.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            btnSendTyping.setTypeface(null, Typeface.BOLD);
            btnSendTyping.setContentDescription(getString(R.string.btn_send_text));
        } else {
            btnSendTyping.setText("↵");
            btnSendTyping.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            btnSendTyping.setTypeface(null, Typeface.BOLD);
            btnSendTyping.setContentDescription(getString(R.string.btn_enter));
        }
    }

    private void sendEnteredText() {
        String text = editTypingText.getText().toString();
        if (!text.isEmpty()) {
            TextHistoryManager.getInstance(this).recordSentText(text);
            boolean allSpaces = true;
            for (int i = 0; i < text.length(); i++) {
                if (text.charAt(i) != ' ') {
                    allSpaces = false;
                    break;
                }
            }
            if (text.length() > 25 || text.contains("\n") || text.contains("\r")) {
                webSocketManager.sendPaste(text);
            } else if (allSpaces) {
                for (int i = 0; i < text.length(); i++) {
                    webSocketManager.sendKeyPress("space");
                }
            } else {
                webSocketManager.sendTypeText(text);
            }
            editTypingText.setText("");
        }
    }

    private void switchMode(boolean screenMode) {
        if (!screenMode && isFullscreen) {
            exitFullscreen();
        }
        this.isScreenMode = screenMode;
        touchpadView.setScreenMode(screenMode);
        if (screenMode) {
            tabScreen.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(this, R.color.accent_indigo)));
            tabScreen.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
            tabTrackpad.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(this, R.color.btn_surface)));
            tabTrackpad.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));

            imgScreenPreview.setVisibility(isH264Active ? View.GONE : View.VISIBLE);
            if (h264PlayerView != null) h264PlayerView.setVisibility(isH264Active ? View.VISIBLE : View.GONE);
            txtTouchpadHint.setVisibility(View.GONE);
            if (!isFullscreen) {
                if (isScreenControlsCollapsed) {
                    if (layoutScreenControls != null) layoutScreenControls.setVisibility(View.GONE);
                    if (btnExpandScreenControls != null) {
                        btnExpandScreenControls.setVisibility(View.VISIBLE);
                        resetExpandScreenControlsFade();
                    }
                } else {
                    if (layoutScreenControls != null) layoutScreenControls.setVisibility(View.VISIBLE);
                    if (btnExpandScreenControls != null) {
                        btnExpandScreenControls.setVisibility(View.GONE);
                        handler.removeCallbacks(fadeExpandScreenControlsRunnable);
                    }
                }
                updateScreenControlsUi(touchpadView.getCurrentScale(), touchpadView.isFollowCursor());
            }
            webSocketManager.startScreenStream();
            webSocketManager.sendScreenFps(currentFps);
        } else {
            tabTrackpad.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(this, R.color.accent_indigo)));
            tabTrackpad.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
            tabScreen.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(this, R.color.btn_surface)));
            tabScreen.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));

            imgScreenPreview.setVisibility(View.GONE);
            if (h264PlayerView != null) h264PlayerView.setVisibility(View.GONE);
            if (layoutScreenControls != null) {
                layoutScreenControls.setVisibility(View.GONE);
            }
            if (btnExpandScreenControls != null) {
                btnExpandScreenControls.setVisibility(View.GONE);
                handler.removeCallbacks(fadeExpandScreenControlsRunnable);
            }
            txtTouchpadHint.setVisibility(View.VISIBLE);
            touchpadView.resetZoom();
            webSocketManager.stopScreenStream();
        }
    }

    private void enterFullscreen() {
        if (isFullscreen) return;
        isFullscreen = true;

        // Force landscape orientation
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);

        // Hide Android system bars (status bar, navigation bar) - Immersive Sticky
        WindowInsetsControllerCompat insetsController = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        if (insetsController != null) {
            insetsController.hide(WindowInsetsCompat.Type.systemBars());
            insetsController.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        // Hide toolbars, tabs, mouse buttons, hints and portrait controls
        if (headerLayout != null) headerLayout.setVisibility(View.GONE);
        if (layoutTabs != null) layoutTabs.setVisibility(View.GONE);
        if (layoutMouseButtons != null) layoutMouseButtons.setVisibility(View.GONE);
        if (txtTouchpadHint != null) txtTouchpadHint.setVisibility(View.GONE);
        if (layoutScreenControls != null) layoutScreenControls.setVisibility(View.GONE);
        if (btnExpandScreenControls != null) btnExpandScreenControls.setVisibility(View.GONE);
        if (layoutTypingInput != null && layoutTypingInput.getVisibility() == View.VISIBLE) {
            hideNormalKeyboard();
        }

        // Show discrete top-right exit button & monitor selector
        if (isFullscreenControlsCollapsed) {
            if (layoutFullscreenTopBar != null) layoutFullscreenTopBar.setVisibility(View.GONE);
            if (btnExpandFullscreenControls != null) btnExpandFullscreenControls.setVisibility(View.VISIBLE);
        } else {
            if (btnExitFullscreen != null) btnExitFullscreen.setVisibility(View.VISIBLE);
            if (layoutFullscreenTopBar != null) {
                layoutFullscreenTopBar.setAlpha(1.0f);
                layoutFullscreenTopBar.setVisibility(View.VISIBLE);
            }
            if (btnExpandFullscreenControls != null) btnExpandFullscreenControls.setVisibility(View.GONE);
            resetFullscreenControlsFade();
        }

        // Expand containerMain to 0dp margins edge-to-edge with black background (respecting keyboard inset)
        if (containerMain != null) {
            containerMain.setBackgroundColor(Color.BLACK);
            applyScreenLayoutInsets();
        }

        // Ensure FAB keyboard button is visible and accessible
        if (fabKeyboard != null) {
            fabKeyboard.setVisibility(View.VISIBLE);
        }

        if (touchpadView != null) {
            touchpadView.onEnterFullscreenLandscape();
        }
        if (floatingScrollBar != null) {
            floatingScrollBar.setLandscapeMode(true);
        }
        if (floatingShortcutsBar != null) {
            floatingShortcutsBar.setLandscapeMode(true);
        }
        updateScrollControlsVisibility();
    }

    private void exitFullscreen() {
        if (!isFullscreen) return;
        isFullscreen = false;

        // Restore portrait orientation
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);

        // Restore Android system bars
        WindowInsetsControllerCompat insetsController = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        if (insetsController != null) {
            insetsController.show(WindowInsetsCompat.Type.systemBars());
        }
        if (!AppSettings.isKeepScreenOn(this)) {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }

        // Restore toolbars and tabs
        if (headerLayout != null) headerLayout.setVisibility(View.VISIBLE);
        if (layoutTabs != null) layoutTabs.setVisibility(View.VISIBLE);
        boolean isTypingActive = (layoutTypingInput != null && layoutTypingInput.getVisibility() == View.VISIBLE)
                || (activePcKeyboardDialog != null && activePcKeyboardDialog.isShowing());
        if (!isTypingActive && layoutMouseButtons != null) {
            layoutMouseButtons.setVisibility(View.VISIBLE);
        }
        handler.removeCallbacks(fadeFullscreenControlsRunnable);
        if (layoutFullscreenTopBar != null) layoutFullscreenTopBar.setVisibility(View.GONE);
        if (btnExpandFullscreenControls != null) btnExpandFullscreenControls.setVisibility(View.GONE);

        // Restore containerMain 16dp margins and trackpad background (respecting keyboard inset)
        if (containerMain != null) {
            containerMain.setBackground(ContextCompat.getDrawable(this, R.drawable.bg_trackpad));
            applyScreenLayoutInsets();
        }

        // Restore view visibility according to current mode
        if (isScreenMode) {
            if (isScreenControlsCollapsed) {
                if (layoutScreenControls != null) layoutScreenControls.setVisibility(View.GONE);
                if (btnExpandScreenControls != null) {
                    btnExpandScreenControls.setVisibility(View.VISIBLE);
                    resetExpandScreenControlsFade();
                }
            } else {
                if (layoutScreenControls != null) layoutScreenControls.setVisibility(View.VISIBLE);
                if (btnExpandScreenControls != null) {
                    btnExpandScreenControls.setVisibility(View.GONE);
                    handler.removeCallbacks(fadeExpandScreenControlsRunnable);
                }
            }
            if (txtTouchpadHint != null) txtTouchpadHint.setVisibility(View.GONE);
        } else {
            if (layoutScreenControls != null) layoutScreenControls.setVisibility(View.GONE);
            if (btnExpandScreenControls != null) {
                btnExpandScreenControls.setVisibility(View.GONE);
                handler.removeCallbacks(fadeExpandScreenControlsRunnable);
            }
            if (txtTouchpadHint != null) txtTouchpadHint.setVisibility(View.VISIBLE);
        }

        if (touchpadView != null) {
            touchpadView.onExitFullscreen();
        }
        if (floatingScrollBar != null) {
            floatingScrollBar.setLandscapeMode(false);
        }
        if (floatingShortcutsBar != null) {
            floatingShortcutsBar.setLandscapeMode(false);
        }
        updateScrollControlsVisibility();
    }

    @Override
    public void onConfigurationChanged(@androidx.annotation.NonNull android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (isFullscreen) {
            WindowInsetsControllerCompat insetsController = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
            if (insetsController != null) {
                insetsController.hide(WindowInsetsCompat.Type.systemBars());
                insetsController.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        }
    }

    private int dpToPx(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    private void updateFpsUi() {
        runOnUiThread(() -> {
            if (btnFpsSelector != null) {
                btnFpsSelector.setText("⚡ " + currentFps + " FPS");
                int colorRes = R.color.accent_emerald;
                if (currentFps == 60) colorRes = R.color.accent_cyan;
                else if (currentFps == 2) colorRes = R.color.accent_amber;
                else if (currentFps == 15) colorRes = R.color.accent_indigo;
                btnFpsSelector.setTextColor(ContextCompat.getColor(this, colorRes));
            }
        });
    }

    private void updateScreenControlsUi(float scale, boolean followCursor) {
        runOnUiThread(() -> {
            View dividerFollow = findViewById(R.id.dividerFollow);
            if (btnToggleFollow != null) {
                if (scale <= 1.05f) {
                    btnToggleFollow.setVisibility(View.GONE);
                    if (dividerFollow != null) dividerFollow.setVisibility(View.GONE);
                } else {
                    btnToggleFollow.setVisibility(View.VISIBLE);
                    if (dividerFollow != null) dividerFollow.setVisibility(View.VISIBLE);
                    btnToggleFollow.setText(followCursor ? R.string.screen_follow_on : R.string.screen_follow_off);
                    btnToggleFollow.setTextColor(ContextCompat.getColor(this, followCursor ? R.color.accent_cyan : R.color.text_secondary));
                }
            }
            if (btnZoomLevel != null) {
                if (scale <= 1.05f) {
                    btnZoomLevel.setText(R.string.screen_reset_zoom);
                } else {
                    btnZoomLevel.setText(getString(R.string.screen_zoom_format, scale));
                }
            }
            updateFpsUi();
        });
    }

    private void applyAppSettings(boolean fromDialog) {
        currentFps = AppSettings.getScreenFps(this);
        updateFpsUi();
        if (fromDialog && webSocketManager != null && webSocketManager.isConnected()) {
            webSocketManager.sendScreenFps(currentFps);
            webSocketManager.sendShowPcCursor(AppSettings.isShowPcCursor(this));
            webSocketManager.sendScreenQuality(AppSettings.getScreenQualityMode(this));
            webSocketManager.sendProgressiveSharpness(AppSettings.isProgressiveSharpness(this));
            webSocketManager.sendStreamCodec(AppSettings.getStreamCodec(this));
            webSocketManager.sendH264Bitrate(AppSettings.getH264BitrateKbps(this));
        }

        boolean showHud = AppSettings.isShowPerfHud(this);
        if (txtPerfHud != null) {
            txtPerfHud.setVisibility(showHud ? View.VISIBLE : View.GONE);
        }
        handler.removeCallbacks(hudPingRunnable);
        handler.removeCallbacks(localHudTickRunnable);
        if (showHud && webSocketManager != null && webSocketManager.isConnected()) {
            handler.post(hudPingRunnable);
            handler.postDelayed(localHudTickRunnable, 1000L);
        }

        if (touchpadView != null) {
            touchpadView.setMouseSensitivity(AppSettings.getMouseSensitivity(this));
            touchpadView.setScrollSensitivity(AppSettings.getScrollSensitivity(this));
            touchpadView.setInvertScroll(AppSettings.isInvertScroll(this));
            touchpadView.setHapticEnabled(AppSettings.isHapticEnabled(this));
            touchpadView.setDefaultSingleZoom(AppSettings.getSingleInitialZoom(this));
            touchpadView.setDefaultSpanZoomMultiplier(AppSettings.getSpanInitialZoom(this));
            touchpadView.setSmartViewportEnabled(AppSettings.isSmartViewport(this));
            if (fromDialog) {
                touchpadView.setFollowCursor(AppSettings.isFollowCursorDefault(this));
            }
        }

        if (isFullscreen || AppSettings.isKeepScreenOn(this)) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }

        if (floatingScrollBar != null) {
            floatingScrollBar.setLandscapeMode(isFullscreen);
            floatingScrollBar.applySettings();
        }
        if (floatingShortcutsBar != null) {
            floatingShortcutsBar.setLandscapeMode(isFullscreen);
            floatingShortcutsBar.applySettings();
        }
        updateScrollControlsVisibility();
    }

    private void updateScrollControlsVisibility() {
        String scrollMode = AppSettings.getScrollControlMode(this);
        boolean showBottomArrows = AppSettings.SCROLL_MODE_BUTTONS.equals(scrollMode)
                || AppSettings.SCROLL_MODE_BOTH.equals(scrollMode);
        boolean showSlider = (AppSettings.SCROLL_MODE_SLIDER.equals(scrollMode)
                || AppSettings.SCROLL_MODE_BOTH.equals(scrollMode))
                && (!isFullscreen || AppSettings.isScrollSliderShowFullscreen(this));

        int arrowsVisibility = showBottomArrows ? View.VISIBLE : View.GONE;
        if (btnScrollUp != null) btnScrollUp.setVisibility(arrowsVisibility);
        if (btnScrollDown != null) btnScrollDown.setVisibility(arrowsVisibility);
        if (btnDoubleClick != null) {
            ViewGroup.LayoutParams lp = btnDoubleClick.getLayoutParams();
            if (lp instanceof ViewGroup.MarginLayoutParams) {
                ((ViewGroup.MarginLayoutParams) lp).setMarginEnd(showBottomArrows ? dpToPx(4) : 0);
                btnDoubleClick.setLayoutParams(lp);
            }
        }
        if (floatingScrollBar != null) {
            floatingScrollBar.showIfNeeded(showSlider);
        }
        if (floatingShortcutsBar != null) {
            floatingShortcutsBar.showIfNeeded(AppSettings.isShowShortcutsBar(this));
        }
    }

    private void applyStartupMonitorMode() {
        String mode = AppSettings.getDefaultMonitorMode(this);
        int targetIndex = currentMonitorIndex;

        if (AppSettings.MONITOR_MODE_SPAN.equals(mode)) {
            targetIndex = (monitorCount > 1) ? -1 : 0;
        } else if (AppSettings.MONITOR_MODE_LAST.equals(mode)) {
            int lastIdx = AppSettings.getLastMonitorIndex(this);
            if (lastIdx == -1 && monitorCount > 1) {
                targetIndex = -1;
            } else if (lastIdx >= 0 && lastIdx < monitorCount) {
                targetIndex = lastIdx;
            } else {
                targetIndex = (primaryMonitorIndex >= 0 && primaryMonitorIndex < monitorCount) ? primaryMonitorIndex : 0;
            }
        } else {
            String singlePref = AppSettings.getDefaultSingleMonitor(this);
            if (AppSettings.SINGLE_MONITOR_FIRST.equals(singlePref)) {
                targetIndex = 0;
            } else if (AppSettings.SINGLE_MONITOR_LAST.equals(singlePref)) {
                int lastSep = AppSettings.getLastSeparateMonitorIndex(this);
                targetIndex = (lastSep >= 0 && lastSep < monitorCount) ? lastSep : primaryMonitorIndex;
            } else {
                targetIndex = (primaryMonitorIndex >= 0 && primaryMonitorIndex < monitorCount) ? primaryMonitorIndex : 0;
            }
        }

        if (targetIndex < -1 || targetIndex >= monitorCount) {
            targetIndex = 0;
        }

        if (touchpadView != null && !isFullscreen) {
            if (targetIndex == -1) {
                touchpadView.prepareForSpanMode(AppSettings.getSpanInitialZoom(this), AppSettings.isFollowCursorDefault(this));
            } else {
                touchpadView.prepareForSingleMode(AppSettings.getSingleInitialZoom(this), AppSettings.isFollowCursorDefault(this));
            }
        }

        if (targetIndex != currentMonitorIndex) {
            switchToMonitor(targetIndex);
        } else {
            AppSettings.setLastMonitorIndex(this, targetIndex);
            if (targetIndex >= 0) {
                AppSettings.setLastSeparateMonitorIndex(this, targetIndex);
            }
            updateMonitorButtonsUI();
        }
    }

    private void handleMonitorsInfo(JsonObject json) {
        if (json == null) return;
        runOnUiThread(() -> {
            try {
                if (json.has("count")) {
                    monitorCount = Math.max(1, json.get("count").getAsInt());
                }
                if (json.has("active")) {
                    currentMonitorIndex = json.get("active").getAsInt();
                    if (currentMonitorIndex >= 0) {
                        lastSeparateMonitorIndex = currentMonitorIndex;
                    }
                }
                monitorNames.clear();
                monitorDisplayNumbers.clear();
                primaryMonitorIndex = 0;
                int refW = 1920;
                int refH = 1080;
                boolean refSet = false;
                if (json.has("monitors") && json.get("monitors").isJsonArray()) {
                    int i = 0;
                    for (JsonElement el : json.getAsJsonArray("monitors")) {
                        JsonObject m = el.getAsJsonObject();
                        int dispNum = m.has("displayNumber") ? m.get("displayNumber").getAsInt() : (i + 1);
                        monitorDisplayNumbers.add(dispNum);
                        String name = m.has("name") ? m.get("name").getAsString() : ("Monitor " + dispNum);
                        int mw = m.has("w") ? m.get("w").getAsInt() : 0;
                        int mh = m.has("h") ? m.get("h").getAsInt() : 0;
                        if (mw > 0 && mh > 0) {
                            name += " (" + mw + "x" + mh + ")";
                            if (!refSet) {
                                refW = mw;
                                refH = mh;
                                refSet = true;
                            }
                        }
                        if (m.has("primary") && m.get("primary").getAsBoolean()) {
                            primaryMonitorIndex = i;
                            if (mw > 0 && mh > 0) {
                                refW = mw;
                                refH = mh;
                                refSet = true;
                            }
                        }
                        monitorNames.add(name);
                        i++;
                    }
                }
                if (touchpadView != null) {
                    touchpadView.setSingleMonitorReferenceSize(refW, refH);
                }
                if (!hasAppliedStartupMonitorMode) {
                    hasAppliedStartupMonitorMode = true;
                    applyStartupMonitorMode();
                } else {
                    updateMonitorButtonsUI();
                }
            } catch (Exception ignored) {}
        });
    }

    private void updateMonitorButtonsUI() {
        runOnUiThread(() -> {
            boolean isSpan = (currentMonitorIndex == -1);
            String selectorText;
            if (isSpan) {
                selectorText = getString(R.string.monitor_span_label);
            } else {
                int dispNum = (currentMonitorIndex >= 0 && currentMonitorIndex < monitorDisplayNumbers.size())
                        ? monitorDisplayNumbers.get(currentMonitorIndex)
                        : (currentMonitorIndex + 1);
                selectorText = getString(R.string.monitor_single_format, dispNum);
            }

            if (btnMonitorSelector != null) {
                btnMonitorSelector.setText(selectorText);
            }
            if (btnFullscreenMonitor != null) {
                btnFullscreenMonitor.setText(selectorText);
            }

            String modeText = isSpan ? getString(R.string.monitor_mode_span) : getString(R.string.monitor_mode_single);
            int modeVisibility = (monitorCount > 1 || isSpan) ? View.VISIBLE : View.GONE;

            if (btnMonitorMode != null) {
                btnMonitorMode.setText(modeText);
                btnMonitorMode.setVisibility(modeVisibility);
            }
            if (dividerMonitorMode != null) {
                dividerMonitorMode.setVisibility(modeVisibility);
            }
            if (btnFullscreenMonitorMode != null) {
                btnFullscreenMonitorMode.setText(modeText);
                btnFullscreenMonitorMode.setVisibility(modeVisibility);
            }
        });
    }

    private void toggleMonitorMode() {
        if (monitorCount <= 1 && currentMonitorIndex != -1) {
            webSocketManager.sendGetMonitors();
            return;
        }
        if (currentMonitorIndex == -1) {
            int target = (lastSeparateMonitorIndex >= 0 && lastSeparateMonitorIndex < monitorCount) ? lastSeparateMonitorIndex : 0;
            switchToMonitor(target);
        } else {
            lastSeparateMonitorIndex = currentMonitorIndex;
            switchToMonitor(-1);
        }
    }

    private void cycleOrSelectMonitor() {
        if (monitorCount <= 1 && currentMonitorIndex != -1) {
            webSocketManager.sendGetMonitors();
            return;
        }
        if (currentMonitorIndex == -1) {
            int target = (lastSeparateMonitorIndex >= 0 && lastSeparateMonitorIndex < monitorCount) ? lastSeparateMonitorIndex : 0;
            switchToMonitor(target);
            return;
        }
        int nextMonitor = (currentMonitorIndex + 1) % monitorCount;
        switchToMonitor(nextMonitor);
    }

    private void switchToMonitor(int index) {
        currentMonitorIndex = index;
        AppSettings.setLastMonitorIndex(this, index);
        if (index >= 0) {
            lastSeparateMonitorIndex = index;
            AppSettings.setLastSeparateMonitorIndex(this, index);
        }
        webSocketManager.sendSelectMonitor(index);
        updateMonitorButtonsUI();
        if (touchpadView != null) {
            if (index == -1) {
                if (isFullscreen) {
                    touchpadView.resyncCursorToNextFrame();
                } else {
                    touchpadView.prepareForSpanMode(AppSettings.getSpanInitialZoom(this), AppSettings.isFollowCursorDefault(this));
                }
            } else {
                touchpadView.resyncCursorFromServer();
            }
        }
    }

    private void showMonitorSelectionDialog() {
        if (monitorCount <= 1 && monitorNames.isEmpty() && currentMonitorIndex != -1) {
            webSocketManager.sendGetMonitors();
            return;
        }

        int totalItems = monitorCount + (monitorCount > 1 || currentMonitorIndex == -1 ? 1 : 0);
        String[] items = new String[totalItems];
        for (int i = 0; i < monitorCount; i++) {
            String name = (i < monitorNames.size()) ? monitorNames.get(i) : ("Monitor " + (i + 1));
            items[i] = (i == currentMonitorIndex ? "✓ " : "   ") + name;
        }
        if (totalItems > monitorCount) {
            items[monitorCount] = (currentMonitorIndex == -1 ? "✓ " : "   ") + getString(R.string.monitor_span_item);
        }

        new AlertDialog.Builder(this)
                .setTitle(R.string.dialog_select_monitor_title)
                .setItems(items, (dialog, which) -> {
                    if (which < monitorCount) {
                        switchToMonitor(which);
                    } else {
                        switchToMonitor(-1);
                    }
                })
                .setNegativeButton(R.string.btn_close, null)
                .show();
    }

    private void updateConnectionUi(boolean connected) {
        runOnUiThread(() -> {
            if (connected) {
                viewStatusDot.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(this, R.color.accent_emerald)));
                txtDeviceStatus.setText(R.string.status_connected);
                txtDeviceStatus.setTextColor(ContextCompat.getColor(this, R.color.accent_emerald));
            } else {
                viewStatusDot.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(this, R.color.accent_coral)));
                txtDeviceStatus.setText(R.string.status_disconnected);
                txtDeviceStatus.setTextColor(ContextCompat.getColor(this, R.color.accent_coral));
            }
        });
    }

    private String getSavedPinForDevice(Device device) {
        if (device == null || device.getHost() == null) return null;
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        return prefs.getString("pref_device_pin_" + device.getHost(), null);
    }

    private void savePinForDevice(Device device, String pin, boolean remember) {
        if (device == null || device.getHost() == null) return;
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        SharedPreferences.Editor editor = prefs.edit();
        if (remember && pin != null && !pin.isEmpty()) {
            editor.putString("pref_device_pin_" + device.getHost(), pin);
        } else {
            editor.remove("pref_device_pin_" + device.getHost());
        }
        editor.apply();
    }

    private void promptForPin(Device device, boolean isInvalidPrevious) {
        if (device == null || isFinishing() || isDestroyed()) return;
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_pin_entry, null);
        TextView txtError = view.findViewById(R.id.txtPinError);
        EditText editPin = view.findViewById(R.id.editDevicePin);
        CheckBox chkRemember = view.findViewById(R.id.chkRememberPin);

        if (isInvalidPrevious) {
            txtError.setVisibility(View.VISIBLE);
        } else {
            txtError.setVisibility(View.GONE);
        }

        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(getString(R.string.pin_dialog_title, device.getDeviceName()))
                .setView(view)
                .setPositiveButton(R.string.action_connect, (dialog, which) -> {
                    String enteredPin = editPin.getText() != null ? editPin.getText().toString().trim() : "";
                    savePinForDevice(device, enteredPin, chkRemember.isChecked());
                    webSocketManager.connect(device, enteredPin, true);
                })
                .setNegativeButton(R.string.action_cancel, (dialog, which) -> {
                    txtDeviceStatus.setText(R.string.status_disconnected);
                    txtDeviceStatus.setTextColor(ContextCompat.getColor(MainActivity.this, R.color.accent_coral));
                    viewStatusDot.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(MainActivity.this, R.color.accent_coral)));
                })
                .setCancelable(false)
                .show();
    }

    private void selectDevice(Device device) {
        if (device == null) return;
        this.currentDevice = device;
        txtDeviceName.setText(device.getDeviceName());
        txtDeviceStatus.setText(R.string.status_connecting);
        txtDeviceStatus.setTextColor(ContextCompat.getColor(this, R.color.accent_amber));
        viewStatusDot.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(this, R.color.accent_amber)));

        AppLogger.i("MainActivity", "Selected device: " + device.getDeviceName() + " (" + device.getHost() + ":" + device.getPort() + ")");

        // Save last connected host and port
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                .putString(KEY_LAST_DEVICE_HOST, device.getHost() + ":" + device.getPort())
                .apply();

        String savedPin = getSavedPinForDevice(device);
        if (device.hasPin() && (savedPin == null || savedPin.isEmpty())) {
            promptForPin(device, false);
        } else {
            webSocketManager.connect(device, savedPin, true);
        }
    }

    private void startUdpDiscovery(boolean forceFresh) {
        if (!webSocketManager.isConnected()) {
            txtDeviceStatus.setText(R.string.status_searching);
            txtDeviceStatus.setTextColor(ContextCompat.getColor(this, R.color.accent_amber));
            viewStatusDot.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(this, R.color.accent_amber)));
        }
        AppLogger.i("MainActivity", "Triggering discovery scan (forceFresh: " + forceFresh + ")");

        if (forceFresh) {
            // Keep user-added remote devices, but refresh LAN discovered ones
            List<Device> preserved = new ArrayList<>();
            for (Device d : knownDevices) {
                if (d.isRemote()) preserved.add(d);
            }
            knownDevices.clear();
            knownDevices.addAll(preserved);
            if (deviceDialog != null && deviceDialog.isShowing()) {
                deviceDialog.updateDevices(knownDevices);
                deviceDialog.setStatusText("Scanning LAN via UDP 5051...");
            }
        }

        udpDiscovery.startDiscovery(3500, new UdpDiscovery.DiscoveryCallback() {
            @Override
            public void onDeviceFound(Device device) {
                boolean exists = false;
                for (int i = 0; i < knownDevices.size(); i++) {
                    if (knownDevices.get(i).getHost().equals(device.getHost())) {
                        knownDevices.set(i, device);
                        exists = true;
                        break;
                    }
                }
                if (!exists) {
                    knownDevices.add(device);
                }
                saveKnownDevices();

                if (deviceDialog != null && deviceDialog.isShowing()) {
                    deviceDialog.updateDevices(knownDevices);
                }

                // If not currently connected, auto-connect to discovered PC
                if (!webSocketManager.isConnected() && !webSocketManager.isConnecting()) {
                    selectDevice(device);
                }
            }

            @Override
            public void onDiscoveryFinished() {
                if (deviceDialog != null && deviceDialog.isShowing()) {
                    deviceDialog.setStatusText("Scan finished (" + knownDevices.size() + " devices found)");
                }
                runOnUiThread(() -> {
                    if (webSocketManager.isConnected()) {
                        updateConnectionUi(true);
                    } else if (webSocketManager.isConnecting()) {
                        txtDeviceStatus.setText(R.string.status_connecting);
                        txtDeviceStatus.setTextColor(ContextCompat.getColor(MainActivity.this, R.color.accent_amber));
                        viewStatusDot.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(MainActivity.this, R.color.accent_amber)));
                    } else {
                        updateConnectionUi(false);
                        if (currentDevice == null && !knownDevices.isEmpty()) {
                            selectDevice(knownDevices.get(0));
                        }
                    }
                });
            }
        });
    }

    private void startUdpDiscovery() {
        startUdpDiscovery(false);
    }

    private void showDeviceManagerDialog() {
        deviceDialog = new DeviceManagerDialog(this, knownDevices, new DeviceManagerDialog.OnDeviceSelectedListener() {
            @Override
            public void onDeviceSelected(Device device) {
                selectDevice(device);
            }

            @Override
            public void onDeviceDeleted(Device device) {
                knownDevices.remove(device);
                saveKnownDevices();
                AppLogger.i("MainActivity", "Deleted device: " + device.getHost() + ":" + device.getPort());
                if (currentDevice != null && currentDevice.getHost().equals(device.getHost())) {
                    webSocketManager.disconnect();
                    currentDevice = null;
                    txtDeviceName.setText(R.string.no_device_selected);
                    updateConnectionUi(false);
                }
            }

            @Override
            public void onDeviceRenamed(Device device, String newName) {
                device.setDeviceName(newName);
                saveKnownDevices();
                if (currentDevice != null && currentDevice.getHost().equals(device.getHost()) && currentDevice.getPort() == device.getPort()) {
                    currentDevice.setDeviceName(newName);
                    txtDeviceName.setText(newName);
                }
                Toast.makeText(MainActivity.this, getString(R.string.toast_device_renamed, newName), Toast.LENGTH_SHORT).show();
                renameDeviceOnPc(device, newName);
            }

            @Override
            public void onAddCustomDevice(Device device) {
                for (int i = knownDevices.size() - 1; i >= 0; i--) {
                    Device d = knownDevices.get(i);
                    if (d.getHost().equals(device.getHost()) && d.getPort() == device.getPort()) {
                        knownDevices.remove(i);
                    }
                }
                knownDevices.add(0, device);
                saveKnownDevices();
                AppLogger.i("MainActivity", "Added custom device: " + device.getHost() + ":" + device.getPort());
                selectDevice(device);
            }

            @Override
            public void onForceRescan() {
                startUdpDiscovery(true);
            }

            @Override
            public void onOpenLogs() {
                showLogViewerDialog();
            }
        });
        deviceDialog.show();
    }

    private void renameDeviceOnPc(Device device, String newName) {
        if (device == null || newName == null) return;
        if (webSocketManager.isConnected() && currentDevice != null && currentDevice.getHost().equals(device.getHost())) {
            webSocketManager.sendSetDeviceName(newName);
        }
        new Thread(() -> {
            try {
                okhttp3.MediaType JSON = okhttp3.MediaType.parse("application/json; charset=utf-8");
                JsonObject bodyJson = new JsonObject();
                bodyJson.addProperty("name", newName);
                okhttp3.RequestBody body = okhttp3.RequestBody.create(bodyJson.toString(), JSON);
                okhttp3.Request.Builder reqBuilder = new okhttp3.Request.Builder()
                        .url(device.getHttpUrl() + "/api/device/name")
                        .post(body);
                String pin = getSavedPinForDevice(device);
                if (pin != null && !pin.isEmpty()) {
                    reqBuilder.addHeader("x-pin", pin);
                }
                okhttp3.Request request = reqBuilder.build();
                new okhttp3.OkHttpClient().newCall(request).execute();
            } catch (Exception e) {
                AppLogger.e("MainActivity", "Failed to update device name on PC", e);
            }
        }).start();
    }

    private void showLogViewerDialog() {
        String serverUrl = currentDevice != null ? currentDevice.getHttpUrl() : "http://192.168.1.33:5050";
        LogViewerDialog dialog = new LogViewerDialog(this, serverUrl);
        dialog.show();
    }

    private void loadSavedDevices() {
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        currentFps = prefs.getInt(KEY_SCREEN_FPS, 30);
        updateFpsUi();

        String json = prefs.getString(KEY_SAVED_DEVICES, null);
        if (json != null) {
            try {
                Type listType = new TypeToken<List<Device>>() {}.getType();
                List<Device> list = gson.fromJson(json, listType);
                if (list != null) {
                    knownDevices.addAll(list);
                }
            } catch (Exception ignored) {}
        }

        String lastHost = prefs.getString(KEY_LAST_DEVICE_HOST, null);
        if (lastHost != null) {
            for (Device d : knownDevices) {
                String key = d.getHost() + ":" + d.getPort();
                if (key.equals(lastHost) || d.getHost().equals(lastHost)) {
                    selectDevice(d);
                    break;
                }
            }
        }
    }

    private void saveKnownDevices() {
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                .putString(KEY_SAVED_DEVICES, gson.toJson(knownDevices))
                .apply();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && layoutTypingInput != null && layoutTypingInput.getVisibility() == View.VISIBLE
                && editTypingText != null && !editTypingText.hasFocus()) {
            editTypingText.requestFocus();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        isAppInForeground = true;
        if (backPressedCallback != null) {
            backPressedCallback.setEnabled(true);
        }
        updateFpsUi();
        resetFabKeyboardFade();
        updateScrollControlsVisibility();
        if (btnExpandScreenControls != null && btnExpandScreenControls.getVisibility() == View.VISIBLE && !isFullscreen) {
            resetExpandScreenControlsFade();
        }

        if (isFullscreen) {
            WindowInsetsControllerCompat insetsController = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
            if (insetsController != null) {
                insetsController.hide(WindowInsetsCompat.Type.systemBars());
                insetsController.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        }

        if (currentDevice != null) {
            if (!webSocketManager.isConnected()) {
                selectDevice(currentDevice);
            } else if (isScreenMode) {
                webSocketManager.startScreenStream();
                webSocketManager.sendScreenFps(currentFps);
            }
        } else {
            // Restore from SharedPreferences
            SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
            String lastHost = prefs.getString(KEY_LAST_DEVICE_HOST, null);
            Device found = null;
            if (lastHost != null) {
                for (Device d : knownDevices) {
                    String key = d.getHost() + ":" + d.getPort();
                    if (key.equals(lastHost) || d.getHost().equals(lastHost)) {
                        found = d;
                        break;
                    }
                }
            }
            if (found != null) {
                selectDevice(found);
            } else if (!knownDevices.isEmpty()) {
                selectDevice(knownDevices.get(0));
            } else {
                startUdpDiscovery(true);
            }
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        isAppInForeground = false;
        handler.removeCallbacks(reconnectRunnable);
        handler.removeCallbacks(fadeFabKeyboardRunnable);
        handler.removeCallbacks(fadeExpandScreenControlsRunnable);
        handler.removeCallbacks(fadeFullscreenControlsRunnable);
        if (isScreenMode && webSocketManager.isConnected()) {
            webSocketManager.stopScreenStream();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacks(hideClipboardBannerRunnable);
        handler.removeCallbacks(hudPingRunnable);
        handler.removeCallbacks(localHudTickRunnable);
        if (floatingScrollBar != null) {
            floatingScrollBar.cleanup();
        }
        if (floatingShortcutsBar != null) {
            floatingShortcutsBar.cleanup();
        }
        if (h264PlayerView != null) {
            h264PlayerView.release();
        }
        keyRepeatHandler.removeCallbacksAndMessages(null);
        udpDiscovery.stop();
        webSocketManager.disconnect();
        try {
            frameDecoderExecutor.shutdown();
        } catch (Exception ignored) {}
        if (screenCanvasBmp != null && !screenCanvasBmp.isRecycled()) {
            screenCanvasBmp.recycle();
        }
        screenCanvasBmp = null;
        screenCanvas = null;
        if (tileDecodeBmp != null && !tileDecodeBmp.isRecycled()) {
            tileDecodeBmp.recycle();
        }
        tileDecodeBmp = null;
    }
}
