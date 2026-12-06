package com.danielokedara.versealarm;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.SpannableStringBuilder;
import android.text.format.DateFormat;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Main screen: alarm time, what to read, Bible version, preview and test. */
public class MainActivity extends Activity {
    private static final int ACCENT = 0xFF3B2A63;
    private static final int GOLD = 0xFFB7791F;

    private final Handler main = new Handler(Looper.getMainLooper());
    private TextView timeView, nextView, previewView, versionHint;
    private TextView planName, planDesc, planProgress, libraryView;
    private ProgressBar planBar;
    private Switch enabledSwitch;
    private LinearLayout warnings;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        AlarmService.createChannels(this);
        setContentView(buildUi());
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        AlarmScheduler.scheduleNext(this);
        refresh();
        new Thread(() -> {
            Library.refresh(this, false);
            main.post(this::refresh);
        }).start();
    }

    // ------------------------------------------------------------------ UI

    private View buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xFFF7F4EE);
        scroll.setFitsSystemWindows(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(16), dp(16), dp(32));
        scroll.addView(root);

        // Alarm
        LinearLayout alarm = card(root);
        alarm.addView(label("ALARM"));
        timeView = new TextView(this);
        timeView.setTextSize(54);
        timeView.setTextColor(ACCENT);
        timeView.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        timeView.setOnClickListener(v -> pickTime());
        alarm.addView(timeView);
        nextView = small("");
        alarm.addView(nextView);
        enabledSwitch = new Switch(this);
        enabledSwitch.setText("Alarm on");
        enabledSwitch.setTextSize(17);
        enabledSwitch.setChecked(Prefs.enabled(this));
        enabledSwitch.setPadding(0, dp(12), 0, dp(4));
        enabledSwitch.setOnCheckedChangeListener((b, on) -> {
            Prefs.get(this).edit().putBoolean(Prefs.ENABLED, on).apply();
            AlarmScheduler.scheduleNext(this);
            refresh();
        });
        alarm.addView(enabledSwitch);
        Button change = button("Change time", false);
        change.setOnClickListener(v -> pickTime());
        alarm.addView(change);

        warnings = new LinearLayout(this);
        warnings.setOrientation(LinearLayout.VERTICAL);
        root.addView(warnings);

        // What to read
        LinearLayout plan = card(root);
        plan.addView(label("WHAT YOU'RE READING"));
        planName = new TextView(this);
        planName.setTextSize(22);
        planName.setTextColor(ACCENT);
        planName.setTypeface(Typeface.DEFAULT_BOLD);
        plan.addView(planName);
        planDesc = small("");
        plan.addView(planDesc);
        planBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        planBar.setMax(1000);
        planBar.setPadding(0, dp(10), 0, dp(4));
        plan.addView(planBar);
        planProgress = small("");
        plan.addView(planProgress);
        Button choose = button("Choose what to read", true);
        choose.setOnClickListener(v -> choosePlan());
        plan.addView(choose);
        libraryView = small("");
        libraryView.setPadding(0, dp(12), 0, 0);
        plan.addView(libraryView);

        // Reading options
        LinearLayout reading = card(root);
        reading.addView(label("BIBLE VERSION"));
        List<String> codes = Versions.available();
        List<String> labels = new ArrayList<>();
        for (String c : codes) labels.add(Versions.label(c));
        Spinner spinner = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        spinner.setSelection(Math.max(0, codes.indexOf(Prefs.version(this))));
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                Prefs.get(MainActivity.this).edit().putString(Prefs.VERSION, codes.get(position)).apply();
                refresh();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });
        reading.addView(spinner);
        versionHint = small("");
        reading.addView(versionHint);

        CheckBox explain = new CheckBox(this);
        explain.setText("Also read an explanation of the verse's impact, and a prayer");
        explain.setTextSize(16);
        explain.setChecked(Prefs.explain(this));
        explain.setPadding(0, dp(12), 0, 0);
        explain.setOnCheckedChangeListener((b, on) -> Prefs.get(this).edit().putBoolean(Prefs.EXPLAIN, on).apply());
        reading.addView(explain);

        reading.addView(label("VOICE SPEED"));
        SeekBar speed = new SeekBar(this);
        speed.setMax(100); // 50% .. 150%
        speed.setProgress(Prefs.rate(this) - 50);
        TextView speedLabel = small(speedText(Prefs.rate(this)));
        speed.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                Prefs.get(MainActivity.this).edit().putInt(Prefs.RATE, progress + 50).apply();
                speedLabel.setText(speedText(progress + 50));
            }

            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        reading.addView(speed);
        reading.addView(speedLabel);

        // Try it
        LinearLayout tryIt = card(root);
        tryIt.addView(label("TRY IT"));
        Button preview = button("Show today's verse", false);
        preview.setOnClickListener(v -> preview());
        tryIt.addView(preview);
        Button test = button("Test the alarm now", true);
        test.setOnClickListener(v -> testAlarm());
        tryIt.addView(test);
        previewView = new TextView(this);
        previewView.setTextSize(16);
        previewView.setTextColor(0xFF222222);
        previewView.setLineSpacing(0, 1.2f);
        previewView.setPadding(0, dp(12), 0, 0);
        previewView.setTextIsSelectable(true);
        tryIt.addView(previewView);
        return scroll;
    }

    private void refresh() {
        timeView.setText(formatTime(Prefs.hour(this), Prefs.minute(this)));
        long next = AlarmScheduler.nextTriggerMillis(this);
        if (next < 0) {
            nextView.setText("The alarm is off.");
        } else {
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(next);
            boolean tomorrow = c.get(Calendar.DAY_OF_YEAR) != Calendar.getInstance().get(Calendar.DAY_OF_YEAR);
            nextView.setText("Rings " + (tomorrow ? "tomorrow" : "today") + " at "
                    + DateFormat.getTimeFormat(this).format(new Date(next)) + ", then every day.");
        }

        Plans.Plan p = Plans.current(this);
        int[] pool = Plans.pool(this, p);
        BitSet used = VerseOfDay.used(this);
        int heard = Picker.countUsed(pool, used);
        planName.setText(p.name);
        planDesc.setText(p.desc);
        planBar.setProgress(pool.length == 0 ? 0 : (int) (1000L * heard / pool.length));
        if (p.isTheme && !Library.complete(this)) {
            planProgress.setText(String.format(Locale.US, "%,d of %,d verses ready so far • more being added", heard, pool.length));
        } else {
            planProgress.setText(String.format(Locale.US, "%,d of %,d verses • %s", heard, pool.length,
                    Picker.timeToFinish(pool.length - heard)));
        }

        if (!Library.configured()) {
            libraryView.setText("Explanations aren't set up in this build.");
        } else if (Library.complete(this)) {
            libraryView.setText("Explanations are ready for every verse.");
        } else {
            int done = Library.versesDone(this);
            libraryView.setText(done == 0
                    ? "Explanations are being written and will appear over the next few days."
                    : String.format(Locale.US, "Explanations ready for %d%% of the Bible. The rest are being written "
                    + "and appear automatically; verses with one ready are picked first.", Math.max(1, done * 100 / 31102)));
        }

        String code = Prefs.version(this);
        versionHint.setText(code.equals("KJV")
                ? "Built into the app, so it works without internet."
                : "Needs internet in the morning; reads the KJV if offline.");
        refreshWarnings();
    }

    private void refreshWarnings() {
        warnings.removeAllViews();
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            addWarning("Notifications are off, so the alarm can't show its Stop button.", "Allow", () ->
                    requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1));
        }
        if (!AlarmScheduler.canScheduleExact(this) && Build.VERSION.SDK_INT >= 31) {
            addWarning("Allow \"Alarms & reminders\" so the alarm rings at the exact time.", "Fix", () ->
                    openSettings(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, true));
        }
        if (Build.VERSION.SDK_INT >= 34
                && !getSystemService(NotificationManager.class).canUseFullScreenIntent()) {
            addWarning("Allow full-screen alerts so the verse appears on your lock screen.", "Fix", () ->
                    openSettings(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, true));
        }
        PowerManager pm = getSystemService(PowerManager.class);
        if (!pm.isIgnoringBatteryOptimizations(getPackageName())) {
            addWarning("Battery saver may delay the alarm. Tap Fix, find Verse Alarm and choose \"Don't optimise\" "
                    + "(or Unrestricted).", "Fix", () ->
                    openSettings(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, false));
        }
    }

    private void addWarning(String message, String action, Runnable onClick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(10), dp(10), dp(10));
        GradientDrawable d = new GradientDrawable();
        d.setColor(0xFFFFF3D6);
        d.setCornerRadius(dp(12));
        row.setBackground(d);
        TextView t = new TextView(this);
        t.setText(message);
        t.setTextColor(0xFF5A3E00);
        t.setTextSize(14);
        row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button b = new Button(this);
        b.setText(action);
        b.setAllCaps(false);
        b.setOnClickListener(v -> onClick.run());
        row.addView(b);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dp(12));
        warnings.addView(row, lp);
    }

    // ------------------------------------------------------------------ Actions

    private void choosePlan() {
        List<Plans.Plan> sections = Plans.sections(this);
        List<Plans.Plan> themes = Plans.themes(this);
        BitSet used = VerseOfDay.used(this);
        boolean libraryComplete = Library.complete(this);

        List<Plans.Plan> rows = new ArrayList<>();
        List<CharSequence> labels = new ArrayList<>();
        rows.add(null);
        labels.add(header("BIBLE SECTIONS"));
        for (Plans.Plan p : sections) {
            int[] pool = Plans.pool(this, p);
            int heard = Picker.countUsed(pool, used);
            rows.add(p);
            labels.add(item(p.name, heard >= pool.length ? "✓ finished"
                    : String.format(Locale.US, "%,d of %,d heard", heard, pool.length)));
        }
        rows.add(null);
        labels.add(header("THEMES"));
        for (Plans.Plan p : themes) {
            int[] pool = Plans.pool(this, p);
            int heard = Picker.countUsed(pool, used);
            rows.add(p);
            String detail;
            if (pool.length == 0) detail = "being prepared";
            else if (heard >= pool.length && libraryComplete) detail = "✓ finished";
            else detail = String.format(Locale.US, "%,d of %,d heard%s", heard, pool.length, libraryComplete ? "" : " • growing");
            labels.add(item(p.name, detail));
        }

        new AlertDialog.Builder(this)
                .setTitle("What would you like to read?")
                .setItems(labels.toArray(new CharSequence[0]), (dialog, which) -> {
                    Plans.Plan p = rows.get(which);
                    if (p == null) return;
                    int[] pool = Plans.pool(this, p);
                    if (pool.length == 0) {
                        Toast.makeText(this, "Verses for " + p.name + " are still being prepared. Try again in a few days.",
                                Toast.LENGTH_LONG).show();
                        return;
                    }
                    if (Picker.countUsed(pool, used) >= pool.length && (!p.isTheme || libraryComplete)) {
                        Toast.makeText(this, "You've already finished " + p.name + ". Pick another part.",
                                Toast.LENGTH_LONG).show();
                        return;
                    }
                    if (!p.id.equals(Plans.current(this).id)) {
                        Plans.setCurrent(this, p.id);
                        boolean changesToday = VerseOfDay.repickToday(this);
                        previewView.setText("");
                        Toast.makeText(this, changesToday ? "Now reading " + p.name
                                : "Now reading " + p.name + ". Your next verse from it comes tomorrow.",
                                Toast.LENGTH_LONG).show();
                    }
                    refresh();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private CharSequence header(String s) {
        SpannableStringBuilder sb = new SpannableStringBuilder(s);
        sb.setSpan(new StyleSpan(Typeface.BOLD), 0, s.length(), 0);
        return sb;
    }

    private CharSequence item(String name, String detail) {
        SpannableStringBuilder sb = new SpannableStringBuilder("   " + name + "\n   ");
        sb.setSpan(new StyleSpan(Typeface.BOLD), 3, 3 + name.length(), 0);
        sb.append(detail);
        return sb;
    }

    private void pickTime() {
        new TimePickerDialog(this, (view, hour, minute) -> {
            Prefs.get(this).edit()
                    .putInt(Prefs.HOUR, hour)
                    .putInt(Prefs.MINUTE, minute)
                    .putBoolean(Prefs.ENABLED, true)
                    .apply();
            enabledSwitch.setChecked(true);
            AlarmScheduler.scheduleNext(this);
            refresh();
            Toast.makeText(this, "Alarm set for " + formatTime(hour, minute), Toast.LENGTH_SHORT).show();
        }, Prefs.hour(this), Prefs.minute(this), DateFormat.is24HourFormat(this)).show();
    }

    private void preview() {
        previewView.setText("Loading today's verse…");
        new Thread(() -> {
            Library.refresh(this, false);
            String code = Prefs.version(this);
            Bible.Verse v = VerseOfDay.today(this);
            String note = VerseOfDay.todayNote(this);
            ContentFetcher.VerseText vt = ContentFetcher.verseText(this, v, code);
            main.post(() -> {
                showPreview(v, vt, note, null, Prefs.explain(this) ? "Loading the explanation…" : null);
                refresh();
            });
            if (Prefs.explain(this)) {
                String ex = Library.explanation(this, v);
                String status = ex != null ? null
                        : "The explanation for this verse isn't ready yet (or there's no internet). "
                        + "Explanations are still being written for some parts of the Bible.";
                main.post(() -> showPreview(v, vt, note, ex, status));
            }
        }).start();
    }

    private void showPreview(Bible.Verse v, ContentFetcher.VerseText vt, String note, String explanation, String status) {
        SpannableStringBuilder sb = new SpannableStringBuilder();
        if (note != null) sb.append(note).append("\n\n");
        int s = sb.length();
        sb.append(v.reference()).append(" (").append(vt.version).append(")\n");
        sb.setSpan(new StyleSpan(Typeface.BOLD), s, sb.length(), 0);
        int t = sb.length();
        sb.append("“").append(vt.text).append("”");
        sb.setSpan(new StyleSpan(Typeface.ITALIC), t, sb.length(), 0);
        if (vt.note != null) sb.append("\n\n").append(vt.note);
        if (explanation != null) sb.append("\n\n").append(Format.explanation(explanation));
        if (status != null) sb.append("\n\n").append(status);
        previewView.setText(sb);
    }

    private void testAlarm() {
        Intent s = new Intent(this, AlarmService.class).setAction(AlarmService.ACTION_START);
        startForegroundService(s);
        AlarmState.ringing = true;
        startActivity(new Intent(this, AlarmActivity.class));
    }

    private void openSettings(String action, boolean withPackage) {
        try {
            Intent i = new Intent(action);
            if (withPackage) i.setData(Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Exception e) {
            try {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception ignored) {
                Toast.makeText(this, "Open Settings > Apps > Verse Alarm to change this.", Toast.LENGTH_LONG).show();
            }
        }
    }

    // ------------------------------------------------------------------ Helpers

    private String formatTime(int hour, int minute) {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, hour);
        c.set(Calendar.MINUTE, minute);
        return DateFormat.getTimeFormat(this).format(c.getTime());
    }

    private static String speedText(int rate) {
        if (rate < 80) return "Slow (" + rate + "%)";
        if (rate > 120) return "Fast (" + rate + "%)";
        return "Normal (" + rate + "%)";
    }

    private LinearLayout card(LinearLayout parent) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(18), dp(16), dp(18), dp(18));
        GradientDrawable d = new GradientDrawable();
        d.setColor(Color.WHITE);
        d.setCornerRadius(dp(16));
        c.setBackground(d);
        c.setElevation(dp(2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dp(14));
        parent.addView(c, lp);
        return c;
    }

    private TextView label(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(12);
        t.setTextColor(GOLD);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setLetterSpacing(0.12f);
        t.setPadding(0, dp(10), 0, dp(4));
        return t;
    }

    private TextView small(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(13);
        t.setTextColor(0xFF666666);
        return t;
    }

    private Button button(String label, boolean primary) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(16);
        b.setTextColor(primary ? Color.WHITE : ACCENT);
        GradientDrawable d = new GradientDrawable();
        d.setColor(primary ? ACCENT : 0xFFEDE7F6);
        d.setCornerRadius(dp(24));
        b.setBackground(d);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        lp.setMargins(0, dp(10), 0, 0);
        b.setLayoutParams(lp);
        return b;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
