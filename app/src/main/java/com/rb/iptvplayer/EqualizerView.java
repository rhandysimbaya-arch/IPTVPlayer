package com.rb.iptvplayer;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/** Four little bars that dance while the radio is playing. */
public class EqualizerView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private boolean running;

    public EqualizerView(Context c) {
        this(c, null);
    }

    public EqualizerView(Context c, AttributeSet a) {
        super(c, a);
        paint.setColor(0xFFE50914);
    }

    public void setRunning(boolean r) {
        if (running == r) return;
        running = r;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight();
        float barW = w / 7f;
        double t = System.currentTimeMillis();
        for (int i = 0; i < 4; i++) {
            float f = running ? 0.3f + 0.7f * (float) Math.abs(Math.sin(t / (170.0 + i * 61) + i * 1.7)) : 0.25f;
            float left = i * 2 * barW;
            rect.set(left, h * (1 - f), left + barW, h);
            canvas.drawRoundRect(rect, barW / 2, barW / 2, paint);
        }
        if (running) postInvalidateOnAnimation();
    }
}
