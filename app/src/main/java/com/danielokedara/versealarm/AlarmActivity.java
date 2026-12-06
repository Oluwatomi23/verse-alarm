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
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Date;

/** Full-screen alarm page shown over the lock screen while the verse is being read. */
public class AlarmActivity extends Activity implements AlarmState.Listener {
    private TextView timeView, refView, versionView, textView, noteView, explView, statusView;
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
            // Android 13+ back gesture: don't let it silently dismiss a ringing alarm.
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                    () -> {
                        if (!AlarmState.ringing) finish();
                    });
        }
    }

    private View buildUi() {
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFF1E1538, 0xFF3B2A63, 0xFF8A5A2B});

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(bg);
        root.setPadding(dp(24), dp(40), dp(24), dp(24));
        // Keep content clear of the status and navigation bars (Android 15+ always draws edge-to-edge).
        root.setOnApplyWindowInsetsListener((v, in) -> {
            v.setPadding(dp(24) + in.getSystemWindowInsetLeft(), dp(40) + in.getSystemWindowInsetTop(),
                    dp(24) + in.getSystemWindowInsetRight(), dp(24) + in.getSystemWindowInsetBottom());
            return in.consumeSystemWindowInsets();
        });

        timeView = text(56, Color.WHITE, Typeface.create("sans-serif-light", Typeface.NORMAL));
        timeView.setGravity(Gravity.CENTER);
        root.addView(timeView);

        TextView title = text(14, 0xFFF5B841, Typeface.DEFAULT_BOLD);
        title.setText("VERSE OF THE DAY");
        title.setLetterSpacing(0.15f);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, dp(4), 0, dp(16));
        root.addView(title);

        ScrollView scroll = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        refView = text(24, Color.WHITE, Typeface.DEFAULT_BOLD);
        content.addView(refView);
        versionView = text(13, 0xCCFFFFFF, Typeface.DEFAULT);
        versionView.setPadding(0, 0, 0, dp(12));
        content.addView(versionView);
        textView = text(21, Color.WHITE, Typeface.create(Typeface.SERIF, Typeface.ITALIC));
        textView.setLineSpacing(0, 1.25f);
        content.addView(textView);
        noteView = text(13, 0xFFF5B841, Typeface.DEFAULT);
        noteView.setPadding(0, dp(8), 0, 0);
        content.addView(noteView);
        explView = text(16, 0xEEFFFFFF, Typeface.DEFAULT);
        explView.setLineSpacing(0, 1.2f);
        explView.setPadding(0, dp(20), 0, 0);
        content.addView(explView);
        statusView = text(13, 0xAAFFFFFF, Typeface.DEFAULT);
        statusView.setPadding(0, dp(16), 0, 0);
        content.addView(statusView);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setPadding(0, dp(16), 0, 0);
        snoozeBtn = button("Snooze 10 min", 0x33FFFFFF);
        stopBtn = button("Stop", 0xFFF5B841);
        stopBtn.setTextColor(0xFF1E1538);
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
        refView.setText(AlarmState.reference == null ? "Good morning" : AlarmState.reference);
        String version = AlarmState.versionCode == null ? "" : Versions.name(AlarmState.versionCode);
        versionView.setText(AlarmState.partName == null ? version : version + "  ·  " + AlarmState.partName);
        textView.setText(AlarmState.text == null ? "" : "“" + AlarmState.text + "”");
        setOrHide(noteView, AlarmState.note);
        explView.setText(AlarmState.explanation == null ? "" : Format.explanation(AlarmState.explanation));
        setOrHide(statusView, AlarmState.status);
        snoozeBtn.setVisibility(AlarmState.ringing ? View.VISIBLE : View.GONE);
        stopBtn.setText(AlarmState.ringing ? "Stop" : "Close");
    }

    @Override
    public void onBackPressed() {
        // Back shouldn't silently dismiss a ringing alarm; use Stop or Snooze.
        if (!AlarmState.ringing) super.onBackPressed();
    }

    private void sendToService(String action) {
        Intent i = new Intent(this, AlarmService.class).setAction(action);
        try {
            startService(i);
        } catch (Exception e) {
            startForegroundService(i);
        }
    }

    private void setOrHide(TextView v, String s) {
        v.setText(s == null ? "" : s);
        v.setVisibility(s == null ? View.GONE : View.VISIBLE);
    }

    private TextView text(float sp, int color, Typeface tf) {
        TextView t = new TextView(this);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(tf);
        return t;
    }

    private Button button(String label, int color) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(17);
        b.setTextColor(Color.WHITE);
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(28));
        b.setBackground(d);
        return b;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
