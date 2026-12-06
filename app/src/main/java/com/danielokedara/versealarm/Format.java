package com.danielokedara.versealarm;

import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.StyleSpan;

/** Makes the "Context:", "Meaning:", "Impact today:" and "Prayer:" labels bold. */
public final class Format {
    private Format() {}

    private static final String[] LABELS = {"Context:", "Meaning:", "Impact today:", "Prayer:"};

    public static CharSequence explanation(String text) {
        SpannableStringBuilder sb = new SpannableStringBuilder();
        for (String raw : text.split("\n")) {
            String line = raw.trim();
            if (line.isEmpty()) continue;
            if (sb.length() > 0) sb.append("\n\n");
            int start = sb.length();
            sb.append(line);
            for (String label : LABELS) {
                if (line.startsWith(label)) {
                    sb.setSpan(new StyleSpan(Typeface.BOLD), start, start + label.length(),
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    break;
                }
            }
        }
        return sb;
    }
}
