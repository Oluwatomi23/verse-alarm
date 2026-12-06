package com.danielokedara.versealarm;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Page 2: a full Bible reader with several versions side by side and optional explanations. */
class BiblePage extends MainActivity.Page {
    private TextView titleView;
    private LinearLayout versionRow;
    private TextView explainChip;
    private LinearLayout verses;
    private ScrollView scroll;
    private TextView banner;
    private int chapter;           // global chapter ordinal
    private int highlight = -1;    // verse index to highlight once
    private int loadToken;
    private int lastLoadedChapter = -1;

    BiblePage(MainActivity act) {
        super(act);
        chapter = Prefs.get(act).getInt(Prefs.READER_CHAPTER, Bible.chapterOrdinal(act, "JHN", 1));
        if (chapter < 0 || chapter >= Bible.chapterCount(act)) chapter = 0;
    }

    private int dp(float v) { return Theme.dp(act, v); }

    void goTo(int chapterOrdinal, int highlightVerse) {
        chapter = Math.max(0, Math.min(Bible.chapterCount(act) - 1, chapterOrdinal));
        highlight = highlightVerse;
        Prefs.get(act).edit().putInt(Prefs.READER_CHAPTER, chapter).apply();
        if (view != null) load();
    }

    @Override
    View build() {
        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.BG);

        // Header bar
        LinearLayout header = new LinearLayout(act);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(dp(12), dp(10), dp(12), dp(12));
        GradientDrawable hbg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{Theme.NAVY, Theme.BLUE});
        hbg.setCornerRadii(new float[]{0, 0, 0, 0, dp(22), dp(22), dp(22), dp(22)});
        header.setBackground(hbg);

        LinearLayout bar = new LinearLayout(act);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        View prev = Theme.iconButton(act, Theme.ICON_PREV, Theme.WHITE, Theme.alpha(Theme.WHITE, 0.12f), 40);
        prev.setOnClickListener(v -> step(-1));
        bar.addView(prev);
        titleView = Theme.text(act, "", 20, Theme.WHITE, true);
        titleView.setGravity(Gravity.CENTER);
        titleView.setPadding(dp(8), dp(6), dp(8), dp(6));
        titleView.setBackground(Theme.ripple(Theme.rounded(Theme.alpha(Theme.WHITE, 0.0f), dp(14)), Theme.alpha(Theme.WHITE, 0.2f)));
        titleView.setOnClickListener(v -> pickBook());
        bar.addView(titleView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        View saved = Theme.iconButton(act, Theme.ICON_STAR, Theme.GOLD, Theme.alpha(Theme.WHITE, 0.12f), 40);
        saved.setOnClickListener(v -> showSaved());
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(dp(40), dp(40));
        sp.rightMargin = dp(8);
        bar.addView(saved, sp);
        View next = Theme.iconButton(act, Theme.ICON_NEXT, Theme.WHITE, Theme.alpha(Theme.WHITE, 0.12f), 40);
        next.setOnClickListener(v -> step(1));
        bar.addView(next);
        header.addView(bar);

        // Versions + explanations
        HorizontalScrollView hs = new HorizontalScrollView(act);
        hs.setHorizontalScrollBarEnabled(false);
        versionRow = new LinearLayout(act);
        versionRow.setOrientation(LinearLayout.HORIZONTAL);
        versionRow.setPadding(0, dp(10), 0, 0);
        hs.addView(versionRow);
        header.addView(hs);

        // Show / hide explanations
        explainChip = Theme.text(act, "", 15, Theme.NAVY, true);
        explainChip.setGravity(Gravity.CENTER);
        explainChip.setPadding(dp(16), dp(10), dp(16), dp(10));
        explainChip.setOnClickListener(x -> {
            boolean show = !Prefs.readerExplain(act);
            Prefs.get(act).edit().putBoolean(Prefs.READER_EXPLAIN, show).apply();
            buildChips();
            load();
        });
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ep.topMargin = dp(10);
        header.addView(explainChip, ep);
        root.addView(header);

        scroll = new ScrollView(act);
        LinearLayout body = new LinearLayout(act);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(16), dp(12), dp(16), dp(32));
        banner = Theme.text(act, "", 13, Theme.NAVY, true);
        banner.setPadding(dp(12), dp(8), dp(12), dp(8));
        banner.setBackground(Theme.rounded(Theme.GOLD_LIGHT, dp(12)));
        body.addView(banner, Theme.matchWrap(act, 0));
        verses = new LinearLayout(act);
        verses.setOrientation(LinearLayout.VERTICAL);
        body.addView(verses);

        LinearLayout nav = new LinearLayout(act);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setPadding(0, dp(20), 0, 0);
        android.widget.Button p2 = Theme.button(act, "‹  Previous", 2);
        p2.setOnClickListener(v -> step(-1));
        android.widget.Button n2 = Theme.button(act, "Next chapter  ›", 0);
        n2.setOnClickListener(v -> step(1));
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp1.rightMargin = dp(6);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp2.leftMargin = dp(6);
        nav.addView(p2, lp1);
        nav.addView(n2, lp2);
        body.addView(nav);
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return root;
    }

    @Override
    void onShow() {
        view();
        buildChips();
        load();
    }

    private void buildChips() {
        versionRow.removeAllViews();
        List<String> selected = Prefs.readerVersions(act);
        for (String v : Versions.available(act)) {
            TextView chip = chipOnDark(v, selected.contains(v));
            chip.setOnClickListener(x -> {
                List<String> sel = Prefs.readerVersions(act);
                if (sel.contains(v)) {
                    if (sel.size() == 1) {
                        Toast.makeText(act, "Keep at least one version.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    sel.remove(v);
                } else {
                    sel.add(v);
                }
                // keep the app's order
                List<String> ordered = new ArrayList<>();
                for (String a : Versions.available(act)) if (sel.contains(a)) ordered.add(a);
                Prefs.setReaderVersions(act, ordered);
                buildChips();
                load();
            });
            versionRow.addView(chip);
        }
        boolean show = Prefs.readerExplain(act);
        String pct = Library.complete(act) ? "" : "  ·  " + Library.percentDone(act) + "% ready";
        explainChip.setText(show ? "🙈  Hide explanations" : "💡  Show explanations" + pct);
        explainChip.setTextColor(show ? Theme.WHITE : Theme.NAVY);
        GradientDrawable eb = Theme.rounded(show ? Theme.alpha(Theme.WHITE, 0.12f) : Theme.GOLD, dp(22));
        eb.setStroke(dp(1.2f), Theme.GOLD);
        explainChip.setBackground(Theme.ripple(eb, 0x33FFFFFF));
    }

    private TextView chipOnDark(String label, boolean on) {
        TextView t = Theme.text(act, label, 13, on ? Theme.NAVY : Theme.WHITE, true);
        t.setPadding(dp(14), dp(7), dp(14), dp(7));
        GradientDrawable d = Theme.rounded(on ? Theme.GOLD : Theme.alpha(Theme.WHITE, 0.08f), dp(16));
        d.setStroke(dp(1.2f), on ? Theme.GOLD : Theme.alpha(Theme.GOLD, 0.7f));
        t.setBackground(d);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(8);
        t.setLayoutParams(lp);
        return t;
    }

    private void step(int delta) {
        int n = chapter + delta;
        if (n < 0 || n >= Bible.chapterCount(act)) return;
        goTo(n, -1);
        scroll.scrollTo(0, 0);
    }

    // ------------------------------------------------------------------ Loading

    private void load() {
        final int token = ++loadToken;
        final int ch = chapter;
        final Bible.Book book = Bible.bookOfChapter(act, ch);
        final int num = Bible.chapterNumber(act, ch);
        final int first = Bible.chapterFirstVerse(act, ch);
        final int count = Bible.chapterVerseCounts(act)[ch];
        final List<String> versions = Prefs.readerVersions(act);
        final boolean explain = Prefs.readerExplain(act);
        titleView.setText((book.name.equals("Psalms") ? "Psalm" : book.name) + " " + num + "  ▾");

        Reading.Today today = Reading.today(act);
        boolean inToday = false;
        for (int c : today.chapters) if (c == ch) inToday = true;
        if (!today.isPassage() && Bible.chapterOfVerse(act, today.key.index) == ch) inToday = true;
        banner.setText("📅  Part of today's reading · " + today.plan.name);
        banner.setVisibility(inToday ? View.VISIBLE : View.GONE);

        final int keepY = (ch == lastLoadedChapter && highlight < 0) ? scroll.getScrollY() : 0;
        lastLoadedChapter = ch;
        verses.removeAllViews();
        TextView loading = Theme.text(act, "Opening " + book.name + " " + num + "…", 15, Theme.MUTED, false);
        loading.setPadding(0, dp(20), 0, 0);
        verses.addView(loading);

        new Thread(() -> {
            Map<String, List<String>> texts = new HashMap<>();
            texts.put("_KJV", Bible.lines(act, "KJV", first, first + count - 1)); // fallback for sharing
            for (String v : versions) {
                if (Bible.isBundled(v)) {
                    texts.put(v, Bible.lines(act, v, first, first + count - 1));
                } else {
                    texts.put(v, ContentFetcher.chapterText(act, v, book.usfm, num, count));
                }
            }
            act.main.post(() -> {
                if (token == loadToken) render(book, num, first, count, versions, texts, null, explain, keepY);
            });
            if (explain) {
                JSONObject ex = Library.chapterExplanations(act, book.usfm, num);
                act.main.post(() -> {
                    if (token == loadToken) render(book, num, first, count, versions, texts, ex == null ? new JSONObject() : ex, true, -1);
                });
            }
        }).start();
    }

    private void render(Bible.Book book, int num, int first, int count, List<String> versions,
                        Map<String, List<String>> texts, JSONObject explanations, boolean explain, int restoreY) {
        int scrollY = restoreY >= 0 ? restoreY : scroll.getScrollY();
        verses.removeAllViews();
        float size = Prefs.textSize(act);
        View highlightView = null;

        TextView heading = Theme.serif(act, (book.name.equals("Psalms") ? "Psalm" : book.name) + " " + num, 30, Theme.NAVY, false);
        heading.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
        heading.setPadding(0, dp(10), 0, dp(4));
        verses.addView(heading);
        View rule = new View(act);
        rule.setBackground(Theme.rounded(Theme.GOLD, dp(2)));
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(dp(60), dp(3));
        rl.bottomMargin = dp(12);
        verses.addView(rule, rl);

        if (explain && explanations == null) {
            verses.addView(Theme.text(act, "Loading explanations…", 12, Theme.MUTED, false));
        } else if (explain && explanations.length() == 0) {
            TextView t = Theme.text(act, "Explanations for this chapter are still being written. They'll appear here soon.",
                    12, Theme.MUTED, false);
            t.setPadding(0, 0, 0, dp(8));
            verses.addView(t);
        }

        for (int i = 0; i < count; i++) {
            final int verseIndex = first + i;
            final int verseNo = i + 1;
            LinearLayout row = new LinearLayout(act);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(10), dp(8), dp(10), dp(8));
            boolean isSaved = Prefs.isSaved(act, verseIndex);
            boolean isHighlight = verseIndex == highlight;
            if (isHighlight || isSaved) {
                GradientDrawable d = Theme.rounded(isHighlight ? Theme.GOLD_LIGHT : Theme.SKY, dp(12));
                row.setBackground(Theme.ripple(d, Theme.alpha(Theme.BLUE, 0.12f)));
            } else {
                row.setBackground(Theme.ripple(Theme.rounded(Theme.BG, dp(12)), Theme.alpha(Theme.BLUE, 0.12f)));
            }

            for (String v : versions) {
                List<String> list = texts.get(v);
                String text = list != null && i < list.size() ? list.get(i) : "";
                if (text == null || text.isEmpty()) text = "(not included in this version)";
                SpannableStringBuilder sb = new SpannableStringBuilder();
                if (v.equals(versions.get(0))) {
                    String n = verseNo + "  ";
                    sb.append(n);
                    sb.setSpan(new ForegroundColorSpan(Theme.GOLD_DARK), 0, n.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    sb.setSpan(new StyleSpan(Typeface.BOLD), 0, n.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    sb.setSpan(new RelativeSizeSpan(0.8f), 0, n.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                if (versions.size() > 1) {
                    int s = sb.length();
                    sb.append(v).append("  ");
                    sb.setSpan(new ForegroundColorSpan(Theme.BLUE), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    sb.setSpan(new RelativeSizeSpan(0.7f), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    sb.setSpan(new StyleSpan(Typeface.BOLD), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                sb.append(text);
                TextView tv = Theme.serif(act, "", size, Theme.TEXT, false);
                tv.setText(sb);
                if (versions.size() > 1 && !v.equals(versions.get(0))) tv.setPadding(0, dp(4), 0, 0);
                row.addView(tv);
            }

            if (explain && explanations != null) {
                JSONObject e = explanations.optJSONObject(String.valueOf(verseNo));
                if (e != null) row.addView(explanationBox(e));
            }

            final String firstVersion = versions.get(0);
            final List<String> firstList = texts.get(firstVersion);
            final List<String> kjvList = texts.get("_KJV");
            final String shareText = firstList != null && i < firstList.size() && !firstList.get(i).isEmpty()
                    ? firstList.get(i) : (kjvList != null && i < kjvList.size() ? kjvList.get(i) : "");
            row.setOnClickListener(v -> verseActions(verseIndex, shareText, firstVersion));
            LinearLayout.LayoutParams lp = Theme.matchWrap(act, 2);
            verses.addView(row, lp);
            if (isHighlight) highlightView = row;
        }

        if (highlightView != null) {
            final View target = highlightView;
            scroll.post(() -> scroll.smoothScrollTo(0, Math.max(0, target.getTop() - dp(60))));
            highlight = -1;
        } else {
            scroll.post(() -> scroll.scrollTo(0, scrollY));
        }
    }

    private View explanationBox(JSONObject e) {
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable d = Theme.rounded(Theme.WHITE, dp(12));
        d.setStroke(dp(1), Theme.GOLD);
        box.setBackground(d);
        String[][] parts = {{"📜 Context", "c"}, {"💡 Meaning", "m"}, {"🔥 Impact today", "i"}, {"🙏 Prayer", "p"}};
        for (String[] p : parts) {
            String val = e.optString(p[1]);
            if (val.isEmpty()) continue;
            SpannableStringBuilder sb = new SpannableStringBuilder(p[0] + "  ");
            sb.setSpan(new StyleSpan(Typeface.BOLD), 0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new ForegroundColorSpan(Theme.GOLD_DARK), 0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.append(val);
            TextView t = Theme.text(act, "", 14, Theme.TEXT, false);
            t.setText(sb);
            t.setLineSpacing(0, 1.2f);
            t.setPadding(0, dp(2), 0, dp(4));
            box.addView(t);
        }
        LinearLayout.LayoutParams lp = Theme.matchWrap(act, 8);
        box.setLayoutParams(lp);
        return box;
    }

    // ------------------------------------------------------------------ Verse actions

    private void verseActions(int verseIndex, String text, String version) {
        Bible.Verse v = Bible.verse(act, verseIndex);
        boolean saved = Prefs.isSaved(act, verseIndex);
        String[] items = {"🖼️  Share as image", saved ? "⭐  Remove from saved" : "⭐  Save verse", "📋  Copy text"};
        new AlertDialog.Builder(act)
                .setTitle(v.reference())
                .setItems(items, (d, which) -> {
                    if (which == 0) {
                        ShareCard.share(act, text, v.reference(), version);
                    } else if (which == 1) {
                        Prefs.toggleSaved(act, verseIndex);
                        Toast.makeText(act, saved ? "Removed from saved" : "Saved ⭐", Toast.LENGTH_SHORT).show();
                        load();
                    } else {
                        ClipboardManager cm = act.getSystemService(ClipboardManager.class);
                        cm.setPrimaryClip(ClipData.newPlainText("verse", "“" + text + "” — " + v.reference() + " (" + version + ")"));
                        Toast.makeText(act, "Copied", Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }

    private void showSaved() {
        List<Integer> saved = Prefs.saved(act);
        if (saved.isEmpty()) {
            Toast.makeText(act, "Tap any verse and choose ⭐ Save to keep it here.", Toast.LENGTH_LONG).show();
            return;
        }
        String[] items = new String[saved.size()];
        for (int i = 0; i < items.length; i++) {
            Bible.Verse v = Bible.verse(act, saved.get(i));
            String t = v.kjv.length() > 70 ? v.kjv.substring(0, 70) + "…" : v.kjv;
            items[i] = "⭐ " + v.reference() + "\n" + t;
        }
        new AlertDialog.Builder(act)
                .setTitle("Saved verses")
                .setItems(items, (d, which) -> {
                    int idx = saved.get(which);
                    goTo(Bible.chapterOfVerse(act, idx), idx);
                })
                .setNegativeButton("Close", null)
                .show();
    }

    // ------------------------------------------------------------------ Book & chapter picker

    private void pickBook() {
        ScrollView sv = new ScrollView(act);
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(8), dp(16), dp(8));
        sv.addView(box);
        final AlertDialog[] dialog = new AlertDialog[1];
        List<Bible.Book> books = Bible.books(act);
        TextView legend = Theme.text(act, "💡 = explanations ready for the whole book   ◐ = some chapters ready", 12, Theme.MUTED, false);
        legend.setPadding(0, 0, 0, dp(6));
        box.addView(legend);
        for (int part = 0; part < 2; part++) {
            box.addView(Theme.label(act, part == 0 ? "OLD TESTAMENT" : "NEW TESTAMENT"));
            GridLayout grid = new GridLayout(act);
            grid.setColumnCount(3);
            int from = part == 0 ? 0 : 39, to = part == 0 ? 39 : books.size();
            for (int i = from; i < to; i++) {
                Bible.Book b = books.get(i);
                int firstCh = Bible.chapterOrdinal(act, b.usfm, 1);
                int ready = 0;
                for (int c = 0; c < b.verseCounts.length; c++) if (Library.chapterReady(act, firstCh + c)) ready++;
                String mark = ready == b.verseCounts.length ? " 💡" : ready > 0 ? " ◐" : "";
                TextView t = Theme.text(act, b.name + mark, 13, Theme.NAVY, true);
                t.setGravity(Gravity.CENTER);
                t.setMaxLines(1);
                t.setPadding(dp(4), dp(10), dp(4), dp(10));
                GradientDrawable bg = Theme.rounded(part == 0 ? Theme.SKY : Theme.GOLD_LIGHT, dp(10));
                t.setBackground(Theme.ripple(bg, Theme.alpha(Theme.BLUE, 0.2f)));
                GridLayout.LayoutParams lp = new GridLayout.LayoutParams(
                        GridLayout.spec(GridLayout.UNDEFINED, 1f), GridLayout.spec(GridLayout.UNDEFINED, 1f));
                lp.width = 0;
                lp.setMargins(dp(3), dp(3), dp(3), dp(3));
                t.setOnClickListener(v -> {
                    if (dialog[0] != null) dialog[0].dismiss();
                    pickChapter(b);
                });
                grid.addView(t, lp);
            }
            box.addView(grid);
        }
        dialog[0] = new AlertDialog.Builder(act).setTitle("Choose a book").setView(sv)
                .setNegativeButton("Cancel", null).show();
    }

    private void pickChapter(Bible.Book b) {
        if (b.verseCounts.length == 1) {
            goTo(Bible.chapterOrdinal(act, b.usfm, 1), -1);
            return;
        }
        ScrollView sv = new ScrollView(act);
        GridLayout grid = new GridLayout(act);
        grid.setColumnCount(6);
        grid.setPadding(dp(16), dp(8), dp(16), dp(8));
        sv.addView(grid);
        final AlertDialog[] dialog = new AlertDialog[1];
        for (int c = 1; c <= b.verseCounts.length; c++) {
            final int chapterNo = c;
            boolean ready = Library.chapterReady(act, Bible.chapterOrdinal(act, b.usfm, c));
            TextView t = Theme.text(act, ready ? c + "💡" : String.valueOf(c), ready ? 13 : 15, Theme.NAVY, true);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(10), 0, dp(10));
            GradientDrawable cbg = Theme.rounded(ready ? Theme.GOLD_LIGHT : Theme.SKY, dp(10));
            if (ready) cbg.setStroke(dp(1), Theme.GOLD);
            t.setBackground(Theme.ripple(cbg, Theme.alpha(Theme.BLUE, 0.2f)));
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams(
                    GridLayout.spec(GridLayout.UNDEFINED, 1f), GridLayout.spec(GridLayout.UNDEFINED, 1f));
            lp.width = 0;
            lp.setMargins(dp(3), dp(3), dp(3), dp(3));
            t.setOnClickListener(v -> {
                if (dialog[0] != null) dialog[0].dismiss();
                goTo(Bible.chapterOrdinal(act, b.usfm, chapterNo), -1);
                scroll.scrollTo(0, 0);
            });
            grid.addView(t, lp);
        }
        dialog[0] = new AlertDialog.Builder(act).setTitle(b.name + "  ·  💡 = explanations ready").setView(sv)
                .setNegativeButton("Back", (d, w) -> pickBook()).show();
    }
}
