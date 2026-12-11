package com.amstudio.lightbasket;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.RadioButton;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.amstudio.lightbasket.models.ProductModel;
import com.bumptech.glide.Glide;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class ReplaceProductsAdapter extends RecyclerView.Adapter<ReplaceProductsAdapter.ViewHolder> {

    private final List<Map<String, Object>> items;
    private int selectedPosition = -1;

    public ReplaceProductsAdapter(List<Map<String, Object>> items) {
        this.items = items != null ? items : new ArrayList<>();
        
        int firstEligiblePos = -1;
        for (int i = 0; i < this.items.size(); i++) {
            Map<String, Object> item = this.items.get(i);
            String itemStatus = item.get("item_status") != null ? String.valueOf(item.get("item_status")).trim() : "";
            boolean isReplaced = itemStatus.equalsIgnoreCase("Replacement Requested") 
                    || itemStatus.equalsIgnoreCase("Replacement Request") 
                    || itemStatus.equalsIgnoreCase("Replaced");
            if (!isReplaced) {
                if (firstEligiblePos == -1) {
                    firstEligiblePos = i;
                }
            }
        }

        // Pre-select the first eligible item for replacement
        if (firstEligiblePos != -1) {
            selectedPosition = firstEligiblePos;
        }
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_replace_product, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Map<String, Object> item = items.get(position);
        
        String productName = String.valueOf(item.get("product_name"));
        String price = String.valueOf(item.get("price_per_unit"));
        
        int qty = 1;
        Object qtyObj = item.get("quantity");
        if (qtyObj instanceof Number) {
            qty = ((Number) qtyObj).intValue();
        }

        String size = item.get("product_size") != null ? String.valueOf(item.get("product_size")) : "";
        String cleanSize = ProductModel.getCleanSize(size);
        String priceQtyText = "₹" + price + " | Qty: " + qty;
        if (!cleanSize.isEmpty()) {
            priceQtyText += " | Size: " + cleanSize;
        }

        String itemStatus = item.get("item_status") != null ? String.valueOf(item.get("item_status")).trim() : "";
        boolean isAlreadyReplaced = itemStatus.equalsIgnoreCase("Replacement Requested") 
                || itemStatus.equalsIgnoreCase("Replacement Request") 
                || itemStatus.equalsIgnoreCase("Replaced");

        if (isAlreadyReplaced) {
            priceQtyText += " • Replacement Requested";
        }

        holder.tvProductName.setText(productName);
        holder.tvPriceQty.setText(priceQtyText);

        String imageUrl = String.valueOf(item.get("product_image"));
        Glide.with(holder.itemView.getContext())
                .load(imageUrl)
                .placeholder(R.drawable.ic_headphones)
                .into(holder.ivProduct);

        if (isAlreadyReplaced) {
            holder.rbProduct.setChecked(false);
            holder.rbProduct.setEnabled(false);
            holder.itemView.setEnabled(false);
            holder.itemView.setAlpha(0.5f);
            holder.itemView.setOnClickListener(null);
        } else {
            holder.rbProduct.setEnabled(true);
            holder.itemView.setEnabled(true);
            holder.itemView.setAlpha(1.0f);

            boolean isSelected = (position == selectedPosition);
            holder.rbProduct.setChecked(isSelected);

            // Disable direct RadioButton touch so row view click manages single selection
            holder.rbProduct.setClickable(false);
            holder.rbProduct.setFocusable(false);

            holder.itemView.setOnClickListener(v -> {
                int currentPos = holder.getBindingAdapterPosition();
                if (currentPos == RecyclerView.NO_POSITION) return;

                if (selectedPosition == currentPos) {
                    selectedPosition = -1;
                    notifyItemChanged(currentPos);
                } else {
                    int previousPos = selectedPosition;
                    selectedPosition = currentPos;
                    if (previousPos != -1) {
                        notifyItemChanged(previousPos);
                    }
                    notifyItemChanged(selectedPosition);
                }
            });
        }
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    public List<Map<String, Object>> getSelectedItems() {
        List<Map<String, Object>> selected = new ArrayList<>();
        if (selectedPosition >= 0 && selectedPosition < items.size()) {
            selected.add(items.get(selectedPosition));
        }
        return selected;
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        RadioButton rbProduct;
        ImageView ivProduct;
        TextView tvProductName, tvPriceQty;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            rbProduct = itemView.findViewById(R.id.rbProduct);
            ivProduct = itemView.findViewById(R.id.ivProduct);
            tvProductName = itemView.findViewById(R.id.tvProductName);
            tvPriceQty = itemView.findViewById(R.id.tvPriceQty);
        }
    }
}
