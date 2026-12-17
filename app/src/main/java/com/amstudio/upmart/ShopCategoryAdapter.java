package com.amstudio.upmart;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import com.bumptech.glide.Glide;
import java.util.List;

/**
 * Adapter for the 4-column "Shop by Category" grid cards.
 */
public class ShopCategoryAdapter extends RecyclerView.Adapter<ShopCategoryAdapter.ViewHolder> {

    public static class ShopCategoryItem {
        public final String title;
        public final String subtitle;
        public final String remoteImageUrl;
        @DrawableRes
        public final int localDrawableRes;
        public final int pastelBgColor;
        public final String categoryQuery;
        public final String[] fallbackKeywords;

        public ShopCategoryItem(
                String title,
                String subtitle,
                String remoteImageUrl,
                @DrawableRes int localDrawableRes,
                int pastelBgColor,
                String categoryQuery,
                String... fallbackKeywords
        ) {
            this.title = title;
            this.subtitle = subtitle;
            this.remoteImageUrl = remoteImageUrl;
            this.localDrawableRes = localDrawableRes;
            this.pastelBgColor = pastelBgColor;
            this.categoryQuery = categoryQuery;
            this.fallbackKeywords = fallbackKeywords;
        }
    }

    public interface OnCategoryClickListener {
        void onCategoryClick(ShopCategoryItem item);
    }

    private final List<ShopCategoryItem> items;
    private final OnCategoryClickListener listener;

    public ShopCategoryAdapter(List<ShopCategoryItem> items, OnCategoryClickListener listener) {
        this.items = items;
        this.listener = listener;
    }

    public void updateItems(List<ShopCategoryItem> newItems) {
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
                .inflate(R.layout.item_shop_category_card, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        ShopCategoryItem item = items.get(position);
        holder.title.setText(item.title);
        holder.subtitle.setText(item.subtitle);
        holder.imageBg.setBackgroundColor(item.pastelBgColor);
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
                listener.onCategoryClick(item);
            }
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        final FrameLayout imageBg;
        final ImageView image;
        final TextView title;
        final TextView subtitle;

        ViewHolder(View itemView) {
            super(itemView);
            imageBg = itemView.findViewById(R.id.fl_cat_image_bg);
            image = itemView.findViewById(R.id.iv_shop_cat_image);
            title = itemView.findViewById(R.id.tv_shop_cat_title);
            subtitle = itemView.findViewById(R.id.tv_shop_cat_subtitle);
        }
    }
}
