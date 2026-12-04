package com.rb.iptvplayer;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** Downloads the most popular working radio stations per country from the free Radio Browser directory. */
public class RadioUpdater {

    public interface Listener {
        void onProgress(int done, int total);

        void onDone(String summary);
    }

    /** code, name — Philippines first, then Korea and the Western countries. */
    static final String[][] COUNTRIES = {
            {"PH", "Philippines"}, {"KR", "South Korea"}, {"US", "United States"}, {"GB", "United Kingdom"},
            {"CA", "Canada"}, {"AU", "Australia"}, {"NZ", "New Zealand"}, {"IE", "Ireland"},
            {"DE", "Germany"}, {"FR", "France"}, {"ES", "Spain"}, {"IT", "Italy"}, {"NL", "Netherlands"},
            {"JP", "Japan"}, {"ID", "Indonesia"}, {"MY", "Malaysia"}, {"SG", "Singapore"},
            {"TH", "Thailand"}, {"VN", "Vietnam"}, {"IN", "India"}, {"BR", "Brazil"}, {"MX", "Mexico"}};
    private static final String[] HOSTS = {"de1", "nl1", "at1"};
    private static final Handler ui = new Handler(Looper.getMainLooper());
    public static volatile boolean running;

    /** Flag emoji for a country name from the list above. */
    public static String flag(String country) {
        for (String[] c : COUNTRIES) {
            if (c[1].equals(country)) {
                int base = 0x1F1E6 - 'A';
                return new String(Character.toChars(c[0].charAt(0) + base))
                        + new String(Character.toChars(c[0].charAt(1) + base));
            }
        }
        return "📻";
    }

    public static void start(Context ctx, final Listener l) {
        if (running) return;
        running = true;
        final Context app = ctx.getApplicationContext();
        new Thread(() -> {
            ExecutorService ex = Executors.newFixedThreadPool(4);
            List<Future<List<Channel>>> fs = new ArrayList<>();
            for (final String[] c : COUNTRIES) fs.add(ex.submit(() -> fetch(c[0], c[1])));
            final List<Channel> all = new ArrayList<>();
            int ok = 0;
            final int total = fs.size();
            for (int i = 0; i < total; i++) {
                try {
                    all.addAll(fs.get(i).get());
                    ok++;
                } catch (Exception ignored) {
                }
                final int d = i + 1;
                ui.post(() -> l.onProgress(d, total));
            }
            ex.shutdown();
            final int okF = ok;
            ui.post(() -> {
                running = false;
                if (all.isEmpty()) {
                    l.onDone("Couldn't download stations. Check your internet connection.");
                    return;
                }
                ChannelStore st = ChannelStore.radio(app);
                Set<String> favs = new HashSet<>(), fresh = new HashSet<>();
                for (Channel c : st.all) if (c.favorite) favs.add(c.url);
                for (Channel c : all) {
                    fresh.add(c.url);
                    if (favs.contains(c.url)) c.favorite = true;
                }
                for (Channel c : st.all) if (c.favorite && !fresh.contains(c.url)) all.add(c);
                st.replaceAll(all);
                l.onDone(all.size() + " stations from " + okF + " countries");
            });
        }, "radio-updater").start();
    }

    private static List<Channel> fetch(String code, String country) throws Exception {
        String path = "/json/stations/search?countrycode=" + code
                + "&hidebroken=true&order=clickcount&reverse=true&limit=" + ("PH".equals(code) ? 80 : 40);
        for (String host : HOSTS) {
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL("https://" + host + ".api.radio-browser.info" + path).openConnection();
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(20000);
                conn.setRequestProperty("User-Agent", "RBIPTV/4.2");
                if (conn.getResponseCode() != 200) continue;
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                try (InputStream in = conn.getInputStream()) {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                }
                return parse(new String(bo.toByteArray(), StandardCharsets.UTF_8), country);
            } catch (Exception ignored) {
            } finally {
                if (conn != null) conn.disconnect();
            }
        }
        throw new Exception("no server answered");
    }

    private static List<Channel> parse(String body, String country) throws Exception {
        JSONArray a = new JSONArray(body);
        List<Channel> out = new ArrayList<>();
        Set<String> names = new HashSet<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            String url = o.optString("url_resolved");
            if (url.isEmpty()) url = o.optString("url");
            String name = o.optString("name").trim();
            if (name.isEmpty() || !url.startsWith("http") || !names.add(name.toLowerCase())) continue;
            Channel c = new Channel();
            c.name = name;
            c.url = url;
            c.group = country;
            String logo = o.optString("favicon");
            c.logo = logo.startsWith("http") ? logo : "";
            int br = o.optInt("bitrate");
            String codec = o.optString("codec");
            c.info = (br > 0 ? br + " kbps" : "") + (br > 0 && !codec.isEmpty() ? " · " : "") + codec;
            c.status = Channel.ONLINE;
            out.add(c);
        }
        return out;
    }
}
