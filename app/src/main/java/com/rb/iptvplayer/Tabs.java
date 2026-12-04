package com.rb.iptvplayer;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.widget.TextView;

/** The TV | Radio pills at the top of both screens. */
public class Tabs {
    public static void bind(final Activity a, boolean radioSelected) {
        TextView tv = a.findViewById(R.id.tabTv), radio = a.findViewById(R.id.tabRadio);
        style(tv, !radioSelected);
        style(radio, radioSelected);
        tv.setOnClickListener(v -> {
            if (radioSelected) a.finish();
        });
        radio.setOnClickListener(v -> {
            if (!radioSelected) a.startActivity(new Intent(a, RadioActivity.class));
        });
    }

    private static void style(TextView t, boolean on) {
        int fg = on ? 0xFF000000 : 0xFFFFFFFF;
        t.setBackgroundResource(on ? R.drawable.tab_on_bg : R.drawable.tab_off_bg);
        t.setTextColor(fg);
        t.setCompoundDrawableTintList(ColorStateList.valueOf(fg));
    }
}
