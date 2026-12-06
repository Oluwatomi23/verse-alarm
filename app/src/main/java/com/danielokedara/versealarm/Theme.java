package com.danielokedara.versealarm;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Colours, shapes and small view helpers: blue, white and champagne gold. */
public final class Theme {
    private Theme() {}

    // Royal purple, champagne gold and warm ivory. (Names kept from the first design:
    // NAVY = deepest purple, BLUE = main purple, SKY = soft lavender.)
    public static final int NAVY = 0xFF3E2468;
    public static final int BLUE = 0xFF5B3A8E;
    public static final int BLUE_BRIGHT = 0xFF7D5BB5;
    public static final int SKY = 0xFFF2ECF9;
    public static final int WHITE = 0xFFFFFFFF;
    public static final int BG = 0xFFFBF8F2;
    public static final int GOLD = 0xFFC9A45C;        // champagne gold
    public static final int GOLD_LIGHT = 0xFFF5ECD6;
    public static final int GOLD_DARK = 0xFF95702D;
    public static final int TEXT = 0xFF2B1E3F;
    public static final int MUTED = 0xFF7A6F8C;
    public static final int LINE = 0xFFEBE4F1;

    /** Card gradients for the reading-part picker. */
    public static final int[][] CARD_GRADIENTS = {
            {0xFF4A2C7A, 0xFF7D5BB5},
            {0xFF5B3A8E, 0xFF9877C9},
            {0xFF3E2468, 0xFF6E4BA8},
            {0xFF6A4399, 0xFFA48AD0},
            {0xFF52337F, 0xFF8466BD},
            {0xFF45296F, 0xFF7553AE},
    };

    public static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    public static GradientDrawable rounded(int color, float radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radiusPx);
        return d;
    }

    public static GradientDrawable gradient(int from, int to, float radiusPx) {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{from, to});
        d.setCornerRadius(radiusPx);
        return d;
    }

    public static Drawable ripple(Drawable content, int rippleColor) {
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, null);
    }

    public static TextView text(Context c, String s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        return t;
    }

    public static TextView label(Context c, String s) {
        TextView t = text(c, s, 12, GOLD_DARK, true);
        t.setLetterSpacing(0.14f);
        t.setPadding(0, dp(c, 4), 0, dp(c, 6));
        return t;
    }

    public static TextView serif(Context c, String s, float sp, int color, boolean italic) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(Typeface.create(Typeface.SERIF, italic ? Typeface.ITALIC : Typeface.NORMAL));
        t.setLineSpacing(0, 1.3f);
        return t;
    }

    /** Filled pill button. Kinds: 0 = blue, 1 = gold, 2 = soft (sky). */
    public static Button button(Context c, String label, int kind) {
        Button b = new Button(c);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        int bg = kind == 0 ? BLUE : kind == 1 ? GOLD : SKY;
        int fg = kind == 0 ? WHITE : kind == 1 ? NAVY : BLUE;
        b.setTextColor(fg);
        b.setBackground(ripple(rounded(bg, dp(c, 24)), 0x33FFFFFF));
        b.setStateListAnimator(null);
        b.setPadding(dp(c, 18), 0, dp(c, 18), 0);
        b.setMinHeight(dp(c, 46));
        b.setMinimumHeight(dp(c, 46));
        return b;
    }

    /** White rounded card with a soft shadow, added to {@code parent}. */
    public static LinearLayout card(Context c, LinearLayout parent) {
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(c, 18), dp(c, 16), dp(c, 18), dp(c, 18));
        card.setBackground(rounded(WHITE, dp(c, 20)));
        card.setElevation(dp(c, 3));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(c, 2), 0, dp(c, 2), dp(c, 16));
        parent.addView(card, lp);
        return card;
    }

    /** Small selectable chip. */
    public static TextView chip(Context c, String s, boolean selected) {
        TextView t = text(c, s, 14, selected ? WHITE : BLUE, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, 14), dp(c, 8), dp(c, 14), dp(c, 8));
        styleChip(c, t, selected);
        return t;
    }

    public static void styleChip(Context c, TextView t, boolean selected) {
        GradientDrawable d = rounded(selected ? BLUE : WHITE, dp(c, 18));
        d.setStroke(dp(c, 1.5f), selected ? BLUE : GOLD);
        t.setBackground(d);
        t.setTextColor(selected ? WHITE : BLUE);
    }

    public static View spacer(Context c, int heightDp) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(c, heightDp)));
        return v;
    }

    public static LinearLayout.LayoutParams matchWrap(Context c, int topMarginDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(c, topMarginDp);
        return lp;
    }

    // ------------------------------------------------------------------ Icons

    public static final int ICON_ALARM = 0, ICON_BOOK = 1, ICON_SETTINGS = 2, ICON_REPLAY = 3,
            ICON_SHARE = 4, ICON_STAR = 5, ICON_PREV = 6, ICON_NEXT = 7, ICON_PLAY = 8;

    /** Simple line icons drawn in code (no image files needed). */
    public static final class Icon extends Drawable {
        private final int type;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean filled;

        public Icon(int type, int color) {
            this.type = type;
            paint.setColor(color);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }

        public Icon filled(boolean f) {
            filled = f;
            invalidateSelf();
            return this;
        }

        public void setColor(int color) {
            paint.setColor(color);
            invalidateSelf();
        }

        @Override
        public void draw(Canvas canvas) {
            float w = getBounds().width(), h = getBounds().height();
            float s = Math.min(w, h);
            float ox = getBounds().left + (w - s) / 2f, oy = getBounds().top + (h - s) / 2f;
            canvas.save();
            canvas.translate(ox, oy);
            canvas.scale(s / 24f, s / 24f);
            paint.setStrokeWidth(2f);
            paint.setStyle(Paint.Style.STROKE);
            Path p = new Path();
            switch (type) {
                case ICON_ALARM:
                    canvas.drawCircle(12, 13, 7.5f, paint);
                    p.moveTo(12, 9); p.lineTo(12, 13); p.lineTo(15, 15);
                    p.moveTo(3.5f, 6); p.lineTo(6.5f, 3.5f);
                    p.moveTo(20.5f, 6); p.lineTo(17.5f, 3.5f);
                    canvas.drawPath(p, paint);
                    break;
                case ICON_BOOK:
                    p.moveTo(12, 6); p.cubicTo(9.5f, 4.5f, 6, 4.2f, 3, 5); p.lineTo(3, 19);
                    p.cubicTo(6, 18.2f, 9.5f, 18.5f, 12, 20);
                    p.cubicTo(14.5f, 18.5f, 18, 18.2f, 21, 19); p.lineTo(21, 5);
                    p.cubicTo(18, 4.2f, 14.5f, 4.5f, 12, 6); p.lineTo(12, 20);
                    canvas.drawPath(p, paint);
                    break;
                case ICON_SETTINGS:
                    canvas.drawCircle(12, 12, 3, paint);
                    for (int i = 0; i < 8; i++) {
                        double a = Math.PI * 2 * i / 8;
                        float x1 = 12 + (float) Math.cos(a) * 6.5f, y1 = 12 + (float) Math.sin(a) * 6.5f;
                        float x2 = 12 + (float) Math.cos(a) * 9f, y2 = 12 + (float) Math.sin(a) * 9f;
                        canvas.drawLine(x1, y1, x2, y2, paint);
                    }
                    canvas.drawCircle(12, 12, 6.5f, paint);
                    break;
                case ICON_REPLAY:
                    canvas.drawArc(new RectF(4.5f, 4.5f, 19.5f, 19.5f), -60, 300, false, paint);
                    p.moveTo(15.8f, 3.8f); p.lineTo(16.2f, 6.6f); p.lineTo(13.4f, 7.2f);
                    canvas.drawPath(p, paint);
                    paint.setStyle(Paint.Style.FILL);
                    Path tri = new Path();
                    tri.moveTo(10.5f, 9); tri.lineTo(15, 12); tri.lineTo(10.5f, 15); tri.close();
                    canvas.drawPath(tri, paint);
                    break;
                case ICON_SHARE:
                    canvas.drawCircle(18, 5.5f, 2.5f, paint);
                    canvas.drawCircle(6, 12, 2.5f, paint);
                    canvas.drawCircle(18, 18.5f, 2.5f, paint);
                    canvas.drawLine(8.2f, 10.8f, 15.8f, 6.7f, paint);
                    canvas.drawLine(8.2f, 13.2f, 15.8f, 17.3f, paint);
                    break;
                case ICON_STAR:
                    for (int i = 0; i < 10; i++) {
                        double a = -Math.PI / 2 + Math.PI * i / 5;
                        float r = (i % 2 == 0) ? 9.5f : 4f;
                        float x = 12 + (float) Math.cos(a) * r, y = 12.5f + (float) Math.sin(a) * r;
                        if (i == 0) p.moveTo(x, y); else p.lineTo(x, y);
                    }
                    p.close();
                    if (filled) {
                        paint.setStyle(Paint.Style.FILL);
                    }
                    canvas.drawPath(p, paint);
                    break;
                case ICON_PREV:
                    p.moveTo(15, 5); p.lineTo(8, 12); p.lineTo(15, 19);
                    canvas.drawPath(p, paint);
                    break;
                case ICON_NEXT:
                    p.moveTo(9, 5); p.lineTo(16, 12); p.lineTo(9, 19);
                    canvas.drawPath(p, paint);
                    break;
                case ICON_PLAY:
                    paint.setStyle(Paint.Style.FILL);
                    p.moveTo(8, 5); p.lineTo(19, 12); p.lineTo(8, 19); p.close();
                    canvas.drawPath(p, paint);
                    break;
                default:
                    break;
            }
            canvas.restore();
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { paint.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** A view that just shows an icon. */
    public static View iconView(Context c, int type, int color, int sizeDp) {
        View v = new View(c);
        v.setBackground(new Icon(type, color));
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp)));
        return v;
    }

    /** Round icon button. */
    public static View iconButton(Context c, int type, int iconColor, int bgColor, int sizeDp) {
        android.widget.FrameLayout f = new android.widget.FrameLayout(c);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(bgColor);
        f.setBackground(ripple(bg, 0x33FFFFFF));
        View icon = new View(c);
        icon.setBackground(new Icon(type, iconColor));
        int inner = Math.round(sizeDp * 0.5f);
        android.widget.FrameLayout.LayoutParams ip = new android.widget.FrameLayout.LayoutParams(dp(c, inner), dp(c, inner));
        ip.gravity = Gravity.CENTER;
        f.addView(icon, ip);
        f.setLayoutParams(new LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp)));
        f.setClickable(true);
        f.setFocusable(true);
        return f;
    }

    // ------------------------------------------------------------------ Progress ring

    /** Circular progress with text in the middle. */
    public static final class Ring extends View {
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float progress;
        private String text = "";

        public Ring(Context c, int trackColor, int arcColor, int textColor) {
            super(c);
            track.setStyle(Paint.Style.STROKE);
            track.setColor(trackColor);
            arc.setStyle(Paint.Style.STROKE);
            arc.setColor(arcColor);
            arc.setStrokeCap(Paint.Cap.ROUND);
            label.setColor(textColor);
            label.setTextAlign(Paint.Align.CENTER);
            label.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        }

        public void set(float progress, String text) {
            this.progress = Math.max(0, Math.min(1, progress));
            this.text = text;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float s = Math.min(getWidth(), getHeight());
            float stroke = s * 0.11f;
            track.setStrokeWidth(stroke);
            arc.setStrokeWidth(stroke);
            RectF r = new RectF(stroke, stroke, s - stroke, s - stroke);
            canvas.drawArc(r, 0, 360, false, track);
            float sweep = 360 * progress;
            if (progress > 0 && sweep < 6) sweep = 6;
            canvas.drawArc(r, -90, sweep, false, arc);
            label.setTextSize(s * 0.26f);
            canvas.drawText(text, s / 2f, s / 2f - (label.descent() + label.ascent()) / 2f, label);
        }
    }

    public static int alpha(int color, float a) {
        return Color.argb(Math.round(255 * a), Color.red(color), Color.green(color), Color.blue(color));
    }
}
