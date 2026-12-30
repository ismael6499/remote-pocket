package com.remotepocket.ui;

import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.switchmaterial.SwitchMaterial;
import com.remotepocket.R;
import com.remotepocket.util.AppSettings;

import java.util.Locale;

public class AppSettingsDialog extends Dialog {

    public interface OnSettingsChangedListener {
        void onSettingsChanged();
    }

    private final OnSettingsChangedListener listener;

    private MaterialButton btnMonitorModeSingle, btnMonitorModeSpan, btnMonitorModeLast;
    private MaterialButton btnSpanZoomFitAll, btnSpanZoom1x, btnSpanZoom15x, btnSpanZoom2x;
    private MaterialButton btnSingleTargetPrimary, btnSingleTargetFirst, btnSingleTargetLast;
    private MaterialButton btnStartupTabScreen, btnStartupTabTrackpad;
    private MaterialButton btnFps2, btnFps15, btnFps30, btnFps60;
    private MaterialButton btnCodecAuto, btnCodecMjpeg, btnCodecH264;
    private View layoutH264Bitrate;
    private MaterialButton btnBitrate2m, btnBitrate4m, btnBitrate8m, btnBitrate12m;
    private MaterialButton btnQualityAuto, btnQuality540, btnQuality720, btnQuality1080;
    private MaterialButton btnSingleZoom10, btnSingleZoom15, btnSingleZoom20, btnSingleZoom25;

    private SwitchMaterial switchFollowCursor, switchStartFullscreen, switchKeepScreenOn, switchShowPcCursor, switchProgressiveSharpness, switchSmartViewport, switchShowPerfHud, switchAutoClipboardSync, switchShowShortcutsBar;
    private SwitchMaterial switchInvertScroll, switchHaptic;
    private SeekBar seekMouseSensitivity, seekScrollSensitivity;
    private TextView txtMouseSensitivityVal, txtScrollSensitivityVal;

    private MaterialButton btnScrollModeSlider, btnScrollModeButtons, btnScrollModeBoth;
    private MaterialButton btnScrollArrowsTop, btnScrollArrowsEnds, btnScrollArrowsHidden;
    private View layoutScrollSliderSettings;
    private SwitchMaterial switchScrollFullscreen, switchScrollAxisToggle, switchScrollAutoFade, switchScrollSliderInvert, switchScrollCoast;
    private View layoutScrollCoastOptions;
    private MaterialButton btnCoastModeDistance, btnCoastModeProgressive, btnCoastModeConstant;
    private SeekBar seekScrollSliderHeight, seekScrollSliderWidth, seekScrollSliderOpacity, seekScrollSliderSpeed, seekScrollCoastSpeed;
    private TextView txtScrollSliderHeightVal, txtScrollSliderWidthVal, txtScrollSliderOpacityVal, txtScrollSliderSpeedVal, txtScrollCoastSpeedVal;

    private boolean isBindingUi = false;

    public AppSettingsDialog(@NonNull Context context, OnSettingsChangedListener listener) {
        super(context);
        this.listener = listener;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        setContentView(R.layout.dialog_app_settings);

        Window window = getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int maxHeight = (int) (getContext().getResources().getDisplayMetrics().heightPixels * 0.85f);
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, maxHeight);
            window.setGravity(Gravity.BOTTOM);
        }

        bindViews();
        loadValuesToUi();
        setupListeners();
    }

    private void bindViews() {
        btnMonitorModeSingle = findViewById(R.id.btnMonitorModeSingle);
        btnMonitorModeSpan = findViewById(R.id.btnMonitorModeSpan);
        btnMonitorModeLast = findViewById(R.id.btnMonitorModeLast);

        btnSpanZoomFitAll = findViewById(R.id.btnSpanZoomFitAll);
        btnSpanZoom1x = findViewById(R.id.btnSpanZoom1x);
        btnSpanZoom15x = findViewById(R.id.btnSpanZoom15x);
        btnSpanZoom2x = findViewById(R.id.btnSpanZoom2x);

        btnSingleTargetPrimary = findViewById(R.id.btnSingleTargetPrimary);
        btnSingleTargetFirst = findViewById(R.id.btnSingleTargetFirst);
        btnSingleTargetLast = findViewById(R.id.btnSingleTargetLast);

        btnStartupTabScreen = findViewById(R.id.btnStartupTabScreen);
        btnStartupTabTrackpad = findViewById(R.id.btnStartupTabTrackpad);

        btnFps2 = findViewById(R.id.btnFps2);
        btnFps15 = findViewById(R.id.btnFps15);
        btnFps30 = findViewById(R.id.btnFps30);
        btnFps60 = findViewById(R.id.btnFps60);

        btnCodecAuto = findViewById(R.id.btnCodecAuto);
        btnCodecMjpeg = findViewById(R.id.btnCodecMjpeg);
        btnCodecH264 = findViewById(R.id.btnCodecH264);
        layoutH264Bitrate = findViewById(R.id.layoutH264Bitrate);
        btnBitrate2m = findViewById(R.id.btnBitrate2m);
        btnBitrate4m = findViewById(R.id.btnBitrate4m);
        btnBitrate8m = findViewById(R.id.btnBitrate8m);
        btnBitrate12m = findViewById(R.id.btnBitrate12m);

        btnQualityAuto = findViewById(R.id.btnQualityAuto);
        btnQuality540 = findViewById(R.id.btnQuality540);
        btnQuality720 = findViewById(R.id.btnQuality720);
        btnQuality1080 = findViewById(R.id.btnQuality1080);

        btnSingleZoom10 = findViewById(R.id.btnSingleZoom10);
        btnSingleZoom15 = findViewById(R.id.btnSingleZoom15);
        btnSingleZoom20 = findViewById(R.id.btnSingleZoom20);
        btnSingleZoom25 = findViewById(R.id.btnSingleZoom25);

        switchFollowCursor = findViewById(R.id.switchFollowCursor);
        switchStartFullscreen = findViewById(R.id.switchStartFullscreen);
        switchKeepScreenOn = findViewById(R.id.switchKeepScreenOn);
        switchShowPcCursor = findViewById(R.id.switchShowPcCursor);
        switchProgressiveSharpness = findViewById(R.id.switchProgressiveSharpness);
        switchSmartViewport = findViewById(R.id.switchSmartViewport);
        switchShowPerfHud = findViewById(R.id.switchShowPerfHud);
        switchAutoClipboardSync = findViewById(R.id.switchAutoClipboardSync);
        switchShowShortcutsBar = findViewById(R.id.switchShowShortcutsBar);
        switchInvertScroll = findViewById(R.id.switchInvertScroll);
        switchHaptic = findViewById(R.id.switchHaptic);

        seekMouseSensitivity = findViewById(R.id.seekMouseSensitivity);
        seekScrollSensitivity = findViewById(R.id.seekScrollSensitivity);
        txtMouseSensitivityVal = findViewById(R.id.txtMouseSensitivityVal);
        txtScrollSensitivityVal = findViewById(R.id.txtScrollSensitivityVal);

        btnScrollModeSlider = findViewById(R.id.btnScrollModeSlider);
        btnScrollModeButtons = findViewById(R.id.btnScrollModeButtons);
        btnScrollModeBoth = findViewById(R.id.btnScrollModeBoth);
        layoutScrollSliderSettings = findViewById(R.id.layoutScrollSliderSettings);
        btnScrollArrowsTop = findViewById(R.id.btnScrollArrowsTop);
        btnScrollArrowsEnds = findViewById(R.id.btnScrollArrowsEnds);
        btnScrollArrowsHidden = findViewById(R.id.btnScrollArrowsHidden);
        switchScrollFullscreen = findViewById(R.id.switchScrollFullscreen);
        switchScrollAxisToggle = findViewById(R.id.switchScrollAxisToggle);
        switchScrollAutoFade = findViewById(R.id.switchScrollAutoFade);
        switchScrollSliderInvert = findViewById(R.id.switchScrollSliderInvert);
        switchScrollCoast = findViewById(R.id.switchScrollCoast);
        layoutScrollCoastOptions = findViewById(R.id.layoutScrollCoastOptions);
        btnCoastModeDistance = findViewById(R.id.btnCoastModeDistance);
        btnCoastModeProgressive = findViewById(R.id.btnCoastModeProgressive);
        btnCoastModeConstant = findViewById(R.id.btnCoastModeConstant);
        seekScrollSliderHeight = findViewById(R.id.seekScrollSliderHeight);
        seekScrollSliderWidth = findViewById(R.id.seekScrollSliderWidth);
        seekScrollSliderOpacity = findViewById(R.id.seekScrollSliderOpacity);
        seekScrollSliderSpeed = findViewById(R.id.seekScrollSliderSpeed);
        seekScrollCoastSpeed = findViewById(R.id.seekScrollCoastSpeed);
        txtScrollSliderHeightVal = findViewById(R.id.txtScrollSliderHeightVal);
        txtScrollSliderWidthVal = findViewById(R.id.txtScrollSliderWidthVal);
        txtScrollSliderOpacityVal = findViewById(R.id.txtScrollSliderOpacityVal);
        txtScrollSliderSpeedVal = findViewById(R.id.txtScrollSliderSpeedVal);
        txtScrollCoastSpeedVal = findViewById(R.id.txtScrollCoastSpeedVal);
    }

    private void loadValuesToUi() {
        isBindingUi = true;
        Context ctx = getContext();

        String monitorMode = AppSettings.getDefaultMonitorMode(ctx);
        styleOptionButton(btnMonitorModeSingle, AppSettings.MONITOR_MODE_SINGLE.equals(monitorMode), R.color.accent_indigo);
        styleOptionButton(btnMonitorModeSpan, AppSettings.MONITOR_MODE_SPAN.equals(monitorMode), R.color.accent_cyan);
        styleOptionButton(btnMonitorModeLast, AppSettings.MONITOR_MODE_LAST.equals(monitorMode), R.color.accent_indigo);

        float spanZoom = AppSettings.getSpanInitialZoom(ctx);
        styleOptionButton(btnSpanZoomFitAll, spanZoom <= 0.1f, R.color.accent_cyan);
        styleOptionButton(btnSpanZoom1x, Math.abs(spanZoom - 1.0f) < 0.1f, R.color.accent_cyan);
        styleOptionButton(btnSpanZoom15x, Math.abs(spanZoom - 1.5f) < 0.1f, R.color.accent_cyan);
        styleOptionButton(btnSpanZoom2x, spanZoom >= 1.9f, R.color.accent_cyan);

        String singleTarget = AppSettings.getDefaultSingleMonitor(ctx);
        styleOptionButton(btnSingleTargetPrimary, AppSettings.SINGLE_MONITOR_PRIMARY.equals(singleTarget), R.color.accent_indigo);
        styleOptionButton(btnSingleTargetFirst, AppSettings.SINGLE_MONITOR_FIRST.equals(singleTarget), R.color.accent_indigo);
        styleOptionButton(btnSingleTargetLast, AppSettings.SINGLE_MONITOR_LAST.equals(singleTarget), R.color.accent_indigo);

        String startupView = AppSettings.getStartupViewMode(ctx);
        styleOptionButton(btnStartupTabScreen, AppSettings.VIEW_MODE_SCREEN.equals(startupView), R.color.accent_indigo);
        styleOptionButton(btnStartupTabTrackpad, AppSettings.VIEW_MODE_TRACKPAD.equals(startupView), R.color.accent_indigo);

        int fps = AppSettings.getScreenFps(ctx);
        styleOptionButton(btnFps2, fps == 2, R.color.accent_amber);
        styleOptionButton(btnFps15, fps == 15, R.color.accent_indigo);
        styleOptionButton(btnFps30, fps == 30, R.color.accent_emerald);
        styleOptionButton(btnFps60, fps == 60, R.color.accent_cyan);

        String codec = AppSettings.getStreamCodec(ctx);
        styleOptionButton(btnCodecAuto, AppSettings.CODEC_AUTO.equals(codec), R.color.accent_cyan);
        styleOptionButton(btnCodecMjpeg, AppSettings.CODEC_MJPEG.equals(codec), R.color.accent_indigo);
        styleOptionButton(btnCodecH264, AppSettings.CODEC_H264.equals(codec), R.color.accent_emerald);
        layoutH264Bitrate.setVisibility(AppSettings.CODEC_MJPEG.equals(codec) ? View.GONE : View.VISIBLE);

        int bitrate = AppSettings.getH264BitrateKbps(ctx);
        styleOptionButton(btnBitrate2m, bitrate <= 2500, R.color.accent_amber);
        styleOptionButton(btnBitrate4m, bitrate > 2500 && bitrate <= 6000, R.color.accent_emerald);
        styleOptionButton(btnBitrate8m, bitrate > 6000 && bitrate <= 10000, R.color.accent_cyan);
        styleOptionButton(btnBitrate12m, bitrate > 10000, R.color.accent_indigo);

        String qualityMode = AppSettings.getScreenQualityMode(ctx);
        styleOptionButton(btnQualityAuto, AppSettings.QUALITY_AUTO.equals(qualityMode), R.color.accent_cyan);
        styleOptionButton(btnQuality540, AppSettings.QUALITY_540.equals(qualityMode), R.color.accent_amber);
        styleOptionButton(btnQuality720, AppSettings.QUALITY_720.equals(qualityMode), R.color.accent_emerald);
        styleOptionButton(btnQuality1080, AppSettings.QUALITY_1080.equals(qualityMode), R.color.accent_indigo);

        switchShowPcCursor.setChecked(AppSettings.isShowPcCursor(ctx));
        switchProgressiveSharpness.setChecked(AppSettings.isProgressiveSharpness(ctx));
        switchSmartViewport.setChecked(AppSettings.isSmartViewport(ctx));
        switchShowPerfHud.setChecked(AppSettings.isShowPerfHud(ctx));
        switchAutoClipboardSync.setChecked(AppSettings.isAutoClipboardSync(ctx));
        switchShowShortcutsBar.setChecked(AppSettings.isShowShortcutsBar(ctx));

        float singleZoom = AppSettings.getSingleInitialZoom(ctx);
        styleOptionButton(btnSingleZoom10, singleZoom <= 1.1f, R.color.accent_emerald);
        styleOptionButton(btnSingleZoom15, Math.abs(singleZoom - 1.5f) < 0.1f, R.color.accent_emerald);
        styleOptionButton(btnSingleZoom20, Math.abs(singleZoom - 2.0f) < 0.1f, R.color.accent_emerald);
        styleOptionButton(btnSingleZoom25, singleZoom >= 2.4f, R.color.accent_emerald);

        switchFollowCursor.setChecked(AppSettings.isFollowCursorDefault(ctx));
        switchStartFullscreen.setChecked(AppSettings.isStartFullscreen(ctx));
        switchKeepScreenOn.setChecked(AppSettings.isKeepScreenOn(ctx));
        switchInvertScroll.setChecked(AppSettings.isInvertScroll(ctx));
        switchHaptic.setChecked(AppSettings.isHapticEnabled(ctx));

        float mouseSens = AppSettings.getMouseSensitivity(ctx);
        int mouseProgress = Math.max(0, Math.min(20, Math.round((mouseSens - 0.5f) / 0.1f)));
        seekMouseSensitivity.setProgress(mouseProgress);
        txtMouseSensitivityVal.setText(String.format(Locale.US, "%.1fx", 0.5f + mouseProgress * 0.1f));

        float scrollSens = AppSettings.getScrollSensitivity(ctx);
        int scrollProgress = Math.max(0, Math.min(20, Math.round((scrollSens - 0.5f) / 0.1f)));
        seekScrollSensitivity.setProgress(scrollProgress);
        txtScrollSensitivityVal.setText(String.format(Locale.US, "%.1fx", 0.5f + scrollProgress * 0.1f));

        String scrollMode = AppSettings.getScrollControlMode(ctx);
        styleOptionButton(btnScrollModeSlider, AppSettings.SCROLL_MODE_SLIDER.equals(scrollMode), R.color.accent_cyan);
        styleOptionButton(btnScrollModeButtons, AppSettings.SCROLL_MODE_BUTTONS.equals(scrollMode), R.color.accent_indigo);
        styleOptionButton(btnScrollModeBoth, AppSettings.SCROLL_MODE_BOTH.equals(scrollMode), R.color.accent_emerald);

        boolean showSliderOpts = !AppSettings.SCROLL_MODE_BUTTONS.equals(scrollMode);
        layoutScrollSliderSettings.setVisibility(showSliderOpts ? View.VISIBLE : View.GONE);

        String arrowsMode = AppSettings.getScrollSliderArrows(ctx);
        styleOptionButton(btnScrollArrowsTop, AppSettings.SCROLL_ARROWS_TOP.equals(arrowsMode), R.color.accent_cyan);
        styleOptionButton(btnScrollArrowsEnds, AppSettings.SCROLL_ARROWS_ENDS.equals(arrowsMode), R.color.accent_cyan);
        styleOptionButton(btnScrollArrowsHidden, AppSettings.SCROLL_ARROWS_HIDDEN.equals(arrowsMode), R.color.accent_indigo);

        switchScrollFullscreen.setChecked(AppSettings.isScrollSliderShowFullscreen(ctx));
        switchScrollAxisToggle.setChecked(AppSettings.isScrollSliderShowAxisToggle(ctx));
        switchScrollAutoFade.setChecked(AppSettings.isScrollSliderAutoFade(ctx));
        switchScrollSliderInvert.setChecked(AppSettings.isScrollSliderInvert(ctx));

        int heightDp = AppSettings.getScrollSliderHeightDp(ctx);
        int heightProgress = Math.max(0, Math.min(26, Math.round((heightDp - 120) / 10f)));
        seekScrollSliderHeight.setProgress(heightProgress);
        txtScrollSliderHeightVal.setText(ctx.getString(R.string.settings_dp_format, 120 + heightProgress * 10));

        int widthDp = AppSettings.getScrollSliderWidthDp(ctx);
        int widthProgress = Math.max(0, Math.min(16, Math.round((widthDp - 36) / 2f)));
        seekScrollSliderWidth.setProgress(widthProgress);
        txtScrollSliderWidthVal.setText(ctx.getString(R.string.settings_dp_format, 36 + widthProgress * 2));

        int opacityPct = AppSettings.getScrollSliderOpacity(ctx);
        int opacityProgress = Math.max(0, Math.min(17, Math.round((opacityPct - 15) / 5f)));
        seekScrollSliderOpacity.setProgress(opacityProgress);
        txtScrollSliderOpacityVal.setText(ctx.getString(R.string.settings_pct_format, 15 + opacityProgress * 5));

        float sliderSpeed = AppSettings.getScrollSliderSensitivity(ctx);
        int speedProgress = Math.max(0, Math.min(25, Math.round((sliderSpeed - 0.5f) / 0.1f)));
        seekScrollSliderSpeed.setProgress(speedProgress);
        txtScrollSliderSpeedVal.setText(String.format(Locale.US, "%.1fx", 0.5f + speedProgress * 0.1f));

        boolean coastOn = AppSettings.isScrollSliderCoastEnabled(ctx);
        switchScrollCoast.setChecked(coastOn);
        layoutScrollCoastOptions.setVisibility(coastOn ? View.VISIBLE : View.GONE);

        String coastMode = AppSettings.getScrollSliderCoastMode(ctx);
        styleOptionButton(btnCoastModeDistance, AppSettings.SCROLL_COAST_DISTANCE.equals(coastMode), R.color.accent_cyan);
        styleOptionButton(btnCoastModeProgressive, AppSettings.SCROLL_COAST_PROGRESSIVE.equals(coastMode), R.color.accent_emerald);
        styleOptionButton(btnCoastModeConstant, AppSettings.SCROLL_COAST_CONSTANT.equals(coastMode), R.color.accent_indigo);

        float coastSpd = AppSettings.getScrollSliderCoastSpeed(ctx);
        int coastSpeedProgress = Math.max(0, Math.min(25, Math.round((coastSpd - 0.5f) / 0.1f)));
        seekScrollCoastSpeed.setProgress(coastSpeedProgress);
        txtScrollCoastSpeedVal.setText(String.format(Locale.US, "%.1fx", 0.5f + coastSpeedProgress * 0.1f));

        isBindingUi = false;
    }

    private void setupListeners() {
        findViewById(R.id.btnCloseAppSettings).setOnClickListener(v -> {
            haptic(v);
            dismiss();
        });
        findViewById(R.id.btnDoneAppSettings).setOnClickListener(v -> {
            haptic(v);
            dismiss();
        });
        findViewById(R.id.btnResetAppSettings).setOnClickListener(v -> {
            haptic(v);
            AppSettings.resetDefaults(getContext());
            loadValuesToUi();
            notifyChanged();
            Toast.makeText(getContext(), R.string.settings_reset_done, Toast.LENGTH_SHORT).show();
        });

        btnMonitorModeSingle.setOnClickListener(v -> {
            haptic(v);
            AppSettings.setDefaultMonitorMode(getContext(), AppSettings.MONITOR_MODE_SINGLE);
            loadValuesToUi();
            notifyChanged();
        });
        btnMonitorModeSpan.setOnClickListener(v -> {
            haptic(v);
            AppSettings.setDefaultMonitorMode(getContext(), AppSettings.MONITOR_MODE_SPAN);
            loadValuesToUi();
            notifyChanged();
        });
        btnMonitorModeLast.setOnClickListener(v -> {
            haptic(v);
            AppSettings.setDefaultMonitorMode(getContext(), AppSettings.MONITOR_MODE_LAST);
            loadValuesToUi();
            notifyChanged();
        });

        btnSpanZoomFitAll.setOnClickListener(v -> setSpanZoom(v, 0f));
        btnSpanZoom1x.setOnClickListener(v -> setSpanZoom(v, 1.0f));
        btnSpanZoom15x.setOnClickListener(v -> setSpanZoom(v, 1.5f));
        btnSpanZoom2x.setOnClickListener(v -> setSpanZoom(v, 2.0f));

        btnSingleTargetPrimary.setOnClickListener(v -> {
            haptic(v);
            AppSettings.setDefaultSingleMonitor(getContext(), AppSettings.SINGLE_MONITOR_PRIMARY);
            loadValuesToUi();
            notifyChanged();
        });
        btnSingleTargetFirst.setOnClickListener(v -> {
            haptic(v);
            AppSettings.setDefaultSingleMonitor(getContext(), AppSettings.SINGLE_MONITOR_FIRST);
            loadValuesToUi();
            notifyChanged();
        });
        btnSingleTargetLast.setOnClickListener(v -> {
            haptic(v);
            AppSettings.setDefaultSingleMonitor(getContext(), AppSettings.SINGLE_MONITOR_LAST);
            loadValuesToUi();
            notifyChanged();
        });

        btnStartupTabScreen.setOnClickListener(v -> {
            haptic(v);
            AppSettings.setStartupViewMode(getContext(), AppSettings.VIEW_MODE_SCREEN);
            loadValuesToUi();
            notifyChanged();
        });
        btnStartupTabTrackpad.setOnClickListener(v -> {
            haptic(v);
            AppSettings.setStartupViewMode(getContext(), AppSettings.VIEW_MODE_TRACKPAD);
            loadValuesToUi();
            notifyChanged();
        });

        btnFps2.setOnClickListener(v -> setFps(v, 2));
        btnFps15.setOnClickListener(v -> setFps(v, 15));
        btnFps30.setOnClickListener(v -> setFps(v, 30));
        btnFps60.setOnClickListener(v -> setFps(v, 60));

        btnCodecAuto.setOnClickListener(v -> setStreamCodec(v, AppSettings.CODEC_AUTO));
        btnCodecMjpeg.setOnClickListener(v -> setStreamCodec(v, AppSettings.CODEC_MJPEG));
        btnCodecH264.setOnClickListener(v -> setStreamCodec(v, AppSettings.CODEC_H264));
        btnBitrate2m.setOnClickListener(v -> setH264Bitrate(v, 2000));
        btnBitrate4m.setOnClickListener(v -> setH264Bitrate(v, 4000));
        btnBitrate8m.setOnClickListener(v -> setH264Bitrate(v, 8000));
        btnBitrate12m.setOnClickListener(v -> setH264Bitrate(v, 12000));

        btnQualityAuto.setOnClickListener(v -> setQualityMode(v, AppSettings.QUALITY_AUTO));
        btnQuality540.setOnClickListener(v -> setQualityMode(v, AppSettings.QUALITY_540));
        btnQuality720.setOnClickListener(v -> setQualityMode(v, AppSettings.QUALITY_720));
        btnQuality1080.setOnClickListener(v -> setQualityMode(v, AppSettings.QUALITY_1080));

        switchShowPcCursor.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isBindingUi) return;
            AppSettings.setShowPcCursor(getContext(), isChecked);
            notifyChanged();
        });
        switchProgressiveSharpness.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isBindingUi) return;
            AppSettings.setProgressiveSharpness(getContext(), isChecked);
            notifyChanged();
        });
        switchSmartViewport.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isBindingUi) return;
            AppSettings.setSmartViewport(getContext(), isChecked);
            notifyChanged();
        });
        switchShowPerfHud.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isBindingUi) return;
            AppSettings.setShowPerfHud(getContext(), isChecked);
            notifyChanged();
        });
        switchAutoClipboardSync.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isBindingUi) return;
            AppSettings.setAutoClipboardSync(getContext(), isChecked);
            notifyChanged();
        });
        switchShowShortcutsBar.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isBindingUi) return;
            AppSettings.setShowShortcutsBar(getContext(), isChecked);
            notifyChanged();
        });

        btnSingleZoom10.setOnClickListener(v -> setSingleZoom(v, 1.0f));
        btnSingleZoom15.setOnClickListener(v -> setSingleZoom(v, 1.5f));
        btnSingleZoom20.setOnClickListener(v -> setSingleZoom(v, 2.0f));
        btnSingleZoom25.setOnClickListener(v -> setSingleZoom(v, 2.5f));

        switchFollowCursor.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isBindingUi) return;
            AppSettings.setFollowCursorDefault(getContext(), isChecked);
            notifyChanged();
        });
        switchStartFullscreen.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isBindingUi) return;
            AppSettings.setStartFullscreen(getContext(), isChecked);
            notifyChanged();
        });
        switchKeepScreenOn.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isBindingUi) return;
            AppSettings.setKeepScreenOn(getContext(), isChecked);
            notifyChanged();
        });
        switchInvertScroll.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isBindingUi) return;
            AppSettings.setInvertScroll(getContext(), isChecked);
            notifyChanged();
        });
        switchHaptic.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isBindingUi) return;
            AppSettings.setHapticEnabled(getContext(), isChecked);
            notifyChanged();
        });

        seekMouseSensitivity.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                float val = 0.5f + progress * 0.1f;
                txtMouseSensitivityVal.setText(String.format(Locale.US, "%.1fx", val));
                if (fromUser && !isBindingUi) {
                    AppSettings.setMouseSensitivity(getContext(), val);
                    notifyChanged();
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {}

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        seekScrollSensitivity.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                float val = 0.5f + progress * 0.1f;
                txtScrollSensitivityVal.setText(String.format(Locale.US, "%.1fx", val));
                if (fromUser && !isBindingUi) {
                    AppSettings.setScrollSensitivity(getContext(), val);
                    notifyChanged();
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {}

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        btnScrollModeSlider.setOnClickListener(v -> setScrollMode(v, AppSettings.SCROLL_MODE_SLIDER));
        btnScrollModeButtons.setOnClickListener(v -> setScrollMode(v, AppSettings.SCROLL_MODE_BUTTONS));
        btnScrollModeBoth.setOnClickListener(v -> setScrollMode(v, AppSettings.SCROLL_MODE_BOTH));

        btnScrollArrowsTop.setOnClickListener(v -> setScrollArrows(v, AppSettings.SCROLL_ARROWS_TOP));
        btnScrollArrowsEnds.setOnClickListener(v -> setScrollArrows(v, AppSettings.SCROLL_ARROWS_ENDS));
        btnScrollArrowsHidden.setOnClickListener(v -> setScrollArrows(v, AppSettings.SCROLL_ARROWS_HIDDEN));

        switchScrollFullscreen.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isBindingUi) return;
            AppSettings.setScrollSliderShowFullscreen(getContext(), isChecked);
            notifyChanged();
        });
        switchScrollAxisToggle.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isBindingUi) return;
            AppSettings.setScrollSliderShowAxisToggle(getContext(), isChecked);
            notifyChanged();
        });
        switchScrollAutoFade.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isBindingUi) return;
            AppSettings.setScrollSliderAutoFade(getContext(), isChecked);
            notifyChanged();
        });
        switchScrollSliderInvert.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isBindingUi) return;
            AppSettings.setScrollSliderInvert(getContext(), isChecked);
            notifyChanged();
        });
        switchScrollCoast.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isBindingUi) return;
            AppSettings.setScrollSliderCoastEnabled(getContext(), isChecked);
            layoutScrollCoastOptions.setVisibility(isChecked ? View.VISIBLE : View.GONE);
            notifyChanged();
        });

        btnCoastModeDistance.setOnClickListener(v -> setCoastMode(v, AppSettings.SCROLL_COAST_DISTANCE));
        btnCoastModeProgressive.setOnClickListener(v -> setCoastMode(v, AppSettings.SCROLL_COAST_PROGRESSIVE));
        btnCoastModeConstant.setOnClickListener(v -> setCoastMode(v, AppSettings.SCROLL_COAST_CONSTANT));

        seekScrollSliderHeight.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int dp = 120 + progress * 10;
                txtScrollSliderHeightVal.setText(getContext().getString(R.string.settings_dp_format, dp));
                if (fromUser && !isBindingUi) {
                    AppSettings.setScrollSliderHeightDp(getContext(), dp);
                    notifyChanged();
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {}

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        seekScrollSliderWidth.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int dp = 36 + progress * 2;
                txtScrollSliderWidthVal.setText(getContext().getString(R.string.settings_dp_format, dp));
                if (fromUser && !isBindingUi) {
                    AppSettings.setScrollSliderWidthDp(getContext(), dp);
                    notifyChanged();
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {}

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        seekScrollSliderOpacity.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int pct = 15 + progress * 5;
                txtScrollSliderOpacityVal.setText(getContext().getString(R.string.settings_pct_format, pct));
                if (fromUser && !isBindingUi) {
                    AppSettings.setScrollSliderOpacity(getContext(), pct);
                    notifyChanged();
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {}

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        seekScrollSliderSpeed.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                float val = 0.5f + progress * 0.1f;
                txtScrollSliderSpeedVal.setText(String.format(Locale.US, "%.1fx", val));
                if (fromUser && !isBindingUi) {
                    AppSettings.setScrollSliderSensitivity(getContext(), val);
                    notifyChanged();
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {}

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        seekScrollCoastSpeed.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                float val = 0.5f + progress * 0.1f;
                txtScrollCoastSpeedVal.setText(String.format(Locale.US, "%.1fx", val));
                if (fromUser && !isBindingUi) {
                    AppSettings.setScrollSliderCoastSpeed(getContext(), val);
                    notifyChanged();
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {}

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {}
        });
    }

    private void setCoastMode(View v, String mode) {
        haptic(v);
        AppSettings.setScrollSliderCoastMode(getContext(), mode);
        loadValuesToUi();
        notifyChanged();
    }

    private void setScrollMode(View v, String mode) {
        haptic(v);
        AppSettings.setScrollControlMode(getContext(), mode);
        loadValuesToUi();
        notifyChanged();
    }

    private void setScrollArrows(View v, String mode) {
        haptic(v);
        AppSettings.setScrollSliderArrows(getContext(), mode);
        loadValuesToUi();
        notifyChanged();
    }

    private void setSpanZoom(View v, float zoom) {
        haptic(v);
        AppSettings.setSpanInitialZoom(getContext(), zoom);
        loadValuesToUi();
        notifyChanged();
    }

    private void setSingleZoom(View v, float zoom) {
        haptic(v);
        AppSettings.setSingleInitialZoom(getContext(), zoom);
        loadValuesToUi();
        notifyChanged();
    }

    private void setFps(View v, int fps) {
        haptic(v);
        AppSettings.setScreenFps(getContext(), fps);
        loadValuesToUi();
        notifyChanged();
    }

    private void setQualityMode(View v, String mode) {
        haptic(v);
        AppSettings.setScreenQualityMode(getContext(), mode);
        loadValuesToUi();
        notifyChanged();
    }

    private void setStreamCodec(View v, String codec) {
        haptic(v);
        AppSettings.setStreamCodec(getContext(), codec);
        loadValuesToUi();
        notifyChanged();
    }

    private void setH264Bitrate(View v, int kbps) {
        haptic(v);
        AppSettings.setH264BitrateKbps(getContext(), kbps);
        loadValuesToUi();
        notifyChanged();
    }

    private void styleOptionButton(MaterialButton btn, boolean active, int activeColorRes) {
        if (btn == null) return;
        if (active) {
            int bgColor = ContextCompat.getColor(getContext(), activeColorRes);
            int txtColor = (activeColorRes == R.color.accent_amber || activeColorRes == R.color.accent_cyan || activeColorRes == R.color.accent_emerald)
                    ? ContextCompat.getColor(getContext(), R.color.bg_dark)
                    : ContextCompat.getColor(getContext(), R.color.text_primary);
            btn.setBackgroundTintList(ColorStateList.valueOf(bgColor));
            btn.setTextColor(txtColor);
        } else {
            btn.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(getContext(), R.color.surface_card)));
            btn.setTextColor(ContextCompat.getColor(getContext(), R.color.text_secondary));
        }
    }

    private void haptic(View v) {
        if (v != null && AppSettings.isHapticEnabled(getContext())) {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        }
    }

    private void notifyChanged() {
        if (listener != null) {
            listener.onSettingsChanged();
        }
    }
}
