package com.photon.camera;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.View;

/** Jonli luma gistogramma (64 bin). */
public class HistogramView extends View {
    private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bg = new Paint();
    private int[] bins;
    private final int accent;

    public HistogramView(Context c, int accent) {
        super(c);
        this.accent = accent;
        bg.setColor(Color.argb(140, 8, 11, 14));
        bar.setColor(accent);
    }

    public void set(int[] b) { bins = b; invalidate(); }

    @Override protected void onDraw(Canvas c) {
        c.drawRoundRect(0, 0, getWidth(), getHeight(), 12, 12, bg);
        if (bins == null) return;
        int max = 1;
        for (int v : bins) if (v > max) max = v;
        float pad = 8f, w = getWidth() - pad * 2, h = getHeight() - pad * 2;
        float bw = w / bins.length;
        for (int i = 0; i < bins.length; i++) {
            float bh = (float) Math.log1p(bins[i]) / (float) Math.log1p(max) * h;
            bar.setAlpha(120 + (int) (135 * (i / (float) bins.length)));
            c.drawRect(pad + i * bw, pad + h - bh, pad + (i + 1) * bw - 1, pad + h, bar);
        }
    }
}
