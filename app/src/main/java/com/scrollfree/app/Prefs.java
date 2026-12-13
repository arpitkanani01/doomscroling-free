package com.scrollfree.app;

import android.content.Context;
import android.content.SharedPreferences;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/**
 * Everything the app remembers, in one SharedPreferences file:
 *  - master on/off switch
 *  - "blocked today" / "all time" counters
 *  - daily allowance (minutes of Reels/Shorts allowed per day) + time used today
 *  - schedule (only block between start and end time)
 */
final class Prefs {
    private static final String FILE = "scrollfree";
    private static final String KEY_ENABLED = "enabled";
    private static final String KEY_DAY = "day";
    private static final String KEY_COUNT = "count";
    private static final String KEY_TOTAL = "total";

    private static final String KEY_ALLOWANCE_MIN = "allowance_min";
    private static final String KEY_USED_DAY = "used_day";
    private static final String KEY_USED_MS = "used_ms";

    private static final String KEY_SCHEDULE_ON = "schedule_on";
    private static final String KEY_START_MIN = "schedule_start";
    private static final String KEY_END_MIN = "schedule_end";

    /** Choices offered for the daily allowance, in minutes. 0 = block instantly. */
    static final int[] ALLOWANCE_CHOICES = {0, 5, 10, 15, 20, 30, 45, 60};

    private Prefs() {}

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    private static String today() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    // ---- master switch -------------------------------------------------------

    static boolean isEnabled(Context c) {
        return sp(c).getBoolean(KEY_ENABLED, true);
    }

    static void setEnabled(Context c, boolean on) {
        sp(c).edit().putBoolean(KEY_ENABLED, on).apply();
    }

    // ---- block counters ------------------------------------------------------

    static int blockedToday(Context c) {
        SharedPreferences p = sp(c);
        return today().equals(p.getString(KEY_DAY, "")) ? p.getInt(KEY_COUNT, 0) : 0;
    }

    static int blockedTotal(Context c) {
        return sp(c).getInt(KEY_TOTAL, 0);
    }

    static void recordBlock(Context c) {
        SharedPreferences p = sp(c);
        p.edit()
                .putString(KEY_DAY, today())
                .putInt(KEY_COUNT, blockedToday(c) + 1)
                .putInt(KEY_TOTAL, p.getInt(KEY_TOTAL, 0) + 1)
                .apply();
    }

    // ---- daily allowance -----------------------------------------------------

    static int allowanceMinutes(Context c) {
        return sp(c).getInt(KEY_ALLOWANCE_MIN, 0);
    }

    static void setAllowanceMinutes(Context c, int minutes) {
        sp(c).edit().putInt(KEY_ALLOWANCE_MIN, Math.max(0, minutes)).apply();
    }

    static long usedTodayMs(Context c) {
        SharedPreferences p = sp(c);
        return today().equals(p.getString(KEY_USED_DAY, "")) ? p.getLong(KEY_USED_MS, 0) : 0;
    }

    static void addUsage(Context c, long ms) {
        if (ms <= 0) return;
        sp(c).edit()
                .putString(KEY_USED_DAY, today())
                .putLong(KEY_USED_MS, usedTodayMs(c) + ms)
                .apply();
    }

    /** Milliseconds of Reels/Shorts still allowed today (0 if none). */
    static long remainingTodayMs(Context c) {
        long allowance = allowanceMinutes(c) * 60_000L;
        return Math.max(0, allowance - usedTodayMs(c));
    }

    // ---- schedule ------------------------------------------------------------

    static boolean isScheduleOn(Context c) {
        return sp(c).getBoolean(KEY_SCHEDULE_ON, false);
    }

    static void setScheduleOn(Context c, boolean on) {
        sp(c).edit().putBoolean(KEY_SCHEDULE_ON, on).apply();
    }

    /** Start of the blocking window, as minutes after midnight. Default 09:00. */
    static int scheduleStart(Context c) {
        return sp(c).getInt(KEY_START_MIN, 9 * 60);
    }

    /** End of the blocking window, as minutes after midnight. Default 17:00. */
    static int scheduleEnd(Context c) {
        return sp(c).getInt(KEY_END_MIN, 17 * 60);
    }

    static void setSchedule(Context c, int startMin, int endMin) {
        sp(c).edit().putInt(KEY_START_MIN, startMin).putInt(KEY_END_MIN, endMin).apply();
    }

    static int nowMinutes() {
        Calendar cal = Calendar.getInstance();
        return cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE);
    }

    /** True if "now" is inside the blocking window. Handles overnight windows like 22:00–07:00. */
    static boolean insideSchedule(Context c) {
        int start = scheduleStart(c), end = scheduleEnd(c), now = nowMinutes();
        if (start == end) return true; // same time = all day
        if (start < end) return now >= start && now < end;
        return now >= start || now < end;
    }

    /** Master switch on AND (no schedule, or inside the scheduled hours). */
    static boolean blockingActiveNow(Context c) {
        return isEnabled(c) && (!isScheduleOn(c) || insideSchedule(c));
    }
}
