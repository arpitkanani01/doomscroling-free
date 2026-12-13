package com.scrollfree.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.Switch;
import android.widget.TextView;

import java.util.Calendar;

/**
 * One screen:
 *  - Big button: set up (first time), then ON / OFF.
 *  - Daily allowance: minutes of Reels/Shorts you're allowed per day.
 *  - Schedule: only block between two times (e.g. study hours or at night).
 */
public class MainActivity extends Activity {

    private static final int GREEN = Color.parseColor("#22C55E");
    private static final int GREY = Color.parseColor("#9CA3AF");
    private static final int AMBER = Color.parseColor("#F59E0B");
    private static final int BLUE = Color.parseColor("#60A5FA");
    private static final int RED = Color.parseColor("#EF4444");

    private TextView bigButton, status, hint, stats;
    private View settings;
    private TextView allowanceValue, allowanceDetail;
    private ProgressBar allowanceBar;
    private Switch scheduleSwitch;
    private TextView scheduleDetail, scheduleStart, scheduleEnd;
    private View scheduleTimes;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refresher = new Runnable() {
        @Override public void run() {
            render();
            handler.postDelayed(this, 15_000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        bigButton = findViewById(R.id.big_button);
        status = findViewById(R.id.status);
        hint = findViewById(R.id.hint);
        stats = findViewById(R.id.stats);
        settings = findViewById(R.id.settings);
        allowanceValue = findViewById(R.id.allowance_value);
        allowanceDetail = findViewById(R.id.allowance_detail);
        allowanceBar = findViewById(R.id.allowance_bar);
        scheduleSwitch = findViewById(R.id.schedule_switch);
        scheduleDetail = findViewById(R.id.schedule_detail);
        scheduleStart = findViewById(R.id.schedule_start);
        scheduleEnd = findViewById(R.id.schedule_end);
        scheduleTimes = findViewById(R.id.schedule_times);

        bigButton.setOnClickListener(v -> onBigButton());
        findViewById(R.id.help).setOnClickListener(v -> showHelp());
        findViewById(R.id.allowance_row).setOnClickListener(v -> pickAllowance());
        scheduleSwitch.setOnClickListener(v -> {
            Prefs.setScheduleOn(this, scheduleSwitch.isChecked());
            render();
        });
        scheduleStart.setOnClickListener(v -> pickTime(true));
        scheduleEnd.setOnClickListener(v -> pickTime(false));
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.post(refresher);
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(refresher);
        super.onPause();
    }

    private void onBigButton() {
        if (!isServiceEnabled()) {
            askForAccessibility();
            return;
        }
        Prefs.setEnabled(this, !Prefs.isEnabled(this));
        render();
    }

    // ---- rendering -----------------------------------------------------------

    private void render() {
        boolean allowed = isServiceEnabled();
        boolean on = allowed && Prefs.isEnabled(this);
        boolean scheduleOn = Prefs.isScheduleOn(this);
        boolean inWindow = !scheduleOn || Prefs.insideSchedule(this);
        int allowanceMin = Prefs.allowanceMinutes(this);
        long remaining = Prefs.remainingTodayMs(this);

        int color;
        if (!allowed) {
            color = AMBER;
            bigButton.setText(R.string.btn_setup);
            status.setText(R.string.status_needs_setup);
            hint.setText(R.string.hint_setup);
        } else if (!on) {
            color = GREY;
            bigButton.setText(R.string.btn_off);
            status.setText(R.string.status_off);
            hint.setText(R.string.hint_off);
        } else if (!inWindow) {
            color = BLUE;
            bigButton.setText(R.string.btn_on);
            status.setText(R.string.status_free_time);
            hint.setText(getString(R.string.hint_free_time, fmt(Prefs.scheduleStart(this))));
        } else if (allowanceMin > 0 && remaining > 0) {
            color = GREEN;
            bigButton.setText(R.string.btn_on);
            status.setText(getString(R.string.status_allowance_left, minutesText(remaining)));
            hint.setText(R.string.hint_allowance_left);
        } else {
            color = GREEN;
            bigButton.setText(R.string.btn_on);
            status.setText(R.string.status_on);
            hint.setText(allowanceMin > 0 ? getString(R.string.hint_allowance_used)
                                          : getString(R.string.hint_on));
        }

        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(color);
        bigButton.setBackground(circle);
        status.setTextColor(color);

        settings.setVisibility(allowed ? View.VISIBLE : View.GONE);
        stats.setVisibility(allowed ? View.VISIBLE : View.GONE);
        stats.setText(getString(R.string.stats, Prefs.blockedToday(this), Prefs.blockedTotal(this)));

        // Allowance card
        long usedMs = Prefs.usedTodayMs(this);
        if (allowanceMin == 0) {
            allowanceValue.setText(R.string.allowance_none);
            allowanceDetail.setText(R.string.allowance_none_detail);
            allowanceBar.setVisibility(View.GONE);
        } else {
            allowanceValue.setText(getString(R.string.n_min_short, allowanceMin));
            long usedMin = usedMs / 60_000;
            allowanceDetail.setText(getString(R.string.allowance_used, Math.min(usedMin, allowanceMin), allowanceMin));
            allowanceBar.setVisibility(View.VISIBLE);
            int progress = (int) Math.min(1000, usedMs * 1000 / (allowanceMin * 60_000L));
            allowanceBar.setProgress(progress);
            allowanceBar.setProgressTintList(android.content.res.ColorStateList.valueOf(
                    progress >= 1000 ? RED : progress >= 800 ? AMBER : GREEN));
        }

        // Schedule card
        scheduleSwitch.setChecked(scheduleOn);
        scheduleTimes.setVisibility(scheduleOn ? View.VISIBLE : View.GONE);
        scheduleStart.setText(getString(R.string.schedule_from, fmt(Prefs.scheduleStart(this))));
        scheduleEnd.setText(getString(R.string.schedule_to, fmt(Prefs.scheduleEnd(this))));
        scheduleDetail.setText(scheduleOn ? R.string.schedule_on_detail : R.string.schedule_off_detail);
    }

    private String minutesText(long ms) {
        long min = (ms + 59_999) / 60_000;
        return min <= 1 ? getString(R.string.less_than_minute) : getString(R.string.n_minutes, min);
    }

    /** Formats minutes-after-midnight as a time in the phone's 12/24h style. */
    private String fmt(int minutesOfDay) {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, minutesOfDay / 60);
        c.set(Calendar.MINUTE, minutesOfDay % 60);
        return DateFormat.getTimeFormat(this).format(c.getTime());
    }

    // ---- pickers -------------------------------------------------------------

    private void pickAllowance() {
        int[] choices = Prefs.ALLOWANCE_CHOICES;
        String[] labels = new String[choices.length];
        int current = Prefs.allowanceMinutes(this);
        int checked = 0;
        for (int i = 0; i < choices.length; i++) {
            labels[i] = choices[i] == 0 ? getString(R.string.allowance_choice_none)
                                        : getString(R.string.allowance_choice, choices[i]);
            if (choices[i] == current) checked = i;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.allowance_title)
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    Prefs.setAllowanceMinutes(this, choices[which]);
                    d.dismiss();
                    render();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void pickTime(boolean isStart) {
        int value = isStart ? Prefs.scheduleStart(this) : Prefs.scheduleEnd(this);
        TimePickerDialog dialog = new TimePickerDialog(this, (view, hour, minute) -> {
            int picked = hour * 60 + minute;
            if (isStart) Prefs.setSchedule(this, picked, Prefs.scheduleEnd(this));
            else Prefs.setSchedule(this, Prefs.scheduleStart(this), picked);
            render();
        }, value / 60, value % 60, DateFormat.is24HourFormat(this));
        dialog.setTitle(isStart ? R.string.schedule_pick_start : R.string.schedule_pick_end);
        dialog.show();
    }

    // ---- accessibility setup -------------------------------------------------

    private boolean isServiceEnabled() {
        String enabled = Settings.Secure.getString(getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (TextUtils.isEmpty(enabled)) return false;
        ComponentName me = new ComponentName(this, BlockerService.class);
        TextUtils.SimpleStringSplitter splitter = new TextUtils.SimpleStringSplitter(':');
        splitter.setString(enabled);
        for (String s : splitter) {
            ComponentName cn = ComponentName.unflattenFromString(s);
            if (me.equals(cn)) return true;
        }
        return false;
    }

    private void askForAccessibility() {
        String msg = getString(R.string.setup_message);
        if (Build.VERSION.SDK_INT >= 33) msg += "\n\n" + getString(R.string.setup_restricted);

        new AlertDialog.Builder(this)
                .setTitle(R.string.setup_title)
                .setMessage(msg)
                .setPositiveButton(R.string.open_settings, (d, w) -> {
                    Prefs.setEnabled(this, true);
                    startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                })
                .setNeutralButton(R.string.open_app_info, (d, w) -> startActivity(
                        new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", getPackageName(), null))))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void showHelp() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.help_title)
                .setMessage(R.string.help_message)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }
}
