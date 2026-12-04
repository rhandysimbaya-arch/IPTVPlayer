package com.rb.iptvplayer;

import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

/** The Netflix-style home: a big featured banner followed by one horizontal poster row per category. */
public class HomeAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public interface Listener extends PosterAdapter.Listener {
        void onSeeAll(String key);

        void onPlay(Channel c);

        void onInfo(Channel c);
    }

    public static class Section {
        static final int HERO = 0, ROW = 1;
        int type;
        String title, key;
        List<Channel> channels;
        Channel hero;

        public static Section hero(String label, Channel c) {
            Section s = new Section();
            s.type = HERO;
            s.title = label;
            s.hero = c;
            return s;
        }

        public static Section row(String title, String key, List<Channel> channels) {
            Section s = new Section();
            s.type = ROW;
            s.title = title;
            s.key = key;
            s.channels = channels;
            return s;
        }
    }

    private List<Section> sections = new ArrayList<>();
    private final Listener listener;
    private final RecyclerView.RecycledViewPool pool = new RecyclerView.RecycledViewPool();

    private final boolean radio;

    public HomeAdapter(Listener l) {
        this(l, false);
    }

    public HomeAdapter(Listener l, boolean radio) {
        listener = l;
        this.radio = radio;
    }

    public void setSections(List<Section> s) {
        sections = s;
        notifyDataSetChanged();
    }

    @Override
    public int getItemViewType(int position) {
        return sections.get(position).type;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inf = LayoutInflater.from(parent.getContext());
        if (viewType == Section.HERO) {
            return new HeroVH(inf.inflate(R.layout.item_hero, parent, false));
        }
        RowVH vh = new RowVH(inf.inflate(R.layout.item_row, parent, false));
        vh.list.setRecycledViewPool(pool);
        return vh;
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        Section s = sections.get(position);
        if (holder instanceof HeroVH) bindHero((HeroVH) holder, s);
        else bindRow((RowVH) holder, s);
    }

    private void bindHero(HeroVH h, Section s) {
        final Channel c = s.hero;
        h.label.setText(s.title);
        h.title.setText(c.name);
        String status = c.status == Channel.ONLINE ? "Online"
                : c.status == Channel.OFFLINE ? "Offline" : "Not checked";
        h.meta.setText(radio
                ? c.group + (c.info.isEmpty() ? "" : "  •  " + c.info)
                : (c.group.isEmpty() ? "Ungrouped" : c.group) + "  •  " + status);
        h.tag.setText(radio ? "● LIVE RADIO" : "● LIVE TV");

        int color = radio ? CategoryStyle.hashColor(c.name) : CategoryStyle.color(c.group);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{
                0xFF101216,
                ColorUtils.blendARGB(color, 0xFF0E0F12, 0.35f),
                ColorUtils.blendARGB(color, 0xFF0E0F12, 0.10f)});
        h.bg.setBackground(bg);
        h.tag.setTextColor(CategoryStyle.statusColor(radio ? Channel.ONLINE : c.status));
        PosterAdapter.bindLogo(h.logo, h.icon, c, radio);

        h.play.setOnClickListener(v -> listener.onPlay(c));
        h.info.setOnClickListener(v -> listener.onInfo(c));
        h.itemView.setOnClickListener(v -> listener.onPlay(c));
    }

    private void bindRow(RowVH h, final Section s) {
        h.title.setText(s.title);
        h.header.setOnClickListener(v -> listener.onSeeAll(s.key));
        RecyclerView.Adapter<?> existing = h.list.getAdapter();
        if (existing instanceof PosterAdapter && ((PosterAdapter) existing).items == s.channels) {
            existing.notifyDataSetChanged();
        } else {
            int w = h.itemView.getResources().getDimensionPixelSize(radio ? R.dimen.radio_w : R.dimen.poster_w);
            h.list.setAdapter(new PosterAdapter(s.channels, listener, w, radio));
        }
    }

    @Override
    public int getItemCount() {
        return sections.size();
    }

    static class HeroVH extends RecyclerView.ViewHolder {
        final TextView label, title, meta, tag;
        final View bg, play, info;
        final ImageView logo, icon;

        HeroVH(View v) {
            super(v);
            label = v.findViewById(R.id.heroLabel);
            title = v.findViewById(R.id.heroTitle);
            meta = v.findViewById(R.id.heroMeta);
            tag = v.findViewById(R.id.heroTag);
            bg = v.findViewById(R.id.heroBg);
            play = v.findViewById(R.id.heroPlay);
            info = v.findViewById(R.id.heroInfo);
            logo = v.findViewById(R.id.heroLogo);
            icon = v.findViewById(R.id.heroIcon);
        }
    }

    static class RowVH extends RecyclerView.ViewHolder {
        final TextView title;
        final View header;
        final RecyclerView list;

        RowVH(View v) {
            super(v);
            title = v.findViewById(R.id.rowTitle);
            header = v.findViewById(R.id.rowHeader);
            list = v.findViewById(R.id.rowList);
            LinearLayoutManager lm = new LinearLayoutManager(v.getContext(), LinearLayoutManager.HORIZONTAL, false);
            lm.setInitialPrefetchItemCount(4);
            list.setLayoutManager(lm);
            list.setHasFixedSize(true);
        }
    }
}
