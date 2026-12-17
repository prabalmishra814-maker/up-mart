package com.amstudio.upmart;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.graphics.Paint;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.OvershootInterpolator;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;
import com.bumptech.glide.Glide;
import com.amstudio.upmart.api.SessionManager;
import com.amstudio.upmart.api.SupabaseClient;
import com.amstudio.upmart.models.ProductModel;
import com.amstudio.upmart.utils.CartHelper;
import com.amstudio.upmart.utils.CartManager;
import com.amstudio.upmart.utils.DataCache;
import com.amstudio.upmart.utils.PriceUtils;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class ProductAdapter extends RecyclerView.Adapter<ProductAdapter.ViewHolder> {

    public static final int LAYOUT_DEFAULT = 0;
    public static final int LAYOUT_POPULAR = 1;
    public static final int LAYOUT_TOP_PICK = 2;
    public static final int LAYOUT_FEATURED_ROW = 3;
    public static final int LAYOUT_MINI_TILE = 4;

    private final List<ProductModel> items;
    private final boolean isHorizontal;
    private final int layoutType;
    private final Set<String> cartProductIds;
    private final Set<String> wishlistProductIds;
    private final SessionManager sessionManager;
    private final Context context;
    private final UpdateCallback callback;
    private int lastAnimatedPosition = -1;

    public interface UpdateCallback {
        void onUpdate();
    }

    public ProductAdapter(Context context, List<ProductModel> items, boolean isHorizontal,
                          Set<String> cartProductIds, Set<String> wishlistProductIds,
                          SessionManager sessionManager, UpdateCallback callback) {
        this(context, items, isHorizontal, LAYOUT_DEFAULT, cartProductIds, wishlistProductIds, sessionManager, callback);
    }

    public ProductAdapter(Context context, List<ProductModel> items, boolean isHorizontal, boolean usePopularLayout,
                          Set<String> cartProductIds, Set<String> wishlistProductIds,
                          SessionManager sessionManager, UpdateCallback callback) {
        this(context, items, isHorizontal, usePopularLayout ? LAYOUT_POPULAR : LAYOUT_DEFAULT,
                cartProductIds, wishlistProductIds, sessionManager, callback);
    }

    public ProductAdapter(Context context, List<ProductModel> items, boolean isHorizontal, int layoutType,
                          Set<String> cartProductIds, Set<String> wishlistProductIds,
                          SessionManager sessionManager, UpdateCallback callback) {
        this.context = context;
        this.items = items != null ? new ArrayList<>(items) : new ArrayList<>();
        this.isHorizontal = isHorizontal;
        this.layoutType = layoutType;
        this.cartProductIds = cartProductIds;
        this.wishlistProductIds = wishlistProductIds;
        this.sessionManager = sessionManager;
        this.callback = callback;
    }

    public void updateProducts(List<ProductModel> newItems) {
        final List<ProductModel> newList = newItems != null ? new ArrayList<>(newItems) : new ArrayList<>();
        DiffUtil.DiffResult diffResult = DiffUtil.calculateDiff(new DiffUtil.Callback() {
            @Override
            public int getOldListSize() {
                return items.size();
            }

            @Override
            public int getNewListSize() {
                return newList.size();
            }

            @Override
            public boolean areItemsTheSame(int oldItemPosition, int newItemPosition) {
                ProductModel oldItem = items.get(oldItemPosition);
                ProductModel newItem = newList.get(newItemPosition);
                return oldItem.getProductId() != null && oldItem.getProductId().equals(newItem.getProductId());
            }

            @Override
            public boolean areContentsTheSame(int oldItemPosition, int newItemPosition) {
                ProductModel oldItem = items.get(oldItemPosition);
                ProductModel newItem = newList.get(newItemPosition);
                return oldItem.getProductName() != null && oldItem.getProductName().equals(newItem.getProductName())
                        && oldItem.getEffectiveSellingPrice().equals(newItem.getEffectiveSellingPrice());
            }
        });
        items.clear();
        items.addAll(newList);
        diffResult.dispatchUpdatesTo(this);
    }

    public void resetEntryAnimation() {
        lastAnimatedPosition = -1;
    }

    public void updateCartAndWishlistSets(Set<String> newCartIds, Set<String> newWishlistIds) {
        this.cartProductIds.clear();
        if (newCartIds != null) this.cartProductIds.addAll(newCartIds);
        this.wishlistProductIds.clear();
        if (newWishlistIds != null) this.wishlistProductIds.addAll(newWishlistIds);
        notifyDataSetChanged();
    }

    public class ViewHolder extends RecyclerView.ViewHolder {
        TextView name, price, oldPrice, discount, rating, subtitle, addLabel;
        ImageView image, wishlist, ivAddIcon;
        View btnAdd, ratingContainer;

        ViewHolder(View view) {
            super(view);
            name = view.findViewById(R.id.tv_product_name);
            price = view.findViewById(R.id.tv_price);
            oldPrice = view.findViewById(R.id.tv_old_price);
            discount = view.findViewById(R.id.tv_discount);
            image = view.findViewById(R.id.iv_product);
            wishlist = view.findViewById(R.id.iv_wishlist);
            btnAdd = view.findViewById(R.id.btn_add_to_cart);
            ivAddIcon = view.findViewById(R.id.iv_add_icon);
            addLabel = view.findViewById(R.id.tv_add_label);
            rating = view.findViewById(R.id.tv_rating);
            ratingContainer = view.findViewById(R.id.rating_container);
            subtitle = view.findViewById(R.id.tv_product_subtitle);

            if (!isHorizontal) {
                ViewGroup.LayoutParams params = itemView.getLayoutParams();
                if (params != null) {
                    params.width = ViewGroup.LayoutParams.MATCH_PARENT;
                    itemView.setLayoutParams(params);
                }
            }
        }
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        int layoutRes;
        if (layoutType == LAYOUT_POPULAR) {
            layoutRes = R.layout.item_product_popular;
        } else if (layoutType == LAYOUT_TOP_PICK) {
            layoutRes = R.layout.item_category_top_pick;
        } else if (layoutType == LAYOUT_FEATURED_ROW) {
            layoutRes = R.layout.item_featured_brand;
        } else if (layoutType == LAYOUT_MINI_TILE) {
            layoutRes = R.layout.item_home_mini_tile;
        } else {
            layoutRes = R.layout.item_product;
        }
        View view = LayoutInflater.from(parent.getContext()).inflate(layoutRes, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        ProductModel item = items.get(position);
        holder.name.setText(item.getProductName());

        if (holder.subtitle != null) {
            String cat = item.getCategory();
            String brand = item.getBrand();
            StringBuilder sub = new StringBuilder();
            if (brand != null && !brand.trim().isEmpty() && !"null".equalsIgnoreCase(brand)) {
                sub.append(brand.trim());
            }
            if (cat != null && !cat.trim().isEmpty() && !"null".equalsIgnoreCase(cat)) {
                if (sub.length() > 0) sub.append(" • ");
                sub.append(cat.trim());
            }
            if (sub.length() == 0) {
                sub.append("Fast Delivery • UP Mart");
            }
            holder.subtitle.setText(sub.toString());
        }

        // Bind Rating
        if (holder.ratingContainer != null && holder.rating != null) {
            if (item.getRating() != null && !item.getRating().isEmpty() && !item.getRating().equals("0")) {
                holder.rating.setText(item.getRating());
                holder.ratingContainer.setVisibility(View.VISIBLE);
            } else if (layoutType == LAYOUT_TOP_PICK) {
                holder.rating.setText("4.4");
                holder.ratingContainer.setVisibility(View.VISIBLE);
            } else {
                holder.ratingContainer.setVisibility(View.GONE);
            }
        }

        String sellingPriceStr = item.getEffectiveSellingPrice();
        String mrpStr = item.getEffectiveMrp();

        try {
            double sPrice = PriceUtils.parsePrice(sellingPriceStr);
            double mPrice = PriceUtils.parsePrice(mrpStr);

            if (mPrice < sPrice || mPrice <= 0) {
                mPrice = sPrice;
            }

            if (holder.price != null) {
                holder.price.setText("₹" + (int) Math.round(sPrice));
            }

            if (mPrice > sPrice && mPrice > 0) {
                int discountPercent = (int) Math.round(((mPrice - sPrice) / mPrice) * 100);
                if (discountPercent > 0) {
                    if (holder.oldPrice != null) {
                        holder.oldPrice.setText("₹" + (int) Math.round(mPrice));
                        holder.oldPrice.setPaintFlags(holder.oldPrice.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
                        holder.oldPrice.setVisibility(View.VISIBLE);
                    }
                    if (holder.discount != null) {
                        holder.discount.setText(discountPercent + "% OFF");
                        holder.discount.setVisibility(View.VISIBLE);
                    }
                } else {
                    if (holder.oldPrice != null) holder.oldPrice.setVisibility(View.GONE);
                    if (holder.discount != null) holder.discount.setVisibility(View.GONE);
                }
            } else {
                if (holder.oldPrice != null) holder.oldPrice.setVisibility(View.GONE);
                if (holder.discount != null) holder.discount.setVisibility(View.GONE);
            }
        } catch (Exception e) {
            if (holder.price != null) {
                holder.price.setText("₹" + sellingPriceStr);
            }
            if (holder.oldPrice != null) holder.oldPrice.setVisibility(View.GONE);
            if (holder.discount != null) holder.discount.setVisibility(View.GONE);
        }

        Glide.with(context).load(item.getProductImage()).placeholder(R.drawable.ic_category).into(holder.image);

        if (holder.wishlist != null) {
            if (wishlistProductIds.contains(item.getProductId())) {
                holder.wishlist.setImageResource(R.drawable.ic_heart_filled);
                holder.wishlist.setColorFilter(null);
            } else {
                holder.wishlist.setImageResource(R.drawable.ic_heart_outline);
                holder.wishlist.setColorFilter(ContextCompat.getColor(context, R.color.text_subtitle));
            }
            holder.wishlist.setOnClickListener(v -> {
                animatePop(v, 1.32f);
                int pos = holder.getBindingAdapterPosition();
                if (pos != RecyclerView.NO_POSITION) {
                    if (wishlistProductIds.contains(item.getProductId())) removeFromWishlist(item, pos);
                    else addToWishlist(item, pos);
                }
            });
        }

        if (holder.btnAdd != null && holder.ivAddIcon != null) {
            boolean inCart = cartProductIds.contains(item.getProductId());
            if (inCart) {
                holder.ivAddIcon.setImageResource(R.drawable.ic_check);
                holder.ivAddIcon.setColorFilter(ContextCompat.getColor(context, R.color.white));
                if (holder.addLabel != null) {
                    holder.addLabel.setText("Added");
                    holder.addLabel.setTextColor(ContextCompat.getColor(context, R.color.white));
                }
                if (holder.btnAdd instanceof com.google.android.material.card.MaterialCardView) {
                    com.google.android.material.card.MaterialCardView card = (com.google.android.material.card.MaterialCardView) holder.btnAdd;
                    card.setCardBackgroundColor(ContextCompat.getColor(context, R.color.savings_green));
                    card.setStrokeColor(ContextCompat.getColor(context, R.color.savings_green));
                }
            } else {
                holder.ivAddIcon.setImageResource(R.drawable.ic_add);
                holder.ivAddIcon.setColorFilter(ContextCompat.getColor(context, R.color.white));
                if (holder.addLabel != null) {
                    holder.addLabel.setText("Add");
                    holder.addLabel.setTextColor(ContextCompat.getColor(context, R.color.white));
                    if (holder.btnAdd instanceof com.google.android.material.card.MaterialCardView) {
                        com.google.android.material.card.MaterialCardView card = (com.google.android.material.card.MaterialCardView) holder.btnAdd;
                        int charcoal = android.graphics.Color.parseColor("#111827");
                        card.setCardBackgroundColor(charcoal);
                        card.setStrokeColor(charcoal);
                    }
                } else if (holder.btnAdd instanceof com.google.android.material.card.MaterialCardView) {
                    ((com.google.android.material.card.MaterialCardView) holder.btnAdd)
                            .setCardBackgroundColor(ContextCompat.getColor(context, R.color.brand_red));
                }
            }
            holder.btnAdd.setOnClickListener(v -> {
                animateBounce(v);
                int pos = holder.getBindingAdapterPosition();
                if (pos != RecyclerView.NO_POSITION) {
                    if (cartProductIds.contains(item.getProductId())) removeFromCart(item, pos);
                    else addToCart(item, pos);
                }
            });
        }

        holder.itemView.setOnClickListener(v -> {
            Intent intent = new Intent(context, ProductDetailActivity.class);
            intent.putExtra("product", item);
            context.startActivity(intent);
        });

        applyGridAnimations(holder, position);
    }

    @SuppressLint("ClickableViewAccessibility")
    private void applyGridAnimations(@NonNull ViewHolder holder, int position) {
        if (isHorizontal) return;

        holder.itemView.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    v.animate()
                            .scaleX(0.97f)
                            .scaleY(0.97f)
                            .setDuration(85)
                            .setInterpolator(null)
                            .start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.animate()
                            .scaleX(1f)
                            .scaleY(1f)
                            .setDuration(160)
                            .setInterpolator(new OvershootInterpolator(1.2f))
                            .start();
                    break;
            }
            return false;
        });

        if (position > lastAnimatedPosition) {
            lastAnimatedPosition = position;
            holder.itemView.animate().cancel();
            holder.itemView.setAlpha(0f);
            holder.itemView.setTranslationY(44f);
            holder.itemView.setScaleX(0.94f);
            holder.itemView.setScaleY(0.94f);
            long delay = (position % 2) * 55L;
            holder.itemView.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setStartDelay(delay)
                    .setDuration(320)
                    .setInterpolator(new OvershootInterpolator(0.65f))
                    .start();
        } else {
            holder.itemView.animate().cancel();
            holder.itemView.setAlpha(1f);
            holder.itemView.setTranslationY(0f);
            holder.itemView.setScaleX(1f);
            holder.itemView.setScaleY(1f);
        }
    }

    @Override
    public void onViewDetachedFromWindow(@NonNull ViewHolder holder) {
        super.onViewDetachedFromWindow(holder);
        if (!isHorizontal) {
            holder.itemView.animate().cancel();
            holder.itemView.setAlpha(1f);
            holder.itemView.setTranslationY(0f);
            holder.itemView.setScaleX(1f);
            holder.itemView.setScaleY(1f);
        }
    }

    private void animatePop(View view, float peakScale) {
        view.animate().cancel();
        view.animate()
                .scaleX(peakScale)
                .scaleY(peakScale)
                .setDuration(110)
                .withEndAction(() -> view.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(180)
                        .setInterpolator(new OvershootInterpolator(2.0f))
                        .start())
                .start();
    }

    private void animateBounce(View view) {
        view.animate().cancel();
        view.animate()
                .scaleX(0.88f)
                .scaleY(0.88f)
                .setDuration(75)
                .withEndAction(() -> view.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(200)
                        .setInterpolator(new OvershootInterpolator(2.2f))
                        .start())
                .start();
    }

    private void removeFromCart(ProductModel product, int position) {
        String userId = sessionManager.getUserId();
        if (userId.isEmpty()) return;
        String authHeader = "Bearer " + sessionManager.getToken();
        Map<String, String> filters = new HashMap<>();
        filters.put("user_id", "eq." + userId);
        filters.put("product_id", "eq." + product.getProductId());
        SupabaseClient.getApiService().deleteDataByFilters("cart", SupabaseClient.SUPABASE_ANON_KEY, authHeader, filters).enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(@NonNull Call<ResponseBody> call, @NonNull Response<ResponseBody> response) {
                if (response.isSuccessful()) {
                    cartProductIds.remove(product.getProductId());
                    DataCache.getInstance().removeCartProductId(product.getProductId());
                    for (int i = 0; i < CartManager.getInstance().getCartItems().size(); i++) {
                        if (CartManager.getInstance().getCartItems().get(i).getProduct().getProductId().equals(product.getProductId())) {
                            CartManager.getInstance().removeItem(i);
                            break;
                        }
                    }
                    if (callback != null) callback.onUpdate();
                    notifyItemChanged(position);
                }
            }
            @Override
            public void onFailure(@NonNull Call<ResponseBody> call, @NonNull Throwable t) {
                Toast.makeText(context, "Something went wrong. Please contact the developer.", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void addToCart(ProductModel product, int position) {
        CartHelper.addToCart(context, product, 1, null, null, null, new CartHelper.CartCallback() {
            @Override
            public void onSuccess() {
                cartProductIds.add(product.getProductId());
                DataCache.getInstance().addCartProductId(product.getProductId());
                if (callback != null) callback.onUpdate();
                notifyItemChanged(position);
                Toast.makeText(context, "Added to Cart", Toast.LENGTH_SHORT).show();
            }
            @Override
            public void onFailure(String error) {
                Toast.makeText(context, "Something went wrong. Please contact the developer.", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void addToWishlist(ProductModel product, int position) {
        String userId = sessionManager.getUserId();
        if (userId.isEmpty()) return;
        Map<String, Object> data = new HashMap<>();
        data.put("user_id", userId);
        data.put("product_id", product.getProductId());
        data.put("product_name", product.getProductName());
        data.put("product_price", product.getEffectiveSellingPrice());
        data.put("product_image", product.getProductImage());
        String authHeader = "Bearer " + sessionManager.getToken();
        SupabaseClient.getApiService().addData("wishlist", SupabaseClient.SUPABASE_ANON_KEY, authHeader, "return=representation", data).enqueue(new Callback<List<Map<String, Object>>>() {
            @Override
            public void onResponse(@NonNull Call<List<Map<String, Object>>> call, @NonNull Response<List<Map<String, Object>>> response) {
                if (response.isSuccessful()) {
                    wishlistProductIds.add(product.getProductId());
                    DataCache.getInstance().addWishlistProductId(product.getProductId());
                    notifyItemChanged(position);
                }
            }
            @Override
            public void onFailure(@NonNull Call<List<Map<String, Object>>> call, @NonNull Throwable t) {
                Toast.makeText(context, "Something went wrong. Please contact the developer.", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void removeFromWishlist(ProductModel product, int position) {
        String userId = sessionManager.getUserId();
        if (userId.isEmpty()) return;
        String authHeader = "Bearer " + sessionManager.getToken();
        Map<String, String> filters = new HashMap<>();
        filters.put("user_id", "eq." + userId);
        filters.put("product_id", "eq." + product.getProductId());
        SupabaseClient.getApiService().deleteDataByFilters("wishlist", SupabaseClient.SUPABASE_ANON_KEY, authHeader, filters).enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(@NonNull Call<ResponseBody> call, @NonNull Response<ResponseBody> response) {
                if (response.isSuccessful()) {
                    wishlistProductIds.remove(product.getProductId());
                    DataCache.getInstance().removeWishlistProductId(product.getProductId());
                    notifyItemChanged(position);
                }
            }
            @Override
            public void onFailure(@NonNull Call<ResponseBody> call, @NonNull Throwable t) {
                Toast.makeText(context, "Something went wrong. Please contact the developer.", Toast.LENGTH_SHORT).show();
            }
        });
    }

    @Override
    public int getItemCount() { return items.size(); }
}
