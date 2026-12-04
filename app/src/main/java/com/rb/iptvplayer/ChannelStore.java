package com.rb.iptvplayer;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.FileInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Saved channels, kept in a JSON file in the app's private storage. Use from the main thread. */
public class ChannelStore {
    private static ChannelStore instance;

    private static ChannelStore radioInstance;

    public static synchronized ChannelStore get(Context c) {
        if (instance == null) instance = new ChannelStore(c.getApplicationContext(), "channels.json", "recent", false);
        return instance;
    }

    /** Separate saved list for radio stations. */
    public static synchronized ChannelStore radio(Context c) {
        if (radioInstance == null)
            radioInstance = new ChannelStore(c.getApplicationContext(), "radio.json", "recent_radio", true);
        return radioInstance;
    }

    private final boolean radio;

    private final File file;
    private final SharedPreferences recentPrefs;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    public final List<Channel> all = new ArrayList<>();

    private ChannelStore(Context c, String fileName, String prefsName, boolean radio) {
        this.radio = radio;
        file = new File(c.getFilesDir(), fileName);
        recentPrefs = c.getSharedPreferences(prefsName, Context.MODE_PRIVATE);
        load();
    }

    private void load() {
        if (!file.exists()) return;
        try (FileInputStream in = new FileInputStream(file)) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            JSONArray arr = new JSONArray(new String(bo.toByteArray(), StandardCharsets.UTF_8));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Channel ch = new Channel();
                ch.name = o.optString("name");
                ch.url = o.optString("url");
                ch.group = o.optString("group");
                ch.logo = o.optString("logo");
                ch.userAgent = o.optString("ua");
                ch.referer = o.optString("ref");
                ch.info = o.optString("info");
                ch.favorite = o.optBoolean("fav");
                ch.custom = o.optBoolean("custom");
                ch.status = o.optInt("status", Channel.UNKNOWN);
                if (!ch.url.isEmpty()) all.add(ch);
            }
        } catch (Exception ignored) {
        }
    }

    public void save() {
        final List<Channel> snapshot = new ArrayList<>(all);
        io.execute(() -> {
            try {
                JSONArray arr = new JSONArray();
                for (Channel ch : snapshot) {
                    JSONObject o = new JSONObject();
                    o.put("name", ch.name);
                    o.put("url", ch.url);
                    o.put("group", ch.group);
                    o.put("logo", ch.logo);
                    o.put("ua", ch.userAgent);
                    o.put("ref", ch.referer);
                    o.put("info", ch.info);
                    o.put("fav", ch.favorite);
                    o.put("custom", ch.custom);
                    o.put("status", ch.status);
                    arr.put(o);
                }
                File tmp = new File(file.getPath() + ".tmp");
                try (FileOutputStream out = new FileOutputStream(tmp)) {
                    out.write(arr.toString().getBytes(StandardCharsets.UTF_8));
                }
                if (!tmp.renameTo(file)) {
                    file.delete();
                    tmp.renameTo(file);
                }
            } catch (Exception ignored) {
            }
        });
    }

    /** Adds channels whose URL is not saved yet and returns the ones that were new. */
    public List<Channel> addNew(List<Channel> incoming) {
        Set<String> have = new HashSet<>();
        for (Channel c : all) have.add(c.url);
        List<Channel> added = new ArrayList<>();
        for (Channel c : incoming) {
            if (have.add(c.url)) {
                all.add(c);
                added.add(c);
            }
        }
        if (!added.isEmpty()) save();
        return added;
    }

    public void replaceAll(List<Channel> list) {
        all.clear();
        all.addAll(list);
        save();
    }

    public void remove(Channel c) {
        all.remove(c);
        save();
    }

    public void clear() {
        all.clear();
        save();
    }

    public void toggleFavorite(Channel c) {
        c.favorite = !c.favorite;
        save();
    }

    public List<String> groups() {
        Set<String> set = radio ? new java.util.LinkedHashSet<String>() : new HashSet<String>();
        for (Channel c : all) if (!c.group.isEmpty()) set.add(c.group);
        List<String> list = new ArrayList<>(set);
        if (radio) return list; // keep download order: Philippines first
        java.util.Collections.sort(list, (a, b) -> {
            int ra = Categorizer.rank(a), rb = Categorizer.rank(b);
            return ra != rb ? ra - rb : a.compareToIgnoreCase(b);
        });
        return list;
    }

    // ---- recently watched ----

    private List<String> recentUrls() {
        String s = recentPrefs.getString("urls", "");
        List<String> l = new ArrayList<>();
        if (!s.isEmpty()) for (String u : s.split("\n")) if (!u.isEmpty()) l.add(u);
        return l;
    }

    public void recordPlayed(Channel c) {
        List<String> urls = recentUrls();
        urls.remove(c.url);
        urls.add(0, c.url);
        while (urls.size() > 20) urls.remove(urls.size() - 1);
        recentPrefs.edit().putString("urls", android.text.TextUtils.join("\n", urls)).apply();
    }

    /** Most recently watched first (only channels that are still saved). */
    public List<Channel> recent() {
        Map<String, Channel> byUrl = new HashMap<>();
        for (Channel c : all) byUrl.put(c.url, c);
        List<Channel> out = new ArrayList<>();
        for (String u : recentUrls()) {
            Channel c = byUrl.get(u);
            if (c != null) out.add(c);
        }
        return out;
    }

    public String toM3u() {
        StringBuilder sb = new StringBuilder("#EXTM3U\n");
        for (Channel c : all) {
            sb.append("#EXTINF:-1");
            if (!c.logo.isEmpty()) sb.append(" tvg-logo=\"").append(c.logo).append('"');
            if (!c.group.isEmpty()) sb.append(" group-title=\"").append(c.group).append('"');
            sb.append(',').append(c.name).append('\n');
            if (!c.userAgent.isEmpty()) sb.append("#EXTVLCOPT:http-user-agent=").append(c.userAgent).append('\n');
            if (!c.referer.isEmpty()) sb.append("#EXTVLCOPT:http-referrer=").append(c.referer).append('\n');
            sb.append(c.url).append('\n');
        }
        return sb.toString();
    }
}
