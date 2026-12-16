package com.nitsutech.omnitv;

import android.accessibilityservice.AccessibilityService;
import android.app.ActivityManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.media.ToneGenerator;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Toast;
import android.widget.TextView;
import android.widget.LinearLayout;
import android.widget.FrameLayout;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.hardware.HardwareBuffer;
import android.view.Display;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions;
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions;
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions;
import com.google.mlkit.nl.languageid.LanguageIdentification;
import com.google.mlkit.nl.languageid.LanguageIdentifier;
import com.google.mlkit.nl.translate.TranslateLanguage;
import com.google.mlkit.nl.translate.Translation;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.nl.translate.TranslatorOptions;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import java.util.Date;
import java.util.Locale;
import java.util.List;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Map;
import java.util.HashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;

public class ButtonMappingService extends AccessibilityService {

    public static ButtonMappingService instance = null;

    private static final String TAG = "ButtonMappingService";
    private static final long BLACK_SCREEN_LONG_PRESS_MS = 2000;
    private final Handler handler = new Handler();
    private AudioManager audioManager;
    private OmniHttpServer omniHttpServer;
    private VoiceDictationOverlay voiceDictationOverlay;

    private boolean isBlackScreenActive = false;
    private View blackOverlayView = null;
    private boolean isDismissingBlackScreenKey = false;
    private int blackScreenDismissKeyCode = 0;

    private boolean isScheduledSleepPromptActive = false;
    private View scheduledSleepOverlayView = null;
    private int scheduledSleepCountdownSeconds = 60;
    private Runnable scheduledSleepCountdownRunnable = null;

    private boolean isInputPressed = false;
    private boolean isInputLongPressTriggered = false;
    private boolean isInputComboConsumed = false;
    private boolean isDismissingComboKey = false;
    private String pendingComboKey = null;
    private int pendingComboClickCount = 0;
    private int activeComboSecondaryKeyCode = -1;
    private boolean isTranslationOverlayActive = false;
    private View translationOverlayView = null;

    static final String OVERLAY_PREFS = "overlay_prefs";
    static final String KEY_BLUE_LIGHT = "blue_light";
    static final String KEY_CLOCK = "clock";
    static final String KEY_DIMMER = "dimmer";
    static final String KEY_CINE_MODE = "cine_mode";
    static final String KEY_STILL_WATCHING = "still_watching";
    static final String KEY_STILL_WATCHING_INTERVAL = "still_watching_interval";
    static final String KEY_STILL_WATCHING_TIMEOUT = "still_watching_timeout";
    static final String KEY_STILL_WATCHING_ACTION = "still_watching_action";
    static final String KEY_STILL_WATCHING_POS = "still_watching_pos";
    static final String KEY_STILL_WATCHING_ALPHA = "still_watching_alpha";
    static final String KEY_STILL_WATCHING_SIZE = "still_watching_size";
    static final String KEY_STILL_WATCHING_PAD = "still_watching_pad";
    static final String KEY_STILL_WATCHING_X = "still_watching_x";
    static final String KEY_STILL_WATCHING_Y = "still_watching_y";
    static final String KEY_STILL_WATCHING_BEEP = "still_watching_beep";
    static final String KEY_STILL_WATCHING_BEEP_DELAY = "still_watching_beep_delay";
    static final String KEY_STILL_WATCHING_BEEP_INTERVAL = "still_watching_beep_interval";
    static final String KEY_STILL_WATCHING_BEEP_VOLUME = "still_watching_beep_volume";
    static final String KEY_STILL_WATCHING_BEEP_TONE = "still_watching_beep_tone";

    static final String KEY_NIGHT_SCHEDULE = "night_schedule";
    static final String KEY_NIGHT_START = "night_start";
    static final String KEY_NIGHT_END = "night_end";
    static final String KEY_NIGHT_BLUE_LIGHT = "night_blue_light";
    static final String KEY_NIGHT_DIMMER = "night_dimmer";

    static final String KEY_OLED_SAVER = "oled_saver";
    static final String KEY_OLED_MINUTES = "oled_minutes";
    static final String KEY_OLED_MODE = "oled_mode";

    static final String KEY_MINDFUL_DELAY = "mindful_delay_enabled";

    private boolean isMindfulDelayActive = false;
    private View mindfulDelayOverlayView = null;
    private TextView txtMindfulDelayTimer = null;
    private TextView txtMindfulDelayMsg = null;
    private TextView txtMindfulDelayAppName = null;
    private int mindfulRemainingSeconds = 0;
    private Runnable mindfulCountdownRunnable = null;
    private String currentMindfulAppKey = null;
    private String currentMindfulAppName = null;
    private final java.util.Map<String, Long> authorizedSessions = new java.util.HashMap<>();

    private static final String[] MINDFUL_MSG_OPTIONS = {
        "¿Realmente querés ver algo ahora? Esperá o volvé a Home.",
        "Pausa consciente: ¿Es una distracción o una decisión?",
        "Tomate un momento para respirar antes de entrar.",
        "Tiempo de espera activo para evitar el consumo compulsivo."
    };

    private static final String[] MINDFUL_SESSION_NAMES = {
        "Por Tiempo Personalizado",
        "Solo mientras no salga a Home",
        "Hasta apagar la pantalla / TV",
        "Todo el día (hasta medianoche)"
    };

    private static final String[][] MINDFUL_APPS = {
        {"youtube", "YouTube", "mindful_app_youtube", "com.google.android.youtube.tv", "com.google.android.youtube"},
        {"netflix", "Netflix", "mindful_app_netflix", "com.netflix.ninja", "com.netflix.mediaclient"},
        {"disney", "Disney+", "mindful_app_disney", "com.disney.disneyplus"},
        {"prime", "Prime Video", "mindful_app_prime", "com.amazon.amazonvideo.livingroom", "com.amazon.avod"},
        {"max", "Max (HBO)", "mindful_app_max", "com.wbd.stream", "com.hbo.hbonow"},
        {"star", "Star+", "mindful_app_star", "com.disney.starplus"},
        {"twitch", "Twitch", "mindful_app_twitch", "tv.twitch.android.app", "tv.twitch.android.viewer"},
        {"tiktok", "TikTok", "mindful_app_tiktok", "com.tiktok.tv"},
        {"smarttube", "SmartTube", "mindful_app_smarttube", "org.smarttube.stable", "com.teamsmart.videoplayer.tv", "com.liskovsoft.smarttubetv.beta", "com.teamsmart.videomanager.tv", "com.liskovsoft.videomanager"},
        {"stremio", "Stremio", "mindful_app_stremio", "com.stremio.one"},
        {"plex", "Plex", "mindful_app_plex", "com.plexapp.android"}
    };

    private boolean isBlueLightActive = false;
    private View blueLightOverlayView = null;

    private boolean isClockActive = false;
    private View clockOverlayView = null;
    private TextView clockTextView = null;

    private boolean isDimmerActive = false;
    private View dimmerOverlayView = null;

    private View brightnessHudOverlayView = null;
    private TextView brightnessHudTextView = null;
    private final Runnable hideBrightnessHudRunnable = new Runnable() {
        @Override
        public void run() {
            hideBrightnessHudOverlay();
        }
    };

    private View osdMessageOverlayView = null;
    private TextView osdMessageTextView = null;
    private final Runnable hideOsdMessageRunnable = new Runnable() {
        @Override
        public void run() {
            hideOsdMessageOverlay();
        }
    };

    private boolean isStillWatchingActive = false;
    private boolean isStillWatchingPromptActive = false;
    private boolean isDismissingStillWatchingKey = false;
    private int stillWatchingDismissKeyCode = 0;
    private boolean isDismissingQuickMenuKey = false;
    private boolean isDismissingAiSummaryKey = false;
    private boolean isDismissingTextTranslatorKey = false;
    private boolean isDismissingVoiceDictationKey = false;
    private View stillWatchingOverlayView = null;
    private int stillWatchingCountdownSeconds = 30;
    private long cachedStillWatchingIntervalMs = 30 * 60 * 1000L;

    private boolean isOledSaverActive = false;
    private boolean isOledSaverPromptActive = false;
    private View oledSaverOverlayView = null;
    private long cachedOledSaverDelayMs = 5 * 60 * 1000L;

    private final Runnable oledSaverRunnable = new Runnable() {
        @Override
        public void run() {
            if (isOledSaverActive) {
                showOledSaverOverlay();
            }
        }
    };

    private final Runnable nightScheduleCheckRunnable = new Runnable() {
        @Override
        public void run() {
            checkAndApplyNightSchedule();
            checkAutoBrightnessSchedules();
            handler.postDelayed(this, 60000);
        }
    };

    private final Runnable stillWatchingIntervalRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isStillWatchingActive) return;

            // 1. Check if black screen is active
            if (isBlackScreenActive) {
                Log.d(TAG, "Still watching skipped: Black Screen is active.");
                handler.postDelayed(this, cachedStillWatchingIntervalMs);
                return;
            }

            // 2. Check if device screen is interactive (screen on vs standby/off)
            try {
                PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
                if (pm != null && !pm.isInteractive()) {
                    Log.d(TAG, "Still watching skipped: Screen is not interactive (turned off / standby).");
                    handler.postDelayed(this, cachedStillWatchingIntervalMs);
                    return;
                }
            } catch (Exception ignored) {}

            // 3. Check if media / video is actively playing
            boolean isPlaying = false;
            try {
                if (audioManager != null && audioManager.isMusicActive()) {
                    isPlaying = true;
                }
            } catch (Exception ignored) {}

            if (!isPlaying) {
                Log.d(TAG, "Still watching skipped: No video/media is actively playing.");
                handler.postDelayed(this, cachedStillWatchingIntervalMs);
                return;
            }

            showStillWatchingPrompt();
        }
    };

    private final Runnable stillWatchingCountdownRunnable = new Runnable() {
        @Override
        public void run() {
            if (isStillWatchingPromptActive && stillWatchingOverlayView != null) {
                stillWatchingCountdownSeconds--;
                if (stillWatchingCountdownSeconds <= 0) {
                    onStillWatchingTimeoutExpired();
                } else {
                    updateStillWatchingPromptText();
                    handler.postDelayed(this, 1000);
                }
            }
        }
    };

    private final Runnable stillWatchingBeepRunnable = new Runnable() {
        @Override
        public void run() {
            if (isStillWatchingPromptActive && !isBlackScreenActive) {
                try {
                    PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
                    if (pm != null && !pm.isInteractive()) return;
                } catch (Exception ignored) {}

                SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
                boolean beepEnabled = prefs.getBoolean(KEY_STILL_WATCHING_BEEP, true);
                if (beepEnabled) {
                    playStillWatchingBeep();
                    int intervalSec = prefs.getInt(KEY_STILL_WATCHING_BEEP_INTERVAL, 10);
                    if (intervalSec < 1) intervalSec = 1;
                    handler.postDelayed(this, intervalSec * 1000L);
                }
            }
        }
    };

    private View systemInfoOverlayView = null;
    private View frameStepHudView = null;
    private boolean isFrameStepHudActive = false;
    private long mBaseFrameStepPositionMs = -1;
    private volatile boolean isAutoSpeedBarClickActive = false;
    private boolean isWaitingForFrameStepDownRelease = false;
    private final Runnable triggerSpeedToggleFromHudRunnable = new Runnable() {
        @Override
        public void run() {
            if (isWaitingForFrameStepDownRelease) {
                isWaitingForFrameStepDownRelease = false;
                togglePlaybackSpeed();
            }
        }
    };

    // Quick Brightness Slider fields
    private View brightnessSliderView = null;
    private boolean isBrightnessSliderActive = false;
    private float currentSliderBrightness = 50.0f;
    private final Handler sliderInactivityHandler = new Handler(Looper.getMainLooper());
    private Runnable sliderInactivityRunnable;
    private final Handler sliderHoldHandler = new Handler(Looper.getMainLooper());
    private int sliderHoldingKeyCode = -1;
    private int sliderHoldTickCount = 0;
    private Runnable sliderHoldRunnable;

    private static final float[] SLIDER_STEPS_VALUES = {1.0f, 0.5f, 0.1f, 2.0f, 5.0f};
    private static final int[] SLIDER_TIMEOUTS_MS = {3000, 2000, 4000, 5000};

    private int clockShowRetries = 0;
    private int blueLightShowRetries = 0;
    private int dimmerShowRetries = 0;

    private final Runnable clockUpdateRunnable = new Runnable() {
        @Override
        public void run() {
            updateClockText();
            handler.postDelayed(this, 1000);
        }
    };

    private class ButtonState {
        final String name;
        final int defaultClick1;
        final int defaultClick2;
        final int defaultClick3;
        final int defaultClick4;
        final int defaultClick5;
        final int defaultLong;
        final int defaultDurationMs;

        boolean isPressed = false;
        boolean isLongPressTriggered = false;
        boolean isInOverClickState = false;
        boolean isComboConsumed = false;
        int clickCount = 0;
        long lastLongPressTime = 0;
        long lastLongPressUpTime = 0;
        long lastDownUptimeMs = 0;

        final Runnable longPressRunnable = new Runnable() {
            @Override
            public void run() {
                if (isPressed && !isInOverClickState && !isComboConsumed) {
                    isLongPressTriggered = true;
                    lastLongPressTime = SystemClock.uptimeMillis();
                    SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
                    int actionId = prefs.getInt("btn_" + name + "_long_action", defaultLong);
                    Log.d(TAG, name + " long press detected! Running action: " + actionId);
                    executeAction(actionId);
                }
            }
        };

        final Runnable overClickResetRunnable = new Runnable() {
            @Override
            public void run() {
                isInOverClickState = false;
                clickCount = 0;
                Log.d(TAG, name + " over-click protection window closed. State reset to idle.");
            }
        };

        final Runnable clickTimeoutRunnable = new Runnable() {
            @Override
            public void run() {
                int count = clickCount;
                clickCount = 0;
                SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
                int actionId = 0;
                if (count == 1) {
                    actionId = prefs.getInt("btn_" + name + "_click_1_action", defaultClick1);
                } else if (count == 2) {
                    actionId = prefs.getInt("btn_" + name + "_click_2_action", defaultClick2);
                } else if (count == 3) {
                    actionId = prefs.getInt("btn_" + name + "_click_3_action", defaultClick3);
                } else if (count == 4) {
                    actionId = prefs.getInt("btn_" + name + "_click_4_action", defaultClick4);
                } else if (count >= 5) {
                    int act5 = prefs.getInt("btn_" + name + "_click_5_action", defaultClick5);
                    if (act5 > 0) {
                        actionId = act5;
                    } else {
                        actionId = prefs.getInt("btn_" + name + "_click_4_action", defaultClick4);
                    }
                }
                Log.d(TAG, name + " " + count + "-click executed (action: " + actionId + ")");
                executeAction(actionId);
            }
        };

        private int getMaxClicks() {
            SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
            if (prefs.getInt("btn_" + name + "_click_5_action", defaultClick5) > 0) {
                return 5;
            }
            if (prefs.getInt("btn_" + name + "_click_4_action", defaultClick4) > 0 || defaultClick4 > 0) {
                return 4;
            }
            if (prefs.getInt("btn_" + name + "_click_3_action", defaultClick3) > 0 || defaultClick3 > 0) {
                return 3;
            }
            if (prefs.getInt("btn_" + name + "_click_2_action", defaultClick2) > 0 || defaultClick2 > 0) {
                return 2;
            }
            return 1;
        }

        ButtonState(String name, int defaultClick1, int defaultClick2, int defaultClick3, int defaultClick4, int defaultLong, int defaultDurationMs) {
            this(name, defaultClick1, defaultClick2, defaultClick3, defaultClick4, 0, defaultLong, defaultDurationMs);
        }

        ButtonState(String name, int defaultClick1, int defaultClick2, int defaultClick3, int defaultClick4, int defaultClick5, int defaultLong, int defaultDurationMs) {
            this.name = name;
            this.defaultClick1 = defaultClick1;
            this.defaultClick2 = defaultClick2;
            this.defaultClick3 = defaultClick3;
            this.defaultClick4 = defaultClick4;
            this.defaultClick5 = defaultClick5;
            this.defaultLong = defaultLong;
            this.defaultDurationMs = defaultDurationMs;
        }

        void onDown() {
            if (isInOverClickState) {
                handler.removeCallbacks(overClickResetRunnable);
                handler.postDelayed(overClickResetRunnable, 400);
                return;
            }
            if (isPressed) {
                // Previous ACTION_UP was dropped; reset stale state before handling fresh press
                cancel();
            }
            isPressed = true;
            isLongPressTriggered = false;
            isComboConsumed = false;
            lastDownUptimeMs = SystemClock.uptimeMillis();
            SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
            int durationMs = prefs.getInt("btn_" + name + "_long_duration_ms", defaultDurationMs);
            Log.d(TAG, name + " DOWN, starting long-press timer with duration: " + durationMs);
            handler.postDelayed(longPressRunnable, durationMs);
        }

        void onUp() {
            handler.removeCallbacks(longPressRunnable);
            if (isComboConsumed) {
                isComboConsumed = false;
                isPressed = false;
                isLongPressTriggered = false;
                clickCount = 0;
                Log.d(TAG, name + " UP after combo consumed. Suppressed normal clicks.");
                return;
            }
            if (isInOverClickState) {
                handler.removeCallbacks(overClickResetRunnable);
                handler.postDelayed(overClickResetRunnable, 400);
                Log.d(TAG, name + " extra click absorbed within over-click window. Ignored to prevent accidental triggers.");
                isPressed = false;
                isLongPressTriggered = false;
                return;
            }
            if (isLongPressTriggered) {
                lastLongPressUpTime = SystemClock.uptimeMillis();
            }
            if (!isLongPressTriggered && isPressed) {
                clickCount++;
                handler.removeCallbacks(clickTimeoutRunnable);
                int maxClicks = getMaxClicks();
                if (clickCount >= maxClicks && maxClicks >= 2) {
                    clickTimeoutRunnable.run();
                    isInOverClickState = true;
                    handler.removeCallbacks(overClickResetRunnable);
                    handler.postDelayed(overClickResetRunnable, 400);
                } else {
                    handler.postDelayed(clickTimeoutRunnable, 300);
                }
            }
            isPressed = false;
            isLongPressTriggered = false;
        }

        void markComboConsumed() {
            isComboConsumed = true;
            handler.removeCallbacks(longPressRunnable);
            handler.removeCallbacks(clickTimeoutRunnable);
            clickCount = 0;
        }

        void cancel() {
            handler.removeCallbacks(longPressRunnable);
            handler.removeCallbacks(clickTimeoutRunnable);
            handler.removeCallbacks(overClickResetRunnable);
            clickCount = 0;
            isInOverClickState = false;
            isPressed = false;
            isLongPressTriggered = false;
            isComboConsumed = false;
            lastDownUptimeMs = 0;
        }
    }

    private final ButtonState muteState = new ButtonState("mute", 1, 7, 8, 23, 2, 500);
    private final ButtonState youtube190State = new ButtonState("youtube_190", 5, 4, 33, 0, 18, 500);
    private final ButtonState youtube189State = new ButtonState("youtube_189", 5, 0, 33, 0, 4, 2000);

    private long lastMuteDownTime = 0;
    private long lastMuteUpTime = 0;
    private long lastYouTubeDownTime = 0;
    private long lastYouTubeUpTime = 0;

    private long lastAutoPauseTime = 0;
    private long lastCountdownDetectTime = 0;
    private boolean isLastPlaylistItem = false;
    private String lastSeenMediaTitle = null;
    private static final java.util.regex.Pattern PATTERN_PLAYLIST_VIDEOS =
        java.util.regex.Pattern.compile("(\\d+)\\s+(videos?|elementos?)", java.util.regex.Pattern.CASE_INSENSITIVE);
    private static final java.util.regex.Pattern PATTERN_PLAYLIST_INDEX =
        java.util.regex.Pattern.compile("(\\d+)\\s*(/|de|of)\\s*(\\d+)", java.util.regex.Pattern.CASE_INSENSITIVE);

    private SharedPreferences cachedOverlayPrefs = null;
    private volatile boolean cachedCombosEnabled = true;
    private long lastInactivityTimerResetTime = 0;

    public SharedPreferences getOverlayPrefs() {
        if (cachedOverlayPrefs == null) {
            cachedOverlayPrefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
            cachedCombosEnabled = cachedOverlayPrefs.getBoolean("btn_combos_enabled", true);
        }
        return cachedOverlayPrefs;
    }

    public boolean isCombosEnabled() {
        if (cachedOverlayPrefs == null) {
            getOverlayPrefs();
        }
        return cachedCombosEnabled;
    }

    public void updateCombosEnabled(boolean enabled) {
        cachedCombosEnabled = enabled;
    }
    private long lastMediaTitleSetTime = 0;
    private static final java.util.regex.Pattern TIME_PATTERN = 
        java.util.regex.Pattern.compile("(\\d?\\d:\\d\\d(:\\d\\d)?)\\s*(/|of|de)\\s*(\\d?\\d:\\d\\d(:\\d\\d)?)", java.util.regex.Pattern.CASE_INSENSITIVE);

    private final Runnable autoPauseCheckRunnable = new Runnable() {
        @Override
        public void run() {
            try {
                checkAutoPause();
            } catch (Exception e) {
                Log.e(TAG, "Error in autoPauseCheckRunnable", e);
            }
            handler.postDelayed(this, 1000);
        }
    };

    private static class ScreenInfo {
        final java.util.ArrayList<String> texts = new java.util.ArrayList<>();
        boolean isProgressBarNearEnd = false;
    }

    private void checkAutoPause() {
        SharedPreferences op = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
        int mode = op.getInt("auto_pause_mode", 0);
        if (mode == 0) return; // Disabled
        Log.d(TAG, "checkAutoPause tick: mode=" + mode);
        checkUpNextDismissal();

        long now = SystemClock.elapsedRealtime();
        if (now - lastAutoPauseTime < 15000) { // 15s cooldown
            return;
        }

        java.util.List<android.view.accessibility.AccessibilityWindowInfo> windows = getWindows();
        if (windows == null || windows.isEmpty()) {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root != null) {
                processRootNode(root, mode, now);
                root.recycle();
            }
            return;
        }

        for (android.view.accessibility.AccessibilityWindowInfo window : windows) {
            AccessibilityNodeInfo root = window.getRoot();
            if (root != null) {
                boolean processed = processRootNode(root, mode, now);
                root.recycle();
                if (processed) {
                    break;
                }
            }
        }
    }

    private boolean processRootNode(AccessibilityNodeInfo root, int mode, long now) {
        CharSequence pkgSeq = root.getPackageName();
        if (pkgSeq == null) return false;
        String pkg = pkgSeq.toString();

        if (isExcludedPackage(pkg)) return false;

        boolean isKnownStreaming = pkg.contains("youtube")
                || pkg.contains("netflix")
                || pkg.contains("disney")
                || pkg.contains("smarttube")
                || pkg.contains("amazonvideo")
                || pkg.contains("primevideo")
                || pkg.contains("max")
                || pkg.contains("stremio")
                || pkg.contains("plex")
                || pkg.contains("paramountplus");

        boolean musicActive = (audioManager != null && audioManager.isMusicActive());
        
        if (!isKnownStreaming && !musicActive) {
            return false;
        }

        ScreenInfo info = new ScreenInfo();
        scanScreen(root, info);
        Log.d(TAG, "processRootNode: pkg=" + pkg + ", mode=" + mode + ", isMusic=" + musicActive + ", texts=" + info.texts);

        if (info.texts.isEmpty() && !info.isProgressBarNearEnd) {
            return false;
        }

        // Check playlist progress and auto-detect total count (e.g. "1/2", "5/5", "10 / 10", "12 de 12", "Watch Later • 5/5")
        for (String text : info.texts) {
            java.util.regex.Matcher m = PATTERN_PLAYLIST_INDEX.matcher(text);
            if (m.find()) {
                try {
                    int curIdx = Integer.parseInt(m.group(1));
                    int total = Integer.parseInt(m.group(3));
                    if (total > 0) {
                        getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE).edit().putInt("auto_pause_playlist_count", total).apply();
                        Log.d(TAG, "Auto pause: Auto-detected playlist total: " + total + " (cur=" + curIdx + ")");
                    }
                    if (total > 0 && curIdx >= total) {
                        isLastPlaylistItem = true;
                        Log.d(TAG, "Auto pause: Playlist is at last item (" + curIdx + "/" + total + ")");
                    } else if (total > 0 && curIdx < total) {
                        isLastPlaylistItem = false;
                    }
                } catch (Exception ignored) {}
            }
            java.util.regex.Matcher mVids = PATTERN_PLAYLIST_VIDEOS.matcher(text);
            if (mVids.find()) {
                try {
                    int total = Integer.parseInt(mVids.group(1));
                    if (total > 0 && total <= 500) {
                        getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE).edit().putInt("auto_pause_playlist_count", total).apply();
                        Log.d(TAG, "Auto pause: Auto-detected playlist header count: " + total + " videos");
                    }
                } catch (Exception ignored) {}
            }
        }

        // 1. Check countdown
        if (checkAutoplayCountdown(info.texts)) {
            lastCountdownDetectTime = now;
            Log.d(TAG, "Auto pause: countdown detected! mode=" + mode + ", isLastItem=" + isLastPlaylistItem);
            if (mode == 1 || mode == 3 || mode == 4 || (mode == 2 && isLastPlaylistItem)) {
                triggerAutoPause();
                isLastPlaylistItem = false;
                return true;
            }
        }

        // 2. Check ProgressBar near end
        if (info.isProgressBarNearEnd) {
            Log.d(TAG, "Auto pause: ProgressBar near end detected!");
            if (mode == 1 || mode == 3 || mode == 4 || (mode == 2 && isLastPlaylistItem)) {
                triggerAutoPause();
                isLastPlaylistItem = false;
                return true;
            }
        }

        // 3. Check time text near end
        for (String text : info.texts) {
            if (checkTimeText(text)) {
                Log.d(TAG, "Auto pause: Time text near end detected: " + text);
                if (mode == 1 || mode == 3 || mode == 4 || (mode == 2 && isLastPlaylistItem)) {
                    triggerAutoPause();
                    isLastPlaylistItem = false;
                    return true;
                }
            }
        }

        // 4. Check safety transition pause
        if (now - lastCountdownDetectTime < 15000) {
            for (String text : info.texts) {
                if (checkTimeTextAtStart(text)) {
                    Log.d(TAG, "Auto pause: Safety pause triggered for start of video: " + text);
                    if (mode == 1 || mode == 3 || mode == 4 || (mode == 2 && isLastPlaylistItem)) {
                        triggerAutoPause();
                        isLastPlaylistItem = false;
                        return true;
                    }
                }
            }
        }

        // 5. Track video title change across playlist / recommendations
        String candidateTitle = null;
        for (String text : info.texts) {
            if (text != null && text.length() >= 6 && !text.contains(":") && !text.matches(".*\\d+/\\d+.*") && !checkKeywords(text)) {
                candidateTitle = text;
                break;
            }
        }
        if (candidateTitle != null) {
            if (lastSeenMediaTitle == null) {
                lastSeenMediaTitle = candidateTitle;
                lastMediaTitleSetTime = now;
            } else if (!lastSeenMediaTitle.equalsIgnoreCase(candidateTitle)) {
                if (now - lastMediaTitleSetTime > 12000) {
                    Log.d(TAG, "Auto pause: Title change detected: '" + lastSeenMediaTitle + "' -> '" + candidateTitle + "'");
                    lastSeenMediaTitle = candidateTitle;
                    lastMediaTitleSetTime = now;
                    if (mode == 1 || mode == 4 || (mode == 2 && isLastPlaylistItem)) {
                        triggerAutoPause();
                        isLastPlaylistItem = false;
                        return true;
                    } else if (mode == 3) {
                        SharedPreferences op = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
                        int count = op.getInt("auto_pause_custom_count", 1);
                        if (count <= 1) {
                            triggerAutoPause();
                            return true;
                        } else {
                            op.edit().putInt("auto_pause_custom_count", count - 1).apply();
                        }
                    }
                } else {
                    lastSeenMediaTitle = candidateTitle;
                }
            }
        }
        
        return false;
    }

    private boolean isExcludedPackage(String pkg) {
        if (pkg == null) return true;
        return pkg.equals("com.nitsutech.omnitv")
                || pkg.equals("com.google.android.tvlauncher")
                || pkg.equals("com.google.android.apps.tv.launcherx")
                || pkg.equals("com.android.launcher")
                || pkg.equals("com.android.tv.settings")
                || pkg.equals("com.google.android.tv.settings")
                || pkg.equals("com.android.systemui")
                || pkg.equals("com.google.android.inputmethod.latin")
                || pkg.equals("com.android.providers.media")
                || pkg.equals("android");
    }

    private boolean isLauncherPackage(String pkg) {
        if (pkg == null) return false;
        return pkg.equals("com.google.android.tvlauncher")
                || pkg.equals("com.google.android.apps.tv.launcherx")
                || pkg.equals("com.android.launcher");
    }

    private int playlistVideosPlayed = 0;

    public static final String KEY_AUTO_DISMISS_UP_NEXT = "auto_dismiss_up_next";
    private long currentVideoDuration = 0;
    private long lastDismissUpNextTime = 0;

    public void onStreamingVideoChanged(String pkg, String title, String artist, long duration) {
        onStreamingVideoChanged(pkg, title, artist, duration, null);
    }

    public void onStreamingVideoChanged(String pkg, String title, String artist, long duration, String mediaId) {
        lastDismissUpNextTime = 0; // Reset dismissal on video change
        if (duration > 0) {
            currentVideoDuration = duration;
            getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE).edit().putLong("last_known_video_duration", duration).apply();
        }
        if (title == null || title.isEmpty()) return;
        Log.d(TAG, "onStreamingVideoChanged: pkg=" + pkg + ", title='" + title + "', artist='" + artist + "', dur=" + duration + ", mediaId=" + mediaId);

        int fpsTitle = detectFpsFromTitle(title);
        if (fpsTitle > 0) {
            setDetectedVideoFps(fpsTitle);
            Log.d(TAG, "Detected " + detectedVideoFps + " FPS from video title: " + title);
        } else if (pkg != null && (pkg.contains("smarttube") || pkg.contains("youtube"))) {
            com.nitsutech.omnitv.vot.YouTubeCaptionFetcher.fetchVideoFpsAsync(title, artist, mediaId);
        }
        
        try {
            com.nitsutech.omnitv.vot.VotManager.getInstance(this).onVideoChanged(pkg, title, artist, duration, mediaId);
        } catch (Exception e) {
            Log.e(TAG, "Error notifying VotManager of video change", e);
        }

        try {
            com.nitsutech.omnitv.ai.AiSummaryOverlay.getInstance().onVideoChanged(title, mediaId);
        } catch (Exception e) {
            Log.e(TAG, "Error notifying AiSummaryOverlay of video change", e);
        }

        SharedPreferences op = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
        int mode = op.getInt("auto_pause_mode", 0);
        if (mode == 0) return;

        long now = SystemClock.elapsedRealtime();
        if (now - lastAutoPauseTime < 8000) return;

        if (lastSeenMediaTitle == null) {
            lastSeenMediaTitle = title;
            lastMediaTitleSetTime = now;
            playlistVideosPlayed = 1;
            Log.d(TAG, "Initial video registered from MediaSession: " + title + " (Video 1 of playlist)");
            return;
        }

        if (!lastSeenMediaTitle.equalsIgnoreCase(title)) {
            playlistVideosPlayed++;
            Log.d(TAG, "Video transition confirmed via MediaSession! ('" + lastSeenMediaTitle + "' -> '" + title + "'). Videos count in session: " + playlistVideosPlayed);
            lastSeenMediaTitle = title;
            lastMediaTitleSetTime = now;

            if (mode == 1) { // Al terminar video actual (1 sola vez)
                Log.d(TAG, "Executing Auto-Pause (Mode 1: 1 sola vez)");
                MediaNotificationListener.pauseAllActiveMedia(this);
                triggerAutoPause();
            } else if (mode == 2) { // Al terminar Lista (N videos)
                int totalInList = op.getInt("auto_pause_playlist_count", 2);
                if (playlistVideosPlayed > totalInList) {
                    Log.d(TAG, "Executing Auto-Pause on playlist end! (List had " + totalInList + " videos, extra video started: " + title + ")");
                    MediaNotificationListener.pauseAllActiveMedia(this);
                    triggerAutoPause();
                    playlistVideosPlayed = 0; // Reset for next playlist
                } else {
                    Log.d(TAG, "Playlist video " + playlistVideosPlayed + "/" + totalInList + " started normally, continuing playback.");
                }
            } else if (mode == 3) { // Permanente (Cada cambio de video)
                Log.d(TAG, "Executing Auto-Pause (Mode 3: Permanente)");
                MediaNotificationListener.pauseAllActiveMedia(this);
                triggerAutoPause();
            }
        }
    }

    private long lastPlaybackPosition = 0;
    private long lastPlaybackPositionSetTime = 0;

    public void onStreamingPlaybackStateChanged(String pkg, int state, long position) {
        if (pkg == null || (!pkg.contains("youtube") && !pkg.contains("smarttube"))) return;
        lastPlaybackPosition = position;
        lastPlaybackPositionSetTime = SystemClock.elapsedRealtime();

        try {
            com.nitsutech.omnitv.vot.VotManager.getInstance(this).onPlaybackStateChanged(pkg, state, position);
        } catch (Exception e) {
            Log.e(TAG, "Error notifying VotManager of playback state change", e);
        }

        // If the user rewinds/seeks back before the final 22s, unlock dismissal immediately
        if (currentVideoDuration > 30000 && position < (currentVideoDuration - 22000)) {
            lastDismissUpNextTime = 0;
        }

        checkUpNextDismissal();
    }

    private void checkUpNextDismissal() {
        SharedPreferences op = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
        boolean autoDismiss = op.getBoolean(KEY_AUTO_DISMISS_UP_NEXT, true);
        if (!autoDismiss) return;

        if (currentVideoDuration <= 0) {
            currentVideoDuration = op.getLong("last_known_video_duration", 0);
        }
        if (currentVideoDuration <= 30000) return;

        long curPos = lastPlaybackPosition;
        if (lastPlaybackPositionSetTime > 0) {
            curPos += (SystemClock.elapsedRealtime() - lastPlaybackPositionSetTime);
        }

        // Trigger dismissal during final 17.5 seconds (ensures card is already mounted on screen)
        if (curPos >= (currentVideoDuration - 17500) && curPos < (currentVideoDuration - 1000)) {
            long now = SystemClock.elapsedRealtime();
            if (now - lastDismissUpNextTime > 25000) {
                lastDismissUpNextTime = now;
                Log.d(TAG, "Triggering automatic Up Next card dismissal at pos=" + curPos + "/" + currentVideoDuration);
                dismissUpNextCard();
            }
        }
    }

    private void dismissUpNextCard() {
        try {
            boolean sent = performGlobalAction(GLOBAL_ACTION_BACK);
            Log.d(TAG, "Sent GLOBAL_ACTION_BACK for Up Next card dismissal: success=" + sent);
        } catch (Exception e) {
            Log.e(TAG, "Failed to send hardware back key", e);
        }
    }

    private void sendMediaPause() {
        try {
            if (audioManager != null) {
                audioManager.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE));
                audioManager.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,   KeyEvent.KEYCODE_MEDIA_PAUSE));
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to send media pause", e);
        }
    }

    private void scanScreen(AccessibilityNodeInfo node, ScreenInfo info) {
        if (node == null) return;

        // Check SeekBar/ProgressBar range info
        if (node.getClassName() != null) {
            String className = node.getClassName().toString();
            if (className.contains("SeekBar") || className.contains("ProgressBar")) {
                AccessibilityNodeInfo.RangeInfo range = node.getRangeInfo();
                if (range != null) {
                    float max = range.getMax();
                    float current = range.getCurrent();
                    if (max > 0) {
                        if (max == 100.0f || max == 1.0f) {
                            float ratio = current / max;
                            if (ratio > 0.985f && ratio < 1.0f) {
                                info.isProgressBarNearEnd = true;
                            }
                        } else if (max > 100.0f) {
                            float remaining = max - current;
                            if (remaining > 0 && remaining <= 10) {
                                info.isProgressBarNearEnd = true;
                            }
                        }
                    }
                }
            }
        }

        // Collect texts
        CharSequence txtSeq = node.getText();
        if (txtSeq != null && txtSeq.length() > 0) {
            info.texts.add(txtSeq.toString().toLowerCase(Locale.ROOT));
        }
        CharSequence descSeq = node.getContentDescription();
        if (descSeq != null && descSeq.length() > 0) {
            info.texts.add(descSeq.toString().toLowerCase(Locale.ROOT));
        }

        // Recurse children
        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) {
                scanScreen(child, info);
                child.recycle();
            }
        }
    }

    private boolean checkTimeText(String str) {
        if (str == null || str.isEmpty()) return false;
        java.util.regex.Matcher m = TIME_PATTERN.matcher(str);
        if (m.find()) {
            String currentStr = m.group(1);
            String totalStr = m.group(4);
            int currentSecs = parseTimeToSeconds(currentStr);
            int totalSecs = parseTimeToSeconds(totalStr);
            if (currentSecs > 0 && totalSecs > 0) {
                int remaining = totalSecs - currentSecs;
                if (remaining >= 2 && remaining <= 12) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean checkTimeTextAtStart(String str) {
        if (str == null || str.isEmpty()) return false;
        java.util.regex.Matcher m = TIME_PATTERN.matcher(str);
        if (m.find()) {
            String currentStr = m.group(1);
            int currentSecs = parseTimeToSeconds(currentStr);
            if (currentSecs >= 0 && currentSecs <= 3) {
                return true;
            }
        }
        return false;
    }

    private boolean checkAutoplayCountdown(java.util.ArrayList<String> texts) {
        boolean hasMediaKeyword = false;
        boolean hasCountdownDigit = false;
        
        for (String text : texts) {
            // Direct match with regex
            if (text.matches(".*(siguiente|next|autoplay|reproducir|comienza|starts?|canción|cancion)\\s*(en|in)?\\s*\\d+\\s*(s|seg|segundos|seconds)?.*")) {
                Log.d(TAG, "Autoplay countdown matched regex: " + text);
                return true;
            }
            
            if (text.contains("cancelar") || text.contains("cancel") 
                    || text.contains("reproducir ahora") || text.contains("play now")) {
                Log.d(TAG, "Autoplay countdown matched cancel/play now button: " + text);
                return true;
            }
            
            if (text.contains("siguiente") || text.contains("next") 
                    || text.contains("canción") || text.contains("cancion")
                    || text.contains("reproducir") || text.contains("play")) {
                hasMediaKeyword = true;
            }
            
            String trimmed = text.trim();
            if (trimmed.length() >= 1 && trimmed.length() <= 2) {
                try {
                    int val = Integer.parseInt(trimmed);
                    if (val >= 1 && val <= 15) {
                        hasCountdownDigit = true;
                    }
                } catch (NumberFormatException ignored) {}
            }
        }
        
        if (hasMediaKeyword && hasCountdownDigit) {
            Log.d(TAG, "Autoplay countdown matched keyword + digit combination");
            return true;
        }
        
        return false;
    }

    private boolean checkKeywords(String str) {
        if (str == null || str.isEmpty()) return false;
        String lower = str.toLowerCase(Locale.ROOT);
        return lower.contains("siguiente episodio")
                || lower.contains("next episode")
                || lower.contains("siguiente video")
                || lower.contains("next video")
                || lower.contains("reproducir siguiente")
                || lower.contains("play next")
                || (lower.contains("siguiente en") && (lower.contains("segundos") || lower.contains("seg")))
                || (lower.contains("next in") && (lower.contains("seconds") || lower.contains("sec")))
                || lower.contains("comenzará en")
                || lower.contains("starts in");
    }

    private int parseTimeToSeconds(String timeStr) {
        if (timeStr == null) return -1;
        String[] parts = timeStr.split(":");
        try {
            if (parts.length == 2) {
                int mins = Integer.parseInt(parts[0].trim());
                int secs = Integer.parseInt(parts[1].trim());
                return mins * 60 + secs;
            } else if (parts.length == 3) {
                int hours = Integer.parseInt(parts[0].trim());
                int mins = Integer.parseInt(parts[1].trim());
                int secs = Integer.parseInt(parts[2].trim());
                return hours * 3600 + mins * 60 + secs;
            }
        } catch (NumberFormatException ignored) {}
        return -1;
    }

    private void triggerAutoPause() {
        lastAutoPauseTime = SystemClock.elapsedRealtime();
        Log.d(TAG, "Executing Auto Pause!");

        // Send KEYCODE_MEDIA_PAUSE with retry
        try {
            if (audioManager != null) {
                long eventTime = SystemClock.uptimeMillis();
                audioManager.dispatchMediaKeyEvent(new KeyEvent(eventTime, eventTime, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE, 0));
                audioManager.dispatchMediaKeyEvent(new KeyEvent(eventTime, eventTime, KeyEvent.ACTION_UP,   KeyEvent.KEYCODE_MEDIA_PAUSE, 0));
                Log.d(TAG, "Sent KEYCODE_MEDIA_PAUSE for auto pause");

                handler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            if (audioManager != null && audioManager.isMusicActive()) {
                                long t = SystemClock.uptimeMillis();
                                audioManager.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, 0));
                                audioManager.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_UP,   KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, 0));
                                Log.d(TAG, "Sent fallback KEYCODE_MEDIA_PLAY_PAUSE for auto pause");
                            }
                        } catch (Exception ignored) {}
                    }
                }, 250);
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to send media pause key", e);
        }

        SharedPreferences op = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);

        // Turn screen black if configured
        boolean turnBlack = op.getBoolean("auto_pause_black_screen", false);
        if (turnBlack) {
            showBlackScreen();
        }

        // Adjust mode/counters: Only mode 1 (1 sola vez) disables itself
        int mode = op.getInt("auto_pause_mode", 0);
        if (mode == 1) {
            op.edit().putInt("auto_pause_mode", 0).apply();
            Log.d(TAG, "Auto pause mode set to Disabled after execution (was Mode 1: 1 sola vez)");
        } else {
            Log.d(TAG, "Auto pause mode preserved in mode: " + mode);
        }
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        Log.d(TAG, "Service connected and ready to intercept keys");
        audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);
        QuickMenuOverlay.getInstance().preWarm(this);
        com.nitsutech.omnitv.ai.AiSummaryOverlay.clearSavedConversationIfExpired(this);
        com.nitsutech.omnitv.ai.AiSummaryEngine.fetchAvailableGeminiModelsAsync(this, null);
        com.nitsutech.omnitv.ai.AiSummaryEngine.fetchAvailableOpenRouterModelsAsync(this, null);
        
        try {
            android.accessibilityservice.AccessibilityServiceInfo info = getServiceInfo();
            if (info != null) {
                info.flags |= android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
                info.flags &= ~android.accessibilityservice.AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS;
                info.flags |= android.accessibilityservice.AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS;
                info.eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED | AccessibilityEvent.TYPE_WINDOWS_CHANGED;
                setServiceInfo(info);
                Log.d(TAG, "AccessibilityServiceInfo configured programmatically.");
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to set AccessibilityServiceInfo programmatically", e);
        }

        try {
            android.service.notification.NotificationListenerService.requestRebind(
                    new ComponentName(this, MediaNotificationListener.class));
            Log.d(TAG, "Requested rebind for MediaNotificationListener");
        } catch (Exception e) {
            Log.e(TAG, "Failed to requestRebind for MediaNotificationListener", e);
        }

        // Reattach VOT to the currently playing session after app/service restart or APK update.
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                try {
                    com.nitsutech.omnitv.vot.VotManager vot =
                            com.nitsutech.omnitv.vot.VotManager.getInstance(ButtonMappingService.this);
                    if (vot.isEnabled()) {
                        vot.ensurePlaybackMonitor();
                        com.nitsutech.omnitv.MediaNotificationListener.syncActiveMediaSessionToVot(vot);
                    }
                } catch (Exception e) {
                    Log.e(TAG, "Unable to restore VOT media session after service connection", e);
                }
            }
        }, 1500);

        final SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
        if (!prefs.getBoolean("migrated_yt_triple_music_v1", false)) {
            prefs.edit()
                .putInt("btn_youtube_190_click_3_action", 33)
                .putInt("btn_youtube_189_click_3_action", 33)
                .putBoolean("migrated_yt_triple_music_v1", true)
                .apply();
            Log.d(TAG, "Migrated YouTube triple-click to action 33 (YouTube Music)");
        }
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                checkDaytimeDimmerReset();
                if (prefs.getBoolean(KEY_BLUE_LIGHT, false)) showBlueLightOverlay();
                if (prefs.getBoolean(KEY_CLOCK, true)) showClockOverlay();
                if (prefs.getBoolean(KEY_DIMMER, false)) showDimmerOverlay();
                if (prefs.getBoolean(KEY_STILL_WATCHING, false)) startStillWatchingTimer();
                if (prefs.getBoolean(KEY_OLED_SAVER, false)) startOledSaverTimer();
                if (prefs.getBoolean("scheduled_sleep_enabled", false)) {
                    ScheduledSleepReceiver.scheduleNextAlarm(ButtonMappingService.this);
                }
            }
        }, 500);

        // Auto-pause playlist check disabled for performance

        // Start night schedule checker
        handler.postDelayed(nightScheduleCheckRunnable, 3000);

        startOrUpdateRemoteApiServer();

        // Register screen state and service actions receiver
        try {
            IntentFilter filter = new IntentFilter();
            filter.addAction(Intent.ACTION_SCREEN_ON);
            filter.addAction(Intent.ACTION_SCREEN_OFF);
            filter.addAction("com.nitsutech.omnitv.ACTION_TRANSLATE_SCREEN");
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(screenStateReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(screenStateReceiver, filter);
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to register screenStateReceiver", e);
        }
    }

    private final BroadcastReceiver screenStateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || intent.getAction() == null) return;
            if ("com.nitsutech.omnitv.ACTION_TRANSLATE_SCREEN".equals(intent.getAction())) {
                triggerScreenTranslation();
                return;
            }
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                Log.d(TAG, "Screen OFF detected! Auto-dismissing black screen if active.");
                if (isBlackScreenActive || blackOverlayView != null) {
                    dismissBlackScreen();
                    isDismissingBlackScreenKey = false;
                    blackScreenDismissKeyCode = 0;
                    resetButtonStateMachines();
                }
                return;
            }
            if (Intent.ACTION_SCREEN_ON.equals(intent.getAction())) {
                Log.d(TAG, "Screen ON detected! Performing auto-reset of temporary modes.");
                if (isBlackScreenActive || blackOverlayView != null) {
                    Log.d(TAG, "Screen ON: Dismissing black screen overlay.");
                    dismissBlackScreen();
                    isDismissingBlackScreenKey = false;
                    blackScreenDismissKeyCode = 0;
                    resetButtonStateMachines();
                }
                checkDaytimeDimmerReset();
                SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
                if (prefs.getBoolean(KEY_CINE_MODE, false)) {
                    prefs.edit().putBoolean(KEY_CINE_MODE, false).apply();
                    if (isBlueLightActive) hideBlueLightOverlay();
                    if (isDimmerActive) hideDimmerOverlay();
                }
                resetStillWatchingTimerOnKeyPress();
                resetOledSaverTimerOnKeyPress();
                int sessMode = prefs.getInt("mindful_delay_session_mode", 0);
                if (sessMode == 2 && !authorizedSessions.isEmpty()) {
                    authorizedSessions.clear();
                    Log.d(TAG, "Screen ON detected! Cleared screen-based mindful sessions.");
                }
            }
        }
    };

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && intent.getAction() != null) {
            String action = intent.getAction();
            Log.d(TAG, "onStartCommand received action: " + action);
            handleAction(action, intent.getExtras());
        }
        return START_STICKY;
    }

    public void handleAction(String action, android.os.Bundle extras) {
        Log.d(TAG, "handleAction: " + action);
        switch (action) {
            case "ACTION_CHECK_DAYTIME_RESET": checkDaytimeDimmerReset(); break;
            case "ACTION_CHECK_AUTO_BRIGHTNESS_SCHEDULES": checkAutoBrightnessSchedules(); break;
            case "ACTION_SHOW_BLACK_SCREEN": showBlackScreen(); break;
            case "ACTION_TOGGLE_GRAYSCALE": ToggleUtils.toggleGrayscale(getApplicationContext()); break;
            case "ACTION_TOGGLE_BLUE_LIGHT": toggleBlueLight(); break;
            case "ACTION_SET_BLUE_LIGHT_LEVEL":
                int lvl = extras != null ? extras.getInt("level", 0) : 0;
                setBlueLightLevel(lvl);
                break;
            case "ACTION_SET_BLUE_LIGHT_PCT":
                int pct = extras != null ? extras.getInt("pct", 0) : 0;
                setBlueLightPct(pct);
                break;
            case "ACTION_TOGGLE_CLOCK": toggleClock(); break;
            case "ACTION_UPDATE_CLOCK":
                if (isClockActive) {
                    hideClockOverlay();
                    showClockOverlay();
                }
                break;
            case "ACTION_SET_DIMMER_BRIGHTNESS":
                if (extras != null) {
                    int pVal = extras.getInt("pct", 50);
                    setDimmerBrightness(pVal);
                }
                break;
            case "ACTION_TOGGLE_DIMMER": toggleDimmer(); break;
            case "ACTION_TOGGLE_STILL_WATCHING":
            case "ACTION_UPDATE_STILL_WATCHING": updateStillWatching(); break;
            case "ACTION_TEST_STILL_WATCHING_BEEP": playStillWatchingBeep(); break;
            case "ACTION_TOGGLE_NIGHT_SCHEDULE":
            case "ACTION_UPDATE_NIGHT_SCHEDULE":
                checkAndApplyNightSchedule();
                break;
            case "ACTION_TOGGLE_OLED_SAVER":
            case "ACTION_UPDATE_OLED_SAVER":
                updateOledSaver();
                break;
            case "ACTION_TOGGLE_CINE_MODE": toggleCineMode(); break;
            case "ACTION_SHOW_SYSTEM_INFO": showSystemInfoOverlay(); break;
            case "ACTION_REBOOT": rebootDevice(); break;
            case "ACTION_OPEN_SYSTEM": openSystemSettings(); break;
            case "ACTION_OPEN_BLUETOOTH": openBluetoothSettings(); break;
            case "ACTION_OPEN_DEVELOPER_OPTIONS": openDeveloperOptions(); break;
            case "ACTION_TOGGLE_ADB_WIFI": toggleAdbWifiDebug(); break;
            case "ACTION_CYCLE_BRIGHTNESS": cycleBrightness(); break;
            case "ACTION_CYCLE_BRIGHTNESS_REVERSE": cycleBrightnessReverse(); break;
            case "ACTION_SHOW_BRIGHTNESS_SLIDER": showQuickBrightnessSlider(); break;
            case "ACTION_SHOW_BRIGHTNESS_HUD": {
                if (extras != null) {
                    int hudPct = extras.getInt("pct", -1);
                    int curIdx = extras.getInt("cur_idx", 1);
                    int total = extras.getInt("total", 1);
                    if (hudPct < 0) {
                        SharedPreferences sp = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
                        hudPct = sp.getInt("dimmer_brightness_pct", 50);
                    }
                    showBrightnessHud(hudPct, curIdx, total);
                } else {
                    SharedPreferences sp = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
                    int cur = sp.getInt("dimmer_brightness_pct", 50);
                    String levelsStr = sp.getString("brightness_levels_list", "80,50,20");
                    String[] parts = levelsStr.split(",");
                    int closestIdx = 0;
                    if (parts.length > 0) {
                        int minDiff = Integer.MAX_VALUE;
                        for (int i = 0; i < parts.length; i++) {
                            try {
                                int lVal = Integer.parseInt(parts[i].trim());
                                int diff = Math.abs(cur - lVal);
                                if (diff < minDiff) { minDiff = diff; closestIdx = i; }
                            } catch (Exception ignored) {}
                        }
                    }
                    showBrightnessHud(cur, closestIdx + 1, parts.length > 0 ? parts.length : 1);
                }
                break;
            }
            case "ACTION_REORDER_OVERLAYS": reorderOverlaysOnTop(); break;
            case "ACTION_OPEN_QUICK_MENU": openQuickMenu(); break;
            case "ACTION_UPDATE_SCHEDULED_SLEEP": ScheduledSleepReceiver.scheduleNextAlarm(this); break;
            case "ACTION_SCHEDULED_POWER_OFF":
                triggerScheduledPowerOff();
                break;
            case "ACTION_PAUSE_SCREEN_OFF":
            case "ACTION_PAUSE_AND_SCREEN_OFF": pauseMediaAndBlackScreen(); break;
            case "ACTION_TOGGLE_SUBTITLES": toggleSubtitles(); break;
            case "ACTION_SKIP_PREVIOUS_VIDEO": skipToPreviousVideo(); break;
            case "ACTION_SKIP_NEXT_VIDEO": skipToNextVideo(); break;
            case "ACTION_TOGGLE_SPEED":
                handler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        togglePlaybackSpeed();
                    }
                }, 200);
                break;
            case "ACTION_TEST_MINDFUL_DELAY":
                showMindfulDelayOverlay("YouTube (Prueba)", "test", 10);
                break;
            case "ACTION_TRIGGER_TRANSLATE":
            case "ACTION_TRANSLATE_SCREEN":
                triggerScreenTranslation();
                break;
            case "ACTION_OPEN_TEXT_TRANSLATOR":
            case "ACTION_OPEN_COMMENTS":
            case "ACTION_TRANSLATE_COMMENTS":
                openTextTranslator();
                break;
            case "SHOW_OSD":
            case "ACTION_SHOW_OSD":
                if (extras != null && extras.getString("message") != null) {
                    showOsdMessage(extras.getString("message"));
                }
                break;
            case "SET_OPENROUTER_KEY":
            case "ACTION_SET_OPENROUTER_KEY":
                if (extras != null && extras.getString("key") != null) {
                    String k = extras.getString("key").trim();
                    getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE).edit().putString("vot_openrouter_key", k).apply();
                    showOsdMessage(I18n.isSpanish(this) ? "🔑 OpenRouter API Key guardada" : "🔑 OpenRouter API Key saved");
                }
                break;
            case "SET_OPENROUTER_MODEL":
            case "ACTION_SET_OPENROUTER_MODEL":
                if (extras != null && extras.getString("model") != null) {
                    String m = extras.getString("model").trim();
                    getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE).edit().putString("vot_openrouter_model", m).apply();
                    showOsdMessage((I18n.isSpanish(this) ? "🤖 OpenRouter Modelo: " : "🤖 OpenRouter Model: ") + m);
                }
                break;
            case "ACTION_UPDATE_MINDFUL_DELAY":
                // Preference state refreshed
                break;
            case "ACTION_OPEN_RECENTS":
                handler.postDelayed(new Runnable() {
                    @Override public void run() { performGlobalAction(GLOBAL_ACTION_RECENTS); }
                }, 300);
                break;
            case "ACTION_OPEN_AI_SUMMARY":
                openAiSummary();
                break;
            case "ACTION_DICTATE_TEXT":
                startVoiceDictation();
                break;
            case "ACTION_START_REMOTE_API":
            case "ACTION_RESTART_REMOTE_API":
                startOrUpdateRemoteApiServer();
                break;
            case "ACTION_STOP_REMOTE_API":
                stopRemoteApiServer();
                break;
        }
    }

    public void reorderOverlaysOnTop() {
        // Obsolete: Filter overlays remain attached continuously to prevent full-screen brightness flashes.
        // QuickMenuOverlay handles internal menu dimming via menu_dimmer_filter and menu_blue_light_filter.
    }

    private final Runnable inputLongPressRunnable = new Runnable() {
        @Override
        public void run() {
            if (isInputPressed && !isInputComboConsumed) {
                Log.d(TAG, "Input long press detected! Opening Bluetooth settings...");
                isInputLongPressTriggered = true;
                openBluetoothSettings();
            }
        }
    };

    private void executeAction(int actionId) {
        Log.d(TAG, "Executing action ID: " + actionId);
        switch (actionId) {
            case 0: // Ninguna
                break;
            case 1: // Silenciar Audio
                if (audioManager != null) {
                    audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                            AudioManager.ADJUST_TOGGLE_MUTE, AudioManager.FLAG_SHOW_UI);
                }
                break;
            case 2: // Escala de Grises (B/N)
                ToggleUtils.toggleGrayscale(getApplicationContext());
                break;
            case 3: // Apagar Pantalla (Negro)
                showBlackScreen();
                break;
            case 4: // Google Home Panel
                openGoogleHome();
                break;
            case 5: // YouTube
                launchYouTube();
                break;
            case 6: // Netflix
                launchNetflix();
                break;
            case 7: // Auriculares Bluetooth
                openBluetoothSettings();
                break;
            case 8: // Menú de Acciones
                openQuickMenu();
                break;
            case 9: // Filtro Luz Azul
                toggleBlueLight();
                break;
            case 10: // Reloj en Pantalla
                toggleClock();
                break;
            case 11: // Dimmer de Pantalla
                toggleDimmer();
                break;
            case 12: // Modo Cine
                SharedPreferences opCine = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
                boolean nextCine = !opCine.getBoolean(KEY_CINE_MODE, false);
                opCine.edit().putBoolean(KEY_CINE_MODE, nextCine).apply();
                toggleCineMode();
                break;
            case 13: // Info del Sistema
                showSystemInfoOverlay();
                break;
            case 14: // Reiniciar Chromecast
                rebootDevice();
                break;
            case 15: // Ajustes del Sistema
                openSystemSettings();
                break;
            case 18: // Pausar y Apagar Pantalla
                pauseMediaAndBlackScreen();
                break;
            case 19: // Bajar Brillo (Dimmer)
                adjustBrightness(-10);
                break;
            case 20: // Subir Brillo (Dimmer)
                adjustBrightness(10);
                break;
            case 21: // Ciclar Brillo
                cycleBrightness();
                break;
            case 22: // ¿Sigues viendo? (Inactividad)
                toggleStillWatching();
                break;
            case 23: // Traducir Pantalla (CTS)
                triggerScreenTranslation();
                break;
            case 24: // Control Cuadro por Cuadro (HUD)
                toggleFrameStepHud();
                break;
            case 25: // Avanzar 1 Frame (YouTube)
                handleRapidFrameStep(1);
                break;
            case 26: // Retroceder 1 Frame (YouTube)
                handleRapidFrameStep(-1);
                break;
            case 27: // Opciones de Desarrollador
                launchDeveloperOptions();
                break;
            case 28: // Ciclar Brillo Inverso
                cycleBrightnessReverse();
                break;
            case 29: // Slider de Brillo Rápido
                showQuickBrightnessSlider();
                break;
            case 30: // SmartTube
                launchSmartTube();
                break;
            case 31: // Doblaje de Voz (VOT)
                toggleVotDubbing();
                break;
            case 32: // Resumen IA (Gemini)
                openAiSummary();
                break;
            case 33: // YouTube Music
                launchYouTubeMusic();
                break;
            case 34: // Reproducir / Pausar Video
                toggleMediaPlayback();
                break;
            case 35: // Subtítulos (Activar / Desactivar)
                toggleSubtitles();
                break;
            case 36: // Video Anterior
                skipToPreviousVideo();
                break;
            case 37: // Video Siguiente
                skipToNextVideo();
                break;
            case 38: // Toggle Velocidad (SmartTube)
                togglePlaybackSpeed();
                break;
            case 41: // Dictate text into the focused app field
                startVoiceDictation();
                break;
            case 40: // ADB Wi-Fi Debug
                toggleAdbWifiDebug();
                break;
            case 39: // Text Translator (any app)
                openTextTranslator();
                break;
        }
    }

    private void startVoiceDictation() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            handler.post(this::startVoiceDictation);
            return;
        }
        if (checkCallingOrSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            showOsdMessage(I18n.get(this, R.string.dictation_permission));
            return;
        }
        SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
        boolean review = prefs.getBoolean("dictation_review_enabled", false);
        int language = Math.max(0, Math.min(4, prefs.getInt("dictation_language_idx", 1)));
        boolean korean = prefs.getBoolean("dictation_korean_enabled", false);
        boolean japanese = prefs.getBoolean("dictation_japanese_enabled", false);
        if (voiceDictationOverlay != null) voiceDictationOverlay.dismiss();
        isDismissingVoiceDictationKey = false;
        voiceDictationOverlay = new VoiceDictationOverlay(this, review, language, korean, japanese, this::insertDictatedText);
        voiceDictationOverlay.show();
    }

    private boolean insertDictatedText(String dictated) {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null || dictated == null || dictated.isEmpty()) return false;
        AccessibilityNodeInfo target = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (target == null || !target.isEditable()) {
            if (target != null) target.recycle();
            target = findEditableFocusedNode(root);
        }
        if (target == null || !target.isEditable()) {
            root.recycle();
            if (target != null) target.recycle();
            return false;
        }
        SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
        boolean replaceExisting = prefs.getBoolean("dictation_replace_existing", true);
        String updated;
        int cursorPos;
        if (replaceExisting) {
            updated = dictated;
            cursorPos = dictated.length();
        } else {
            CharSequence existingSeq = target.getText();
            String existing = existingSeq != null ? existingSeq.toString() : "";
            int start = target.getTextSelectionStart();
            int end = target.getTextSelectionEnd();
            if (start < 0 || end < 0 || start > existing.length() || end > existing.length()) {
                start = end = existing.length();
            }
            if (start > end) { int swap = start; start = end; end = swap; }
            updated = existing.substring(0, start) + dictated + existing.substring(end);
            cursorPos = start + dictated.length();
        }
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, updated);
        boolean inserted = target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
        if (inserted) {
            Bundle selection = new Bundle();
            selection.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, cursorPos);
            selection.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, cursorPos);
            target.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selection);
        }
        target.recycle();
        root.recycle();
        return inserted;
    }

    private AccessibilityNodeInfo findEditableFocusedNode(AccessibilityNodeInfo node) {
        if (node == null) return null;
        if (node.isEditable() && node.isFocused()) return AccessibilityNodeInfo.obtain(node);
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            AccessibilityNodeInfo match = findEditableFocusedNode(child);
            if (child != null) child.recycle();
            if (match != null) return match;
        }
        return null;
    }

    private void toggleAdbWifiDebug() {
        Boolean newState = ToggleUtils.toggleAdbWifi(getApplicationContext());
        if (newState == null) return;
        if (!newState) {
            showOsdMessage(I18n.get(this, R.string.toast_adb_wifi_disabled));
            return;
        }
        String ip = ToggleUtils.getLocalIpAddress(this);
        if (ip != null && !ip.isEmpty()) {
            showOsdMessage(I18n.get(this, R.string.toast_adb_wifi_enabled_endpoint, ip));
        } else {
            showOsdMessage(I18n.get(this, R.string.toast_adb_wifi_enabled));
        }
        ToggleUtils.resolveAdbWifiEndpointAsync(this, new ToggleUtils.AdbEndpointCallback() {
            @Override
            public void onEndpointResolved(String endpoint) {
                if (ToggleUtils.isAdbWifiEnabled(ButtonMappingService.this) && endpoint != null && endpoint.contains(":")) {
                    showOsdMessage(I18n.get(ButtonMappingService.this, R.string.toast_adb_wifi_enabled_endpoint, endpoint));
                }
            }
        });
    }

    private void openTextTranslator() {
        Log.d(TAG, "Opening Text Translator Overlay");
        handler.post(() -> com.nitsutech.omnitv.translator.TextTranslatorOverlay.getInstance(this).show());
    }

    private void openAiSummary() {
        Log.d(TAG, "Opening AI Video Summary Overlay");
        com.nitsutech.omnitv.ai.AiSummaryOverlay.getInstance().show(this);
    }

    private void toggleVotDubbing() {
        SharedPreferences op = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
        boolean cur = op.getBoolean("vot_enabled", false);
        boolean next = !cur;
        com.nitsutech.omnitv.vot.VotManager.getInstance(this).setEnabled(next);
        showOsdMessage(next ? I18n.get(this, R.string.toast_vot_enabled) : I18n.get(this, R.string.toast_vot_disabled));
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) return;
        int eventType = event.getEventType();
        CharSequence pkgSeq = event.getPackageName();
        if (pkgSeq != null) {
            String pkg = pkgSeq.toString();
            if (eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
                handleForegroundPackageChanged(pkg);
            }
        }
    }

    private void handleForegroundPackageChanged(String pkg) {
        if (pkg != null && !pkg.equals("com.nitsutech.omnitv") && !pkg.equals("com.android.systemui") && !pkg.equals("com.google.android.inputmethod.latin")) {
            RemoteApiManager.setForegroundPackage(pkg);
        }
        if (pkg == null) return;
        // Never clear sessions or trigger mindful delay for our own menu or system overlays
        if (pkg.equals("com.nitsutech.omnitv") || pkg.equals("com.android.systemui") || pkg.equals("com.google.android.inputmethod.latin")) {
            return;
        }

        SharedPreferences op = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
        boolean enabled = op.getBoolean(KEY_MINDFUL_DELAY, false);
        if (!enabled) return;

        // If user returns to launcher, and session mode is "Solo mientras no salga a Home" (1), clear sessions
        if (isLauncherPackage(pkg)) {
            int sessionMode = op.getInt("mindful_delay_session_mode", 0);
            if (sessionMode == 1 && !authorizedSessions.isEmpty()) {
                authorizedSessions.clear();
                Log.d(TAG, "User returned to Home/Launcher. Cleared mindful sessions.");
            }
            return;
        }

        // Match package against monitored streaming apps
        for (String[] appDef : MINDFUL_APPS) {
            String appKey = appDef[0];
            String appName = appDef[1];
            String prefKey = appDef[2];
            boolean isAppMonitored = op.getBoolean(prefKey, (appKey.equals("youtube") || appKey.equals("netflix") || appKey.equals("disney")));
            if (!isAppMonitored) continue;

            boolean pkgMatches = false;
            for (int i = 3; i < appDef.length; i++) {
                if (pkg.equalsIgnoreCase(appDef[i]) || pkg.contains(appDef[i])) {
                    pkgMatches = true;
                    break;
                }
            }

            if (pkgMatches) {
                if (isAppSessionAuthorized(appKey)) {
                    Log.d(TAG, "Mindful Delay: App " + appName + " is already authorized.");
                    return;
                }
                if (isMindfulDelayActive && appKey.equals(currentMindfulAppKey)) {
                    return;
                }
                int secs = op.getInt("mindful_delay_seconds", 60);
                showMindfulDelayOverlay(appName, appKey, secs);
                break;
            }
        }
    }

    private boolean isAppSessionAuthorized(String appKey) {
        if (appKey == null) return false;
        Long expiry = authorizedSessions.get(appKey);
        if (expiry == null) return false;
        return System.currentTimeMillis() < expiry;
    }

    private void grantAppSession(String appKey) {
        if (appKey == null) return;
        SharedPreferences op = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
        int mode = op.getInt("mindful_delay_session_mode", 0);
        long durationMs;
        if (mode == 0) { // Por Tiempo Personalizado
            int hours = op.getInt("mindful_delay_session_hours", 0);
            int mins = op.getInt("mindful_delay_session_mins", 30);
            int totalMins = hours * 60 + mins;
            if (totalMins < 1) totalMins = 1;
            durationMs = totalMins * 60L * 1000L;
        } else if (mode == 1) { // Solo mientras no salga a Home
            durationMs = 24L * 3600L * 1000L;
        } else if (mode == 2) { // Hasta apagar pantalla / TV
            durationMs = 24L * 3600L * 1000L;
        } else { // Todo el día
            java.util.Calendar cal = java.util.Calendar.getInstance();
            cal.set(java.util.Calendar.HOUR_OF_DAY, 23);
            cal.set(java.util.Calendar.MINUTE, 59);
            cal.set(java.util.Calendar.SECOND, 59);
            durationMs = Math.max(60000L, cal.getTimeInMillis() - System.currentTimeMillis());
        }
        authorizedSessions.put(appKey, System.currentTimeMillis() + durationMs);
        Log.d(TAG, "Granted mindful session for " + appKey + ", mode=" + mode + ", durationMs=" + durationMs);
    }

    private void showMindfulDelayOverlay(final String appName, final String appKey, final int durationSeconds) {
        handler.post(new Runnable() {
            @Override
            public void run() {
                try {
                    dismissMindfulDelayOverlay();
                    WindowManager windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
                    if (windowManager == null) return;

                    SharedPreferences op = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
                    int posIdx = op.getInt("mindful_delay_pos_idx", 0); // 0 = Centro
                    int msgIdx = op.getInt("mindful_delay_msg_idx", 0);
                    int bgAlphaPct = op.getInt("mindful_delay_bg_alpha_pct", 90);
                    int textSizeSp = op.getInt("mindful_delay_text_size_sp", 16);
                    int paddingDp = op.getInt("mindful_delay_pad_dp", 16);
                    int posX = op.getInt("mindful_delay_pos_x_dp", 0);
                    int posY = op.getInt("mindful_delay_pos_y_dp", 0);

                    currentMindfulAppKey = appKey;
                    currentMindfulAppName = appName;
                    mindfulRemainingSeconds = durationSeconds;

                    // Root container
                    android.widget.FrameLayout root = new android.widget.FrameLayout(ButtonMappingService.this);
                    root.setFocusable(true);
                    root.setClickable(true);

                    // Inner card
                    android.widget.LinearLayout card = new android.widget.LinearLayout(ButtonMappingService.this);
                    card.setOrientation(android.widget.LinearLayout.VERTICAL);
                    card.setGravity(Gravity.CENTER_HORIZONTAL);
                    
                    float density = getResources().getDisplayMetrics().density;
                    int padPx = Math.round(paddingDp * density);
                    card.setPadding(padPx + 20, padPx + 16, padPx + 20, padPx + 18);

                    // Card background with rounded corners & alpha
                    android.graphics.drawable.GradientDrawable gd = new android.graphics.drawable.GradientDrawable();
                    gd.setCornerRadius(16 * density);
                    int alpha = Math.round((bgAlphaPct / 100f) * 255);
                    gd.setColor(Color.argb(alpha, 20, 24, 33));
                    gd.setStroke(Math.round(1.5f * density), Color.argb(180, 129, 212, 250)); // Light blue subtle border
                    card.setBackground(gd);

                    // Title
                    TextView txtTitle = new TextView(ButtonMappingService.this);
                    txtTitle.setText("⏳  " + I18n.get(ButtonMappingService.this, R.string.action_mindful_delay));
                    txtTitle.setTextColor(0xFF81D4FA);
                    txtTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp + 2);
                    txtTitle.setTypeface(Typeface.DEFAULT_BOLD);
                    txtTitle.setGravity(Gravity.CENTER);
                    card.addView(txtTitle);

                    // App target
                    txtMindfulDelayAppName = new TextView(ButtonMappingService.this);
                    txtMindfulDelayAppName.setText((I18n.isSpanish(ButtonMappingService.this) ? "Accediendo a: " : "Accessing: ") + appName);
                    txtMindfulDelayAppName.setTextColor(0xFFE0E0E0);
                    txtMindfulDelayAppName.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp);
                    txtMindfulDelayAppName.setGravity(Gravity.CENTER);
                    android.widget.LinearLayout.LayoutParams lpApp = new android.widget.LinearLayout.LayoutParams(
                            android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT);
                    lpApp.topMargin = Math.round(6 * density);
                    card.addView(txtMindfulDelayAppName, lpApp);

                    // Countdown timer
                    txtMindfulDelayTimer = new TextView(ButtonMappingService.this);
                    txtMindfulDelayTimer.setText(formatMindfulTime(mindfulRemainingSeconds));
                    txtMindfulDelayTimer.setTextColor(0xFFFFD54F); // Warm amber
                    txtMindfulDelayTimer.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp + 18);
                    txtMindfulDelayTimer.setTypeface(Typeface.DEFAULT_BOLD);
                    txtMindfulDelayTimer.setGravity(Gravity.CENTER);
                    android.widget.LinearLayout.LayoutParams lpTimer = new android.widget.LinearLayout.LayoutParams(
                            android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT);
                    lpTimer.topMargin = Math.round(10 * density);
                    lpTimer.bottomMargin = Math.round(10 * density);
                    card.addView(txtMindfulDelayTimer, lpTimer);

                    // Motivator message
                    txtMindfulDelayMsg = new TextView(ButtonMappingService.this);
                    String[] mindfulMsgs = I18n.getStringArray(ButtonMappingService.this, R.array.mindful_msg_options);
                    String msg = (msgIdx >= 0 && msgIdx < mindfulMsgs.length) ? mindfulMsgs[msgIdx] : (mindfulMsgs.length > 0 ? mindfulMsgs[0] : "");
                    txtMindfulDelayMsg.setText(msg);
                    txtMindfulDelayMsg.setTextColor(0xFFB0BEC5);
                    txtMindfulDelayMsg.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp - 2);
                    txtMindfulDelayMsg.setGravity(Gravity.CENTER);
                    card.addView(txtMindfulDelayMsg);

                    // Action hint button
                    TextView txtHint = new TextView(ButtonMappingService.this);
                    txtHint.setText(I18n.isSpanish(ButtonMappingService.this) ? "← Presioná ATRÁS para volver a Home" : "← Press BACK to return Home");
                    txtHint.setTextColor(0xFFFF8A80); // Soft red/coral
                    txtHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp - 1);
                    txtHint.setTypeface(Typeface.DEFAULT_BOLD);
                    txtHint.setGravity(Gravity.CENTER);
                    android.widget.LinearLayout.LayoutParams lpHint = new android.widget.LinearLayout.LayoutParams(
                            android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT);
                    lpHint.topMargin = Math.round(14 * density);
                    card.addView(txtHint, lpHint);

                    // Add card to root
                    android.widget.FrameLayout.LayoutParams lpCard = new android.widget.FrameLayout.LayoutParams(
                            Math.round(420 * density), android.widget.FrameLayout.LayoutParams.WRAP_CONTENT);
                    
                    int gravity = Gravity.CENTER;
                    if (posIdx == 1) gravity = Gravity.TOP | Gravity.START;
                    else if (posIdx == 2) gravity = Gravity.TOP | Gravity.END;
                    else if (posIdx == 3) gravity = Gravity.BOTTOM | Gravity.START;
                    else if (posIdx == 4) gravity = Gravity.BOTTOM | Gravity.END;

                    lpCard.gravity = gravity;
                    lpCard.leftMargin = Math.round(posX * density) + Math.round(24 * density);
                    lpCard.rightMargin = Math.round(posX * density) + Math.round(24 * density);
                    lpCard.topMargin = Math.round(posY * density) + Math.round(24 * density);
                    lpCard.bottomMargin = Math.round(posY * density) + Math.round(24 * density);
                    root.addView(card, lpCard);

                    // Window layout params
                    WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                            WindowManager.LayoutParams.MATCH_PARENT,
                            WindowManager.LayoutParams.MATCH_PARENT,
                            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                                    | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                                    | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
                            PixelFormat.TRANSLUCENT
                    );

                    windowManager.addView(root, params);
                    mindfulDelayOverlayView = root;
                    isMindfulDelayActive = true;

                    // Immediately pause background video/audio playback and repeat
                    sendMediaPause();
                    handler.postDelayed(new Runnable() { @Override public void run() { if (isMindfulDelayActive) sendMediaPause(); } }, 250);
                    handler.postDelayed(new Runnable() { @Override public void run() { if (isMindfulDelayActive) sendMediaPause(); } }, 600);
                    handler.postDelayed(new Runnable() { @Override public void run() { if (isMindfulDelayActive) sendMediaPause(); } }, 1200);

                    // Start countdown loop
                    mindfulCountdownRunnable = new Runnable() {
                        @Override
                        public void run() {
                            if (!isMindfulDelayActive) return;
                            if (audioManager != null && audioManager.isMusicActive()) {
                                sendMediaPause();
                            }
                            mindfulRemainingSeconds--;
                            if (txtMindfulDelayTimer != null) {
                                txtMindfulDelayTimer.setText(formatMindfulTime(mindfulRemainingSeconds));
                            }
                            if (mindfulRemainingSeconds <= 0) {
                                grantAppSession(currentMindfulAppKey);
                                dismissMindfulDelayOverlay();
                                showOsdMessage((I18n.isSpanish(ButtonMappingService.this) ? "✓ Acceso autorizado a " : "✓ Access granted to ") + appName);
                            } else {
                                handler.postDelayed(this, 1000);
                            }
                        }
                    };
                    handler.postDelayed(mindfulCountdownRunnable, 1000);

                    Log.d(TAG, "Mindful Delay Overlay displayed for " + appName + " (" + durationSeconds + "s)");
                } catch (Exception e) {
                    Log.e(TAG, "Error displaying Mindful Delay Overlay", e);
                }
            }
        });
    }

    private String formatMindfulTime(int totalSecs) {
        if (totalSecs < 0) totalSecs = 0;
        int m = totalSecs / 60;
        int s = totalSecs % 60;
        return String.format(Locale.US, "%02d:%02d", m, s);
    }

    private void cancelMindfulDelayAndGoHome() {
        Log.d(TAG, "User cancelled mindful wait. Executing cancel action.");
        dismissMindfulDelayOverlay();
        SharedPreferences op = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
        int cancelAction = op.getInt("mindful_delay_cancel_action", 0);
        if (cancelAction == 0) {
            performGlobalAction(GLOBAL_ACTION_HOME);
        } else if (cancelAction == 1) {
            performGlobalAction(GLOBAL_ACTION_BACK);
        } else if (cancelAction == 2) {
            pauseMediaAndBlackScreen();
        }
    }

    private void dismissMindfulDelayOverlay() {
        if (mindfulCountdownRunnable != null) {
            handler.removeCallbacks(mindfulCountdownRunnable);
            mindfulCountdownRunnable = null;
        }
        if (!isMindfulDelayActive || mindfulDelayOverlayView == null) {
            isMindfulDelayActive = false;
            return;
        }
        final View v = mindfulDelayOverlayView;
        mindfulDelayOverlayView = null;
        isMindfulDelayActive = false;
        handler.post(new Runnable() {
            @Override
            public void run() {
                try {
                    WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
                    if (wm != null && v != null) wm.removeView(v);
                    Log.d(TAG, "Mindful Delay overlay dismissed.");
                } catch (Exception ignored) {}
            }
        });
    }

    @Override
    public void onInterrupt() {
        resetButtonStateMachines();
    }

    @Override
    public void onDestroy() {
        instance = null;
        resetButtonStateMachines();
        try {
            com.nitsutech.omnitv.ai.AiSummaryOverlay.getInstance().hide();
        } catch (Exception ignored) {}
        if (voiceDictationOverlay != null) voiceDictationOverlay.dismiss();
        voiceDictationOverlay = null;
        QuickMenuOverlay.getInstance().dismiss();
        dismissBlackScreen();
        hideBlueLightOverlay();
        hideClockOverlay();
        hideBrightnessHudOverlay();
        hideOsdMessageOverlay();
        hideDimmerOverlay();
        dismissSystemInfoOverlay();
        dismissMindfulDelayOverlay();
        dismissQuickBrightnessSlider();
        stopStillWatchingTimer();
        stopOledSaverTimer();
        try {
            unregisterReceiver(screenStateReceiver);
        } catch (Exception ignored) {}
        handler.removeCallbacks(nightScheduleCheckRunnable);
        handler.removeCallbacksAndMessages(null);
        stopRemoteApiServer();
        super.onDestroy();
    }

    private void showBlackScreen() {
        if (isBlackScreenActive) return;
        isBlackScreenActive = true;
        dismissStillWatchingPrompt();

        handler.post(new Runnable() {
            @Override
            public void run() {
                if (!isBlackScreenActive) return;
                try {
                    WindowManager windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
                    if (windowManager == null) {
                        isBlackScreenActive = false;
                        return;
                    }

                    if (blackOverlayView != null) {
                        try {
                            windowManager.removeView(blackOverlayView);
                        } catch (Exception ignored) {}
                    }

                    blackOverlayView = new View(ButtonMappingService.this);
                    blackOverlayView.setBackgroundColor(Color.BLACK);

                    WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                            WindowManager.LayoutParams.MATCH_PARENT,
                            WindowManager.LayoutParams.MATCH_PARENT,
                            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                    | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                                    | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                                    | WindowManager.LayoutParams.FLAG_FULLSCREEN,
                            PixelFormat.OPAQUE
                    );

                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                        params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
                    }

                    windowManager.addView(blackOverlayView, params);
                    Log.d(TAG, "Black screen overlay added successfully.");
                } catch (Exception e) {
                    Log.e(TAG, "Error showing black screen overlay", e);
                    isBlackScreenActive = false;
                    blackOverlayView = null;
                }
            }
        });
    }

    private void dismissBlackScreen() {
        if (!isBlackScreenActive && blackOverlayView == null) return;
        isBlackScreenActive = false;

        handler.post(new Runnable() {
            @Override
            public void run() {
                try {
                    WindowManager windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
                    if (windowManager != null && blackOverlayView != null) {
                        windowManager.removeView(blackOverlayView);
                    }
                    Log.d(TAG, "Black screen overlay removed successfully.");
                } catch (Exception e) {
                    Log.e(TAG, "Error dismissing black screen overlay", e);
                } finally {
                    blackOverlayView = null;
                    isBlackScreenActive = false;
                }
            }
        });
    }

    private void resetButtonStateMachines() {
        youtube190State.cancel();
        youtube189State.cancel();
        muteState.cancel();
        isInputPressed = false;
        isInputLongPressTriggered = false;
        isInputComboConsumed = false;
        inputDownUptimeMs = 0;
        activeComboSecondaryKeyCode = -1;
        pendingComboKey = null;
        pendingComboClickCount = 0;
        handler.removeCallbacks(comboTimeoutRunnable);
        handler.removeCallbacks(inputLongPressRunnable);
    }

    private void pauseMediaAndBlackScreen() {
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            if (am != null) {
                am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE));
                am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,   KeyEvent.KEYCODE_MEDIA_PAUSE));
                Log.d(TAG, "Sent KEYCODE_MEDIA_PAUSE to system");
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to dispatch media pause key event", e);
        }
        showBlackScreen();
    }

    public void triggerScheduledPowerOff() {
        handler.post(new Runnable() {
            @Override
            public void run() {
                SharedPreferences op = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
                int promptSec = op.getInt("scheduled_sleep_prompt_sec", 60);
                if (promptSec > 0) {
                    showScheduledSleepPrompt(promptSec);
                } else {
                    performPowerOffOrSleep();
                }
            }
        });
    }

    private void showScheduledSleepPrompt(final int seconds) {
        if (isScheduledSleepPromptActive) return;
        isScheduledSleepPromptActive = true;
        scheduledSleepCountdownSeconds = seconds;

        handler.post(new Runnable() {
            @Override
            public void run() {
                try {
                    WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
                    if (wm == null) return;
                    dismissScheduledSleepPromptViewOnly();

                    TextView tv = new TextView(ButtonMappingService.this);
                    tv.setTextColor(Color.WHITE);
                    tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
                    tv.setTypeface(Typeface.DEFAULT_BOLD);
                    tv.setPadding(48, 36, 48, 36);
                    tv.setGravity(Gravity.CENTER);
                    tv.setBackgroundColor(Color.argb(235, 18, 18, 32));
                    tv.setLineSpacing(6, 1.0f);
                    scheduledSleepOverlayView = tv;
                    updateScheduledSleepPromptText();

                    WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                            WindowManager.LayoutParams.WRAP_CONTENT,
                            WindowManager.LayoutParams.WRAP_CONTENT,
                            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                    | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                                    | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                            PixelFormat.TRANSLUCENT
                    );
                    p.gravity = Gravity.CENTER;

                    wm.addView(scheduledSleepOverlayView, p);

                    scheduledSleepCountdownRunnable = new Runnable() {
                        @Override
                        public void run() {
                            if (!isScheduledSleepPromptActive) return;
                            scheduledSleepCountdownSeconds--;
                            if (scheduledSleepCountdownSeconds <= 0) {
                                dismissScheduledSleepPrompt();
                                performPowerOffOrSleep();
                            } else {
                                updateScheduledSleepPromptText();
                                handler.postDelayed(this, 1000);
                            }
                        }
                    };
                    handler.postDelayed(scheduledSleepCountdownRunnable, 1000);
                    Log.d(TAG, "Scheduled sleep prompt shown with " + seconds + "s countdown");
                } catch (Exception e) {
                    Log.e(TAG, "Error showing scheduled sleep prompt", e);
                }
            }
        });
    }

    private void updateScheduledSleepPromptText() {
        if (scheduledSleepOverlayView instanceof TextView) {
            TextView tv = (TextView) scheduledSleepOverlayView;
            tv.setText(I18n.get(this, R.string.prompt_scheduled_sleep, scheduledSleepCountdownSeconds));
        }
    }

    private void dismissScheduledSleepPromptViewOnly() {
        if (scheduledSleepOverlayView != null) {
            final View v = scheduledSleepOverlayView;
            scheduledSleepOverlayView = null;
            try {
                WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
                if (wm != null) wm.removeView(v);
            } catch (Exception ignored) {}
        }
    }

    private void dismissScheduledSleepPrompt() {
        isScheduledSleepPromptActive = false;
        if (scheduledSleepCountdownRunnable != null) {
            handler.removeCallbacks(scheduledSleepCountdownRunnable);
            scheduledSleepCountdownRunnable = null;
        }
        dismissScheduledSleepPromptViewOnly();
    }

    private void performPowerOffOrSleep() {
        handler.post(new Runnable() {
            @Override
            public void run() {
                Log.d(TAG, "Executing Power Off / Standby: Pausing media and triggering system power off...");
                try {
                    AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
                    if (am != null) {
                        am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE));
                        am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,   KeyEvent.KEYCODE_MEDIA_PAUSE));
                    }
                } catch (Exception ignored) {}

                // Attempt system standby power off
                boolean success = false;
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                    success = performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN); // 8 = Standby/Sleep
                    Log.d(TAG, "performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) result: " + success);
                }

                if (!success) {
                    try {
                        Runtime.getRuntime().exec("input keyevent 26"); // KEYCODE_POWER
                        Log.d(TAG, "Executed 'input keyevent 26' via Runtime");
                    } catch (Exception e) {
                        Log.w(TAG, "Failed input keyevent 26, falling back to GLOBAL_ACTION_POWER_DIALOG", e);
                        performGlobalAction(GLOBAL_ACTION_POWER_DIALOG);
                    }
                }
            }
        });
    }

    private void launchNetflix() {
        try {
            Intent launchIntent = getPackageManager().getLaunchIntentForPackage("com.netflix.ninja");
            if (launchIntent == null) {
                launchIntent = getPackageManager().getLaunchIntentForPackage("com.netflix.mediaclient");
            }
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(launchIntent);
                Log.d(TAG, "Successfully started Netflix");
            } else {
                Log.w(TAG, "Netflix launch intent not found");
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to launch Netflix", e);
        }
    }

    private void launchYouTube() {
        try {
            Intent launchIntent = getPackageManager().getLaunchIntentForPackage("com.google.android.youtube.tv");
            if (launchIntent == null) {
                launchIntent = getPackageManager().getLaunchIntentForPackage("com.google.android.youtube");
            }
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(launchIntent);
                Log.d(TAG, "Successfully started YouTube");
            } else {
                Log.w(TAG, "YouTube launch intent not found");
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to launch YouTube", e);
        }
    }

    private void launchYouTubeMusic() {
        try {
            String[] ytMusicPkgs = {
                "com.google.android.youtube.tvmusic",
                "com.google.android.apps.youtube.music"
            };
            Intent launchIntent = null;
            for (String pkg : ytMusicPkgs) {
                try {
                    launchIntent = getPackageManager().getLeanbackLaunchIntentForPackage(pkg);
                } catch (Exception ignored) {}
                if (launchIntent == null) {
                    try {
                        launchIntent = getPackageManager().getLaunchIntentForPackage(pkg);
                    } catch (Exception ignored) {}
                }
                if (launchIntent != null) break;
            }
            if (launchIntent == null) {
                Intent musicIntent = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://music.youtube.com"));
                musicIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                if (musicIntent.resolveActivity(getPackageManager()) != null) {
                    launchIntent = musicIntent;
                }
            }
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(launchIntent);
                Log.d(TAG, "Successfully started YouTube Music");
            } else {
                Log.w(TAG, "YouTube Music launch intent not found");
                showOsdMessage(I18n.get(this, R.string.toast_yt_music_not_found));
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to launch YouTube Music", e);
        }
    }

    private void toggleMediaPlayback() {
        try {
            MediaNotificationListener.togglePlayPause(this);
        } catch (Exception e) {
            Log.e(TAG, "Error toggling media playback", e);
            sendMediaPlayPause();
        }
    }

    private void toggleSubtitles() {
        toggleSubtitlesWithMethod();
    }

    public String toggleSubtitlesWithMethod() {
        Log.d(TAG, "Executing toggleSubtitles action");
        boolean uiClicked = tryFindAndClickSubtitleNode();
        String method = uiClicked ? "accessibility_ui" : "media_session_or_keycode";

            if (!uiClicked) {
                String fg = RemoteApiManager.getForegroundPackage();
                boolean isOfficialYt = "com.google.android.youtube.tv".equals(fg);
                if (!isOfficialYt) {
                    try {
                        MediaNotificationListener.toggleSubtitles(this);
                    } catch (Exception e) {
                        Log.e(TAG, "Error in MediaNotificationListener.toggleSubtitles", e);
                    }
                    sendSubtitleKeyEvent();
                }
            }

        int nextState = 1;
        try {
            ContentResolver resolver = getContentResolver();
            int current = Settings.Secure.getInt(resolver, "accessibility_captioning_enabled", 0);
            nextState = (current == 1) ? 0 : 1;
            Settings.Secure.putInt(resolver, "accessibility_captioning_enabled", nextState);
            Log.d(TAG, "Toggled system accessibility_captioning_enabled to: " + nextState);
        } catch (Exception e) {
            Log.e(TAG, "Failed to toggle accessibility_captioning_enabled", e);
        }

        showOsdMessage(I18n.get(this, R.string.toast_subtitles));
        return method;
    }

    private boolean tryFindAndClickSubtitleNode() {
        boolean clicked = false;
        try {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root != null) {
                clicked = findAndClickSubtitleNode(root);
                root.recycle();
            }
        } catch (Exception e) {
            Log.e(TAG, "Error in tryFindAndClickSubtitleNode", e);
        }
        return clicked;
    }

    private boolean isSubtitleButtonLabel(CharSequence raw) {
        if (raw == null) return false;
        String s = raw.toString().trim().toLowerCase(Locale.US);
        if (s.isEmpty() || s.length() > 35) return false;
        if (s.contains("•") || s.contains("|") || s.contains("views") || s.contains("vistas") 
                || s.contains("subscribers") || s.contains("suscriptores") || s.matches(".*\\d+:\\d+.*")) {
            return false;
        }
        return s.equals("cc")
                || s.equals("subtitles")
                || s.equals("subtítulos")
                || s.equals("subtitulos")
                || s.equals("captions")
                || s.equals("subtitles/cc")
                || s.equals("subtítulos/cc")
                || s.equals("closed captions")
                || s.equals("closed captioning")
                || s.equals("enable closed captioning")
                || s.equals("disable closed captioning")
                || s.equals("activar subtítulos")
                || s.equals("desactivar subtítulos")
                || s.equals("activar subtitulos")
                || s.equals("desactivar subtitulos")
                || s.equals("turn on captions")
                || s.equals("turn off captions")
                || s.equals("turn on subtitles")
                || s.equals("turn off subtitles")
                || s.equals("audio & subtitles")
                || s.equals("audio y subtítulos");
    }

    private boolean isSubtitleViewId(String viewId) {
        if (viewId == null) return false;
        String v = viewId.toLowerCase(Locale.US);
        if (v.contains("title") || v.contains("card") || v.contains("item") || v.contains("thumbnail") || v.contains("channel")) {
            return false;
        }
        return v.contains("btn_cc")
                || v.contains("exo_subtitles")
                || v.contains("subtitle_button")
                || v.contains("button_subtitle")
                || v.contains("caption_button")
                || v.contains("button_caption")
                || v.endsWith(":id/cc")
                || v.endsWith(":id/subtitles")
                || v.endsWith(":id/captions");
    }

    private boolean findAndClickSubtitleNode(AccessibilityNodeInfo node) {
        if (node == null) return false;

        CharSequence desc = node.getContentDescription();
        CharSequence text = node.getText();
        String viewId = node.getViewIdResourceName();

        boolean match = isSubtitleButtonLabel(desc) || isSubtitleButtonLabel(text) || isSubtitleViewId(viewId);

        if (match) {
            AccessibilityNodeInfo target = node;
            while (target != null && !target.isClickable()) {
                AccessibilityNodeInfo parent = target.getParent();
                if (target != node) target.recycle();
                target = parent;
                if (target != null) {
                    CharSequence pClass = target.getClassName();
                    String pc = pClass != null ? pClass.toString().toLowerCase(Locale.US) : "";
                    if (pc.contains("recycler") || pc.contains("list") || pc.contains("adapter") || pc.contains("card")) {
                        target.recycle();
                        target = null;
                        break;
                    }
                }
            }
            if (target != null && target.isClickable()) {
                CharSequence tClass = target.getClassName();
                String tc = tClass != null ? tClass.toString().toLowerCase(Locale.US) : "";
                if (!tc.contains("recycler") && !tc.contains("list") && !tc.contains("card")) {
                    Log.d(TAG, "Found subtitle node in UI, performing click: " + (desc != null ? desc : text));
                    boolean clicked = target.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                    if (target != node) target.recycle();
                    return clicked;
                }
                if (target != node) target.recycle();
            }
        }

        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) {
                boolean clicked = findAndClickSubtitleNode(child);
                child.recycle();
                if (clicked) return true;
            }
        }
        return false;
    }

    private void sendSubtitleKeyEvent() {
        try {
            if (audioManager != null) {
                long now = android.os.SystemClock.uptimeMillis();
                audioManager.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_CAPTIONS, 0));
                audioManager.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP,   KeyEvent.KEYCODE_CAPTIONS, 0));
            }
        } catch (Exception e) {
            Log.e(TAG, "Error in sendSubtitleKeyEvent", e);
        }
    }

    private void skipToPreviousVideo() {
        Log.d(TAG, "Executing skipToPreviousVideo action");
        boolean uiClicked = false;
        try {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root != null) {
                uiClicked = findAndClickMediaNavNode(root, true);
                root.recycle();
            }
        } catch (Exception e) {
            Log.e(TAG, "Error checking accessibility previous node", e);
        }

        if (!uiClicked) {
            try {
                MediaNotificationListener.skipToPrevious(this);
            } catch (Exception e) {
                Log.e(TAG, "Error in MediaNotificationListener.skipToPrevious", e);
                sendMediaPreviousKeyEvent();
            }
        }

        showOsdMessage(I18n.get(this, R.string.osd_previous_video));
    }

    private void skipToNextVideo() {
        Log.d(TAG, "Executing skipToNextVideo action");
        boolean uiClicked = false;
        try {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root != null) {
                uiClicked = findAndClickMediaNavNode(root, false);
                root.recycle();
            }
        } catch (Exception e) {
            Log.e(TAG, "Error checking accessibility next node", e);
        }

        if (!uiClicked) {
            try {
                MediaNotificationListener.skipToNext(this);
            } catch (Exception e) {
                Log.e(TAG, "Error in MediaNotificationListener.skipToNext", e);
                sendMediaNextKeyEvent();
            }
        }

        showOsdMessage(I18n.get(this, R.string.osd_next_video));
    }

    private boolean findAndClickMediaNavNode(AccessibilityNodeInfo node, boolean isPrevious) {
        if (node == null) return false;

        CharSequence desc = node.getContentDescription();
        CharSequence text = node.getText();
        String viewId = node.getViewIdResourceName();

        boolean match = false;
        if (desc != null) {
            String d = desc.toString().toLowerCase(Locale.US);
            if (isPrevious) {
                if (d.contains("skip previous") || d.contains("previous") || d.contains("anterior") || d.equals("prev")) {
                    match = true;
                }
            } else {
                if (d.contains("skip next") || d.contains("next") || d.contains("siguiente")) {
                    match = true;
                }
            }
        }
        if (!match && text != null) {
            String t = text.toString().toLowerCase(Locale.US).trim();
            if (isPrevious) {
                if (t.contains("previous") || t.contains("anterior") || t.equals("prev")) {
                    match = true;
                }
            } else {
                if (t.contains("next") || t.contains("siguiente")) {
                    match = true;
                }
            }
        }
        if (!match && viewId != null) {
            String v = viewId.toLowerCase(Locale.US);
            if (isPrevious) {
                if (v.contains("prev") || v.contains("previous") || v.contains("skip_prev")) {
                    match = true;
                }
            } else {
                if (v.contains("next") || v.contains("skip_next")) {
                    match = true;
                }
            }
        }

        if (match) {
            AccessibilityNodeInfo target = node;
            while (target != null && !target.isClickable()) {
                AccessibilityNodeInfo parent = target.getParent();
                if (target != node) target.recycle();
                target = parent;
            }
            if (target != null && target.isClickable()) {
                Log.d(TAG, "Found media nav node in UI (" + (isPrevious ? "prev" : "next") + "): " + (desc != null ? desc : text));
                boolean clicked = target.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                if (target != node) target.recycle();
                return clicked;
            }
        }

        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) {
                boolean clicked = findAndClickMediaNavNode(child, isPrevious);
                child.recycle();
                if (clicked) return true;
            }
        }
        return false;
    }

    private void sendMediaPreviousKeyEvent() {
        try {
            if (audioManager != null) {
                long now = android.os.SystemClock.uptimeMillis();
                audioManager.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PREVIOUS, 0));
                audioManager.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP,   KeyEvent.KEYCODE_MEDIA_PREVIOUS, 0));
            }
        } catch (Exception e) {
            Log.e(TAG, "Error in sendMediaPreviousKeyEvent", e);
        }
    }

    private void sendMediaNextKeyEvent() {
        try {
            if (audioManager != null) {
                long now = android.os.SystemClock.uptimeMillis();
                audioManager.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_NEXT, 0));
                audioManager.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP,   KeyEvent.KEYCODE_MEDIA_NEXT, 0));
            }
        } catch (Exception e) {
            Log.e(TAG, "Error in sendMediaNextKeyEvent", e);
        }
    }

    private boolean performTapGesture(int x, int y, long durationMs) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
            android.graphics.Path path = new android.graphics.Path();
            path.moveTo(x, y);
            android.accessibilityservice.GestureDescription.StrokeDescription stroke =
                    new android.accessibilityservice.GestureDescription.StrokeDescription(path, 0, durationMs > 0 ? durationMs : 50);
            android.accessibilityservice.GestureDescription.Builder builder =
                    new android.accessibilityservice.GestureDescription.Builder();
            builder.addStroke(stroke);
            return dispatchGesture(builder.build(), null, null);
        }
        return false;
    }

    private void togglePlaybackSpeed() {
        Log.d(TAG, "Executing togglePlaybackSpeed action");
        SharedPreferences sp = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
        String method = sp.getString("speed_toggle_method", "bar_click");

        if ("fast_forward".equals(method)) {
            togglePlaybackSpeedFastForward();
        } else {
            togglePlaybackSpeedFastBarClick();
        }
    }

    private void togglePlaybackSpeedFastForward() {
        Log.d(TAG, "Executing togglePlaybackSpeed via FAST_FORWARD");
        boolean uiClicked = tryFindAndClickSpeedNode();
        if (uiClicked) {
            showOsdMessage(I18n.get(this, R.string.osd_toggle_speed));
            return;
        }

        // Despacho de KEYCODE_MEDIA_FAST_FORWARD a AudioManager (SmartTube: Fast Forward/Rewind -> Speed Toggle)
        boolean dispatched = false;
        try {
            if (audioManager != null) {
                long now = SystemClock.uptimeMillis();
                audioManager.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, 0));
                audioManager.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP,   KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, 0));
                Log.d(TAG, "Dispatched KEYCODE_MEDIA_FAST_FORWARD via AudioManager");
                dispatched = true;
            }
        } catch (Exception e) {
            Log.e(TAG, "Error dispatching KEYCODE_MEDIA_FAST_FORWARD via AudioManager", e);
        }

        if (!dispatched) {
            try {
                MediaNotificationListener.togglePlaybackSpeed(this);
            } catch (Exception e) {
                Log.e(TAG, "Error in MediaNotificationListener.togglePlaybackSpeed", e);
            }
        }

        showOsdMessage(I18n.get(this, R.string.osd_toggle_speed));
    }

    private void togglePlaybackSpeedFastBarClick() {
        Log.d(TAG, "Executing togglePlaybackSpeed via Fast Bar Click");
        // 1. Si la barra ya está visible en pantalla, hacer click directo en el botón de velocidad
        if (tryFindAndClickSpeedNode()) {
            showOsdMessage(I18n.get(this, R.string.osd_toggle_speed));
            return;
        }

        isAutoSpeedBarClickActive = true;
        handler.removeCallbacks(clearAutoSpeedBarClickRunnable);
        handler.postDelayed(clearAutoSpeedBarClickRunnable, 1500);

        // 2. Abrir la barra con DPAD_UP
        if (Build.VERSION.SDK_INT >= 33) {
            performGlobalAction(16); // 16 = GLOBAL_ACTION_DPAD_UP
        }

        // 3. Buscar y clickear el botón de velocidad y luego cerrar la barra de forma segura
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                boolean clicked = tryFindAndClickSpeedNode();
                Log.d(TAG, "FastBarClick try 1: clicked=" + clicked);
                if (clicked) {
                    handler.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            performGlobalAction(GLOBAL_ACTION_BACK);
                            handler.postDelayed(clearAutoSpeedBarClickRunnable, 100);
                        }
                    }, 80);
                } else {
                    handler.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            boolean clicked2 = tryFindAndClickSpeedNode();
                            Log.d(TAG, "FastBarClick try 2: clicked=" + clicked2);
                            if (clicked2) {
                                handler.postDelayed(new Runnable() {
                                    @Override
                                    public void run() {
                                        performGlobalAction(GLOBAL_ACTION_BACK);
                                        handler.postDelayed(clearAutoSpeedBarClickRunnable, 100);
                                    }
                                }, 80);
                            } else {
                                handler.postDelayed(new Runnable() {
                                    @Override
                                    public void run() {
                                        boolean clicked3 = tryFindAndClickSpeedNode();
                                        Log.d(TAG, "FastBarClick try 3: clicked=" + clicked3);
                                        if (clicked3) {
                                            handler.postDelayed(new Runnable() {
                                                @Override
                                                public void run() {
                                                    performGlobalAction(GLOBAL_ACTION_BACK);
                                                    handler.postDelayed(clearAutoSpeedBarClickRunnable, 100);
                                                }
                                            }, 80);
                                        } else {
                                            Log.w(TAG, "FastBarClick failed to find speed node, NOT sending BACK to avoid exiting video");
                                            if (Build.VERSION.SDK_INT >= 33) {
                                                performGlobalAction(17); // 17 = GLOBAL_ACTION_DPAD_DOWN
                                            }
                                            handler.postDelayed(clearAutoSpeedBarClickRunnable, 100);
                                        }
                                    }
                                }, 120);
                            }
                        }
                    }, 120);
                }
            }
        }, 120);

        showOsdMessage(I18n.get(this, R.string.osd_toggle_speed));
    }

    private final Runnable clearAutoSpeedBarClickRunnable = new Runnable() {
        @Override
        public void run() {
            isAutoSpeedBarClickActive = false;
        }
    };

    private boolean tryFindAndClickSpeedNode() {
        boolean clicked = false;
        try {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root != null) {
                CharSequence pkg = root.getPackageName();
                if (pkg == null || !pkg.toString().equals(getPackageName())) {
                    clicked = findAndClickSpeedNode(root);
                }
                root.recycle();
                if (clicked) return true;
            }

            if (Build.VERSION.SDK_INT >= 21) {
                java.util.List<android.view.accessibility.AccessibilityWindowInfo> windows = getWindows();
                if (windows != null) {
                    for (android.view.accessibility.AccessibilityWindowInfo win : windows) {
                        AccessibilityNodeInfo winRoot = win.getRoot();
                        if (winRoot != null) {
                            CharSequence wPkg = winRoot.getPackageName();
                            if (wPkg == null || !wPkg.toString().equals(getPackageName())) {
                                clicked = findAndClickSpeedNode(winRoot);
                            }
                            winRoot.recycle();
                            if (clicked) return true;
                        }
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error in tryFindAndClickSpeedNode", e);
        }
        return clicked;
    }

    private boolean isSpeedButtonLabel(CharSequence raw) {
        if (raw == null) return false;
        String s = raw.toString().trim().toLowerCase(Locale.US);
        if (s.isEmpty() || s.length() > 30) return false;
        if (s.contains("•") || s.contains("|") || s.contains("views") || s.contains("vistas") 
                || s.contains("subscribers") || s.contains("suscriptores") || s.contains("need for speed")
                || s.contains("speedrun") || s.contains("speed run") || s.contains("gameplay")
                || s.matches(".*\\d+:\\d+.*")) {
            return false;
        }
        return s.equals("video speed")
                || s.equals("playback speed")
                || s.equals("speed")
                || s.equals("velocidad")
                || s.equals("velocidad de reproducción")
                || s.equals("velocidad del video")
                || s.equals("ajustar velocidad")
                || s.matches("^[0-9]+(\\.[0-9]+)?\\s*x$");
    }

    private boolean isSpeedViewId(String viewId) {
        if (viewId == null) return false;
        String v = viewId.toLowerCase(Locale.US);
        if (v.contains("title") || v.contains("card") || v.contains("item") || v.contains("thumbnail") || v.contains("channel")) {
            return false;
        }
        return v.contains("btn_speed")
                || v.contains("video_speed")
                || v.contains("playback_speed")
                || v.contains("speed_button")
                || v.contains("button_speed")
                || v.endsWith(":id/speed");
    }

    private boolean findAndClickSpeedNode(AccessibilityNodeInfo node) {
        if (node == null) return false;

        CharSequence desc = node.getContentDescription();
        CharSequence text = node.getText();
        String viewId = node.getViewIdResourceName();

        boolean match = isSpeedButtonLabel(desc) || isSpeedButtonLabel(text) || isSpeedViewId(viewId);

        if (match) {
            AccessibilityNodeInfo target = node;
            while (target != null && !target.isClickable()) {
                AccessibilityNodeInfo parent = target.getParent();
                if (target != node) target.recycle();
                target = parent;
                if (target != null) {
                    CharSequence pClass = target.getClassName();
                    String pc = pClass != null ? pClass.toString().toLowerCase(Locale.US) : "";
                    if (pc.contains("recycler") || pc.contains("list") || pc.contains("adapter") || pc.contains("card")) {
                        target.recycle();
                        target = null;
                        break;
                    }
                }
            }
            if (target != null && target.isClickable()) {
                CharSequence tClass = target.getClassName();
                String tc = tClass != null ? tClass.toString().toLowerCase(Locale.US) : "";
                if (!tc.contains("recycler") && !tc.contains("list") && !tc.contains("card")) {
                    Log.d(TAG, "Found speed button in UI, performing click: " + (desc != null ? desc : text));
                    boolean clicked = target.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                    if (target != node) target.recycle();
                    return clicked;
                }
                if (target != node) target.recycle();
            }
        }

        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) {
                boolean clicked = findAndClickSpeedNode(child);
                child.recycle();
                if (clicked) return true;
            }
        }
        return false;
    }

    private void launchSmartTube() {
        try {
            String[] smartTubePkgs = {
                "org.smarttube.stable",
                "com.teamsmart.videoplayer.tv",
                "com.liskovsoft.smarttubetv.beta",
                "com.liskovsoft.videoplayer"
            };
            Intent launchIntent = null;
            for (String pkg : smartTubePkgs) {
                // 1. Try Leanback TV launcher intent
                try {
                    launchIntent = getPackageManager().getLeanbackLaunchIntentForPackage(pkg);
                } catch (Exception ignored) {}
                // 2. Try standard launcher intent
                if (launchIntent == null) {
                    try {
                        launchIntent = getPackageManager().getLaunchIntentForPackage(pkg);
                    } catch (Exception ignored) {}
                }
                // 3. Try direct SplashActivity component
                if (launchIntent == null) {
                    Intent directIntent = new Intent(Intent.ACTION_MAIN);
                    directIntent.addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
                    directIntent.setComponent(new ComponentName(pkg, "com.liskovsoft.smartyoutubetv2.tv.ui.main.SplashActivity"));
                    if (getPackageManager().resolveActivity(directIntent, 0) != null) {
                        launchIntent = directIntent;
                    }
                }
                if (launchIntent != null) break;
            }

            // Fallback: direct intent to org.smarttube.stable SplashActivity
            if (launchIntent == null) {
                launchIntent = new Intent(Intent.ACTION_MAIN);
                launchIntent.setComponent(new ComponentName("org.smarttube.stable", "com.liskovsoft.smartyoutubetv2.tv.ui.main.SplashActivity"));
            }

            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            startActivity(launchIntent);
            Log.d(TAG, "Successfully started SmartTube with intent: " + launchIntent);
        } catch (Exception e) {
            Log.e(TAG, "Failed to launch SmartTube", e);
        }
    }

    private void openGoogleHome() {
        try {
            Intent intent = new Intent("com.google.android.libraries.tv.smarthome.intent.action.OPEN_SMART_HOME");
            intent.setComponent(new ComponentName("com.google.android.apps.tv.dreamx", "com.google.android.libraries.tv.smarthome.core.SmartHomeMainActivity"));
            intent.setPackage("com.google.android.apps.tv.dreamx");
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            startActivity(intent);
            Log.d(TAG, "Successfully opened Google Home Panel via direct Component");
        } catch (Exception e) {
            Log.w(TAG, "Failed direct component for Google Home, falling back to action intent", e);
            try {
                Intent fallback = new Intent("com.google.android.libraries.tv.smarthome.intent.action.OPEN_SMART_HOME");
                fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                startActivity(fallback);
            } catch (Exception e2) {
                Log.e(TAG, "Failed to open Google Home Panel", e2);
            }
        }
    }

    private void openQuickMenu() {
        try {
            QuickMenuOverlay.getInstance().toggle(this);
            Log.d(TAG, "Toggled Quick Menu Overlay");
        } catch (Exception e) {
            Log.e(TAG, "Failed to toggle Quick Menu Overlay", e);
        }
    }

    private void openBluetoothSettings() {
        try {
            Intent intent = new Intent();
            intent.setClassName("com.android.tv.settings", "com.android.tv.settings.accessories.AccessoriesActivity");
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
            Log.d(TAG, "Successfully opened Bluetooth Settings (AccessoriesActivity)");
        } catch (Exception e0) {
            Log.w(TAG, "Failed AccessoriesActivity, trying AddAccessoryActivity...", e0);
            try {
                Intent intent = new Intent();
                intent.setClassName("com.android.tv.settings", "com.android.tv.settings.accessories.AddAccessoryActivity");
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(intent);
                Log.d(TAG, "Successfully opened Bluetooth Settings (Add Accessory)");
            } catch (Exception e1) {
                Log.w(TAG, "Failed to open AddAccessoryActivity, trying general Bluetooth settings...", e1);
                try {
                    Intent intent = new Intent(Settings.ACTION_BLUETOOTH_SETTINGS);
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(intent);
                    Log.d(TAG, "Successfully opened Bluetooth Settings (Standard)");
                } catch (Exception e2) {
                    Log.w(TAG, "Failed standard Bluetooth settings, trying TV Settings activity...", e2);
                    try {
                        Intent intent = new Intent();
                        intent.setClassName("com.android.tv.settings", "com.android.tv.settings.connectivity.setup.ConnectBluetoothActivity");
                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(intent);
                        Log.d(TAG, "Successfully opened Bluetooth Settings (ConnectBluetoothActivity)");
                    } catch (Exception e3) {
                        Log.w(TAG, "Failed ConnectBluetoothActivity, trying general settings...", e3);
                        try {
                            Intent intent = new Intent(Settings.ACTION_SETTINGS);
                            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            startActivity(intent);
                            Log.d(TAG, "Successfully opened General Settings");
                        } catch (Exception e4) {
                            Log.e(TAG, "Failed to open any settings activity", e4);
                        }
                    }
                }
            }
        }
    }

    // ── Overlay helpers ──────────────────────────────────────────────────────

    private WindowManager.LayoutParams overlayMatchParams() {
        return new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
        );
    }

    // ── Blue light filter ────────────────────────────────────────────────────

    private void toggleBlueLight() {
        SharedPreferences op = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
        boolean active = op.getBoolean(KEY_BLUE_LIGHT, false);
        if (active) {
            setBlueLightPct(0);
        } else {
            int lastPct = op.getInt("blue_light_pct", 50);
            if (lastPct == 0) lastPct = 50;
            setBlueLightPct(lastPct);
        }
    }

    private void setBlueLightLevel(int level) {
        // Compatibilidad para atrás
        int pct = level == 1 ? 200 : level == 2 ? 450 : level == 3 ? 700 : 0;
        setBlueLightPct(pct);
    }

    private void setBlueLightPct(int pct) {
        SharedPreferences op = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
        if (pct > 0) {
            op.edit().putInt("blue_light_pct", pct).apply();
        }
        if (pct == 0) {
            op.edit().putBoolean(KEY_BLUE_LIGHT, false).apply();
            hideBlueLightOverlay();
        } else {
            op.edit().putBoolean(KEY_BLUE_LIGHT, true).apply();
            showBlueLightOverlayPct(pct);
        }
    }

    private void showBlueLightOverlayPct(final int pct) {
        isBlueLightActive = true;
        handler.post(new Runnable() {
            @Override
            public void run() {
                try {
                    WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
                    if (wm == null) { isBlueLightActive = false; return; }
                    
                    // Calculamos alpha basado en % de 1000 (máximo 150 para que no tape completamente la pantalla)
                    int alpha = (int) ((pct / 1000.0f) * 150);
                    if (alpha < 1) alpha = 1;
                    
                    if (blueLightOverlayView != null) {
                        blueLightOverlayView.setBackgroundColor(Color.argb(alpha, 240, 120, 0));
                    } else {
                        blueLightOverlayView = new View(ButtonMappingService.this);
                        blueLightOverlayView.setBackgroundColor(Color.argb(alpha, 240, 120, 0)); // Tono naranja cálido y suave
                        wm.addView(blueLightOverlayView, overlayMatchParams());
                    }
                    blueLightShowRetries = 0; // Reset retries on success
                    getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE).edit().putBoolean(KEY_BLUE_LIGHT, true).apply();
                    if (com.nitsutech.omnitv.ai.AiSummaryOverlay.getInstance().isShowing()) {
                        com.nitsutech.omnitv.ai.AiSummaryOverlay.getInstance().updateInternalFilters(ButtonMappingService.this);
                    }
                    Log.d(TAG, "Blue light overlay shown pct: " + pct + " (alpha=" + alpha + ")");
                } catch (Exception e) {
                    isBlueLightActive = false;
                    Log.e(TAG, "Error showing blue light overlay", e);
                    if (blueLightShowRetries < 5) {
                        blueLightShowRetries++;
                        Log.w(TAG, "Retrying to show blue light in 1s (attempt " + blueLightShowRetries + ")");
                        handler.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                  showBlueLightOverlayPct(pct);
                            }
                        }, 1000);
                    }
                }
            }
        });
    }

    private void showBlueLightOverlay() {
        SharedPreferences op = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
        int pct = op.getInt("blue_light_pct", 50);
        showBlueLightOverlayPct(pct == 0 ? 50 : pct);
    }

    private void hideBlueLightOverlay() {
        if (!isBlueLightActive || blueLightOverlayView == null) return;
        isBlueLightActive = false;
        final View v = blueLightOverlayView;
        blueLightOverlayView = null;
        handler.post(new Runnable() {
            @Override
            public void run() {
                try {
                    WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
                    if (wm != null) wm.removeView(v);
                    getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE).edit().putBoolean(KEY_BLUE_LIGHT, false).apply();
                    if (com.nitsutech.omnitv.ai.AiSummaryOverlay.getInstance().isShowing()) {
                        com.nitsutech.omnitv.ai.AiSummaryOverlay.getInstance().updateInternalFilters(ButtonMappingService.this);
                    }
                } catch (Exception e) { Log.e(TAG, "Error hiding blue light overlay", e); }
            }
        });
    }

    // ── Clock overlay ────────────────────────────────────────────────────────

    private void toggleClock() {
        if (isClockActive) hideClockOverlay(); else showClockOverlay();
    }

    private void showClockOverlay() {
        if (isClockActive) return;
        isClockActive = true;
        handler.post(new Runnable() {
            @Override
            public void run() {
                try {
                    WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
                    if (wm == null) { isClockActive = false; return; }

                    SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
                    int colorIdx = prefs.getInt("clock_text_color_idx", 0);
                    int bgIdx = prefs.getInt("clock_bg_color_idx", 0);
                    int alphaPct = prefs.getInt("clock_bg_alpha_pct", 1);
                    int textAlphaPct = prefs.getInt("clock_text_alpha_pct", 100);
                    int posIdx = prefs.getInt("clock_position_idx", 0);

                    int sizeSp = prefs.getInt("clock_size_sp", 10);
                    int paddingDp = prefs.getInt("clock_padding_dp", 3);
                    int xDp = prefs.getInt("clock_pos_x_dp", 16);
                    int yDp = prefs.getInt("clock_pos_y_dp", 16);

                    int[] textColors = {0xFFFFFFFF, 0xFF000000, 0xFFFFFF00, 0xFFFF0000, 0xFF00FF00, 0xFF0000FF};
                    int rawColor = textColors[colorIdx >= 0 && colorIdx < textColors.length ? colorIdx : 0];
                    int textAlphaVal = (int) (textAlphaPct * 2.55);
                    int textColor = (rawColor & 0x00FFFFFF) | (textAlphaVal << 24);

                    int[][] bgRGBs = {
                        {0, 0, 0},
                        {80, 80, 80},
                        {15, 15, 40}
                    };

                    int bgColor;
                    if (bgIdx == 3 || alphaPct == 0) {
                        bgColor = Color.TRANSPARENT;
                    } else {
                        int alphaVal = (int) (alphaPct * 2.55);
                        int[] rgb = bgRGBs[bgIdx >= 0 && bgIdx < bgRGBs.length ? bgIdx : 0];
                        bgColor = Color.argb(alphaVal, rgb[0], rgb[1], rgb[2]);
                    }

                    int[] positions = {
                        Gravity.TOP | Gravity.END,
                        Gravity.TOP | Gravity.START,
                        Gravity.BOTTOM | Gravity.END,
                        Gravity.BOTTOM | Gravity.START,
                        Gravity.CENTER
                    };
                    int gravity = positions[posIdx >= 0 && posIdx < positions.length ? posIdx : 0];

                    android.util.DisplayMetrics dm = getResources().getDisplayMetrics();

                    // Convert padding, x offset, and y offset from dp to pixels
                    int paddingPx = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, paddingDp, dm);
                    int paddingPxHalf = paddingPx / 2;

                    int offsetX = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, xDp, dm);
                    int offsetY = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, yDp, dm);

                    TextView tv = new TextView(ButtonMappingService.this);
                    tv.setTextColor(textColor);
                    tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
                    tv.setTypeface(Typeface.DEFAULT_BOLD);
                    tv.setPadding(paddingPx, paddingPxHalf, paddingPx, paddingPxHalf);
                    tv.setBackgroundColor(bgColor);

                    clockTextView = tv;
                    clockOverlayView = tv;
                    updateClockText();

                    WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                            WindowManager.LayoutParams.WRAP_CONTENT,
                            WindowManager.LayoutParams.WRAP_CONTENT,
                            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                    | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                                    | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                            PixelFormat.TRANSLUCENT
                    );
                    p.gravity = gravity;
                    p.x = offsetX;
                    p.y = offsetY;

                    wm.addView(clockOverlayView, p);

                    if (isDimmerActive && dimmerOverlayView != null) {
                        try {
                            wm.removeView(dimmerOverlayView);
                        } catch (Exception ignored) {}
                        try {
                            wm.addView(dimmerOverlayView, overlayMatchParams());
                        } catch (Exception ignored) {}
                    }

                    clockShowRetries = 0; // Reset retries on success
                    getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE).edit().putBoolean(KEY_CLOCK, true).apply();
                    handler.postDelayed(clockUpdateRunnable, 1000);
                    Log.d(TAG, "Clock overlay shown");
                } catch (Exception e) {
                    isClockActive = false;
                    Log.e(TAG, "Error showing clock overlay", e);
                    if (clockShowRetries < 5) {
                        clockShowRetries++;
                        Log.w(TAG, "Retrying to show clock in 1s (attempt " + clockShowRetries + ")");
                        handler.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                showClockOverlay();
                            }
                        }, 1000);
                    }
                }
            }
        });
    }

    private void hideClockOverlay() {
        if (!isClockActive || clockOverlayView == null) return;
        isClockActive = false;
        handler.removeCallbacks(clockUpdateRunnable);
        final View v = clockOverlayView;
        clockOverlayView = null;
        clockTextView = null;
        handler.post(new Runnable() {
            @Override
            public void run() {
                try {
                    WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
                    if (wm != null) wm.removeView(v);
                    getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE).edit().putBoolean(KEY_CLOCK, false).apply();
                } catch (Exception e) { Log.e(TAG, "Error hiding clock overlay", e); }
            }
        });
    }

    private void updateClockText() {
        if (clockTextView == null) return;
        clockTextView.setText(DateFormat.getTimeFormat(this).format(new Date()));
    }

    // ── Dimmer overlay ───────────────────────────────────────────────────────

    private void toggleDimmer() {
        if (isDimmerActive) hideDimmerOverlay(); else showDimmerOverlay();
    }

    private void showDimmerOverlay() {
        if (isDimmerActive) return;
        isDimmerActive = true;
        handler.post(new Runnable() {
            @Override
            public void run() {
                try {
                    WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
                    if (wm == null) { isDimmerActive = false; return; }
                    
                    SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
                    int brightnessPct = prefs.getInt("dimmer_brightness_pct", 50);
                    int alphaVal = (int) ((100 - brightnessPct) * 2.55);

                    dimmerOverlayView = new View(ButtonMappingService.this);
                    dimmerOverlayView.setBackgroundColor(Color.argb(alphaVal, 0, 0, 0));
                    wm.addView(dimmerOverlayView, overlayMatchParams());
                    dimmerShowRetries = 0; // Reset retries on success
                    getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE).edit().putBoolean(KEY_DIMMER, true).apply();
                    if (com.nitsutech.omnitv.ai.AiSummaryOverlay.getInstance().isShowing()) {
                        com.nitsutech.omnitv.ai.AiSummaryOverlay.getInstance().updateInternalFilters(ButtonMappingService.this);
                    }
                    Log.d(TAG, "Dimmer overlay shown at " + brightnessPct + "% brightness");
                } catch (Exception e) {
                    isDimmerActive = false;
                    Log.e(TAG, "Error showing dimmer overlay", e);
                    if (dimmerShowRetries < 5) {
                        dimmerShowRetries++;
                        Log.w(TAG, "Retrying to show dimmer in 1s (attempt " + dimmerShowRetries + ")");
                        handler.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                showDimmerOverlay();
                            }
                        }, 1000);
                    }
                }
            }
        });
    }

    public void setDimmerBrightness(final int pct) {
        handler.post(new Runnable() {
            @Override
            public void run() {
                SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
                prefs.edit()
                        .putInt("dimmer_brightness_pct", pct)
                        .putFloat("dimmer_brightness_pct_float", (float) pct)
                        .apply();
                if (isDimmerActive && dimmerOverlayView != null) {
                    int alphaVal = (int) ((100 - pct) * 2.55);
                    dimmerOverlayView.setBackgroundColor(Color.argb(alphaVal, 0, 0, 0));
                    if (com.nitsutech.omnitv.ai.AiSummaryOverlay.getInstance().isShowing()) {
                        com.nitsutech.omnitv.ai.AiSummaryOverlay.getInstance().updateInternalFilters(ButtonMappingService.this);
                    }
                } else if (!isDimmerActive) {
                    showDimmerOverlay();
                }
            }
        });
    }

    private void adjustBrightness(final int delta) {
        handler.post(new Runnable() {
            @Override
            public void run() {
                SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
                int cur = prefs.getInt("dimmer_brightness_pct", 50);
                int next = cur + delta;
                if (next < 0) next = 0;
                if (next > 100) next = 100;
                prefs.edit()
                        .putInt("dimmer_brightness_pct", next)
                        .putFloat("dimmer_brightness_pct_float", (float) next)
                        .apply();
                Log.d(TAG, "Adjusted brightness to: " + next + "%");
                if (isDimmerActive && dimmerOverlayView != null) {
                    int alphaVal = (int) ((100 - next) * 2.55);
                    dimmerOverlayView.setBackgroundColor(Color.argb(alphaVal, 0, 0, 0));
                    if (com.nitsutech.omnitv.ai.AiSummaryOverlay.getInstance().isShowing()) {
                        com.nitsutech.omnitv.ai.AiSummaryOverlay.getInstance().updateInternalFilters(ButtonMappingService.this);
                    }
                } else {
                    showDimmerOverlay();
                }

                String levelsStr = prefs.getString("brightness_levels_list", "80,50,20");
                String[] parts = levelsStr.split(",");
                int closestIdx = 0;
                int totalLevels = parts.length;
                if (totalLevels > 0) {
                    int minDiff = Integer.MAX_VALUE;
                    for (int i = 0; i < parts.length; i++) {
                        try {
                            int lVal = Integer.parseInt(parts[i].trim());
                            int diff = Math.abs(next - lVal);
                            if (diff < minDiff) {
                                minDiff = diff;
                                closestIdx = i;
                            }
                        } catch (Exception ignored) {}
                    }
                }
                showBrightnessHud(next, closestIdx + 1, totalLevels > 0 ? totalLevels : 1);
            }
        });
    }

    private void cycleBrightness() {
        handler.post(new Runnable() {
            @Override
            public void run() {
                SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
                int cur = prefs.getInt("dimmer_brightness_pct", 50);
                String levelsStr = prefs.getString("brightness_levels_list", "80,50,20");
                
                String[] parts = levelsStr.split(",");
                if (parts.length == 0) return;
                
                int[] levels = new int[parts.length];
                for (int i = 0; i < parts.length; i++) {
                    try {
                        levels[i] = Integer.parseInt(parts[i].trim());
                    } catch (Exception e) {
                        levels[i] = 50;
                    }
                }
                
                int closestIdx = 0;
                int minDiff = Math.abs(cur - levels[0]);
                for (int i = 1; i < levels.length; i++) {
                    int diff = Math.abs(cur - levels[i]);
                    if (diff < minDiff) {
                        minDiff = diff;
                        closestIdx = i;
                    }
                }
                
                int nextIdx = (closestIdx + 1) % levels.length;
                int next = levels[nextIdx];
                
                prefs.edit()
                        .putInt("dimmer_brightness_pct", next)
                        .putFloat("dimmer_brightness_pct_float", (float) next)
                        .apply();
                Log.d(TAG, "Cycled brightness from " + cur + "% to " + next + "%");
                if (isDimmerActive && dimmerOverlayView != null) {
                    int alphaVal = (int) ((100 - next) * 2.55);
                    dimmerOverlayView.setBackgroundColor(Color.argb(alphaVal, 0, 0, 0));
                } else {
                    showDimmerOverlay();
                }
                showBrightnessHud(next, nextIdx + 1, levels.length);
            }
        });
    }

    private void cycleBrightnessReverse() {
        handler.post(new Runnable() {
            @Override
            public void run() {
                SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
                int cur = prefs.getInt("dimmer_brightness_pct", 50);
                String levelsStr = prefs.getString("brightness_levels_list", "80,50,20");

                String[] parts = levelsStr.split(",");
                if (parts.length == 0) return;

                int[] levels = new int[parts.length];
                for (int i = 0; i < parts.length; i++) {
                    try {
                        levels[i] = Integer.parseInt(parts[i].trim());
                    } catch (Exception e) {
                        levels[i] = 50;
                    }
                }

                int closestIdx = 0;
                int minDiff = Math.abs(cur - levels[0]);
                for (int i = 1; i < levels.length; i++) {
                    int diff = Math.abs(cur - levels[i]);
                    if (diff < minDiff) {
                        minDiff = diff;
                        closestIdx = i;
                    }
                }

                int nextIdx = (closestIdx - 1 + levels.length) % levels.length;
                int next = levels[nextIdx];

                prefs.edit()
                        .putInt("dimmer_brightness_pct", next)
                        .putFloat("dimmer_brightness_pct_float", (float) next)
                        .apply();
                Log.d(TAG, "Cycled brightness reverse from " + cur + "% to " + next + "%");
                if (isDimmerActive && dimmerOverlayView != null) {
                    int alphaVal = (int) ((100 - next) * 2.55);
                    dimmerOverlayView.setBackgroundColor(Color.argb(alphaVal, 0, 0, 0));
                } else {
                    showDimmerOverlay();
                }
                showBrightnessHud(next, nextIdx + 1, levels.length);
            }
        });
    }

    // ── Brightness Indicator HUD overlay ──────────────────────────────────────

    public void showBrightnessHud(final int currentPct, final int currentLevelIdx, final int totalLevels) {
        handler.post(new Runnable() {
            @Override
            public void run() {
                try {
                    SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
                    boolean enabled = prefs.getBoolean("brightness_hud_enabled", true);
                    if (!enabled) return;

                    handler.removeCallbacks(hideBrightnessHudRunnable);
                    if (osdMessageOverlayView != null) {
                        hideOsdMessageOverlay();
                    }

                    WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
                    if (wm == null) return;

                    int formatIdx = prefs.getInt("brightness_hud_format_idx", 0);
                    int colorIdx = prefs.getInt("brightness_hud_text_color_idx", 0);
                    int bgIdx = prefs.getInt("brightness_hud_bg_color_idx", 0);
                    int alphaPct = prefs.getInt("brightness_hud_bg_alpha_pct", 35);
                    int textAlphaPct = prefs.getInt("brightness_hud_text_alpha_pct", 100);
                    int posIdx = prefs.getInt("brightness_hud_position_idx", 0);

                    int sizeSp = prefs.getInt("brightness_hud_size_sp", 16);
                    int paddingDp = prefs.getInt("brightness_hud_padding_dp", 12);
                    int xDp = prefs.getInt("brightness_hud_pos_x_dp", 16);
                    int yDp = prefs.getInt("brightness_hud_pos_y_dp", 16);
                    int durationMs = prefs.getInt("brightness_hud_duration_ms", 2000);

                    String text;
                    int curLvl = Math.max(1, currentLevelIdx);
                    int totLvls = Math.max(1, totalLevels);
                    String brightnessWord = I18n.isSpanish(ButtonMappingService.this) ? "Brillo" : "Brightness";
                    String levelWord = I18n.isSpanish(ButtonMappingService.this) ? "Nivel" : "Level";
                    switch (formatIdx) {
                        case 1:
                            text = currentPct + "% " + brightnessWord + " (" + curLvl + "/" + totLvls + ")";
                            break;
                        case 2:
                            text = brightnessWord + " " + currentPct + "% (" + curLvl + "/" + totLvls + ")";
                            break;
                        case 3:
                            text = "(" + curLvl + "/" + totLvls + ") " + currentPct + "%";
                            break;
                        case 4:
                            text = currentPct + "%";
                            break;
                        case 5:
                            text = levelWord + " " + curLvl + "/" + totLvls + " (" + currentPct + "%)";
                            break;
                        case 0:
                        default:
                            text = currentPct + "% (" + curLvl + "/" + totLvls + ")";
                            break;
                    }

                    float brightnessFactor = Math.max(0.12f, currentPct / 100.0f);

                    int[] textColors = {0xFFFFFFFF, 0xFF000000, 0xFFFFFF00, 0xFFFF0000, 0xFF00FF00, 0xFF0000FF};
                    int rawColor = textColors[colorIdx >= 0 && colorIdx < textColors.length ? colorIdx : 0];
                    int textAlphaVal = (int) (textAlphaPct * 2.55);

                    int r = Color.red(rawColor);
                    int g = Color.green(rawColor);
                    int b = Color.blue(rawColor);
                    if (isBlueLightActive) {
                        int bluePct = prefs.getInt("blue_light_pct", 50);
                        b = (int) (b * (1.0f - (bluePct / 100.0f) * 0.7f));
                    }
                    int dimmedR = Math.round(r * brightnessFactor);
                    int dimmedG = Math.round(g * brightnessFactor);
                    int dimmedB = Math.round(b * brightnessFactor);
                    int textColor = Color.argb(textAlphaVal, dimmedR, dimmedG, dimmedB);

                    int[][] bgRGBs = {
                        {0, 0, 0},
                        {80, 80, 80},
                        {15, 15, 40}
                    };

                    int bgColor;
                    if (bgIdx == 3 || alphaPct == 0) {
                        bgColor = Color.TRANSPARENT;
                    } else {
                        int alphaVal = (int) (alphaPct * 2.55);
                        int[] rgb = bgRGBs[bgIdx >= 0 && bgIdx < bgRGBs.length ? bgIdx : 0];
                        int bgR = Math.round(rgb[0] * brightnessFactor);
                        int bgG = Math.round(rgb[1] * brightnessFactor);
                        int bgB = Math.round(rgb[2] * brightnessFactor);
                        if (isBlueLightActive) {
                            int bluePct = prefs.getInt("blue_light_pct", 50);
                            bgB = (int) (bgB * (1.0f - (bluePct / 100.0f) * 0.7f));
                        }
                        bgColor = Color.argb(alphaVal, bgR, bgG, bgB);
                    }

                    int[] positions = {
                        Gravity.TOP | Gravity.END,
                        Gravity.TOP | Gravity.START,
                        Gravity.BOTTOM | Gravity.END,
                        Gravity.BOTTOM | Gravity.START,
                        Gravity.CENTER
                    };
                    int gravity = positions[posIdx >= 0 && posIdx < positions.length ? posIdx : 0];

                    android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
                    int paddingPx = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, paddingDp, dm);
                    int paddingPxHalf = paddingPx / 2;
                    int offsetX = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, xDp, dm);
                    int offsetY = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, yDp, dm);

                    int cornerRadiusPx = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 6, dm);
                    GradientDrawable bgDrawable = new GradientDrawable();
                    bgDrawable.setColor(bgColor);
                    bgDrawable.setCornerRadius(cornerRadiusPx);

                    if (brightnessHudOverlayView == null) {
                        TextView tv = new TextView(ButtonMappingService.this);
                        tv.setText(text);
                        tv.setTextColor(textColor);
                        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
                        tv.setTypeface(Typeface.DEFAULT_BOLD);
                        tv.setPadding(paddingPx, paddingPxHalf, paddingPx, paddingPxHalf);
                        tv.setBackground(bgDrawable);

                        brightnessHudTextView = tv;
                        brightnessHudOverlayView = tv;

                        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                                WindowManager.LayoutParams.WRAP_CONTENT,
                                WindowManager.LayoutParams.WRAP_CONTENT,
                                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                                PixelFormat.TRANSLUCENT
                        );
                        p.gravity = gravity;
                        p.x = offsetX;
                        p.y = offsetY;

                        wm.addView(brightnessHudOverlayView, p);
                    } else {
                        if (brightnessHudTextView != null) {
                            brightnessHudTextView.setText(text);
                            brightnessHudTextView.setTextColor(textColor);
                            brightnessHudTextView.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
                            brightnessHudTextView.setPadding(paddingPx, paddingPxHalf, paddingPx, paddingPxHalf);
                            brightnessHudTextView.setBackground(bgDrawable);
                        }
                        WindowManager.LayoutParams p = (WindowManager.LayoutParams) brightnessHudOverlayView.getLayoutParams();
                        if (p != null) {
                            p.gravity = gravity;
                            p.x = offsetX;
                            p.y = offsetY;
                            wm.updateViewLayout(brightnessHudOverlayView, p);
                        }
                    }

                    handler.postDelayed(hideBrightnessHudRunnable, durationMs);
                } catch (Exception e) {
                    Log.e(TAG, "Error showing brightness HUD overlay", e);
                }
            }
        });
    }

    private void hideBrightnessHudOverlay() {
        if (brightnessHudOverlayView == null) return;
        final View v = brightnessHudOverlayView;
        brightnessHudOverlayView = null;
        brightnessHudTextView = null;
        handler.post(new Runnable() {
            @Override
            public void run() {
                try {
                    WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
                    if (wm != null) wm.removeView(v);
                } catch (Exception e) {
                    Log.e(TAG, "Error hiding brightness HUD overlay", e);
                }
            }
        });
    }

    // ── OSD HUD overlay (non-intrusive top-left notification matching brightness HUD) ──

    public void showOsdMessage(final CharSequence text) {
        showOsdMessage(text, -1);
    }

    public void showOsdMessage(final CharSequence text, final int customDurationMs) {
        if (text == null || text.length() == 0) return;
        handler.post(new Runnable() {
            @Override
            public void run() {
                try {
                    SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
                    handler.removeCallbacks(hideOsdMessageRunnable);
                    if (brightnessHudOverlayView != null) {
                        hideBrightnessHudOverlay();
                    }

                    WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
                    if (wm == null) return;

                    int colorIdx = prefs.getInt("brightness_hud_text_color_idx", 0);
                    int bgIdx = prefs.getInt("brightness_hud_bg_color_idx", 0);
                    int alphaPct = prefs.getInt("brightness_hud_bg_alpha_pct", 35);
                    int textAlphaPct = prefs.getInt("brightness_hud_text_alpha_pct", 100);
                    // Default to top-left (index 1 = Gravity.TOP | Gravity.START)
                    int posIdx = prefs.getInt("brightness_hud_position_idx", 1);

                    int sizeSp = Math.max(11, prefs.getInt("brightness_hud_size_sp", 12));
                    int paddingDp = prefs.getInt("brightness_hud_padding_dp", 12);
                    int xDp = prefs.getInt("brightness_hud_pos_x_dp", 16);
                    int yDp = prefs.getInt("brightness_hud_pos_y_dp", 16);
                    int defaultDuration = (text.length() > 30) ? 2800 : 2000;
                    int durationMs = customDurationMs > 0 ? customDurationMs : prefs.getInt("brightness_hud_duration_ms", defaultDuration);

                    float brightnessFactor = 1.0f;
                    if (isDimmerActive) {
                        int curDimmerPct = prefs.getInt("dimmer_brightness_pct", 100);
                        brightnessFactor = Math.max(0.12f, curDimmerPct / 100.0f);
                    }

                    int[] textColors = {0xFFFFFFFF, 0xFF000000, 0xFFFFFF00, 0xFFFF0000, 0xFF00FF00, 0xFF0000FF};
                    int rawColor = textColors[colorIdx >= 0 && colorIdx < textColors.length ? colorIdx : 0];
                    int textAlphaVal = (int) (textAlphaPct * 2.55);

                    int r = Color.red(rawColor);
                    int g = Color.green(rawColor);
                    int b = Color.blue(rawColor);
                    if (isBlueLightActive) {
                        int bluePct = prefs.getInt("blue_light_pct", 50);
                        b = (int) (b * (1.0f - (bluePct / 100.0f) * 0.7f));
                    }
                    int dimmedR = Math.round(r * brightnessFactor);
                    int dimmedG = Math.round(g * brightnessFactor);
                    int dimmedB = Math.round(b * brightnessFactor);
                    int textColor = Color.argb(textAlphaVal, dimmedR, dimmedG, dimmedB);

                    int[][] bgRGBs = {
                        {0, 0, 0},
                        {80, 80, 80},
                        {15, 15, 40}
                    };

                    int bgColor;
                    if (bgIdx == 3 || alphaPct == 0) {
                        bgColor = Color.TRANSPARENT;
                    } else {
                        int alphaVal = (int) (alphaPct * 2.55);
                        int[] rgb = bgRGBs[bgIdx >= 0 && bgIdx < bgRGBs.length ? bgIdx : 0];
                        int bgR = Math.round(rgb[0] * brightnessFactor);
                        int bgG = Math.round(rgb[1] * brightnessFactor);
                        int bgB = Math.round(rgb[2] * brightnessFactor);
                        if (isBlueLightActive) {
                            int bluePct = prefs.getInt("blue_light_pct", 50);
                            bgB = (int) (bgB * (1.0f - (bluePct / 100.0f) * 0.7f));
                        }
                        bgColor = Color.argb(alphaVal, bgR, bgG, bgB);
                    }

                    int[] positions = {
                        Gravity.TOP | Gravity.END,      // 0
                        Gravity.TOP | Gravity.START,    // 1 (Default top-left)
                        Gravity.BOTTOM | Gravity.END,   // 2
                        Gravity.BOTTOM | Gravity.START, // 3
                        Gravity.CENTER                  // 4
                    };
                    int gravity = positions[posIdx >= 0 && posIdx < positions.length ? posIdx : 1];

                    android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
                    int paddingPx = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, paddingDp, dm);
                    int paddingPxHalf = (int) (paddingPx * 0.6f);
                    int offsetX = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, xDp, dm);
                    int offsetY = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, yDp, dm);
                    int cornerRadiusPx = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 6, dm);

                    GradientDrawable bgDrawable = new GradientDrawable();
                    bgDrawable.setColor(bgColor);
                    bgDrawable.setCornerRadius(cornerRadiusPx);

                    if (osdMessageOverlayView == null) {
                        TextView tv = new TextView(ButtonMappingService.this);
                        tv.setText(text);
                        tv.setTextColor(textColor);
                        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
                        tv.setTypeface(Typeface.DEFAULT_BOLD);
                        tv.setPadding(paddingPx, paddingPxHalf, paddingPx, paddingPxHalf);
                        tv.setBackground(bgDrawable);

                        osdMessageTextView = tv;
                        osdMessageOverlayView = tv;

                        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                                WindowManager.LayoutParams.WRAP_CONTENT,
                                WindowManager.LayoutParams.WRAP_CONTENT,
                                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                                PixelFormat.TRANSLUCENT
                        );
                        p.gravity = gravity;
                        p.x = offsetX;
                        p.y = offsetY;

                        wm.addView(osdMessageOverlayView, p);
                    } else {
                        if (osdMessageTextView != null) {
                            osdMessageTextView.setText(text);
                            osdMessageTextView.setTextColor(textColor);
                            osdMessageTextView.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
                            osdMessageTextView.setPadding(paddingPx, paddingPxHalf, paddingPx, paddingPxHalf);
                            osdMessageTextView.setBackground(bgDrawable);
                        }
                        WindowManager.LayoutParams p = (WindowManager.LayoutParams) osdMessageOverlayView.getLayoutParams();
                        if (p != null) {
                            p.gravity = gravity;
                            p.x = offsetX;
                            p.y = offsetY;
                            wm.updateViewLayout(osdMessageOverlayView, p);
                        }
                    }

                    handler.postDelayed(hideOsdMessageRunnable, durationMs);
                } catch (Exception e) {
                    Log.e(TAG, "Error showing OSD message overlay", e);
                }
            }
        });
    }

    private void hideOsdMessageOverlay() {
        if (osdMessageOverlayView == null) return;
        final View v = osdMessageOverlayView;
        osdMessageOverlayView = null;
        osdMessageTextView = null;
        handler.post(new Runnable() {
            @Override
            public void run() {
                try {
                    WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
                    if (wm != null) wm.removeView(v);
                } catch (Exception e) {
                    Log.e(TAG, "Error hiding OSD message overlay", e);
                }
            }
        });
    }

    public static void showOsdToast(final Context context, final CharSequence message) {
        if (instance != null) {
            instance.showOsdMessage(message);
        } else {
            try {
                android.os.Handler mainHandler = new android.os.Handler(android.os.Looper.getMainLooper());
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (context != null) {
                            Toast.makeText(context.getApplicationContext(), message, Toast.LENGTH_SHORT).show();
                        }
                    }
                });
            } catch (Exception ignored) {}
        }
    }

    private void hideDimmerOverlay() {
        if (!isDimmerActive || dimmerOverlayView == null) return;
        isDimmerActive = false;
        final View v = dimmerOverlayView;
        dimmerOverlayView = null;
        handler.post(new Runnable() {
            @Override
            public void run() {
                try {
                    WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
                    if (wm != null) wm.removeView(v);
                    getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE).edit().putBoolean(KEY_DIMMER, false).apply();
                    if (com.nitsutech.omnitv.ai.AiSummaryOverlay.getInstance().isShowing()) {
                        com.nitsutech.omnitv.ai.AiSummaryOverlay.getInstance().updateInternalFilters(ButtonMappingService.this);
                    }
                } catch (Exception e) { Log.e(TAG, "Error hiding dimmer overlay", e); }
            }
        });
    }

    public boolean isDimmerActive() {
        return isDimmerActive;
    }

    public boolean isBlueLightActive() {
        return isBlueLightActive;
    }

    // ── ¿Sigues viendo? (Inactividad) ───────────────────────────────────────

    private void toggleStillWatching() {
        SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
        boolean nextState = !prefs.getBoolean(KEY_STILL_WATCHING, false);
        prefs.edit().putBoolean(KEY_STILL_WATCHING, nextState).apply();
        if (nextState) {
            startStillWatchingTimer();
        } else {
            stopStillWatchingTimer();
        }
        showOsdMessage(nextState ? I18n.get(this, R.string.toast_still_watching_enabled) : I18n.get(this, R.string.toast_still_watching_disabled));
    }

    private void updateStillWatching() {
        SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
        boolean enabled = prefs.getBoolean(KEY_STILL_WATCHING, false);
        if (enabled) {
            startStillWatchingTimer();
        } else {
            stopStillWatchingTimer();
        }
    }

    private void startStillWatchingTimer() {
        stopStillWatchingTimer();
        SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
        int intervalMin = prefs.getInt(KEY_STILL_WATCHING_INTERVAL, 30);
        cachedStillWatchingIntervalMs = intervalMin * 60 * 1000L;
        isStillWatchingActive = true;
        handler.postDelayed(stillWatchingIntervalRunnable, cachedStillWatchingIntervalMs);
        Log.d(TAG, "Still watching timer started for " + intervalMin + " minutes.");
    }

    private void stopStillWatchingTimer() {
        isStillWatchingActive = false;
        handler.removeCallbacks(stillWatchingIntervalRunnable);
        dismissStillWatchingPrompt();
    }

    private void resetStillWatchingTimerOnKeyPress() {
        if (isStillWatchingPromptActive) {
            dismissStillWatchingPrompt();
        }
        if (isStillWatchingActive) {
            handler.removeCallbacks(stillWatchingIntervalRunnable);
            handler.postDelayed(stillWatchingIntervalRunnable, cachedStillWatchingIntervalMs);
        }
    }

    private void showStillWatchingPrompt() {
        handler.post(new Runnable() {
            @Override
            public void run() {
                try {
                    WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
                    if (wm == null) return;
                    dismissStillWatchingPrompt();

                    SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
                    stillWatchingCountdownSeconds = prefs.getInt(KEY_STILL_WATCHING_TIMEOUT, 30);
                    int pos = prefs.getInt(KEY_STILL_WATCHING_POS, 0);
                    int alpha = prefs.getInt(KEY_STILL_WATCHING_ALPHA, 85);
                    int textSizeSp = prefs.getInt(KEY_STILL_WATCHING_SIZE, 14);
                    int padDp = prefs.getInt(KEY_STILL_WATCHING_PAD, 14);
                    int offsetX = prefs.getInt(KEY_STILL_WATCHING_X, 16);
                    int offsetY = prefs.getInt(KEY_STILL_WATCHING_Y, 16);

                    float density = getResources().getDisplayMetrics().density;

                    TextView tv = new TextView(ButtonMappingService.this);
                    tv.setTextColor(Color.WHITE);
                    tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp);
                    tv.setTypeface(Typeface.DEFAULT_BOLD);
                    int padPxHorizontal = Math.round((padDp + 4) * density);
                    int padPxVertical = Math.round(padDp * density);
                    tv.setPadding(padPxHorizontal, padPxVertical, padPxHorizontal, padPxVertical);

                    int bgAlphaPx = (int) (alpha * 2.55);
                    tv.setBackgroundColor(Color.argb(bgAlphaPx, 20, 24, 33));

                    stillWatchingOverlayView = tv;
                    isStillWatchingPromptActive = true;

                    updateStillWatchingPromptText();

                    WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                            WindowManager.LayoutParams.WRAP_CONTENT,
                            WindowManager.LayoutParams.WRAP_CONTENT,
                            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                                    | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                            PixelFormat.TRANSLUCENT
                    );

                    switch (pos) {
                        case 0: p.gravity = Gravity.TOP | Gravity.START; break;
                        case 1: p.gravity = Gravity.TOP | Gravity.END; break;
                        case 2: p.gravity = Gravity.BOTTOM | Gravity.START; break;
                        case 3: p.gravity = Gravity.BOTTOM | Gravity.END; break;
                        case 4: p.gravity = Gravity.CENTER; break;
                        default: p.gravity = Gravity.TOP | Gravity.START; break;
                    }

                    p.x = Math.round(offsetX * density);
                    p.y = Math.round(offsetY * density);

                    wm.addView(stillWatchingOverlayView, p);
                    handler.postDelayed(stillWatchingCountdownRunnable, 1000);

                    boolean beepEnabled = prefs.getBoolean(KEY_STILL_WATCHING_BEEP, true);
                    if (beepEnabled) {
                        int beepDelay = prefs.getInt(KEY_STILL_WATCHING_BEEP_DELAY, 9);
                        if (beepDelay <= 0) {
                            playStillWatchingBeep();
                            int beepInterval = prefs.getInt(KEY_STILL_WATCHING_BEEP_INTERVAL, 10);
                            if (beepInterval < 1) beepInterval = 1;
                            handler.postDelayed(stillWatchingBeepRunnable, beepInterval * 1000L);
                        } else {
                            handler.postDelayed(stillWatchingBeepRunnable, beepDelay * 1000L);
                        }
                    }

                    Log.d(TAG, "Still watching prompt shown");
                } catch (Exception e) { Log.e(TAG, "Error showing still watching prompt", e); }
            }
        });
    }

    private void playStillWatchingBeep() {
        if (!isStillWatchingPromptActive || isBlackScreenActive) return;
        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            if (pm != null && !pm.isInteractive()) return;
        } catch (Exception ignored) {}

        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
                    int volPct = prefs.getInt(KEY_STILL_WATCHING_BEEP_VOLUME, 65);
                    int toneType = prefs.getInt(KEY_STILL_WATCHING_BEEP_TONE, 0);
                    if (volPct < 1) volPct = 1;
                    if (volPct > 100) volPct = 100;

                    int sampleRate = 44100;
                    short[] buffer;
                    int numSamples;
                    int durationMs;

                    if (toneType == 1) { // Ding-Dong (Doble Chime)
                        int dur1 = 180;
                        int gap = 35;
                        int dur2 = 250;
                        durationMs = dur1 + gap + dur2;
                        numSamples = (sampleRate * durationMs) / 1000;
                        buffer = new short[numSamples];

                        int samples1 = (sampleRate * dur1) / 1000;
                        int gapSamples = (sampleRate * gap) / 1000;
                        int samples2 = (sampleRate * dur2) / 1000;
                        int fade1 = (sampleRate * 20) / 1000;
                        int fade2 = (sampleRate * 25) / 1000;

                        double amp = 32767.0 * (volPct / 100.0);
                        double freq1 = 659.25; // E5
                        double freq2 = 880.00; // A5

                        // Tone 1
                        for (int i = 0; i < samples1; i++) {
                            double angle = 2.0 * Math.PI * i * freq1 / sampleRate;
                            double s = Math.sin(angle);
                            double gain = 1.0;
                            if (i < fade1) gain = (double) i / fade1;
                            else if (i > samples1 - fade1) gain = (double) (samples1 - i) / fade1;
                            buffer[i] = (short) (s * amp * gain);
                        }
                        // Gap (silence)
                        for (int i = samples1; i < samples1 + gapSamples; i++) {
                            buffer[i] = 0;
                        }
                        // Tone 2
                        int offset = samples1 + gapSamples;
                        for (int i = 0; i < samples2 && (offset + i) < numSamples; i++) {
                            double angle = 2.0 * Math.PI * i * freq2 / sampleRate;
                            double s = Math.sin(angle);
                            double gain = 1.0;
                            if (i < fade2) gain = (double) i / fade2;
                            else if (i > samples2 - fade2) gain = (double) (samples2 - i) / fade2;
                            buffer[offset + i] = (short) (s * amp * gain);
                        }
                    } else {
                        double freq;
                        if (toneType == 2) { // Grave (550Hz)
                            freq = 550.0;
                            durationMs = 420;
                        } else if (toneType == 3) { // Agudo (1050Hz)
                            freq = 1050.0;
                            durationMs = 350;
                        } else { // Clásico (800Hz)
                            freq = 800.0;
                            durationMs = 400;
                        }

                        numSamples = (sampleRate * durationMs) / 1000;
                        buffer = new short[numSamples];
                        int fadeSamples = (sampleRate * 30) / 1000;
                        double amplitude = 32767.0 * (volPct / 100.0);

                        for (int i = 0; i < numSamples; i++) {
                            double angle = 2.0 * Math.PI * i * freq / sampleRate;
                            double sample = Math.sin(angle);
                            double gain = 1.0;
                            if (i < fadeSamples) gain = (double) i / fadeSamples;
                            else if (i > numSamples - fadeSamples) gain = (double) (numSamples - i) / fadeSamples;
                            buffer[i] = (short) (sample * amplitude * gain);
                        }
                    }

                    int minBufferSize = AudioTrack.getMinBufferSize(
                            sampleRate,
                            AudioFormat.CHANNEL_OUT_MONO,
                            AudioFormat.ENCODING_PCM_16BIT
                    );
                    int bufSize = Math.max(minBufferSize, numSamples * 2);

                    AudioAttributes audioAttributes = new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build();

                    AudioFormat audioFormat = new AudioFormat.Builder()
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .build();

                    AudioTrack track = new AudioTrack(
                            audioAttributes,
                            audioFormat,
                            bufSize,
                            AudioTrack.MODE_STATIC,
                            AudioManager.AUDIO_SESSION_ID_GENERATE
                    );

                    track.write(buffer, 0, numSamples);
                    track.play();

                    try {
                        Thread.sleep(durationMs + 60);
                    } catch (InterruptedException ignored) {}

                    track.stop();
                    track.release();
                    Log.d(TAG, "Still watching beep played successfully via AudioTrack.");
                } catch (Exception e) {
                    Log.e(TAG, "Error playing still watching beep via AudioTrack, fallback to ToneGenerator", e);
                    try {
                        ToneGenerator tg = new ToneGenerator(AudioManager.STREAM_MUSIC, 60);
                        tg.startTone(ToneGenerator.TONE_PROP_BEEP, 200);
                        handler.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                try { tg.release(); } catch (Exception ignored) {}
                            }
                        }, 350);
                    } catch (Exception ex) {
                        Log.e(TAG, "ToneGenerator fallback failed", ex);
                    }
                }
            }
        }).start();
    }

    private void updateStillWatchingPromptText() {
        if (stillWatchingOverlayView instanceof TextView) {
            TextView tv = (TextView) stillWatchingOverlayView;
            tv.setText(I18n.get(this, R.string.prompt_still_watching, stillWatchingCountdownSeconds));
        }
    }

    private void dismissStillWatchingPrompt() {
        isStillWatchingPromptActive = false;
        handler.removeCallbacks(stillWatchingCountdownRunnable);
        handler.removeCallbacks(stillWatchingBeepRunnable);
        if (stillWatchingOverlayView == null) return;
        final View v = stillWatchingOverlayView;
        stillWatchingOverlayView = null;
        handler.post(new Runnable() {
            @Override
            public void run() {
                try {
                    WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
                    if (wm != null) wm.removeView(v);
                } catch (Exception ignored) {}
            }
        });
    }

    private void onStillWatchingTimeoutExpired() {
        dismissStillWatchingPrompt();
        SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
        int action = prefs.getInt(KEY_STILL_WATCHING_ACTION, 0);
        Log.d(TAG, "Still watching timeout expired! Executing timeout action: " + action + " and deactivating feature.");

        // Automatically turn off still_watching so it does not loop while user is inactive/asleep
        prefs.edit().putBoolean(KEY_STILL_WATCHING, false).apply();
        stopStillWatchingTimer();

        if (action == 0) {
            pauseMedia();
        } else if (action == 1) {
            pauseMediaAndBlackScreen();
        } else if (action == 2) {
            performGlobalAction(GLOBAL_ACTION_BACK);
        }
    }

    private void pauseMedia() {
        try {
            if (audioManager != null) {
                audioManager.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE));
                audioManager.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,   KeyEvent.KEYCODE_MEDIA_PAUSE));
            }
        } catch (Exception e) { Log.e(TAG, "Failed to pause media", e); }
    }

    // ── Night Schedule & OLED Saver ──────────────────────────────────────────

    private void checkAndApplyNightSchedule() {
        SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
        boolean enabled = prefs.getBoolean(KEY_NIGHT_SCHEDULE, false);
        if (!enabled) return;

        int start = prefs.getInt(KEY_NIGHT_START, 22);
        int end = prefs.getInt(KEY_NIGHT_END, 7);
        int targetBlueLight = prefs.getInt(KEY_NIGHT_BLUE_LIGHT, 40);
        int targetDimmer = prefs.getInt(KEY_NIGHT_DIMMER, 50);

        java.util.Calendar cal = java.util.Calendar.getInstance();
        int hour = cal.get(java.util.Calendar.HOUR_OF_DAY);

        boolean isNightTime;
        if (start < end) {
            isNightTime = (hour >= start && hour < end);
        } else {
            isNightTime = (hour >= start || hour < end);
        }

        if (isNightTime) {
            if (!isBlueLightActive && targetBlueLight > 0) {
                setBlueLightPct(targetBlueLight);
            }
            if (!isDimmerActive && targetDimmer > 0) {
                setDimmerBrightness(targetDimmer);
            }
        }
    }

    // ── Daytime Auto-Reset (Dimmer Step 1 & Grayscale to Color) ──────────────

    private void checkAutoBrightnessSchedules() {
        try {
            SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
            if (!AutoBrightnessSchedule.isGlobalEnabled(prefs)) return;

            java.util.List<AutoBrightnessSchedule> schedules = AutoBrightnessSchedule.loadSchedules(prefs);
            if (schedules.isEmpty()) return;

            java.util.Calendar cal = java.util.Calendar.getInstance();
            boolean changed = false;
            Integer targetToApply = null;

            for (AutoBrightnessSchedule rule : schedules) {
                if (!rule.enabled) continue;
                String periodKey = rule.getActivePeriodKey(cal);
                if (periodKey != null && !periodKey.equals(rule.lastTriggeredPeriod)) {
                    rule.lastTriggeredPeriod = periodKey;
                    targetToApply = rule.resolveTargetPct(prefs);
                    changed = true;
                }
            }

            if (changed) {
                AutoBrightnessSchedule.saveSchedules(prefs, schedules);
            }
            if (targetToApply != null) {
                Log.d(TAG, "Auto-brightness schedule triggered -> setting dimmer to " + targetToApply + "%");
                setDimmerBrightness(targetToApply);
            }
        } catch (Exception e) {
            Log.e(TAG, "Error in checkAutoBrightnessSchedules", e);
        }
    }

    private void checkDaytimeDimmerReset() {
        checkAutoBrightnessSchedules();
        try {
            SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
            java.util.Calendar cal = java.util.Calendar.getInstance();
            int hour = cal.get(java.util.Calendar.HOUR_OF_DAY);

            int startH = prefs.getInt("dimmer_day_reset_start_hour", 8);
            int endH = prefs.getInt("dimmer_day_reset_end_hour", 19);

            boolean inRange;
            if (startH <= endH) {
                inRange = (hour >= startH && hour < endH);
            } else {
                inRange = (hour >= startH || hour < endH);
            }

            if (!inRange) return;

            String todayStr = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(new java.util.Date());
            // 2. Grayscale auto-reset to color
            boolean grayscaleResetEnabled = prefs.getBoolean("grayscale_day_auto_reset_enabled", true);
            if (grayscaleResetEnabled) {
                String lastGrayscaleResetDate = prefs.getString("grayscale_day_auto_reset_date", "");
                if (!todayStr.equals(lastGrayscaleResetDate)) {
                    prefs.edit().putString("grayscale_day_auto_reset_date", todayStr).apply();
                    if (ToggleUtils.isGrayscaleEnabled(getApplicationContext())) {
                        Log.d(TAG, "Daytime grayscale auto-reset triggered (" + todayStr + ") at " + hour + "h: Disabling grayscale (restoring color).");
                        ToggleUtils.setGrayscale(getApplicationContext(), false);
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error in checkDaytimeDimmerReset", e);
        }
    }

    private void updateOledSaver() {
        SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
        boolean enabled = prefs.getBoolean(KEY_OLED_SAVER, false);
        if (enabled) {
            startOledSaverTimer();
        } else {
            stopOledSaverTimer();
        }
    }

    private void startOledSaverTimer() {
        stopOledSaverTimer();
        SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
        int mins = prefs.getInt(KEY_OLED_MINUTES, 5);
        cachedOledSaverDelayMs = mins * 60 * 1000L;
        isOledSaverActive = true;
        handler.postDelayed(oledSaverRunnable, cachedOledSaverDelayMs);
        Log.d(TAG, "OLED Saver timer started for " + mins + " minutes.");
    }

    private void stopOledSaverTimer() {
        isOledSaverActive = false;
        handler.removeCallbacks(oledSaverRunnable);
        dismissOledSaverOverlay();
    }

    private void showOledSaverOverlay() {
        handler.post(new Runnable() {
            @Override
            public void run() {
                try {
                    WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
                    if (wm == null) return;
                    dismissOledSaverOverlay();

                    SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
                    int mode = prefs.getInt(KEY_OLED_MODE, 0);

                    View v = new View(ButtonMappingService.this);
                    if (mode == 1) {
                        v.setBackgroundColor(Color.BLACK);
                    } else {
                        v.setBackgroundColor(Color.argb((int)(255 * 0.95), 0, 0, 0));
                    }

                    oledSaverOverlayView = v;
                    isOledSaverPromptActive = true;

                    WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                            WindowManager.LayoutParams.MATCH_PARENT,
                            WindowManager.LayoutParams.MATCH_PARENT,
                            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                    | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                            PixelFormat.TRANSLUCENT
                    );

                    wm.addView(oledSaverOverlayView, p);
                    Log.d(TAG, "OLED Saver overlay displayed.");
                } catch (Exception e) { Log.e(TAG, "Failed to show OLED saver overlay", e); }
            }
        });
    }

    private void dismissOledSaverOverlay() {
        if (oledSaverOverlayView != null) {
            final View v = oledSaverOverlayView;
            oledSaverOverlayView = null;
            isOledSaverPromptActive = false;
            handler.post(new Runnable() {
                @Override
                public void run() {
                    try {
                        WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
                        if (wm != null) wm.removeView(v);
                    } catch (Exception ignored) {}
                }
            });
        }
    }

    private void resetOledSaverTimerOnKeyPress() {
        if (isOledSaverPromptActive) {
            dismissOledSaverOverlay();
        }
        if (isOledSaverActive) {
            handler.removeCallbacks(oledSaverRunnable);
            handler.postDelayed(oledSaverRunnable, cachedOledSaverDelayMs);
        }
    }

    // ── System info overlay ──────────────────────────────────────────────────

    private void showSystemInfoOverlay() {
        handler.post(new Runnable() {
            @Override
            public void run() {
                try {
                    WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
                    if (wm == null) return;
                    dismissSystemInfoOverlay();
                    String ip = getLocalIpAddress();
                    ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
                    ActivityManager.MemoryInfo mem = new ActivityManager.MemoryInfo();
                    if (am != null) am.getMemoryInfo(mem);
                    long freeRam = mem.availMem / (1024 * 1024);
                    long totalRam = mem.totalMem / (1024 * 1024);
                    long uptimeMs = SystemClock.elapsedRealtime();
                    long uptimeH = uptimeMs / 3600000;
                    long uptimeM = (uptimeMs % 3600000) / 60000;
                    String info = "  IP local:  " + ip + "\n"
                            + "  RAM:  " + freeRam + " MB libre / " + totalRam + " MB total\n"
                            + "  Android " + Build.VERSION.RELEASE + "  (API " + Build.VERSION.SDK_INT + ")\n"
                            + "  Encendido hace:  " + uptimeH + "h " + uptimeM + "m\n"
                            + "  Modelo:  " + Build.MODEL;
                    TextView tv = new TextView(ButtonMappingService.this);
                    tv.setText(info);
                    tv.setTextColor(Color.WHITE);
                    tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
                    tv.setTypeface(Typeface.MONOSPACE);
                    tv.setPadding(40, 32, 40, 32);
                    tv.setBackgroundColor(Color.argb(230, 15, 15, 28));
                    tv.setLineSpacing(8, 1.0f);
                    systemInfoOverlayView = tv;
                    WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                            WindowManager.LayoutParams.WRAP_CONTENT,
                            WindowManager.LayoutParams.WRAP_CONTENT,
                            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                    | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                                    | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                            PixelFormat.TRANSLUCENT
                    );
                    p.gravity = Gravity.CENTER;
                    wm.addView(systemInfoOverlayView, p);
                    handler.postDelayed(new Runnable() {
                        @Override public void run() { dismissSystemInfoOverlay(); }
                    }, 6000);
                    Log.d(TAG, "System info overlay shown");
                } catch (Exception e) { Log.e(TAG, "Error showing system info overlay", e); }
            }
        });
    }

    private void dismissSystemInfoOverlay() {
        if (systemInfoOverlayView == null) return;
        final View v = systemInfoOverlayView;
        systemInfoOverlayView = null;
        handler.post(new Runnable() {
            @Override
            public void run() {
                try {
                    WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
                    if (wm != null) wm.removeView(v);
                } catch (Exception ignored) {}
            }
        });
    }

    private String getLocalIpAddress() {
        try {
            WifiManager wm = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
            if (wm != null) {
                int ip = wm.getConnectionInfo().getIpAddress();
                if (ip != 0) {
                    return String.format(Locale.US, "%d.%d.%d.%d",
                            ip & 0xff, (ip >> 8) & 0xff, (ip >> 16) & 0xff, (ip >> 24) & 0xff);
                }
            }
        } catch (Exception ignored) {}
        return "N/D";
    }

    // ── Modo Cine ────────────────────────────────────────────────────────────

    private void toggleCineMode() {
        SharedPreferences op = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
        boolean isCineActive = op.getBoolean(KEY_CINE_MODE, false);
        SharedPreferences cp = getSharedPreferences("cine_prefs", MODE_PRIVATE);
        
        if (isCineActive) {
            // Activar overlays de Cine
            if (cp.getBoolean("cine_blue_light", true) && !isBlueLightActive) {
                int pct = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE).getInt("blue_light_pct", 50);
                showBlueLightOverlayPct(pct == 0 ? 50 : pct);
            }
            if (cp.getBoolean("cine_dimmer", false) && !isDimmerActive) showDimmerOverlay();
            int timerMins = cp.getInt("cine_timer", 0);
            if (timerMins > 0) {
                Intent i = new Intent(this, SleepTimerService.class);
                i.setAction("ACTION_START_TIMER");
                i.putExtra("minutes", timerMins);
                startService(i);
            }
            Log.d(TAG, "Cine mode activated overlays");
        } else {
            // Desactivar overlays de Cine
            if (isBlueLightActive) hideBlueLightOverlay();
            if (isDimmerActive) hideDimmerOverlay();
            Intent i = new Intent(this, SleepTimerService.class);
            i.setAction("ACTION_CANCEL_TIMER");
            startService(i);
            Log.d(TAG, "Cine mode deactivated overlays");
        }
    }

    // ── Reboot / Audio / Mirror ───────────────────────────────────────────────

    private void rebootDevice() {
        try {
            Intent intent = new Intent();
            intent.setClassName("com.android.tv.settings", "com.android.tv.settings.system.RestartActivity");
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
            Log.d(TAG, "Reboot via RestartActivity");
        } catch (Exception e) {
            Log.w(TAG, "RestartActivity not found, trying power dialog", e);
            performGlobalAction(GLOBAL_ACTION_POWER_DIALOG);
        }
    }

    private void openSystemSettings() {
        try {
            Intent intent = new Intent();
            intent.setClassName("com.android.tv.settings", "com.android.tv.settings.MainSettings");
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
            Log.d(TAG, "Successfully opened System Settings (MainSettings)");
        } catch (Exception e) {
            try {
                Intent intent = new Intent(Settings.ACTION_SETTINGS);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(intent);
            } catch (Exception ignored) {}
        }
    }

    private void openDeveloperOptions() {
        try {
            Intent intent = new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
            Log.d(TAG, "Successfully opened Developer Options via standard Action");
        } catch (Exception e) {
            try {
                Intent intent = new Intent();
                intent.setClassName("com.android.tv.settings", "com.android.tv.settings.system.development.DevelopmentActivity");
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(intent);
                Log.d(TAG, "Successfully opened Developer Options via DevelopmentActivity class");
            } catch (Exception e2) {
                Log.e(TAG, "Failed to open Developer Options", e2);
            }
        }
    }

    private boolean isMuteKeyCode(int keyCode) {
        return keyCode == KeyEvent.KEYCODE_VOLUME_MUTE || keyCode == 140 || keyCode == KeyEvent.KEYCODE_MUTE;
    }

    private boolean isYouTubeKeyCode(int keyCode) {
        return keyCode == KeyEvent.KEYCODE_BUTTON_3 || keyCode == 190 || keyCode == KeyEvent.KEYCODE_BUTTON_2 || keyCode == 189;
    }

    private static final int COMBO_DOUBLE_CLICK_TIMEOUT_MS = 450;
    private static final long STUCK_KEY_TIMEOUT_MS = 4000L;
    private long inputDownUptimeMs = 0;

    private int getDefaultComboAction(String comboKey) {
        if ("combo_mute_ok".equals(comboKey)) return 23;
        if ("combo_mute_right".equals(comboKey)) return 24;
        if ("combo_mute_left".equals(comboKey)) return 25;
        return 0;
    }

    private boolean isComboKeyMatch(String comboKey, int keyCode) {
        if ("combo_mute_ok".equals(comboKey) || "combo_input_ok".equals(comboKey)) {
            return keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_BUTTON_A;
        }
        if ("combo_mute_right".equals(comboKey)) {
            return keyCode == KeyEvent.KEYCODE_DPAD_RIGHT;
        }
        if ("combo_mute_left".equals(comboKey)) {
            return keyCode == KeyEvent.KEYCODE_DPAD_LEFT;
        }
        if ("combo_mute_up".equals(comboKey)) {
            return keyCode == KeyEvent.KEYCODE_DPAD_UP;
        }
        if ("combo_mute_down".equals(comboKey)) {
            return keyCode == KeyEvent.KEYCODE_DPAD_DOWN;
        }
        if ("combo_youtube190_mute".equals(comboKey)) {
            return isMuteKeyCode(keyCode) || isYouTubeKeyCode(keyCode);
        }
        return false;
    }

    private final Runnable comboTimeoutRunnable = new Runnable() {
        @Override
        public void run() {
            if (pendingComboKey != null) {
                String key = pendingComboKey;
                pendingComboKey = null;
                pendingComboClickCount = 0;
                SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
                int action1 = prefs.getInt(key + "_action", getDefaultComboAction(key));
                if (action1 > 0) {
                    Log.d(TAG, "Combo 1-click timeout executed: " + key + " (action: " + action1 + ")");
                    executeAction(action1);
                }
            }
        }
    };

    private boolean handleComboKeyEvent(String comboKey, KeyEvent event, Runnable markBaseConsumed) {
        SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
        int action1 = prefs.getInt(comboKey + "_action", getDefaultComboAction(comboKey));
        int action2 = prefs.getInt(comboKey + "_2_action", 0);

        if (action1 <= 0 && action2 <= 0) {
            return false;
        }

        int action = event.getAction();
        int repeat = event.getRepeatCount();

        // 1. Fast-Path: Zero-Delay when double-click (action2) is disabled
        if (action2 <= 0) {
            if (action == KeyEvent.ACTION_DOWN) {
                activeComboSecondaryKeyCode = event.getKeyCode();
                if (markBaseConsumed != null) markBaseConsumed.run();
                if (pendingComboKey != null && !pendingComboKey.equals(comboKey)) {
                    handler.removeCallbacks(comboTimeoutRunnable);
                    comboTimeoutRunnable.run();
                }
                if (repeat == 0) {
                    Log.d(TAG, "Combo Zero-Delay 1-click executed: " + comboKey + " (action: " + action1 + ")");
                    executeAction(action1);
                }
            } else if (action == KeyEvent.ACTION_UP) {
                if (event.getKeyCode() == activeComboSecondaryKeyCode) {
                    activeComboSecondaryKeyCode = -1;
                }
            }
            return true;
        }

        // 2. Multi-Click Path: Distinguish between single and double click
        if (action == KeyEvent.ACTION_DOWN) {
            activeComboSecondaryKeyCode = event.getKeyCode();
            if (markBaseConsumed != null) markBaseConsumed.run();
            if (pendingComboKey != null && !pendingComboKey.equals(comboKey)) {
                handler.removeCallbacks(comboTimeoutRunnable);
                comboTimeoutRunnable.run();
            }

            if (repeat == 0) {
                if (comboKey.equals(pendingComboKey) && pendingComboClickCount == 1) {
                    // Double-click detected!
                    handler.removeCallbacks(comboTimeoutRunnable);
                    pendingComboClickCount = 2; // Mark double-click triggered so UP cleans up
                    Log.d(TAG, "Combo 2-click executed: " + comboKey + " (action: " + action2 + ")");
                    executeAction(action2);
                    return true;
                }
            }
            return true;
        } else if (action == KeyEvent.ACTION_UP) {
            if (event.getKeyCode() == activeComboSecondaryKeyCode) {
                activeComboSecondaryKeyCode = -1;
            }
            if (pendingComboClickCount == 2) {
                // Release of the 2nd click: clean up completely
                pendingComboKey = null;
                pendingComboClickCount = 0;
                return true;
            }
            if (pendingComboClickCount == 0 || !comboKey.equals(pendingComboKey)) {
                // First click released: start window for potential 2nd click
                pendingComboKey = comboKey;
                pendingComboClickCount = 1;
                handler.removeCallbacks(comboTimeoutRunnable);
                handler.postDelayed(comboTimeoutRunnable, COMBO_DOUBLE_CLICK_TIMEOUT_MS);
            }
            return true;
        }

        return true;
    }

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        boolean result = handleKeyEventInternal(event);
        if (event != null && event.getAction() == KeyEvent.ACTION_UP) {
            int keyCode = event.getKeyCode();
            if (isMuteKeyCode(keyCode) && muteState.isPressed) {
                muteState.cancel();
            } else if ((keyCode == KeyEvent.KEYCODE_BUTTON_3 || keyCode == 190) && youtube190State.isPressed) {
                youtube190State.cancel();
            } else if ((keyCode == KeyEvent.KEYCODE_BUTTON_2 || keyCode == 189) && youtube189State.isPressed) {
                youtube189State.cancel();
            } else if ((keyCode == KeyEvent.KEYCODE_TV_INPUT || keyCode == 178) && isInputPressed) {
                handler.removeCallbacks(inputLongPressRunnable);
                isInputPressed = false;
                isInputLongPressTriggered = false;
                isInputComboConsumed = false;
                inputDownUptimeMs = 0;
            }
        }
        return result;
    }

    private boolean handleKeyEventInternal(KeyEvent event) {
        int keyCode = event.getKeyCode();
        int action = event.getAction();
        if (isDismissingVoiceDictationKey && keyCode == KeyEvent.KEYCODE_BACK) {
            if (action == KeyEvent.ACTION_UP) {
                isDismissingVoiceDictationKey = false;
            }
            return true;
        }
        if (voiceDictationOverlay != null && voiceDictationOverlay.isShowing()) {
            if (keyCode == KeyEvent.KEYCODE_BACK) {
                if (action == KeyEvent.ACTION_DOWN) {
                    voiceDictationOverlay.dismiss();
                    voiceDictationOverlay = null;
                    isDismissingVoiceDictationKey = true;
                }
                return true;
            }
            if (voiceDictationOverlay.onKeyEvent(event)) {
                return true;
            }
            if (voiceDictationOverlay.isFocusableMode()) {
                return false;
            }
        }
        long now = SystemClock.uptimeMillis();

        // Safety auto-reset if any button's ACTION_UP was dropped by Bluetooth/OS
        if (muteState.isPressed && muteState.lastDownUptimeMs > 0 && (now - muteState.lastDownUptimeMs > STUCK_KEY_TIMEOUT_MS)) {
            Log.w("OmniKey", "Auto-resetting stuck muteState after " + (now - muteState.lastDownUptimeMs) + "ms without UP");
            muteState.cancel();
        }
        if (youtube190State.isPressed && youtube190State.lastDownUptimeMs > 0 && (now - youtube190State.lastDownUptimeMs > STUCK_KEY_TIMEOUT_MS)) {
            youtube190State.cancel();
        }
        if (youtube189State.isPressed && youtube189State.lastDownUptimeMs > 0 && (now - youtube189State.lastDownUptimeMs > STUCK_KEY_TIMEOUT_MS)) {
            youtube189State.cancel();
        }
        if (isInputPressed && inputDownUptimeMs > 0 && (now - inputDownUptimeMs > STUCK_KEY_TIMEOUT_MS)) {
            isInputPressed = false;
            isInputLongPressTriggered = false;
            isInputComboConsumed = false;
            inputDownUptimeMs = 0;
            handler.removeCallbacks(inputLongPressRunnable);
        }

        if (isMuteKeyCode(keyCode)) {
            if (action == KeyEvent.ACTION_DOWN) lastMuteDownTime = now;
            else if (action == KeyEvent.ACTION_UP) lastMuteUpTime = now;
        } else if (isYouTubeKeyCode(keyCode)) {
            if (action == KeyEvent.ACTION_DOWN) lastYouTubeDownTime = now;
            else if (action == KeyEvent.ACTION_UP) lastYouTubeUpTime = now;
        }

        boolean isNavKey = (keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN
                || keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT);

        if (isNavKey && !isBrightnessSliderActive && !isFrameStepHudActive && !isTranslationOverlayActive
                && !isStillWatchingPromptActive && !isDismissingStillWatchingKey && !isOledSaverPromptActive
                && !isScheduledSleepPromptActive && !isBlackScreenActive && !isDismissingBlackScreenKey
                && !isMindfulDelayActive && !isAutoSpeedBarClickActive
                && pendingComboKey == null && activeComboSecondaryKeyCode == -1
                && !muteState.isPressed && (now - lastMuteDownTime >= 500) && (now - lastMuteUpTime >= 150)
                && !QuickMenuOverlay.getInstance().isShowing() && !isDismissingQuickMenuKey
                && !com.nitsutech.omnitv.ai.AiSummaryOverlay.getInstance().isShowing() && !isDismissingAiSummaryKey
                && !com.nitsutech.omnitv.ai.AiSummaryOverlay.getInstance().isLensOverlayShowing()
                && !com.nitsutech.omnitv.translator.TextTranslatorOverlay.getInstance(this).isShowing() && !isDismissingTextTranslatorKey
                && (voiceDictationOverlay == null || !voiceDictationOverlay.isShowing()) && !isDismissingVoiceDictationKey) {
            if (action == KeyEvent.ACTION_DOWN && (isStillWatchingActive || isOledSaverActive) && (now - lastInactivityTimerResetTime > 3000)) {
                lastInactivityTimerResetTime = now;
                if (isStillWatchingActive) resetStillWatchingTimerOnKeyPress();
                if (isOledSaverActive) resetOledSaverTimerOnKeyPress();
            }
            // Fast-path early return: Pass pure D-Pad navigation directly to the OS with 0 latency!
            return super.onKeyEvent(event);
        }

        if (isMuteKeyCode(keyCode) || isYouTubeKeyCode(keyCode) || keyCode == KeyEvent.KEYCODE_TV_INPUT || keyCode == 178) {
            Log.d("OmniKey", "onKeyEvent: code=" + keyCode + ", action=" + (action == KeyEvent.ACTION_DOWN ? "DOWN" : "UP")
                    + ", repeat=" + event.getRepeatCount() + ", mutePressed=" + muteState.isPressed + ", ytPressed=" + (youtube190State.isPressed || youtube189State.isPressed));
        }

        // 0. Automated Speed Bar Click pass-through (do not intercept navigation while auto-speed toggling)
        if (isAutoSpeedBarClickActive) {
            if (isWaitingForFrameStepDownRelease && keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                if (action == KeyEvent.ACTION_UP) {
                    isWaitingForFrameStepDownRelease = false;
                }
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN || keyCode == KeyEvent.KEYCODE_BACK) {
                return false;
            }
        }

        // 0. Quick Brightness Slider Key Interception
        if (isBrightnessSliderActive && !QuickMenuOverlay.getInstance().isShowing()) {
            if (handleBrightnessSliderKeyEvent(event)) {
                return true;
            }
        }

        // 0. Frame Step HUD Key Interception:
        if (isFrameStepHudActive) {
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                if (action == KeyEvent.ACTION_DOWN) {
                    handleRapidFrameStep(-1);
                }
                return true;
            } else if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                if (action == KeyEvent.ACTION_DOWN) {
                    handleRapidFrameStep(1);
                }
                return true;
            } else if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_BUTTON_A
                    || keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || keyCode == KeyEvent.KEYCODE_MEDIA_PLAY || keyCode == KeyEvent.KEYCODE_MEDIA_PAUSE) {
                if (action == KeyEvent.ACTION_DOWN) {
                    sendMediaPlayPause();
                    updateFrameStepHudFeedback("⏯️ Play / Pause");
                }
                return true;
            } else if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                if (action == KeyEvent.ACTION_DOWN) {
                    cycleFrameStepMode();
                }
                return true;
            } else if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                if (action == KeyEvent.ACTION_DOWN) {
                    if (event.getRepeatCount() == 0) {
                        if (frameStepDownClickCount == 0) {
                            frameStepDownClickCount = 1;
                            handler.removeCallbacks(frameStepDownTimeoutRunnable);
                            handler.postDelayed(frameStepDownTimeoutRunnable, 600);
                        } else if (frameStepDownClickCount == 1) {
                            handler.removeCallbacks(frameStepDownTimeoutRunnable);
                            frameStepDownClickCount = 0;
                            isWaitingForFrameStepDownRelease = true;
                            Log.d(TAG, "Frame Step HUD DPAD_DOWN double-click detected: triggering togglePlaybackSpeed");
                            updateFrameStepHudFeedback("⚡ " + I18n.get(this, R.string.osd_toggle_speed));
                            handler.removeCallbacks(triggerSpeedToggleFromHudRunnable);
                            handler.postDelayed(triggerSpeedToggleFromHudRunnable, 80);
                        }
                    }
                } else if (action == KeyEvent.ACTION_UP) {
                    if (isWaitingForFrameStepDownRelease) {
                        isWaitingForFrameStepDownRelease = false;
                        handler.removeCallbacks(triggerSpeedToggleFromHudRunnable);
                        togglePlaybackSpeed();
                    }
                }
                return true;
            } else if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE) {
                if (action == KeyEvent.ACTION_DOWN) {
                    dismissFrameStepHud();
                }
                return true;
            }
        }

        // 0. Translation Overlay key interception:
        if (isTranslationOverlayActive) {
            if (keyCode == KeyEvent.KEYCODE_BACK) {
                if (action == KeyEvent.ACTION_DOWN) {
                    dismissTranslationOverlay();
                }
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                    || keyCode == KeyEvent.KEYCODE_ENTER
                    || keyCode == KeyEvent.KEYCODE_MEDIA_PLAY
                    || keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                    || keyCode == KeyEvent.KEYCODE_BUTTON_A) {
                if (action == KeyEvent.ACTION_DOWN) {
                    dismissTranslationOverlay();
                    SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
                    if (prefs.getBoolean("translate_auto_resume", true)) {
                        sendMediaPlay();
                    }
                }
                return true;
            }
            if (action == KeyEvent.ACTION_DOWN) {
                dismissTranslationOverlay();
            }
            return true;
        }

        // 0. Zero-Delay Button Combos Detection (Single & Double Click Support)
        boolean combosEnabled = isCombosEnabled();

        if (combosEnabled) {
            // Check if there is a pending multi-click combo awaiting its 2nd click!
            if (pendingComboKey != null) {
                if (isComboKeyMatch(pendingComboKey, keyCode)) {
                    if (handleComboKeyEvent(pendingComboKey, event, new Runnable() {
                        @Override public void run() {
                            muteState.markComboConsumed();
                            youtube189State.markComboConsumed();
                            youtube190State.markComboConsumed();
                            isInputComboConsumed = true;
                            handler.removeCallbacks(inputLongPressRunnable);
                        }
                    })) return true;
                } else if (action == KeyEvent.ACTION_DOWN) {
                    // Another key was pressed while waiting for 2nd click: flush 1st click action immediately
                    handler.removeCallbacks(comboTimeoutRunnable);
                    comboTimeoutRunnable.run();
                }
            }

            boolean isAnyOverlayActive = QuickMenuOverlay.getInstance().isShowing()
                    || com.nitsutech.omnitv.translator.TextTranslatorOverlay.getInstance(this).isShowing()
                    || com.nitsutech.omnitv.ai.AiSummaryOverlay.getInstance().isShowing()
                    || (voiceDictationOverlay != null && voiceDictationOverlay.isShowing());
            boolean isMuteLongPressedRecently = (now - muteState.lastLongPressTime < 1000) || (now - muteState.lastLongPressUpTime < 600);

            boolean muteActive = !isMuteLongPressedRecently && ((muteState.isPressed && !muteState.isLongPressTriggered)
                    || ((now - lastMuteDownTime < 500 || now - lastMuteUpTime < 150) && !muteState.isComboConsumed && !muteState.isLongPressTriggered && !muteState.isInOverClickState));
            boolean ytActive = youtube190State.isPressed || youtube189State.isPressed || ((now - lastYouTubeDownTime < 500 || now - lastYouTubeUpTime < 150) && !youtube190State.isComboConsumed && !youtube189State.isComboConsumed);

            // Combo: MUTE + (OK / Right / Left / Up / Down)
            if (muteActive) {
                if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_BUTTON_A) {
                    if (handleComboKeyEvent("combo_mute_ok", event, new Runnable() {
                        @Override public void run() { muteState.markComboConsumed(); }
                    })) return true;
                } else if (!isAnyOverlayActive && keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    if (handleComboKeyEvent("combo_mute_right", event, new Runnable() {
                        @Override public void run() { muteState.markComboConsumed(); }
                    })) return true;
                } else if (!isAnyOverlayActive && keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                    if (handleComboKeyEvent("combo_mute_left", event, new Runnable() {
                        @Override public void run() { muteState.markComboConsumed(); }
                    })) return true;
                } else if (!isAnyOverlayActive && keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                    if (handleComboKeyEvent("combo_mute_up", event, new Runnable() {
                        @Override public void run() { muteState.markComboConsumed(); }
                    })) return true;
                } else if (!isAnyOverlayActive && keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                    if (handleComboKeyEvent("combo_mute_down", event, new Runnable() {
                        @Override public void run() { muteState.markComboConsumed(); }
                    })) return true;
                }
            }

            // Combo: YOUTUBE + MUTE (Either YouTube held/recent and Mute pressed, OR Mute held/recent and YouTube pressed)
            if ((ytActive && isMuteKeyCode(keyCode)) || (muteActive && isYouTubeKeyCode(keyCode))) {
                if (handleComboKeyEvent("combo_youtube190_mute", event, new Runnable() {
                    @Override public void run() {
                        Log.d("OmniKey", "Triggered combo_youtube190_mute! Dismissing any accidental long-press overlays and resetting states.");
                        muteState.markComboConsumed();
                        youtube189State.markComboConsumed();
                        youtube190State.markComboConsumed();
                        if (isBlackScreenActive) {
                            dismissBlackScreen();
                        }
                        if (QuickMenuOverlay.getInstance().isShowing()) {
                            QuickMenuOverlay.getInstance().dismiss();
                        }
                    }
                })) return true;
            }

            // Combo: TV INPUT + OK (TV Input held, OK pressed)
            if (isInputPressed) {
                if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_BUTTON_A) {
                    if (handleComboKeyEvent("combo_input_ok", event, new Runnable() {
                        @Override public void run() {
                            isInputComboConsumed = true;
                            handler.removeCallbacks(inputLongPressRunnable);
                        }
                    })) return true;
                }
            }
        }

        // Shield against orphan repeats and stuck keys from combos (after combo processing)
        if (activeComboSecondaryKeyCode != -1 && keyCode == activeComboSecondaryKeyCode) {
            if (action == KeyEvent.ACTION_UP) {
                activeComboSecondaryKeyCode = -1;
            }
            return true;
        }

        // 0. Mindful Delay key interception: Back/Home cancels and goes to Home; all other keys are blocked
        if (isMindfulDelayActive) {
            if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_HOME) {
                if (action == KeyEvent.ACTION_DOWN) {
                    cancelMindfulDelayAndGoHome();
                }
                return true;
            }
            return true;
        }

        // Reset still watching & OLED saver inactivity timers (throttled to avoid handler queue overhead on rapid navigation)
        if (action == KeyEvent.ACTION_DOWN) {
            if (isOledSaverPromptActive) {
                resetOledSaverTimerOnKeyPress();
            } else if ((isStillWatchingActive || isOledSaverActive) && (now - lastInactivityTimerResetTime > 3000)) {
                lastInactivityTimerResetTime = now;
                if (isStillWatchingActive && !isStillWatchingPromptActive) {
                    resetStillWatchingTimerOnKeyPress();
                }
                if (isOledSaverActive && !isOledSaverPromptActive) {
                    resetOledSaverTimerOnKeyPress();
                }
            }
        }

        // 0. Intercept prompt response keys for ¿Sigues viendo?
        if (isStillWatchingPromptActive || isDismissingStillWatchingKey) {
            if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                    || keyCode == KeyEvent.KEYCODE_ENTER
                    || keyCode == KeyEvent.KEYCODE_BACK
                    || keyCode == KeyEvent.KEYCODE_BUTTON_A) {
                if (action == KeyEvent.ACTION_DOWN) {
                    if (isStillWatchingPromptActive) {
                        isDismissingStillWatchingKey = true;
                        stillWatchingDismissKeyCode = keyCode;
                        dismissStillWatchingPrompt();
                        startStillWatchingTimer();
                    }
                } else if (action == KeyEvent.ACTION_UP) {
                    if (isDismissingStillWatchingKey && (keyCode == stillWatchingDismissKeyCode || stillWatchingDismissKeyCode == 0)) {
                        isDismissingStillWatchingKey = false;
                        stillWatchingDismissKeyCode = 0;
                    }
                }
                return true;
            }
        }

        // 0. Intercept keypresses while Scheduled Sleep Prompt is active (cancels auto power off ONLY on Back or OK/Enter)
        if (isScheduledSleepPromptActive) {
            if (keyCode == KeyEvent.KEYCODE_BACK
                    || keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                    || keyCode == KeyEvent.KEYCODE_ENTER
                    || keyCode == KeyEvent.KEYCODE_BUTTON_A) {
                if (action == KeyEvent.ACTION_DOWN) {
                    Log.d(TAG, "Key pressed (" + keyCode + ") while Scheduled Sleep prompt active. Cancelling power off!");
                    dismissScheduledSleepPrompt();
                    showOsdMessage(I18n.get(ButtonMappingService.this, R.string.toast_scheduled_sleep_cancelled));
                }
                return true; // Consume key press cleanly
            }
        }

        // 1. If black screen is active or dismissing black screen key
        if (isBlackScreenActive || isDismissingBlackScreenKey) {
            if (action == KeyEvent.ACTION_DOWN) {
                if (isBlackScreenActive) {
                    isDismissingBlackScreenKey = true;
                    blackScreenDismissKeyCode = keyCode;
                    dismissBlackScreen();

                    // Reset all button state machines so next press starts completely fresh
                    resetButtonStateMachines();

                    // If user pressed YouTube, Home (Casita), or TV Input while screen was black,
                    // do NOT consume the key press so the app/home launches naturally!
                    if (keyCode == KeyEvent.KEYCODE_HOME
                            || keyCode == KeyEvent.KEYCODE_BUTTON_3 || keyCode == 190
                            || keyCode == KeyEvent.KEYCODE_BUTTON_2 || keyCode == 189
                            || keyCode == KeyEvent.KEYCODE_TV_INPUT || keyCode == 178) {
                        return false; // Pass key to system to open app/home
                    }
                }
            } else if (action == KeyEvent.ACTION_UP) {
                if (isDismissingBlackScreenKey && (keyCode == blackScreenDismissKeyCode || blackScreenDismissKeyCode == 0)) {
                    isDismissingBlackScreenKey = false;
                    blackScreenDismissKeyCode = 0;
                    resetButtonStateMachines();
                }
            }
            return true; // Consume wake-up keypresses (DOWN & UP) so screen wakes up cleanly
        }

        // 2. Intercept Netflix button (KEYCODE_BUTTON_3 / 190) - Physically YouTube on user's remote
        if (keyCode == KeyEvent.KEYCODE_BUTTON_3 || keyCode == 190) {
            if (action == KeyEvent.ACTION_DOWN) {
                if (event.getRepeatCount() == 0) youtube190State.onDown();
                return true;
            } else if (action == KeyEvent.ACTION_UP) {
                youtube190State.onUp();
                return true;
            }
        }

        // 3. Intercept YouTube button (KEYCODE_BUTTON_2 / 189)
        if (keyCode == KeyEvent.KEYCODE_BUTTON_2 || keyCode == 189) {
            if (action == KeyEvent.ACTION_DOWN) {
                if (event.getRepeatCount() == 0) youtube189State.onDown();
                return true;
            } else if (action == KeyEvent.ACTION_UP) {
                youtube189State.onUp();
                return true;
            }
        }

        // 4. Mute keys: VOLUME_MUTE (164), MUTE (140), KEYCODE_MUTE (91)
        if (isMuteKeyCode(keyCode)) {
            if (action == KeyEvent.ACTION_DOWN) {
                if (event.getRepeatCount() == 0) muteState.onDown();
                return true;
            } else if (action == KeyEvent.ACTION_UP) {
                muteState.onUp();
                return true;
            }
        }

        // 5. Intercept TV Input button (KEYCODE_TV_INPUT / 178)
        if (keyCode == KeyEvent.KEYCODE_TV_INPUT || keyCode == 178) {
            if (action == KeyEvent.ACTION_DOWN) {
                if (!isInputPressed && event.getRepeatCount() == 0) {
                    isInputPressed = true;
                    isInputLongPressTriggered = false;
                    isInputComboConsumed = false;
                    inputDownUptimeMs = now;
                    Log.d(TAG, "Input button DOWN, starting timer...");
                    handler.postDelayed(inputLongPressRunnable, BLACK_SCREEN_LONG_PRESS_MS);
                }
                return true;
            } else if (action == KeyEvent.ACTION_UP) {
                Log.d(TAG, "Input button UP. Long press triggered? " + isInputLongPressTriggered);
                handler.removeCallbacks(inputLongPressRunnable);
                inputDownUptimeMs = 0;

                if (isInputComboConsumed) {
                    Log.d(TAG, "Input button UP after combo consumed. Suppressed passthrough.");
                    isInputComboConsumed = false;
                    isInputPressed = false;
                    isInputLongPressTriggered = false;
                    return true;
                }

                if (!isInputLongPressTriggered && isInputPressed) {
                    Log.d(TAG, "Short press detected, letting Input event pass through");
                    isInputPressed = false;
                    isInputLongPressTriggered = false;
                    return false;
                }

                isInputPressed = false;
                isInputLongPressTriggered = false;
                return true;
            }
        }

        // 6. Intercept keys if QuickMenuOverlay is active (or dismissing via BACK)
        if (QuickMenuOverlay.getInstance().isShowing() || isDismissingQuickMenuKey) {
            if (isDismissingQuickMenuKey && keyCode == KeyEvent.KEYCODE_BACK) {
                if (action == KeyEvent.ACTION_UP) {
                    isDismissingQuickMenuKey = false;
                }
                return true;
            }
            boolean wasShowing = QuickMenuOverlay.getInstance().isShowing();
            // While typing an API key, let keys reach the text field / soft
            // keyboard. BACK still closes the key dialog (hiding the keyboard).
            if (keyCode != KeyEvent.KEYCODE_BACK
                    && QuickMenuOverlay.getInstance().shouldPassThroughKeys()) {
                return false;
            }
            QuickMenuOverlay.getInstance().onKeyEvent(event);
            if (wasShowing && !QuickMenuOverlay.getInstance().isShowing() && keyCode == KeyEvent.KEYCODE_BACK) {
                isDismissingQuickMenuKey = true;
            }
            return true;
        }

        // 7. Intercept keys if AiSummaryOverlay is active (or dismissing via BACK)
        if (com.nitsutech.omnitv.ai.AiSummaryOverlay.getInstance().isShowing() || isDismissingAiSummaryKey) {
            if (isDismissingAiSummaryKey && keyCode == KeyEvent.KEYCODE_BACK) {
                if (action == KeyEvent.ACTION_UP) {
                    isDismissingAiSummaryKey = false;
                }
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_BACK) {
                if (action == KeyEvent.ACTION_DOWN) {
                    isDismissingAiSummaryKey = true;
                    com.nitsutech.omnitv.ai.AiSummaryOverlay.getInstance().handleBackPress(this);
                }
                return true;
            }
            boolean handled = com.nitsutech.omnitv.ai.AiSummaryOverlay.getInstance().onKeyEvent(event);
            if (handled) return true;
        } else if (com.nitsutech.omnitv.ai.AiSummaryOverlay.getInstance().isLensOverlayShowing()) {
            if (keyCode == KeyEvent.KEYCODE_BACK) {
                if (action == KeyEvent.ACTION_DOWN) {
                    com.nitsutech.omnitv.ai.AiSummaryOverlay.getInstance().hideLensOverlay();
                    com.nitsutech.omnitv.ai.AiSummaryOverlay.getInstance().show(this);
                }
                return true;
            }
            boolean handled = com.nitsutech.omnitv.ai.AiSummaryOverlay.getInstance().handleLensOverlayKeyEvent(event);
            if (handled) return true;
        }

        // 8. Intercept keys if TextTranslatorOverlay is active (or dismissing via BACK)
        if (com.nitsutech.omnitv.translator.TextTranslatorOverlay.getInstance(this).isShowing() || isDismissingTextTranslatorKey) {
            if (isDismissingTextTranslatorKey && keyCode == KeyEvent.KEYCODE_BACK) {
                if (action == KeyEvent.ACTION_UP) {
                    isDismissingTextTranslatorKey = false;
                }
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_BACK) {
                if (action == KeyEvent.ACTION_DOWN) {
                    boolean wasShowing = com.nitsutech.omnitv.translator.TextTranslatorOverlay.getInstance(this).isShowing();
                    com.nitsutech.omnitv.translator.TextTranslatorOverlay.getInstance(this).onKeyEvent(event);
                    if (wasShowing && !com.nitsutech.omnitv.translator.TextTranslatorOverlay.getInstance(this).isShowing()) {
                        isDismissingTextTranslatorKey = true;
                    }
                }
                return true;
            }
            com.nitsutech.omnitv.translator.TextTranslatorOverlay.getInstance(this).onKeyEvent(event);
            return true;
        }

        return super.onKeyEvent(event);
    }

    public static class TranslatedBlock {
        public Rect box;
        public String originalText;
        public String translatedText;
        public String sourceLanguageCode;

        public TranslatedBlock(Rect box, String originalText) {
            this(box, originalText, null);
        }

        public TranslatedBlock(Rect box, String originalText, String sourceLanguageCode) {
            this.box = new Rect(box);
            this.originalText = originalText;
            this.translatedText = originalText;
            this.sourceLanguageCode = sourceLanguageCode;
        }
    }

    private void sendMediaPlay() {
        try {
            if (audioManager != null) {
                audioManager.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY));
                audioManager.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,   KeyEvent.KEYCODE_MEDIA_PLAY));
                Log.d(TAG, "Sent KEYCODE_MEDIA_PLAY to system");
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to send media play", e);
        }
    }

    private static int detectedVideoFps = 30;

    public static void setDetectedVideoFps(int fps) {
        if (fps > 0) {
            detectedVideoFps = fps;
            Log.d(TAG, "detectedVideoFps set to: " + fps);
            if (instance != null) {
                instance.updateFrameStepHud();
            }
        }
    }

    public void updateFrameStepHud() {
        if (frameStepHudView != null) {
            handler.post(new Runnable() {
                @Override
                public void run() {
                    try {
                        TextView statusTv = frameStepHudView.findViewById(1001);
                        if (statusTv != null) {
                            statusTv.setText(getFrameStepBadgeTitle());
                            statusTv.setTextColor(0xFF81D4FA);
                        }
                    } catch (Exception ignored) {}
                }
            });
        }
    }

    private int detectFpsFromTitle(String title) {
        if (title == null) return 0;
        String lower = title.toLowerCase();
        if (lower.contains("60fps") || lower.contains("60 fps") || lower.contains("1080p60") || lower.contains("4k60") || lower.contains("720p60") || lower.contains("60 cuadros")) {
            return 60;
        }
        if (lower.contains("50fps") || lower.contains("50 fps") || lower.contains("1080p50") || lower.contains("720p50")) {
            return 50;
        }
        if (lower.contains("24fps") || lower.contains("24 fps") || lower.contains("23.976") || lower.contains("24p")) {
            return 24;
        }
        if (lower.contains("25fps") || lower.contains("25 fps") || lower.contains("25p")) {
            return 25;
        }
        return 0;
    }

    public double getFrameDurationMs() {
        SharedPreferences op = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
        int mode = op.getInt("frame_step_mode", 0); // 0: Auto, 1: 24fps, 2: 30fps, 3: 60fps, 4: 100ms, 5: 250ms, 6: 500ms, 7: 1s, 8: 2s, 9: 5s
        switch (mode) {
            case 1: return 1000.0 / 23.976; // 24 fps (41.708ms)
            case 2: return 1000.0 / 29.97;  // 30 fps (33.367ms)
            case 3: return 1000.0 / 59.94;  // 60 fps (16.683ms)
            case 4: return 100.0;           // 100 ms
            case 5: return 250.0;           // 250 ms
            case 6: return 500.0;           // 500 ms
            case 7: return 1000.0;          // 1.0 s
            case 8: return 2000.0;          // 2.0 s
            case 9: return 5000.0;          // 5.0 s
            default: { // Auto detection
                if (detectedVideoFps >= 55) return 1000.0 / 59.94; // 60 fps
                if (detectedVideoFps >= 45) return 1000.0 / 50.0;  // 50 fps
                if (detectedVideoFps <= 26 && detectedVideoFps >= 22) return 1000.0 / 23.976; // 24 fps
                if (detectedVideoFps == 24) return 1000.0 / 23.976;
                return 1000.0 / 29.97; // Standard 30 fps
            }
        }
    }

    private long getCalculatedFrameStepMs() {
        return Math.round(getFrameDurationMs());
    }

    private void cycleFrameStepMode() {
        handler.removeCallbacks(mExecuteBatchedFrameStepRunnable);
        mRapidFrameStepAccumulator = 0;
        mBaseFrameStepPositionMs = -1;
        SharedPreferences op = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
        int mode = op.getInt("frame_step_mode", 0);
        int nextMode = (mode + 1) % 10;
        op.edit().putInt("frame_step_mode", nextMode).apply();
        MediaNotificationListener.resetFrameStepState();
        String label = getFrameStepModeLabel(nextMode);
        updateFrameStepHudFeedback("Step: " + label);
        Log.d(TAG, "Frame step mode switched to: " + label);
    }

    private String getFrameStepModeLabel(int mode) {
        switch (mode) {
            case 1: return "24 FPS (42ms)";
            case 2: return "30 FPS (33ms)";
            case 3: return "60 FPS (16ms)";
            case 4: return "100 ms";
            case 5: return "250 ms";
            case 6: return "500 ms";
            case 7: return "1.0 s";
            case 8: return "2.0 s";
            case 9: return "5.0 s";
            default: {
                int fps = (detectedVideoFps > 0) ? detectedVideoFps : 30;
                long ms = getCalculatedFrameStepMs();
                return "Auto (" + fps + "fps / " + ms + "ms)";
            }
        }
    }

    private String getFrameStepBadgeTitle() {
        SharedPreferences op = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
        int mode = op.getInt("frame_step_mode", 0);
        String label = getFrameStepModeLabel(mode);
        return "🎞️ " + label;
    }

    private int mRapidFrameStepAccumulator = 0;
    private long mLastRapidFrameStepTime = 0;

    private final Runnable mExecuteBatchedFrameStepRunnable = new Runnable() {
        @Override
        public void run() {
            executeBatchedFrameStep();
        }
    };

    private void handleRapidFrameStep(int direction) {
        long now = SystemClock.elapsedRealtime();
        if (mLastRapidFrameStepTime > 0 && (now - mLastRapidFrameStepTime) > 350) {
            mRapidFrameStepAccumulator = 0;
            mBaseFrameStepPositionMs = -1L;
        }
        mLastRapidFrameStepTime = now;

        if (mBaseFrameStepPositionMs < 0) {
            long currentPos = MediaNotificationListener.getActiveMediaPosition();
            mBaseFrameStepPositionMs = (currentPos >= 0) ? currentPos : 0;
        }

        mRapidFrameStepAccumulator += direction;
        int count = Math.abs(mRapidFrameStepAccumulator);
        long singleMs = getCalculatedFrameStepMs();
        long totalMs = count * singleMs;

        String feedback;
        if (mRapidFrameStepAccumulator > 0) {
            feedback = "+" + count + " (" + totalMs + "ms) ►";
        } else if (mRapidFrameStepAccumulator < 0) {
            feedback = "◄ -" + count + " (" + totalMs + "ms)";
        } else {
            feedback = "0 (" + singleMs + "ms)";
        }
        updateFrameStepHudFeedback(feedback);

        handler.removeCallbacks(mExecuteBatchedFrameStepRunnable);
        handler.postDelayed(mExecuteBatchedFrameStepRunnable, 220);
    }

    private void executeBatchedFrameStep() {
        int framesToStep = mRapidFrameStepAccumulator;
        long basePos = mBaseFrameStepPositionMs;
        mRapidFrameStepAccumulator = 0;
        mBaseFrameStepPositionMs = -1L;
        if (framesToStep == 0) return;

        double frameDur = getFrameDurationMs();
        long totalDelta = framesToStep * getCalculatedFrameStepMs();

        if (basePos >= 0) {
            long targetPos = Math.max(0, basePos + totalDelta);
            if (MediaNotificationListener.seekToPosition(targetPos)) {
                Log.d(TAG, "Batched frame step via consolidated seekToPosition (" + targetPos + "ms, delta=" + totalDelta + "ms)");
                return;
            }
        }

        if (MediaNotificationListener.stepActiveMediaFrameByCount(framesToStep, frameDur)) {
            Log.d(TAG, "Batched frame step executed successfully (" + framesToStep + " frames, dur=" + frameDur + "ms)");
            return;
        }

        if (MediaNotificationListener.seekActiveMediaBy(totalDelta)) {
            Log.d(TAG, "Batched frame step via seekActiveMediaBy (" + totalDelta + "ms, detectedFps=" + detectedVideoFps + ")");
        }
    }

    private void stepVideoFrame(final int direction) {
        double frameDur = getFrameDurationMs();
        if (MediaNotificationListener.stepActiveMediaFrame(direction, frameDur)) {
            Log.d(TAG, "Frame stepped successfully via MediaSession frame snapping (dir=" + direction + ", dur=" + frameDur + "ms, detectedFps=" + detectedVideoFps + ")");
            return;
        }

        long frameDelta = (direction > 0 ? 1 : -1) * getCalculatedFrameStepMs();
        if (MediaNotificationListener.seekActiveMediaBy(frameDelta)) {
            Log.d(TAG, "Frame stepped successfully via MediaSession seekTo (" + frameDelta + "ms, detectedFps=" + detectedVideoFps + ")");
            return;
        }

        try {
            if (audioManager != null) {
                int keyStep = direction > 0 ? KeyEvent.KEYCODE_MEDIA_STEP_FORWARD : KeyEvent.KEYCODE_MEDIA_STEP_BACKWARD;
                audioManager.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, keyStep));
                audioManager.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,   keyStep));

                int keyFwd = direction > 0 ? KeyEvent.KEYCODE_MEDIA_FAST_FORWARD : KeyEvent.KEYCODE_MEDIA_REWIND;
                audioManager.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, keyFwd));
                audioManager.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,   keyFwd));
            }
        } catch (Exception e) {
            Log.e(TAG, "Error in audioManager media step", e);
        }

        try {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root != null) {
                findAndScrollVideoPlayer(root, direction > 0);
                root.recycle();
            }
        } catch (Exception e) {
            Log.e(TAG, "Error in accessibility node scroll", e);
        }
    }

    private boolean findAndScrollVideoPlayer(AccessibilityNodeInfo node, boolean forward) {
        if (node == null) return false;
        CharSequence className = node.getClassName();
        if (className != null) {
            String c = className.toString();
            if (c.contains("SeekBar") || c.contains("ProgressBar") || c.contains("Timeline") || c.contains("PlayerView") || c.contains("VideoSurfaceView") || c.contains("RecyclerView") || c.contains("ScrollView")) {
                int action = forward ? AccessibilityNodeInfo.ACTION_SCROLL_FORWARD : AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD;
                if ((node.getActions() & action) != 0) {
                    node.performAction(action);
                    return true;
                }
            }
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) {
                boolean scrolled = findAndScrollVideoPlayer(child, forward);
                child.recycle();
                if (scrolled) return true;
            }
        }
        return false;
    }

    private void launchDeveloperOptions() {
        try {
            Intent intent = new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
            Log.d(TAG, "Successfully opened Developer Options via standard Action");
        } catch (Exception e) {
            try {
                Intent intent = new Intent();
                intent.setClassName("com.android.tv.settings", "com.android.tv.settings.system.development.DevelopmentActivity");
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(intent);
                Log.d(TAG, "Successfully opened Developer Options via DevelopmentActivity class");
            } catch (Exception e2) {
                Log.e(TAG, "Failed to open Developer Options", e2);
            }
        }
    }

    private void sendMediaPlayPause() {
        try {
            if (audioManager != null) {
                audioManager.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
                audioManager.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,   KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
            }
        } catch (Exception e) {
            Log.e(TAG, "Error in sendMediaPlayPause", e);
        }
    }

    public void toggleFrameStepHud() {
        if (isFrameStepHudActive) {
            dismissFrameStepHud();
        } else {
            showFrameStepHud();
        }
    }

    private final Runnable resetFrameStepFeedbackRunnable = new Runnable() {
        @Override
        public void run() {
            if (frameStepHudView != null) {
                try {
                    TextView statusTv = frameStepHudView.findViewById(1001);
                    if (statusTv != null) {
                        statusTv.setText(getFrameStepBadgeTitle());
                        statusTv.setTextColor(0xFF81D4FA);
                    }
                } catch (Exception ignored) {}
            }
        }
    };

    private void showFrameStepHud() {
        if ((lastSeenMediaTitle != null && !lastSeenMediaTitle.isEmpty())
                || (MediaNotificationListener.activeMediaId != null && !MediaNotificationListener.activeMediaId.isEmpty())) {
            com.nitsutech.omnitv.vot.YouTubeCaptionFetcher.fetchVideoFpsAsync(lastSeenMediaTitle, null, MediaNotificationListener.activeMediaId);
        }
        handler.post(new Runnable() {
            @Override
            public void run() {
                try {
                    dismissFrameStepHud();
                    WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
                    if (wm == null) return;

                    float density = getResources().getDisplayMetrics().density;

                    LinearLayout root = new LinearLayout(ButtonMappingService.this);
                    root.setOrientation(LinearLayout.HORIZONTAL);
                    root.setGravity(Gravity.CENTER_VERTICAL);
                    root.setPadding(Math.round(14 * density), Math.round(7 * density), Math.round(14 * density), Math.round(7 * density));

                    android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
                    bg.setColor(Color.argb(200, 18, 22, 30));
                    bg.setCornerRadius(14 * density);
                    bg.setStroke(Math.round(1.2f * density), 0xFF81D4FA);
                    root.setBackground(bg);

                    TextView badgeTv = new TextView(ButtonMappingService.this);
                    badgeTv.setId(1001);
                    badgeTv.setText(getFrameStepBadgeTitle());
                    badgeTv.setTextColor(0xFF81D4FA);
                    badgeTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                    badgeTv.setTypeface(Typeface.DEFAULT_BOLD);
                    root.addView(badgeTv);

                    WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                            WindowManager.LayoutParams.WRAP_CONTENT,
                            WindowManager.LayoutParams.WRAP_CONTENT,
                            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                    | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                                    | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                                    | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
                            PixelFormat.TRANSLUCENT
                    );
                    params.gravity = Gravity.TOP | Gravity.START;
                    params.x = Math.round(24 * density);
                    params.y = Math.round(20 * density);

                    wm.addView(root, params);
                    frameStepHudView = root;
                    isFrameStepHudActive = true;
                    Log.d(TAG, "Frame Step HUD badge displayed top-left.");
                } catch (Exception e) {
                    Log.e(TAG, "Error displaying Frame Step HUD badge", e);
                }
            }
        });
    }

    private void updateFrameStepHudFeedback(final String msg) {
        if (frameStepHudView != null) {
            handler.post(new Runnable() {
                @Override
                public void run() {
                    try {
                        TextView statusTv = frameStepHudView.findViewById(1001);
                        if (statusTv != null) {
                            statusTv.setText(msg.startsWith("🎞️") || msg.startsWith("🐢") || msg.startsWith("⏸️") || msg.startsWith("▶️") || msg.startsWith("⏯️") ? msg : ("🎞️ " + msg));
                            statusTv.setTextColor(0xFFFFEB3B);
                            handler.removeCallbacks(resetFrameStepFeedbackRunnable);
                            handler.postDelayed(resetFrameStepFeedbackRunnable, 1400);
                        }
                    } catch (Exception ignored) {}
                }
            });
        }
    }

    private boolean isFrameStepHudHidden = false;
    private int frameStepDownClickCount = 0;
    private final Runnable frameStepDownTimeoutRunnable = new Runnable() {
        @Override
        public void run() {
            if (frameStepDownClickCount == 1) {
                frameStepDownClickCount = 0;
                toggleFrameStepHudVisibility();
            }
        }
    };

    private void toggleFrameStepHudVisibility() {
        if (frameStepHudView != null) {
            isFrameStepHudHidden = !isFrameStepHudHidden;
            frameStepHudView.setVisibility(isFrameStepHudHidden ? View.GONE : View.VISIBLE);
            Log.d(TAG, "Frame Step HUD visibility toggled: hidden=" + isFrameStepHudHidden);
        }
    }

    private void dismissFrameStepHud() {
        handler.removeCallbacks(frameStepDownTimeoutRunnable);
        frameStepDownClickCount = 0;
        isWaitingForFrameStepDownRelease = false;
        handler.removeCallbacks(triggerSpeedToggleFromHudRunnable);
        handler.removeCallbacks(resetFrameStepFeedbackRunnable);
        handler.removeCallbacks(mExecuteBatchedFrameStepRunnable);
        mRapidFrameStepAccumulator = 0;
        mBaseFrameStepPositionMs = -1L;
        isFrameStepHudHidden = false;
        MediaNotificationListener.resetFrameStepState();

        if (frameStepHudView != null) {
            final View v = frameStepHudView;
            frameStepHudView = null;
            isFrameStepHudActive = false;
            handler.post(new Runnable() {
                @Override
                public void run() {
                    try {
                        WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
                        if (wm != null) wm.removeView(v);
                        Log.d(TAG, "Frame Step HUD dismissed.");
                    } catch (Exception ignored) {}
                }
            });
        }
    }

    // ==========================================
    // Quick Brightness Slider HUD Implementation
    // ==========================================

    public void showQuickBrightnessSlider() {
        handler.post(new Runnable() {
            @Override
            public void run() {
                try {
                    WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
                    if (wm == null) return;

                    stopSliderHoldRepeat();
                    stopSliderInactivityTimer();

                    checkDaytimeDimmerReset();

                    SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
                    int curInt = prefs.getInt("dimmer_brightness_pct", 50);
                    float curFloat = prefs.getFloat("dimmer_brightness_pct_float", (float) curInt);
                    if (Math.round(curFloat) != curInt) {
                        currentSliderBrightness = (float) curInt;
                        prefs.edit().putFloat("dimmer_brightness_pct_float", currentSliderBrightness).apply();
                    } else {
                        currentSliderBrightness = curFloat;
                    }
                    if (currentSliderBrightness < 1.0f) currentSliderBrightness = 1.0f;
                    if (currentSliderBrightness > 100.0f) currentSliderBrightness = 100.0f;

                    int orientation = prefs.getInt("quick_slider_orientation", 0);
                    int posIdx = prefs.getInt("quick_slider_pos_idx", 0);

                    if (brightnessSliderView != null) {
                        try { wm.removeView(brightnessSliderView); } catch (Exception ignored) {}
                        brightnessSliderView = null;
                    }

                    LayoutInflater inflater = LayoutInflater.from(ButtonMappingService.this);
                    View root = inflater.inflate(R.layout.overlay_brightness_slider, null);

                    View containerH = root.findViewById(R.id.slider_container_horizontal);
                    View containerV = root.findViewById(R.id.slider_container_vertical);

                    float density = getResources().getDisplayMetrics().density;

                    WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                            WindowManager.LayoutParams.WRAP_CONTENT,
                            WindowManager.LayoutParams.WRAP_CONTENT,
                            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                    | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                                    | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                            PixelFormat.TRANSLUCENT
                    );

                    if (orientation == 1) {
                        // Vertical
                        if (containerH != null) containerH.setVisibility(View.GONE);
                        if (containerV != null) containerV.setVisibility(View.VISIBLE);

                        int p = posIdx % 3;
                        if (p == 0) {
                            params.gravity = Gravity.CENTER_VERTICAL | Gravity.END;
                            params.x = Math.round(40 * density);
                        } else if (p == 1) {
                            params.gravity = Gravity.CENTER_VERTICAL | Gravity.START;
                            params.x = Math.round(40 * density);
                        } else {
                            params.gravity = Gravity.CENTER;
                            params.x = 0;
                        }
                        params.y = 0;
                    } else {
                        // Horizontal
                        if (containerH != null) containerH.setVisibility(View.VISIBLE);
                        if (containerV != null) containerV.setVisibility(View.GONE);

                        int p = posIdx % 3;
                        if (p == 0) {
                            params.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
                            params.y = Math.round(40 * density);
                        } else if (p == 1) {
                            params.gravity = Gravity.CENTER;
                            params.y = 0;
                        } else {
                            params.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
                            params.y = Math.round(40 * density);
                        }
                        params.x = 0;
                    }

                    wm.addView(root, params);
                    brightnessSliderView = root;
                    isBrightnessSliderActive = true;

                    updateSliderUI();
                    resetSliderInactivityTimer();
                    Log.d(TAG, "Quick Brightness Slider displayed at " + currentSliderBrightness + "%");
                } catch (Exception e) {
                    Log.e(TAG, "Error displaying Quick Brightness Slider", e);
                    isBrightnessSliderActive = false;
                }
            }
        });
    }

    public void dismissQuickBrightnessSlider() {
        stopSliderHoldRepeat();
        stopSliderInactivityTimer();
        if (brightnessSliderView != null) {
            final View v = brightnessSliderView;
            brightnessSliderView = null;
            isBrightnessSliderActive = false;
            handler.post(new Runnable() {
                @Override
                public void run() {
                    try {
                        WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
                        if (wm != null) wm.removeView(v);
                        Log.d(TAG, "Quick Brightness Slider dismissed.");
                    } catch (Exception ignored) {}
                }
            });
        } else {
            isBrightnessSliderActive = false;
        }
    }

    private void resetSliderInactivityTimer() {
        stopSliderInactivityTimer();
        SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
        int timeoutIdx = prefs.getInt("quick_slider_timeout_idx", 0);
        int timeoutMs = (timeoutIdx >= 0 && timeoutIdx < SLIDER_TIMEOUTS_MS.length) ? SLIDER_TIMEOUTS_MS[timeoutIdx] : 3000;

        sliderInactivityRunnable = new Runnable() {
            @Override
            public void run() {
                if (isBrightnessSliderActive) {
                    dismissQuickBrightnessSlider();
                }
            }
        };
        sliderInactivityHandler.postDelayed(sliderInactivityRunnable, timeoutMs);
    }

    private void stopSliderInactivityTimer() {
        if (sliderInactivityRunnable != null) {
            sliderInactivityHandler.removeCallbacks(sliderInactivityRunnable);
            sliderInactivityRunnable = null;
        }
    }

    private float getSliderStep() {
        SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
        int stepIdx = prefs.getInt("quick_slider_step_idx", 0);
        if (stepIdx >= 0 && stepIdx < SLIDER_STEPS_VALUES.length) {
            return SLIDER_STEPS_VALUES[stepIdx];
        }
        return 1.0f;
    }

    private void startSliderHoldRepeat(final int keyCode) {
        stopSliderHoldRepeat();
        sliderHoldingKeyCode = keyCode;
        sliderHoldTickCount = 0;

        sliderHoldRunnable = new Runnable() {
            @Override
            public void run() {
                if (!isBrightnessSliderActive || sliderHoldingKeyCode != keyCode) return;
                sliderHoldTickCount++;
                resetSliderInactivityTimer();

                float baseStep = getSliderStep();
                float currentStep;
                if (sliderHoldTickCount > 30) {
                    currentStep = Math.max(5.0f, baseStep * 8);
                } else if (sliderHoldTickCount > 15) {
                    currentStep = Math.max(2.0f, baseStep * 4);
                } else if (sliderHoldTickCount > 6) {
                    currentStep = Math.max(1.0f, baseStep * 2);
                } else {
                    currentStep = baseStep;
                }

                boolean isIncrease = (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT || keyCode == KeyEvent.KEYCODE_DPAD_UP);
                stepSliderBrightness(isIncrease ? currentStep : -currentStep, sliderHoldTickCount);

                int nextDelay;
                if (sliderHoldTickCount > 25) {
                    nextDelay = 20;
                } else if (sliderHoldTickCount > 15) {
                    nextDelay = 35;
                } else if (sliderHoldTickCount > 5) {
                    nextDelay = 50;
                } else {
                    nextDelay = 75;
                }
                sliderHoldHandler.postDelayed(this, nextDelay);
            }
        };
        sliderHoldHandler.postDelayed(sliderHoldRunnable, 180);
    }

    private void stopSliderHoldRepeat() {
        sliderHoldingKeyCode = -1;
        sliderHoldTickCount = 0;
        if (sliderHoldRunnable != null) {
            sliderHoldHandler.removeCallbacks(sliderHoldRunnable);
            sliderHoldRunnable = null;
        }
    }

    private void stepSliderBrightness(float delta, int repeatCount) {
        resetSliderInactivityTimer();
        float newBrightness = currentSliderBrightness + delta;
        if (newBrightness < 1.0f) newBrightness = 1.0f;
        if (newBrightness > 100.0f) newBrightness = 100.0f;
        applySliderBrightness(newBrightness);
    }

    private void applySliderBrightness(float val) {
        currentSliderBrightness = Math.max(1.0f, Math.min(100.0f, val));
        int intVal = Math.round(currentSliderBrightness);

        SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
        prefs.edit()
                .putInt("dimmer_brightness_pct", intVal)
                .putFloat("dimmer_brightness_pct_float", currentSliderBrightness)
                .apply();

        if (isDimmerActive && dimmerOverlayView != null) {
            int alphaVal = (int) ((100 - intVal) * 2.55);
            dimmerOverlayView.setBackgroundColor(Color.argb(alphaVal, 0, 0, 0));
        } else {
            showDimmerOverlay();
        }

        updateSliderUI();
    }

    private void executeSliderPerpAction(int dir) {
        SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
        int perpAction = prefs.getInt("quick_slider_perp_action", 0);
        resetSliderInactivityTimer();

        if (perpAction == 0) { // Ciclar Niveles Guardados (Arriba = Subir, Abajo = Bajar)
            String levelsStr = prefs.getString("brightness_levels_list", "80,50,20");
            String[] parts = levelsStr.split(",");
            java.util.TreeSet<Integer> sortedLevels = new java.util.TreeSet<>();
            for (String p : parts) {
                try {
                    int v = Integer.parseInt(p.trim());
                    if (v >= 1 && v <= 100) sortedLevels.add(v);
                } catch (Exception ignored) {}
            }
            if (sortedLevels.isEmpty()) {
                sortedLevels.add(20);
                sortedLevels.add(50);
                sortedLevels.add(80);
            }
            int cur = Math.round(currentSliderBrightness);
            int target;
            if (dir > 0) { // Subir brillo: buscar el siguiente mayor
                Integer higher = sortedLevels.higher(cur);
                target = (higher != null) ? higher : sortedLevels.first();
            } else { // Bajar brillo: buscar el siguiente menor
                Integer lower = sortedLevels.lower(cur);
                target = (lower != null) ? lower : sortedLevels.last();
            }
            applySliderBrightness((float) target);
        } else if (perpAction == 1) { // Saltos de 5%
            stepSliderBrightness(dir * 5.0f, 0);
        } else if (perpAction == 2) { // Saltos de 10%
            stepSliderBrightness(dir * 10.0f, 0);
        } else if (perpAction == 3) { // Saltos de 20%
            stepSliderBrightness(dir * 20.0f, 0);
        } else if (perpAction == 4) { // Extremos (1% y 100%)
            applySliderBrightness(dir > 0 ? 100.0f : 1.0f);
        }
    }

    private void updateSliderUI() {
        if (brightnessSliderView == null) return;
        try {
            SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
            int orientation = prefs.getInt("quick_slider_orientation", 0);
            int stepIdx = prefs.getInt("quick_slider_step_idx", 0);
            float stepVal = (stepIdx >= 0 && stepIdx < SLIDER_STEPS_VALUES.length) ? SLIDER_STEPS_VALUES[stepIdx] : 1.0f;

            String valText;
            if (stepVal < 1.0f) {
                valText = String.format(java.util.Locale.US, "%.1f%%", currentSliderBrightness);
            } else {
                valText = Math.round(currentSliderBrightness) + "%";
            }

            // Proportional luminance scaling with minimum visibility floor (0.22f):
            float baseFactor = currentSliderBrightness / 100.0f;
            float factor = Math.max(0.22f, baseFactor * 0.85f + 0.15f);

            int textVal = Math.round(255 * factor);
            int textColor = Color.rgb(textVal, textVal, textVal);

            // Base fill color #8AB4F8 (Google Blue) with warm blue-reduction if eye care is active
            int baseR = 138, baseG = 180, baseB = 248;
            if (isBlueLightActive) {
                int bluePct = prefs.getInt("blue_light_pct", 50);
                baseB = (int) (baseB * (1.0f - (bluePct / 100.0f) * 0.7f));
            }
            int fillR = Math.round(baseR * factor);
            int fillG = Math.round(baseG * factor);
            int fillB = Math.round(baseB * factor);
            int fillColor = Color.rgb(fillR, fillG, fillB);

            // Track background color (#40FFFFFF dimmed)
            int trackBgRgb = Math.round(255 * factor);
            int trackBgColor = Color.argb(64, trackBgRgb, trackBgRgb, trackBgRgb);
            float density = getResources().getDisplayMetrics().density;
            int strokeColor = Color.argb(64, trackBgRgb, trackBgRgb, trackBgRgb);

            if (orientation == 1) {
                // Vertical
                View containerV = brightnessSliderView.findViewById(R.id.slider_container_vertical);
                if (containerV != null) {
                    try {
                        GradientDrawable bgGd = (GradientDrawable) containerV.getBackground().mutate();
                        bgGd.setStroke(Math.round(1 * density), strokeColor);
                    } catch (Exception ignored) {}
                }

                TextView txtVal = brightnessSliderView.findViewById(R.id.slider_txt_v_val);
                if (txtVal != null) {
                    txtVal.setText(valText);
                    txtVal.setTextColor(textColor);
                }

                TextView iconV = brightnessSliderView.findViewById(R.id.slider_icon_v);
                if (iconV != null) iconV.setAlpha(factor);

                final FrameLayout trackContainer = brightnessSliderView.findViewById(R.id.slider_track_v_container);
                final View trackFill = brightnessSliderView.findViewById(R.id.slider_track_v_fill);
                if (trackContainer != null) {
                    try {
                        GradientDrawable gd = (GradientDrawable) trackContainer.getBackground().mutate();
                        gd.setColor(trackBgColor);
                    } catch (Exception ignored) {}
                }
                if (trackFill != null) {
                    try {
                        GradientDrawable gd = (GradientDrawable) trackFill.getBackground().mutate();
                        gd.setColor(fillColor);
                    } catch (Exception ignored) {}
                }

                if (trackContainer != null && trackFill != null) {
                    int height = trackContainer.getHeight();
                    if (height > 0) {
                        int fillHeight = Math.round((currentSliderBrightness / 100.0f) * height);
                        ViewGroup.LayoutParams lp = trackFill.getLayoutParams();
                        lp.height = Math.max(0, Math.min(height, fillHeight));
                        trackFill.setLayoutParams(lp);
                    } else {
                        trackContainer.post(new Runnable() {
                            @Override public void run() {
                                int h = trackContainer.getHeight();
                                if (h > 0) {
                                    int fh = Math.round((currentSliderBrightness / 100.0f) * h);
                                    ViewGroup.LayoutParams lp = trackFill.getLayoutParams();
                                    lp.height = Math.max(0, Math.min(h, fh));
                                    trackFill.setLayoutParams(lp);
                                }
                            }
                        });
                    }
                }
            } else {
                // Horizontal
                View containerH = brightnessSliderView.findViewById(R.id.slider_container_horizontal);
                if (containerH != null) {
                    try {
                        GradientDrawable bgGd = (GradientDrawable) containerH.getBackground().mutate();
                        bgGd.setStroke(Math.round(1 * density), strokeColor);
                    } catch (Exception ignored) {}
                }

                TextView txtVal = brightnessSliderView.findViewById(R.id.slider_txt_h_val);
                if (txtVal != null) {
                    txtVal.setText(valText);
                    txtVal.setTextColor(textColor);
                }

                TextView iconH = brightnessSliderView.findViewById(R.id.slider_icon_h);
                if (iconH != null) iconH.setAlpha(factor);

                final FrameLayout trackContainer = brightnessSliderView.findViewById(R.id.slider_track_h_container);
                final View trackFill = brightnessSliderView.findViewById(R.id.slider_track_h_fill);
                if (trackContainer != null) {
                    try {
                        GradientDrawable gd = (GradientDrawable) trackContainer.getBackground().mutate();
                        gd.setColor(trackBgColor);
                    } catch (Exception ignored) {}
                }
                if (trackFill != null) {
                    try {
                        GradientDrawable gd = (GradientDrawable) trackFill.getBackground().mutate();
                        gd.setColor(fillColor);
                    } catch (Exception ignored) {}
                }

                if (trackContainer != null && trackFill != null) {
                    int width = trackContainer.getWidth();
                    if (width > 0) {
                        int fillWidth = Math.round((currentSliderBrightness / 100.0f) * width);
                        ViewGroup.LayoutParams lp = trackFill.getLayoutParams();
                        lp.width = Math.max(0, Math.min(width, fillWidth));
                        trackFill.setLayoutParams(lp);
                    } else {
                        trackContainer.post(new Runnable() {
                            @Override public void run() {
                                int w = trackContainer.getWidth();
                                if (w > 0) {
                                    int fw = Math.round((currentSliderBrightness / 100.0f) * w);
                                    ViewGroup.LayoutParams lp = trackFill.getLayoutParams();
                                    lp.width = Math.max(0, Math.min(w, fw));
                                    trackFill.setLayoutParams(lp);
                                }
                            }
                        });
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error updating slider UI", e);
        }
    }

    private boolean handleBrightnessSliderKeyEvent(KeyEvent event) {
        int keyCode = event.getKeyCode();
        int action = event.getAction();

        // Dismiss keys: BACK, ESCAPE, ENTER, DPAD_CENTER, BUTTON_A
        if (keyCode == KeyEvent.KEYCODE_BACK
                || keyCode == KeyEvent.KEYCODE_ESCAPE
                || keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                || keyCode == KeyEvent.KEYCODE_ENTER
                || keyCode == KeyEvent.KEYCODE_BUTTON_A) {
            if (action == KeyEvent.ACTION_DOWN) {
                dismissQuickBrightnessSlider();
            }
            return true;
        }

        SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
        int orientation = prefs.getInt("quick_slider_orientation", 0);

        if (orientation == 0) {
            // Horizontal: Primary axis = Left / Right, Perpendicular axis = Up / Down
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                if (action == KeyEvent.ACTION_DOWN) {
                    if (event.getRepeatCount() == 0) {
                        stepSliderBrightness(-getSliderStep(), 0);
                        startSliderHoldRepeat(KeyEvent.KEYCODE_DPAD_LEFT);
                    }
                } else if (action == KeyEvent.ACTION_UP) {
                    if (sliderHoldingKeyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                        stopSliderHoldRepeat();
                    }
                }
                return true;
            } else if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                if (action == KeyEvent.ACTION_DOWN) {
                    if (event.getRepeatCount() == 0) {
                        stepSliderBrightness(getSliderStep(), 0);
                        startSliderHoldRepeat(KeyEvent.KEYCODE_DPAD_RIGHT);
                    }
                } else if (action == KeyEvent.ACTION_UP) {
                    if (sliderHoldingKeyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                        stopSliderHoldRepeat();
                    }
                }
                return true;
            } else if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                if (action == KeyEvent.ACTION_DOWN) {
                    executeSliderPerpAction(1);
                }
                return true;
            } else if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                if (action == KeyEvent.ACTION_DOWN) {
                    executeSliderPerpAction(-1);
                }
                return true;
            }
        } else {
            // Vertical: Primary axis = Up / Down, Perpendicular axis = Right / Left
            if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                if (action == KeyEvent.ACTION_DOWN) {
                    if (event.getRepeatCount() == 0) {
                        stepSliderBrightness(getSliderStep(), 0);
                        startSliderHoldRepeat(KeyEvent.KEYCODE_DPAD_UP);
                    }
                } else if (action == KeyEvent.ACTION_UP) {
                    if (sliderHoldingKeyCode == KeyEvent.KEYCODE_DPAD_UP) {
                        stopSliderHoldRepeat();
                    }
                }
                return true;
            } else if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                if (action == KeyEvent.ACTION_DOWN) {
                    if (event.getRepeatCount() == 0) {
                        stepSliderBrightness(-getSliderStep(), 0);
                        startSliderHoldRepeat(KeyEvent.KEYCODE_DPAD_DOWN);
                    }
                } else if (action == KeyEvent.ACTION_UP) {
                    if (sliderHoldingKeyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                        stopSliderHoldRepeat();
                    }
                }
                return true;
            } else if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                if (action == KeyEvent.ACTION_DOWN) {
                    executeSliderPerpAction(1);
                }
                return true;
            } else if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                if (action == KeyEvent.ACTION_DOWN) {
                    executeSliderPerpAction(-1);
                }
                return true;
            }
        }

        // Any other key dismisses the slider and passes through
        if (action == KeyEvent.ACTION_DOWN) {
            dismissQuickBrightnessSlider();
        }
        return false;
    }

    public void triggerScreenTranslation() {
        if (isTranslationOverlayActive) {
            dismissTranslationOverlay();
        }

        QuickMenuOverlay.getInstance().dismiss();
        captureAndTranslateScreen();
    }

    public interface ScreenCaptureCallback {
        void onCaptured(Bitmap bitmap);
        void onError(String error);
    }

    public void captureScreenForVision(final ScreenCaptureCallback callback) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            if (callback != null) callback.onError("Android 11+ requerido para captura");
            return;
        }

        // Temporarily hide all dark filters, dimmer, blue light, clocks, and HUDs so they are not captured
        final boolean wasDimmerVisible = (isDimmerActive && dimmerOverlayView != null && dimmerOverlayView.getVisibility() == View.VISIBLE);
        final boolean wasBlueLightVisible = (isBlueLightActive && blueLightOverlayView != null && blueLightOverlayView.getVisibility() == View.VISIBLE);
        final boolean wasBlackScreenVisible = (isBlackScreenActive && blackOverlayView != null && blackOverlayView.getVisibility() == View.VISIBLE);
        final boolean wasClockVisible = (isClockActive && clockOverlayView != null && clockOverlayView.getVisibility() == View.VISIBLE);
        final boolean wasHudVisible = (brightnessHudOverlayView != null && brightnessHudOverlayView.getVisibility() == View.VISIBLE);
        final boolean wasOsdVisible = (osdMessageOverlayView != null && osdMessageOverlayView.getVisibility() == View.VISIBLE);
        final boolean wasOledSaverVisible = (oledSaverOverlayView != null && oledSaverOverlayView.getVisibility() == View.VISIBLE);

        if (dimmerOverlayView != null) dimmerOverlayView.setVisibility(View.INVISIBLE);
        if (blueLightOverlayView != null) blueLightOverlayView.setVisibility(View.INVISIBLE);
        if (blackOverlayView != null) blackOverlayView.setVisibility(View.INVISIBLE);
        if (clockOverlayView != null) clockOverlayView.setVisibility(View.INVISIBLE);
        if (brightnessHudOverlayView != null) brightnessHudOverlayView.setVisibility(View.INVISIBLE);
        if (osdMessageOverlayView != null) osdMessageOverlayView.setVisibility(View.INVISIBLE);
        if (oledSaverOverlayView != null) oledSaverOverlayView.setVisibility(View.INVISIBLE);

        final Runnable restoreOverlays = new Runnable() {
            @Override
            public void run() {
                if (wasDimmerVisible && dimmerOverlayView != null) dimmerOverlayView.setVisibility(View.VISIBLE);
                if (wasBlueLightVisible && blueLightOverlayView != null) blueLightOverlayView.setVisibility(View.VISIBLE);
                if (wasBlackScreenVisible && blackOverlayView != null) blackOverlayView.setVisibility(View.VISIBLE);
                if (wasClockVisible && clockOverlayView != null) clockOverlayView.setVisibility(View.VISIBLE);
                if (wasHudVisible && brightnessHudOverlayView != null) brightnessHudOverlayView.setVisibility(View.VISIBLE);
                if (wasOsdVisible && osdMessageOverlayView != null) osdMessageOverlayView.setVisibility(View.VISIBLE);
                if (wasOledSaverVisible && oledSaverOverlayView != null) oledSaverOverlayView.setVisibility(View.VISIBLE);
            }
        };

        // Delay 150ms to allow SurfaceFlinger to composite the clean frame without dark filters
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                try {
                    takeScreenshot(Display.DEFAULT_DISPLAY, getMainExecutor(), new TakeScreenshotCallback() {
                        @Override
                        public void onSuccess(ScreenshotResult result) {
                            try {
                                HardwareBuffer hardwareBuffer = result.getHardwareBuffer();
                                Bitmap rawBitmap = Bitmap.wrapHardwareBuffer(hardwareBuffer, result.getColorSpace());
                                hardwareBuffer.close();
                                restoreOverlays.run();
                                if (rawBitmap == null) {
                                    if (callback != null) callback.onError("Error al obtener mapa de bits");
                                    return;
                                }
                                Bitmap bitmap = rawBitmap.copy(Bitmap.Config.ARGB_8888, true);
                                rawBitmap.recycle();
                                if (callback != null) callback.onCaptured(bitmap);
                            } catch (Exception e) {
                                restoreOverlays.run();
                                Log.e(TAG, "Error procesando captura para visión", e);
                                if (callback != null) callback.onError(e.getMessage());
                            }
                        }

                        @Override
                        public void onFailure(int errorCode) {
                            restoreOverlays.run();
                            Log.e(TAG, "takeScreenshot falló para visión: " + errorCode);
                            if (callback != null) callback.onError("Error de captura (" + errorCode + ")");
                        }
                    });
                } catch (Exception e) {
                    restoreOverlays.run();
                    Log.e(TAG, "Error iniciando takeScreenshot para visión", e);
                    if (callback != null) callback.onError(e.getMessage());
                }
            }
        }, 150);
    }

    private void captureAndTranslateScreen() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            showOsdMessage(I18n.isSpanish(ButtonMappingService.this) ? "Traducción requiere Android 11+" : "Translation requires Android 11+");
            return;
        }

        SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
        boolean autoPause = prefs.getBoolean("translate_auto_pause", true);
        if (autoPause) {
            sendMediaPause();
        }

        showOsdMessage(I18n.isSpanish(ButtonMappingService.this) ? "🌐 Capturando y traduciendo pantalla..." : "🌐 Capturing and translating screen...");

        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                try {
                    takeScreenshot(Display.DEFAULT_DISPLAY, getMainExecutor(), new TakeScreenshotCallback() {
                        @Override
                        public void onSuccess(ScreenshotResult result) {
                            try {
                                HardwareBuffer hardwareBuffer = result.getHardwareBuffer();
                                Bitmap rawBitmap = Bitmap.wrapHardwareBuffer(hardwareBuffer, result.getColorSpace());
                                hardwareBuffer.close();

                                if (rawBitmap == null) {
                                    showOsdMessage(I18n.isSpanish(ButtonMappingService.this) ? "Error al obtener captura" : "Error capturing screen");
                                    return;
                                }

                                Bitmap bitmap = rawBitmap.copy(Bitmap.Config.ARGB_8888, true);
                                rawBitmap.recycle();

                                processScreenshotForTranslation(bitmap);
                            } catch (Exception e) {
                                Log.e(TAG, "Error processing screenshot bitmap", e);
                                showOsdMessage(I18n.isSpanish(ButtonMappingService.this) ? "Error procesando imagen" : "Error processing image");
                            }
                        }

                        @Override
                        public void onFailure(int errorCode) {
                            Log.e(TAG, "takeScreenshot failed: " + errorCode);
                            showOsdMessage((I18n.isSpanish(ButtonMappingService.this) ? "No se pudo capturar la pantalla (" : "Could not capture screen (") + errorCode + ")");
                        }
                    });
                } catch (Exception e) {
                    Log.e(TAG, "Error initiating takeScreenshot", e);
                }
            }
        }, 400);
    }

    private static boolean containsKorean(String s) {
        if (s == null) return false;
        for (char c : s.toCharArray()) {
            Character.UnicodeBlock block = Character.UnicodeBlock.of(c);
            if (block == Character.UnicodeBlock.HANGUL_SYLLABLES
                    || block == Character.UnicodeBlock.HANGUL_JAMO
                    || block == Character.UnicodeBlock.HANGUL_COMPATIBILITY_JAMO) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsJapaneseKana(String s) {
        if (s == null) return false;
        for (char c : s.toCharArray()) {
            Character.UnicodeBlock block = Character.UnicodeBlock.of(c);
            if (block == Character.UnicodeBlock.HIRAGANA
                    || block == Character.UnicodeBlock.KATAKANA
                    || block == Character.UnicodeBlock.KATAKANA_PHONETIC_EXTENSIONS) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsChineseHanzi(String s) {
        if (s == null) return false;
        for (char c : s.toCharArray()) {
            Character.UnicodeBlock block = Character.UnicodeBlock.of(c);
            if (block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS
                    || block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS_EXTENSION_A
                    || block == Character.UnicodeBlock.CJK_COMPATIBILITY_IDEOGRAPHS) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsCyrillic(String s) {
        if (s == null) return false;
        for (char c : s.toCharArray()) {
            Character.UnicodeBlock block = Character.UnicodeBlock.of(c);
            if (block == Character.UnicodeBlock.CYRILLIC
                    || block == Character.UnicodeBlock.CYRILLIC_SUPPLEMENTARY) {
                return true;
            }
        }
        return false;
    }

    private static boolean isPunctuationOrSymbol(char c) {
        Character.UnicodeBlock b = Character.UnicodeBlock.of(c);
        return b == Character.UnicodeBlock.GENERAL_PUNCTUATION
                || b == Character.UnicodeBlock.SUPPLEMENTAL_PUNCTUATION
                || b == Character.UnicodeBlock.CJK_SYMBOLS_AND_PUNCTUATION
                || b == Character.UnicodeBlock.HALFWIDTH_AND_FULLWIDTH_FORMS
                || b == Character.UnicodeBlock.EMOTICONS
                || b == Character.UnicodeBlock.MISCELLANEOUS_SYMBOLS
                || b == Character.UnicodeBlock.MISCELLANEOUS_SYMBOLS_AND_PICTOGRAPHS;
    }

    private static boolean isPureLatinOrSpanish(String s) {
        if (s == null) return true;
        for (char c : s.toCharArray()) {
            if (c > 0x024F && !isPunctuationOrSymbol(c)) {
                return false;
            }
        }
        return true;
    }

    private static String detectBlockLanguage(String txt, int userSrcLangIdx) {
        if (userSrcLangIdx == 1) return TranslateLanguage.KOREAN;
        if (userSrcLangIdx == 2) return TranslateLanguage.JAPANESE;
        if (userSrcLangIdx == 3) return TranslateLanguage.CHINESE;
        if (userSrcLangIdx == 4) return TranslateLanguage.ENGLISH;

        if (containsKorean(txt)) return TranslateLanguage.KOREAN;
        if (containsJapaneseKana(txt)) return TranslateLanguage.JAPANESE;
        if (containsChineseHanzi(txt)) return TranslateLanguage.CHINESE;
        if (containsCyrillic(txt)) return TranslateLanguage.RUSSIAN;
        return TranslateLanguage.JAPANESE;
    }

    private static boolean isTranslatableBlock(String txt, int srcLangIdx) {
        if (txt == null) return false;
        String trimmed = txt.trim();
        if (trimmed.length() <= 1) return false;

        // 1. Skip pure numbers, timestamps, durations like 0:39, 4:53, 01:40, 1080p, 4k, 60fps
        if (trimmed.matches("^(?:\\d{1,2}:\\d{2}(?::\\d{2})?|\\d+[kKmMbB]?|\\d+\\s*(?:fps|p|k|hz)|\\W+)$")) {
            return false;
        }

        // 2. If user specifically selected English (4), allow English/Latin
        if (srcLangIdx == 4) {
            return true;
        }

        // 3. If text is 100% pure Latin/Spanish/English without foreign characters, DO NOT translate or draw boxes!
        if (isPureLatinOrSpanish(trimmed)) {
            return false;
        }

        // 4. Must contain actual Korean, Japanese, Chinese, or Cyrillic characters
        return containsKorean(trimmed) || containsJapaneseKana(trimmed) || containsChineseHanzi(trimmed) || containsCyrillic(trimmed);
    }

    private static List<TranslatedBlock> mergeAndDeduplicateBlocks(List<TranslatedBlock> rawBlocks) {
        if (rawBlocks == null || rawBlocks.size() <= 1) return rawBlocks != null ? rawBlocks : new ArrayList<TranslatedBlock>();

        // 1. Sort top-to-bottom, left-to-right
        Collections.sort(rawBlocks, new Comparator<TranslatedBlock>() {
            @Override public int compare(TranslatedBlock a, TranslatedBlock b) {
                if (Math.abs(a.box.top - b.box.top) > 25) {
                    return Integer.compare(a.box.top, b.box.top);
                }
                return Integer.compare(a.box.left, b.box.left);
            }
        });

        // 2. Merge vertically stacked lines of the same card/paragraph
        List<TranslatedBlock> merged = new ArrayList<>();
        for (TranslatedBlock block : rawBlocks) {
            boolean mergedIntoExisting = false;
            for (TranslatedBlock existing : merged) {
                boolean sameLang = (block.sourceLanguageCode != null && block.sourceLanguageCode.equals(existing.sourceLanguageCode));
                if (sameLang) {
                    int verticalGap = block.box.top - existing.box.bottom;
                    int xOverlap = Math.min(block.box.right, existing.box.right) - Math.max(block.box.left, existing.box.left);

                    // If adjacent vertically (gap <= 40px) and horizontally aligned
                    if (verticalGap >= -25 && verticalGap <= 40 && xOverlap > -30) {
                        existing.box.union(block.box);
                        existing.originalText = existing.originalText + " " + block.originalText;
                        mergedIntoExisting = true;
                        break;
                    }
                }
            }
            if (!mergedIntoExisting) {
                merged.add(block);
            }
        }
        resolveBoxCollisions(merged);
        return merged;
    }

    private static void resolveBoxCollisions(List<TranslatedBlock> blocks) {
        if (blocks == null || blocks.size() <= 1) return;
        for (int i = 0; i < blocks.size(); i++) {
            for (int j = i + 1; j < blocks.size(); j++) {
                TranslatedBlock a = blocks.get(i);
                TranslatedBlock b = blocks.get(j);
                int xOverlap = Math.min(a.box.right, b.box.right) - Math.max(a.box.left, b.box.left);
                if (xOverlap > 0) {
                    if (b.box.top < a.box.bottom + 8 && b.box.top >= a.box.top) {
                        int shift = (a.box.bottom + 8) - b.box.top;
                        b.box.top += shift;
                        b.box.bottom += shift;
                    }
                }
            }
        }
    }

    private void processScreenshotForTranslation(final Bitmap bitmap) {
        if (bitmap == null) return;
        try {
            final SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
            final int srcLangIdx = prefs.getInt("translate_source_lang_idx", 0);
            final InputImage image = InputImage.fromBitmap(bitmap, 0);

            if (srcLangIdx == 5) { // Multi-Idioma Paralelo JP + KO
                TextRecognizer recJa = TextRecognition.getClient(new JapaneseTextRecognizerOptions.Builder().build());
                TextRecognizer recKo = TextRecognition.getClient(new KoreanTextRecognizerOptions.Builder().build());

                final Task<Text> taskJa = recJa.process(image);
                final Task<Text> taskKo = recKo.process(image);

                Tasks.whenAllComplete(taskJa, taskKo)
                        .addOnSuccessListener(new com.google.android.gms.tasks.OnSuccessListener<List<Task<?>>>() {
                            @Override
                            public void onSuccess(List<Task<?>> tasks) {
                                bitmap.recycle();
                                Text textJa = taskJa.isSuccessful() ? taskJa.getResult() : null;
                                Text textKo = taskKo.isSuccessful() ? taskKo.getResult() : null;
                                handleMultiOcrSuccess(textJa, textKo, srcLangIdx);
                            }
                        })
                        .addOnFailureListener(new com.google.android.gms.tasks.OnFailureListener() {
                            @Override
                            public void onFailure(Exception e) {
                                bitmap.recycle();
                                Log.e(TAG, "Parallel OCR recognition failed", e);
                                showOsdMessage(I18n.isSpanish(ButtonMappingService.this) ? "Error en reconocimiento OCR" : "OCR recognition error");
                            }
                        });
            } else {
                TextRecognizer recognizer;
                if (srcLangIdx == 1) {
                    recognizer = TextRecognition.getClient(new KoreanTextRecognizerOptions.Builder().build());
                } else if (srcLangIdx == 2) {
                    recognizer = TextRecognition.getClient(new JapaneseTextRecognizerOptions.Builder().build());
                } else if (srcLangIdx == 3) {
                    recognizer = TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build());
                } else if (srcLangIdx == 4) {
                    recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
                } else {
                    // Auto / Modo Clásico: El motor original basado en Japanese OCR
                    recognizer = TextRecognition.getClient(new JapaneseTextRecognizerOptions.Builder().build());
                }

                recognizer.process(image)
                        .addOnSuccessListener(new com.google.android.gms.tasks.OnSuccessListener<Text>() {
                            @Override
                            public void onSuccess(Text visionText) {
                                bitmap.recycle();
                                handleClassicOcrSuccess(visionText, srcLangIdx);
                            }
                        })
                        .addOnFailureListener(new com.google.android.gms.tasks.OnFailureListener() {
                            @Override
                            public void onFailure(Exception e) {
                                bitmap.recycle();
                                Log.e(TAG, "OCR recognition failed", e);
                                showOsdMessage(I18n.isSpanish(ButtonMappingService.this) ? "Error en reconocimiento OCR" : "OCR recognition error");
                            }
                        });
            }
        } catch (Exception e) {
            Log.e(TAG, "Error starting OCR", e);
            bitmap.recycle();
        }
    }

    private void handleClassicOcrSuccess(Text visionText, int srcLangIdx) {
        if (visionText == null || visionText.getTextBlocks().isEmpty()) {
            showOsdMessage(I18n.isSpanish(ButtonMappingService.this) ? "🔍 No se detectó texto en pantalla" : "🔍 No text detected on screen");
            return;
        }

        final List<TranslatedBlock> rawBlocks = new ArrayList<>();
        int koreanCount = 0;
        int japaneseCount = 0;
        int chineseCount = 0;

        for (Text.TextBlock textBlock : visionText.getTextBlocks()) {
            for (Text.Line line : textBlock.getLines()) {
                String txt = line.getText();
                Rect box = line.getBoundingBox();
                if (txt != null && box != null) {
                    String trimmed = txt.trim();
                    if (!isTranslatableBlock(trimmed, srcLangIdx)) continue;
                    if (box.left < 130 && box.width() < 180) continue; // Skip sidebar navigation

                    if (containsJapaneseKana(trimmed)) japaneseCount++;
                    else if (containsKorean(trimmed)) koreanCount++;
                    else if (containsChineseHanzi(trimmed)) chineseCount++;

                    rawBlocks.add(new TranslatedBlock(box, trimmed));
                }
            }
        }

        if (rawBlocks.isEmpty()) {
            showOsdMessage(I18n.isSpanish(ButtonMappingService.this) ? "🔍 No se detectó texto extranjero para traducir" : "🔍 No foreign text detected to translate");
            return;
        }

        List<TranslatedBlock> mergedBlocks = mergeAndDeduplicateBlocks(rawBlocks);

        SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
        int targetLangIdx = prefs.getInt("translate_target_lang_idx", 0);
        String targetLangCode = targetLangIdx == 0 ? TranslateLanguage.SPANISH : TranslateLanguage.ENGLISH;
        String targetLangName = targetLangIdx == 0 ? "Español" : "English";

        String detectedLangCode = TranslateLanguage.JAPANESE;
        if (srcLangIdx == 1) detectedLangCode = TranslateLanguage.KOREAN;
        else if (srcLangIdx == 2) detectedLangCode = TranslateLanguage.JAPANESE;
        else if (srcLangIdx == 3) detectedLangCode = TranslateLanguage.CHINESE;
        else if (srcLangIdx == 4) detectedLangCode = TranslateLanguage.ENGLISH;
        else {
            if (koreanCount > 0 && koreanCount >= japaneseCount) detectedLangCode = TranslateLanguage.KOREAN;
            else if (japaneseCount > 0) detectedLangCode = TranslateLanguage.JAPANESE;
            else if (chineseCount > 0) detectedLangCode = TranslateLanguage.CHINESE;
            else detectedLangCode = TranslateLanguage.JAPANESE;
        }

        translateClassicBlocks(mergedBlocks, detectedLangCode, targetLangCode, targetLangName);
    }

    private void translateClassicBlocks(final List<TranslatedBlock> blocks, final String srcLangCode, final String targetLangCode, final String targetLangName) {
        String srcName = new Locale(srcLangCode).getDisplayLanguage(new Locale("es", "ES"));
        if (srcName == null || srcName.isEmpty() || srcName.equals(srcLangCode)) {
            if ("ko".equals(srcLangCode)) srcName = "Coreano";
            else if ("ja".equals(srcLangCode)) srcName = "Japonés";
            else if ("zh".equals(srcLangCode)) srcName = "Chino";
            else if ("fr".equals(srcLangCode)) srcName = "Francés";
            else if ("pt".equals(srcLangCode)) srcName = "Portugués";
            else if ("en".equals(srcLangCode)) srcName = "Inglés";
            else srcName = srcLangCode.toUpperCase(Locale.ROOT);
        } else {
            srcName = Character.toUpperCase(srcName.charAt(0)) + srcName.substring(1);
        }
        final String finalSrcName = srcName;

        TranslatorOptions options = new TranslatorOptions.Builder()
                .setSourceLanguage(srcLangCode)
                .setTargetLanguage(targetLangCode)
                .build();

        final Translator translator = Translation.getClient(options);
        com.google.mlkit.common.model.DownloadConditions conditions = new com.google.mlkit.common.model.DownloadConditions.Builder().build();

        final int total = blocks.size();
        final int[] completedCount = {0};

        translator.downloadModelIfNeeded(conditions)
                .addOnSuccessListener(new com.google.android.gms.tasks.OnSuccessListener<Void>() {
                    @Override
                    public void onSuccess(Void unused) {
                        for (final TranslatedBlock block : blocks) {
                            translator.translate(block.originalText)
                                    .addOnSuccessListener(new com.google.android.gms.tasks.OnSuccessListener<String>() {
                                        @Override
                                        public void onSuccess(String translated) {
                                            block.translatedText = translated;
                                            completedCount[0]++;
                                            if (completedCount[0] == total) {
                                                showTranslationOverlay(blocks, finalSrcName, targetLangName);
                                            }
                                        }
                                    })
                                    .addOnFailureListener(new com.google.android.gms.tasks.OnFailureListener() {
                                        @Override
                                        public void onFailure(Exception e) {
                                            completedCount[0]++;
                                            if (completedCount[0] == total) {
                                                showTranslationOverlay(blocks, finalSrcName, targetLangName);
                                            }
                                        }
                                    });
                        }
                    }
                })
                .addOnFailureListener(new com.google.android.gms.tasks.OnFailureListener() {
                    @Override
                    public void onFailure(Exception e) {
                        Log.e(TAG, "Failed to download translation model", e);
                        showOsdMessage((I18n.isSpanish(ButtonMappingService.this) ? "Error al cargar modelo de " : "Failed to load model for ") + finalSrcName);
                    }
                });
    }

    private void handleMultiOcrSuccess(Text textJa, Text textKo, int srcLangIdx) {
        final List<TranslatedBlock> rawBlocks = new ArrayList<>();

        if (textJa != null) {
            for (Text.TextBlock textBlock : textJa.getTextBlocks()) {
                for (Text.Line line : textBlock.getLines()) {
                    String txt = line.getText();
                    Rect box = line.getBoundingBox();
                    if (txt != null && box != null) {
                        String trimmed = txt.trim();
                        if (!isTranslatableBlock(trimmed, srcLangIdx)) continue;
                        if (box.left < 130 && box.width() < 180) continue;
                        if (containsKorean(trimmed)) continue;

                        if (containsJapaneseKana(trimmed)) {
                            rawBlocks.add(new TranslatedBlock(box, trimmed, TranslateLanguage.JAPANESE));
                        } else if (containsChineseHanzi(trimmed)) {
                            rawBlocks.add(new TranslatedBlock(box, trimmed, TranslateLanguage.CHINESE));
                        } else if (containsCyrillic(trimmed)) {
                            rawBlocks.add(new TranslatedBlock(box, trimmed, TranslateLanguage.RUSSIAN));
                        }
                    }
                }
            }
        }

        if (textKo != null) {
            for (Text.TextBlock textBlock : textKo.getTextBlocks()) {
                for (Text.Line line : textBlock.getLines()) {
                    String txt = line.getText();
                    Rect box = line.getBoundingBox();
                    if (txt != null && box != null) {
                        String trimmed = txt.trim();
                        if (!isTranslatableBlock(trimmed, srcLangIdx)) continue;
                        if (box.left < 130 && box.width() < 180) continue;
                        if (containsKorean(trimmed)) {
                            rawBlocks.add(new TranslatedBlock(box, trimmed, TranslateLanguage.KOREAN));
                        }
                    }
                }
            }
        }

        if (rawBlocks.isEmpty()) {
            showOsdMessage(I18n.isSpanish(ButtonMappingService.this) ? "🔍 No se detectó texto extranjero para traducir" : "🔍 No foreign text detected to translate");
            return;
        }

        List<TranslatedBlock> mergedBlocks = mergeAndDeduplicateBlocks(rawBlocks);

        SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
        int targetLangIdx = prefs.getInt("translate_target_lang_idx", 0);
        String targetLangCode = targetLangIdx == 0 ? TranslateLanguage.SPANISH : TranslateLanguage.ENGLISH;
        String targetLangName = targetLangIdx == 0 ? "Español" : "English";

        translateMultiLanguageBlocks(mergedBlocks, targetLangCode, targetLangName);
    }

    private void translateMultiLanguageBlocks(final List<TranslatedBlock> blocks, final String targetLangCode, final String targetLangName) {
        if (blocks == null || blocks.isEmpty()) return;

        final Map<String, List<TranslatedBlock>> langGroups = new HashMap<>();
        for (TranslatedBlock b : blocks) {
            String src = b.sourceLanguageCode != null ? b.sourceLanguageCode : TranslateLanguage.JAPANESE;
            if (!langGroups.containsKey(src)) {
                langGroups.put(src, new ArrayList<TranslatedBlock>());
            }
            langGroups.get(src).add(b);
        }

        final int totalBlocks = blocks.size();
        final int[] completedBlocks = {0};

        for (Map.Entry<String, List<TranslatedBlock>> entry : langGroups.entrySet()) {
            final String srcLang = entry.getKey();
            final List<TranslatedBlock> groupBlocks = entry.getValue();

            TranslatorOptions options = new TranslatorOptions.Builder()
                    .setSourceLanguage(srcLang)
                    .setTargetLanguage(targetLangCode)
                    .build();

            final Translator translator = Translation.getClient(options);
            com.google.mlkit.common.model.DownloadConditions conditions = new com.google.mlkit.common.model.DownloadConditions.Builder().build();

            translator.downloadModelIfNeeded(conditions)
                    .addOnSuccessListener(new com.google.android.gms.tasks.OnSuccessListener<Void>() {
                        @Override
                        public void onSuccess(Void unused) {
                            for (final TranslatedBlock block : groupBlocks) {
                                translator.translate(block.originalText)
                                        .addOnSuccessListener(new com.google.android.gms.tasks.OnSuccessListener<String>() {
                                             @Override
                                             public void onSuccess(String translated) {
                                                 block.translatedText = translated;
                                                 completedBlocks[0]++;
                                                 if (completedBlocks[0] == totalBlocks) {
                                                     showTranslationOverlay(blocks, "Auto", targetLangName);
                                                 }
                                             }
                                         })
                                        .addOnFailureListener(new com.google.android.gms.tasks.OnFailureListener() {
                                             @Override
                                             public void onFailure(Exception e) {
                                                 completedBlocks[0]++;
                                                 if (completedBlocks[0] == totalBlocks) {
                                                     showTranslationOverlay(blocks, "Auto", targetLangName);
                                                 }
                                             }
                                         });
                            }
                        }
                    })
                    .addOnFailureListener(new com.google.android.gms.tasks.OnFailureListener() {
                        @Override
                        public void onFailure(Exception e) {
                            Log.e(TAG, "Failed downloading translation model for " + srcLang, e);
                            for (TranslatedBlock b : groupBlocks) {
                                completedBlocks[0]++;
                            }
                            if (completedBlocks[0] == totalBlocks) {
                                showTranslationOverlay(blocks, "Auto", targetLangName);
                            }
                        }
                    });
        }
    }

    private void showTranslationOverlay(final List<TranslatedBlock> blocks, final String srcLangName, final String targetLangName) {
        handler.post(new Runnable() {
            @Override
            public void run() {
                try {
                    dismissTranslationOverlay();
                    WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
                    if (wm == null) return;

                    SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
                    int alphaPct = prefs.getInt("translate_bg_alpha_pct", 85);
                    int textSizeSp = prefs.getInt("translate_text_size_sp", 14);
                    boolean showTopBar = prefs.getBoolean("translate_show_top_bar", false);

                    float density = getResources().getDisplayMetrics().density;
                    int padPx = Math.round(8 * density);
                    int bgAlpha = Math.round((alphaPct / 100f) * 255);

                    android.widget.FrameLayout root = new android.widget.FrameLayout(ButtonMappingService.this);
                    root.setFocusable(true);
                    root.setClickable(true);

                    root.setBackgroundColor(Color.argb(50, 0, 0, 0));

                    if (showTopBar) {
                        TextView bottomPill = new TextView(ButtonMappingService.this);
                        bottomPill.setText("✨ Google Lens  ➔  " + targetLangName + "   [ OK: Reanudar  |  Atrás: Cerrar ]");
                        bottomPill.setTextColor(0xFFFFFFFF);
                        bottomPill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                        bottomPill.setTypeface(Typeface.DEFAULT_BOLD);
                        bottomPill.setGravity(Gravity.CENTER);
                        bottomPill.setPadding(Math.round(20 * density), Math.round(10 * density), Math.round(20 * density), Math.round(10 * density));

                        android.graphics.drawable.GradientDrawable pillBg = new android.graphics.drawable.GradientDrawable();
                        pillBg.setColor(Color.argb(235, 18, 22, 30));
                        pillBg.setCornerRadius(22 * density);
                        pillBg.setStroke(Math.round(1.5f * density), 0xFF81D4FA);
                        bottomPill.setBackground(pillBg);

                        android.widget.FrameLayout.LayoutParams lpBottom = new android.widget.FrameLayout.LayoutParams(
                                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT
                        );
                        lpBottom.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
                        lpBottom.bottomMargin = Math.round(28 * density);
                        root.addView(bottomPill, lpBottom);
                    }

                    for (TranslatedBlock block : blocks) {
                        Rect box = block.box;
                        if (box == null || block.translatedText == null || block.translatedText.trim().isEmpty()) continue;

                        int length = block.translatedText.length();
                        float finalSizeSp = textSizeSp;
                        if (length > 35 && finalSizeSp > 12) {
                            finalSizeSp = 12;
                        }
                        if (length > 65 && finalSizeSp > 11) {
                            finalSizeSp = 11;
                        }

                        TextView blockTv = new TextView(ButtonMappingService.this);
                        blockTv.setText(block.translatedText);
                        blockTv.setTextColor(0xFFFFFFFF);
                        blockTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, finalSizeSp);
                        blockTv.setTypeface(Typeface.DEFAULT_BOLD);
                        blockTv.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                        blockTv.setShadowLayer(3f, 0f, 1f, 0xFF000000);
                        blockTv.setPadding(padPx, Math.round(4 * density), padPx, Math.round(4 * density));
                        blockTv.setLineSpacing(0, 1.15f);

                        android.graphics.drawable.GradientDrawable blockBg = new android.graphics.drawable.GradientDrawable();
                        blockBg.setColor(Color.argb(bgAlpha, 14, 18, 26));
                        blockBg.setCornerRadius(6 * density);
                        blockBg.setStroke(Math.round(1f * density), Color.argb(60, 255, 255, 255));
                        blockTv.setBackground(blockBg);

                        int minW = Math.round(50 * density);
                        int minH = Math.round(24 * density);
                        int targetW = Math.max(box.width() + padPx * 2, minW);
                        int targetH = Math.max(box.height() + padPx, minH);

                        android.widget.FrameLayout.LayoutParams lpBlock = new android.widget.FrameLayout.LayoutParams(targetW, targetH);
                        lpBlock.leftMargin = Math.max(0, box.left - padPx);
                        lpBlock.topMargin = Math.max(0, box.top - Math.round(2 * density));
                        root.addView(blockTv, lpBlock);
                    }

                    WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                            WindowManager.LayoutParams.MATCH_PARENT,
                            WindowManager.LayoutParams.MATCH_PARENT,
                            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                                    | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                                    | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
                            PixelFormat.TRANSLUCENT
                    );

                    wm.addView(root, params);
                    translationOverlayView = root;
                    isTranslationOverlayActive = true;
                    Log.d(TAG, "Translation overlay displayed with " + blocks.size() + " blocks.");
                } catch (Exception e) {
                    Log.e(TAG, "Error showing translation overlay", e);
                }
            }
        });
    }

    // ── Remote LAN HTTP API Helpers ──────────────────────────────────────────

    public synchronized void startOrUpdateRemoteApiServer() {
        if (!RemoteApiManager.isEnabled(this)) {
            stopRemoteApiServer();
            return;
        }
        int targetPort = RemoteApiManager.getPort(this);
        if (omniHttpServer != null && omniHttpServer.isRunning() && omniHttpServer.getPort() == targetPort) {
            return;
        }
        stopRemoteApiServer();
        omniHttpServer = new OmniHttpServer(this, targetPort);
        omniHttpServer.start();
    }

    public synchronized void stopRemoteApiServer() {
        if (omniHttpServer != null) {
            omniHttpServer.stop();
            omniHttpServer = null;
        }
    }

    private void runOnServiceThreadSync(final Runnable task) {
        if (Looper.myLooper() == handler.getLooper()) {
            task.run();
            return;
        }
        final CountDownLatch latch = new CountDownLatch(1);
        handler.post(() -> {
            try {
                task.run();
            } finally {
                latch.countDown();
            }
        });
        try {
            latch.await(2500, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }

    public JSONObject applyUnifiedBrightnessRemote(int pct, Boolean enabled, Integer modeOverride, boolean showHud) {
        final String[] appliedModeOut = {"dimmer"};
        runOnServiceThreadSync(() -> {
            if (modeOverride != null) {
                RemoteApiManager.setBrightnessMode(this, modeOverride);
            }
            int mode = RemoteApiManager.getBrightnessMode(this);
            if (enabled != null && !enabled) {
                hideDimmerOverlay();
                appliedModeOut[0] = "disabled";
                return;
            }
            SharedPreferences prefs = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
            int targetPct = pct >= 0 ? Math.max(0, Math.min(100, pct)) : prefs.getInt("dimmer_brightness_pct", 50);
            if (mode == RemoteApiManager.BRIGHTNESS_MODE_SYSTEM) {
                boolean hwOk = RemoteApiManager.setSystemBrightnessPct(this, Math.max(1, targetPct));
                if (hwOk) {
                    prefs.edit().putInt("dimmer_brightness_pct", targetPct).putFloat("dimmer_brightness_pct_float", (float) targetPct).apply();
                    if (isDimmerActive) hideDimmerOverlay();
                    appliedModeOut[0] = "system";
                } else {
                    setDimmerBrightness(targetPct);
                    appliedModeOut[0] = "dimmer_fallback";
                }
            } else if (mode == RemoteApiManager.BRIGHTNESS_MODE_BOTH) {
                boolean hwOk = RemoteApiManager.setSystemBrightnessPct(this, Math.max(1, targetPct));
                setDimmerBrightness(targetPct);
                appliedModeOut[0] = hwOk ? "both" : "dimmer";
            } else {
                setDimmerBrightness(targetPct);
                appliedModeOut[0] = "dimmer";
            }
            if (showHud) {
                showBrightnessHud(targetPct, 1, 1);
            }
        });
        JSONObject state = buildRemoteStateJson();
        try {
            state.put("ok", true);
            state.put("appliedMode", appliedModeOut[0]);
        } catch (Exception ignored) {
        }
        return state;
    }

    public JSONObject applyBlueLightRemote(int pct, Boolean enabled) {
        runOnServiceThreadSync(() -> {
            if (enabled != null && !enabled) {
                setBlueLightPct(0);
            } else if (pct >= 0) {
                setBlueLightPct(Math.max(0, Math.min(800, pct)));
            } else if (enabled != null && enabled) {
                SharedPreferences op = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
                int lastPct = op.getInt("blue_light_pct", 300);
                if (lastPct <= 0) lastPct = 300;
                setBlueLightPct(lastPct);
            } else {
                toggleBlueLight();
            }
        });
        JSONObject state = buildRemoteStateJson();
        try {
            state.put("ok", true);
        } catch (Exception ignored) {
        }
        return state;
    }

    public JSONObject executeRemoteAction(String action, JSONObject body) {
        final JSONObject res = new JSONObject();
        final String[] methodOut = {null};
        final boolean[] recognized = {true};
        runOnServiceThreadSync(() -> {
            SharedPreferences op = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
            switch (action) {
                case "dictate_text":
                    startVoiceDictation();
                    break;
                case "toggle_subtitles":
                    methodOut[0] = toggleSubtitlesWithMethod();
                    break;
                case "toggle_dimmer":
                    toggleDimmer();
                    break;
                case "dimmer_on":
                    if (!isDimmerActive) showDimmerOverlay();
                    break;
                case "dimmer_off":
                    if (isDimmerActive) hideDimmerOverlay();
                    break;
                case "cycle_brightness":
                    cycleBrightness();
                    break;
                case "cycle_brightness_reverse":
                    cycleBrightnessReverse();
                    break;
                case "brightness_up":
                    adjustBrightness(10);
                    break;
                case "brightness_down":
                    adjustBrightness(-10);
                    break;
                case "show_brightness_slider":
                    showQuickBrightnessSlider();
                    break;
                case "toggle_blue_light":
                    toggleBlueLight();
                    break;
                case "blue_light_on":
                    if (!isBlueLightActive) toggleBlueLight();
                    break;
                case "blue_light_off":
                    if (isBlueLightActive) setBlueLightPct(0);
                    break;
                case "toggle_grayscale":
                    ToggleUtils.toggleGrayscale(getApplicationContext());
                    break;
                case "grayscale_on":
                    ToggleUtils.setGrayscale(getApplicationContext(), true);
                    break;
                case "grayscale_off":
                    ToggleUtils.setGrayscale(getApplicationContext(), false);
                    break;
                case "toggle_cine_mode":
                    op.edit().putBoolean(KEY_CINE_MODE, !op.getBoolean(KEY_CINE_MODE, false)).apply();
                    toggleCineMode();
                    break;
                case "black_screen":
                    if (isBlackScreenActive) dismissBlackScreen();
                    else showBlackScreen();
                    break;
                case "pause_screen_off":
                    pauseMediaAndBlackScreen();
                    break;
                case "toggle_clock":
                    toggleClock();
                    break;
                case "toggle_still_watching":
                    toggleStillWatching();
                    break;
                case "toggle_night_schedule":
                    op.edit().putBoolean(KEY_NIGHT_SCHEDULE, !op.getBoolean(KEY_NIGHT_SCHEDULE, false)).apply();
                    checkAndApplyNightSchedule();
                    break;
                case "toggle_oled_saver":
                    op.edit().putBoolean(KEY_OLED_SAVER, !op.getBoolean(KEY_OLED_SAVER, false)).apply();
                    updateOledSaver();
                    break;
                case "toggle_mindful_delay":
                    op.edit().putBoolean(KEY_MINDFUL_DELAY, !op.getBoolean(KEY_MINDFUL_DELAY, false)).apply();
                    break;
                case "toggle_adb_wifi":
                    toggleAdbWifiDebug();
                    break;
                case "adb_wifi_on":
                    if (!ToggleUtils.isAdbWifiEnabled(getApplicationContext())) toggleAdbWifiDebug();
                    break;
                case "adb_wifi_off":
                    if (ToggleUtils.isAdbWifiEnabled(getApplicationContext())) toggleAdbWifiDebug();
                    break;
                case "open_ai_summary":
                    openAiSummary();
                    break;
                case "query_ai_summary": {
                    String q = body != null ? body.optString("query", "").trim() : "";
                    if (!q.isEmpty()) {
                        com.nitsutech.omnitv.ai.AiSummaryOverlay.getInstance().executeCustomQuery(this, q);
                    } else {
                        openAiSummary();
                    }
                    break;
                }
                case "translate_screen":
                    triggerScreenTranslation();
                    break;
                case "open_text_translator":
                    openTextTranslator();
                    break;
                case "toggle_vot":
                    toggleVotDubbing();
                    break;
                case "frame_step": {
                    int steps = body != null ? body.optInt("steps", 1) : 1;
                    handleRapidFrameStep(steps >= 0 ? 1 : -1);
                    break;
                }
                case "toggle_frame_hud":
                    toggleFrameStepHud();
                    break;
                case "toggle_speed":
                    togglePlaybackSpeed();
                    break;
                case "skip_prev":
                    skipToPreviousVideo();
                    break;
                case "skip_next":
                    skipToNextVideo();
                    break;
                case "play_pause":
                    toggleMediaPlayback();
                    break;
                case "open_quick_menu":
                    openQuickMenu();
                    break;
                case "system_info":
                    showSystemInfoOverlay();
                    break;
                case "open_settings":
                    openSystemSettings();
                    break;
                case "open_bluetooth":
                    openBluetoothSettings();
                    break;
                case "open_dev_options":
                    openDeveloperOptions();
                    break;
                case "open_google_home":
                    openGoogleHome();
                    break;
                case "recents":
                    performGlobalAction(GLOBAL_ACTION_RECENTS);
                    break;
                case "reboot":
                    rebootDevice();
                    break;
                case "show_osd": {
                    String msg = body != null ? body.optString("message", "").trim() : "";
                    if (!msg.isEmpty()) showOsdMessage(msg);
                    break;
                }
                case "test_still_watching_beep":
                    playStillWatchingBeep();
                    break;
                case "test_mindful_delay":
                    showMindfulDelayOverlay("YouTube (Test)", "test", 10);
                    break;
                case "test_brightness_hud":
                    handleAction("ACTION_SHOW_BRIGHTNESS_HUD", null);
                    break;
                case "test_vot_voice":
                    com.nitsutech.omnitv.vot.VotManager.getInstance(this).testVoiceAndDucking();
                    break;
                case "clear_mindful_sessions":
                    authorizedSessions.clear();
                    break;
                case "launch_smarttube":
                    launchSmartTube();
                    break;
                case "launch_app": {
                    String pkg = body != null ? body.optString("packageName", "").trim() : "";
                    if (pkg.contains("smarttube") || "com.teamsmart.videomanager.tv".equals(pkg)) {
                        launchSmartTube();
                    } else if (!pkg.isEmpty()) {
                        Intent launch = getPackageManager().getLeanbackLaunchIntentForPackage(pkg);
                        if (launch == null) {
                            launch = getPackageManager().getLaunchIntentForPackage(pkg);
                        }
                        if (launch != null) {
                            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                            startActivity(launch);
                        } else {
                            recognized[0] = false;
                        }
                    } else {
                        recognized[0] = false;
                    }
                    break;
                }
                case "find_my_remote": {
                    boolean activate = body == null || body.optBoolean("activate", true);
                    RemoteFinderHelper.TriggerResult fr = RemoteFinderHelper.trigger(this, activate);
                    if (fr.ok) {
                        methodOut[0] = "ble_gatt";
                    } else {
                        recognized[0] = false;
                        methodOut[0] = fr.error;
                    }
                    break;
                }
                case "toggle_find_my_remote": {
                    boolean nextActivate = !RemoteFinderHelper.isRinging();
                    RemoteFinderHelper.TriggerResult fr = RemoteFinderHelper.trigger(this, nextActivate);
                    if (fr.ok) {
                        methodOut[0] = "ble_gatt";
                    } else {
                        recognized[0] = false;
                        methodOut[0] = fr.error;
                    }
                    break;
                }
                case "stop_find_my_remote": {
                    RemoteFinderHelper.TriggerResult fr = RemoteFinderHelper.trigger(this, false);
                    if (fr.ok) {
                        methodOut[0] = "ble_gatt";
                    } else {
                        recognized[0] = false;
                        methodOut[0] = fr.error;
                    }
                    break;
                }
                default:
                    recognized[0] = false;
                    break;
            }
        });
        try {
            if (!recognized[0]) {
                res.put("ok", false);
                res.put("error", methodOut[0] != null ? methodOut[0] : "UNKNOWN_ACTION");
                return res;
            }
            JSONObject state = buildRemoteStateJson();
            state.put("ok", true);
            state.put("action", action);
            if (methodOut[0] != null) {
                state.put("method", methodOut[0]);
            }
            return state;
        } catch (Exception ignored) {
        }
        return res;
    }

    public JSONObject buildRemoteStateJson() {
        JSONObject obj = new JSONObject();
        try {
            SharedPreferences op = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
            SharedPreferences tp = getSharedPreferences(SleepTimerService.PREFS_NAME, MODE_PRIVATE);

            obj.put("ok", true);
            obj.put("model", Build.MODEL != null ? Build.MODEL : "Android TV");
            obj.put("device", Build.DEVICE != null ? Build.DEVICE : "");
            obj.put("remoteFinderSupported", RemoteFinderHelper.isSupported(this));
            obj.put("remoteFinderRinging", RemoteFinderHelper.isRinging());
            obj.put("androidVersion", Build.VERSION.RELEASE != null ? Build.VERSION.RELEASE : "");
            obj.put("sdk", Build.VERSION.SDK_INT);
            obj.put("ip", ToggleUtils.getLocalIpAddress(this));
            obj.put("port", RemoteApiManager.getPort(this));
            obj.put("foregroundPackage", RemoteApiManager.getForegroundPackage());

            obj.put("brightnessMode", RemoteApiManager.getBrightnessMode(this));
            obj.put("canWriteSystemSettings", RemoteApiManager.canWriteSystemBrightness(this));
            obj.put("systemBrightnessPct", RemoteApiManager.getSystemBrightnessPct(this));
            obj.put("dimmerEnabled", op.getBoolean(KEY_DIMMER, false) || isDimmerActive);
            obj.put("dimmerPct", op.getInt("dimmer_brightness_pct", 50));
            obj.put("brightnessLevels", op.getString("brightness_levels_list", "80,50,20"));

            int blPct = op.getInt("blue_light_pct", 50);
            obj.put("blueLightEnabled", op.getBoolean(KEY_BLUE_LIGHT, false) || isBlueLightActive);
            obj.put("blueLightPct", blPct);
            obj.put("blueLightDisplayPct", Math.round(blPct) / 10.0);

            obj.put("grayscaleEnabled", ToggleUtils.isGrayscaleEnabled(this));
            obj.put("cineModeEnabled", op.getBoolean(KEY_CINE_MODE, false));
            obj.put("blackScreenActive", isBlackScreenActive);
            obj.put("clockEnabled", op.getBoolean(KEY_CLOCK, false) || isClockActive);
            obj.put("oledSaverEnabled", op.getBoolean(KEY_OLED_SAVER, false));
            obj.put("oledMinutes", op.getInt(KEY_OLED_MINUTES, 5));
            obj.put("oledMode", op.getInt(KEY_OLED_MODE, 0));
            obj.put("nightScheduleEnabled", op.getBoolean(KEY_NIGHT_SCHEDULE, false));
            obj.put("nightStart", op.getInt(KEY_NIGHT_START, 22));
            obj.put("nightEnd", op.getInt(KEY_NIGHT_END, 7));
            obj.put("nightBlueLight", op.getInt(KEY_NIGHT_BLUE_LIGHT, 40));
            obj.put("nightDimmer", op.getInt(KEY_NIGHT_DIMMER, 50));
            obj.put("autoBrightnessEnabled", AutoBrightnessSchedule.isGlobalEnabled(op));
            obj.put("stillWatchingEnabled", op.getBoolean(KEY_STILL_WATCHING, false));
            obj.put("stillWatchingIntervalMin", op.getInt(KEY_STILL_WATCHING_INTERVAL, 60));
            obj.put("mindfulDelayEnabled", op.getBoolean(KEY_MINDFUL_DELAY, false));
            obj.put("mindfulDelaySeconds", op.getInt("mindful_delay_seconds", 60));

            long endTime = tp.getLong(SleepTimerService.KEY_END_TIME, 0L);
            long remMs = endTime - System.currentTimeMillis();
            obj.put("sleepTimerRemainingSec", (endTime > 0 && remMs > 0) ? (int) (remMs / 1000L) : 0);
            obj.put("scheduledSleepSummary", ScheduledSleepReceiver.getActiveAlarmsSummary(this));

            boolean adbOn = ToggleUtils.isAdbWifiEnabled(this);
            obj.put("adbWifiEnabled", adbOn);
            String adbEndpoint = adbOn ? ToggleUtils.getCachedAdbWifiEndpoint(this) : "";
            obj.put("adbWifiEndpoint", adbEndpoint != null ? adbEndpoint : "");

            obj.put("votEnabled", op.getBoolean(com.nitsutech.omnitv.vot.VotManager.KEY_VOT_ENABLED, false));
            obj.put("votSourceLang", op.getString(com.nitsutech.omnitv.vot.VotManager.KEY_VOT_SOURCE_LANG, "auto"));
            obj.put("votTargetLang", op.getString(com.nitsutech.omnitv.vot.VotManager.KEY_VOT_TARGET_LANG, "es"));
            obj.put("votSpeechRate", op.getFloat(com.nitsutech.omnitv.vot.VotManager.KEY_VOT_SPEECH_RATE, 2.0f));
            obj.put("votDuckingMode", op.getInt(com.nitsutech.omnitv.vot.VotManager.KEY_VOT_DUCKING_MODE, 0));

            int aiProvider = op.getInt(com.nitsutech.omnitv.ai.AiSummaryEngine.KEY_AI_PROVIDER, 0);
            obj.put("aiProvider", aiProvider);
            String aiModel = aiProvider == 0
                    ? op.getString(com.nitsutech.omnitv.ai.AiSummaryEngine.KEY_GEMINI_MODEL, com.nitsutech.omnitv.ai.AiSummaryEngine.DEFAULT_GEMINI_MODEL)
                    : op.getString(com.nitsutech.omnitv.ai.AiSummaryEngine.KEY_OPENROUTER_MODEL, com.nitsutech.omnitv.ai.AiSummaryEngine.DEFAULT_OPENROUTER_MODEL);
            obj.put("aiModel", aiModel);
            obj.put("aiGeminiKeySet", !op.getString(com.nitsutech.omnitv.ai.AiSummaryEngine.KEY_GEMINI_KEY, "").trim().isEmpty());
            obj.put("aiOpenRouterKeySet", !op.getString(com.nitsutech.omnitv.ai.AiSummaryEngine.KEY_OPENROUTER_KEY, "").trim().isEmpty());
            obj.put("language", I18n.getLanguage(this));
        } catch (Exception e) {
            Log.e(TAG, "Error building remote state json", e);
        }
        return obj;
    }

    public JSONObject buildRemoteConfigJson() {
        JSONObject obj = buildRemoteStateJson();
        try {
            SharedPreferences op = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
            SharedPreferences cp = getSharedPreferences("cine_prefs", MODE_PRIVATE);
            obj.put("cineBlueLight", cp.getBoolean("cine_blue_light", true));
            obj.put("cineDimmer", cp.getBoolean("cine_dimmer", false));
            obj.put("cineTimerMin", cp.getInt("cine_timer", 0));

            JSONObject cinePrefs = new JSONObject();
            cinePrefs.put("cine_blue_light", cp.getBoolean("cine_blue_light", true));
            cinePrefs.put("cine_dimmer", cp.getBoolean("cine_dimmer", false));
            cinePrefs.put("cine_timer", cp.getInt("cine_timer", 0));
            obj.put("cinePrefs", cinePrefs);

            JSONObject prefsObj = new JSONObject();
            for (Map.Entry<String, ?> entry : op.getAll().entrySet()) {
                String k = entry.getKey();
                if (k == null) continue;
                if ("ai_gemini_key".equals(k) || "vot_openrouter_key".equals(k)
                        || RemoteApiManager.KEY_TOKEN.equals(k)
                        || k.startsWith("cached_")) {
                    continue;
                }
                Object v = entry.getValue();
                if (v instanceof Boolean || v instanceof Integer || v instanceof Long
                        || v instanceof Float || v instanceof Double || v instanceof String) {
                    prefsObj.put(k, v);
                }
            }
            if (!prefsObj.has("dictation_language_idx")) prefsObj.put("dictation_language_idx", 1);
            if (!prefsObj.has("dictation_replace_existing")) prefsObj.put("dictation_replace_existing", true);
            obj.put("prefs", prefsObj);

            JSONArray autoArr = new JSONArray();
            for (AutoBrightnessSchedule rule : AutoBrightnessSchedule.loadSchedules(op)) {
                JSONObject r = new JSONObject();
                r.put("id", rule.id);
                r.put("enabled", rule.enabled);
                r.put("startMinutes", rule.startMinutes);
                r.put("endMinutes", rule.endMinutes);
                r.put("useFirstLevel", rule.useFirstLevel);
                r.put("brightnessPct", rule.brightnessPct);
                autoArr.put(r);
            }
            obj.put("autoBrightnessSchedules", autoArr);

            JSONArray alarmArr = new JSONArray();
            for (ScheduledSleepReceiver.SleepAlarm alarm : ScheduledSleepReceiver.loadAlarms(this)) {
                alarmArr.put(alarm.toJson());
            }
            obj.put("scheduledSleepAlarms", alarmArr);
            obj.put("scheduledSleepPromptSec", op.getInt("scheduled_sleep_prompt_sec", 60));

            JSONArray actionsArr = new JSONArray();
            String[] actionNames = I18n.getActionNames(this);
            if (actionNames != null) {
                for (String name : actionNames) {
                    actionsArr.put(name);
                }
            }
            obj.put("actionNames", actionsArr);
            obj.put("hasAiGeminiKey", !op.getString(com.nitsutech.omnitv.ai.AiSummaryEngine.KEY_GEMINI_KEY, "").trim().isEmpty());
            obj.put("hasAiOpenRouterKey", !op.getString(com.nitsutech.omnitv.ai.AiSummaryEngine.KEY_OPENROUTER_KEY, "").trim().isEmpty());
        } catch (Exception e) {
            Log.e(TAG, "Error building remote config json", e);
        }
        return obj;
    }

    public JSONObject applyRemoteConfigJson(JSONObject cfg) {
        if (cfg != null) {
            runOnServiceThreadSync(() -> {
                SharedPreferences op = getSharedPreferences(OVERLAY_PREFS, MODE_PRIVATE);
                SharedPreferences.Editor ed = op.edit();

                JSONObject rawPrefs = cfg.optJSONObject("prefs");
                boolean touchedClock = false;
                boolean touchedNight = false;
                boolean touchedOled = false;
                boolean touchedStill = false;
                boolean touchedVot = false;
                boolean touchedCombos = false;
                boolean touchedSleep = false;

                if (rawPrefs != null) {
                    java.util.Iterator<String> keys = rawPrefs.keys();
                    while (keys.hasNext()) {
                        String k = keys.next();
                        if (k == null || RemoteApiManager.KEY_TOKEN.equals(k)
                                || "ai_gemini_key".equals(k) || "vot_openrouter_key".equals(k)) {
                            continue;
                        }
                        Object val = rawPrefs.opt(k);
                        if (val instanceof Boolean) {
                            ed.putBoolean(k, (Boolean) val);
                        } else if (val instanceof Number) {
                            if (k.endsWith("_float") || "vot_speech_rate".equals(k) || "vot_tts_volume".equals(k)) {
                                ed.putFloat(k, ((Number) val).floatValue());
                            } else {
                                ed.putInt(k, ((Number) val).intValue());
                            }
                        } else if (val instanceof String) {
                            ed.putString(k, (String) val);
                        }
                        if (k.startsWith("clock_") || KEY_CLOCK.equals(k)) touchedClock = true;
                        if (k.startsWith("night_")) touchedNight = true;
                        if (k.startsWith("oled_")) touchedOled = true;
                        if (k.startsWith("still_watching")) touchedStill = true;
                        if (k.startsWith("vot_")) touchedVot = true;
                        if (k.startsWith("btn_combos") || k.startsWith("combo_") || k.startsWith("btn_")) touchedCombos = true;
                        if (k.startsWith("scheduled_sleep")) touchedSleep = true;
                    }
                }

                if (cfg.has("aiGeminiKey")) {
                    String gKey = cfg.optString("aiGeminiKey", "").trim();
                    if (!gKey.isEmpty()) ed.putString(com.nitsutech.omnitv.ai.AiSummaryEngine.KEY_GEMINI_KEY, gKey);
                }
                if (cfg.has("aiOpenRouterKey")) {
                    String orKey = cfg.optString("aiOpenRouterKey", "").trim();
                    if (!orKey.isEmpty()) ed.putString(com.nitsutech.omnitv.ai.AiSummaryEngine.KEY_OPENROUTER_KEY, orKey);
                }

                if (cfg.has("brightnessMode")) {
                    RemoteApiManager.setBrightnessMode(this, cfg.optInt("brightnessMode", 0));
                }
                if (cfg.has("brightnessLevels")) {
                    String levels = cfg.optString("brightnessLevels", "").trim();
                    if (!levels.isEmpty()) {
                        ed.putString("brightness_levels_list", levels);
                    }
                }
                if (cfg.has("nightScheduleEnabled")) {
                    ed.putBoolean(KEY_NIGHT_SCHEDULE, cfg.optBoolean("nightScheduleEnabled"));
                    touchedNight = true;
                }
                if (cfg.has("nightStart")) {
                    ed.putInt(KEY_NIGHT_START, Math.max(0, Math.min(23, cfg.optInt("nightStart", 22))));
                    touchedNight = true;
                }
                if (cfg.has("nightEnd")) {
                    ed.putInt(KEY_NIGHT_END, Math.max(0, Math.min(23, cfg.optInt("nightEnd", 7))));
                    touchedNight = true;
                }
                if (cfg.has("nightBlueLight")) {
                    ed.putInt(KEY_NIGHT_BLUE_LIGHT, Math.max(0, Math.min(800, cfg.optInt("nightBlueLight", 40))));
                    touchedNight = true;
                }
                if (cfg.has("nightDimmer")) {
                    ed.putInt(KEY_NIGHT_DIMMER, Math.max(1, Math.min(100, cfg.optInt("nightDimmer", 50))));
                    touchedNight = true;
                }
                if (cfg.has("autoBrightnessEnabled")) {
                    AutoBrightnessSchedule.setGlobalEnabled(op, cfg.optBoolean("autoBrightnessEnabled"));
                }
                if (cfg.has("oledSaverEnabled")) {
                    ed.putBoolean(KEY_OLED_SAVER, cfg.optBoolean("oledSaverEnabled"));
                    touchedOled = true;
                }
                if (cfg.has("oledMinutes")) {
                    ed.putInt(KEY_OLED_MINUTES, Math.max(1, Math.min(120, cfg.optInt("oledMinutes", 5))));
                    touchedOled = true;
                }
                if (cfg.has("oledMode")) {
                    ed.putInt(KEY_OLED_MODE, cfg.optInt("oledMode", 0) == 1 ? 1 : 0);
                    touchedOled = true;
                }
                if (cfg.has("stillWatchingEnabled")) {
                    ed.putBoolean(KEY_STILL_WATCHING, cfg.optBoolean("stillWatchingEnabled"));
                    touchedStill = true;
                }
                if (cfg.has("stillWatchingIntervalMin")) {
                    ed.putInt(KEY_STILL_WATCHING_INTERVAL, Math.max(5, Math.min(360, cfg.optInt("stillWatchingIntervalMin", 60))));
                    touchedStill = true;
                }
                if (cfg.has("mindfulDelayEnabled")) {
                    ed.putBoolean(KEY_MINDFUL_DELAY, cfg.optBoolean("mindfulDelayEnabled"));
                }
                if (cfg.has("mindfulDelaySeconds")) {
                    ed.putInt("mindful_delay_seconds", Math.max(5, Math.min(300, cfg.optInt("mindfulDelaySeconds", 60))));
                }
                if (cfg.has("scheduledSleepPromptSec")) {
                    ed.putInt("scheduled_sleep_prompt_sec", Math.max(0, Math.min(300, cfg.optInt("scheduledSleepPromptSec", 60))));
                    touchedSleep = true;
                }
                if (cfg.has("votEnabled")) {
                    ed.putBoolean(com.nitsutech.omnitv.vot.VotManager.KEY_VOT_ENABLED, cfg.optBoolean("votEnabled"));
                    touchedVot = true;
                }
                if (cfg.has("votSourceLang")) {
                    ed.putString(com.nitsutech.omnitv.vot.VotManager.KEY_VOT_SOURCE_LANG, cfg.optString("votSourceLang", "auto"));
                    touchedVot = true;
                }
                if (cfg.has("votTargetLang")) {
                    ed.putString(com.nitsutech.omnitv.vot.VotManager.KEY_VOT_TARGET_LANG, cfg.optString("votTargetLang", "es"));
                    touchedVot = true;
                }
                if (cfg.has("votSpeechRate")) {
                    float rate = (float) cfg.optDouble("votSpeechRate", 2.0);
                    ed.putFloat(com.nitsutech.omnitv.vot.VotManager.KEY_VOT_SPEECH_RATE, Math.max(0.8f, Math.min(2.5f, rate)));
                    touchedVot = true;
                }
                if (cfg.has("votDuckingMode")) {
                    ed.putInt(com.nitsutech.omnitv.vot.VotManager.KEY_VOT_DUCKING_MODE, Math.max(0, Math.min(2, cfg.optInt("votDuckingMode", 0))));
                    touchedVot = true;
                }
                if (cfg.has("aiProvider")) {
                    ed.putInt(com.nitsutech.omnitv.ai.AiSummaryEngine.KEY_AI_PROVIDER, cfg.optInt("aiProvider", 0) == 1 ? 1 : 0);
                }
                if (cfg.has("aiModel")) {
                    String model = cfg.optString("aiModel", "").trim();
                    if (!model.isEmpty()) {
                        int prov = cfg.has("aiProvider") ? cfg.optInt("aiProvider", 0)
                                : op.getInt(com.nitsutech.omnitv.ai.AiSummaryEngine.KEY_AI_PROVIDER, 0);
                        if (prov == 0) {
                            ed.putString(com.nitsutech.omnitv.ai.AiSummaryEngine.KEY_GEMINI_MODEL, model);
                        } else {
                            ed.putString(com.nitsutech.omnitv.ai.AiSummaryEngine.KEY_OPENROUTER_MODEL, model);
                        }
                    }
                }
                if (cfg.has("language")) {
                    String lang = cfg.optString("language", "en").trim();
                    if ("es".equalsIgnoreCase(lang) || "en".equalsIgnoreCase(lang)) {
                        I18n.setLanguage(this, lang.toLowerCase(Locale.US));
                    }
                }
                ed.apply();

                JSONObject cinePrefsObj = cfg.optJSONObject("cinePrefs");
                if (cinePrefsObj != null || cfg.has("cineBlueLight") || cfg.has("cineDimmer") || cfg.has("cineTimerMin")) {
                    SharedPreferences cp = getSharedPreferences("cine_prefs", MODE_PRIVATE);
                    SharedPreferences.Editor ced = cp.edit();
                    if (cinePrefsObj != null) {
                        if (cinePrefsObj.has("cine_blue_light")) ced.putBoolean("cine_blue_light", cinePrefsObj.optBoolean("cine_blue_light"));
                        if (cinePrefsObj.has("cine_dimmer")) ced.putBoolean("cine_dimmer", cinePrefsObj.optBoolean("cine_dimmer"));
                        if (cinePrefsObj.has("cine_timer")) ced.putInt("cine_timer", Math.max(0, Math.min(240, cinePrefsObj.optInt("cine_timer", 0))));
                    }
                    if (cfg.has("cineBlueLight")) ced.putBoolean("cine_blue_light", cfg.optBoolean("cineBlueLight"));
                    if (cfg.has("cineDimmer")) ced.putBoolean("cine_dimmer", cfg.optBoolean("cineDimmer"));
                    if (cfg.has("cineTimerMin")) ced.putInt("cine_timer", Math.max(0, Math.min(240, cfg.optInt("cineTimerMin", 0))));
                    ced.apply();
                }

                JSONArray autoArr = cfg.optJSONArray("autoBrightnessSchedules");
                if (autoArr != null) {
                    List<AutoBrightnessSchedule> list = new ArrayList<>();
                    for (int i = 0; i < autoArr.length(); i++) {
                        JSONObject r = autoArr.optJSONObject(i);
                        if (r == null) continue;
                        list.add(new AutoBrightnessSchedule(
                                r.optString("id", ""),
                                r.optBoolean("enabled", true),
                                r.optInt("startMinutes", 480),
                                r.optInt("endMinutes", 1140),
                                r.optBoolean("useFirstLevel", false),
                                r.optInt("brightnessPct", 80),
                                ""
                        ));
                    }
                    AutoBrightnessSchedule.saveSchedules(op, list);
                    checkAutoBrightnessSchedules();
                }

                JSONArray alarmArr = cfg.optJSONArray("scheduledSleepAlarms");
                if (alarmArr != null) {
                    List<ScheduledSleepReceiver.SleepAlarm> alarms = new ArrayList<>();
                    for (int i = 0; i < alarmArr.length(); i++) {
                        ScheduledSleepReceiver.SleepAlarm a = ScheduledSleepReceiver.SleepAlarm.fromJson(alarmArr.optJSONObject(i));
                        if (a != null) alarms.add(a);
                    }
                    ScheduledSleepReceiver.saveAlarms(this, alarms);
                    touchedSleep = true;
                }

                if (touchedSleep) {
                    ScheduledSleepReceiver.scheduleNextAlarm(this);
                }
                if (touchedNight) {
                    checkAndApplyNightSchedule();
                }
                if (touchedOled) {
                    updateOledSaver();
                }
                if (touchedStill) {
                    updateStillWatching();
                }
                if (touchedClock) {
                    boolean wantClock = op.getBoolean(KEY_CLOCK, false);
                    if (wantClock) {
                        if (isClockActive) hideClockOverlay();
                        showClockOverlay();
                    } else if (isClockActive) {
                        hideClockOverlay();
                    }
                }
                if (touchedCombos) {
                    updateCombosEnabled(op.getBoolean("btn_combos_enabled", true));
                }
                if (touchedVot) {
                    com.nitsutech.omnitv.vot.VotManager vot = com.nitsutech.omnitv.vot.VotManager.getInstance(this);
                    vot.loadPreferences();
                    if (cfg.has("votEnabled")) {
                        vot.setEnabled(cfg.optBoolean("votEnabled"));
                    } else if (rawPrefs != null && rawPrefs.has(com.nitsutech.omnitv.vot.VotManager.KEY_VOT_ENABLED)) {
                        vot.setEnabled(rawPrefs.optBoolean(com.nitsutech.omnitv.vot.VotManager.KEY_VOT_ENABLED));
                    }
                }
            });
        }
        return buildRemoteConfigJson();
    }

    private void dismissTranslationOverlay() {
        if (translationOverlayView != null) {
            final View v = translationOverlayView;
            translationOverlayView = null;
            isTranslationOverlayActive = false;
            handler.post(new Runnable() {
                @Override
                public void run() {
                    try {
                        WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
                        if (wm != null) wm.removeView(v);
                        Log.d(TAG, "Translation overlay dismissed.");
                    } catch (Exception ignored) {}
                }
            });
        }
    }
}
