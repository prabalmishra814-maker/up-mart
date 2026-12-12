package com.amstudio.upmart;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;
import com.amstudio.upmart.models.NotificationModel;
import com.bumptech.glide.Glide;
import com.google.android.material.card.MaterialCardView;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

public class NotificationAdapter extends RecyclerView.Adapter<NotificationAdapter.ViewHolder> {

    public interface OnNotificationClickListener {
        void onNotificationClick(NotificationModel item, int position);
    }

    private final Context context;
    private final String userId;
    private final List<NotificationModel> items = new ArrayList<>();
    private final OnNotificationClickListener listener;

    public NotificationAdapter(Context context, String userId, OnNotificationClickListener listener) {
        this.context = context;
        this.userId = userId != null ? userId : "";
        this.listener = listener;
    }

    public void setItems(List<NotificationModel> list) {
        items.clear();
        if (list != null) {
            items.addAll(list);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_notification, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        NotificationModel item = items.get(position);
        boolean isRead = NotificationFragment.isNotificationRead(context, userId, item);

        String title = item.getTitle().isEmpty() ? "UP Mart Update" : item.getTitle();
        holder.tvTitle.setText(title);
        holder.tvMessage.setText(item.getMessage());
        holder.tvTime.setText(formatTimestamp(item.getCreatedAt()));

        boolean hasOrder = !item.getResolvedOrderId().isEmpty() && !"null".equalsIgnoreCase(item.getResolvedOrderId());
        boolean hasProduct = !item.getProductId().isEmpty() && !"null".equalsIgnoreCase(item.getProductId());

        String imageUrl = item.getProductImageUrl();
        if (imageUrl != null && !imageUrl.trim().isEmpty() && !"null".equalsIgnoreCase(imageUrl.trim())) {
            holder.cardProductImage.setVisibility(View.VISIBLE);
            holder.iconBg.setVisibility(View.GONE);
            Glide.with(context)
                    .load(imageUrl.trim())
                    .placeholder(R.drawable.ic_category)
                    .error(R.drawable.ic_category)
                    .centerCrop()
                    .into(holder.ivProductImage);
        } else {
            holder.cardProductImage.setVisibility(View.GONE);
            holder.iconBg.setVisibility(View.VISIBLE);
            holder.ivIcon.setImageResource(hasOrder ? R.drawable.ic_orders : R.drawable.ic_notifications);
        }

        String prodName = item.getProductName();
        String prodMeta = item.getProductDetailsSummary();
        if (!prodName.isEmpty() || !prodMeta.isEmpty()) {
            holder.layoutProductDetails.setVisibility(View.VISIBLE);
            holder.tvProductName.setText(!prodName.isEmpty() ? prodName : "Order Items");
            if (!prodMeta.isEmpty()) {
                holder.tvProductMeta.setText(prodMeta);
                holder.tvProductMeta.setVisibility(View.VISIBLE);
            } else {
                holder.tvProductMeta.setVisibility(View.GONE);
            }
        } else {
            holder.layoutProductDetails.setVisibility(View.GONE);
        }

        String otp = item.getDeliveryOtp();
        if (!otp.isEmpty()) {
            holder.layoutOtp.setVisibility(View.VISIBLE);
            holder.tvOtp.setText("Delivery OTP: " + otp);
        } else {
            holder.layoutOtp.setVisibility(View.GONE);
        }

        if (hasOrder) {
            holder.tvAction.setVisibility(View.VISIBLE);
            holder.tvAction.setText("View Order");
        } else if (hasProduct) {
            holder.tvAction.setVisibility(View.VISIBLE);
            holder.tvAction.setText("View Product");
        } else {
            holder.tvAction.setVisibility(View.GONE);
        }

        if (isRead) {
            holder.viewUnreadDot.setVisibility(View.GONE);
            holder.card.setCardBackgroundColor(ContextCompat.getColor(context, R.color.white));
            holder.card.setStrokeColor(ContextCompat.getColor(context, R.color.divider_color));
            holder.iconBg.setBackgroundTintList(ContextCompat.getColorStateList(context, R.color.light_gray_bg));
            holder.ivIcon.setImageTintList(ContextCompat.getColorStateList(context, R.color.secondary_gray));
        } else {
            holder.viewUnreadDot.setVisibility(View.VISIBLE);
            holder.card.setCardBackgroundColor(0xFFFFF8F7);
            holder.card.setStrokeColor(0xFFFFD6D1);
            holder.iconBg.setBackgroundTintList(ContextCompat.getColorStateList(context, R.color.brand_red_light));
            holder.ivIcon.setImageTintList(ContextCompat.getColorStateList(context, R.color.brand_red));
        }

        holder.card.setOnClickListener(v -> {
            int pos = holder.getAdapterPosition();
            if (pos != RecyclerView.NO_POSITION && listener != null) {
                listener.onNotificationClick(items.get(pos), pos);
            }
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    private String formatTimestamp(String raw) {
        if (raw == null || raw.trim().isEmpty()) return "Just now";
        String cleaned = raw.trim();
        String[] patterns = {
                "yyyy-MM-dd'T'HH:mm:ss.SSSSSSXXX",
                "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
                "yyyy-MM-dd'T'HH:mm:ssXXX",
                "yyyy-MM-dd'T'HH:mm:ss.SSSSSS'Z'",
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                "yyyy-MM-dd'T'HH:mm:ss'Z'",
                "yyyy-MM-dd HH:mm:ss"
        };
        for (String pattern : patterns) {
            try {
                SimpleDateFormat parser = new SimpleDateFormat(pattern, Locale.US);
                if (pattern.endsWith("'Z'") || !pattern.contains("XXX")) {
                    parser.setTimeZone(TimeZone.getTimeZone("UTC"));
                }
                Date date = parser.parse(cleaned);
                if (date != null) {
                    SimpleDateFormat out = new SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault());
                    return out.format(date);
                }
            } catch (Exception ignored) {
            }
        }
        return cleaned.length() > 16 ? cleaned.substring(0, 16).replace("T", " ") : cleaned;
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final MaterialCardView card;
        final MaterialCardView cardProductImage;
        final ImageView ivProductImage;
        final FrameLayout iconBg;
        final ImageView ivIcon;
        final TextView tvTitle;
        final LinearLayout layoutProductDetails;
        final TextView tvProductName;
        final TextView tvProductMeta;
        final LinearLayout layoutOtp;
        final TextView tvOtp;
        final TextView tvMessage;
        final TextView tvTime;
        final TextView tvAction;
        final View viewUnreadDot;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            card = itemView.findViewById(R.id.card_notification);
            cardProductImage = itemView.findViewById(R.id.card_notif_product_image);
            ivProductImage = itemView.findViewById(R.id.iv_notif_product_image);
            iconBg = itemView.findViewById(R.id.notif_icon_bg);
            ivIcon = itemView.findViewById(R.id.iv_notif_icon);
            tvTitle = itemView.findViewById(R.id.tv_notif_title);
            layoutProductDetails = itemView.findViewById(R.id.layout_notif_product_details);
            tvProductName = itemView.findViewById(R.id.tv_notif_product_name);
            tvProductMeta = itemView.findViewById(R.id.tv_notif_product_meta);
            layoutOtp = itemView.findViewById(R.id.layout_notif_otp);
            tvOtp = itemView.findViewById(R.id.tv_notif_otp);
            tvMessage = itemView.findViewById(R.id.tv_notif_message);
            tvTime = itemView.findViewById(R.id.tv_notif_time);
            tvAction = itemView.findViewById(R.id.tv_notif_action);
            viewUnreadDot = itemView.findViewById(R.id.view_unread_dot);
        }
    }
}
