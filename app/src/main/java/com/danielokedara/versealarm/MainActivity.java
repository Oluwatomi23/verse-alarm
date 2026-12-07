package com.danielokedara.versealarm;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The app shell: three pages (Home, Bible, Settings) with a bottom navigation bar. */
public class MainActivity extends Activity {
    public static final String EXTRA_TAB = "tab";
    public static final String EXTRA_VERSE = "verse";

    final Handler main = new Handler(Looper.getMainLooper());
    private FrameLayout content;
    private final Page[] pages = new Page[3];
    private final LinearLayout[] tabs = new LinearLayout[3];
    private final Theme.Icon[] tabIcons = new Theme.Icon[3];
    private final TextView[] tabLabels = new TextView[3];
    private int current = -1;
    private View topInset;
    private LinearLayout nav;
    private Object backCallback;

    /** One screen of the app. */
    abstract static class Page {
        final MainActivity act;
        View view;

        Page(MainActivity act) { this.act = act; }

        abstract View build();

        void onShow() {}

        void onDestroy() {}

        View view() {
            if (view == null) view = build();
            return view;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        AlarmService.createChannels(this);
        setContentView(buildShell());
        handleIntent(getIntent());
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (intent != null && (intent.hasExtra(EXTRA_TAB) || intent.hasExtra(EXTRA_VERSE))) handleIntent(intent);
    }

    private void handleIntent(Intent intent) {
        int verse = intent != null ? intent.getIntExtra(EXTRA_VERSE, -1) : -1;
        if (verse >= 0 && verse < PlanMath.TOTAL_VERSES) {
            openBible(Bible.chapterOfVerse(this, verse), verse);
        } else {
            showTab(intent != null ? intent.getIntExtra(EXTRA_TAB, 0) : 0);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        AlarmScheduler.scheduleNext(this);
        if (current >= 0) pages[current].onShow();
        new Thread(() -> {
            VoiceRules.removeOldDownloads(this);
            Versions.refresh(this, false);
            Library.refresh(this, false);
            Hymns.refresh(this, false);
            main.post(() -> {
                if (current >= 0 && !isFinishing()) pages[current].onShow();
            });
        }).start();
    }

    @Override
    protected void onDestroy() {
        for (Page p : pages) if (p != null) p.onDestroy();
        super.onDestroy();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (current >= 0) pages[current].onShow();
    }

    private View buildShell() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.BG);

        topInset = new View(this);
        topInset.setBackgroundColor(Theme.NAVY);
        root.addView(topInset, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0));

        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setBackgroundColor(Theme.WHITE);
        nav.setElevation(Theme.dp(this, 12));
        String[] names = {"Alarm", "Bible", "Settings"};
        int[] icons = {Theme.ICON_ALARM, Theme.ICON_BOOK, Theme.ICON_SETTINGS};
        for (int i = 0; i < 3; i++) {
            final int index = i;
            // Each tab: icon centred above its label, all tabs the same size so they line up.
            LinearLayout tab = new LinearLayout(this);
            tab.setOrientation(LinearLayout.VERTICAL);
            tab.setGravity(Gravity.CENTER);
            tab.setBackground(Theme.ripple(Theme.rounded(Theme.WHITE, 0), Theme.alpha(Theme.BLUE, 0.15f)));
            View pill = new View(this);
            tabIcons[i] = new Theme.Icon(icons[i], Theme.MUTED);
            pill.setBackground(tabIcons[i]);
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(Theme.dp(this, 24), Theme.dp(this, 24));
            ip.gravity = Gravity.CENTER_HORIZONTAL;
            tab.addView(pill, ip);
            tabLabels[i] = Theme.text(this, names[i], 12, Theme.MUTED, true);
            tabLabels[i].setGravity(Gravity.CENTER);
            tabLabels[i].setSingleLine(true);
            tabLabels[i].setIncludeFontPadding(false);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Theme.dp(this, 4);
            tab.addView(tabLabels[i], lp);
            tab.setOnClickListener(v -> showTab(index));
            tabs[i] = tab;
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, Theme.dp(this, 60), 1f);
            tp.setMargins(Theme.dp(this, 6), Theme.dp(this, 6), Theme.dp(this, 6), Theme.dp(this, 6));
            nav.addView(tab, tp);
        }
        root.addView(nav, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Android 15+ draws behind the system bars: pad the top strip and the navigation bar.
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int top, left, right, bottom;
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(android.view.WindowInsets.Type.systemBars());
                top = bars.top;
                left = bars.left;
                right = bars.right;
                bottom = bars.bottom;
            } else {
                top = insets.getSystemWindowInsetTop();
                left = insets.getSystemWindowInsetLeft();
                right = insets.getSystemWindowInsetRight();
                bottom = insets.getSystemWindowInsetBottom();
            }
            topInset.getLayoutParams().height = top;
            topInset.requestLayout();
            nav.setPadding(left, 0, right, bottom);
            return insets;
        });
        return root;
    }

    void showTab(int index) {
        if (index < 0 || index > 2) index = 0;
        if (pages[index] == null) {
            pages[index] = index == 0 ? new HomePage(this) : index == 1 ? new BiblePage(this) : new SettingsPage(this);
        }
        content.removeAllViews();
        content.addView(pages[index].view(), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        current = index;
        for (int i = 0; i < 3; i++) {
            boolean on = i == index;
            tabIcons[i].setColor(on ? Theme.BLUE : Theme.MUTED);
            tabLabels[i].setTextColor(on ? Theme.BLUE : Theme.MUTED);
            View icon = tabs[i].getChildAt(0);
            icon.setBackground(tabIcons[i]);
            tabs[i].getChildAt(0).setAlpha(on ? 1f : 0.85f);
            tabs[i].setBackground(Theme.ripple(on ? Theme.rounded(Theme.SKY, Theme.dp(this, 16))
                    : Theme.rounded(Theme.WHITE, 0), Theme.alpha(Theme.BLUE, 0.15f)));
        }
        pages[index].onShow();
        updateBackHandling();
    }

    /** Opens the Bible page at a chapter, optionally highlighting a verse (-1 for none). */
    void openBible(int chapterOrdinal, int highlightVerse) {
        if (pages[1] == null) pages[1] = new BiblePage(this);
        ((BiblePage) pages[1]).goTo(chapterOrdinal, highlightVerse);
        showTab(1);
    }

    void refreshAll() {
        for (Page p : pages) if (p != null && p.view != null && p != pages[current]) p.view = null;
        if (current >= 0) pages[current].onShow();
    }

    /** Back on the Bible or Settings page goes to Home; on Home it leaves the app. */
    private void updateBackHandling() {
        if (Build.VERSION.SDK_INT < 33) return;
        android.window.OnBackInvokedDispatcher d = getOnBackInvokedDispatcher();
        if (current != 0 && backCallback == null) {
            android.window.OnBackInvokedCallback cb = () -> showTab(0);
            d.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb);
            backCallback = cb;
        } else if (current == 0 && backCallback != null) {
            d.unregisterOnBackInvokedCallback((android.window.OnBackInvokedCallback) backCallback);
            backCallback = null;
        }
    }

    @Override
    public void onBackPressed() {
        if (current != 0) showTab(0);
        else super.onBackPressed();
    }

    // ------------------------------------------------------------------ Shared helpers

    private static final int REQ_PICK_AUDIO = 41;
    private java.util.function.Consumer<java.util.List<android.net.Uri>> audioPicked;

    /** Lets the user pick one or more audio files from the phone. */
    void pickAudio(java.util.function.Consumer<java.util.List<android.net.Uri>> onPicked) {
        audioPicked = onPicked;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("audio/*");
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        try {
            startActivityForResult(i, REQ_PICK_AUDIO);
        } catch (Exception e) {
            android.widget.Toast.makeText(this, "No file picker found on this phone.", android.widget.Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_PICK_AUDIO || resultCode != RESULT_OK || data == null) return;
        java.util.List<android.net.Uri> uris = new java.util.ArrayList<>();
        if (data.getClipData() != null) {
            for (int k = 0; k < data.getClipData().getItemCount(); k++) uris.add(data.getClipData().getItemAt(k).getUri());
        } else if (data.getData() != null) {
            uris.add(data.getData());
        }
        if (uris.isEmpty()) return;
        if (audioPicked != null) {
            audioPicked.accept(uris);
        } else { // the app was restarted while the picker was open: add them directly
            new Thread(() -> {
                for (android.net.Uri u : uris) MyHymns.add(this, u);
                main.post(() -> {
                    if (current >= 0) pages[current].onShow();
                });
            }).start();
        }
        audioPicked = null;
    }

    void testAlarm(boolean withChime) {
        Intent s = new Intent(this, AlarmService.class)
                .setAction(withChime ? AlarmService.ACTION_START : AlarmService.ACTION_LISTEN);
        startForegroundService(s);
        AlarmState.ringing = true;
        AlarmState.listenOnly = !withChime;
        startActivity(new Intent(this, AlarmActivity.class));
    }
}
