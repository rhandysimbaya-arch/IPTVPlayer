package com.rb.iptvplayer;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.res.ResourcesCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity implements HomeAdapter.Listener, Updater.Listener {

    private static final String KEY_ALL = "@all";
    private static final String KEY_FAV = "@fav";
    private static final String KEY_RECENT = "@recent";
    private static final int MAX_ROW = 60;

    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final List<Channel> shown = new ArrayList<>();

    private ChannelStore store;
    private HomeAdapter home;
    private PosterAdapter grid;
    private LinearLayoutManager homeLm;
    private GridLayoutManager gridLm;
    private RecyclerView list;
    private EditText search;
    private ChipGroup chipGroup;      // phone layout
    private LinearLayout navList;     // wide layout (sidebar)
    private View progressBox, clearBtn, kbBtn;
    private LinearProgressIndicator progress;
    private TextView progressText, empty;
    private TvKeyboardView tvKeyboard;
    private VoiceSearch voice;
    private boolean tvMode = true;
    private String selected = KEY_ALL;
    private boolean rebuilding = false;
    private boolean indeterminate = false;
    private String lastPhase = "";
    private long lastListRefresh = 0;

    private final ActivityResultLauncher<String[]> openLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) loadFromUri(uri);
            });

    private final ActivityResultLauncher<String> exportLauncher =
            registerForActivityResult(new ActivityResultContracts.CreateDocument("audio/x-mpegurl"), uri -> {
                if (uri != null) exportTo(uri);
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        store = ChannelStore.get(this);

        search = findViewById(R.id.search);
        chipGroup = findViewById(R.id.chipGroup);
        navList = findViewById(R.id.navList);
        progressBox = findViewById(R.id.progressBox);
        progress = findViewById(R.id.progress);
        progressText = findViewById(R.id.progressText);
        empty = findViewById(R.id.empty);
        clearBtn = findViewById(R.id.clearBtn);
        kbBtn = findViewById(R.id.kbBtn);
        tvKeyboard = findViewById(R.id.tvKeyboard);
        list = findViewById(R.id.list);

        homeLm = new LinearLayoutManager(this);
        gridLm = new GridLayoutManager(this, getResources().getInteger(R.integer.grid_span));
        home = new HomeAdapter(this);
        grid = new PosterAdapter(shown, this, 0);
        list.setLayoutManager(homeLm);
        list.setAdapter(home);

        // top-right buttons
        findViewById(R.id.settingsBtn).setOnClickListener(
                v -> startActivity(new Intent(this, SettingsActivity.class)));
        findViewById(R.id.moreBtn).setOnClickListener(v -> {
            PopupMenu pm = new PopupMenu(this, v);
            pm.inflate(R.menu.main_menu);
            pm.getMenu().removeItem(R.id.menu_settings);
            pm.setOnMenuItemClickListener(item -> handleMenu(item.getItemId()));
            pm.show();
        });

        // search: voice, TV keyboard, clear
        voice = new VoiceSearch(this, text -> setQuery(text));
        findViewById(R.id.micBtn).setOnClickListener(v -> voice.start());
        kbBtn.setOnClickListener(v -> {
            if (tvKeyboard.getVisibility() == View.VISIBLE) hideKeyboard();
            else showKeyboard();
        });
        clearBtn.setOnClickListener(v -> setQuery(""));
        search.setOnClickListener(v -> {
            if (tvMode) showKeyboard();
        });
        tvKeyboard.setListener(new TvKeyboardView.Listener() {
            @Override
            public void onKey(String t) {
                search.append(t);
            }

            @Override
            public void onBackspace() {
                Editable e = search.getText();
                if (e.length() > 0) e.delete(e.length() - 1, e.length());
            }

            @Override
            public void onClear() {
                setQuery("");
            }

            @Override
            public void onMic() {
                voice.start();
            }

            @Override
            public void onDone() {
                hideKeyboard();
            }
        });
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                clearBtn.setVisibility(s.length() > 0 ? View.VISIBLE : View.GONE);
                refresh();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        if (chipGroup != null) {
            chipGroup.setOnCheckedStateChangeListener((group, ids) -> {
                if (rebuilding || ids.isEmpty()) return;
                Chip c = group.findViewById(ids.get(0));
                if (c != null) {
                    selected = (String) c.getTag();
                    refresh();
                }
            });
        }

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (tvKeyboard.getVisibility() == View.VISIBLE) {
                    hideKeyboard();
                    return;
                }
                if (!selected.equals(KEY_ALL) || search.getText().length() > 0) {
                    setQuery("");
                    selected = KEY_ALL;
                    rebuildSelectors();
                    refresh();
                    return;
                }
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle("Exit RB IPTV Player?")
                        .setMessage("Do you want to close the app?")
                        .setPositiveButton("Exit", (d, w) -> finishAffinity())
                        .setNegativeButton("Stay", null)
                        .show();
            }
        });

        Tabs.bind(this, false);
        rebuildSelectors();
        refresh();
    }

    @Override
    protected void onStart() {
        super.onStart();
        tvMode = getSharedPreferences("prefs", MODE_PRIVATE).getBoolean("tv_keyboard", true);
        search.setShowSoftInputOnFocus(!tvMode);
        kbBtn.setVisibility(tvMode ? View.VISIBLE : View.GONE);
        if (!tvMode) hideKeyboard();
        Updater u = Updater.get(this);
        u.setListener(this);
        if (!u.isRunning()) progressBox.setVisibility(View.GONE);
        rebuildSelectors();
        refresh();
    }

    @Override
    protected void onStop() {
        super.onStop();
        Updater.get(this).setListener(null);
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private void setQuery(String q) {
        search.setText(q);
        search.setSelection(q.length());
    }

    private void showKeyboard() {
        if (!tvMode) return;
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(search.getWindowToken(), 0);
        tvKeyboard.setVisibility(View.VISIBLE);
    }

    private void hideKeyboard() {
        tvKeyboard.setVisibility(View.GONE);
    }

    // ---------- update progress ----------

    @Override
    public void onProgress(String phase, int done, int total, int online) {
        progressBox.setVisibility(View.VISIBLE);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        boolean checking = phase.startsWith("Checking");
        if (!phase.equals(lastPhase)) {
            lastPhase = phase;
            rebuildSelectors();
            refresh();
        }
        if (checking && total > 0) {
            if (indeterminate) {
                progress.setIndeterminate(false);
                indeterminate = false;
            }
            progress.setMax(total);
            progress.setProgressCompat(done, true);
            progressText.setText("Checking channels " + done + "/" + total + " · " + online + " working");
        } else {
            if (!indeterminate) {
                progress.setIndeterminate(true);
                indeterminate = true;
            }
            progressText.setText(phase);
        }
        long now = System.currentTimeMillis();
        if (now - lastListRefresh > 4000) {
            lastListRefresh = now;
            RecyclerView.Adapter<?> a = list.getAdapter();
            if (a != null) a.notifyDataSetChanged();
        }
    }

    @Override
    public void onDone(String summary) {
        lastPhase = "";
        getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        progressBox.setVisibility(View.GONE);
        rebuildSelectors();
        refresh();
        toast(summary);
    }

    private void showBusy(String text) {
        progressBox.setVisibility(View.VISIBLE);
        if (!indeterminate) {
            progress.setIndeterminate(true);
            indeterminate = true;
        }
        progressText.setText(text);
    }

    private void hideBusy() {
        if (!Updater.get(this).isRunning()) progressBox.setVisibility(View.GONE);
    }

    // ---------- category selector (chips on phone, sidebar on wide screens) ----------

    private void rebuildSelectors() {
        Map<String, Integer> counts = new HashMap<>();
        int fav = 0;
        for (Channel c : store.all) {
            Integer n = counts.get(c.group);
            counts.put(c.group, n == null ? 1 : n + 1);
            if (c.favorite) fav++;
        }
        if (!selected.equals(KEY_ALL) && !selected.equals(KEY_FAV) && !counts.containsKey(selected)) {
            selected = KEY_ALL;
        }
        List<String> groups = store.groups();

        if (chipGroup != null) {
            rebuilding = true;
            chipGroup.removeAllViews();
            addChip("All", KEY_ALL);
            addChip("★ My List (" + fav + ")", KEY_FAV);
            for (String g : groups) addChip(g, g);
            rebuilding = false;
        }
        if (navList != null) {
            navList.removeAllViews();
            addNav(R.drawable.ic_home, "Home", KEY_ALL, store.all.size());
            addNav(R.drawable.ic_add, "My List", KEY_FAV, fav);
            addNavLabel("Categories");
            for (String g : groups) addNav(CategoryStyle.icon(g), g, g, counts.get(g));
        }
    }

    private void addChip(String label, String key) {
        Chip chip = (Chip) getLayoutInflater().inflate(R.layout.chip_filter, chipGroup, false);
        chip.setId(View.generateViewId());
        chip.setText(label);
        chip.setTypeface(ResourcesCompat.getFont(this, R.font.poppins_medium));
        chip.setTag(key);
        chipGroup.addView(chip);
        chip.setChecked(key.equals(selected));
    }

    private void addNavLabel(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(13);
        tv.setTextColor(0xFFF2F4F8);
        tv.setTypeface(ResourcesCompat.getFont(this, R.font.poppins_semibold));
        tv.setPadding(dp(12), dp(18), dp(12), dp(6));
        navList.addView(tv);
    }

    private void addNav(int icon, String label, final String key, int count) {
        boolean sel = key.equals(selected);
        int tint = sel ? 0xFFFFFFFF : 0xFFB4B8C4;
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(10), dp(12), dp(10));
        row.setBackgroundResource(sel ? R.drawable.nav_selected_bg : R.drawable.nav_item_bg);
        row.setClickable(true);
        row.setFocusable(true);

        ImageView iv = new ImageView(this);
        iv.setImageResource(icon);
        iv.setColorFilter(tint);
        row.addView(iv, new LinearLayout.LayoutParams(dp(20), dp(20)));

        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(14);
        tv.setTextColor(tint);
        tv.setTypeface(ResourcesCompat.getFont(this, R.font.poppins_medium));
        tv.setPadding(dp(14), 0, 0, 0);
        tv.setSingleLine(true);
        row.addView(tv, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView ct = new TextView(this);
        ct.setText(String.valueOf(count));
        ct.setTextSize(11);
        ct.setTextColor(0xFF7C8291);
        row.addView(ct);

        row.setOnClickListener(v -> {
            selected = key;
            rebuildSelectors();
            refresh();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(2);
        navList.addView(row, lp);
    }

    // ---------- list: home rows or search / category grid ----------

    private static int statusRank(Channel c) {
        return c.status == Channel.ONLINE ? 0 : c.status == Channel.UNKNOWN ? 1 : 2;
    }

    private void refresh() {
        String q = search.getText().toString().trim().toLowerCase();
        shown.clear();
        for (Channel c : store.all) {
            if (selected.equals(KEY_FAV)) {
                if (!c.favorite) continue;
            } else if (!selected.equals(KEY_ALL) && !c.group.equals(selected)) {
                continue;
            }
            if (!q.isEmpty() && !c.name.toLowerCase().contains(q) && !c.group.toLowerCase().contains(q)) continue;
            shown.add(c);
        }

        boolean homeMode = selected.equals(KEY_ALL) && q.isEmpty();
        boolean hasContent;
        if (homeMode) {
            if (list.getAdapter() != home) {
                list.setLayoutManager(homeLm);
                list.setAdapter(home);
            }
            List<HomeAdapter.Section> sections = buildSections();
            home.setSections(sections);
            hasContent = !sections.isEmpty();
        } else {
            if (list.getAdapter() != grid) {
                list.setLayoutManager(gridLm);
                list.setAdapter(grid);
            }
            Collections.sort(shown, (a, b) -> statusRank(a) - statusRank(b));
            grid.notifyDataSetChanged();
            hasContent = !shown.isEmpty();
        }

        if (!hasContent) {
            if (Updater.get(this).isRunning()) {
                empty.setText("Downloading and testing channels…\nThis can take a few minutes.");
            } else if (store.all.isEmpty()) {
                empty.setText("No channels yet.\nOpen Settings (the gear icon) and tap\n\"Download & update channels\".");
            } else if (selected.equals(KEY_FAV) && q.isEmpty()) {
                empty.setText("Your list is empty.\nTap the star on a channel to add it.");
            } else {
                empty.setText("No channels match.");
            }
            empty.setVisibility(View.VISIBLE);
        } else {
            empty.setVisibility(View.GONE);
        }
    }

    private List<HomeAdapter.Section> buildSections() {
        List<HomeAdapter.Section> out = new ArrayList<>();
        if (store.all.isEmpty()) return out;

        List<Channel> recent = store.recent();
        List<Channel> favs = new ArrayList<>();
        Channel firstOnline = null;
        for (Channel c : store.all) {
            if (c.favorite) favs.add(c);
            if (firstOnline == null && c.status == Channel.ONLINE) firstOnline = c;
        }

        Channel hero;
        String label;
        if (!recent.isEmpty()) {
            hero = recent.get(0);
            label = "Continue Watching";
        } else {
            hero = !favs.isEmpty() ? favs.get(0) : firstOnline != null ? firstOnline : store.all.get(0);
            label = "Featured";
        }
        out.add(HomeAdapter.Section.hero(label, hero));

        if (recent.size() > 1) {
            out.add(HomeAdapter.Section.row("Recently Watched", KEY_RECENT,
                    new ArrayList<>(recent.subList(1, Math.min(recent.size(), 21)))));
        }
        if (!favs.isEmpty()) {
            out.add(HomeAdapter.Section.row("My List", KEY_FAV, capped(favs)));
        }
        for (String g : store.groups()) {
            List<Channel> rowList = new ArrayList<>();
            for (Channel c : store.all) if (c.group.equals(g)) rowList.add(c);
            Collections.sort(rowList, (a, b) -> statusRank(a) - statusRank(b));
            out.add(HomeAdapter.Section.row(g, g, capped(rowList)));
        }
        return out;
    }

    private List<Channel> capped(List<Channel> l) {
        return l.size() > MAX_ROW ? new ArrayList<>(l.subList(0, MAX_ROW)) : l;
    }

    // ---------- HomeAdapter / PosterAdapter callbacks ----------

    @Override
    public void onSeeAll(String key) {
        if (KEY_RECENT.equals(key)) return;
        selected = key;
        rebuildSelectors();
        refresh();
    }

    @Override
    public void onPlay(Channel c) {
        hideKeyboard();
        PlayerActivity.start(this, store.all, c);
    }

    @Override
    public void onClick(Channel c) {
        onPlay(c);
    }

    @Override
    public void onInfo(final Channel c) {
        String status = c.status == Channel.ONLINE ? "Online"
                : c.status == Channel.OFFLINE ? "Offline" : "Not checked";
        new AlertDialog.Builder(this)
                .setTitle(c.name)
                .setMessage("Group: " + (c.group.isEmpty() ? "Ungrouped" : c.group)
                        + "\nStatus: " + status + "\n\n" + c.url)
                .setPositiveButton("Play", (d, w) -> onPlay(c))
                .setNeutralButton(c.favorite ? "Remove from My List" : "Add to My List", (d, w) -> {
                    store.toggleFavorite(c);
                    rebuildSelectors();
                    refresh();
                })
                .setNegativeButton("Close", null)
                .show();
    }

    @Override
    public void onFavorite(Channel c) {
        store.toggleFavorite(c);
        rebuildSelectors();
        refresh();
    }

    @Override
    public void onLongClick(View anchor, final Channel c) {
        PopupMenu pm = new PopupMenu(this, anchor);
        pm.getMenu().add(0, 1, 0, c.favorite ? "Remove from My List" : "Add to My List");
        pm.getMenu().add(0, 2, 1, "Copy stream URL");
        pm.getMenu().add(0, 3, 2, "Delete");
        pm.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1:
                    store.toggleFavorite(c);
                    rebuildSelectors();
                    refresh();
                    break;
                case 2:
                    ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(ClipData.newPlainText("stream", c.url));
                    toast("URL copied");
                    break;
                case 3:
                    store.remove(c);
                    rebuildSelectors();
                    refresh();
                    break;
            }
            return true;
        });
        pm.show();
    }

    // ---------- menu ----------

    private boolean handleMenu(int id) {
        if (id == R.id.menu_settings) {
            startActivity(new Intent(this, SettingsActivity.class));
        } else if (id == R.id.menu_url) {
            askUrl();
        } else if (id == R.id.menu_file) {
            openLauncher.launch(new String[]{"*/*"});
        } else if (id == R.id.menu_add) {
            addOne();
        } else if (id == R.id.menu_export) {
            if (store.all.isEmpty()) toast("Nothing to export");
            else exportLauncher.launch("my_channels.m3u");
        } else if (id == R.id.menu_clear) {
            new AlertDialog.Builder(this)
                    .setTitle("Delete all channels?")
                    .setMessage("This removes all " + store.all.size() + " saved channels, including favorites.")
                    .setPositiveButton("Delete", (d, w) -> {
                        store.clear();
                        rebuildSelectors();
                        refresh();
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        } else {
            return false;
        }
        return true;
    }

    private void askUrl() {
        final SharedPreferences sp = getSharedPreferences("prefs", MODE_PRIVATE);
        final EditText et = new EditText(this);
        et.setHint("https://example.com/playlist.m3u");
        et.setText(sp.getString("last_url", ""));
        et.setSingleLine(true);
        new AlertDialog.Builder(this)
                .setTitle("Load M3U from URL")
                .setView(pad(et))
                .setPositiveButton("Load", (d, w) -> {
                    String u = et.getText().toString().trim();
                    if (u.isEmpty()) return;
                    sp.edit().putString("last_url", u).apply();
                    loadFromUrl(u);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void addOne() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final EditText name = new EditText(this);
        name.setHint("Channel name");
        final EditText url = new EditText(this);
        url.setHint("Stream URL (http/https)");
        final EditText group = new EditText(this);
        group.setHint("Group (optional)");
        box.addView(name);
        box.addView(url);
        box.addView(group);
        new AlertDialog.Builder(this)
                .setTitle("Add channel")
                .setView(pad(box))
                .setPositiveButton("Save", (d, w) -> {
                    String u = url.getText().toString().trim();
                    String n = name.getText().toString().trim();
                    if (!u.toLowerCase().startsWith("http")) {
                        toast("URL must start with http:// or https://");
                        return;
                    }
                    Channel c = new Channel();
                    c.url = u;
                    c.name = n.isEmpty() ? u : n;
                    String g = group.getText().toString().trim();
                    c.group = g.isEmpty() ? Categorizer.categorize("", c.name) : g;
                    c.custom = true;
                    List<Channel> l = new ArrayList<>();
                    l.add(c);
                    addAndCheck(l);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private View pad(View v) {
        LinearLayout wrap = new LinearLayout(this);
        int p = dp(20);
        wrap.setPadding(p, p / 2, p, 0);
        wrap.addView(v, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return wrap;
    }

    private void addAndCheck(List<Channel> incoming) {
        List<Channel> added = store.addNew(incoming);
        rebuildSelectors();
        refresh();
        if (added.isEmpty()) {
            toast("Already saved");
        } else {
            toast(added.size() + " channels saved");
            Updater.get(this).start(false, false, added);
        }
    }

    // ---------- loading / saving ----------

    private void loadFromUrl(final String urlStr) {
        showBusy("Loading playlist…");
        bg.execute(() -> {
            try {
                String u = urlStr;
                HttpURLConnection conn = null;
                for (int i = 0; i < 6; i++) {
                    conn = (HttpURLConnection) new URL(u).openConnection();
                    conn.setConnectTimeout(15000);
                    conn.setReadTimeout(60000);
                    conn.setInstanceFollowRedirects(false);
                    conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) RBIPTV");
                    int code = conn.getResponseCode();
                    if (code >= 300 && code < 400) {
                        String loc = conn.getHeaderField("Location");
                        conn.disconnect();
                        if (loc == null) throw new Exception("Bad redirect");
                        u = new URL(new URL(u), loc).toString();
                        continue;
                    }
                    if (code != 200) throw new Exception("Server returned HTTP " + code);
                    break;
                }
                try (InputStream in = conn.getInputStream()) {
                    importStream(in);
                } finally {
                    conn.disconnect();
                }
            } catch (final Exception e) {
                ui.post(() -> {
                    hideBusy();
                    toast("Couldn't load playlist: " + e.getMessage());
                });
            }
        });
    }

    private void loadFromUri(final Uri uri) {
        showBusy("Reading file…");
        bg.execute(() -> {
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in == null) throw new Exception("Can't open file");
                importStream(in);
            } catch (final Exception e) {
                ui.post(() -> {
                    hideBusy();
                    toast("Couldn't read file: " + e.getMessage());
                });
            }
        });
    }

    /** Runs on the background thread. */
    private void importStream(InputStream in) throws Exception {
        BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        final List<Channel> parsed = M3uParser.parse(r);
        ui.post(() -> {
            hideBusy();
            if (parsed.isEmpty()) {
                toast("No channels found in that playlist.");
                return;
            }
            for (Channel c : parsed) {
                c.custom = true;
                c.group = Categorizer.categorize(c.group, c.name);
            }
            addAndCheck(parsed);
        });
    }

    private void exportTo(final Uri uri) {
        final String data = store.toM3u();
        bg.execute(() -> {
            try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                if (out == null) throw new Exception("Can't write file");
                out.write(data.getBytes(StandardCharsets.UTF_8));
                ui.post(() -> toast("Exported " + store.all.size() + " channels"));
            } catch (final Exception e) {
                ui.post(() -> toast("Export failed: " + e.getMessage()));
            }
        });
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }
}
