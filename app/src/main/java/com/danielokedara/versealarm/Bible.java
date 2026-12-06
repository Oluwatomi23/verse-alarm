package com.danielokedara.versealarm;

import android.content.Context;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** The full KJV (public domain) is bundled in assets, one verse per line, in canonical order. */
public final class Bible {
    private Bible() {}

    public static final class Book {
        public final String usfm;
        public final String name;
        public final int[] verseCounts;
        public final int startIndex;
        public final int totalVerses;

        Book(String usfm, String name, int[] verseCounts, int startIndex) {
            this.usfm = usfm;
            this.name = name;
            this.verseCounts = verseCounts;
            this.startIndex = startIndex;
            int t = 0;
            for (int c : verseCounts) t += c;
            this.totalVerses = t;
        }
    }

    public static final class Verse {
        public final int index;
        public final Book book;
        public final int chapter;
        public final int verse;
        public final String kjv;

        Verse(int index, Book book, int chapter, int verse, String kjv) {
            this.index = index;
            this.book = book;
            this.chapter = chapter;
            this.verse = verse;
            this.kjv = kjv;
        }

        /** e.g. JHN.3.16 */
        public String usfmRef() { return book.usfm + "." + chapter + "." + verse; }

        /** e.g. John 3:16 */
        public String reference() { return (book.name.equals("Psalms") ? "Psalm" : book.name) + " " + chapter + ":" + verse; }

        /** e.g. "First John, chapter 3, verse 16" so text-to-speech reads it naturally. */
        public String spokenReference() {
            String name = spokenBookName(book.name);
            if (name.equals("Psalms")) name = "Psalm";
            return name + ", chapter " + chapter + ", verse " + verse;
        }
    }

    /** "1 John" -> "First John" so text-to-speech reads it naturally. */
    public static String spokenBookName(String name) {
        if (name.startsWith("1 ")) return "First " + name.substring(2);
        if (name.startsWith("2 ")) return "Second " + name.substring(2);
        if (name.startsWith("3 ")) return "Third " + name.substring(2);
        return name;
    }

    private static List<Book> books;
    private static int total;

    public static synchronized List<Book> books(Context ctx) {
        if (books != null) return books;
        List<Book> list = new ArrayList<>();
        int start = 0;
        try (BufferedReader r = open(ctx, "books.txt")) {
            String line;
            while ((line = r.readLine()) != null) {
                if (line.trim().isEmpty()) continue;
                String[] parts = line.split("\\|");
                String[] counts = parts[2].split(",");
                int[] vc = new int[counts.length];
                for (int i = 0; i < counts.length; i++) vc[i] = Integer.parseInt(counts[i].trim());
                Book b = new Book(parts[0], parts[1], vc, start);
                list.add(b);
                start += b.totalVerses;
            }
        } catch (IOException e) {
            throw new RuntimeException("Could not read books.txt", e);
        }
        books = list;
        total = start;
        return books;
    }

    public static int total(Context ctx) {
        books(ctx);
        return total;
    }

    /** Index of the first verse of a chapter, or -1 if the book/chapter doesn't exist. */
    public static int chapterStart(Context ctx, String usfm, int chapter) {
        for (Book b : books(ctx)) {
            if (!b.usfm.equals(usfm)) continue;
            if (chapter < 1 || chapter > b.verseCounts.length) return -1;
            int start = b.startIndex;
            for (int c = 1; c < chapter; c++) start += b.verseCounts[c - 1];
            return start;
        }
        return -1;
    }

    public static int chapterLength(Context ctx, String usfm, int chapter) {
        for (Book b : books(ctx)) {
            if (b.usfm.equals(usfm) && chapter >= 1 && chapter <= b.verseCounts.length) return b.verseCounts[chapter - 1];
        }
        return 0;
    }

    public static Verse verse(Context ctx, int index) {
        List<Book> bs = books(ctx);
        for (Book b : bs) {
            if (index < b.startIndex + b.totalVerses) {
                int offset = index - b.startIndex;
                int chapter = 1;
                for (int count : b.verseCounts) {
                    if (offset < count) break;
                    offset -= count;
                    chapter++;
                }
                return new Verse(index, b, chapter, offset + 1, lines(ctx, "KJV", index, index).get(0));
            }
        }
        throw new IllegalArgumentException("Verse index out of range: " + index);
    }

    /** Up to 2 verses before and after, from the same chapter, for context. */
    public static String context(Context ctx, Verse v) {
        int count = v.book.verseCounts[v.chapter - 1];
        int fromVerse = Math.max(1, v.verse - 2);
        int toVerse = Math.min(count, v.verse + 2);
        int from = v.index - (v.verse - fromVerse);
        int to = v.index + (toVerse - v.verse);
        List<String> lines = readLines(ctx, from, to);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            sb.append(v.chapter).append(':').append(fromVerse + i).append(' ').append(lines.get(i)).append('\n');
        }
        return sb.toString().trim();
    }

    // ------------------------------------------------------------------ Chapters

    private static int[] chapterVerses;   // verse count per chapter ordinal (0..1188)
    private static int[] chapterStarts;   // first verse index per chapter ordinal
    private static int[] chapterBook;     // book number per chapter ordinal

    private static synchronized void buildChapters(Context ctx) {
        if (chapterVerses != null) return;
        List<Book> bs = books(ctx);
        int n = 0;
        for (Book b : bs) n += b.verseCounts.length;
        int[] cv = new int[n], cs = new int[n], cb = new int[n];
        int k = 0;
        for (int bi = 0; bi < bs.size(); bi++) {
            Book b = bs.get(bi);
            int start = b.startIndex;
            for (int c = 0; c < b.verseCounts.length; c++) {
                cv[k] = b.verseCounts[c];
                cs[k] = start;
                cb[k] = bi;
                start += b.verseCounts[c];
                k++;
            }
        }
        chapterVerses = cv;
        chapterStarts = cs;
        chapterBook = cb;
    }

    public static int chapterCount(Context ctx) {
        buildChapters(ctx);
        return chapterVerses.length;
    }

    public static int[] chapterVerseCounts(Context ctx) {
        buildChapters(ctx);
        return chapterVerses;
    }

    /** Global chapter number (0-based) for a book and chapter, or -1. */
    public static int chapterOrdinal(Context ctx, String usfm, int chapter) {
        buildChapters(ctx);
        List<Book> bs = books(ctx);
        int k = 0;
        for (Book b : bs) {
            if (b.usfm.equals(usfm)) return (chapter >= 1 && chapter <= b.verseCounts.length) ? k + chapter - 1 : -1;
            k += b.verseCounts.length;
        }
        return -1;
    }

    public static Book bookOfChapter(Context ctx, int ordinal) {
        buildChapters(ctx);
        return books(ctx).get(chapterBook[ordinal]);
    }

    /** 1-based chapter number within its book. */
    public static int chapterNumber(Context ctx, int ordinal) {
        buildChapters(ctx);
        Book b = bookOfChapter(ctx, ordinal);
        int first = chapterOrdinal(ctx, b.usfm, 1);
        return ordinal - first + 1;
    }

    public static int chapterFirstVerse(Context ctx, int ordinal) {
        buildChapters(ctx);
        return chapterStarts[ordinal];
    }

    /** Chapter ordinal containing a verse index. */
    public static int chapterOfVerse(Context ctx, int verseIndex) {
        buildChapters(ctx);
        int lo = 0, hi = chapterStarts.length - 1;
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (chapterStarts[mid] <= verseIndex) lo = mid; else hi = mid - 1;
        }
        return lo;
    }

    public static Book book(Context ctx, String usfm) {
        for (Book b : books(ctx)) if (b.usfm.equals(usfm)) return b;
        return books(ctx).get(0);
    }

    /** Text of verses [from, to] in a bundled version (KJV, ASV or WEB). */
    public static List<String> lines(Context ctx, String version, int from, int to) {
        String file = version.equals("ASV") ? "asv.txt" : version.equals("WEB") ? "web.txt" : "kjv.txt";
        String key = file + ":" + from + ":" + to;
        synchronized (CACHE) {
            List<String> hit = CACHE.get(key);
            if (hit != null) return hit;
        }
        List<String> result = readLines(ctx, file, from, to);
        synchronized (CACHE) {
            CACHE.put(key, result);
        }
        return result;
    }

    /** Small cache of recently read verses and chapters. */
    private static final java.util.LinkedHashMap<String, List<String>> CACHE =
            new java.util.LinkedHashMap<String, List<String>>(64, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<String, List<String>> eldest) {
                    return size() > 60;
                }
            };

    public static boolean isBundled(String version) {
        return version.equals("KJV") || version.equals("ASV") || version.equals("WEB");
    }

    private static List<String> readLines(Context ctx, int from, int to) {
        return readLines(ctx, "kjv.txt", from, to);
    }

    private static List<String> readLines(Context ctx, String file, int from, int to) {
        List<String> out = new ArrayList<>();
        try (BufferedReader r = open(ctx, file)) {
            String line;
            int i = 0;
            while ((line = r.readLine()) != null && i <= to) {
                if (i >= from) out.add(line);
                i++;
            }
        } catch (IOException e) {
            throw new RuntimeException("Could not read " + file, e);
        }
        return out;
    }

    private static BufferedReader open(Context ctx, String asset) throws IOException {
        return new BufferedReader(new InputStreamReader(ctx.getAssets().open(asset), StandardCharsets.UTF_8));
    }
}
