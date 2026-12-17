package com.amstudio.upmart;

import android.content.Context;
import android.graphics.Paint;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import com.amstudio.upmart.models.CartItem;
import com.amstudio.upmart.models.ProductModel;
import com.amstudio.upmart.utils.PriceUtils;
import com.bumptech.glide.Glide;
import java.util.List;

public class CheckoutAdapter extends RecyclerView.Adapter<CheckoutAdapter.ViewHolder> {

    public interface OnQuantityChangeListener {
        void onQuantityChanged(int position, int delta);
    }

    private final Context context;
    private final List<CartItem> items;
    private final boolean allowQuantityEdit;
    private final OnQuantityChangeListener listener;

    public CheckoutAdapter(Context context, List<CartItem> items, boolean allowQuantityEdit, OnQuantityChangeListener listener) {
        this.context = context;
        this.items = items;
        this.allowQuantityEdit = allowQuantityEdit;
        this.listener = listener;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_checkout_product, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        CartItem item = items.get(position);
        ProductModel product = item.getProduct();
        if (product == null) return;

        holder.tvName.setText(product.getProductName() != null ? product.getProductName() : "Product");

        String cleanSize = ProductModel.getCleanSize(product.getSize());
        if (!cleanSize.isEmpty()) {
            holder.tvSize.setText("Size: " + cleanSize);
            holder.tvSize.setVisibility(View.VISIBLE);
        } else {
            holder.tvSize.setVisibility(View.GONE);
        }

        int qty = Math.max(1, item.getQuantity());
        int unitSelling = PriceUtils.parsePriceInt(product.getEffectiveSellingPrice());
        int unitMrp = PriceUtils.parsePriceInt(product.getEffectiveMrp());
        if (unitMrp < unitSelling) unitMrp = unitSelling;

        holder.tvTotal.setText(PriceUtils.formatPrice(unitSelling * qty));
        if (unitMrp > unitSelling) {
            holder.tvMrp.setText(PriceUtils.formatPrice(unitMrp * qty));
            holder.tvMrp.setPaintFlags(holder.tvMrp.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
            holder.tvMrp.setVisibility(View.VISIBLE);
        } else {
            holder.tvMrp.setVisibility(View.GONE);
        }

        if (allowQuantityEdit) {
            holder.tvQtyLabel.setVisibility(View.GONE);
            holder.layoutStepper.setVisibility(View.VISIBLE);
            holder.tvQtyStepper.setText(String.valueOf(qty));
            holder.btnMinus.setOnClickListener(v -> {
                int pos = holder.getBindingAdapterPosition();
                if (pos != RecyclerView.NO_POSITION && listener != null) {
                    listener.onQuantityChanged(pos, -1);
                }
            });
            holder.btnPlus.setOnClickListener(v -> {
                int pos = holder.getBindingAdapterPosition();
                if (pos != RecyclerView.NO_POSITION && listener != null) {
                    listener.onQuantityChanged(pos, 1);
                }
            });
        } else {
            holder.layoutStepper.setVisibility(View.GONE);
            holder.tvQtyLabel.setVisibility(View.VISIBLE);
            holder.tvQtyLabel.setText("Qty: " + qty + " • " + PriceUtils.formatPrice(unitSelling) + " each");
        }

        String img = product.getProductImage();
        if (img != null && !img.isEmpty()) {
            if (img.startsWith("http")) {
                Glide.with(context).load(img).placeholder(R.drawable.ic_category).into(holder.ivImage);
            } else {
                int resId = context.getResources().getIdentifier(img, "drawable", context.getPackageName());
                if (resId != 0) {
                    Glide.with(context).load(resId).placeholder(R.drawable.ic_category).into(holder.ivImage);
                } else {
                    Glide.with(context).load(img).placeholder(R.drawable.ic_category).into(holder.ivImage);
                }
            }
        } else {
            holder.ivImage.setImageResource(R.drawable.ic_category);
        }
    }

    @Override
    public int getItemCount() {
        return items != null ? items.size() : 0;
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        ImageView ivImage, btnMinus, btnPlus;
        TextView tvName, tvSize, tvQtyLabel, tvQtyStepper, tvTotal, tvMrp;
        View layoutStepper;

        ViewHolder(View view) {
            super(view);
            ivImage = view.findViewById(R.id.iv_item_image);
            tvName = view.findViewById(R.id.tv_item_name);
            tvSize = view.findViewById(R.id.tv_item_size);
            tvQtyLabel = view.findViewById(R.id.tv_item_qty_label);
            layoutStepper = view.findViewById(R.id.layout_buy_now_stepper);
            btnMinus = view.findViewById(R.id.btn_item_minus);
            tvQtyStepper = view.findViewById(R.id.tv_item_qty_stepper);
            btnPlus = view.findViewById(R.id.btn_item_plus);
            tvTotal = view.findViewById(R.id.tv_item_total);
            tvMrp = view.findViewById(R.id.tv_item_mrp);
        }
    }
}
