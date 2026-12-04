package com.rb.iptvplayer;

import android.content.Context;
import android.util.AttributeSet;

/** Like PosterFrameLayout but 1:1, for radio cards. */
public class SquareFrameLayout extends PosterFrameLayout {
    public SquareFrameLayout(Context c) {
        super(c);
        ratio = 1f;
    }

    public SquareFrameLayout(Context c, AttributeSet a) {
        super(c, a);
        ratio = 1f;
    }
}
