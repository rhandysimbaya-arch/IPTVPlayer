package com.rb.iptvplayer;

import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.DataSource;
import com.bumptech.glide.load.engine.GlideException;
import com.bumptech.glide.request.RequestListener;
import com.bumptech.glide.request.target.Target;

import java.util.List;

/** Netflix-style poster cards. Used for the horizontal rows (fixed width) and the search/category grid. */
public class PosterAdapter extends RecyclerView.Adapter<PosterAdapter.VH> {

    public interface Listener {
        void onClick(Channel c);

        void onLongClick(View anchor, Channel c);

        void onFavorite(Channel c);
    }

    final List<Channel> items;
    private final Listener listener;
    private final int fixedWidth;
    private final boolean radio;

    /** @param fixedWidth card width in px, or 0 to fill the grid cell */
    public PosterAdapter(List<Channel> items, Listener listener, int fixedWidth) {
        this(items, listener, fixedWidth, false);
    }

    public PosterAdapter(List<Channel> items, Listener listener, int fixedWidth, boolean radio) {
        this.items = items;
        this.listener = listener;
        this.fixedWidth = fixedWidth;
        this.radio = radio;
    }

    /** Shows the channel logo on the plate, or the category icon when there is no logo. */
    static void bindLogo(final ImageView logo, final ImageView icon, Channel c, boolean radio) {
        int color = radio ? CategoryStyle.hashColor(c.name) : CategoryStyle.color(c.group);
        icon.setImageResource(radio ? R.drawable.ic_radio : CategoryStyle.icon(c.group));
        icon.setImageTintList(ColorStateList.valueOf(color));
        icon.setVisibility(View.VISIBLE);
        if (c.logo == null || c.logo.isEmpty()) {
            Glide.with(logo.getContext()).clear(logo);
            logo.setImageDrawable(null);
            return;
        }
        Glide.with(logo.getContext()).load(c.logo).override(256, 256).fitCenter()
                .listener(new RequestListener<Drawable>() {
                    @Override
                    public boolean onLoadFailed(@Nullable GlideException e, Object model,
                                                Target<Drawable> target, boolean isFirstResource) {
                        icon.setVisibility(View.VISIBLE);
                        return false;
                    }

                    @Override
                    public boolean onResourceReady(Drawable resource, Object model,
                                                   Target<Drawable> target, DataSource dataSource,
                                                   boolean isFirstResource) {
                        icon.setVisibility(View.GONE);
                        return false;
                    }
                }).into(logo);
    }

    static String statusLabel(int status) {
        if (status == Channel.ONLINE) return "● ONLINE";
        if (status == Channel.OFFLINE) return "● OFFLINE";
        return "● NOT CHECKED";
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(radio ? R.layout.item_radio : R.layout.item_poster, parent, false);
        if (fixedWidth > 0) {
            ViewGroup.LayoutParams lp = v.getLayoutParams();
            lp.width = fixedWidth;
            v.setLayoutParams(lp);
        }
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int position) {
        final Channel c = items.get(position);
        int color = radio ? CategoryStyle.hashColor(c.name) : CategoryStyle.color(c.group);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{
                ColorUtils.blendARGB(color, 0xFF0E0F12, radio ? 0.0f : 0.10f),
                ColorUtils.blendARGB(color, 0xFF0E0F12, radio ? 0.55f : 0.72f)});
        h.bg.setBackground(bg);

        h.title.setText(c.name);
        if (radio) {
            h.subtitle.setText(c.info.isEmpty() ? c.group : c.group + " · " + c.info);
            h.status.setText("● LIVE");
            h.status.setTextColor(CategoryStyle.statusColor(Channel.ONLINE));
        } else {
            h.subtitle.setText(c.group.isEmpty() ? "Ungrouped" : c.group);
            h.status.setText(statusLabel(c.status));
            h.status.setTextColor(CategoryStyle.statusColor(c.status));
        }
        h.fav.setImageResource(c.favorite ? R.drawable.ic_star : R.drawable.ic_star_border);
        bindLogo(h.logo, h.plateIcon, c, radio);

        h.itemView.setOnClickListener(v -> listener.onClick(c));
        h.itemView.setOnLongClickListener(v -> {
            listener.onLongClick(v, c);
            return true;
        });
        h.fav.setOnClickListener(v -> listener.onFavorite(c));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        final View bg;
        final ImageView logo, plateIcon;
        final TextView title, subtitle, status;
        final ImageButton fav;

        VH(View v) {
            super(v);
            bg = v.findViewById(R.id.posterBg);
            logo = v.findViewById(R.id.logo);
            plateIcon = v.findViewById(R.id.plateIcon);
            title = v.findViewById(R.id.title);
            subtitle = v.findViewById(R.id.subtitle);
            status = v.findViewById(R.id.status);
            fav = v.findViewById(R.id.favBtn);
        }
    }
}
