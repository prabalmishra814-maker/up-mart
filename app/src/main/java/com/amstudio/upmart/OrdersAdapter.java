package com.amstudio.upmart;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;
import com.bumptech.glide.Glide;
import java.util.ArrayList;
import java.util.List;

public class OrdersAdapter extends RecyclerView.Adapter<OrdersAdapter.OrderViewHolder> {

    public interface OnOrderClickListener {
        void onBuyAgainClick(OrderModel order);
        void onViewDetailsClick(OrderModel order);
    }

    private List<OrderModel> orders;
    private final OnOrderClickListener listener;

    public OrdersAdapter(List<OrderModel> orders, OnOrderClickListener listener) {
        this.orders = orders != null ? orders : new ArrayList<>();
        this.listener = listener;
    }

    public void updateData(List<OrderModel> newOrders) {
        final List<OrderModel> newList = newOrders != null ? newOrders : new ArrayList<>();
        DiffUtil.DiffResult diffResult = DiffUtil.calculateDiff(new DiffUtil.Callback() {
            @Override
            public int getOldListSize() {
                return orders.size();
            }

            @Override
            public int getNewListSize() {
                return newList.size();
            }

            @Override
            public boolean areItemsTheSame(int oldItemPosition, int newItemPosition) {
                OrderModel oldOrder = orders.get(oldItemPosition);
                OrderModel newOrder = newList.get(newItemPosition);
                String oldKey = (oldOrder.getOrderId() != null ? oldOrder.getOrderId() : "") + "_" + oldOrder.getProductName();
                String newKey = (newOrder.getOrderId() != null ? newOrder.getOrderId() : "") + "_" + newOrder.getProductName();
                return oldKey.equals(newKey);
            }

            @Override
            public boolean areContentsTheSame(int oldItemPosition, int newItemPosition) {
                OrderModel oldOrder = orders.get(oldItemPosition);
                OrderModel newOrder = newList.get(newItemPosition);
                return oldOrder.getStatus() != null && oldOrder.getStatus().equalsIgnoreCase(newOrder.getStatus())
                        && oldOrder.getTotalItemsCount() == newOrder.getTotalItemsCount();
            }
        });
        this.orders = new ArrayList<>(newList);
        diffResult.dispatchUpdatesTo(this);
    }

    @NonNull
    @Override
    public OrderViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_order, parent, false);
        return new OrderViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull OrderViewHolder holder, int position) {
        Context ctx = holder.itemView.getContext();
        OrderModel order = orders.get(position);

        String orderNum = order.getOrderNumber() != null && !order.getOrderNumber().equalsIgnoreCase("null")
                ? order.getOrderNumber() : order.getOrderId();
        holder.tvOrderId.setText("Order ID: #" + orderNum);
        holder.tvOrderDate.setText(order.getDate() != null ? order.getDate().replace(", ", " • ") : "");

        // Bind up to 3 thumbnails + "+N" overflow
        List<String> images = order.getItemImages();
        if (images == null || images.isEmpty()) {
            images = new ArrayList<>();
            if (order.getImageUrl() != null && !order.getImageUrl().trim().isEmpty()) {
                images.add(order.getImageUrl());
            }
        }

        String img1 = images.size() > 0 ? images.get(0) : order.getImageUrl();
        Glide.with(ctx).load(img1).placeholder(R.drawable.ic_category).error(R.drawable.ic_category).into(holder.ivProduct);

        if (images.size() > 1) {
            holder.cardThumb2.setVisibility(View.VISIBLE);
            Glide.with(ctx).load(images.get(1)).placeholder(R.drawable.ic_category).error(R.drawable.ic_category).into(holder.ivProduct2);
        } else {
            holder.cardThumb2.setVisibility(View.GONE);
        }

        if (images.size() > 2) {
            holder.cardThumb3.setVisibility(View.VISIBLE);
            Glide.with(ctx).load(images.get(2)).placeholder(R.drawable.ic_category).error(R.drawable.ic_category).into(holder.ivProduct3);
            int extra = images.size() - 3;
            if (extra > 0) {
                holder.tvExtraItemsCount.setText("+" + extra);
                holder.tvExtraItemsCount.setVisibility(View.VISIBLE);
            } else {
                holder.tvExtraItemsCount.setVisibility(View.GONE);
            }
        } else {
            holder.cardThumb3.setVisibility(View.GONE);
            holder.tvExtraItemsCount.setVisibility(View.GONE);
        }

        int itemCount = Math.max(1, order.getTotalItemsCount());
        holder.tvQty.setText(itemCount == 1 ? "1 Item" : itemCount + " Items");

        String displayPrice = order.getFinalAmount() != null && !order.getFinalAmount().isEmpty() && !"null".equalsIgnoreCase(order.getFinalAmount())
                ? order.getFinalAmount() : order.getPrice();
        if (displayPrice != null && displayPrice.endsWith(".0")) {
            displayPrice = displayPrice.substring(0, displayPrice.length() - 2);
        }
        holder.tvPrice.setText("₹" + (displayPrice != null ? displayPrice : "0"));
        holder.tvProductName.setText(order.getProductName() != null ? order.getProductName() : "Order Items");

        if (order.getTotalSavings() > 0) {
            holder.layoutSavings.setVisibility(View.VISIBLE);
            holder.tvSavings.setText("You Saved ₹" + order.getTotalSavings());
        } else {
            holder.layoutSavings.setVisibility(View.GONE);
        }

        String status = order.getStatus() != null && !order.getStatus().equalsIgnoreCase("null")
                ? order.getStatus().trim() : "Pending";
        holder.tvStatus.setText(status);

        bindStatusBadge(ctx, holder, status);
        bindOrderStepper(ctx, holder, order, status);

        boolean isCancel = order.isCancellation()
                || status.equalsIgnoreCase("Cancelled")
                || status.equalsIgnoreCase("Cancellation Requested")
                || status.equalsIgnoreCase("Cancellation Request")
                || status.equalsIgnoreCase("Cancellation Approved")
                || status.equalsIgnoreCase("Cancellation Rejected")
                || status.equalsIgnoreCase("Pending Cancellation")
                || status.equalsIgnoreCase("Out of Stock");

        boolean isPendingCancelable = !isCancel && !order.isReplacement()
                && (status.equalsIgnoreCase("Pending") || status.equalsIgnoreCase("Order Placed") || status.equalsIgnoreCase("Processing"));

        if (isPendingCancelable) {
            holder.btnLeftAction.setVisibility(View.VISIBLE);
            holder.ivLeftActionIcon.setImageResource(R.drawable.ic_close);
            holder.tvLeftAction.setText("Cancel Order");
            holder.btnLeftAction.setOnClickListener(v -> openOrderDetails(ctx, order, status, true));
        } else if (!isCancel) {
            holder.btnLeftAction.setVisibility(View.VISIBLE);
            holder.ivLeftActionIcon.setImageResource(R.drawable.ic_location);
            holder.tvLeftAction.setText("Track Order");
            holder.btnLeftAction.setOnClickListener(v -> openOrderDetails(ctx, order, status, false));
        } else {
            holder.btnLeftAction.setVisibility(View.GONE);
        }

        if (isCancel) {
            holder.btnViewDetails.setVisibility(View.GONE);
        } else {
            holder.btnViewDetails.setVisibility(View.VISIBLE);
            holder.btnViewDetails.setOnClickListener(v -> openOrderDetails(ctx, order, status, false));
        }

        holder.itemView.setOnClickListener(v -> {
            if (!isCancel) {
                openOrderDetails(ctx, order, status, false);
            }
        });
    }

    private void bindStatusBadge(Context ctx, OrderViewHolder holder, String status) {
        String lower = status.toLowerCase();
        int bgColor;
        int fgColor;
        int iconRes;

        if (lower.contains("delivered") || lower.equals("replaced") || lower.equals("completed")) {
            bgColor = Color.parseColor("#E6F6EC");
            fgColor = Color.parseColor("#00A651");
            iconRes = R.drawable.ic_check_circle;
        } else if (lower.contains("cancel") || lower.contains("reject") || lower.contains("out of stock")) {
            bgColor = Color.parseColor("#FEECEC");
            fgColor = Color.parseColor("#DC2626");
            iconRes = R.drawable.ic_cancel_circle;
        } else if (lower.contains("ship") || lower.contains("out for delivery") || lower.contains("pickup") || lower.contains("picked")) {
            bgColor = Color.parseColor("#EBF4FF");
            fgColor = Color.parseColor("#1469E8");
            iconRes = R.drawable.ic_delivery_truck;
        } else if (lower.contains("confirm") || lower.contains("ready") || lower.contains("approved")) {
            bgColor = Color.parseColor("#EBF4FF");
            fgColor = Color.parseColor("#1469E8");
            iconRes = R.drawable.ic_check_circle;
        } else {
            bgColor = Color.parseColor("#FFF4E5");
            fgColor = Color.parseColor("#D97706");
            iconRes = R.drawable.ic_clock_outline;
        }

        holder.layoutStatusBadge.setBackgroundTintList(ColorStateList.valueOf(bgColor));
        holder.ivStatusIcon.setImageResource(iconRes);
        holder.ivStatusIcon.setImageTintList(ColorStateList.valueOf(fgColor));
        holder.tvStatus.setTextColor(fgColor);
    }

    private void bindOrderStepper(Context ctx, OrderViewHolder holder, OrderModel order, String status) {
        int red = ContextCompat.getColor(ctx, R.color.brand_red);
        int greyCircle = Color.parseColor("#D1D5DB");
        int greyLine = Color.parseColor("#E5E7EB");
        int activeText = ContextCompat.getColor(ctx, R.color.text_primary);
        int inactiveText = Color.parseColor("#6B7280");
        int cancelRed = Color.parseColor("#DC2626");

        String lower = status.toLowerCase();

        // Reset defaults
        holder.tvStep1Label.setText("Placed");
        holder.tvStep2Label.setText("Confirmed");
        holder.tvStep3Label.setText("Shipped");
        holder.tvStep4Label.setText("Delivered");
        holder.tvStep1Sub.setText(!order.getPlacedTimeText().isEmpty() ? order.getPlacedTimeText() : "Order placed");
        holder.tvStep2Sub.setText("");
        holder.tvStep3Sub.setText("");
        holder.tvStep4Sub.setText("");

        if (lower.contains("cancel") || lower.contains("reject") || lower.contains("out of stock")) {
            setNodeState(holder.stepCircle1, holder.tvStep1Label, red, activeText, true);
            holder.stepLine1.setBackgroundColor(cancelRed);
            holder.stepIcon2.setImageResource(R.drawable.ic_close);
            setNodeState(holder.stepCircle2, holder.tvStep2Label, cancelRed, cancelRed, true);
            holder.tvStep2Label.setText(status.length() > 14 ? "Cancelled" : status);
            holder.stepLine2.setBackgroundColor(greyLine);
            setNodeState(holder.stepCircle3, holder.tvStep3Label, greyCircle, inactiveText, false);
            holder.stepLine3.setBackgroundColor(greyLine);
            setNodeState(holder.stepCircle4, holder.tvStep4Label, greyCircle, inactiveText, false);
            return;
        }

        holder.stepIcon2.setImageResource(R.drawable.ic_check);
        int stepReached = 1;
        if (lower.contains("delivered") || lower.equals("replaced") || lower.equals("completed")) {
            stepReached = 4;
            holder.tvStep2Sub.setText("Verified");
            holder.tvStep3Sub.setText("Dispatched");
            holder.tvStep4Sub.setText("Completed");
        } else if (lower.contains("ship") || lower.contains("out for delivery") || lower.contains("pickup") || lower.contains("picked")) {
            stepReached = 3;
            holder.tvStep2Sub.setText("Verified");
            holder.tvStep3Sub.setText(lower.contains("out for delivery") ? "Out today" : "In transit");
            holder.tvStep4Sub.setText("Arriving soon");
        } else if (lower.contains("confirm") || lower.contains("ready") || lower.contains("approved") || lower.contains("processing")) {
            stepReached = 2;
            holder.tvStep2Sub.setText(lower.contains("processing") ? "Preparing" : "Verified");
        } else {
            stepReached = 1;
            holder.tvStep2Sub.setText("Awaiting");
        }

        setNodeState(holder.stepCircle1, holder.tvStep1Label, stepReached >= 1 ? red : greyCircle, stepReached >= 1 ? activeText : inactiveText, stepReached >= 1);
        holder.stepLine1.setBackgroundColor(stepReached >= 2 ? red : greyLine);
        setNodeState(holder.stepCircle2, holder.tvStep2Label, stepReached >= 2 ? red : greyCircle, stepReached >= 2 ? activeText : inactiveText, stepReached >= 2);
        holder.stepLine2.setBackgroundColor(stepReached >= 3 ? red : greyLine);
        setNodeState(holder.stepCircle3, holder.tvStep3Label, stepReached >= 3 ? red : greyCircle, stepReached >= 3 ? activeText : inactiveText, stepReached >= 3);
        holder.stepLine3.setBackgroundColor(stepReached >= 4 ? red : greyLine);
        setNodeState(holder.stepCircle4, holder.tvStep4Label, stepReached >= 4 ? red : greyCircle, stepReached >= 4 ? activeText : inactiveText, stepReached >= 4);
    }

    private void setNodeState(View circle, TextView label, int circleColor, int textColor, boolean bold) {
        circle.setBackgroundTintList(ColorStateList.valueOf(circleColor));
        label.setTextColor(textColor);
        label.setTypeface(null, bold ? Typeface.BOLD : Typeface.NORMAL);
    }

    private void openOrderDetails(Context ctx, OrderModel order, String status, boolean openCancelDialog) {
        boolean isRep = order.isReplacement()
                || status.equalsIgnoreCase("Replacement Requested")
                || status.equalsIgnoreCase("Replacement Request")
                || status.equalsIgnoreCase("Replacement Approved")
                || status.equalsIgnoreCase("Approved")
                || status.equalsIgnoreCase("Pickup Scheduled")
                || status.equalsIgnoreCase("Item Picked Up")
                || status.equalsIgnoreCase("Picked Up")
                || status.equalsIgnoreCase("Out for Delivery")
                || status.equalsIgnoreCase("Replacement Delivered")
                || status.equalsIgnoreCase("Replaced")
                || status.equalsIgnoreCase("Rejected")
                || status.equalsIgnoreCase("Replacement Rejected");

        Class<?> targetActivity = isRep ? ReplaceDetailsActivity.class : OrderDetailsActivity.class;

        Intent intent = new Intent(ctx, targetActivity);
        intent.putExtra("order_id", order.getOrderId());
        intent.putExtra("replace_id", order.getOrderId());
        intent.putExtra("cancel_id", order.getOrderId());
        intent.putExtra("order_number", order.getOrderNumber());
        intent.putExtra("customer_name", order.getCustomerName());
        intent.putExtra("customer_phone", order.getCustomerPhone());
        intent.putExtra("full_address", order.getFullAddress());
        intent.putExtra("product_name", order.getProductName());
        intent.putExtra("price", order.getPrice());
        intent.putExtra("quantity", order.getQuantity());
        intent.putExtra("status", order.getStatus());
        intent.putExtra("image_url", order.getImageUrl());
        intent.putExtra("latitude", order.getLatitude());
        intent.putExtra("longitude", order.getLongitude());
        intent.putExtra("payment_method", order.getPaymentMethod());
        intent.putExtra("final_amount", order.getFinalAmount());
        intent.putExtra("replacement_reason", order.getReplacementReason());
        intent.putExtra("cancellation_reason", order.getCancellationReason() != null ? order.getCancellationReason() : order.getReplacementReason());
        intent.putExtra("reason", order.getCancellationReason() != null ? order.getCancellationReason() : order.getReplacementReason());
        intent.putExtra("product_size", order.getProductSize());
        intent.putExtra("product_id", order.getProductId());
        intent.putExtra("order_date", order.getDate());
        if (openCancelDialog) {
            intent.putExtra("open_cancel_dialog", true);
        }
        ctx.startActivity(intent);
    }

    @Override
    public int getItemCount() {
        return orders.size();
    }

    static class OrderViewHolder extends RecyclerView.ViewHolder {
        TextView tvOrderId, tvOrderDate, tvProductName, tvPrice, tvQty, tvStatus, tvSavings, tvExtraItemsCount;
        ImageView ivProduct, ivProduct2, ivProduct3, ivStatusIcon, ivLeftActionIcon, stepIcon2;
        View cardThumb2, cardThumb3, layoutSavings, layoutStatusBadge;
        View stepCircle1, stepCircle2, stepCircle3, stepCircle4, stepLine1, stepLine2, stepLine3;
        TextView tvStep1Label, tvStep2Label, tvStep3Label, tvStep4Label;
        TextView tvStep1Sub, tvStep2Sub, tvStep3Sub, tvStep4Sub;
        View btnLeftAction, btnViewDetails;
        TextView tvLeftAction;

        OrderViewHolder(View view) {
            super(view);
            tvOrderId = view.findViewById(R.id.tv_order_id);
            tvOrderDate = view.findViewById(R.id.tv_order_date);
            ivProduct = view.findViewById(R.id.iv_product);
            ivProduct2 = view.findViewById(R.id.iv_product_2);
            ivProduct3 = view.findViewById(R.id.iv_product_3);
            cardThumb2 = view.findViewById(R.id.card_thumb_2);
            cardThumb3 = view.findViewById(R.id.card_thumb_3);
            tvExtraItemsCount = view.findViewById(R.id.tv_extra_items_count);
            tvProductName = view.findViewById(R.id.tv_product_name);
            tvPrice = view.findViewById(R.id.tv_price);
            tvQty = view.findViewById(R.id.tv_qty);
            layoutSavings = view.findViewById(R.id.layout_savings);
            tvSavings = view.findViewById(R.id.tv_savings);
            layoutStatusBadge = view.findViewById(R.id.layout_status_badge);
            ivStatusIcon = view.findViewById(R.id.iv_status_icon);
            tvStatus = view.findViewById(R.id.tv_status);

            stepCircle1 = view.findViewById(R.id.step_circle_1);
            stepCircle2 = view.findViewById(R.id.step_circle_2);
            stepCircle3 = view.findViewById(R.id.step_circle_3);
            stepCircle4 = view.findViewById(R.id.step_circle_4);
            stepIcon2 = view.findViewById(R.id.step_icon_2);
            stepLine1 = view.findViewById(R.id.step_line_1);
            stepLine2 = view.findViewById(R.id.step_line_2);
            stepLine3 = view.findViewById(R.id.step_line_3);
            tvStep1Label = view.findViewById(R.id.tv_step1_label);
            tvStep2Label = view.findViewById(R.id.tv_step2_label);
            tvStep3Label = view.findViewById(R.id.tv_step3_label);
            tvStep4Label = view.findViewById(R.id.tv_step4_label);
            tvStep1Sub = view.findViewById(R.id.tv_step1_sub);
            tvStep2Sub = view.findViewById(R.id.tv_step2_sub);
            tvStep3Sub = view.findViewById(R.id.tv_step3_sub);
            tvStep4Sub = view.findViewById(R.id.tv_step4_sub);

            btnLeftAction = view.findViewById(R.id.btn_left_action);
            ivLeftActionIcon = view.findViewById(R.id.iv_left_action_icon);
            tvLeftAction = view.findViewById(R.id.tv_left_action);
            btnViewDetails = view.findViewById(R.id.btn_view_details);
        }
    }
}
