package com.amstudio.upmart;

import android.graphics.Paint;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import com.amstudio.upmart.models.ProductModel;
import com.bumptech.glide.Glide;
import com.google.android.material.button.MaterialButton;
import java.util.List;

public class WishlistAdapter extends RecyclerView.Adapter<WishlistAdapter.WishlistViewHolder> {

    private final List<ProductModel> wishlistItems;
    private final OnWishlistInteractionListener listener;

    public interface OnWishlistInteractionListener {
        void onRemoveItem(int position);
        void onAddToCart(int position);
        void onItemClick(ProductModel product);
    }

    public WishlistAdapter(List<ProductModel> wishlistItems, OnWishlistInteractionListener listener) {
        this.wishlistItems = wishlistItems;
        this.listener = listener;
    }

    @NonNull
    @Override
    public WishlistViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_wishlist, parent, false);
        return new WishlistViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull WishlistViewHolder holder, int position) {
        ProductModel product = wishlistItems.get(position);

        holder.tvProductName.setText(product.getProductName() != null ? product.getProductName() : "");

        String brand = product.getBrand();
        if (brand != null && !brand.trim().isEmpty() && !"null".equalsIgnoreCase(brand.trim())) {
            holder.tvBrand.setText(brand);
            holder.tvBrand.setVisibility(View.VISIBLE);
        } else {
            holder.tvBrand.setVisibility(View.GONE);
        }

        String sellingPriceStr = product.getEffectiveSellingPrice();
        String mrpStr = product.getEffectiveMrp();

        try {
            String sClean = sellingPriceStr != null ? sellingPriceStr.replaceAll("[^0-9.]", "") : "0";
            String mClean = mrpStr != null ? mrpStr.replaceAll("[^0-9.]", "") : "0";

            double sPrice = sClean.isEmpty() ? 0 : Double.parseDouble(sClean);
            double mPrice = mClean.isEmpty() ? 0 : Double.parseDouble(mClean);

            holder.tvPrice.setText("₹" + (int) sPrice);
            if (mPrice > sPrice) {
                holder.tvMrp.setText("₹" + (int) mPrice);
                holder.tvMrp.setPaintFlags(holder.tvMrp.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
                holder.tvMrp.setVisibility(View.VISIBLE);
            } else {
                holder.tvMrp.setVisibility(View.GONE);
            }
        } catch (Exception e) {
            holder.tvPrice.setText("₹" + (sellingPriceStr != null ? sellingPriceStr : "0"));
            holder.tvMrp.setVisibility(View.GONE);
        }

        Glide.with(holder.itemView.getContext())
                .load(product.getProductImage())
                .placeholder(R.drawable.ic_category)
                .error(R.drawable.ic_category)
                .into(holder.ivProduct);

        holder.btnRemove.setOnClickListener(v -> {
            int pos = holder.getBindingAdapterPosition();
            if (pos != RecyclerView.NO_POSITION) listener.onRemoveItem(pos);
        });
        holder.btnAddToCart.setOnClickListener(v -> {
            int pos = holder.getBindingAdapterPosition();
            if (pos != RecyclerView.NO_POSITION) listener.onAddToCart(pos);
        });
        holder.itemView.setOnClickListener(v -> listener.onItemClick(product));
    }

    @Override
    public int getItemCount() {
        return wishlistItems.size();
    }

    public static class WishlistViewHolder extends RecyclerView.ViewHolder {
        ImageView ivProduct, btnRemove;
        TextView tvProductName, tvBrand, tvPrice, tvMrp;
        MaterialButton btnAddToCart;

        public WishlistViewHolder(@NonNull View itemView) {
            super(itemView);
            ivProduct = itemView.findViewById(R.id.ivProduct);
            btnRemove = itemView.findViewById(R.id.btnRemove);
            tvProductName = itemView.findViewById(R.id.tvProductName);
            tvBrand = itemView.findViewById(R.id.tvBrand);
            tvPrice = itemView.findViewById(R.id.tvPrice);
            tvMrp = itemView.findViewById(R.id.tvMrp);
            btnAddToCart = itemView.findViewById(R.id.btnAddToCart);
        }
    }
}
