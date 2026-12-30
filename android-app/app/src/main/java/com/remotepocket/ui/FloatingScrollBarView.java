package com.remotepocket.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.remotepocket.R;
import com.remotepocket.network.WebSocketManager;
import com.remotepocket.util.AppSettings;

public class FloatingScrollBarView extends FrameLayout {

    private static final int ARROW_SCROLL_STEP = 120;
    private static final long REPEAT_INITIAL_DELAY_MS = 280L;
    private static final long REPEAT_INTERVAL_MS = 65L;
    private static final long COAST_INTERVAL_MS = 35L;
    private static final long AUTO_FADE_DELAY_MS = 3000L;
    private static final long LONG_PRESS_DRAG_MS = 350L;
    private static final int EDGE_MARGIN_DP = 10;
    private static final int LANDSCAPE_DEFAULT_RIGHT_OFFSET_DP = 64;

    private LinearLayout layoutExpanded;
    private FrameLayout layoutCollapsed;
    private View scrollDragHeader;
    private LinearLayout layoutArrowsTop;
    private LinearLayout layoutArrowsBottom;
    private View dividerScrollTop;
    private ImageButton btnArrowUp;
    private ImageButton btnArrowDownTop;
    private ImageButton btnArrowDownBottom;
    private TextView btnAxisToggle;
    private View scrollTrackArea;
    private View viewScrollThumb;

    private WebSocketManager webSocketManager;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private int touchSlop;

    // Runtime configuration (synced from AppSettings)
    private boolean isLandscape = false;
    private boolean isCollapsed = false;
    private int heightDp = 200;
    private int widthDp = 44;
    private float idleOpacity = 0.55f;
    private boolean autoFade = true;
    private String arrowsMode = AppSettings.SCROLL_ARROWS_TOP;
    private float scrollSensitivity = 1.2f;
    private boolean invertScroll = false;
    private boolean coastEnabled = true;
    private String coastMode = AppSettings.SCROLL_COAST_DISTANCE;
    private float coastSpeed = 1.2f;
    private boolean showAxisToggle = true;
    private boolean horizontalAxis = false;
    private boolean hapticEnabled = true;

    // Continuous scroll tracking
    private float lastTrackRawY = 0f;
    private float scrollAccumulator = 0f;
    private float thumbOffsetY = 0f;
    private boolean isScrollingTrack = false;

    // Edge coast (auto-scroll when holding near top/bottom end of track)
    private boolean isCoasting = false;
    private int coastEdgeDir = 0; // -1 = top edge, +1 = bottom edge
    private float coastEdgeFactor = 0f;
    private float coastAccumulator = 0f;
    private long coastStartTimeMs = 0L;

    // Repositioning (long-press drag) tracking
    private boolean isRepositioning = false;
    private boolean isDragCandidate = false;
    private boolean dragMovedBeyondSlop = false;
    private float dragDownRawX = 0f;
    private float dragDownRawY = 0f;
    private float dragStartViewX = 0f;
    private float dragStartViewY = 0f;

    // Arrow hold-to-repeat tracking
    private int activeRepeatDelta = 0;
    private boolean isArrowHeld = false;

    private final Runnable repeatScrollRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isArrowHeld) return;
            sendScrollStep(activeRepeatDelta);
            triggerLightHaptic();
            handler.postDelayed(this, REPEAT_INTERVAL_MS);
        }
    };

    private final Runnable coastScrollRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isScrollingTrack || !coastEnabled || coastEdgeDir == 0) {
                stopCoasting();
                return;
            }
            float curveMult;
            if (AppSettings.SCROLL_COAST_PROGRESSIVE.equals(coastMode)) {
                float holdSec = Math.max(0f, (android.os.SystemClock.uptimeMillis() - coastStartTimeMs) / 1000f);
                float timeRamp = 1.0f + Math.min(holdSec / 1.8f, 1.0f);
                curveMult = (0.25f + 1.15f * coastEdgeFactor) * timeRamp;
            } else if (AppSettings.SCROLL_COAST_CONSTANT.equals(coastMode)) {
                curveMult = 0.95f;
            } else {
                // Default: proportional purely to distance inside edge zone
                curveMult = 0.25f + 1.35f * (coastEdgeFactor * coastEdgeFactor);
            }
            float scrollDir = invertScroll ? -1f : 1f;
            float delta = coastEdgeDir * scrollDir * 28f * curveMult * coastSpeed * scrollSensitivity;
            coastAccumulator += delta;
            int step = Math.round(coastAccumulator);
            if (Math.abs(step) >= 12) {
                sendScrollStep(step);
                coastAccumulator -= step;
            }
            handler.postDelayed(this, COAST_INTERVAL_MS);
        }
    };

    private final Runnable autoFadeRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isAutoFadeEligible()) return;
            float ghostAlpha = Math.min(idleOpacity, 0.22f);
            animate().alpha(ghostAlpha).setDuration(420).start();
        }
    };

    private final Runnable startDragRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isDragCandidate || dragMovedBeyondSlop) return;
            isRepositioning = true;
            triggerStrongHaptic();
            setActiveVisualState(true);
            animate().scaleX(1.06f).scaleY(1.06f).setDuration(120).start();
        }
    };

    public FloatingScrollBarView(@NonNull Context context) {
        super(context);
        init(context);
    }

    public FloatingScrollBarView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public FloatingScrollBarView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context context) {
        LayoutInflater.from(context).inflate(R.layout.view_floating_scroll_bar, this, true);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        setClipChildren(false);
        setClipToPadding(false);

        layoutExpanded = findViewById(R.id.layoutScrollExpanded);
        layoutCollapsed = findViewById(R.id.layoutScrollCollapsed);
        scrollDragHeader = findViewById(R.id.scrollDragHeader);
        layoutArrowsTop = findViewById(R.id.layoutScrollArrowsTop);
        layoutArrowsBottom = findViewById(R.id.layoutScrollArrowsBottom);
        dividerScrollTop = findViewById(R.id.dividerScrollTop);
        btnArrowUp = findViewById(R.id.btnScrollSliderUp);
        btnArrowDownTop = findViewById(R.id.btnScrollSliderDownTop);
        btnArrowDownBottom = findViewById(R.id.btnScrollSliderDownBottom);
        btnAxisToggle = findViewById(R.id.btnScrollAxisToggle);
        scrollTrackArea = findViewById(R.id.scrollTrackArea);
        viewScrollThumb = findViewById(R.id.viewScrollThumb);

        setupTouchListeners();
    }

    public void setWebSocketManager(WebSocketManager webSocketManager) {
        this.webSocketManager = webSocketManager;
    }

    public void setLandscapeMode(boolean landscape) {
        this.isLandscape = landscape;
        post(this::applySavedOrDefaultPosition);
    }

    public void applySettings() {
        Context ctx = getContext();
        heightDp = AppSettings.getScrollSliderHeightDp(ctx);
        widthDp = AppSettings.getScrollSliderWidthDp(ctx);
        idleOpacity = Math.max(0.15f, Math.min(1.0f, AppSettings.getScrollSliderOpacity(ctx) / 100f));
        autoFade = AppSettings.isScrollSliderAutoFade(ctx);
        arrowsMode = AppSettings.getScrollSliderArrows(ctx);
        scrollSensitivity = AppSettings.getScrollSliderSensitivity(ctx);
        invertScroll = AppSettings.isScrollSliderInvert(ctx);
        coastEnabled = AppSettings.isScrollSliderCoastEnabled(ctx);
        coastMode = AppSettings.getScrollSliderCoastMode(ctx);
        coastSpeed = AppSettings.getScrollSliderCoastSpeed(ctx);
        showAxisToggle = AppSettings.isScrollSliderShowAxisToggle(ctx);
        if (!showAxisToggle) {
            horizontalAxis = false;
        }
        if (btnAxisToggle != null) {
            btnAxisToggle.setVisibility(showAxisToggle ? View.VISIBLE : View.GONE);
            updateAxisToggleUi();
        }
        isCollapsed = AppSettings.isScrollSliderCollapsed(ctx);
        hapticEnabled = AppSettings.isHapticEnabled(ctx);

        // Apply configured width and height to expanded panel
        ViewGroup.LayoutParams expandedLp = layoutExpanded.getLayoutParams();
        expandedLp.width = dpToPx(widthDp);
        expandedLp.height = dpToPx(heightDp);
        layoutExpanded.setLayoutParams(expandedLp);

        // Apply arrow placement mode
        if (AppSettings.SCROLL_ARROWS_HIDDEN.equals(arrowsMode)) {
            layoutArrowsTop.setVisibility(View.GONE);
            dividerScrollTop.setVisibility(View.GONE);
            layoutArrowsBottom.setVisibility(View.GONE);
        } else if (AppSettings.SCROLL_ARROWS_ENDS.equals(arrowsMode)) {
            layoutArrowsTop.setVisibility(View.VISIBLE);
            btnArrowUp.setVisibility(View.VISIBLE);
            btnArrowDownTop.setVisibility(View.GONE);
            dividerScrollTop.setVisibility(View.VISIBLE);
            layoutArrowsBottom.setVisibility(View.VISIBLE);
        } else {
            layoutArrowsTop.setVisibility(View.VISIBLE);
            btnArrowUp.setVisibility(View.VISIBLE);
            btnArrowDownTop.setVisibility(View.VISIBLE);
            dividerScrollTop.setVisibility(View.VISIBLE);
            layoutArrowsBottom.setVisibility(View.GONE);
        }

        // Apply collapsed/expanded state
        layoutExpanded.setVisibility(isCollapsed ? View.GONE : View.VISIBLE);
        layoutCollapsed.setVisibility(isCollapsed ? View.VISIBLE : View.GONE);

        // Reset idle opacity and fade timer
        handler.removeCallbacks(autoFadeRunnable);
        animate().cancel();
        setAlpha(idleOpacity);
        if (autoFade && getVisibility() == View.VISIBLE) {
            handler.postDelayed(autoFadeRunnable, AUTO_FADE_DELAY_MS);
        }

        post(this::applySavedOrDefaultPosition);
    }

    public void showIfNeeded(boolean shouldShow) {
        if (shouldShow) {
            setVisibility(View.VISIBLE);
            setAlpha(idleOpacity);
            scheduleAutoFade();
            post(this::applySavedOrDefaultPosition);
        } else {
            cancelAllInteractions();
            setVisibility(View.GONE);
        }
    }

    public void clampToParent() {
        post(this::applySavedOrDefaultPosition);
    }

    public void cleanup() {
        cancelAllInteractions();
        handler.removeCallbacksAndMessages(null);
    }

    private void cancelAllInteractions() {
        handler.removeCallbacks(autoFadeRunnable);
        handler.removeCallbacks(repeatScrollRunnable);
        handler.removeCallbacks(startDragRunnable);
        stopCoasting();
        isArrowHeld = false;
        isRepositioning = false;
        isDragCandidate = false;
        isScrollingTrack = false;
        setActiveVisualState(false);
        setScaleX(1.0f);
        setScaleY(1.0f);
    }

    private void updateCoastState(float localY) {
        if (!coastEnabled || !isScrollingTrack) {
            stopCoasting();
            return;
        }
        int trackH = scrollTrackArea != null ? scrollTrackArea.getHeight() : 0;
        if (trackH <= 0) {
            stopCoasting();
            return;
        }
        float edgeZonePx = Math.max(dpToPx(16), Math.min(dpToPx(44), trackH * 0.22f));
        int nextDir = 0;
        float nextFactor = 0f;
        if (localY <= edgeZonePx) {
            nextDir = -1;
            nextFactor = Math.max(0f, Math.min(1f, (edgeZonePx - localY) / edgeZonePx));
        } else if (localY >= trackH - edgeZonePx) {
            nextDir = 1;
            nextFactor = Math.max(0f, Math.min(1f, (localY - (trackH - edgeZonePx)) / edgeZonePx));
        }

        if (nextDir != 0) {
            boolean dirChanged = (nextDir != coastEdgeDir);
            coastEdgeDir = nextDir;
            coastEdgeFactor = nextFactor;
            if (!isCoasting || dirChanged) {
                isCoasting = true;
                coastStartTimeMs = android.os.SystemClock.uptimeMillis();
                coastAccumulator = 0f;
                triggerLightHaptic();
                setCoastVisualState(true);
                handler.removeCallbacks(coastScrollRunnable);
                handler.postDelayed(coastScrollRunnable, COAST_INTERVAL_MS);
            }
        } else if (isCoasting) {
            stopCoasting();
        }
    }

    private void stopCoasting() {
        handler.removeCallbacks(coastScrollRunnable);
        boolean wasCoasting = isCoasting;
        isCoasting = false;
        coastEdgeDir = 0;
        coastEdgeFactor = 0f;
        coastAccumulator = 0f;
        if (wasCoasting) {
            setCoastVisualState(false);
        }
    }

    private void setCoastVisualState(boolean coasting) {
        if (viewScrollThumb == null) return;
        if (coasting) {
            viewScrollThumb.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(getContext(), R.color.accent_cyan)));
            viewScrollThumb.animate().scaleX(1.28f).scaleY(1.08f).setDuration(110).start();
        } else {
            int tintRes = isScrollingTrack ? R.color.accent_cyan : R.color.text_secondary;
            viewScrollThumb.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(getContext(), tintRes)));
            viewScrollThumb.animate().scaleX(1.0f).scaleY(1.0f).setDuration(120).start();
        }
    }

    private boolean isAutoFadeEligible() {
        return autoFade && getVisibility() == View.VISIBLE && !isScrollingTrack && !isRepositioning && !isArrowHeld;
    }

    private void wakeFromFade() {
        handler.removeCallbacks(autoFadeRunnable);
        float activeAlpha = Math.max(idleOpacity, 0.90f);
        animate().alpha(activeAlpha).setDuration(120).start();
    }

    private void scheduleAutoFade() {
        handler.removeCallbacks(autoFadeRunnable);
        if (!autoFade) {
            animate().alpha(idleOpacity).setDuration(180).start();
            return;
        }
        animate().alpha(idleOpacity).setDuration(220).start();
        if (getVisibility() == View.VISIBLE) {
            handler.postDelayed(autoFadeRunnable, AUTO_FADE_DELAY_MS);
        }
    }

    private void setActiveVisualState(boolean active) {
        int bgRes = active ? R.drawable.bg_scroll_slider_active : R.drawable.bg_scroll_slider;
        if (layoutExpanded != null) layoutExpanded.setBackgroundResource(bgRes);
        if (layoutCollapsed != null) layoutCollapsed.setBackgroundResource(bgRes);
        if (viewScrollThumb != null) {
            int tintRes = active ? R.color.accent_cyan : R.color.text_secondary;
            viewScrollThumb.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(getContext(), tintRes)));
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private void setupTouchListeners() {
        // Header: tap to collapse, long-press to drag freely
        scrollDragHeader.setOnTouchListener((v, event) -> handleDragOrTap(event));

        // Collapsed pill: tap to expand, long-press to drag freely
        layoutCollapsed.setOnTouchListener((v, event) -> handleDragOrTap(event));

        // Arrow buttons: tap = single scroll step, hold = smooth auto-repeat
        setupArrowButton(btnArrowUp, ARROW_SCROLL_STEP);
        setupArrowButton(btnArrowDownTop, -ARROW_SCROLL_STEP);
        setupArrowButton(btnArrowDownBottom, -ARROW_SCROLL_STEP);

        if (btnAxisToggle != null) {
            btnAxisToggle.setOnClickListener(v -> {
                horizontalAxis = !horizontalAxis;
                wakeFromFade();
                triggerLightHaptic();
                updateAxisToggleUi();
                scheduleAutoFade();
            });
        }

        // Continuous scroll track
        scrollTrackArea.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    isScrollingTrack = true;
                    lastTrackRawY = event.getRawY();
                    scrollAccumulator = 0f;
                    thumbOffsetY = 0f;
                    wakeFromFade();
                    setActiveVisualState(true);
                    triggerLightHaptic();
                    v.getParent().requestDisallowInterceptTouchEvent(true);
                    return true;

                case MotionEvent.ACTION_MOVE:
                    float currentRawY = event.getRawY();
                    float deltaY = currentRawY - lastTrackRawY;
                    lastTrackRawY = currentRawY;

                    if (Math.abs(deltaY) > 0.35f) {
                        float absDelta = Math.abs(deltaY);
                        float dynamicMultiplier = (2.2f + Math.min(absDelta * 0.08f, 2.5f)) * scrollSensitivity;
                        float scrollDir = invertScroll ? -1f : 1f;
                        scrollAccumulator += deltaY * dynamicMultiplier * scrollDir;

                        int step = Math.round(scrollAccumulator);
                        if (Math.abs(step) >= 12) {
                            sendScrollStep(step);
                            scrollAccumulator -= step;
                        }

                        // Move visual thumb smoothly inside track with spring clamp
                        float maxThumbShift = Math.max(8f, (scrollTrackArea.getHeight() - viewScrollThumb.getHeight()) / 2f - dpToPx(4));
                        thumbOffsetY = Math.max(-maxThumbShift, Math.min(maxThumbShift, thumbOffsetY + deltaY * 0.65f));
                        viewScrollThumb.setTranslationY(thumbOffsetY);
                    }
                    updateCoastState(event.getY());
                    return true;

                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    isScrollingTrack = false;
                    stopCoasting();
                    scrollAccumulator = 0f;
                    thumbOffsetY = 0f;
                    viewScrollThumb.animate()
                            .translationY(0f)
                            .scaleX(1.0f)
                            .scaleY(1.0f)
                            .setDuration(180)
                            .setInterpolator(new DecelerateInterpolator())
                            .start();
                    setActiveVisualState(false);
                    scheduleAutoFade();
                    return true;
            }
            return false;
        });
    }

    private boolean handleDragOrTap(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                isDragCandidate = true;
                isRepositioning = false;
                dragMovedBeyondSlop = false;
                dragDownRawX = event.getRawX();
                dragDownRawY = event.getRawY();
                dragStartViewX = getX();
                dragStartViewY = getY();
                wakeFromFade();
                getParent().requestDisallowInterceptTouchEvent(true);
                handler.removeCallbacks(startDragRunnable);
                handler.postDelayed(startDragRunnable, LONG_PRESS_DRAG_MS);
                return true;

            case MotionEvent.ACTION_MOVE:
                float dx = event.getRawX() - dragDownRawX;
                float dy = event.getRawY() - dragDownRawY;
                if (!isRepositioning) {
                    if (Math.hypot(dx, dy) > touchSlop) {
                        dragMovedBeyondSlop = true;
                        handler.removeCallbacks(startDragRunnable);
                    }
                    return true;
                }
                moveClampedToParent(dragStartViewX + dx, dragStartViewY + dy);
                return true;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                handler.removeCallbacks(startDragRunnable);
                boolean wasRepositioning = isRepositioning;
                boolean wasTap = event.getActionMasked() == MotionEvent.ACTION_UP && !wasRepositioning && !dragMovedBeyondSlop;
                isRepositioning = false;
                isDragCandidate = false;
                dragMovedBeyondSlop = false;

                animate().scaleX(1.0f).scaleY(1.0f).setDuration(120).start();
                setActiveVisualState(false);

                if (wasRepositioning) {
                    saveCurrentPosition();
                    scheduleAutoFade();
                } else if (wasTap) {
                    triggerLightHaptic();
                    toggleCollapsed();
                } else {
                    scheduleAutoFade();
                }
                return true;
        }
        return false;
    }

    @SuppressLint("ClickableViewAccessibility")
    private void setupArrowButton(ImageButton button, int scrollDelta) {
        button.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    isArrowHeld = true;
                    activeRepeatDelta = scrollDelta;
                    wakeFromFade();
                    setActiveVisualState(true);
                    v.setPressed(true);
                    triggerLightHaptic();
                    sendScrollStep(scrollDelta);
                    handler.removeCallbacks(repeatScrollRunnable);
                    handler.postDelayed(repeatScrollRunnable, REPEAT_INITIAL_DELAY_MS);
                    v.getParent().requestDisallowInterceptTouchEvent(true);
                    return true;

                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    isArrowHeld = false;
                    handler.removeCallbacks(repeatScrollRunnable);
                    v.setPressed(false);
                    setActiveVisualState(false);
                    scheduleAutoFade();
                    return true;
            }
            return false;
        });
    }

    private void toggleCollapsed() {
        isCollapsed = !isCollapsed;
        AppSettings.setScrollSliderCollapsed(getContext(), isCollapsed);
        layoutExpanded.setVisibility(isCollapsed ? View.GONE : View.VISIBLE);
        layoutCollapsed.setVisibility(isCollapsed ? View.VISIBLE : View.GONE);
        post(() -> {
            applySavedOrDefaultPosition();
            scheduleAutoFade();
        });
    }

    private void applySavedOrDefaultPosition() {
        View parent = (View) getParent();
        if (parent == null) return;
        int parentW = parent.getWidth();
        int parentH = parent.getHeight();
        int selfW = getWidth();
        int selfH = getHeight();
        if (parentW <= 0 || parentH <= 0 || selfW <= 0 || selfH <= 0) return;

        int edgeMargin = dpToPx(EDGE_MARGIN_DP);
        float maxX = Math.max(edgeMargin, parentW - selfW - edgeMargin);
        float maxY = Math.max(edgeMargin, parentH - selfH - edgeMargin);
        float availW = Math.max(0f, maxX - edgeMargin);
        float availH = Math.max(0f, maxY - edgeMargin);

        Context ctx = getContext();
        float xFrac = isLandscape ? AppSettings.getScrollSliderPosXLand(ctx) : AppSettings.getScrollSliderPosXPort(ctx);
        float yFrac = isLandscape ? AppSettings.getScrollSliderPosYLand(ctx) : AppSettings.getScrollSliderPosYPort(ctx);

        float targetX;
        float targetY;
        if (xFrac >= 0f && yFrac >= 0f) {
            targetX = edgeMargin + Math.max(0f, Math.min(1f, xFrac)) * availW;
            targetY = edgeMargin + Math.max(0f, Math.min(1f, yFrac)) * availH;
        } else {
            int rightOffset = isLandscape ? dpToPx(LANDSCAPE_DEFAULT_RIGHT_OFFSET_DP) : edgeMargin;
            targetX = parentW - selfW - rightOffset;
            targetY = edgeMargin;
        }

        moveClampedToParent(targetX, targetY);
    }

    private void moveClampedToParent(float targetX, float targetY) {
        View parent = (View) getParent();
        if (parent == null) return;
        int parentW = parent.getWidth();
        int parentH = parent.getHeight();
        int selfW = getWidth();
        int selfH = getHeight();
        if (parentW <= 0 || parentH <= 0 || selfW <= 0 || selfH <= 0) return;

        int edgeMargin = dpToPx(EDGE_MARGIN_DP);
        float minX = Math.min(edgeMargin, Math.max(0f, (parentW - selfW) / 2f));
        float minY = Math.min(edgeMargin, Math.max(0f, (parentH - selfH) / 2f));
        float maxX = Math.max(minX, parentW - selfW - minX);
        float maxY = Math.max(minY, parentH - selfH - minY);

        setX(Math.max(minX, Math.min(maxX, targetX)));
        setY(Math.max(minY, Math.min(maxY, targetY)));
    }

    private void saveCurrentPosition() {
        View parent = (View) getParent();
        if (parent == null) return;
        int parentW = parent.getWidth();
        int parentH = parent.getHeight();
        int selfW = getWidth();
        int selfH = getHeight();
        if (parentW <= 0 || parentH <= 0 || selfW <= 0 || selfH <= 0) return;

        int edgeMargin = dpToPx(EDGE_MARGIN_DP);
        float minX = Math.min(edgeMargin, Math.max(0f, (parentW - selfW) / 2f));
        float minY = Math.min(edgeMargin, Math.max(0f, (parentH - selfH) / 2f));
        float maxX = Math.max(minX, parentW - selfW - minX);
        float maxY = Math.max(minY, parentH - selfH - minY);

        float xFrac = (maxX > minX) ? Math.max(0f, Math.min(1f, (getX() - minX) / (maxX - minX))) : 1f;
        float yFrac = (maxY > minY) ? Math.max(0f, Math.min(1f, (getY() - minY) / (maxY - minY))) : 0f;

        if (isLandscape) {
            AppSettings.setScrollSliderPosLand(getContext(), xFrac, yFrac);
        } else {
            AppSettings.setScrollSliderPosPort(getContext(), xFrac, yFrac);
        }
    }

    private void updateAxisToggleUi() {
        if (btnAxisToggle == null) return;
        btnAxisToggle.setText(horizontalAxis ? R.string.scroll_axis_horizontal : R.string.scroll_axis_vertical);
        int colorRes = horizontalAxis ? R.color.accent_amber : R.color.accent_cyan;
        btnAxisToggle.setTextColor(ContextCompat.getColor(getContext(), colorRes));
    }

    private void sendScrollStep(int delta) {
        if (webSocketManager != null && webSocketManager.isConnected() && delta != 0) {
            if (horizontalAxis) {
                webSocketManager.sendMouseHorizontalScroll(-delta);
            } else {
                webSocketManager.sendMouseScroll(delta);
            }
        }
    }

    private void triggerLightHaptic() {
        if (hapticEnabled) {
            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        }
    }

    private void triggerStrongHaptic() {
        if (hapticEnabled) {
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        }
    }

    private int dpToPx(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w > 0 && h > 0 && !isRepositioning) {
            post(this::applySavedOrDefaultPosition);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        cleanup();
    }
}
