package com.photon.camera;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

public class ModeStrip extends View {
    public interface L { void mode(int i); }
    private final String[] labels = {"TUN", "PORTRET", "FOTO", "VIDEO", "PRO"};
    private final Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int index = 2;
    private float off, lastX;
    private boolean drag;
    private L l;
    private final int accent;

    public ModeStrip(Context c, int accent) {
        super(c); this.accent = accent;
        txt.setTextAlign(Paint.Align.CENTER); txt.setFakeBoldText(true);
        dot.setColor(accent);
    }
    public void setL(L x) { l = x; }
    public int index() { return index; }
    public void setIndex(int i) { index = Math.max(0, Math.min(labels.length - 1, i)); off = 0; invalidate(); }
    private float step() { return 92 * getResources().getDisplayMetrics().density; }

    @Override protected void onDraw(Canvas c) {
        float d = getResources().getDisplayMetrics().density;
        float cx = getWidth() / 2f + off, cy = getHeight() / 2f;
        for (int i = 0; i < labels.length; i++) {
            float x = cx + (i - index) * step();
            if (x < -step() || x > getWidth() + step()) continue;
            boolean on = i == index && Math.abs(off) < step() / 2f;
            float dist = Math.abs(x - getWidth() / 2f) / step();
            int a = on ? 255 : (int) (200 * Math.max(0.25f, 1f - dist * 0.45f));
            txt.setTextSize(11 * d);
            txt.setColor(on ? accent : Color.argb(a, 152, 161, 170));
            txt.setLetterSpacing(0.12f);
            c.drawText(labels[i], x, cy + 4 * d, txt);
        }
        c.drawCircle(getWidth() / 2f, getHeight() - 3 * d, 2.2f * d, dot);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getAction()) {
            case MotionEvent.ACTION_DOWN: lastX = e.getX(); drag = true; return true;
            case MotionEvent.ACTION_MOVE:
                if (drag) {
                    off += e.getX() - lastX; lastX = e.getX();
                    while (off > step() / 2f && index > 0) { index--; off -= step(); }
                    while (off < -step() / 2f && index < labels.length - 1) { index++; off += step(); }
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                drag = false;
                if (Math.abs(off) < 6 && e.getAction() == MotionEvent.ACTION_UP) {
                    int tap = index + Math.round((e.getX() - getWidth() / 2f) / step());
                    if (tap >= 0 && tap < labels.length) index = tap;
                }
                off = 0; invalidate();
                if (l != null) l.mode(index);
                performClick();
                return true;
        }
        return true;
    }
    @Override public boolean performClick() { return super.performClick(); }
}
