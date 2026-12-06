package com.danielokedara.versealarm;

import android.Manifest;
import android.app.NotificationManager;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.BitSet;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Page 1: greeting, today's reading, the alarm, and the artistic "what would you like to read" picker. */
class HomePage extends MainActivity.Page {
    private LinearLayout root;

    HomePage(MainActivity act) { super(act); }

    @Override
    View build() {
        ScrollView scroll = new ScrollView(act);
        scroll.setBackgroundColor(Theme.BG);
        scroll.setFillViewport(true);
        root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(root);
        return scroll;
    }

    @Override
    void onShow() {
        if (root == null) view();
        root.removeAllViews();
        root.addView(header());
        LinearLayout body = new LinearLayout(act);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(16), dp(16), dp(16), dp(24));
        root.addView(body);
        todayCard(body);
        alarmCard(body);
        warnings(body);
        picker(body);
    }

    private int dp(float v) { return Theme.dp(act, v); }

    // ------------------------------------------------------------------ Header

    private View header() {
        LinearLayout h = new LinearLayout(act);
        h.setOrientation(LinearLayout.VERTICAL);
        h.setPadding(dp(20), dp(18), dp(20), dp(22));
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Theme.NAVY, Theme.BLUE});
        bg.setCornerRadii(new float[]{0, 0, 0, 0, dp(28), dp(28), dp(28), dp(28)});
        h.setBackground(bg);

        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        String greet = hour < 12 ? "Good morning" : hour < 17 ? "Good afternoon" : "Good evening";
        String emoji = hour < 12 ? " ☀️" : hour < 17 ? " 🌤️" : " 🌙";
        String name = Prefs.name(act);
        TextView title = Theme.text(act, greet + (name.isEmpty() ? "" : ", " + name) + emoji, 24, Theme.WHITE, true);
        h.addView(title);
        h.addView(Theme.text(act, new SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(new Date()),
                14, Theme.GOLD_LIGHT, false));

        LinearLayout stats = new LinearLayout(act);
        stats.setOrientation(LinearLayout.HORIZONTAL);
        stats.setPadding(0, dp(14), 0, 0);
        int streak = Reading.streak(act);
        stats.addView(statPill("🔥 " + streak + (streak == 1 ? " day" : " days"), "streak"));
        View gap = new View(act);
        stats.addView(gap, new LinearLayout.LayoutParams(dp(10), 1));
        int read = Reading.versesRead(act);
        int pct = Math.round(read * 100f / PlanMath.TOTAL_VERSES);
        stats.addView(statPill("📖 " + pct + "%", "of the Bible"));
        View gap2 = new View(act);
        stats.addView(gap2, new LinearLayout.LayoutParams(dp(10), 1));
        stats.addView(statPill("⭐ " + Prefs.saved(act).size(), "saved"));
        h.addView(stats);
        return h;
    }

    private View statPill(String big, String small) {
        LinearLayout p = new LinearLayout(act);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(dp(14), dp(8), dp(14), dp(8));
        GradientDrawable d = Theme.rounded(Theme.alpha(Theme.WHITE, 0.12f), dp(16));
        d.setStroke(dp(1), Theme.alpha(Theme.GOLD, 0.6f));
        p.setBackground(d);
        p.addView(Theme.text(act, big, 16, Theme.WHITE, true));
        p.addView(Theme.text(act, small, 11, Theme.GOLD_LIGHT, false));
        return p;
    }

    // ------------------------------------------------------------------ Today

    private void todayCard(LinearLayout body) {
        Reading.Today t = Reading.today(act);
        LinearLayout card = Theme.card(act, body);
        card.addView(Theme.label(act, "TODAY'S READING"));

        if (t.note != null) {
            TextView note = Theme.text(act, "🎉 " + t.note, 14, Theme.NAVY, false);
            note.setPadding(dp(12), dp(10), dp(12), dp(10));
            note.setBackground(Theme.rounded(Theme.GOLD_LIGHT, dp(12)));
            card.addView(note, Theme.matchWrap(act, 0));
            card.addView(Theme.spacer(act, 10));
        }

        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView emoji = Theme.text(act, t.plan.emoji, 30, Theme.TEXT, false);
        row.addView(emoji);
        LinearLayout titles = new LinearLayout(act);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(dp(12), 0, 0, 0);
        String heading = t.isPassage() ? Reading.passageTitle(act, t.chapters) : t.key.reference();
        titles.addView(Theme.text(act, heading, 22, Theme.NAVY, true));
        String sub = t.isPassage()
                ? t.plan.name + " • " + Reading.passageVerses(act, t.chapters) + " verses • about "
                + Math.max(1, Math.round(Reading.passageVerses(act, t.chapters) / 9f)) + " min"
                : t.plan.name + " • verse of the day";
        titles.addView(Theme.text(act, sub, 13, Theme.MUTED, false));
        row.addView(titles);
        card.addView(row);

        // key verse
        LinearLayout quote = new LinearLayout(act);
        quote.setOrientation(LinearLayout.HORIZONTAL);
        quote.setPadding(0, dp(14), 0, dp(4));
        View bar = new View(act);
        bar.setBackground(Theme.rounded(Theme.GOLD, dp(2)));
        quote.addView(bar, new LinearLayout.LayoutParams(dp(4), ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout qText = new LinearLayout(act);
        qText.setOrientation(LinearLayout.VERTICAL);
        qText.setPadding(dp(14), 0, 0, 0);
        String version = Prefs.version(act);
        String verseText = textOf(t.key, version);
        qText.addView(Theme.serif(act, "“" + verseText + "”", 18, Theme.TEXT, true));
        TextView ref = Theme.text(act, (t.isPassage() ? "Key verse · " : "") + t.key.reference() + " · " + version,
                13, Theme.GOLD_DARK, true);
        ref.setPadding(0, dp(6), 0, 0);
        qText.addView(ref);
        quote.addView(qText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(quote);

        LinearLayout actions = new LinearLayout(act);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setPadding(0, dp(14), 0, 0);
        Button read = Theme.button(act, t.isPassage() ? "📖  Read passage" : "📖  Read chapter", 0);
        read.setOnClickListener(v -> {
            Reading.markActive(act);
            int chapter = t.isPassage() ? t.chapters[0] : Bible.chapterOfVerse(act, t.key.index);
            act.openBible(chapter, t.key.index);
        });
        actions.addView(read, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        View listen = Theme.iconButton(act, Theme.ICON_PLAY, Theme.NAVY, Theme.GOLD, 46);
        listen.setOnClickListener(v -> {
            Reading.markActive(act);
            act.testAlarm(false);
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(46), dp(46));
        lp.leftMargin = dp(10);
        actions.addView(listen, lp);
        View share = Theme.iconButton(act, Theme.ICON_SHARE, Theme.BLUE, Theme.SKY, 46);
        share.setOnClickListener(v -> ShareCard.share(act, verseText, t.key.reference(), version));
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(dp(46), dp(46));
        lp2.leftMargin = dp(10);
        actions.addView(share, lp2);
        card.addView(actions);
    }

    private String textOf(Bible.Verse v, String version) {
        if (Bible.isBundled(version)) {
            String s = Bible.lines(act, version, v.index, v.index).get(0);
            return s.isEmpty() ? v.kjv : s;
        }
        return v.kjv;
    }

    // ------------------------------------------------------------------ Alarm

    private void alarmCard(LinearLayout body) {
        LinearLayout card = Theme.card(act, body);
        LinearLayout top = new LinearLayout(act);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout left = new LinearLayout(act);
        left.setOrientation(LinearLayout.VERTICAL);
        left.addView(Theme.label(act, "⏰  WAKE-UP ALARM"));
        TextView time = Theme.text(act, formatTime(Prefs.hour(act), Prefs.minute(act)), 48, Theme.NAVY, false);
        time.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        time.setOnClickListener(v -> pickTime());
        left.addView(time);
        top.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Switch on = new Switch(act);
        on.setChecked(Prefs.enabled(act));
        on.setScaleX(1.25f);
        on.setScaleY(1.25f);
        on.setOnCheckedChangeListener((b, checked) -> {
            Prefs.get(act).edit().putBoolean(Prefs.ENABLED, checked).apply();
            AlarmScheduler.scheduleNext(act);
            onShow();
        });
        top.addView(on);
        card.addView(top);

        long next = AlarmScheduler.nextTriggerMillis(act);
        String when;
        if (next < 0) {
            when = "The alarm is off. Switch it on to wake up to God's word.";
        } else {
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(next);
            Calendar now = Calendar.getInstance();
            int days = c.get(Calendar.DAY_OF_YEAR) - now.get(Calendar.DAY_OF_YEAR);
            if (days < 0) days += now.getActualMaximum(Calendar.DAY_OF_YEAR);
            String day = days == 0 ? "today" : days == 1 ? "tomorrow"
                    : new SimpleDateFormat("EEEE", Locale.getDefault()).format(new Date(next));
            when = "Rings " + day + " at " + DateFormat.getTimeFormat(act).format(new Date(next));
        }
        card.addView(Theme.text(act, when, 13, Theme.MUTED, false));

        // repeat days
        LinearLayout days = new LinearLayout(act);
        days.setOrientation(LinearLayout.HORIZONTAL);
        days.setPadding(0, dp(14), 0, dp(2));
        String[] names = {"M", "T", "W", "T", "F", "S", "S"};
        int mask = Prefs.days(act);
        for (int i = 0; i < 7; i++) {
            final int bit = 1 << i;
            boolean selected = (mask & bit) != 0;
            TextView d = Theme.text(act, names[i], 14, selected ? Theme.WHITE : Theme.BLUE, true);
            d.setGravity(Gravity.CENTER);
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.OVAL);
            bg.setColor(selected ? Theme.BLUE : Theme.WHITE);
            bg.setStroke(dp(1.5f), selected ? Theme.BLUE : Theme.GOLD);
            d.setBackground(bg);
            d.setOnClickListener(v -> {
                int m = Prefs.days(act) ^ bit;
                if (m == 0) {
                    Toast.makeText(act, "Keep at least one day.", Toast.LENGTH_SHORT).show();
                    return;
                }
                Prefs.get(act).edit().putInt(Prefs.DAYS, m).apply();
                AlarmScheduler.scheduleNext(act);
                onShow();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(38), 1f);
            lp.setMargins(dp(3), 0, dp(3), 0);
            days.addView(d, lp);
        }
        card.addView(days);

        Button change = Theme.button(act, "Change time", 2);
        change.setOnClickListener(v -> pickTime());
        card.addView(change, Theme.matchWrap(act, 12));
    }

    private void pickTime() {
        new TimePickerDialog(act, (view, hour, minute) -> {
            Prefs.get(act).edit()
                    .putInt(Prefs.HOUR, hour)
                    .putInt(Prefs.MINUTE, minute)
                    .putBoolean(Prefs.ENABLED, true)
                    .apply();
            AlarmScheduler.scheduleNext(act);
            onShow();
            Toast.makeText(act, "Alarm set for " + formatTime(hour, minute), Toast.LENGTH_SHORT).show();
        }, Prefs.hour(act), Prefs.minute(act), DateFormat.is24HourFormat(act)).show();
    }

    private String formatTime(int hour, int minute) {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, hour);
        c.set(Calendar.MINUTE, minute);
        return DateFormat.getTimeFormat(act).format(c.getTime());
    }

    // ------------------------------------------------------------------ Permission warnings

    private void warnings(LinearLayout body) {
        if (Build.VERSION.SDK_INT >= 33
                && act.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            warning(body, "Notifications are off, so the alarm can't show its Stop button.", () ->
                    act.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1));
        }
        if (Build.VERSION.SDK_INT >= 31 && !AlarmScheduler.canScheduleExact(act)) {
            warning(body, "Allow \"Alarms & reminders\" so the alarm rings on time.", () ->
                    openSettings(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, true));
        }
        if (Build.VERSION.SDK_INT >= 34
                && !act.getSystemService(NotificationManager.class).canUseFullScreenIntent()) {
            warning(body, "Allow full-screen alerts so the verse shows on your lock screen.", () ->
                    openSettings(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, true));
        }
        PowerManager pm = act.getSystemService(PowerManager.class);
        if (!pm.isIgnoringBatteryOptimizations(act.getPackageName())) {
            warning(body, "Battery saver may delay the alarm. Tap Fix, find Verse Alarm and choose \"Don't optimise\".", () ->
                    openSettings(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, false));
        }
    }

    private void warning(LinearLayout body, String message, Runnable fix) {
        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(10), dp(10), dp(10));
        GradientDrawable d = Theme.rounded(Theme.GOLD_LIGHT, dp(14));
        d.setStroke(dp(1), Theme.GOLD);
        row.setBackground(d);
        TextView t = Theme.text(act, "⚠️  " + message, 13, Theme.NAVY, false);
        row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button b = Theme.button(act, "Fix", 0);
        b.setOnClickListener(v -> fix.run());
        row.addView(b);
        LinearLayout.LayoutParams lp = Theme.matchWrap(act, 0);
        lp.bottomMargin = dp(12);
        body.addView(row, lp);
    }

    private void openSettings(String action, boolean withPackage) {
        try {
            Intent i = new Intent(action);
            if (withPackage) i.setData(Uri.parse("package:" + act.getPackageName()));
            act.startActivity(i);
        } catch (Exception e) {
            try {
                act.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + act.getPackageName())));
            } catch (Exception ignored) {
                Toast.makeText(act, "Open Settings > Apps > Verse Alarm to change this.", Toast.LENGTH_LONG).show();
            }
        }
    }

    // ------------------------------------------------------------------ Picker

    private void picker(LinearLayout body) {
        TextView h = Theme.text(act, "What would you like to read?", 22, Theme.NAVY, true);
        h.setPadding(dp(2), dp(8), 0, 0);
        body.addView(h);
        TextView sub = Theme.text(act, "Choose a part of the Bible. We'll guide you through it a passage a day, at a "
                + Prefs.paceYears(act) + "-year pace for the whole Bible.", 14, Theme.MUTED, false);
        sub.setPadding(dp(2), dp(4), 0, dp(14));
        body.addView(sub);

        BitSet read = Reading.readChapters(act);
        BitSet heard = Reading.heardVerses(act);
        String currentId = Plans.current(act).id;
        List<Plans.Plan> sections = Plans.sections(act);
        grid(body, sections, read, heard, currentId, false);

        TextView h2 = Theme.text(act, "Or a theme for your season ✨", 20, Theme.NAVY, true);
        h2.setPadding(dp(2), dp(18), 0, 0);
        body.addView(h2);
        TextView sub2 = Theme.text(act, "One hand-picked verse a day on what you need right now.", 14, Theme.MUTED, false);
        sub2.setPadding(dp(2), dp(4), 0, dp(14));
        body.addView(sub2);
        grid(body, Plans.themes(act), read, heard, currentId, true);
    }

    private void grid(LinearLayout body, List<Plans.Plan> plans, BitSet read, BitSet heard, String currentId, boolean themes) {
        int perRow = themes ? 3 : 2;
        LinearLayout row = null;
        for (int i = 0; i < plans.size(); i++) {
            if (i % perRow == 0) {
                row = new LinearLayout(act);
                row.setOrientation(LinearLayout.HORIZONTAL);
                body.addView(row, Theme.matchWrap(act, 0));
            }
            Plans.Plan p = plans.get(i);
            View card = themes ? themeCard(p, heard, p.id.equals(currentId))
                    : sectionCard(p, i, read, heard, p.id.equals(currentId));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(dp(5), dp(5), dp(5), dp(5));
            row.addView(card, lp);
        }
        if (row != null) {
            for (int k = plans.size() % perRow; k != 0 && k < perRow; k++) {
                View filler = new View(act);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 1, 1f);
                lp.setMargins(dp(5), dp(5), dp(5), dp(5));
                row.addView(filler, lp);
            }
        }
    }

    private View sectionCard(Plans.Plan p, int index, BitSet read, BitSet heard, boolean current) {
        FrameLayout f = new FrameLayout(act);
        int[] g = Theme.CARD_GRADIENTS[index % Theme.CARD_GRADIENTS.length];
        GradientDrawable bg = Theme.gradient(g[0], g[1], dp(22));
        if (current) bg.setStroke(dp(3), Theme.GOLD);
        f.setBackground(Theme.ripple(bg, 0x44FFFFFF));
        f.setElevation(dp(current ? 8 : 4));
        f.setMinimumHeight(dp(160));

        LinearLayout inner = new LinearLayout(act);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setPadding(dp(14), dp(14), dp(14), dp(14));

        LinearLayout top = new LinearLayout(act);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView emoji = Theme.text(act, p.emoji, 30, Theme.WHITE, false);
        top.addView(emoji, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        double prog = Plans.progress(act, p, read, heard);
        Theme.Ring ring = new Theme.Ring(act, Theme.alpha(Theme.WHITE, 0.2f), Theme.GOLD, Theme.WHITE);
        ring.set((float) prog, Math.round(prog * 100) + "%");
        top.addView(ring, new LinearLayout.LayoutParams(dp(44), dp(44)));
        inner.addView(top);

        TextView name = Theme.text(act, p.name, 17, Theme.WHITE, true);
        name.setPadding(0, dp(12), 0, 0);
        inner.addView(name);
        TextView desc = Theme.text(act, p.desc, 12, Theme.alpha(Theme.WHITE, 0.8f), false);
        desc.setMaxLines(2);
        inner.addView(desc);

        int[] order = Plans.chapters(act, p);
        int unread = PlanMath.unreadVerses(order, Bible.chapterVerseCounts(act), read);
        String time = unread == 0 ? "✓ Finished"
                : PlanMath.duration(PlanMath.daysLeft(unread, PlanMath.versesPerDay(Prefs.paceYears(act)))) + " left";
        TextView meta = Theme.text(act, current ? "★ READING NOW" : time, 11, current ? Theme.NAVY : Theme.GOLD_LIGHT, true);
        if (current) {
            meta.setBackground(Theme.rounded(Theme.GOLD, dp(10)));
            meta.setPadding(dp(8), dp(3), dp(8), dp(3));
        }
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mp.topMargin = dp(10);
        inner.addView(meta, mp);
        f.addView(inner);
        f.setOnClickListener(v -> choose(p, read, heard));
        return f;
    }

    private View themeCard(Plans.Plan p, BitSet heard, boolean current) {
        LinearLayout c = new LinearLayout(act);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.setPadding(dp(8), dp(14), dp(8), dp(12));
        GradientDrawable bg = Theme.rounded(current ? Theme.SKY : Theme.WHITE, dp(18));
        bg.setStroke(dp(current ? 2.5f : 1.2f), current ? Theme.BLUE : Theme.GOLD);
        c.setBackground(Theme.ripple(bg, Theme.alpha(Theme.BLUE, 0.15f)));
        c.setElevation(dp(2));
        c.addView(Theme.text(act, p.emoji, 28, Theme.TEXT, false));
        TextView name = Theme.text(act, p.name, 13, Theme.NAVY, true);
        name.setGravity(Gravity.CENTER);
        name.setPadding(0, dp(6), 0, 0);
        c.addView(name);
        int ready = Plans.themeVerses(act, p).length;
        String info = current ? "★ Reading" : ready == 0 ? "Coming soon" : ready + " verses";
        TextView meta = Theme.text(act, info, 11, current ? Theme.BLUE : Theme.GOLD_DARK, current);
        meta.setGravity(Gravity.CENTER);
        c.addView(meta);
        c.setOnClickListener(v -> choose(p, Reading.readChapters(act), heard));
        return c;
    }

    private void choose(Plans.Plan p, BitSet read, BitSet heard) {
        if (p.id.equals(Plans.current(act).id)) {
            Toast.makeText(act, "You're already reading " + p.name + " " + p.emoji, Toast.LENGTH_SHORT).show();
            return;
        }
        if (p.isTheme && Plans.themeVerses(act, p).length == 0) {
            Toast.makeText(act, p.name + " verses are still being prepared. Try again in a few days.", Toast.LENGTH_LONG).show();
            return;
        }
        if (Plans.finished(act, p, read, heard)) {
            Toast.makeText(act, "You've already finished " + p.name + ". 🎉 Pick another part.", Toast.LENGTH_LONG).show();
            return;
        }
        Plans.setCurrent(act, p.id);
        boolean changed = Reading.repickToday(act);
        Toast.makeText(act, changed ? p.emoji + "  Now reading " + p.name
                : p.emoji + "  " + p.name + " starts tomorrow", Toast.LENGTH_LONG).show();
        onShow();
        if (view instanceof ScrollView) ((ScrollView) view).smoothScrollTo(0, 0);
    }
}
