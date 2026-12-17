package com.amstudio.upmart;

import android.graphics.Color;
import android.graphics.Typeface;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;
import com.bumptech.glide.Glide;
import com.amstudio.upmart.models.CategoryModel;
import com.google.android.material.card.MaterialCardView;
import java.util.List;

public class SidebarAdapter extends RecyclerView.Adapter<SidebarAdapter.ViewHolder> {

    private final List<CategoryModel> categories;
    private final OnItemClickListener listener;
    private int selectedPosition = 0;

    public interface OnItemClickListener {
        void onItemClick(int position);
    }

    public SidebarAdapter(List<CategoryModel> categories, OnItemClickListener listener) {
        this.categories = categories;
        this.listener = listener;
    }

    public void setSelectedPosition(int position) {
        int oldPos = selectedPosition;
        selectedPosition = position;
        if (oldPos >= 0 && oldPos < getItemCount()) notifyItemChanged(oldPos);
        if (selectedPosition >= 0 && selectedPosition < getItemCount()) notifyItemChanged(selectedPosition);
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        public final View container;
        public final View selectionIndicator;
        public final MaterialCardView iconCard;
        public final ImageView icon;
        public final TextView name;

        public ViewHolder(View view) {
            super(view);
            container = view.findViewById(R.id.sidebar_container);
            selectionIndicator = view.findViewById(R.id.selection_indicator);
            iconCard = view.findViewById(R.id.sidebar_icon_card);
            icon = view.findViewById(R.id.sidebar_icon);
            name = view.findViewById(R.id.sidebar_name);
        }
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_sidebar, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        CategoryModel category = categories.get(position);
        holder.name.setText(category.getCategoryName());

        holder.icon.clearColorFilter();

        if (category.getId() == -1) {
            boolean isFoodAll = "All Food".equalsIgnoreCase(category.getCategoryName());
            holder.icon.setImageResource(isFoodAll ? R.drawable.ic_fastfood : R.drawable.ic_all_categories);
            holder.icon.setColorFilter(ContextCompat.getColor(holder.itemView.getContext(), R.color.brand_red));
        } else {
            String imgUrl = category.getCategoryImage();
            if (imgUrl != null && !imgUrl.isEmpty()) {
                if (imgUrl.startsWith("res:")) {
                    try {
                        int resId = Integer.parseInt(imgUrl.substring(4));
                        holder.icon.setImageResource(resId);
                    } catch (Exception e) {
                        holder.icon.setImageResource(R.drawable.ic_category);
                    }
                } else {
                    Glide.with(holder.itemView.getContext())
                            .load(imgUrl)
                            .placeholder(R.drawable.ic_category)
                            .error(R.drawable.ic_category)
                            .into(holder.icon);
                }
            } else {
                holder.icon.setImageResource(R.drawable.ic_category);
            }
        }

        boolean isSelected = (position == selectedPosition);
        if (isSelected) {
            holder.container.setBackgroundColor(ContextCompat.getColor(holder.itemView.getContext(), R.color.brand_red_light));
            holder.selectionIndicator.setVisibility(View.VISIBLE);
            if (holder.iconCard != null) {
                holder.iconCard.setStrokeColor(ContextCompat.getColor(holder.itemView.getContext(), R.color.brand_red));
            }
            holder.name.setTextColor(ContextCompat.getColor(holder.itemView.getContext(), R.color.brand_red));
            holder.name.setTypeface(null, Typeface.BOLD);
        } else {
            holder.container.setBackgroundColor(Color.TRANSPARENT);
            holder.selectionIndicator.setVisibility(View.GONE);
            if (holder.iconCard != null) {
                holder.iconCard.setStrokeColor(Color.parseColor("#EBECEF"));
            }
            holder.name.setTextColor(ContextCompat.getColor(holder.itemView.getContext(), R.color.dark_navy));
            holder.name.setTypeface(null, Typeface.NORMAL);
        }

        holder.itemView.setOnClickListener(v -> {
            int pos = holder.getBindingAdapterPosition();
            if (pos == RecyclerView.NO_POSITION) return;
            int oldPos = selectedPosition;
            selectedPosition = pos;
            if (oldPos != selectedPosition) {
                notifyItemChanged(oldPos);
                notifyItemChanged(selectedPosition);
                if (listener != null) {
                    listener.onItemClick(selectedPosition);
                }
            }
        });
    }

    @Override
    public int getItemCount() {
        return categories != null ? categories.size() : 0;
    }
}
