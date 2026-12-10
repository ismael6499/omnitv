package com.nitsutech.omnitv;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.provider.Settings;
import android.util.Log;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;

/**
 * Manages OmniTV's LAN HTTP API configuration, bearer/header token security,
 * foreground package tracking, and unified software/system brightness helpers.
 */
public final class RemoteApiManager {
    private static final String TAG = "RemoteApiManager";
    private static final String PREFS_NAME = "overlay_prefs";

    public static final String KEY_ENABLED = "remote_api_enabled";
    public static final String KEY_PORT = "remote_api_port";
    public static final String KEY_TOKEN = "remote_api_token";
    public static final String KEY_BRIGHTNESS_MODE = "remote_brightness_mode";

    public static final int DEFAULT_PORT = 8788;
    public static final int MIN_PORT = 1024;
    public static final int MAX_PORT = 65535;

    public static final int BRIGHTNESS_MODE_DIMMER = 0;
    public static final int BRIGHTNESS_MODE_SYSTEM = 1;
    public static final int BRIGHTNESS_MODE_BOTH = 2;

    private static final String TOKEN_ALPHABET = "0123456789abcdefghjkmnpqrstuvwxyz";
    private static final int TOKEN_LENGTH = 20;
    private static final SecureRandom RANDOM = new SecureRandom();

    private static volatile String foregroundPackage = "";

    private RemoteApiManager() {
    }

    public static boolean isEnabled(Context context) {
        return prefs(context).getBoolean(KEY_ENABLED, true);
    }

    public static void setEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply();
    }

    public static int getPort(Context context) {
        int port = prefs(context).getInt(KEY_PORT, DEFAULT_PORT);
        return clampPort(port);
    }

    public static void setPort(Context context, int port) {
        prefs(context).edit().putInt(KEY_PORT, clampPort(port)).apply();
    }

    public static int clampPort(int port) {
        if (port < MIN_PORT || port > MAX_PORT) {
            return DEFAULT_PORT;
        }
        return port;
    }

    public static synchronized String ensureToken(Context context) {
        SharedPreferences p = prefs(context);
        String token = p.getString(KEY_TOKEN, "");
        if (token == null || token.trim().isEmpty()) {
            token = generateRandomToken();
            p.edit().putString(KEY_TOKEN, token).apply();
        }
        return token.trim();
    }

    public static synchronized String regenerateToken(Context context) {
        String token = generateRandomToken();
        prefs(context).edit().putString(KEY_TOKEN, token).apply();
        return token;
    }

    public static synchronized void setToken(Context context, String token) {
        if (token == null) return;
        String trimmed = token.trim();
        if (trimmed.isEmpty()) return;
        prefs(context).edit().putString(KEY_TOKEN, trimmed).apply();
    }

    public static boolean verifyToken(Context context, String candidate) {
        if (candidate == null || candidate.trim().isEmpty()) {
            return false;
        }
        String expected = ensureToken(context);
        byte[] a = expected.getBytes(StandardCharsets.UTF_8);
        byte[] b = candidate.trim().getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(a, b);
    }

    public static String maskToken(String token) {
        if (token == null || token.isEmpty()) return "—";
        if (token.length() <= 6) return "••••";
        return token.substring(0, 4) + "••••" + token.substring(token.length() - 4);
    }

    public static int getBrightnessMode(Context context) {
        int mode = prefs(context).getInt(KEY_BRIGHTNESS_MODE, BRIGHTNESS_MODE_DIMMER);
        if (mode < BRIGHTNESS_MODE_DIMMER || mode > BRIGHTNESS_MODE_BOTH) {
            return BRIGHTNESS_MODE_DIMMER;
        }
        return mode;
    }

    public static void setBrightnessMode(Context context, int mode) {
        int clamped = (mode < BRIGHTNESS_MODE_DIMMER || mode > BRIGHTNESS_MODE_BOTH)
                ? BRIGHTNESS_MODE_DIMMER
                : mode;
        prefs(context).edit().putInt(KEY_BRIGHTNESS_MODE, clamped).apply();
    }

    public static boolean canWriteSystemBrightness(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            return true;
        }
        try {
            return Settings.System.canWrite(context);
        } catch (Exception e) {
            return false;
        }
    }

    public static int getSystemBrightnessPct(Context context) {
        try {
            int raw = Settings.System.getInt(context.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 255);
            raw = Math.max(0, Math.min(255, raw));
            return Math.round(raw * 100f / 255f);
        } catch (Exception e) {
            return -1;
        }
    }

    public static boolean setSystemBrightnessPct(Context context, int pct) {
        if (!canWriteSystemBrightness(context)) {
            return false;
        }
        int clamped = Math.max(1, Math.min(100, pct));
        int raw = Math.max(1, Math.min(255, Math.round(clamped * 255f / 100f)));
        try {
            ContentResolver cr = context.getContentResolver();
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, raw);
            return true;
        } catch (Exception e) {
            Log.w(TAG, "Unable to write Settings.System.SCREEN_BRIGHTNESS", e);
            return false;
        }
    }

    public static void setForegroundPackage(String pkg) {
        if (pkg != null && !pkg.isEmpty()) {
            foregroundPackage = pkg;
        }
    }

    public static String getForegroundPackage() {
        return foregroundPackage != null ? foregroundPackage : "";
    }

    private static String generateRandomToken() {
        StringBuilder sb = new StringBuilder(TOKEN_LENGTH);
        for (int i = 0; i < TOKEN_LENGTH; i++) {
            sb.append(TOKEN_ALPHABET.charAt(RANDOM.nextInt(TOKEN_ALPHABET.length())));
        }
        return sb.toString();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }
}
