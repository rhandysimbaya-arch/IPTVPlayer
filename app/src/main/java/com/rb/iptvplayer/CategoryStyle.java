package com.rb.iptvplayer;

/** Icon and accent color for each channel group. */
public class CategoryStyle {

    public static int icon(String g) {
        if (Categorizer.KIDS.equals(g)) return R.drawable.ic_kids;
        if (Categorizer.NEWS.equals(g)) return R.drawable.ic_news;
        if (Categorizer.MOVIES.equals(g)) return R.drawable.ic_movie;
        if (Categorizer.ENT.equals(g)) return R.drawable.ic_play_circle;
        if (Categorizer.SPORTS.equals(g)) return R.drawable.ic_sports;
        if (Categorizer.MUSIC.equals(g)) return R.drawable.ic_music;
        if (Categorizer.KMUSIC.equals(g)) return R.drawable.ic_headphones;
        if (Categorizer.PH.equals(g)) return R.drawable.ic_place;
        if (Categorizer.DOC.equals(g)) return R.drawable.ic_videocam;
        if (Categorizer.LIFE.equals(g)) return R.drawable.ic_favorite;
        if (Categorizer.EDU.equals(g)) return R.drawable.ic_school;
        if (Categorizer.GENERAL.equals(g)) return R.drawable.ic_apps;
        return R.drawable.ic_tv;
    }

    public static int color(String g) {
        if (Categorizer.KIDS.equals(g)) return 0xFF29B6F6;
        if (Categorizer.NEWS.equals(g)) return 0xFFE50914;
        if (Categorizer.MOVIES.equals(g)) return 0xFF5C6BC0;
        if (Categorizer.ENT.equals(g)) return 0xFF7E57C2;
        if (Categorizer.SPORTS.equals(g)) return 0xFF26A69A;
        if (Categorizer.MUSIC.equals(g)) return 0xFFAB47BC;
        if (Categorizer.KMUSIC.equals(g)) return 0xFFEC407A;
        if (Categorizer.PH.equals(g)) return 0xFFFFA726;
        if (Categorizer.DOC.equals(g)) return 0xFF42A5F5;
        if (Categorizer.LIFE.equals(g)) return 0xFF26C6DA;
        if (Categorizer.EDU.equals(g)) return 0xFF66BB6A;
        if (Categorizer.GENERAL.equals(g)) return 0xFFB71C1C;
        return 0xFF78909C;
    }

    /** A stable vivid color for a name (used for radio cards). */
    public static int hashColor(String s) {
        float hue = (s.hashCode() & 0x7fffffff) % 360;
        return android.graphics.Color.HSVToColor(new float[]{hue, 0.62f, 0.80f});
    }

    public static int statusColor(int status) {
        if (status == Channel.ONLINE) return 0xFF2ECC71;
        if (status == Channel.OFFLINE) return 0xFFFF5252;
        return 0xFF9BA1AE;
    }
}
