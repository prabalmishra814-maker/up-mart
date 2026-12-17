package com.amstudio.upmart;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import com.bumptech.glide.Glide;
import java.util.List;

/**
 * Adapter for the horizontal "Trending Categories" strip.
 */
public class TrendingCategoryAdapter extends RecyclerView.Adapter<TrendingCategoryAdapter.ViewHolder> {

    public static class TrendingCategoryItem {
        public final String title;
        public final String remoteImageUrl;
        @DrawableRes
        public final int localDrawableRes;
        public final boolean isHot;
        public final String searchKeyword;

        public TrendingCategoryItem(
                String title,
                String remoteImageUrl,
                @DrawableRes int localDrawableRes,
                boolean isHot,
                String searchKeyword
        ) {
            this.title = title;
            this.remoteImageUrl = remoteImageUrl;
            this.localDrawableRes = localDrawableRes;
            this.isHot = isHot;
            this.searchKeyword = searchKeyword;
        }
    }

    public interface OnTrendingClickListener {
        void onTrendingClick(TrendingCategoryItem item);
    }

    private final List<TrendingCategoryItem> items;
    private final OnTrendingClickListener listener;

    public TrendingCategoryAdapter(List<TrendingCategoryItem> items, OnTrendingClickListener listener) {
        this.items = items;
        this.listener = listener;
    }

    public void updateItems(List<TrendingCategoryItem> newItems) {
        items.clear();
        if (newItems != null) {
            items.addAll(newItems);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_trending_category_card, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        TrendingCategoryItem item = items.get(position);
        holder.title.setText(item.title);
        holder.hotBadge.setVisibility(item.isHot ? View.VISIBLE : View.GONE);
        holder.image.clearColorFilter();

        if (item.remoteImageUrl != null && !item.remoteImageUrl.trim().isEmpty()) {
            Glide.with(holder.itemView.getContext())
                    .load(item.remoteImageUrl.trim())
                    .placeholder(item.localDrawableRes)
                    .error(item.localDrawableRes)
                    .centerCrop()
                    .into(holder.image);
        } else {
            holder.image.setImageResource(item.localDrawableRes);
        }

        holder.itemView.setOnClickListener(v -> {
            if (listener != null) {
                listener.onTrendingClick(item);
            }
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        final ImageView image;
        final TextView hotBadge;
        final TextView title;

        ViewHolder(View itemView) {
            super(itemView);
            image = itemView.findViewById(R.id.iv_trending_cat_image);
            hotBadge = itemView.findViewById(R.id.tv_trending_hot_badge);
            title = itemView.findViewById(R.id.tv_trending_cat_title);
        }
    }
}
