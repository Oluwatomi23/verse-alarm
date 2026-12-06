package com.danielokedara.versealarm;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Date;

/** Full-screen alarm page shown over the lock screen while today's reading is read aloud. */
public class AlarmActivity extends Activity implements AlarmState.Listener {
    private TextView hymnView;
    private LinearLayout hymnRow;
    private TextView timeView, partView, passageView, refView, versionView, textView, noteView, explView, statusView;
    private Button stopBtn, snoozeBtn;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (Build.VERSION.SDK_INT < 27) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                    | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(buildUi());
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                    () -> {
                        if (!AlarmState.ringing) finish();
                    });
        }
    }

    private int dp(float v) { return Theme.dp(this, v); }

    private View buildUi() {
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Theme.NAVY, Theme.BLUE, Theme.BLUE_BRIGHT});

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(bg);
        root.setPadding(dp(24), dp(32), dp(24), dp(20));
        root.setOnApplyWindowInsetsListener((v, in) -> {
            v.setPadding(dp(24) + in.getSystemWindowInsetLeft(), dp(32) + in.getSystemWindowInsetTop(),
                    dp(24) + in.getSystemWindowInsetRight(), dp(20) + in.getSystemWindowInsetBottom());
            return in.consumeSystemWindowInsets();
        });

        timeView = Theme.text(this, "", 60, Color.WHITE, false);
        timeView.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        timeView.setGravity(Gravity.CENTER);
        root.addView(timeView);

        partView = Theme.text(this, "", 13, Theme.GOLD, true);
        partView.setLetterSpacing(0.1f);
        partView.setGravity(Gravity.CENTER);
        partView.setPadding(0, dp(2), 0, dp(14));
        root.addView(partView);

        ScrollView scroll = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // hymn now playing, with a Skip button
        hymnRow = new LinearLayout(this);
        hymnRow.setOrientation(LinearLayout.HORIZONTAL);
        hymnRow.setGravity(Gravity.CENTER_VERTICAL);
        hymnRow.setPadding(dp(14), dp(10), dp(8), dp(10));
        GradientDrawable hb = Theme.rounded(Theme.alpha(Theme.GOLD, 0.18f), dp(16));
        hb.setStroke(dp(1), Theme.GOLD);
        hymnRow.setBackground(hb);
        hymnView = Theme.text(this, "", 15, Color.WHITE, true);
        hymnRow.addView(hymnView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button skip = Theme.button(this, "Skip ⏭", 1);
        skip.setOnClickListener(v -> sendToService(AlarmService.ACTION_SKIP_HYMN));
        hymnRow.addView(skip);
        content.addView(hymnRow, Theme.matchWrap(this, 0));

        passageView = Theme.text(this, "", 14, Theme.GOLD_LIGHT, true);
        passageView.setPadding(0, dp(10), 0, 0);
        content.addView(passageView);
        noteView = Theme.text(this, "", 13, Theme.NAVY, false);
        noteView.setPadding(dp(12), dp(8), dp(12), dp(8));
        noteView.setBackground(Theme.rounded(Theme.GOLD_LIGHT, dp(12)));
        LinearLayout.LayoutParams np = Theme.matchWrap(this, 8);
        content.addView(noteView, np);

        // the verse card
        LinearLayout verseCard = new LinearLayout(this);
        verseCard.setOrientation(LinearLayout.VERTICAL);
        verseCard.setPadding(dp(18), dp(16), dp(18), dp(18));
        GradientDrawable cardBg = Theme.rounded(Theme.alpha(Color.WHITE, 0.08f), dp(20));
        cardBg.setStroke(dp(1.5f), Theme.alpha(Theme.GOLD, 0.8f));
        verseCard.setBackground(cardBg);
        refView = Theme.text(this, "", 24, Color.WHITE, true);
        verseCard.addView(refView);
        versionView = Theme.text(this, "", 12, Theme.alpha(Color.WHITE, 0.75f), false);
        versionView.setPadding(0, 0, 0, dp(10));
        verseCard.addView(versionView);
        textView = Theme.serif(this, "", 21, Color.WHITE, true);
        verseCard.addView(textView);
        content.addView(verseCard, Theme.matchWrap(this, 12));

        explView = Theme.text(this, "", 15, Theme.alpha(Color.WHITE, 0.92f), false);
        explView.setLineSpacing(0, 1.25f);
        explView.setPadding(dp(4), dp(16), dp(4), 0);
        content.addView(explView);
        statusView = Theme.text(this, "", 13, Theme.alpha(Color.WHITE, 0.7f), false);
        statusView.setPadding(dp(4), dp(12), dp(4), 0);
        content.addView(statusView);

        // replay / share / read row
        LinearLayout tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.HORIZONTAL);
        tools.setGravity(Gravity.CENTER);
        tools.setPadding(0, dp(14), 0, dp(4));
        tools.addView(tool(Theme.ICON_REPLAY, "Replay", v -> sendToService(AlarmService.ACTION_REPLAY)));
        tools.addView(tool(Theme.ICON_SHARE, "Share", v -> share()));
        tools.addView(tool(Theme.ICON_BOOK, "Read", v -> openReading()));
        root.addView(tools);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setPadding(0, dp(12), 0, 0);
        snoozeBtn = Theme.button(this, "Snooze", 2);
        snoozeBtn.setBackground(Theme.ripple(Theme.rounded(Theme.alpha(Color.WHITE, 0.15f), dp(28)), 0x33FFFFFF));
        snoozeBtn.setTextColor(Color.WHITE);
        stopBtn = Theme.button(this, "Stop", 1);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(56), 1f);
        lp.setMargins(dp(6), 0, dp(6), 0);
        buttons.addView(snoozeBtn, lp);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, dp(56), 1f);
        lp2.setMargins(dp(6), 0, dp(6), 0);
        buttons.addView(stopBtn, lp2);
        root.addView(buttons);

        snoozeBtn.setOnClickListener(v -> {
            sendToService(AlarmService.ACTION_SNOOZE);
            finish();
        });
        stopBtn.setOnClickListener(v -> {
            if (AlarmState.ringing) sendToService(AlarmService.ACTION_STOP);
            finish();
        });
        return root;
    }

    private View tool(int icon, String label, View.OnClickListener click) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER);
        View b = Theme.iconButton(this, icon, Theme.NAVY, Theme.GOLD, 52);
        b.setOnClickListener(click);
        t.addView(b);
        TextView l = Theme.text(this, label, 12, Theme.GOLD_LIGHT, true);
        l.setPadding(0, dp(4), 0, 0);
        t.addView(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        t.setLayoutParams(lp);
        return t;
    }

    @Override
    protected void onResume() {
        super.onResume();
        AlarmState.setListener(this);
        onAlarmStateChanged();
    }

    @Override
    protected void onPause() {
        AlarmState.setListener(null);
        super.onPause();
    }

    @Override
    public void onAlarmStateChanged() {
        timeView.setText(DateFormat.getTimeFormat(this).format(new Date()));
        partView.setText(AlarmState.partName == null ? "VERSE OF THE DAY" : AlarmState.partName.toUpperCase());
        setOrHide(passageView, AlarmState.passage == null ? null : "📖  Today's reading: " + AlarmState.passage);
        hymnRow.setVisibility(AlarmState.hymnTitle == null ? View.GONE : View.VISIBLE);
        hymnView.setText(AlarmState.hymnTitle == null ? "" : "🎵  " + AlarmState.hymnTitle);
        refView.setText(AlarmState.reference == null ? "Good morning" : AlarmState.reference);
        versionView.setText(AlarmState.versionCode == null ? "" : Versions.name(AlarmState.versionCode)
                + (AlarmState.passage != null ? "  ·  key verse" : ""));
        textView.setText(AlarmState.text == null ? "" : "“" + AlarmState.text + "”");
        setOrHide(noteView, AlarmState.note);
        explView.setText(AlarmState.explanation == null ? "" : Format.explanation(AlarmState.explanation));
        setOrHide(statusView, AlarmState.status);
        snoozeBtn.setVisibility(AlarmState.ringing && !AlarmState.listenOnly ? View.VISIBLE : View.GONE);
        stopBtn.setText(AlarmState.ringing ? "Stop" : "Close");
    }

    @Override
    public void onBackPressed() {
        // Back shouldn't silently dismiss a ringing alarm; use Stop or Snooze.
        if (!AlarmState.ringing) super.onBackPressed();
    }

    private void share() {
        if (AlarmState.text == null || AlarmState.reference == null) return;
        ShareCard.share(this, AlarmState.text, AlarmState.reference,
                AlarmState.versionCode == null ? "KJV" : AlarmState.versionCode);
    }

    private void openReading() {
        if (AlarmState.ringing) sendToService(AlarmService.ACTION_STOP);
        Intent i = new Intent(this, MainActivity.class)
                .putExtra(MainActivity.EXTRA_TAB, 1)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        if (AlarmState.verseIndex >= 0) i.putExtra(MainActivity.EXTRA_VERSE, AlarmState.verseIndex);
        startActivity(i);
        finish();
    }

    private void sendToService(String action) {
        Intent i = new Intent(this, AlarmService.class).setAction(action);
        try {
            if (AlarmService.ACTION_REPLAY.equals(action)) startForegroundService(i);
            else startService(i);
        } catch (Exception e) {
            try {
                startForegroundService(i);
            } catch (Exception ignored) {
            }
        }
    }

    private void setOrHide(TextView v, String s) {
        v.setText(s == null ? "" : s);
        v.setVisibility(s == null ? View.GONE : View.VISIBLE);
    }
}
