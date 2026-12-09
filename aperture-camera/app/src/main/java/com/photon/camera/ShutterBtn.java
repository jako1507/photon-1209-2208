package com.photon.camera;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

public class ShutterBtn extends View {
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    public boolean video, recording, paused;

    public ShutterBtn(Context c) {
        super(c);
        ring.setStyle(Paint.Style.STROKE); ring.setColor(Color.WHITE);
        setClickable(true); setLongClickable(true);
    }
    private float dp(float v) { return v * getResources().getDisplayMetrics().density; }

    @Override protected void onDraw(Canvas c) {
        float cx = getWidth() / 2f, cy = getHeight() / 2f, rad = Math.min(cx, cy);
        ring.setStrokeWidth(dp(3.5f));
        ring.setAlpha(recording ? 160 : 255);
        c.drawCircle(cx, cy, rad - dp(2), ring);
        float inner = rad - dp(8);
        if (recording) {
            float s = dp(14);
            fill.setColor(paused ? Color.parseColor("#D0A268") : Color.parseColor("#D0453B"));
            r.set(cx - s, cy - s, cx + s, cy + s);
            c.drawRoundRect(r, dp(5), dp(5), fill);
        } else if (video) {
            fill.setColor(Color.parseColor("#D0453B"));
            c.drawCircle(cx, cy, inner * 0.72f, fill);
        } else {
            fill.setColor(Color.WHITE);
            c.drawCircle(cx, cy, inner, fill);
        }
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getAction()) {
            case MotionEvent.ACTION_DOWN: animate().scaleX(0.92f).scaleY(0.92f).setDuration(90).start(); break;
            case MotionEvent.ACTION_UP: animate().scaleX(1f).scaleY(1f).setDuration(120).start(); performClick(); break;
            case MotionEvent.ACTION_CANCEL: animate().scaleX(1f).scaleY(1f).setDuration(120).start(); break;
        }
        return true;
    }
    @Override public boolean performClick() { return super.performClick(); }
}
