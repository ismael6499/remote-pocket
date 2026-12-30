package com.remotepocket.util;

import android.content.Context;
import android.content.SharedPreferences;

public final class AppSettings {
    public static final String PREFS_NAME = "remote_pocket_prefs";

    public static final String MONITOR_MODE_SINGLE = "single";
    public static final String MONITOR_MODE_SPAN = "span";
    public static final String MONITOR_MODE_LAST = "last";

    public static final String SINGLE_MONITOR_PRIMARY = "primary";
    public static final String SINGLE_MONITOR_FIRST = "first";
    public static final String SINGLE_MONITOR_LAST = "last";

    public static final String VIEW_MODE_SCREEN = "screen";
    public static final String VIEW_MODE_TRACKPAD = "trackpad";

    public static final String SCROLL_MODE_SLIDER = "slider";
    public static final String SCROLL_MODE_BUTTONS = "buttons";
    public static final String SCROLL_MODE_BOTH = "both";

    public static final String SCROLL_ARROWS_TOP = "top";
    public static final String SCROLL_ARROWS_ENDS = "ends";
    public static final String SCROLL_ARROWS_HIDDEN = "hidden";

    public static final String SCROLL_COAST_DISTANCE = "distance";
    public static final String SCROLL_COAST_PROGRESSIVE = "progressive";
    public static final String SCROLL_COAST_CONSTANT = "constant";

    public static final String QUALITY_AUTO = "auto";
    public static final String QUALITY_540 = "540";
    public static final String QUALITY_720 = "720";
    public static final String QUALITY_1080 = "1080";

    public static final String CODEC_AUTO = "auto";
    public static final String CODEC_MJPEG = "mjpeg";
    public static final String CODEC_H264 = "h264";

    public static final String KEY_DEFAULT_MONITOR_MODE = "pref_default_monitor_mode";
    public static final String KEY_DEFAULT_SINGLE_MONITOR = "pref_default_single_monitor";
    public static final String KEY_LAST_MONITOR_INDEX = "pref_last_monitor_index";
    public static final String KEY_LAST_SEPARATE_MONITOR_INDEX = "pref_last_separate_monitor_index";
    public static final String KEY_SPAN_INITIAL_ZOOM = "pref_span_initial_zoom";
    public static final String KEY_SINGLE_INITIAL_ZOOM = "pref_single_initial_zoom";
    public static final String KEY_FOLLOW_CURSOR_DEFAULT = "pref_follow_cursor_default";
    public static final String KEY_STARTUP_VIEW_MODE = "pref_startup_view_mode";
    public static final String KEY_START_FULLSCREEN = "pref_start_fullscreen";
    public static final String KEY_SCREEN_FPS = "screen_fps";
    public static final String KEY_MOUSE_SENSITIVITY = "pref_mouse_sensitivity";
    public static final String KEY_SCROLL_SENSITIVITY = "pref_scroll_sensitivity";
    public static final String KEY_INVERT_SCROLL = "pref_invert_scroll";
    public static final String KEY_HAPTIC_ENABLED = "pref_haptic_enabled";
    public static final String KEY_KEEP_SCREEN_ON = "pref_keep_screen_on";
    public static final String KEY_SHOW_PC_CURSOR = "pref_show_pc_cursor";
    public static final String KEY_SCREEN_QUALITY_MODE = "pref_screen_quality_mode";
    public static final String KEY_STREAM_CODEC = "pref_stream_codec";
    public static final String KEY_H264_BITRATE_KBPS = "pref_h264_bitrate_kbps";
    public static final String KEY_PROGRESSIVE_SHARPNESS = "pref_progressive_sharpness";
    public static final String KEY_SMART_VIEWPORT = "pref_smart_viewport";
    public static final String KEY_SHOW_PERF_HUD = "pref_show_perf_hud";
    public static final String KEY_AUTO_CLIPBOARD_SYNC = "pref_auto_clipboard_sync";
    public static final String KEY_SHOW_SHORTCUTS_BAR = "pref_show_shortcuts_bar";
    public static final String KEY_SHORTCUTS_BAR_COLLAPSED = "pref_shortcuts_bar_collapsed";
    public static final String KEY_SHORTCUTS_POS_X_PORT = "pref_shortcuts_pos_x_port";
    public static final String KEY_SHORTCUTS_POS_Y_PORT = "pref_shortcuts_pos_y_port";
    public static final String KEY_SHORTCUTS_POS_X_LAND = "pref_shortcuts_pos_x_land";
    public static final String KEY_SHORTCUTS_POS_Y_LAND = "pref_shortcuts_pos_y_land";
    public static final String KEY_SCROLL_SLIDER_SHOW_AXIS = "pref_scroll_slider_show_axis";

    public static final String KEY_SCROLL_CONTROL_MODE = "pref_scroll_control_mode";
    public static final String KEY_SCROLL_SLIDER_SHOW_FULLSCREEN = "pref_scroll_slider_show_fullscreen";
    public static final String KEY_SCROLL_SLIDER_ARROWS = "pref_scroll_slider_arrows";
    public static final String KEY_SCROLL_SLIDER_HEIGHT_DP = "pref_scroll_slider_height_dp";
    public static final String KEY_SCROLL_SLIDER_WIDTH_DP = "pref_scroll_slider_width_dp";
    public static final String KEY_SCROLL_SLIDER_OPACITY = "pref_scroll_slider_opacity";
    public static final String KEY_SCROLL_SLIDER_AUTO_FADE = "pref_scroll_slider_auto_fade";
    public static final String KEY_SCROLL_SLIDER_SENSITIVITY = "pref_scroll_slider_sensitivity";
    public static final String KEY_SCROLL_SLIDER_INVERT = "pref_scroll_slider_invert";
    public static final String KEY_SCROLL_SLIDER_COAST_ENABLED = "pref_scroll_slider_coast_enabled";
    public static final String KEY_SCROLL_SLIDER_COAST_MODE = "pref_scroll_slider_coast_mode";
    public static final String KEY_SCROLL_SLIDER_COAST_SPEED = "pref_scroll_slider_coast_speed";
    public static final String KEY_SCROLL_SLIDER_COLLAPSED = "pref_scroll_slider_collapsed";
    public static final String KEY_SCROLL_SLIDER_POS_X_PORT = "pref_scroll_slider_pos_x_port";
    public static final String KEY_SCROLL_SLIDER_POS_Y_PORT = "pref_scroll_slider_pos_y_port";
    public static final String KEY_SCROLL_SLIDER_POS_X_LAND = "pref_scroll_slider_pos_x_land";
    public static final String KEY_SCROLL_SLIDER_POS_Y_LAND = "pref_scroll_slider_pos_y_land";

    private AppSettings() {}

    public static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static String getDefaultMonitorMode(Context context) {
        return prefs(context).getString(KEY_DEFAULT_MONITOR_MODE, MONITOR_MODE_SINGLE);
    }

    public static void setDefaultMonitorMode(Context context, String mode) {
        prefs(context).edit().putString(KEY_DEFAULT_MONITOR_MODE, mode).apply();
    }

    public static String getDefaultSingleMonitor(Context context) {
        return prefs(context).getString(KEY_DEFAULT_SINGLE_MONITOR, SINGLE_MONITOR_PRIMARY);
    }

    public static void setDefaultSingleMonitor(Context context, String target) {
        prefs(context).edit().putString(KEY_DEFAULT_SINGLE_MONITOR, target).apply();
    }

    public static int getLastMonitorIndex(Context context) {
        return prefs(context).getInt(KEY_LAST_MONITOR_INDEX, 0);
    }

    public static void setLastMonitorIndex(Context context, int index) {
        prefs(context).edit().putInt(KEY_LAST_MONITOR_INDEX, index).apply();
    }

    public static int getLastSeparateMonitorIndex(Context context) {
        return prefs(context).getInt(KEY_LAST_SEPARATE_MONITOR_INDEX, 0);
    }

    public static void setLastSeparateMonitorIndex(Context context, int index) {
        prefs(context).edit().putInt(KEY_LAST_SEPARATE_MONITOR_INDEX, Math.max(0, index)).apply();
    }

    public static float getSpanInitialZoom(Context context) {
        return prefs(context).getFloat(KEY_SPAN_INITIAL_ZOOM, 1.5f);
    }

    public static void setSpanInitialZoom(Context context, float zoom) {
        prefs(context).edit().putFloat(KEY_SPAN_INITIAL_ZOOM, zoom).apply();
    }

    public static float getSingleInitialZoom(Context context) {
        return prefs(context).getFloat(KEY_SINGLE_INITIAL_ZOOM, 2.0f);
    }

    public static void setSingleInitialZoom(Context context, float zoom) {
        prefs(context).edit().putFloat(KEY_SINGLE_INITIAL_ZOOM, zoom).apply();
    }

    public static boolean isFollowCursorDefault(Context context) {
        return prefs(context).getBoolean(KEY_FOLLOW_CURSOR_DEFAULT, true);
    }

    public static void setFollowCursorDefault(Context context, boolean follow) {
        prefs(context).edit().putBoolean(KEY_FOLLOW_CURSOR_DEFAULT, follow).apply();
    }

    public static String getStartupViewMode(Context context) {
        return prefs(context).getString(KEY_STARTUP_VIEW_MODE, VIEW_MODE_SCREEN);
    }

    public static void setStartupViewMode(Context context, String mode) {
        prefs(context).edit().putString(KEY_STARTUP_VIEW_MODE, mode).apply();
    }

    public static boolean isStartFullscreen(Context context) {
        return prefs(context).getBoolean(KEY_START_FULLSCREEN, false);
    }

    public static void setStartFullscreen(Context context, boolean startFullscreen) {
        prefs(context).edit().putBoolean(KEY_START_FULLSCREEN, startFullscreen).apply();
    }

    public static int getScreenFps(Context context) {
        return prefs(context).getInt(KEY_SCREEN_FPS, 30);
    }

    public static void setScreenFps(Context context, int fps) {
        prefs(context).edit().putInt(KEY_SCREEN_FPS, fps).apply();
    }

    public static float getMouseSensitivity(Context context) {
        return prefs(context).getFloat(KEY_MOUSE_SENSITIVITY, 1.0f);
    }

    public static void setMouseSensitivity(Context context, float mult) {
        prefs(context).edit().putFloat(KEY_MOUSE_SENSITIVITY, mult).apply();
    }

    public static float getScrollSensitivity(Context context) {
        return prefs(context).getFloat(KEY_SCROLL_SENSITIVITY, 1.0f);
    }

    public static void setScrollSensitivity(Context context, float mult) {
        prefs(context).edit().putFloat(KEY_SCROLL_SENSITIVITY, mult).apply();
    }

    public static boolean isInvertScroll(Context context) {
        return prefs(context).getBoolean(KEY_INVERT_SCROLL, false);
    }

    public static void setInvertScroll(Context context, boolean invert) {
        prefs(context).edit().putBoolean(KEY_INVERT_SCROLL, invert).apply();
    }

    public static boolean isHapticEnabled(Context context) {
        return prefs(context).getBoolean(KEY_HAPTIC_ENABLED, true);
    }

    public static void setHapticEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_HAPTIC_ENABLED, enabled).apply();
    }

    public static boolean isKeepScreenOn(Context context) {
        return prefs(context).getBoolean(KEY_KEEP_SCREEN_ON, false);
    }

    public static void setKeepScreenOn(Context context, boolean keepOn) {
        prefs(context).edit().putBoolean(KEY_KEEP_SCREEN_ON, keepOn).apply();
    }

    public static boolean isShowPcCursor(Context context) {
        return prefs(context).getBoolean(KEY_SHOW_PC_CURSOR, false);
    }

    public static void setShowPcCursor(Context context, boolean show) {
        prefs(context).edit().putBoolean(KEY_SHOW_PC_CURSOR, show).apply();
    }

    public static String getScreenQualityMode(Context context) {
        return prefs(context).getString(KEY_SCREEN_QUALITY_MODE, QUALITY_AUTO);
    }

    public static void setScreenQualityMode(Context context, String mode) {
        prefs(context).edit().putString(KEY_SCREEN_QUALITY_MODE, mode).apply();
    }

    public static String getStreamCodec(Context context) {
        return prefs(context).getString(KEY_STREAM_CODEC, CODEC_AUTO);
    }

    public static void setStreamCodec(Context context, String codec) {
        prefs(context).edit().putString(KEY_STREAM_CODEC, codec).apply();
    }

    public static int getH264BitrateKbps(Context context) {
        return prefs(context).getInt(KEY_H264_BITRATE_KBPS, 4000);
    }

    public static void setH264BitrateKbps(Context context, int kbps) {
        prefs(context).edit().putInt(KEY_H264_BITRATE_KBPS, Math.max(500, Math.min(20000, kbps))).apply();
    }

    public static boolean isProgressiveSharpness(Context context) {
        return prefs(context).getBoolean(KEY_PROGRESSIVE_SHARPNESS, true);
    }

    public static void setProgressiveSharpness(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_PROGRESSIVE_SHARPNESS, enabled).apply();
    }

    public static boolean isSmartViewport(Context context) {
        return prefs(context).getBoolean(KEY_SMART_VIEWPORT, true);
    }

    public static void setSmartViewport(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_SMART_VIEWPORT, enabled).apply();
    }

    public static boolean isShowPerfHud(Context context) {
        return prefs(context).getBoolean(KEY_SHOW_PERF_HUD, false);
    }

    public static void setShowPerfHud(Context context, boolean show) {
        prefs(context).edit().putBoolean(KEY_SHOW_PERF_HUD, show).apply();
    }

    public static boolean isAutoClipboardSync(Context context) {
        return prefs(context).getBoolean(KEY_AUTO_CLIPBOARD_SYNC, true);
    }

    public static void setAutoClipboardSync(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_AUTO_CLIPBOARD_SYNC, enabled).apply();
    }

    public static boolean isShowShortcutsBar(Context context) {
        return prefs(context).getBoolean(KEY_SHOW_SHORTCUTS_BAR, true);
    }

    public static void setShowShortcutsBar(Context context, boolean show) {
        prefs(context).edit().putBoolean(KEY_SHOW_SHORTCUTS_BAR, show).apply();
    }

    public static boolean isShortcutsBarCollapsed(Context context) {
        return prefs(context).getBoolean(KEY_SHORTCUTS_BAR_COLLAPSED, true);
    }

    public static void setShortcutsBarCollapsed(Context context, boolean collapsed) {
        prefs(context).edit().putBoolean(KEY_SHORTCUTS_BAR_COLLAPSED, collapsed).apply();
    }

    public static float getShortcutsPosXPort(Context context) {
        return prefs(context).getFloat(KEY_SHORTCUTS_POS_X_PORT, -1f);
    }

    public static float getShortcutsPosYPort(Context context) {
        return prefs(context).getFloat(KEY_SHORTCUTS_POS_Y_PORT, -1f);
    }

    public static void setShortcutsPosPort(Context context, float xFrac, float yFrac) {
        prefs(context).edit()
                .putFloat(KEY_SHORTCUTS_POS_X_PORT, xFrac)
                .putFloat(KEY_SHORTCUTS_POS_Y_PORT, yFrac)
                .apply();
    }

    public static float getShortcutsPosXLand(Context context) {
        return prefs(context).getFloat(KEY_SHORTCUTS_POS_X_LAND, -1f);
    }

    public static float getShortcutsPosYLand(Context context) {
        return prefs(context).getFloat(KEY_SHORTCUTS_POS_Y_LAND, -1f);
    }

    public static void setShortcutsPosLand(Context context, float xFrac, float yFrac) {
        prefs(context).edit()
                .putFloat(KEY_SHORTCUTS_POS_X_LAND, xFrac)
                .putFloat(KEY_SHORTCUTS_POS_Y_LAND, yFrac)
                .apply();
    }

    public static boolean isScrollSliderShowAxisToggle(Context context) {
        return prefs(context).getBoolean(KEY_SCROLL_SLIDER_SHOW_AXIS, true);
    }

    public static void setScrollSliderShowAxisToggle(Context context, boolean show) {
        prefs(context).edit().putBoolean(KEY_SCROLL_SLIDER_SHOW_AXIS, show).apply();
    }

    public static String getScrollControlMode(Context context) {
        return prefs(context).getString(KEY_SCROLL_CONTROL_MODE, SCROLL_MODE_SLIDER);
    }

    public static void setScrollControlMode(Context context, String mode) {
        prefs(context).edit().putString(KEY_SCROLL_CONTROL_MODE, mode).apply();
    }

    public static boolean isScrollSliderShowFullscreen(Context context) {
        return prefs(context).getBoolean(KEY_SCROLL_SLIDER_SHOW_FULLSCREEN, true);
    }

    public static void setScrollSliderShowFullscreen(Context context, boolean show) {
        prefs(context).edit().putBoolean(KEY_SCROLL_SLIDER_SHOW_FULLSCREEN, show).apply();
    }

    public static String getScrollSliderArrows(Context context) {
        return prefs(context).getString(KEY_SCROLL_SLIDER_ARROWS, SCROLL_ARROWS_TOP);
    }

    public static void setScrollSliderArrows(Context context, String mode) {
        prefs(context).edit().putString(KEY_SCROLL_SLIDER_ARROWS, mode).apply();
    }

    public static int getScrollSliderHeightDp(Context context) {
        return Math.max(120, Math.min(380, prefs(context).getInt(KEY_SCROLL_SLIDER_HEIGHT_DP, 200)));
    }

    public static void setScrollSliderHeightDp(Context context, int heightDp) {
        prefs(context).edit().putInt(KEY_SCROLL_SLIDER_HEIGHT_DP, Math.max(120, Math.min(380, heightDp))).apply();
    }

    public static int getScrollSliderWidthDp(Context context) {
        return Math.max(36, Math.min(68, prefs(context).getInt(KEY_SCROLL_SLIDER_WIDTH_DP, 44)));
    }

    public static void setScrollSliderWidthDp(Context context, int widthDp) {
        prefs(context).edit().putInt(KEY_SCROLL_SLIDER_WIDTH_DP, Math.max(36, Math.min(68, widthDp))).apply();
    }

    public static int getScrollSliderOpacity(Context context) {
        return Math.max(15, Math.min(100, prefs(context).getInt(KEY_SCROLL_SLIDER_OPACITY, 55)));
    }

    public static void setScrollSliderOpacity(Context context, int opacityPct) {
        prefs(context).edit().putInt(KEY_SCROLL_SLIDER_OPACITY, Math.max(15, Math.min(100, opacityPct))).apply();
    }

    public static boolean isScrollSliderAutoFade(Context context) {
        return prefs(context).getBoolean(KEY_SCROLL_SLIDER_AUTO_FADE, true);
    }

    public static void setScrollSliderAutoFade(Context context, boolean autoFade) {
        prefs(context).edit().putBoolean(KEY_SCROLL_SLIDER_AUTO_FADE, autoFade).apply();
    }

    public static float getScrollSliderSensitivity(Context context) {
        return Math.max(0.5f, Math.min(3.0f, prefs(context).getFloat(KEY_SCROLL_SLIDER_SENSITIVITY, 1.2f)));
    }

    public static void setScrollSliderSensitivity(Context context, float sens) {
        prefs(context).edit().putFloat(KEY_SCROLL_SLIDER_SENSITIVITY, Math.max(0.5f, Math.min(3.0f, sens))).apply();
    }

    public static boolean isScrollSliderInvert(Context context) {
        return prefs(context).getBoolean(KEY_SCROLL_SLIDER_INVERT, false);
    }

    public static void setScrollSliderInvert(Context context, boolean invert) {
        prefs(context).edit().putBoolean(KEY_SCROLL_SLIDER_INVERT, invert).apply();
    }

    public static boolean isScrollSliderCoastEnabled(Context context) {
        return prefs(context).getBoolean(KEY_SCROLL_SLIDER_COAST_ENABLED, true);
    }

    public static void setScrollSliderCoastEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_SCROLL_SLIDER_COAST_ENABLED, enabled).apply();
    }

    public static String getScrollSliderCoastMode(Context context) {
        return prefs(context).getString(KEY_SCROLL_SLIDER_COAST_MODE, SCROLL_COAST_DISTANCE);
    }

    public static void setScrollSliderCoastMode(Context context, String mode) {
        prefs(context).edit().putString(KEY_SCROLL_SLIDER_COAST_MODE, mode).apply();
    }

    public static float getScrollSliderCoastSpeed(Context context) {
        return Math.max(0.5f, Math.min(3.0f, prefs(context).getFloat(KEY_SCROLL_SLIDER_COAST_SPEED, 1.2f)));
    }

    public static void setScrollSliderCoastSpeed(Context context, float speed) {
        prefs(context).edit().putFloat(KEY_SCROLL_SLIDER_COAST_SPEED, Math.max(0.5f, Math.min(3.0f, speed))).apply();
    }

    public static boolean isScrollSliderCollapsed(Context context) {
        return prefs(context).getBoolean(KEY_SCROLL_SLIDER_COLLAPSED, false);
    }

    public static void setScrollSliderCollapsed(Context context, boolean collapsed) {
        prefs(context).edit().putBoolean(KEY_SCROLL_SLIDER_COLLAPSED, collapsed).apply();
    }

    public static float getScrollSliderPosXPort(Context context) {
        return prefs(context).getFloat(KEY_SCROLL_SLIDER_POS_X_PORT, -1f);
    }

    public static float getScrollSliderPosYPort(Context context) {
        return prefs(context).getFloat(KEY_SCROLL_SLIDER_POS_Y_PORT, -1f);
    }

    public static void setScrollSliderPosPort(Context context, float xFrac, float yFrac) {
        prefs(context).edit()
                .putFloat(KEY_SCROLL_SLIDER_POS_X_PORT, xFrac)
                .putFloat(KEY_SCROLL_SLIDER_POS_Y_PORT, yFrac)
                .apply();
    }

    public static float getScrollSliderPosXLand(Context context) {
        return prefs(context).getFloat(KEY_SCROLL_SLIDER_POS_X_LAND, -1f);
    }

    public static float getScrollSliderPosYLand(Context context) {
        return prefs(context).getFloat(KEY_SCROLL_SLIDER_POS_Y_LAND, -1f);
    }

    public static void setScrollSliderPosLand(Context context, float xFrac, float yFrac) {
        prefs(context).edit()
                .putFloat(KEY_SCROLL_SLIDER_POS_X_LAND, xFrac)
                .putFloat(KEY_SCROLL_SLIDER_POS_Y_LAND, yFrac)
                .apply();
    }

    public static void resetDefaults(Context context) {
        prefs(context).edit()
                .putString(KEY_DEFAULT_MONITOR_MODE, MONITOR_MODE_SINGLE)
                .putString(KEY_DEFAULT_SINGLE_MONITOR, SINGLE_MONITOR_PRIMARY)
                .putFloat(KEY_SPAN_INITIAL_ZOOM, 1.5f)
                .putFloat(KEY_SINGLE_INITIAL_ZOOM, 2.0f)
                .putBoolean(KEY_FOLLOW_CURSOR_DEFAULT, true)
                .putString(KEY_STARTUP_VIEW_MODE, VIEW_MODE_SCREEN)
                .putBoolean(KEY_START_FULLSCREEN, false)
                .putInt(KEY_SCREEN_FPS, 30)
                .putFloat(KEY_MOUSE_SENSITIVITY, 1.0f)
                .putFloat(KEY_SCROLL_SENSITIVITY, 1.0f)
                .putBoolean(KEY_INVERT_SCROLL, false)
                .putBoolean(KEY_HAPTIC_ENABLED, true)
                .putBoolean(KEY_KEEP_SCREEN_ON, false)
                .putBoolean(KEY_SHOW_PC_CURSOR, false)
                .putString(KEY_SCREEN_QUALITY_MODE, QUALITY_AUTO)
                .putString(KEY_STREAM_CODEC, CODEC_AUTO)
                .putInt(KEY_H264_BITRATE_KBPS, 4000)
                .putBoolean(KEY_PROGRESSIVE_SHARPNESS, true)
                .putBoolean(KEY_SMART_VIEWPORT, true)
                .putBoolean(KEY_SHOW_PERF_HUD, false)
                .putBoolean(KEY_AUTO_CLIPBOARD_SYNC, true)
                .putBoolean(KEY_SHOW_SHORTCUTS_BAR, true)
                .putBoolean(KEY_SHORTCUTS_BAR_COLLAPSED, true)
                .putFloat(KEY_SHORTCUTS_POS_X_PORT, -1f)
                .putFloat(KEY_SHORTCUTS_POS_Y_PORT, -1f)
                .putFloat(KEY_SHORTCUTS_POS_X_LAND, -1f)
                .putFloat(KEY_SHORTCUTS_POS_Y_LAND, -1f)
                .putBoolean(KEY_SCROLL_SLIDER_SHOW_AXIS, true)
                .putString(KEY_SCROLL_CONTROL_MODE, SCROLL_MODE_SLIDER)
                .putBoolean(KEY_SCROLL_SLIDER_SHOW_FULLSCREEN, true)
                .putString(KEY_SCROLL_SLIDER_ARROWS, SCROLL_ARROWS_TOP)
                .putInt(KEY_SCROLL_SLIDER_HEIGHT_DP, 200)
                .putInt(KEY_SCROLL_SLIDER_WIDTH_DP, 44)
                .putInt(KEY_SCROLL_SLIDER_OPACITY, 55)
                .putBoolean(KEY_SCROLL_SLIDER_AUTO_FADE, true)
                .putFloat(KEY_SCROLL_SLIDER_SENSITIVITY, 1.2f)
                .putBoolean(KEY_SCROLL_SLIDER_INVERT, false)
                .putBoolean(KEY_SCROLL_SLIDER_COAST_ENABLED, true)
                .putString(KEY_SCROLL_SLIDER_COAST_MODE, SCROLL_COAST_DISTANCE)
                .putFloat(KEY_SCROLL_SLIDER_COAST_SPEED, 1.2f)
                .putBoolean(KEY_SCROLL_SLIDER_COLLAPSED, false)
                .putFloat(KEY_SCROLL_SLIDER_POS_X_PORT, -1f)
                .putFloat(KEY_SCROLL_SLIDER_POS_Y_PORT, -1f)
                .putFloat(KEY_SCROLL_SLIDER_POS_X_LAND, -1f)
                .putFloat(KEY_SCROLL_SLIDER_POS_Y_LAND, -1f)
                .apply();
    }
}
