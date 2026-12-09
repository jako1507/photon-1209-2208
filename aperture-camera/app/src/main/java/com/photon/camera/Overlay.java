package com.photon.camera;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.View;

public class Overlay extends View {
    public interface L { void tap(float x, float y); void ev(float norm); }
    private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint box = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sun = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lev = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint levOk = new Paint(Paint.ANTI_ALIAS_FLAG);
    private L l;
    public boolean showGrid = true, showLevel = false;
    private final Rect pr = new Rect();
    private float roll = 0f;
    private float cx = -1, cy = -1, size, alpha, sunY, sunX;
    private boolean sunOn, drag;
    private ValueAnimator an;
    private final float bottomInset;
    private final Runnable hideSun = () -> { sunOn = false; invalidate(); };

    public Overlay(Context c, int accent) {
        super(c);
        grid.setColor(Color.argb(60, 255, 255, 255)); grid.setStrokeWidth(1f);
        box.setStyle(Paint.Style.STROKE); box.setStrokeWidth(2f); box.setColor(accent);
        sun.setStyle(Paint.Style.STROKE); sun.setStrokeWidth(2f); sun.setColor(accent);
        lev.setColor(Color.argb(200, 255, 255, 255)); lev.setStrokeWidth(2f);
        levOk.setColor(accent); levOk.setStrokeWidth(3f);
        bottomInset = dp(172);
    }
    public void setL(L x) { l = x; }
    public void setPreviewRect(Rect r) { pr.set(r); invalidate(); }
    public void setRoll(float r) { roll = roll * 0.82f + r * 0.18f; if (showLevel) invalidate(); }
    private float dp(float v) { return v * getResources().getDisplayMetrics().density; }
    private float maxY() { return Math.min(pr.bottom - dp(16), getHeight() - bottomInset); }

    public void focusAt(float x, float y) {
        if (pr.isEmpty()) return;
        cx = Math.max(pr.left + dp(22), Math.min(pr.right - dp(22), x));
        cy = Math.max(pr.top + dp(22), Math.min(maxY(), y));
        sunX = cx + dp(56);
        if (sunX + dp(18) > getWidth() - dp(8)) sunX = cx - dp(56);
        sunY = Math.max(trackTop(), Math.min(trackBot(), cy));
        sunOn = true;
        removeCallbacks(hideSun); postDelayed(hideSun, 4200);
        if (an != null) an.cancel();
        an = ValueAnimator.ofFloat(0f, 1f); an.setDuration(1600);
        an.addUpdateListener(a -> {
            float f = (float) a.getAnimatedValue();
            size = dp(76) * (1f + 0.45f * Math.max(0f, 1f - f * 4f));
            alpha = f < 0.12f ? f / 0.12f : (f > 0.8f ? (1f - f) / 0.2f : 1f);
            invalidate();
        });
        an.start();
        if (l != null) l.tap(cx, cy);
    }
    private float trackTop() { return Math.max(pr.top + dp(10), cy - dp(62)); }
    private float trackBot() {
        float b = Math.min(Math.min(pr.bottom - dp(10), getHeight() - bottomInset), cy + dp(62));
        return Math.max(b, trackTop() + dp(20));
    }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        Rect draw = new Rect(pr);
        if (!draw.intersect(new Rect(0, 0, w, h))) draw.set(0, 0, 0, 0);
        if (showGrid && !pr.isEmpty() && !draw.isEmpty()) {
            c.save(); c.clipRect(draw);
            for (int i = 1; i < 3; i++) {
                float gx = pr.left + pr.width() * i / 3f, gy = pr.top + pr.height() * i / 3f;
                c.drawLine(gx, draw.top, gx, draw.bottom, grid);
                c.drawLine(draw.left, gy, draw.right, gy, grid);
            }
            c.restore();
        }
        if (showLevel && !pr.isEmpty()) {
            float lcx = pr.centerX(), lcy = pr.top + pr.height() * 0.5f;
            boolean flat = Math.abs(roll) < 1.5f;
            c.save(); c.translate(lcx, lcy); c.rotate(flat ? 0 : -roll);
            Paint p = flat ? levOk : lev;
            float len = flat ? dp(52) : dp(26);
            c.drawLine(-len, 0, -dp(8), 0, p); c.drawLine(dp(8), 0, len, 0, p);
            c.restore();
            c.drawLine(lcx - dp(6), lcy, lcx + dp(6), lcy, levOk);
        }
        if (cx >= 0 && alpha > 0.01f) {
            box.setAlpha((int) (255 * alpha));
            float r = size / 2f, t = dp(7);
            c.drawRect(cx - r, cy - r, cx + r, cy + r, box);
            c.drawLine(cx, cy - r, cx, cy - r + t, box);
            c.drawLine(cx, cy + r, cx, cy + r - t, box);
            c.drawLine(cx - r, cy, cx - r + t, cy, box);
            c.drawLine(cx + r, cy, cx + r - t, cy, box);
        }
        if (sunOn && cx >= 0) {
            float top = trackTop(), bot = trackBot();
            sun.setAlpha(180); c.drawLine(sunX, top, sunX, bot, sun);
            sun.setAlpha(255); c.drawCircle(sunX, sunY, dp(9), sun);
            for (int i = 0; i < 8; i++) {
                double a = i * Math.PI / 4;
                c.drawLine(sunX + (float) Math.cos(a) * dp(12), sunY + (float) Math.sin(a) * dp(12),
                        sunX + (float) Math.cos(a) * dp(16), sunY + (float) Math.sin(a) * dp(16), sun);
            }
        }
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        if (e.getAction() == MotionEvent.ACTION_DOWN) {
            if (sunOn && Math.abs(x - sunX) < dp(28) && Math.abs(y - sunY) < dp(36)) { drag = true; removeCallbacks(hideSun); }
            else if (pr.contains((int) x, (int) y) && y < getHeight() - bottomInset + dp(30)) focusAt(x, y);
            return true;
        }
        if (drag) {
            float top = trackTop(), bot = trackBot();
            sunY = Math.max(top, Math.min(bot, y));
            float mid = (top + bot) / 2f, half = Math.max(1f, (bot - top) / 2f);
            if (l != null) l.ev((mid - sunY) / half);
            invalidate();
            if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) { drag = false; postDelayed(hideSun, 3000); }
        }
        return true;
    }
}
