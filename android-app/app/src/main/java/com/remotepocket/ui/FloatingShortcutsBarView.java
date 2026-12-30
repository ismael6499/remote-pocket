package com.remotepocket.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.remotepocket.R;
import com.remotepocket.network.WebSocketManager;
import com.remotepocket.util.AppSettings;

public class FloatingShortcutsBarView extends FrameLayout {

    private static final long AUTO_FADE_DELAY_MS = 3200L;
    private static final long LONG_PRESS_DRAG_MS = 350L;
    private static final int EDGE_MARGIN_DP = 10;

    private LinearLayout layoutExpanded;
    private FrameLayout layoutCollapsed;
    private View dragHandle;

    private WebSocketManager webSocketManager;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private int touchSlop;

    private boolean isLandscape = false;
    private boolean isCollapsed = true;
    private boolean hapticEnabled = true;

    private boolean isRepositioning = false;
    private boolean isDragCandidate = false;
    private boolean dragMovedBeyondSlop = false;
    private float dragDownRawX = 0f;
    private float dragDownRawY = 0f;
    private float dragStartViewX = 0f;
    private float dragStartViewY = 0f;

    private final Runnable autoFadeRunnable = () -> {
        if (getVisibility() == View.VISIBLE && !isRepositioning) {
            animate().alpha(0.28f).setDuration(420).start();
        }
    };

    private final Runnable startDragRunnable = () -> {
        if (!isDragCandidate || dragMovedBeyondSlop) return;
        isRepositioning = true;
        if (hapticEnabled) performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        setActiveBg(true);
        animate().scaleX(1.05f).scaleY(1.05f).setDuration(120).start();
    };

    public FloatingShortcutsBarView(@NonNull Context context) {
        super(context);
        init(context);
    }

    public FloatingShortcutsBarView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public FloatingShortcutsBarView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context context) {
        LayoutInflater.from(context).inflate(R.layout.view_floating_shortcuts, this, true);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        layoutExpanded = findViewById(R.id.layoutShortcutsExpanded);
        layoutCollapsed = findViewById(R.id.layoutShortcutsCollapsed);
        dragHandle = findViewById(R.id.shortcutsDragHandle);

        setupListeners();
    }

    public void setWebSocketManager(WebSocketManager ws) {
        this.webSocketManager = ws;
    }

    public void setLandscapeMode(boolean landscape) {
        this.isLandscape = landscape;
        post(this::applySavedOrDefaultPosition);
    }

    public void applySettings() {
        Context ctx = getContext();
        hapticEnabled = AppSettings.isHapticEnabled(ctx);
        isCollapsed = AppSettings.isShortcutsBarCollapsed(ctx);
        layoutExpanded.setVisibility(isCollapsed ? View.GONE : View.VISIBLE);
        layoutCollapsed.setVisibility(isCollapsed ? View.VISIBLE : View.GONE);
        post(this::applySavedOrDefaultPosition);
        scheduleAutoFade();
    }

    public void showIfNeeded(boolean shouldShow) {
        if (shouldShow) {
            setVisibility(View.VISIBLE);
            setAlpha(0.75f);
            scheduleAutoFade();
            post(this::applySavedOrDefaultPosition);
        } else {
            cleanup();
            setVisibility(View.GONE);
        }
    }

    public void clampToParent() {
        post(this::applySavedOrDefaultPosition);
    }

    public void cleanup() {
        handler.removeCallbacks(autoFadeRunnable);
        handler.removeCallbacks(startDragRunnable);
        isRepositioning = false;
        isDragCandidate = false;
        setActiveBg(false);
        setScaleX(1.0f);
        setScaleY(1.0f);
    }

    private void setActiveBg(boolean active) {
        int bgRes = active ? R.drawable.bg_scroll_slider_active : R.drawable.bg_scroll_slider;
        if (layoutExpanded != null) layoutExpanded.setBackgroundResource(bgRes);
        if (layoutCollapsed != null) layoutCollapsed.setBackgroundResource(bgRes);
    }

    private void wakeFromFade() {
        handler.removeCallbacks(autoFadeRunnable);
        animate().alpha(0.95f).setDuration(120).start();
    }

    private void scheduleAutoFade() {
        handler.removeCallbacks(autoFadeRunnable);
        animate().alpha(0.75f).setDuration(200).start();
        if (getVisibility() == View.VISIBLE) {
            handler.postDelayed(autoFadeRunnable, AUTO_FADE_DELAY_MS);
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private void setupListeners() {
        dragHandle.setOnTouchListener((v, event) -> handleDragOrTap(event));
        layoutCollapsed.setOnTouchListener((v, event) -> handleDragOrTap(event));

        bindKeyButton(R.id.btnQuickEsc, "esc");
        bindKeyButton(R.id.btnQuickCopy, "ctrl+c");
        bindKeyButton(R.id.btnQuickPaste, "ctrl+v");
        bindKeyButton(R.id.btnQuickUndo, "ctrl+z");
        bindKeyButton(R.id.btnQuickAltTab, "alt+tab");
        bindKeyButton(R.id.btnQuickEnter, "enter");
    }

    private void bindKeyButton(int id, String keyCombo) {
        View btn = findViewById(id);
        if (btn == null) return;
        btn.setOnClickListener(v -> {
            wakeFromFade();
            if (hapticEnabled) v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            if (webSocketManager != null && webSocketManager.isConnected()) {
                webSocketManager.sendKeyPress(keyCombo);
            }
            scheduleAutoFade();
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
                setActiveBg(false);
                if (wasRepositioning) {
                    saveCurrentPosition();
                    scheduleAutoFade();
                } else if (wasTap) {
                    if (hapticEnabled) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    toggleCollapsed();
                } else {
                    scheduleAutoFade();
                }
                return true;
        }
        return false;
    }

    private void toggleCollapsed() {
        isCollapsed = !isCollapsed;
        AppSettings.setShortcutsBarCollapsed(getContext(), isCollapsed);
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
        float xFrac = isLandscape ? AppSettings.getShortcutsPosXLand(ctx) : AppSettings.getShortcutsPosXPort(ctx);
        float yFrac = isLandscape ? AppSettings.getShortcutsPosYLand(ctx) : AppSettings.getShortcutsPosYPort(ctx);

        float targetX = (xFrac >= 0f) ? (edgeMargin + Math.max(0f, Math.min(1f, xFrac)) * availW) : edgeMargin;
        float targetY = (yFrac >= 0f) ? (edgeMargin + Math.max(0f, Math.min(1f, yFrac)) * availH) : edgeMargin;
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

        float xFrac = (maxX > minX) ? Math.max(0f, Math.min(1f, (getX() - minX) / (maxX - minX))) : 0f;
        float yFrac = (maxY > minY) ? Math.max(0f, Math.min(1f, (getY() - minY) / (maxY - minY))) : 0f;

        if (isLandscape) {
            AppSettings.setShortcutsPosLand(getContext(), xFrac, yFrac);
        } else {
            AppSettings.setShortcutsPosPort(getContext(), xFrac, yFrac);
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
