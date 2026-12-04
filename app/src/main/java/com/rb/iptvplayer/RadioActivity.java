package com.rb.iptvplayer;

import android.Manifest;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.session.MediaController;
import androidx.media3.session.SessionToken;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.common.util.concurrent.ListenableFuture;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Netflix-style radio: featured banner, one poster row per country, background playback with a mini player. */
public class RadioActivity extends AppCompatActivity implements HomeAdapter.Listener {

    private static final String KEY_ALL = "@all", KEY_FAV = "@fav", KEY_RECENT = "@recent";

    private final List<Channel> shown = new ArrayList<>();
    private ChannelStore store;
    private HomeAdapter home;
    private PosterAdapter grid;
    private LinearLayoutManager homeLm;
    private GridLayoutManager gridLm;
    private RecyclerView list;
    private EditText search;
    private ChipGroup chipGroup;
    private View clearBtn, progressBox, miniPlayer;
    private TextView progressText, empty, miniTitle, miniSub;
    private LinearProgressIndicator progress;
    private ImageView miniArt;
    private ImageButton miniPlay;
    private EqualizerView eq;
    private VoiceSearch voice;
    private String selected = KEY_ALL;
    private boolean rebuilding;
    private String lastArt = "";

    private ListenableFuture<MediaController> future;
    private MediaController controller;
    private Channel pending;

    private final ActivityResultLauncher<String> notifPerm =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), ok -> {
            });

    private final Player.Listener playerListener = new Player.Listener() {
        @Override
        public void onIsPlayingChanged(boolean p) {
            updateMini();
        }

        @Override
        public void onPlaybackStateChanged(int s) {
            updateMini();
        }

        @Override
        public void onMediaMetadataChanged(MediaMetadata m) {
            updateMini();
        }

        @Override
        public void onPlayerError(PlaybackException e) {
            toast("Can't play this station right now");
            updateMini();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_radio);
        store = ChannelStore.radio(this);

        search = findViewById(R.id.search);
        chipGroup = findViewById(R.id.chipGroup);
        clearBtn = findViewById(R.id.clearBtn);
        progressBox = findViewById(R.id.progressBox);
        progress = findViewById(R.id.progress);
        progressText = findViewById(R.id.progressText);
        empty = findViewById(R.id.empty);
        list = findViewById(R.id.list);
        miniPlayer = findViewById(R.id.miniPlayer);
        miniTitle = findViewById(R.id.miniTitle);
        miniSub = findViewById(R.id.miniSub);
        miniArt = findViewById(R.id.miniArt);
        miniPlay = findViewById(R.id.miniPlay);
        eq = findViewById(R.id.eq);

        Tabs.bind(this, true);
        homeLm = new LinearLayoutManager(this);
        gridLm = new GridLayoutManager(this, getResources().getInteger(R.integer.grid_span));
        home = new HomeAdapter(this, true);
        grid = new PosterAdapter(shown, this, 0, true);
        list.setLayoutManager(homeLm);
        list.setAdapter(home);

        findViewById(R.id.refreshBtn).setOnClickListener(v -> download());
        voice = new VoiceSearch(this, this::setQuery);
        findViewById(R.id.micBtn).setOnClickListener(v -> voice.start());
        clearBtn.setOnClickListener(v -> setQuery(""));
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
        chipGroup.setOnCheckedStateChangeListener((group, ids) -> {
            if (rebuilding || ids.isEmpty()) return;
            Chip c = group.findViewById(ids.get(0));
            if (c != null) {
                selected = (String) c.getTag();
                refresh();
            }
        });

        miniPlay.setOnClickListener(v -> {
            if (controller == null) return;
            if (controller.getPlayWhenReady() && controller.getPlaybackState() != Player.STATE_IDLE) {
                controller.pause();
            } else {
                controller.prepare();
                controller.play();
            }
        });
        findViewById(R.id.miniStop).setOnClickListener(v -> {
            if (controller == null) return;
            controller.stop();
            controller.clearMediaItems();
            updateMini();
        });

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (!selected.equals(KEY_ALL) || search.getText().length() > 0) {
                    setQuery("");
                    selected = KEY_ALL;
                    rebuildChips();
                    refresh();
                } else {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                }
            }
        });

        rebuildChips();
        refresh();
        if (store.all.isEmpty()) download(); // first visit: fetch stations once
    }

    @Override
    protected void onStart() {
        super.onStart();
        future = new MediaController.Builder(this,
                new SessionToken(this, new ComponentName(this, RadioService.class))).buildAsync();
        future.addListener(() -> {
            try {
                controller = future.get();
                controller.addListener(playerListener);
                updateMini();
                if (pending != null) {
                    Channel c = pending;
                    pending = null;
                    play(c);
                }
            } catch (Exception e) {
                toast("Audio player unavailable");
            }
        }, ContextCompat.getMainExecutor(this));
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (controller != null) controller.removeListener(playerListener);
        controller = null;
        MediaController.releaseFuture(future);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    private void setQuery(String q) {
        search.setText(q);
        search.setSelection(q.length());
    }

    // ---------- playback ----------

    private void play(Channel c) {
        store.recordPlayed(c);
        if (controller == null) {
            pending = c;
            return;
        }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS);
        }
        MediaMetadata md = new MediaMetadata.Builder().setTitle(c.name).setArtist(c.group)
                .setArtworkUri(c.logo.isEmpty() ? null : Uri.parse(c.logo)).build();
        controller.setMediaItem(new MediaItem.Builder().setUri(c.url).setMediaId(c.url).setMediaMetadata(md).build());
        controller.prepare();
        controller.play();
        refresh();
    }

    private void updateMini() {
        if (controller == null || controller.getMediaItemCount() == 0) {
            miniPlayer.setVisibility(View.GONE);
            eq.setRunning(false);
            return;
        }
        MediaMetadata m = controller.getMediaMetadata();
        miniPlayer.setVisibility(View.VISIBLE);
        miniTitle.setText(m.title);
        boolean buffering = controller.getPlayWhenReady() && controller.getPlaybackState() == Player.STATE_BUFFERING;
        miniSub.setText(buffering ? "Buffering…" : m.artist);
        eq.setRunning(controller.isPlaying());
        miniPlay.setImageResource(controller.getPlayWhenReady() && controller.getPlaybackState() != Player.STATE_IDLE
                ? R.drawable.ic_pause : R.drawable.ic_play);
        String art = m.artworkUri == null ? "" : m.artworkUri.toString();
        if (!art.equals(lastArt)) {
            lastArt = art;
            Glide.with(this).load(art.isEmpty() ? null : art).placeholder(R.drawable.ic_radio)
                    .error(R.drawable.ic_radio).fallback(R.drawable.ic_radio).fitCenter().into(miniArt);
        }
    }

    // ---------- download ----------

    private void download() {
        if (RadioUpdater.running) return;
        progressBox.setVisibility(View.VISIBLE);
        progress.setIndeterminate(true);
        progressText.setText("Downloading radio stations…");
        RadioUpdater.start(this, new RadioUpdater.Listener() {
            @Override
            public void onProgress(int done, int total) {
                if (isDestroyed()) return;
                progress.setIndeterminate(false);
                progress.setMax(total);
                progress.setProgressCompat(done, true);
                progressText.setText("Downloading stations by country " + done + "/" + total);
            }

            @Override
            public void onDone(String summary) {
                if (isDestroyed()) return;
                progressBox.setVisibility(View.GONE);
                rebuildChips();
                refresh();
                toast(summary);
            }
        });
    }

    // ---------- country chips ----------

    private void rebuildChips() {
        int fav = 0;
        for (Channel c : store.all) if (c.favorite) fav++;
        List<String> groups = store.groups();
        if (!selected.equals(KEY_ALL) && !selected.equals(KEY_FAV) && !groups.contains(selected)) selected = KEY_ALL;
        rebuilding = true;
        chipGroup.removeAllViews();
        addChip("All", KEY_ALL);
        addChip("★ My List (" + fav + ")", KEY_FAV);
        for (String g : groups) addChip(RadioUpdater.flag(g) + " " + g, g);
        rebuilding = false;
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

    // ---------- list ----------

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
            grid.notifyDataSetChanged();
            hasContent = !shown.isEmpty();
        }
        if (!hasContent) {
            if (RadioUpdater.running) empty.setText("Downloading stations…");
            else if (store.all.isEmpty())
                empty.setText("No stations yet.\nTap the refresh icon at the top\nto download radio stations.");
            else if (selected.equals(KEY_FAV) && q.isEmpty())
                empty.setText("Your list is empty.\nTap the star on a station to add it.");
            else empty.setText("No stations match.");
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
        for (Channel c : store.all) if (c.favorite) favs.add(c);

        if (!recent.isEmpty()) out.add(HomeAdapter.Section.hero("Continue Listening", recent.get(0)));
        else out.add(HomeAdapter.Section.hero("Featured", !favs.isEmpty() ? favs.get(0) : store.all.get(0)));

        if (recent.size() > 1) {
            out.add(HomeAdapter.Section.row("Recently Played", KEY_RECENT,
                    new ArrayList<>(recent.subList(1, Math.min(recent.size(), 21)))));
        }
        if (!favs.isEmpty()) out.add(HomeAdapter.Section.row("My List", KEY_FAV, favs));
        Map<String, List<Channel>> byGroup = new HashMap<>();
        for (Channel c : store.all) {
            List<Channel> l = byGroup.get(c.group);
            if (l == null) byGroup.put(c.group, l = new ArrayList<>());
            l.add(c);
        }
        for (String g : store.groups()) {
            out.add(HomeAdapter.Section.row(RadioUpdater.flag(g) + "  " + g, g, byGroup.get(g)));
        }
        return out;
    }

    // ---------- HomeAdapter / PosterAdapter callbacks ----------

    @Override
    public void onSeeAll(String key) {
        if (KEY_RECENT.equals(key)) return;
        selected = key;
        rebuildChips();
        refresh();
    }

    @Override
    public void onPlay(Channel c) {
        play(c);
    }

    @Override
    public void onClick(Channel c) {
        play(c);
    }

    @Override
    public void onInfo(final Channel c) {
        new AlertDialog.Builder(this)
                .setTitle(c.name)
                .setMessage(c.group + (c.info.isEmpty() ? "" : "\n" + c.info) + "\n\n" + c.url)
                .setPositiveButton("Play", (d, w) -> play(c))
                .setNeutralButton(c.favorite ? "Remove from My List" : "Add to My List", (d, w) -> onFavorite(c))
                .setNegativeButton("Close", null)
                .show();
    }

    @Override
    public void onFavorite(Channel c) {
        store.toggleFavorite(c);
        rebuildChips();
        refresh();
    }

    @Override
    public void onLongClick(View anchor, final Channel c) {
        PopupMenu pm = new PopupMenu(this, anchor);
        pm.getMenu().add(0, 1, 0, c.favorite ? "Remove from My List" : "Add to My List");
        pm.getMenu().add(0, 2, 1, "Copy stream URL");
        pm.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 1) {
                onFavorite(c);
            } else {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("stream", c.url));
                toast("URL copied");
            }
            return true;
        });
        pm.show();
    }
}
