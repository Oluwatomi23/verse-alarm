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
        public String reference() { return book.name + " " + chapter + ":" + verse; }

        /** e.g. "First John, chapter 3, verse 16" so text-to-speech reads it naturally. */
        public String spokenReference() {
            String name = book.name;
            if (name.startsWith("1 ")) name = "First " + name.substring(2);
            else if (name.startsWith("2 ")) name = "Second " + name.substring(2);
            else if (name.startsWith("3 ")) name = "Third " + name.substring(2);
            if (name.equals("Psalms")) name = "Psalm";
            return name + ", chapter " + chapter + ", verse " + verse;
        }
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
                return new Verse(index, b, chapter, offset + 1, readLines(ctx, index, index).get(0));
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

    private static List<String> readLines(Context ctx, int from, int to) {
        List<String> out = new ArrayList<>();
        try (BufferedReader r = open(ctx, "kjv.txt")) {
            String line;
            int i = 0;
            while ((line = r.readLine()) != null && i <= to) {
                if (i >= from) out.add(line);
                i++;
            }
        } catch (IOException e) {
            throw new RuntimeException("Could not read kjv.txt", e);
        }
        return out;
    }

    private static BufferedReader open(Context ctx, String asset) throws IOException {
        return new BufferedReader(new InputStreamReader(ctx.getAssets().open(asset), StandardCharsets.UTF_8));
    }
}
