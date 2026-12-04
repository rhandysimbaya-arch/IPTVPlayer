package com.rb.iptvplayer;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

/** A frame that is always 2:3 (portrait), like a movie poster, and sizes its logo plate to fit. */
public class PosterFrameLayout extends FrameLayout {
    protected float ratio = 1.5f;

    public PosterFrameLayout(Context c) {
        super(c);
    }

    public PosterFrameLayout(Context c, AttributeSet a) {
        super(c, a);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = MeasureSpec.getSize(widthMeasureSpec);
        super.onMeasure(widthMeasureSpec,
                MeasureSpec.makeMeasureSpec((int) (w * ratio), MeasureSpec.EXACTLY));
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        View plate = findViewById(R.id.plate);
        if (plate != null) {
            int s = (int) (w * 0.6f);
            ViewGroup.LayoutParams lp = plate.getLayoutParams();
            if (lp.width != s || lp.height != s) {
                lp.width = s;
                lp.height = s;
                plate.setLayoutParams(lp);
            }
        }
    }
}
