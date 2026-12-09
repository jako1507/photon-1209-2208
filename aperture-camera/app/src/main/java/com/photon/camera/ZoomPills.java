package com.photon.camera;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class ZoomPills extends View {
    public interface L { void zoom(float r); }
    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final List<Float> ratios = new ArrayList<>();
    private final List<RectF> hits = new ArrayList<>();
    private int sel = 0;
    private L l;
    private final int accent;

    public ZoomPills(Context c, int accent) {
        super(c); this.accent = accent;
        txt.setTextAlign(Paint.Align.CENTER); txt.setFakeBoldText(true);
    }
    public void setL(L x) { l = x; }
    public void set(List<Float> list) { ratios.clear(); if (list != null) ratios.addAll(list); sel = 0; invalidate(); }
    public void select(float ratio) {
        for (int i = 0; i < ratios.size(); i++)
            if (Math.abs(ratios.get(i) - ratio) < 0.06f) { sel = i; invalidate(); return; }
    }
    private String label(float v) {
        if (v == Math.floor(v)) return String.valueOf((int) v);
        return String.format(Locale.US, "%.1f", v);
    }

    @Override protected void onDraw(Canvas c) {
        hits.clear();
        if (ratios.isEmpty()) return;
        float d = getResources().getDisplayMetrics().density;
        float base = 32 * d, gap = 8 * d, total = -gap;
        float[] ws = new float[ratios.size()];
        for (int i = 0; i < ratios.size(); i++) { ws[i] = i == sel ? base * 1.28f : base; total += ws[i] + gap; }
        float x = (getWidth() - total) / 2f, cy = getHeight() / 2f;
        for (int i = 0; i < ratios.size(); i++) {
            float h = i == sel ? base * 1.28f : base;
            r.set(x, cy - h / 2f, x + ws[i], cy + h / 2f);
            hits.add(new RectF(x - gap / 2, 0, x + ws[i] + gap / 2, getHeight()));
            bg.setColor(i == sel ? Color.argb(235, 20, 26, 32) : Color.argb(160, 14, 18, 23));
            c.drawRoundRect(r, h / 2f, h / 2f, bg);
            txt.setColor(i == sel ? accent : Color.parseColor("#DDE3E9"));
            txt.setTextSize((i == sel ? 12f : 11f) * d);
            c.drawText(label(ratios.get(i)) + (i == sel ? "×" : ""), x + ws[i] / 2f, cy + txt.getTextSize() / 3f, txt);
            x += ws[i] + gap;
        }
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() != MotionEvent.ACTION_DOWN) return true;
        for (int i = 0; i < hits.size(); i++) {
            if (hits.get(i).contains(e.getX(), e.getY())) {
                sel = i; invalidate();
                if (l != null) l.zoom(ratios.get(i));
                return true;
            }
        }
        return true;
    }
}
