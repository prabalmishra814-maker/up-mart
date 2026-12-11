package com.amstudio.lightbasket;

import android.graphics.Paint;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.amstudio.lightbasket.utils.PriceUtils;
import com.bumptech.glide.Glide;
import com.amstudio.lightbasket.models.CartItem;
import com.amstudio.lightbasket.models.ProductModel;
import java.util.List;

public class CartAdapter extends RecyclerView.Adapter<CartAdapter.CartViewHolder> {

    private List<CartItem> cartItems;
    private OnCartUpdateListener listener;

    public interface OnCartUpdateListener {
        void onQuantityChanged(int position, int delta);
        void onRemoveItem(int position);
        void onMoveToWishlist(int position);
    }

    public CartAdapter(List<CartItem> cartItems, OnCartUpdateListener listener) {
        this.cartItems = cartItems;
        this.listener = listener;
    }

    @NonNull
    @Override
    public CartViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_cart_product, parent, false);
        return new CartViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull CartViewHolder holder, int position) {
        CartItem cartItem = cartItems.get(position);
        ProductModel product = cartItem.getProduct();

        holder.tvProductName.setText(product.getProductName() != null ? product.getProductName() : "Product");
        holder.tvProductDesc.setText(product.getShortDescription() != null ? product.getShortDescription() : "");
        holder.tvStockStatus.setText(product.getStock() != null ? product.getStock() : "In Stock");
        
        double sellingPrice = PriceUtils.parsePrice(product.getEffectiveSellingPrice());
        double mrp = PriceUtils.parsePrice(product.getEffectiveMrp());
        
        holder.tvSellingPrice.setText(PriceUtils.formatPrice(sellingPrice));
        holder.tvQuantity.setText(String.valueOf(cartItem.getQuantity()));

        String cleanSize = ProductModel.getCleanSize(product.getSize());
        if (!cleanSize.isEmpty()) {
            holder.tvSelectedSize.setVisibility(View.VISIBLE);
            holder.tvSelectedSize.setText("Size: " + cleanSize);
        } else {
            holder.tvSelectedSize.setVisibility(View.GONE);
        }

        // Load image using Glide
        Glide.with(holder.itemView.getContext())
                .load(product.getProductImage())
                .placeholder(R.drawable.ic_headphones)
                .error(R.drawable.ic_headphones)
                .into(holder.ivProductImage);

        // Calculate discount %
        if (mrp > sellingPrice && mrp > 0) {
            int discount = (int) Math.round(((mrp - sellingPrice) / mrp) * 100);
            if (discount > 0) {
                holder.tvMrp.setText(PriceUtils.formatPrice(mrp));
                holder.tvMrp.setPaintFlags(holder.tvMrp.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
                holder.tvMrp.setVisibility(View.VISIBLE);
                holder.tvDiscount.setText(discount + "% off");
                holder.tvDiscount.setVisibility(View.VISIBLE);
            } else {
                holder.tvMrp.setVisibility(View.GONE);
                holder.tvDiscount.setVisibility(View.GONE);
            }
        } else {
            holder.tvMrp.setVisibility(View.GONE);
            holder.tvDiscount.setVisibility(View.GONE);
        }

        holder.btnPlus.setOnClickListener(v -> {
            int pos = holder.getBindingAdapterPosition();
            if (pos != RecyclerView.NO_POSITION) {
                listener.onQuantityChanged(pos, 1);
            }
        });

        holder.btnMinus.setOnClickListener(v -> {
            int pos = holder.getBindingAdapterPosition();
            if (pos != RecyclerView.NO_POSITION) {
                listener.onQuantityChanged(pos, -1);
            }
        });

        holder.btnRemove.setOnClickListener(v -> {
            int pos = holder.getBindingAdapterPosition();
            if (pos != RecyclerView.NO_POSITION) {
                listener.onRemoveItem(pos);
            }
        });

        holder.btnMoveToWishlist.setOnClickListener(v -> {
            int pos = holder.getBindingAdapterPosition();
            if (pos != RecyclerView.NO_POSITION) {
                listener.onMoveToWishlist(pos);
            }
        });
    }

    @Override
    public int getItemCount() {
        return cartItems.size();
    }

    public static class CartViewHolder extends RecyclerView.ViewHolder {
        ImageView ivProductImage, btnMinus, btnPlus;
        TextView tvProductName, tvProductDesc, tvStockStatus, tvSellingPrice, tvMrp, tvDiscount, tvQuantity, btnRemove, btnMoveToWishlist, tvSelectedSize;

        public CartViewHolder(@NonNull View itemView) {
            super(itemView);
            ivProductImage = itemView.findViewById(R.id.ivProductImage);
            btnMinus = itemView.findViewById(R.id.btnMinus);
            btnPlus = itemView.findViewById(R.id.btnPlus);
            tvProductName = itemView.findViewById(R.id.tvProductName);
            tvProductDesc = itemView.findViewById(R.id.tvProductDesc);
            tvStockStatus = itemView.findViewById(R.id.tvStockStatus);
            tvSellingPrice = itemView.findViewById(R.id.tvSellingPrice);
            tvMrp = itemView.findViewById(R.id.tvMrp);
            tvDiscount = itemView.findViewById(R.id.tvDiscount);
            tvQuantity = itemView.findViewById(R.id.tvQuantity);
            btnRemove = itemView.findViewById(R.id.btnRemove);
            btnMoveToWishlist = itemView.findViewById(R.id.btnMoveToWishlist);
            tvSelectedSize = itemView.findViewById(R.id.tvSelectedSize);
        }
    }
}

