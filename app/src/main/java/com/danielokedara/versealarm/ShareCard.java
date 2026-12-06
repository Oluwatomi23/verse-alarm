package com.danielokedara.versealarm;

import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.net.Uri;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;

/** Draws a verse as a beautiful image and opens the share sheet (WhatsApp, Instagram, Facebook, X, …). */
public final class ShareCard {
    private ShareCard() {}

    private static final int W = 1080, H = 1350;

    public static void share(Context ctx, String text, String reference, String version) {
        try {
            Bitmap bmp = render(text, reference, version);
            File dir = new File(ctx.getCacheDir(), "share");
            if (!dir.exists()) dir.mkdirs();
            File[] old = dir.listFiles();
            if (old != null) {
                for (File f : old) if (System.currentTimeMillis() - f.lastModified() > 60 * 60 * 1000L) f.delete();
            }
            File file = new File(dir, "verse-" + System.currentTimeMillis() + ".png");
            try (FileOutputStream out = new FileOutputStream(file)) {
                bmp.compress(Bitmap.CompressFormat.PNG, 100, out);
            }
            bmp.recycle();
            Uri uri = ShareProvider.uriFor(ctx, file);
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("image/png");
            send.putExtra(Intent.EXTRA_STREAM, uri);
            send.putExtra(Intent.EXTRA_TEXT, "“" + text + "” — " + reference + " (" + version + ")");
            send.setClipData(ClipData.newRawUri("verse", uri));
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            Intent chooser = Intent.createChooser(send, "Share this verse");
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            ctx.startActivity(chooser);
        } catch (Exception e) {
            Toast.makeText(ctx, "Couldn't create the image to share.", Toast.LENGTH_SHORT).show();
        }
    }

    static Bitmap render(String text, String reference, String version) {
        Bitmap bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);

        Paint bg = new Paint();
        bg.setShader(new LinearGradient(0, 0, W, H, new int[]{Theme.NAVY, Theme.BLUE, Theme.BLUE_BRIGHT},
                new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, bg);

        // soft glow
        Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
        glow.setColor(Theme.alpha(Theme.GOLD, 0.10f));
        c.drawCircle(W * 0.85f, H * 0.12f, 300, glow);
        c.drawCircle(W * 0.1f, H * 0.95f, 260, glow);

        // gold frame
        Paint frame = new Paint(Paint.ANTI_ALIAS_FLAG);
        frame.setStyle(Paint.Style.STROKE);
        frame.setStrokeWidth(4);
        frame.setColor(Theme.GOLD);
        c.drawRoundRect(new RectF(54, 54, W - 54, H - 54), 36, 36, frame);
        frame.setStrokeWidth(1.5f);
        frame.setColor(Theme.alpha(Theme.GOLD, 0.6f));
        c.drawRoundRect(new RectF(72, 72, W - 72, H - 72), 28, 28, frame);

        // big quote mark
        Paint quote = new Paint(Paint.ANTI_ALIAS_FLAG);
        quote.setColor(Theme.alpha(Theme.GOLD, 0.85f));
        quote.setTextSize(260);
        quote.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
        c.drawText("“", 120, 330, quote);

        // verse text, shrunk to fit
        TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        tp.setColor(0xFFFFFFFF);
        tp.setTypeface(Typeface.create(Typeface.SERIF, Typeface.NORMAL));
        int textWidth = W - 2 * 150;
        int maxHeight = 700;
        float size = 64;
        StaticLayout layout;
        while (true) {
            tp.setTextSize(size);
            layout = StaticLayout.Builder.obtain(text, 0, text.length(), tp, textWidth)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(0, 1.25f)
                    .build();
            if (layout.getHeight() <= maxHeight || size <= 30) break;
            size -= 3;
        }
        float top = 330 + (maxHeight - Math.min(layout.getHeight(), maxHeight)) / 2f;
        c.save();
        c.translate(150, top);
        layout.draw(c);
        c.restore();

        // reference
        Paint ref = new Paint(Paint.ANTI_ALIAS_FLAG);
        ref.setColor(Theme.GOLD);
        ref.setTextSize(50);
        ref.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        float refY = Math.min(top + layout.getHeight() + 110, H - 230);
        c.drawRect(150, refY - 70, 230, refY - 64, ref);
        c.drawText(reference, 150, refY, ref);
        Paint ver = new Paint(Paint.ANTI_ALIAS_FLAG);
        ver.setColor(0xCCFFFFFF);
        ver.setTextSize(34);
        c.drawText(Versions.name(version), 150, refY + 52, ver);

        // footer
        Paint foot = new Paint(Paint.ANTI_ALIAS_FLAG);
        foot.setColor(Theme.GOLD_LIGHT);
        foot.setTextSize(34);
        foot.setTextAlign(Paint.Align.CENTER);
        foot.setLetterSpacing(0.2f);
        foot.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        c.drawText("✝  VERSE ALARM", W / 2f, H - 120, foot);
        return bmp;
    }
}
