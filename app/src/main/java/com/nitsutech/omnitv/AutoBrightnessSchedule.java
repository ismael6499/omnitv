package com.nitsutech.omnitv;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public class AutoBrightnessSchedule {
    public static final String KEY_GLOBAL_ENABLED = "auto_brightness_global_enabled";
    public static final String KEY_SCHEDULES_JSON = "auto_brightness_schedules_json";

    public String id;
    public boolean enabled;
    public int startMinutes;
    public int endMinutes;
    public boolean useFirstLevel;
    public int brightnessPct;
    public String lastTriggeredPeriod;

    public AutoBrightnessSchedule(String id, boolean enabled, int startMinutes, int endMinutes,
                                  boolean useFirstLevel, int brightnessPct, String lastTriggeredPeriod) {
        this.id = (id == null || id.isEmpty()) ? UUID.randomUUID().toString() : id;
        this.enabled = enabled;
        this.startMinutes = clampMinutes(startMinutes);
        this.endMinutes = clampMinutes(endMinutes);
        this.useFirstLevel = useFirstLevel;
        this.brightnessPct = clampPct(brightnessPct);
        this.lastTriggeredPeriod = lastTriggeredPeriod == null ? "" : lastTriggeredPeriod;
    }

    public static int clampMinutes(int minutes) {
        if (minutes < 0) return (minutes % 1440 + 1440) % 1440;
        if (minutes >= 1440) return minutes % 1440;
        return minutes;
    }

    public static int clampPct(int pct) {
        if (pct < 1) return 1;
        if (pct > 100) return 100;
        return pct;
    }

    public static String formatTime(int totalMinutes) {
        int m = clampMinutes(totalMinutes);
        return String.format(Locale.US, "%02d:%02d", m / 60, m % 60);
    }

    public static boolean isGlobalEnabled(SharedPreferences prefs) {
        return prefs.getBoolean(KEY_GLOBAL_ENABLED, true);
    }

    public static void setGlobalEnabled(SharedPreferences prefs, boolean enabled) {
        prefs.edit().putBoolean(KEY_GLOBAL_ENABLED, enabled).apply();
    }

    public static int getFirstBrightnessLevel(SharedPreferences prefs) {
        String levelsStr = prefs.getString("brightness_levels_list", "80,50,20");
        String[] parts = levelsStr.split(",");
        if (parts.length > 0) {
            try {
                return clampPct(Integer.parseInt(parts[0].trim()));
            } catch (Exception ignored) {
            }
        }
        return 100;
    }

    public int resolveTargetPct(SharedPreferences prefs) {
        return useFirstLevel ? getFirstBrightnessLevel(prefs) : clampPct(brightnessPct);
    }

    public String getActivePeriodKey(Calendar cal) {
        int nowMinutes = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE);
        boolean inRange;
        boolean useYesterday = false;
        if (startMinutes <= endMinutes) {
            inRange = (nowMinutes >= startMinutes && nowMinutes <= endMinutes);
        } else {
            inRange = (nowMinutes >= startMinutes || nowMinutes <= endMinutes);
            if (nowMinutes <= endMinutes) {
                useYesterday = true;
            }
        }
        if (!inRange) return null;

        Calendar periodCal = (Calendar) cal.clone();
        if (useYesterday) {
            periodCal.add(Calendar.DAY_OF_YEAR, -1);
        }
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(periodCal.getTime());
    }

    public static List<AutoBrightnessSchedule> loadSchedules(SharedPreferences prefs) {
        List<AutoBrightnessSchedule> list = new ArrayList<>();
        if (!prefs.contains(KEY_SCHEDULES_JSON)) {
            int startH = prefs.getInt("dimmer_day_reset_start_hour", 8);
            int endH = prefs.getInt("dimmer_day_reset_end_hour", 19);
            boolean legacyEnabled = prefs.getBoolean("dimmer_day_auto_reset_enabled", true);
            String legacyDate = prefs.getString("dimmer_day_auto_reset_date", "");

            list.add(new AutoBrightnessSchedule(
                    "default_day_reset",
                    legacyEnabled,
                    clampMinutes(startH * 60),
                    clampMinutes(endH * 60),
                    true,
                    100,
                    legacyDate
            ));
            list.add(new AutoBrightnessSchedule(
                    "default_night_80",
                    true,
                    21 * 60,
                    23 * 60 + 59,
                    false,
                    80,
                    ""
            ));
            saveSchedules(prefs, list);
            return list;
        }

        String raw = prefs.getString(KEY_SCHEDULES_JSON, "[]");
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                list.add(new AutoBrightnessSchedule(
                        o.optString("id", UUID.randomUUID().toString()),
                        o.optBoolean("enabled", true),
                        o.optInt("startMinutes", 480),
                        o.optInt("endMinutes", 1140),
                        o.optBoolean("useFirstLevel", false),
                        o.optInt("brightnessPct", 80),
                        o.optString("lastTriggeredPeriod", "")
                ));
            }
        } catch (Exception ignored) {
        }
        return list;
    }

    public static void saveSchedules(SharedPreferences prefs, List<AutoBrightnessSchedule> list) {
        JSONArray arr = new JSONArray();
        for (AutoBrightnessSchedule s : list) {
            try {
                JSONObject o = new JSONObject();
                o.put("id", s.id);
                o.put("enabled", s.enabled);
                o.put("startMinutes", s.startMinutes);
                o.put("endMinutes", s.endMinutes);
                o.put("useFirstLevel", s.useFirstLevel);
                o.put("brightnessPct", s.brightnessPct);
                o.put("lastTriggeredPeriod", s.lastTriggeredPeriod == null ? "" : s.lastTriggeredPeriod);
                arr.put(o);
            } catch (Exception ignored) {
            }
        }
        prefs.edit().putString(KEY_SCHEDULES_JSON, arr.toString()).apply();
    }
}
