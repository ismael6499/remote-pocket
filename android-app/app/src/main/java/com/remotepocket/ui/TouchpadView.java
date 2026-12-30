package com.remotepocket.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.AttributeSet;
import android.view.GestureDetector;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.ImageView;

import androidx.annotation.Nullable;

import com.remotepocket.network.WebSocketManager;

public class TouchpadView extends View {
    public interface OnZoomChangeListener {
        void onZoomChanged(float scale, boolean followCursor);
    }

    public interface OnViewportChangeListener {
        void onViewportChanged(boolean enabled, int x, int y, int w, int h);
    }

    private WebSocketManager webSocketManager;
    private Vibrator vibrator;
    private ImageView zoomTargetView;
    private View secondaryZoomTarget;
    private OnZoomChangeListener zoomChangeListener;
    private OnViewportChangeListener viewportChangeListener;
    private boolean smartViewportEnabled = true;
    private long lastViewportSentMs = 0L;
    private boolean lastViewportSentEnabled = false;
    private int lastSentRoiX = -1, lastSentRoiY = -1, lastSentRoiW = -1, lastSentRoiH = -1;

    // Server-reported Desktop & Cursor Coordinates
    private int curX = -1, curY = -1;
    private int scrW = 1920, scrH = 1080;
    private float singleMonitorRefW = 1920f;
    private float singleMonitorRefH = 1080f;

    // Viewport Zoom & Translation
    private float currentScale = 1.0f;
    private float currentTransX = 0f;
    private float currentTransY = 0f;
    private boolean followCursor = true;
    private boolean isScreenMode = false;

    // Personalization Settings
    private float mouseSensitivityMultiplier = 1.0f;
    private float scrollSensitivityMultiplier = 1.0f;
    private boolean invertScroll = false;
    private boolean hapticEnabled = true;
    private float defaultSingleZoom = 2.0f;
    private float defaultSpanZoomMultiplier = 1.5f;
    private boolean pendingSpanZoomInit = false;
    private boolean pendingSingleZoomInit = false;

    // Touch interaction tracking
    private float downX = 0f;
    private float downY = 0f;
    private float lastX, lastY;
    private float lastTwoFingerX;
    private float lastTwoFingerY;
    private float scrollAccumulator = 0f;
    private float hScrollAccumulator = 0f;
    private int twoFingerAxisLock = 0; // 0 = undecided, 1 = vertical, 2 = horizontal
    private float twoFingerAccumDx = 0f;
    private float twoFingerAccumDy = 0f;
    private float accumX = 0f;
    private float accumY = 0f;

    private long touchDownTime;
    private boolean isMultiTouch = false;
    private boolean hasMoved = false;
    private boolean isScaling = false;
    private boolean isTouching = false;

    // Tap, Double-Tap, Drag and Long-Press tracking
    private long lastTapTime = 0;
    private float lastTapX = 0f, lastTapY = 0f;
    private static final int DOUBLE_TAP_TIMEOUT_MS = 320;
    private static final int LONG_PRESS_TIMEOUT_MS = 450;
    private boolean isSecondTapCandidate = false;
    private boolean isTapAndDrag = false;
    private boolean isLongPressTriggered = false;

    private final Runnable longPressRunnable = new Runnable() {
        @Override
        public void run() {
            if (!hasMoved && !isMultiTouch && !isScaling && isTouching && !isTapAndDrag) {
                isLongPressTriggered = true;
                triggerHaptic(45);
                if (webSocketManager != null && webSocketManager.isConnected()) {
                    webSocketManager.sendMouseClick("right");
                    triggerClickFeedback("right");
                }
            }
        }
    };

    private static final int TAP_TIMEOUT_MS = 240;
    private static final float MOVE_SLOP = 12f;
    private static final float SENSITIVITY = 1.35f;

    private ScaleGestureDetector scaleGestureDetector;

    // Clean Windows cursor graphics (dynamic real Windows shapes + instant click feedback ring)
    private Paint paintCursorFill;
    private Paint paintCursorStroke;
    private Paint paintClickRing;
    private Paint paintBadgeFill;
    private android.graphics.Path cursorPath;
    private android.graphics.Path handPath;
    private android.graphics.RectF spinnerRect = new android.graphics.RectF();
    private String cursorShape = "arrow";
    private long clickPulseStartMs = 0L;
    private int clickPulseColor = 0xFF06B6D4;
    private boolean clickPulseIsDouble = false;
    private static final long CLICK_PULSE_DURATION_MS = 240L;
    private static final long DOUBLE_PULSE_DURATION_MS = 360L;

    public TouchpadView(Context context) {
        super(context);
        init();
    }

    public TouchpadView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public TouchpadView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        setClickable(true);
        setFocusable(true);
        setWillNotDraw(false);
        vibrator = (Vibrator) getContext().getSystemService(Context.VIBRATOR_SERVICE);

        // Classic crisp Windows cursor arrow
        paintCursorFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        paintCursorFill.setStyle(Paint.Style.FILL);
        paintCursorFill.setColor(Color.WHITE);

        paintCursorStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        paintCursorStroke.setStyle(Paint.Style.STROKE);
        paintCursorStroke.setColor(Color.BLACK);
        paintCursorStroke.setStrokeWidth(1.6f);
        paintCursorStroke.setStrokeJoin(Paint.Join.ROUND);

        paintClickRing = new Paint(Paint.ANTI_ALIAS_FLAG);
        paintClickRing.setStyle(Paint.Style.STROKE);
        paintClickRing.setStrokeWidth(getResources().getDisplayMetrics().density * 2.2f);

        paintBadgeFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        paintBadgeFill.setStyle(Paint.Style.STROKE);
        paintBadgeFill.setStrokeCap(Paint.Cap.ROUND);

        float s = getResources().getDisplayMetrics().density * 0.75f;
        cursorPath = new android.graphics.Path();
        cursorPath.moveTo(0 * s, 0 * s);
        cursorPath.lineTo(0 * s, 17 * s);
        cursorPath.lineTo(4.5f * s, 13 * s);
        cursorPath.lineTo(8 * s, 21 * s);
        cursorPath.lineTo(11 * s, 19.5f * s);
        cursorPath.lineTo(7.5f * s, 12 * s);
        cursorPath.lineTo(13 * s, 12 * s);
        cursorPath.close();

        // Crisp pointing hand cursor (tip at 0,0)
        handPath = new android.graphics.Path();
        handPath.moveTo(0 * s, 0 * s);
        handPath.lineTo(0 * s, 13 * s);
        handPath.lineTo(-3.5f * s, 9.5f * s);
        handPath.lineTo(-5.5f * s, 11.5f * s);
        handPath.lineTo(-1f * s, 18.5f * s);
        handPath.lineTo(8.5f * s, 18.5f * s);
        handPath.lineTo(10.5f * s, 12 * s);
        handPath.lineTo(10.5f * s, 7 * s);
        handPath.lineTo(8 * s, 6.5f * s);
        handPath.lineTo(8 * s, 5.5f * s);
        handPath.lineTo(5.5f * s, 5.5f * s);
        handPath.lineTo(5.5f * s, 4.5f * s);
        handPath.lineTo(3 * s, 4.5f * s);
        handPath.lineTo(3 * s, 0 * s);
        handPath.close();

        // Pinch-to-zoom updates scale and keeps cursor centered
        scaleGestureDetector = new ScaleGestureDetector(getContext(), new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScaleBegin(ScaleGestureDetector detector) {
                isScaling = true;
                return true;
            }

            @Override
            public boolean onScale(ScaleGestureDetector detector) {
                currentScale *= detector.getScaleFactor();
                currentScale = Math.max(1.0f, Math.min(currentScale, getMaxScale()));

                if (followCursor && currentScale > 1.0f) {
                    applyCenterTranslationDirect();
                } else if (zoomTargetView != null) {
                    zoomTargetView.setScaleX(currentScale);
                    zoomTargetView.setScaleY(currentScale);
                }

                notifyZoomChanged();
                invalidate();
                return true;
            }

            @Override
            public void onScaleEnd(ScaleGestureDetector detector) {
                isScaling = false;
                if (currentScale <= 1.05f) {
                    resetZoom();
                } else if (followCursor) {
                    applyCenterTranslationDirect();
                }
                notifyZoomChanged();
                invalidate();
            }
        });
    }

    public void setWebSocketManager(WebSocketManager webSocketManager) {
        this.webSocketManager = webSocketManager;
    }

    public void setZoomTarget(ImageView view) {
        this.zoomTargetView = view;
    }

    public void setSecondaryZoomTarget(View view) {
        this.secondaryZoomTarget = view;
    }

    private void applyTargetTransform(float scale, float tx, float ty, float pivotX, float pivotY) {
        if (zoomTargetView != null) {
            zoomTargetView.setPivotX(pivotX);
            zoomTargetView.setPivotY(pivotY);
            zoomTargetView.setScaleX(scale);
            zoomTargetView.setScaleY(scale);
            zoomTargetView.setTranslationX(tx);
            zoomTargetView.setTranslationY(ty);
        }
        if (secondaryZoomTarget != null) {
            secondaryZoomTarget.setPivotX(pivotX);
            secondaryZoomTarget.setPivotY(pivotY);
            secondaryZoomTarget.setScaleX(scale);
            secondaryZoomTarget.setScaleY(scale);
            secondaryZoomTarget.setTranslationX(tx);
            secondaryZoomTarget.setTranslationY(ty);
        }
    }

    public void setOnZoomChangeListener(OnZoomChangeListener listener) {
        this.zoomChangeListener = listener;
    }

    public void setOnViewportChangeListener(OnViewportChangeListener listener) {
        this.viewportChangeListener = listener;
    }

    public void setSmartViewportEnabled(boolean enabled) {
        this.smartViewportEnabled = enabled;
        notifyViewportIfNeeded(true);
    }

    public void forceNotifyViewport() {
        notifyViewportIfNeeded(true);
    }

    private void notifyViewportIfNeeded(boolean force) {
        if (viewportChangeListener == null) return;
        long now = android.os.SystemClock.uptimeMillis();
        if (!force && (now - lastViewportSentMs) < 65L) return;

        int viewW = getWidth();
        int viewH = getHeight();
        boolean shouldEnable = smartViewportEnabled && isScreenMode && currentScale > 1.2f && viewW > 0 && viewH > 0 && scrW > 0 && scrH > 0;

        if (!shouldEnable) {
            if (force || lastViewportSentEnabled) {
                lastViewportSentEnabled = false;
                lastViewportSentMs = now;
                lastSentRoiX = -1; lastSentRoiY = -1; lastSentRoiW = -1; lastSentRoiH = -1;
                viewportChangeListener.onViewportChanged(false, 0, 0, 0, 0);
            }
            return;
        }

        int[] tl = viewToDesktopCoords(0f, 0f);
        int[] br = viewToDesktopCoords(viewW, viewH);
        if (tl == null || br == null) return;

        int rawW = Math.max(64, br[0] - tl[0]);
        int rawH = Math.max(64, br[1] - tl[1]);
        int padX = Math.round(rawW * 0.18f);
        int padY = Math.round(rawH * 0.18f);

        int rx = Math.max(0, ((tl[0] - padX) / 8) * 8);
        int ry = Math.max(0, ((tl[1] - padY) / 8) * 8);
        int rRight = Math.min(scrW, ((br[0] + padX + 7) / 8) * 8);
        int rBottom = Math.min(scrH, ((br[1] + padY + 7) / 8) * 8);
        int rw = Math.max(64, rRight - rx);
        int rh = Math.max(64, rBottom - ry);

        double ratio = ((double) rw * rh) / ((double) scrW * scrH);
        if (ratio >= 0.72) {
            if (force || lastViewportSentEnabled) {
                lastViewportSentEnabled = false;
                lastViewportSentMs = now;
                lastSentRoiX = -1; lastSentRoiY = -1; lastSentRoiW = -1; lastSentRoiH = -1;
                viewportChangeListener.onViewportChanged(false, 0, 0, 0, 0);
            }
            return;
        }

        boolean movedEnough = !lastViewportSentEnabled
                || Math.abs(rx - lastSentRoiX) >= 24
                || Math.abs(ry - lastSentRoiY) >= 24
                || Math.abs(rw - lastSentRoiW) >= 24
                || Math.abs(rh - lastSentRoiH) >= 24;
        if (force || movedEnough) {
            lastViewportSentEnabled = true;
            lastViewportSentMs = now;
            lastSentRoiX = rx; lastSentRoiY = ry; lastSentRoiW = rw; lastSentRoiH = rh;
            viewportChangeListener.onViewportChanged(true, rx, ry, rw, rh);
        }
    }

    public void setScreenMode(boolean screenMode) {
        this.isScreenMode = screenMode;
        if (!screenMode) {
            resetZoom();
        } else if (!pendingSpanZoomInit && currentScale < 1.5f) {
            if (scrW > singleMonitorRefW * 1.3f && getWidth() > 0 && getHeight() > 0) {
                post(() -> {
                    applyConfiguredSpanZoom();
                    invalidate();
                });
            } else {
                currentScale = Math.max(1.0f, defaultSingleZoom);
                post(() -> {
                    if (followCursor && currentScale > 1.01f) {
                        applyCenterTranslationDirect();
                    } else if (zoomTargetView != null) {
                        zoomTargetView.setScaleX(currentScale);
                        zoomTargetView.setScaleY(currentScale);
                    }
                    invalidate();
                });
            }
        }
        notifyZoomChanged();
        invalidate();
    }

    public void setSingleMonitorReferenceSize(int w, int h) {
        if (w > 0 && h > 0) {
            this.singleMonitorRefW = w;
            this.singleMonitorRefH = h;
        }
    }

    public void setMouseSensitivity(float multiplier) {
        this.mouseSensitivityMultiplier = Math.max(0.4f, Math.min(3.0f, multiplier));
    }

    public void setScrollSensitivity(float multiplier) {
        this.scrollSensitivityMultiplier = Math.max(0.4f, Math.min(3.0f, multiplier));
    }

    public void setInvertScroll(boolean invert) {
        this.invertScroll = invert;
    }

    public void setHapticEnabled(boolean enabled) {
        this.hapticEnabled = enabled;
    }

    public void setCursorShape(String shape) {
        String next = (shape != null && !shape.isEmpty()) ? shape : "arrow";
        if (!next.equals(this.cursorShape)) {
            this.cursorShape = next;
            invalidate();
        }
    }

    public void triggerClickFeedback(String type) {
        clickPulseStartMs = android.os.SystemClock.uptimeMillis();
        clickPulseIsDouble = "double".equals(type);
        if ("right".equals(type)) {
            clickPulseColor = 0xFFF59E0B; // amber
        } else if ("middle".equals(type)) {
            clickPulseColor = 0xFF6366F1; // indigo
        } else if ("double".equals(type)) {
            clickPulseColor = 0xFF10B981; // emerald
        } else {
            clickPulseColor = 0xFF06B6D4; // cyan
        }
        postInvalidateOnAnimation();
    }

    public void setDefaultSingleZoom(float zoom) {
        this.defaultSingleZoom = Math.max(1.0f, zoom);
    }

    public void setDefaultSpanZoomMultiplier(float mult) {
        this.defaultSpanZoomMultiplier = Math.max(0f, mult);
    }

    public int getScrW() {
        return scrW;
    }

    public boolean isMultiMonitorSpanActive() {
        return scrW > singleMonitorRefW * 1.3f;
    }

    public void prepareForSpanMode(float spanZoomMult, boolean follow) {
        this.defaultSpanZoomMultiplier = Math.max(0f, spanZoomMult);
        this.followCursor = follow;
        this.pendingSingleZoomInit = false;
        this.pendingSpanZoomInit = true;
        resyncCursorToNextFrame();
        if (scrW > singleMonitorRefW * 1.3f && getWidth() > 0 && getHeight() > 0) {
            applyConfiguredSpanZoom();
            pendingSpanZoomInit = false;
        }
        notifyZoomChanged();
        invalidate();
    }

    public void prepareForSingleMode(float singleZoom, boolean follow) {
        this.defaultSingleZoom = Math.max(1.0f, singleZoom);
        this.followCursor = follow;
        this.pendingSpanZoomInit = false;
        this.pendingSingleZoomInit = true;
        resyncCursorToNextFrame();
        if (scrW <= singleMonitorRefW * 1.3f && getWidth() > 0 && getHeight() > 0) {
            currentScale = Math.max(1.0f, Math.min(this.defaultSingleZoom, getMaxScale()));
            if (followCursor && currentScale > 1.01f) {
                applyCenterTranslationDirect();
            } else if (zoomTargetView != null) {
                zoomTargetView.setTranslationX(0f);
                zoomTargetView.setTranslationY(0f);
                zoomTargetView.setScaleX(currentScale);
                zoomTargetView.setScaleY(currentScale);
            }
            pendingSingleZoomInit = false;
        }
        notifyZoomChanged();
        invalidate();
    }

    private float getSingleScreenRatio(int viewW, int viewH) {
        if (viewW > 0 && viewH > 0 && scrW > 0 && scrH > 0) {
            float singleFit = Math.min((float) viewW / singleMonitorRefW, (float) viewH / singleMonitorRefH);
            float currentFit = Math.min((float) viewW / scrW, (float) viewH / scrH);
            if (currentFit > 0) {
                return Math.max(1.0f, singleFit / currentFit);
            }
        }
        return 1.0f;
    }

    private void applyConfiguredSpanZoom() {
        int viewW = getWidth();
        int viewH = getHeight();
        if (viewW <= 0 || viewH <= 0 || scrW <= 0 || scrH <= 0) return;
        if (defaultSpanZoomMultiplier <= 0.05f) {
            currentScale = 1.0f;
            currentTransX = 0f;
            currentTransY = 0f;
            if (zoomTargetView != null) {
                zoomTargetView.setTranslationX(0f);
                zoomTargetView.setTranslationY(0f);
                zoomTargetView.setScaleX(1.0f);
                zoomTargetView.setScaleY(1.0f);
            }
        } else {
            float singleScreenRatio = getSingleScreenRatio(viewW, viewH);
            currentScale = Math.max(1.0f, Math.min(singleScreenRatio * defaultSpanZoomMultiplier, getMaxScale()));
            if (followCursor && currentScale > 1.01f) {
                applyCenterTranslationDirect();
            } else if (zoomTargetView != null) {
                zoomTargetView.setScaleX(currentScale);
                zoomTargetView.setScaleY(currentScale);
            }
        }
        notifyZoomChanged();
    }

    public void setFollowCursor(boolean follow) {
        this.followCursor = follow;
        if (follow && currentScale > 1.0f) {
            applyCenterTranslationDirect();
        }
        notifyZoomChanged();
        invalidate();
    }

    public boolean isFollowCursor() {
        return followCursor;
    }

    public void toggleFollowCursor() {
        setFollowCursor(!followCursor);
    }

    public float getCurrentScale() {
        return currentScale;
    }

    public float getMaxScale() {
        int viewW = getWidth();
        int viewH = getHeight();
        if (viewW > 0 && viewH > 0 && scrW > 0 && scrH > 0) {
            float spanFactor = getSingleScreenRatio(viewW, viewH);
            return Math.max(16.0f, spanFactor * 8.0f);
        }
        return 20.0f;
    }

    public void cycleZoomLevel() {
        float max = getMaxScale();
        int viewW = getWidth();
        int viewH = getHeight();
        float singleScreenRatio = getSingleScreenRatio(viewW, viewH);

        if (singleScreenRatio > 1.3f) {
            float step1 = 1.0f;
            float step2 = singleScreenRatio;
            float step3 = singleScreenRatio * 2.0f;
            float step4 = Math.min(max, singleScreenRatio * 4.0f);

            if (currentScale < step2 * 0.85f) {
                currentScale = step2;
            } else if (currentScale < step3 * 0.85f) {
                currentScale = step3;
            } else if (currentScale < step4 * 0.85f) {
                currentScale = step4;
            } else {
                currentScale = step1;
            }
        } else {
            if (currentScale < 1.8f) {
                currentScale = 2.5f;
            } else if (currentScale < 3.8f) {
                currentScale = 5.0f;
            } else {
                currentScale = 1.0f;
            }
        }
        applyCenterTranslationDirect();
        notifyZoomChanged();
        invalidate();
    }

    public void resetZoom() {
        currentScale = 1.0f;
        currentTransX = 0f;
        currentTransY = 0f;
        if (zoomTargetView != null) {
            zoomTargetView.setTranslationX(0f);
            zoomTargetView.setTranslationY(0f);
            zoomTargetView.setScaleX(1.0f);
            zoomTargetView.setScaleY(1.0f);
        }
        notifyZoomChanged();
        invalidate();
    }

    private void notifyZoomChanged() {
        if (zoomChangeListener != null) {
            zoomChangeListener.onZoomChanged(currentScale, followCursor);
        }
        notifyViewportIfNeeded(false);
    }

    public void onEnterFullscreenLandscape() {
        // In Fullscreen Landscape, set scale to 1.0x to fit full desktop edge-to-edge
        currentScale = 1.0f;
        currentTransX = 0f;
        currentTransY = 0f;
        if (zoomTargetView != null) {
            zoomTargetView.setTranslationX(0f);
            zoomTargetView.setTranslationY(0f);
            zoomTargetView.setScaleX(1.0f);
            zoomTargetView.setScaleY(1.0f);
        }
        notifyZoomChanged();
        invalidate();
    }

    public void onExitFullscreen() {
        if (isScreenMode) {
            post(() -> {
                if (scrW > singleMonitorRefW * 1.3f) {
                    applyConfiguredSpanZoom();
                } else {
                    currentScale = Math.max(1.0f, Math.min(defaultSingleZoom, getMaxScale()));
                    if (followCursor && currentScale > 1.01f) {
                        applyCenterTranslationDirect();
                    } else if (zoomTargetView != null) {
                        zoomTargetView.setScaleX(currentScale);
                        zoomTargetView.setScaleY(currentScale);
                    }
                    notifyZoomChanged();
                }
                invalidate();
            });
        } else {
            resetZoom();
        }
        notifyZoomChanged();
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w > 0 && h > 0) {
            if (pendingSpanZoomInit && scrW > singleMonitorRefW * 1.3f) {
                applyConfiguredSpanZoom();
                pendingSpanZoomInit = false;
            } else if (pendingSingleZoomInit && scrW <= singleMonitorRefW * 1.3f) {
                currentScale = Math.max(1.0f, Math.min(defaultSingleZoom, getMaxScale()));
                if (followCursor && currentScale > 1.01f) {
                    applyCenterTranslationDirect();
                }
                notifyZoomChanged();
                pendingSingleZoomInit = false;
            } else if (currentScale <= 1.05f) {
                currentTransX = 0f;
                currentTransY = 0f;
                if (zoomTargetView != null) {
                    zoomTargetView.setTranslationX(0f);
                    zoomTargetView.setTranslationY(0f);
                    zoomTargetView.setScaleX(1.0f);
                    zoomTargetView.setScaleY(1.0f);
                }
            } else if (followCursor) {
                applyCenterTranslationDirect();
            }
            invalidate();
        }
    }

    private int serverX = -1, serverY = -1;
    private long lastLocalMoveTime = 0;
    private static final long SERVER_SYNC_GRACE_MS = 900;

    /**
     * Forgets the local cursor so the next server frame (or touch) re-syncs with the PC's real position.
     */
    public void resyncCursorFromServer() {
        curX = scrW > 0 ? scrW / 2 : -1;
        curY = scrH > 0 ? scrH / 2 : -1;
        pendingSrvX = -1;
        pendingSrvY = -1;
        pendingSrvCount = 0;
        lastLocalMoveTime = 0;
        if (followCursor && currentScale > 1.0f && curX > 0 && curY > 0) {
            applyCenterTranslationDirect();
        }
        invalidate();
    }

    /**
     * Clears local cursor so the very next incoming server frame snaps directly to the PC's real cursor.
     */
    public void resyncCursorToNextFrame() {
        curX = -1;
        curY = -1;
        pendingSrvX = -1;
        pendingSrvY = -1;
        pendingSrvCount = 0;
        lastLocalMoveTime = 0;
        invalidate();
    }

    /**
     * Receives authoritative desktop dimensions and cursor position from PC.
     * Server frames are delayed, so they are ignored while touching and for a short grace
     * period after the last local move to avoid cursor jitter ("earthquake" effect).
     */
    private int pendingSrvX = -1, pendingSrvY = -1;
    private int pendingSrvCount = 0;
    private static final int SERVER_STABLE_FRAMES = 2;

    public void updateServerCursorPosition(int x, int y, int w, int h) {
        int oldW = this.scrW;
        int oldH = this.scrH;
        this.scrW = w > 0 ? w : this.scrW;
        this.scrH = h > 0 ? h : this.scrH;

        int viewW = getWidth();
        int viewH = getHeight();
        boolean spanDims = this.scrW > singleMonitorRefW * 1.3f;

        if (pendingSpanZoomInit && spanDims && viewW > 0 && viewH > 0) {
            this.curX = (x >= 0) ? x : this.scrW / 2;
            this.curY = (y >= 0) ? y : this.scrH / 2;
            applyConfiguredSpanZoom();
            pendingSpanZoomInit = false;
        } else if (pendingSingleZoomInit && !spanDims && viewW > 0 && viewH > 0) {
            this.curX = (x >= 0) ? x : this.scrW / 2;
            this.curY = (y >= 0) ? y : this.scrH / 2;
            currentScale = Math.max(1.0f, Math.min(defaultSingleZoom, getMaxScale()));
            if (followCursor && currentScale > 1.01f) {
                applyCenterTranslationDirect();
            } else if (zoomTargetView != null) {
                zoomTargetView.setScaleX(currentScale);
                zoomTargetView.setScaleY(currentScale);
            }
            notifyZoomChanged();
            pendingSingleZoomInit = false;
        } else if (w > 0 && h > 0 && oldW > 0 && oldH > 0 && (oldW != this.scrW || oldH != this.scrH)) {
            if (viewW > 0 && viewH > 0) {
                float oldScaleFit = Math.min((float) viewW / oldW, (float) viewH / oldH);
                float newScaleFit = Math.min((float) viewW / this.scrW, (float) viewH / this.scrH);
                if (oldScaleFit > 0 && newScaleFit > 0) {
                    float ratio = oldScaleFit / newScaleFit;
                    currentScale = Math.max(1.0f, Math.min(currentScale * ratio, getMaxScale()));
                    notifyZoomChanged();
                }
            }
        }

        // Delayed frames carry a "trail" of old positions while the cursor moves.
        // Only trust a position once it has been identical for several consecutive frames.
        if (x == pendingSrvX && y == pendingSrvY) {
            pendingSrvCount++;
        } else {
            pendingSrvX = x;
            pendingSrvY = y;
            pendingSrvCount = 1;
        }
        boolean stable = pendingSrvCount >= SERVER_STABLE_FRAMES && x >= 0 && y >= 0;
        if (stable) {
            serverX = x;
            serverY = y;
        }

        boolean inGrace = isTouching || (System.currentTimeMillis() - lastLocalMoveTime) < SERVER_SYNC_GRACE_MS;

        if (this.curX < 0 || this.curY < 0) {
            this.curX = (x >= 0) ? x : scrW / 2;
            this.curY = (y >= 0) ? y : scrH / 2;
            if (followCursor && currentScale > 1.0f) {
                applyCenterTranslationDirect();
            }
        } else if (!inGrace && stable && (Math.abs(curX - x) > 2 || Math.abs(curY - y) > 2)) {
            this.curX = x;
            this.curY = y;
            if (followCursor && currentScale > 1.05f) {
                applyCenterTranslationDirect();
            }
        }
        invalidate();
    }

    /**
     * Instantly locks viewport translation so mouse cursor is centered on phone screen (0ms latency).
     */
    public void applyCenterTranslationDirect() {
        if (zoomTargetView == null || scrW <= 0 || scrH <= 0) return;
        int viewW = getWidth();
        int viewH = getHeight();
        if (viewW <= 0 || viewH <= 0) return;

        if (currentScale <= 1.01f) {
            currentTransX = 0f;
            currentTransY = 0f;
            zoomTargetView.setTranslationX(0f);
            zoomTargetView.setTranslationY(0f);
            zoomTargetView.setScaleX(1.0f);
            zoomTargetView.setScaleY(1.0f);
            return;
        }

        float scaleFit = Math.min((float) viewW / scrW, (float) viewH / scrH);
        float renderW = scrW * scaleFit;
        float renderH = scrH * scaleFit;
        float offsetX = (viewW - renderW) / 2f;
        float offsetY = (viewH - renderH) / 2f;

        float normCurX = curX >= 0 ? curX : scrW / 2f;
        float normCurY = curY >= 0 ? curY : scrH / 2f;

        float cursorViewX = offsetX + (normCurX / (float) scrW) * renderW;
        float cursorViewY = offsetY + (normCurY / (float) scrH) * renderH;

        float targetTx = - (cursorViewX - viewW / 2f) * currentScale;
        float targetTy = - (cursorViewY - viewH / 2f) * currentScale;

        float scaledW = renderW * currentScale;
        float scaledH = renderH * currentScale;
        float limitTx = (scaledW / 2f) + (viewW * 0.45f);
        float limitTy = (scaledH / 2f) + (viewH * 0.45f);

        currentTransX = Math.max(-limitTx, Math.min(limitTx, targetTx));
        currentTransY = Math.max(-limitTy, Math.min(limitTy, targetTy));

        applyTargetTransform(currentScale, currentTransX, currentTransY, viewW / 2f, viewH / 2f);
        notifyViewportIfNeeded(false);
    }

    private void triggerHaptic(int durationMs) {
        if (!hapticEnabled) return;
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        if (vibrator != null && vibrator.hasVibrator()) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE));
            } else {
                vibrator.vibrate(durationMs);
            }
        }
    }

    /**
     * Converts a touch point on TouchpadView to the corresponding desktop pixel coordinate.
     */
    public int[] viewToDesktopCoords(float touchX, float touchY) {
        int viewW = getWidth();
        int viewH = getHeight();
        if (viewW <= 0 || viewH <= 0 || scrW <= 0 || scrH <= 0) {
            return null;
        }

        float scaleFit = Math.min((float) viewW / scrW, (float) viewH / scrH);
        float renderW = scrW * scaleFit;
        float renderH = scrH * scaleFit;
        float offsetX = (viewW - renderW) / 2f;
        float offsetY = (viewH - renderH) / 2f;

        float localX = (touchX - currentTransX - viewW / 2f) / currentScale + viewW / 2f;
        float localY = (touchY - currentTransY - viewH / 2f) / currentScale + viewH / 2f;

        int dx = Math.round((localX - offsetX) / scaleFit);
        int dy = Math.round((localY - offsetY) / scaleFit);

        dx = Math.max(0, Math.min(scrW - 1, dx));
        dy = Math.max(0, Math.min(scrH - 1, dy));

        return new int[]{dx, dy};
    }

    private float getPointerAcceleration(float deltaX, float deltaY) {
        float density = getResources().getDisplayMetrics().density;
        if (density <= 0) density = 1.0f;
        float distDp = (float) Math.hypot(deltaX, deltaY) / density;
        if (distDp <= 3.0f) {
            return 1.0f; // Micro-movements: 1:1 pixel precision
        } else if (distDp <= 15.0f) {
            return 1.0f + (distDp - 3.0f) * 0.065f; // Progressive smooth acceleration
        } else {
            float accel = 1.78f + (distDp - 15.0f) * 0.075f; // Swift flicks across screen
            return Math.min(accel, 3.5f); // Safe clamp
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (scaleGestureDetector != null && event.getPointerCount() >= 2) {
            scaleGestureDetector.onTouchEvent(event);
        }

        if (webSocketManager == null || !webSocketManager.isConnected()) {
            return super.onTouchEvent(event);
        }

        int pointerCount = event.getPointerCount();
        int action = event.getActionMasked();

        switch (action) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getX();
                downY = event.getY();
                lastX = event.getX();
                lastY = event.getY();
                accumX = 0f;
                accumY = 0f;
                touchDownTime = System.currentTimeMillis();
                hasMoved = false;
                isMultiTouch = false;
                isScaling = false;
                isTouching = true;
                isLongPressTriggered = false;

                // Initial cursor position: if not initialized, snap to the real PC position
                if (serverX >= 0 && serverY >= 0 && (curX < 0 || curY < 0)) {
                    curX = serverX;
                    curY = serverY;
                    if (followCursor && currentScale > 1.05f) {
                        applyCenterTranslationDirect();
                    }
                    invalidate();
                }

                // Safety: ensure any lingering drag state on PC is released
                if (isTapAndDrag) {
                    webSocketManager.sendMouseUp("left");
                    isTapAndDrag = false;
                }

                // Check if this touch is the second tap of a double tap (or drag)
                long timeSinceLastTap = touchDownTime - lastTapTime;
                float distFromLastTap = (float) Math.hypot(downX - lastTapX, downY - lastTapY);
                if (lastTapTime > 0 && timeSinceLastTap < DOUBLE_TAP_TIMEOUT_MS && distFromLastTap < 80f) {
                    isSecondTapCandidate = true;
                    lastTapTime = 0;
                } else {
                    isSecondTapCandidate = false;
                    removeCallbacks(longPressRunnable);
                    postDelayed(longPressRunnable, LONG_PRESS_TIMEOUT_MS);
                }
                break;

            case MotionEvent.ACTION_POINTER_DOWN:
                removeCallbacks(longPressRunnable);
                if (isTapAndDrag) {
                    webSocketManager.sendMouseUp("left");
                    isTapAndDrag = false;
                }
                lastTapTime = 0;
                isSecondTapCandidate = false;
                if (pointerCount == 2) {
                    isMultiTouch = true;
                    lastTwoFingerX = (event.getX(0) + event.getX(1)) / 2f;
                    lastTwoFingerY = (event.getY(0) + event.getY(1)) / 2f;
                    scrollAccumulator = 0f;
                    hScrollAccumulator = 0f;
                    twoFingerAxisLock = 0;
                    twoFingerAccumDx = 0f;
                    twoFingerAccumDy = 0f;
                }
                break;

            case MotionEvent.ACTION_MOVE:
                if (pointerCount == 1 && !isMultiTouch && !isScaling) {
                    float currentX = event.getX();
                    float currentY = event.getY();
                    float deltaRawX = currentX - lastX;
                    float deltaRawY = currentY - lastY;

                    float totalDistFromDown = (float) Math.hypot(currentX - downX, currentY - downY);
                    if (totalDistFromDown > MOVE_SLOP) {
                        hasMoved = true;
                        lastTapTime = 0;
                        removeCallbacks(longPressRunnable);

                        // If user tapped once and is now sliding finger on second tap: engage drag!
                        if (isSecondTapCandidate && !isTapAndDrag) {
                            isTapAndDrag = true;
                            triggerHaptic(35);
                            webSocketManager.sendMouseDown("left");
                        }
                    }

                    float accel = getPointerAcceleration(deltaRawX, deltaRawY);
                    if (isTapAndDrag) {
                        accel = Math.min(accel, 1.8f);
                    }
                    float effectiveDeltaX = deltaRawX * accel * mouseSensitivityMultiplier;
                    float effectiveDeltaY = deltaRawY * accel * mouseSensitivityMultiplier;

                    if (isScreenMode) {
                        if (currentScale > 1.05f) {
                            if (followCursor || isTapAndDrag) {
                                // Locked center cursor mode: sliding finger moves cursor relative to desktop
                                int viewW = getWidth();
                                int viewH = getHeight();
                                if (viewW > 0 && viewH > 0 && scrW > 0 && scrH > 0) {
                                    float scaleFit = Math.min((float) viewW / scrW, (float) viewH / scrH);
                                    float effectiveScale = scaleFit * currentScale;
                                    if (effectiveScale > 0) {
                                        float moveDesktopX = effectiveDeltaX / effectiveScale;
                                        float moveDesktopY = effectiveDeltaY / effectiveScale;
                                        accumX += moveDesktopX;
                                        accumY += moveDesktopY;
                                        int stepX = Math.round(accumX);
                                        int stepY = Math.round(accumY);
                                        if (stepX != 0 || stepY != 0) {
                                            accumX -= stepX;
                                            accumY -= stepY;
                                            curX = Math.max(0, Math.min(scrW - 1, (curX >= 0 ? curX : scrW / 2) + stepX));
                                            curY = Math.max(0, Math.min(scrH - 1, (curY >= 0 ? curY : scrH / 2) + stepY));
                                            webSocketManager.sendMouseAbsolute(curX, curY);
                                            lastLocalMoveTime = System.currentTimeMillis();
                                            applyCenterTranslationDirect();
                                            invalidate();
                                        }
                                    }
                                }
                            } else {
                                // Free viewport panning (when followCursor is disabled and not dragging)
                                currentTransX += deltaRawX;
                                currentTransY += deltaRawY;
                                if (zoomTargetView != null) {
                                    zoomTargetView.setTranslationX(currentTransX);
                                    zoomTargetView.setTranslationY(currentTransY);
                                }
                                if (secondaryZoomTarget != null) {
                                    secondaryZoomTarget.setTranslationX(currentTransX);
                                    secondaryZoomTarget.setTranslationY(currentTransY);
                                }
                                notifyViewportIfNeeded(false);
                                invalidate();
                            }
                        } else {
                            // Full desktop fit (scale 1.0x, e.g. Fullscreen Landscape):
                            int viewW = getWidth();
                            int viewH = getHeight();
                            if (viewW > 0 && viewH > 0 && scrW > 0 && scrH > 0) {
                                float scaleFit = Math.min((float) viewW / scrW, (float) viewH / scrH);
                                if (scaleFit > 0) {
                                    float moveDesktopX = effectiveDeltaX / scaleFit;
                                    float moveDesktopY = effectiveDeltaY / scaleFit;
                                    accumX += moveDesktopX;
                                    accumY += moveDesktopY;
                                    int stepX = Math.round(accumX);
                                    int stepY = Math.round(accumY);
                                    if (stepX != 0 || stepY != 0) {
                                        accumX -= stepX;
                                        accumY -= stepY;
                                        curX = Math.max(0, Math.min(scrW - 1, (curX >= 0 ? curX : scrW / 2) + stepX));
                                        curY = Math.max(0, Math.min(scrH - 1, (curY >= 0 ? curY : scrH / 2) + stepY));
                                        webSocketManager.sendMouseAbsolute(curX, curY);
                                        lastLocalMoveTime = System.currentTimeMillis();
                                        invalidate();
                                    }
                                }
                            }
                        }
                    } else {
                        // Classic Trackpad Mode: relative trackpad movements
                        accumX += effectiveDeltaX * SENSITIVITY;
                        accumY += effectiveDeltaY * SENSITIVITY;

                        int moveX = Math.round(accumX);
                        int moveY = Math.round(accumY);

                        if (moveX != 0 || moveY != 0) {
                            webSocketManager.sendMouseMove(moveX, moveY);
                            accumX -= moveX;
                            accumY -= moveY;
                        }
                    }

                    lastX = currentX;
                    lastY = currentY;
                } else if (pointerCount == 2 && !isScaling) {
                    // Two-finger smooth scroll with smart vertical/horizontal axis lock
                    float currentTwoFingerX = (event.getX(0) + event.getX(1)) / 2f;
                    float currentTwoFingerY = (event.getY(0) + event.getY(1)) / 2f;
                    float deltaX = currentTwoFingerX - lastTwoFingerX;
                    float deltaY = currentTwoFingerY - lastTwoFingerY;
                    lastTwoFingerX = currentTwoFingerX;
                    lastTwoFingerY = currentTwoFingerY;

                    if (twoFingerAxisLock == 0) {
                        twoFingerAccumDx += Math.abs(deltaX);
                        twoFingerAccumDy += Math.abs(deltaY);
                        if (twoFingerAccumDx > 10f || twoFingerAccumDy > 10f) {
                            twoFingerAxisLock = (twoFingerAccumDx > twoFingerAccumDy * 1.15f) ? 2 : 1;
                        }
                    }

                    if (twoFingerAxisLock == 2 && Math.abs(deltaX) > 0.5f) {
                        hasMoved = true;
                        lastTapTime = 0;
                        float absDelta = Math.abs(deltaX);
                        float dynamicMultiplier = (2.2f + Math.min(absDelta * 0.08f, 2.5f)) * scrollSensitivityMultiplier;
                        float scrollDir = invertScroll ? 1f : -1f;
                        hScrollAccumulator += deltaX * dynamicMultiplier * scrollDir;
                        int step = Math.round(hScrollAccumulator);
                        if (Math.abs(step) >= 12) {
                            webSocketManager.sendMouseHorizontalScroll(step);
                            hScrollAccumulator -= step;
                        }
                    } else if (Math.abs(deltaY) > 0.5f) {
                        hasMoved = true;
                        lastTapTime = 0;
                        float absDelta = Math.abs(deltaY);
                        float dynamicMultiplier = (2.2f + Math.min(absDelta * 0.08f, 2.5f)) * scrollSensitivityMultiplier;
                        float scrollDir = invertScroll ? -1f : 1f;
                        scrollAccumulator += deltaY * dynamicMultiplier * scrollDir;
                        int step = Math.round(scrollAccumulator);
                        if (Math.abs(step) >= 12) {
                            webSocketManager.sendMouseScroll(step);
                            scrollAccumulator -= step;
                        }
                    }
                }
                break;

            case MotionEvent.ACTION_POINTER_UP:
                scrollAccumulator = 0f;
                hScrollAccumulator = 0f;
                twoFingerAxisLock = 0;
                break;

            case MotionEvent.ACTION_UP:
                isTouching = false;
                removeCallbacks(longPressRunnable);
                scrollAccumulator = 0f;
                long duration = System.currentTimeMillis() - touchDownTime;

                if (isLongPressTriggered) {
                    isLongPressTriggered = false;
                    lastTapTime = 0;
                    isSecondTapCandidate = false;
                } else if (isTapAndDrag) {
                    // Released tap-and-drag
                    triggerHaptic(25);
                    webSocketManager.sendMouseUp("left");
                    isTapAndDrag = false;
                    lastTapTime = 0;
                    isSecondTapCandidate = false;
                } else if (!hasMoved && duration < TAP_TIMEOUT_MS && !isScaling) {
                    if (pointerCount == 3) {
                        triggerHaptic(35);
                        webSocketManager.sendMouseClick("middle");
                        triggerClickFeedback("middle");
                        lastTapTime = 0;
                        isSecondTapCandidate = false;
                    } else if (isMultiTouch || pointerCount == 2) {
                        triggerHaptic(30);
                        webSocketManager.sendMouseClick("right");
                        triggerClickFeedback("right");
                        lastTapTime = 0;
                        isSecondTapCandidate = false;
                    } else if (isSecondTapCandidate) {
                        // Clean Double Click! Triggered on exactly the second tap!
                        triggerHaptic(35);
                        webSocketManager.sendMouseDoubleClick("left");
                        triggerClickFeedback("double");
                        lastTapTime = 0;
                        isSecondTapCandidate = false;
                    } else {
                        // Instant Single Click (0ms lag!)
                        triggerHaptic(20);
                        webSocketManager.sendMouseClick("left");
                        triggerClickFeedback("left");
                        lastTapTime = System.currentTimeMillis();
                        lastTapX = downX;
                        lastTapY = downY;
                    }
                } else {
                    lastTapTime = 0;
                    isSecondTapCandidate = false;
                }

                isMultiTouch = false;
                hasMoved = false;
                isScaling = false;
                break;

            case MotionEvent.ACTION_CANCEL:
                isTouching = false;
                removeCallbacks(longPressRunnable);
                if (isTapAndDrag) {
                    webSocketManager.sendMouseUp("left");
                    isTapAndDrag = false;
                }
                lastTapTime = 0;
                isSecondTapCandidate = false;
                isMultiTouch = false;
                hasMoved = false;
                isScaling = false;
                scrollAccumulator = 0f;
                break;
        }

        return true;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        if (!isScreenMode || scrW <= 0 || scrH <= 0) {
            return;
        }

        int viewW = getWidth();
        int viewH = getHeight();
        if (viewW <= 0 || viewH <= 0) return;

        float pointerX;
        float pointerY;

        if (currentScale > 1.05f && followCursor) {
            // In centered follow mode: mouse cursor is locked at the exact center of mobile screen
            pointerX = viewW / 2f;
            pointerY = viewH / 2f;
        } else {
            float scaleFit = Math.min((float) viewW / scrW, (float) viewH / scrH);
            float renderW = scrW * scaleFit;
            float renderH = scrH * scaleFit;
            float offsetX = (viewW - renderW) / 2f;
            float offsetY = (viewH - renderH) / 2f;

            float normCurX = curX >= 0 ? curX : scrW / 2f;
            float normCurY = curY >= 0 ? curY : scrH / 2f;

            float cursorViewX = offsetX + (normCurX / (float) scrW) * renderW;
            float cursorViewY = offsetY + (normCurY / (float) scrH) * renderH;

            pointerX = viewW / 2f + (cursorViewX - viewW / 2f) * currentScale + currentTransX;
            pointerY = viewH / 2f + (cursorViewY - viewH / 2f) * currentScale + currentTransY;
        }

        // Draw instant click/tap feedback ring at pointer hotspot
        boolean needAnimFrame = false;
        if (clickPulseStartMs > 0L && pointerX >= -40 && pointerX <= viewW + 40 && pointerY >= -40 && pointerY <= viewH + 40) {
            long elapsed = android.os.SystemClock.uptimeMillis() - clickPulseStartMs;
            long totalDuration = clickPulseIsDouble ? DOUBLE_PULSE_DURATION_MS : CLICK_PULSE_DURATION_MS;
            if (elapsed >= 0 && elapsed < totalDuration) {
                float d = getResources().getDisplayMetrics().density;
                drawPulseRing(canvas, pointerX, pointerY, elapsed, CLICK_PULSE_DURATION_MS, d);
                if (clickPulseIsDouble && elapsed >= 110L) {
                    drawPulseRing(canvas, pointerX, pointerY, elapsed - 110L, CLICK_PULSE_DURATION_MS, d);
                }
                needAnimFrame = true;
            } else if (elapsed >= totalDuration) {
                clickPulseStartMs = 0L;
            }
        }

        // Draw dynamic Windows mouse cursor shape at (pointerX, pointerY)
        if (pointerX >= -30 && pointerX <= viewW + 30 && pointerY >= -30 && pointerY <= viewH + 30) {
            canvas.save();
            canvas.translate(pointerX, pointerY);
            float s = getResources().getDisplayMetrics().density * 0.75f;
            if ("ibeam".equals(cursorShape)) {
                drawIBeamCursor(canvas, s);
            } else if ("hand".equals(cursorShape)) {
                paintCursorFill.setColor(Color.WHITE);
                canvas.drawPath(handPath, paintCursorFill);
                canvas.drawPath(handPath, paintCursorStroke);
            } else if ("cross".equals(cursorShape)) {
                drawCrossCursor(canvas, s);
            } else if ("sizewe".equals(cursorShape)) {
                drawResizeArrow(canvas, s, 0f);
            } else if ("sizens".equals(cursorShape)) {
                drawResizeArrow(canvas, s, 90f);
            } else if ("sizenwse".equals(cursorShape)) {
                drawResizeArrow(canvas, s, 45f);
            } else if ("sizenesw".equals(cursorShape)) {
                drawResizeArrow(canvas, s, -45f);
            } else if ("sizeall".equals(cursorShape)) {
                drawResizeArrow(canvas, s, 0f);
                drawResizeArrow(canvas, s, 90f);
            } else if ("no".equals(cursorShape)) {
                drawNoCursor(canvas, s);
            } else if ("wait".equals(cursorShape)) {
                drawSpinnerBadge(canvas, 0f, 0f, 8f * s);
                needAnimFrame = true;
            } else {
                paintCursorFill.setColor(Color.WHITE);
                canvas.drawPath(cursorPath, paintCursorFill);
                canvas.drawPath(cursorPath, paintCursorStroke);
                if ("appstarting".equals(cursorShape)) {
                    drawSpinnerBadge(canvas, 13f * s, 5f * s, 4.8f * s);
                    needAnimFrame = true;
                }
            }
            canvas.restore();
        }

        if (needAnimFrame) {
            postInvalidateOnAnimation();
        }
    }

    private void drawPulseRing(Canvas canvas, float cx, float cy, long elapsed, long duration, float density) {
        if (elapsed < 0 || elapsed >= duration) return;
        float t = Math.min(1f, elapsed / (float) duration);
        float eased = 1f - (1f - t) * (1f - t);
        float radius = (3f + eased * 19f) * density;
        int alpha = Math.round((1f - t) * 235f);
        paintClickRing.setColor(clickPulseColor);
        paintClickRing.setAlpha(alpha);
        canvas.drawCircle(cx, cy, radius, paintClickRing);
    }

    private void drawIBeamCursor(Canvas canvas, float s) {
        float h = 10f * s;
        float cap = 3.5f * s;
        paintBadgeFill.setColor(Color.BLACK);
        paintBadgeFill.setStrokeWidth(3.6f);
        canvas.drawLine(0, -h, 0, h, paintBadgeFill);
        canvas.drawLine(-cap, -h, cap, -h, paintBadgeFill);
        canvas.drawLine(-cap, h, cap, h, paintBadgeFill);

        paintBadgeFill.setColor(Color.WHITE);
        paintBadgeFill.setStrokeWidth(1.6f);
        canvas.drawLine(0, -h, 0, h, paintBadgeFill);
        canvas.drawLine(-cap, -h, cap, -h, paintBadgeFill);
        canvas.drawLine(-cap, h, cap, h, paintBadgeFill);
    }

    private void drawCrossCursor(Canvas canvas, float s) {
        float r = 9f * s;
        paintBadgeFill.setColor(Color.BLACK);
        paintBadgeFill.setStrokeWidth(3.4f);
        canvas.drawLine(-r, 0, r, 0, paintBadgeFill);
        canvas.drawLine(0, -r, 0, r, paintBadgeFill);

        paintBadgeFill.setColor(Color.WHITE);
        paintBadgeFill.setStrokeWidth(1.5f);
        canvas.drawLine(-r, 0, r, 0, paintBadgeFill);
        canvas.drawLine(0, -r, 0, r, paintBadgeFill);
    }

    private void drawResizeArrow(Canvas canvas, float s, float angleDeg) {
        canvas.save();
        canvas.rotate(angleDeg);
        float half = 9f * s;
        float head = 3.2f * s;
        paintBadgeFill.setColor(Color.BLACK);
        paintBadgeFill.setStrokeWidth(3.6f);
        canvas.drawLine(-half, 0, half, 0, paintBadgeFill);
        canvas.drawLine(-half, 0, -half + head, -head, paintBadgeFill);
        canvas.drawLine(-half, 0, -half + head, head, paintBadgeFill);
        canvas.drawLine(half, 0, half - head, -head, paintBadgeFill);
        canvas.drawLine(half, 0, half - head, head, paintBadgeFill);

        paintBadgeFill.setColor(Color.WHITE);
        paintBadgeFill.setStrokeWidth(1.6f);
        canvas.drawLine(-half, 0, half, 0, paintBadgeFill);
        canvas.drawLine(-half, 0, -half + head, -head, paintBadgeFill);
        canvas.drawLine(-half, 0, -half + head, head, paintBadgeFill);
        canvas.drawLine(half, 0, half - head, -head, paintBadgeFill);
        canvas.drawLine(half, 0, half - head, head, paintBadgeFill);
        canvas.restore();
    }

    private void drawNoCursor(Canvas canvas, float s) {
        float r = 7.5f * s;
        paintBadgeFill.setColor(Color.BLACK);
        paintBadgeFill.setStrokeWidth(3.8f);
        canvas.drawCircle(0, 0, r, paintBadgeFill);
        canvas.drawLine(-r * 0.7f, -r * 0.7f, r * 0.7f, r * 0.7f, paintBadgeFill);

        paintBadgeFill.setColor(0xFFEF4444);
        paintBadgeFill.setStrokeWidth(2.0f);
        canvas.drawCircle(0, 0, r, paintBadgeFill);
        canvas.drawLine(-r * 0.7f, -r * 0.7f, r * 0.7f, r * 0.7f, paintBadgeFill);
    }

    private void drawSpinnerBadge(Canvas canvas, float cx, float cy, float r) {
        float sweepAngle = (android.os.SystemClock.uptimeMillis() % 900L) * 360f / 900f;
        spinnerRect.set(cx - r, cy - r, cx + r, cy + r);
        paintBadgeFill.setColor(0x880F172A);
        paintBadgeFill.setStrokeWidth(3.4f);
        canvas.drawCircle(cx, cy, r, paintBadgeFill);
        paintBadgeFill.setColor(0xFF06B6D4);
        paintBadgeFill.setStrokeWidth(2.2f);
        canvas.drawArc(spinnerRect, sweepAngle, 220f, false, paintBadgeFill);
    }

    @Override
    public void cancelLongPress() {
        super.cancelLongPress();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(longPressRunnable);
        if (isTapAndDrag && webSocketManager != null) {
            webSocketManager.sendMouseUp("left");
            isTapAndDrag = false;
        }
        lastTapTime = 0;
        isSecondTapCandidate = false;
        isTouching = false;
    }
}
