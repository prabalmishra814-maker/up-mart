package com.amstudio.upmart;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.RatingBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import com.amstudio.upmart.models.CartItem;
import com.amstudio.upmart.models.WishlistModel;
import com.amstudio.upmart.utils.CarouselZoomHelper;
import com.amstudio.upmart.utils.CartHelper;
import com.amstudio.upmart.utils.CartManager;
import com.amstudio.upmart.utils.DataCache;
import com.amstudio.upmart.utils.PriceUtils;
import com.amstudio.upmart.utils.UserUtils;
import com.bumptech.glide.Glide;
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions;
import com.amstudio.upmart.api.SupabaseClient;
import com.amstudio.upmart.api.SessionManager;
import com.amstudio.upmart.databinding.ActivityProductDetailBinding;
import com.amstudio.upmart.models.ProductModel;
import com.amstudio.upmart.models.ReviewModel;
import com.amstudio.upmart.utils.StatusBarUtils;
import com.facebook.shimmer.ShimmerFrameLayout;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.textfield.TextInputEditText;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class ProductDetailActivity extends AppCompatActivity {

    private ActivityProductDetailBinding binding;
    private ProductModel product;
    private int quantity = 1;
    private SessionManager sessionManager;
    private boolean isWishlisted = false;
    private boolean isAlreadyInCart = false;
    private boolean isDescriptionExpanded = false;
    private String selectedSize = "";
    private String selectedPrice = ""; // Store dynamic price
    private String selectedMrp = "";   // Store dynamic MRP
    private Set<String> wishlistProductIds = new HashSet<>();
    private RecommendationAdapter youMayLikeAdapter, moreAdapter;
    private ReviewAdapter reviewAdapter;
    private final List<String> galleryImages = new ArrayList<>();
    private int selectedGalleryIndex = 0;
    private boolean galleryCallbackRegistered = false;
    private final List<ReviewModel> allReviews = new ArrayList<>();
    private final List<ReviewModel> reviewList = new ArrayList<>();
    private int selectedStarFilter = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityProductDetailBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        StatusBarUtils.applyWhiteStatusBar(this);

        sessionManager = new SessionManager(this);

        product = (ProductModel) getIntent().getSerializableExtra("product");
        String productId = getIntent().getStringExtra("product_id");

        if (product != null) {
            setupUI();
            checkWishlistStatus();
            checkCartStatus();
            fetchWishlistProductIds();
            setupRecommendations();
            setupReviews();
            sessionManager.addToRecentlyViewed(product);
            updateCartBadge();

            String targetId = (product.getProductId() != null && !product.getProductId().isEmpty() && !product.getProductId().equalsIgnoreCase("null")) 
                    ? product.getProductId() : productId;
            if (targetId != null && !targetId.isEmpty() && !targetId.equalsIgnoreCase("null")) {
                fetchFullProductDetails(targetId);
            }
        } else if (productId != null && !productId.isEmpty() && !productId.equalsIgnoreCase("null")) {
            fetchFullProductDetails(productId);
        } else {
            Toast.makeText(this, "Something went wrong. Please contact the developer.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        setupClickListeners();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (product != null) {
            updateCartBadge();
        }
    }

    private void setupUI() {
        String title = product.getProductName() != null ? product.getProductName() : "Unknown Product";
        binding.tvProductTitle.setText(title);
        binding.tvToolbarTitle.setText(title);
        binding.tvProductDescription.setText(product.getDescription() != null ? product.getDescription() : (product.getShortDescription() != null ? product.getShortDescription() : "No description available"));

        // Brand & Category Header + Specs
        String brand = product.getBrand() != null && !product.getBrand().equalsIgnoreCase("null") ? product.getBrand().trim() : "";
        String category = product.getCategory() != null && !product.getCategory().equalsIgnoreCase("null") ? product.getCategory().trim() : "";

        if (!brand.isEmpty() && !category.isEmpty()) {
            binding.tvBrandCategory.setText(brand + " • " + category);
        } else if (!brand.isEmpty()) {
            binding.tvBrandCategory.setText(brand);
        } else if (!category.isEmpty()) {
            binding.tvBrandCategory.setText(category);
        } else {
            binding.tvBrandCategory.setText("UP MART • FEATURED");
        }

        boolean hasBrand = !brand.isEmpty();
        boolean hasCategory = !category.isEmpty();
        if (hasBrand || hasCategory) {
            binding.layoutSpecs.setVisibility(View.VISIBLE);
            binding.rowSpecBrand.setVisibility(hasBrand ? View.VISIBLE : View.GONE);
            if (hasBrand) binding.tvSpecBrand.setText(brand);
            binding.rowSpecCategory.setVisibility(hasCategory ? View.VISIBLE : View.GONE);
            if (hasCategory) binding.tvSpecCategory.setText(category);
        } else {
            binding.layoutSpecs.setVisibility(View.GONE);
        }

        // Initial setup with base price
        selectedPrice = product.getEffectiveSellingPrice();
        selectedMrp = product.getEffectiveMrp();

        updatePriceDisplay(selectedPrice, selectedMrp);
        updateStockDisplay(product.getStock());

        setupDescriptionExpand();
        setupImageSlider();
        setupDates();
        setupSizeSelection();
        setupDeliveryChargeInfo();
        updateSubtotalAndBuyNowText();
    }

    private void setupDeliveryChargeInfo() {
        if (product == null) return;
        boolean isFreeDelivery = !product.isDeliveryChargeApplicable();
        if (isFreeDelivery) {
            binding.tvDeliveryTitle.setText("FREE Delivery");
            binding.tvDeliveryTitle.setTextColor(getResources().getColor(R.color.savings_green));
            binding.tvDeliverySubtitle.setText("No Delivery Charge");
        } else {
            binding.tvDeliveryTitle.setText("Standard Delivery");
            binding.tvDeliveryTitle.setTextColor(getResources().getColor(R.color.dark_navy));
            binding.tvDeliverySubtitle.setText("Delivery Charge Applicable");
        }
    }

    private void updateStockDisplay(String stockStr) {
        try {
            int stockCount = Integer.parseInt(stockStr != null ? stockStr.replaceAll("[^0-9]", "") : "0");
            if (stockCount <= 0) {
                binding.tvStockStatus.setText("Out of Stock");
                binding.tvStockStatus.setTextColor(getResources().getColor(R.color.color_logout));
                binding.dotStock.setBackgroundTintList(ColorStateList.valueOf(getResources().getColor(R.color.color_logout)));
                binding.btnAddToCart.setEnabled(false);
                binding.btnBuyNow.setEnabled(false);
                binding.btnBuyNow.setAlpha(0.55f);
            } else {
                binding.btnAddToCart.setEnabled(true);
                binding.btnBuyNow.setEnabled(true);
                binding.btnBuyNow.setAlpha(1.0f);
                if (stockCount <= 10) {
                    binding.tvStockStatus.setText("Only " + stockCount + " left in stock!");
                    binding.tvStockStatus.setTextColor(getResources().getColor(R.color.offer_orange));
                    binding.dotStock.setBackgroundTintList(ColorStateList.valueOf(getResources().getColor(R.color.offer_orange)));
                } else {
                    binding.tvStockStatus.setText("In Stock");
                    binding.tvStockStatus.setTextColor(getResources().getColor(R.color.savings_green));
                    binding.dotStock.setBackgroundTintList(ColorStateList.valueOf(getResources().getColor(R.color.savings_green)));
                }
            }
        } catch (Exception e) {
            binding.tvStockStatus.setText(stockStr != null ? stockStr : "In Stock");
            binding.tvStockStatus.setTextColor(getResources().getColor(R.color.savings_green));
            binding.dotStock.setBackgroundTintList(ColorStateList.valueOf(getResources().getColor(R.color.savings_green)));
            binding.btnAddToCart.setEnabled(true);
            binding.btnBuyNow.setEnabled(true);
            binding.btnBuyNow.setAlpha(1.0f);
        }
    }

    private void updatePriceDisplay(String priceStr, String mrpStr) {
        try {
            double sPrice = PriceUtils.parsePrice(priceStr);
            double mPrice = PriceUtils.parsePrice(mrpStr);

            if (mPrice < sPrice || mPrice <= 0) {
                mPrice = sPrice;
            }

            binding.tvPrice.setText("₹" + (int) Math.round(sPrice));

            if (mPrice > sPrice && mPrice > 0) {
                int discount = (int) Math.round(((mPrice - sPrice) / mPrice) * 100);
                int savings = (int) Math.round(mPrice - sPrice);
                if (discount > 0) {
                    binding.tvMrp.setText("₹" + (int) Math.round(mPrice));
                    binding.tvMrp.setPaintFlags(binding.tvMrp.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
                    binding.tvMrp.setVisibility(View.VISIBLE);
                    binding.tvDiscountPercent.setText(discount + "% OFF");
                    binding.tvDiscountPercent.setVisibility(View.VISIBLE);
                    binding.tvHeroDiscount.setText(discount + "% OFF");
                    binding.tvHeroDiscount.setVisibility(View.VISIBLE);
                    binding.tvDealTag.setVisibility(View.VISIBLE);
                    binding.tvSavingsLine.setText("You save ₹" + savings + " • Inclusive of all taxes");
                    binding.tvSavingsLine.setTextColor(getResources().getColor(R.color.savings_green));
                } else {
                    binding.tvMrp.setVisibility(View.GONE);
                    binding.tvDiscountPercent.setVisibility(View.GONE);
                    binding.tvHeroDiscount.setVisibility(View.GONE);
                    binding.tvDealTag.setVisibility(View.GONE);
                    binding.tvSavingsLine.setText("Inclusive of all taxes");
                    binding.tvSavingsLine.setTextColor(getResources().getColor(R.color.text_subtitle));
                }
            } else {
                binding.tvMrp.setVisibility(View.GONE);
                binding.tvDiscountPercent.setVisibility(View.GONE);
                binding.tvHeroDiscount.setVisibility(View.GONE);
                binding.tvDealTag.setVisibility(View.GONE);
                binding.tvSavingsLine.setText("Inclusive of all taxes");
                binding.tvSavingsLine.setTextColor(getResources().getColor(R.color.text_subtitle));
            }
        } catch (Exception e) {
            binding.tvPrice.setText("₹" + priceStr);
            binding.tvMrp.setVisibility(View.GONE);
            binding.tvDiscountPercent.setVisibility(View.GONE);
            binding.tvHeroDiscount.setVisibility(View.GONE);
            binding.tvDealTag.setVisibility(View.GONE);
            binding.tvSavingsLine.setText("Inclusive of all taxes");
        }
        updateSubtotalAndBuyNowText();
    }

    private void updateSubtotalAndBuyNowText() {
        if (binding == null) return;
        double unitPrice = PriceUtils.parsePrice(selectedPrice);
        int total = (int) Math.round(unitPrice * quantity);
        String formatted = PriceUtils.formatPrice(total);
        binding.tvSubtotalPrice.setText(formatted);
        binding.btnBuyNow.setText("Buy Now • " + formatted);
    }

    private void setupSizeSelection() {
        if (product.getSize() == null || product.getSize().trim().isEmpty()
                || product.getSize().equalsIgnoreCase("NULL")
                || product.getSize().equalsIgnoreCase("0")) {
            binding.layoutSizeSelection.setVisibility(View.GONE);
            selectedSize = "";
            return;
        }

        List<ProductModel.SizeVariant> rawVariants = product.getVariants();
        if (rawVariants == null || rawVariants.isEmpty()) {
            binding.layoutSizeSelection.setVisibility(View.GONE);
            selectedSize = "";
            return;
        }

        List<ProductModel.SizeVariant> validVariants = new ArrayList<>();
        for (ProductModel.SizeVariant variant : rawVariants) {
            if (variant != null && variant.sizeName != null && !variant.sizeName.trim().isEmpty()) {
                validVariants.add(variant);
            }
        }

        if (validVariants.isEmpty()) {
            binding.layoutSizeSelection.setVisibility(View.GONE);
            selectedSize = "";
            return;
        }

        binding.layoutSizeSelection.setVisibility(View.VISIBLE);
        int optionCount = validVariants.size();
        binding.tvVariantCount.setText("(" + optionCount + (optionCount == 1 ? " option)" : " options)"));

        if (binding.rvVariants.getLayoutManager() == null) {
            binding.rvVariants.setLayoutManager(
                    new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
        }

        // Preserve previous selection across product refresh if possible; else pick first in-stock variant
        int defaultIdx = -1;
        if (selectedSize != null && !selectedSize.isEmpty()) {
            for (int i = 0; i < validVariants.size(); i++) {
                String candidateName = validVariants.get(i).sizeName.trim();
                if (selectedSize.equalsIgnoreCase(candidateName)) {
                    defaultIdx = i;
                    break;
                }
            }
        }
        if (defaultIdx < 0) {
            defaultIdx = 0;
            for (int i = 0; i < validVariants.size(); i++) {
                if (parseStockCount(validVariants.get(i).getEffectiveVariantStock(product.getStock())) != 0) {
                    defaultIdx = i;
                    break;
                }
            }
        }

        VariantAdapter variantAdapter = new VariantAdapter(validVariants, defaultIdx);
        binding.rvVariants.setAdapter(variantAdapter);
        applyVariantSelection(validVariants.get(defaultIdx));
    }

    /**
     * Parses stock counts for variant display.
     * Returns -1 when stock text has no numeric limit (treated as in-stock),
     * 0 when explicitly zero or out-of-stock, or the positive integer count.
     */
    private int parseStockCount(String stockStr) {
        if (stockStr == null) return -1;
        String trimmed = stockStr.trim();
        if (trimmed.isEmpty() || trimmed.equalsIgnoreCase("null")) return -1;

        String lower = trimmed.toLowerCase(java.util.Locale.getDefault());
        if (lower.contains("out of stock") || lower.contains("sold out") || lower.contains("unavailable")) {
            return 0;
        }

        try {
            String digits = trimmed.replaceAll("[^0-9]", "");
            if (!digits.isEmpty()) {
                return Integer.parseInt(digits);
            }
        } catch (Exception ignored) {}
        return -1;
    }

    private void applyVariantSelection(ProductModel.SizeVariant variant) {
        if (variant == null) return;
        selectedSize = variant.sizeName != null ? variant.sizeName.trim() : "";
        binding.tvSelectedVariantLabel.setText("Selected: " + selectedSize);

        selectedPrice = variant.getEffectiveVariantSellingPrice(product.getEffectiveSellingPrice());
        selectedMrp = variant.getEffectiveVariantMrp(product.getEffectiveMrp(), selectedPrice);
        String variantStock = variant.getEffectiveVariantStock(product.getStock());

        int stockNum = parseStockCount(variantStock);
        if (stockNum > 0 && quantity > stockNum) {
            quantity = stockNum;
            binding.tvQuantity.setText(String.valueOf(quantity));
        }

        updatePriceDisplay(selectedPrice, selectedMrp);
        updateStockDisplay(variantStock);
        checkCartStatusForSelectedSize();
    }

    private class VariantAdapter extends RecyclerView.Adapter<VariantAdapter.VariantViewHolder> {
        private final List<ProductModel.SizeVariant> variants;
        private int selectedIndex;

        VariantAdapter(List<ProductModel.SizeVariant> variants, int initialSelectedIndex) {
            this.variants = variants;
            this.selectedIndex = initialSelectedIndex;
        }

        @NonNull
        @Override
        public VariantViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_variant_option, parent, false);
            return new VariantViewHolder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull VariantViewHolder holder, int position) {
            ProductModel.SizeVariant variant = variants.get(position);
            boolean isSelected = position == selectedIndex;

            String sizeLabel = variant.sizeName != null ? variant.sizeName.trim() : "";
            holder.tvName.setText(sizeLabel);

            String effPrice = variant.getEffectiveVariantSellingPrice(product.getEffectiveSellingPrice());
            String effMrp = variant.getEffectiveVariantMrp(product.getEffectiveMrp(), effPrice);
            int sellInt = PriceUtils.parsePriceInt(effPrice);
            int mrpInt = PriceUtils.parsePriceInt(effMrp);

            holder.tvPrice.setText("₹" + sellInt);
            if (mrpInt > sellInt) {
                holder.tvMrp.setVisibility(View.VISIBLE);
                holder.tvMrp.setText("₹" + mrpInt);
                holder.tvMrp.setPaintFlags(holder.tvMrp.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
            } else {
                holder.tvMrp.setVisibility(View.GONE);
            }

            int stockCount = parseStockCount(variant.getEffectiveVariantStock(product.getStock()));
            boolean outOfStock = stockCount == 0;

            holder.tvStock.setVisibility(View.VISIBLE);
            if (outOfStock) {
                holder.tvStock.setText("Sold out");
                holder.tvStock.setTextColor(Color.parseColor("#DC2626"));
            } else if (stockCount > 0 && stockCount <= 5) {
                holder.tvStock.setText("Only " + stockCount + " left");
                holder.tvStock.setTextColor(Color.parseColor("#D97706"));
            } else {
                holder.tvStock.setText("In stock");
                holder.tvStock.setTextColor(Color.parseColor("#059669"));
            }

            if (isSelected) {
                holder.card.setCardBackgroundColor(ContextCompat.getColor(ProductDetailActivity.this, R.color.brand_red_light));
                holder.card.setStrokeColor(ContextCompat.getColor(ProductDetailActivity.this, R.color.brand_red));
                holder.card.setStrokeWidth(Math.round(PriceUtils.dpToPx(ProductDetailActivity.this, 2)));
                holder.card.setCardElevation(PriceUtils.dpToPx(ProductDetailActivity.this, 3));
                holder.tvName.setTextColor(ContextCompat.getColor(ProductDetailActivity.this, R.color.brand_red));
                holder.tvPrice.setTextColor(ContextCompat.getColor(ProductDetailActivity.this, R.color.text_primary));
                holder.ivCheck.setVisibility(View.VISIBLE);
                holder.card.setAlpha(outOfStock ? 0.78f : 1.0f);
            } else {
                holder.card.setCardBackgroundColor(Color.WHITE);
                holder.card.setStrokeColor(Color.parseColor("#E2E8F0"));
                holder.card.setStrokeWidth(Math.round(PriceUtils.dpToPx(ProductDetailActivity.this, 1)));
                holder.card.setCardElevation(PriceUtils.dpToPx(ProductDetailActivity.this, 1));
                holder.tvName.setTextColor(ContextCompat.getColor(ProductDetailActivity.this, R.color.text_primary));
                holder.tvPrice.setTextColor(ContextCompat.getColor(ProductDetailActivity.this, R.color.text_subtitle));
                holder.ivCheck.setVisibility(View.GONE);
                holder.card.setAlpha(outOfStock ? 0.58f : 1.0f);
            }

            holder.card.setOnClickListener(v -> {
                int pos = holder.getBindingAdapterPosition();
                if (pos == RecyclerView.NO_POSITION) return;
                animateTapPop(v, 1.06f);
                if (pos == selectedIndex) return;
                int prev = selectedIndex;
                selectedIndex = pos;
                notifyItemChanged(prev);
                notifyItemChanged(selectedIndex);
                applyVariantSelection(variants.get(pos));
                binding.rvVariants.smoothScrollToPosition(pos);
            });
        }

        @Override
        public int getItemCount() {
            return variants.size();
        }

        class VariantViewHolder extends RecyclerView.ViewHolder {
            final MaterialCardView card;
            final TextView tvName;
            final TextView tvPrice;
            final TextView tvMrp;
            final TextView tvStock;
            final ImageView ivCheck;

            VariantViewHolder(@NonNull View itemView) {
                super(itemView);
                card = itemView.findViewById(R.id.card_variant);
                tvName = itemView.findViewById(R.id.tv_variant_name);
                tvPrice = itemView.findViewById(R.id.tv_variant_price);
                tvMrp = itemView.findViewById(R.id.tv_variant_mrp);
                tvStock = itemView.findViewById(R.id.tv_variant_stock);
                ivCheck = itemView.findViewById(R.id.iv_variant_check);
            }
        }
    }

    private void setupDates() {
        boolean showMfg = product.getManufactureDate() != null && !product.getManufactureDate().isEmpty();
        boolean showExp = product.getExpiryDate() != null && !product.getExpiryDate().isEmpty();

        if (showMfg || showExp) {
            binding.cardProductDates.setVisibility(View.VISIBLE);
            
            if (showMfg) {
                binding.layoutMfgDate.setVisibility(View.VISIBLE);
                binding.tvMfgDate.setText(product.getManufactureDate());
            } else {
                binding.layoutMfgDate.setVisibility(View.GONE);
            }

            if (showExp) {
                binding.layoutExpDate.setVisibility(View.VISIBLE);
                binding.tvExpDate.setText(product.getExpiryDate());
            } else {
                binding.layoutExpDate.setVisibility(View.GONE);
            }

            if (showMfg && showExp) {
                binding.dateDivider.setVisibility(View.VISIBLE);
            } else {
                binding.dateDivider.setVisibility(View.GONE);
            }
        } else {
            binding.cardProductDates.setVisibility(View.GONE);
        }
    }

    private void setupDescriptionExpand() {
        binding.tvProductDescription.post(() -> {
            if (binding.tvProductDescription.getLineCount() > 4) {
                binding.tvReadMore.setVisibility(View.VISIBLE);
            } else {
                binding.tvReadMore.setVisibility(View.GONE);
            }
        });

        View.OnClickListener toggleDescription = v -> {
            if (isDescriptionExpanded) {
                binding.tvProductDescription.setMaxLines(4);
                binding.tvReadMore.setText("Read More");
            } else {
                binding.tvProductDescription.setMaxLines(Integer.MAX_VALUE);
                binding.tvReadMore.setText("Read Less");
            }
            isDescriptionExpanded = !isDescriptionExpanded;
        };

        binding.tvReadMore.setOnClickListener(toggleDescription);
        binding.tvProductDescription.setOnClickListener(toggleDescription);
    }

    private void setupImageSlider() {
        galleryImages.clear();
        addImageToList(product.getProductImage(), galleryImages);
        addImageToList(product.getProductImage2(), galleryImages);
        addImageToList(product.getProductImage3(), galleryImages);
        addImageToList(product.getProductImage4(), galleryImages);
        addImageToList(product.getProductImage5(), galleryImages);

        if (galleryImages.isEmpty()) {
            galleryImages.add("");
        }

        selectedGalleryIndex = 0;

        GalleryPagerAdapter galleryPagerAdapter = new GalleryPagerAdapter(galleryImages);
        binding.vpProductGallery.setAdapter(galleryPagerAdapter);
        binding.vpProductGallery.setOffscreenPageLimit(Math.max(1, Math.min(3, galleryImages.size())));
        binding.vpProductGallery.setPageTransformer((page, position) -> {
            float absPos = Math.abs(position);
            float scale = 1.0f - (0.08f * Math.min(1f, absPos));
            page.setPivotX(page.getWidth() / 2f);
            page.setPivotY(page.getHeight() / 2f);
            page.setScaleX(scale);
            page.setScaleY(scale);
            page.setAlpha(1.0f - (0.30f * Math.min(1f, absPos)));
        });

        int total = galleryImages.size();
        if (total > 1) {
            binding.tvGalleryCounter.setVisibility(View.VISIBLE);
            binding.tvGalleryCounter.setText("1 / " + total);
            renderFlipkartDots(total, 0);
        } else {
            binding.tvGalleryCounter.setVisibility(View.GONE);
            binding.layoutGalleryDots.setVisibility(View.GONE);
            binding.layoutGalleryDots.removeAllViews();
        }

        if (!galleryCallbackRegistered) {
            galleryCallbackRegistered = true;
            binding.vpProductGallery.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
                @Override
                public void onPageSelected(int position) {
                    super.onPageSelected(position);
                    selectedGalleryIndex = position;
                    int count = galleryImages.size();
                    if (count > 1) {
                        binding.tvGalleryCounter.setText((position + 1) + " / " + count);
                        binding.tvGalleryCounter.animate().cancel();
                        binding.tvGalleryCounter.setScaleX(0.92f);
                        binding.tvGalleryCounter.setScaleY(0.92f);
                        binding.tvGalleryCounter.animate().scaleX(1f).scaleY(1f).setDuration(150).start();
                        updateFlipkartDots(position);
                    }
                }
            });
        }

        // Smooth entrance fade & scale-in animation for hero photo
        binding.vpProductGallery.animate().cancel();
        binding.vpProductGallery.setAlpha(0f);
        binding.vpProductGallery.setScaleX(0.95f);
        binding.vpProductGallery.setScaleY(0.95f);
        binding.vpProductGallery.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(280)
                .setInterpolator(new android.view.animation.OvershootInterpolator(0.6f))
                .start();
    }

    private void renderFlipkartDots(int count, int activeIndex) {
        binding.layoutGalleryDots.removeAllViews();
        binding.layoutGalleryDots.setVisibility(View.VISIBLE);
        int dotSize = Math.round(6f * getResources().getDisplayMetrics().density);
        int activeWidth = Math.round(18f * getResources().getDisplayMetrics().density);
        int margin = Math.round(3.5f * getResources().getDisplayMetrics().density);

        for (int i = 0; i < count; i++) {
            final int index = i;
            View dot = new View(this);
            boolean active = i == activeIndex;
            android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(
                    active ? activeWidth : dotSize, dotSize);
            lp.setMargins(margin, 0, margin, 0);
            dot.setLayoutParams(lp);
            dot.setBackgroundResource(R.drawable.bg_light_green_pill);
            dot.setBackgroundTintList(ColorStateList.valueOf(
                    active ? android.graphics.Color.parseColor("#111827")
                           : android.graphics.Color.parseColor("#CBD5E1")));
            dot.setOnClickListener(v -> binding.vpProductGallery.setCurrentItem(index, true));
            binding.layoutGalleryDots.addView(dot);
        }
    }

    private void updateFlipkartDots(int activeIndex) {
        int count = binding.layoutGalleryDots.getChildCount();
        int dotSize = Math.round(6f * getResources().getDisplayMetrics().density);
        int activeWidth = Math.round(18f * getResources().getDisplayMetrics().density);
        int margin = Math.round(3.5f * getResources().getDisplayMetrics().density);

        for (int i = 0; i < count; i++) {
            View dot = binding.layoutGalleryDots.getChildAt(i);
            boolean active = i == activeIndex;
            android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(
                    active ? activeWidth : dotSize, dotSize);
            lp.setMargins(margin, 0, margin, 0);
            dot.setLayoutParams(lp);
            dot.setBackgroundTintList(ColorStateList.valueOf(
                    active ? android.graphics.Color.parseColor("#111827")
                           : android.graphics.Color.parseColor("#CBD5E1")));
        }
    }

    private void openFullScreenGallery(int position) {
        if (product == null) return;
        ArrayList<String> images = new ArrayList<>();
        addImageToList(product.getProductImage(), images);
        addImageToList(product.getProductImage2(), images);
        addImageToList(product.getProductImage3(), images);
        addImageToList(product.getProductImage4(), images);
        addImageToList(product.getProductImage5(), images);

        if (images.isEmpty()) return;

        Intent intent = new Intent(ProductDetailActivity.this, FullScreenImageActivity.class);
        intent.putStringArrayListExtra("images", images);
        intent.putExtra("position", Math.max(0, Math.min(position, images.size() - 1)));
        startActivity(intent);
    }

    private void loadProductGalleryImage(String imageSource, ImageView imageView) {
        if (imageSource == null || imageSource.isEmpty()) {
            imageView.setImageResource(R.drawable.ic_headphones);
            return;
        }
        if (imageSource.startsWith("http")) {
            Glide.with(this)
                    .load(imageSource)
                    .placeholder(R.drawable.ic_headphones)
                    .error(R.drawable.ic_headphones)
                    .transition(DrawableTransitionOptions.withCrossFade(220))
                    .into(imageView);
        } else {
            int resId = getResources().getIdentifier(imageSource, "drawable", getPackageName());
            if (resId != 0) {
                Glide.with(this)
                        .load(resId)
                        .placeholder(R.drawable.ic_headphones)
                        .transition(DrawableTransitionOptions.withCrossFade(220))
                        .into(imageView);
            } else {
                Glide.with(this)
                        .load(imageSource)
                        .placeholder(R.drawable.ic_headphones)
                        .error(R.drawable.ic_headphones)
                        .transition(DrawableTransitionOptions.withCrossFade(220))
                        .into(imageView);
            }
        }
    }

    private class GalleryPagerAdapter extends RecyclerView.Adapter<GalleryPagerAdapter.SlideViewHolder> {
        private final List<String> items;

        GalleryPagerAdapter(List<String> items) {
            this.items = items;
        }

        @NonNull
        @Override
        public SlideViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_product_gallery, parent, false);
            return new SlideViewHolder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull SlideViewHolder holder, int position) {
            loadProductGalleryImage(items.get(position), holder.ivImage);
            holder.itemView.setOnClickListener(v -> {
                animateTapPop(v, 0.97f);
                openFullScreenGallery(position);
            });
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        class SlideViewHolder extends RecyclerView.ViewHolder {
            final ImageView ivImage;

            SlideViewHolder(@NonNull View itemView) {
                super(itemView);
                ivImage = itemView.findViewById(R.id.iv_gallery_image);
            }
        }
    }

    private void addImageToList(String imageSource, List<String> images) {
        if (imageSource == null || imageSource.isEmpty()) return;
        images.add(imageSource);
    }

    private void setupRecommendations() {
        binding.rvYouMayAlsoLike.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
        binding.rvMoreProducts.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));

        CarouselZoomHelper.attach(binding.rvYouMayAlsoLike, 172, 1.06f, 0.84f, 0.84f, true);
        CarouselZoomHelper.attach(binding.rvMoreProducts, 172, 1.06f, 0.84f, 0.84f, true);

        fetchRecommendations();
    }

    private void setupReviews() {
        binding.rvReviews.setLayoutManager(new LinearLayoutManager(this));
        binding.rvReviews.setHasFixedSize(false);
        reviewAdapter = new ReviewAdapter(reviewList);
        binding.rvReviews.setAdapter(reviewAdapter);
        setupReviewFilterListeners();
        fetchReviews();
    }

    private void setupReviewFilterListeners() {
        binding.chipReviewAll.setOnClickListener(v -> applyReviewFilter(0));
        binding.chipReview5.setOnClickListener(v -> applyReviewFilter(5));
        binding.chipReview4.setOnClickListener(v -> applyReviewFilter(4));
        binding.chipReview3.setOnClickListener(v -> applyReviewFilter(3));
        binding.chipReview2.setOnClickListener(v -> applyReviewFilter(2));
        binding.chipReview1.setOnClickListener(v -> applyReviewFilter(1));

        binding.rowStar5.setOnClickListener(v -> applyReviewFilter(selectedStarFilter == 5 ? 0 : 5));
        binding.rowStar4.setOnClickListener(v -> applyReviewFilter(selectedStarFilter == 4 ? 0 : 4));
        binding.rowStar3.setOnClickListener(v -> applyReviewFilter(selectedStarFilter == 3 ? 0 : 3));
        binding.rowStar2.setOnClickListener(v -> applyReviewFilter(selectedStarFilter == 2 ? 0 : 2));
        binding.rowStar1.setOnClickListener(v -> applyReviewFilter(selectedStarFilter == 1 ? 0 : 1));
    }

    private void fetchReviews() {
        if (product == null || product.getProductId() == null) return;
        String productIdFilter = "eq." + product.getProductId();
        SupabaseClient.getApiService().fetchReviews(
                SupabaseClient.SUPABASE_ANON_KEY,
                "Bearer " + SupabaseClient.SUPABASE_ANON_KEY,
                productIdFilter,
                "*"
        ).enqueue(new Callback<List<ReviewModel>>() {
            @Override
            public void onResponse(@NonNull Call<List<ReviewModel>> call, @NonNull Response<List<ReviewModel>> response) {
                if (isFinishing() || isDestroyed()) return;
                if (response.isSuccessful() && response.body() != null) {
                    allReviews.clear();
                    allReviews.addAll(response.body());
                    // Sort newest customer reviews first
                    allReviews.sort((a, b) -> {
                        String ca = a != null && a.getCreatedAt() != null ? a.getCreatedAt() : "";
                        String cb = b != null && b.getCreatedAt() != null ? b.getCreatedAt() : "";
                        return cb.compareTo(ca);
                    });
                    calculateAverageRating(allReviews);
                    applyReviewFilter(selectedStarFilter);
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<ReviewModel>> call, @NonNull Throwable t) {
                Log.e("ReviewFetch", "Error: " + t.getMessage());
            }
        });
    }

    private void applyReviewFilter(int starFilter) {
        if (binding == null) return;
        selectedStarFilter = starFilter;

        reviewList.clear();
        for (ReviewModel review : allReviews) {
            if (review == null) continue;
            if (starFilter == 0 || review.getRating() == starFilter) {
                reviewList.add(review);
            }
        }

        if (reviewAdapter != null) {
            reviewAdapter.notifyDataSetChanged();
        }
        binding.rvReviews.requestLayout();

        updateReviewFilterChipStyles(starFilter);

        if (allReviews.isEmpty()) {
            binding.hsvReviewFilters.setVisibility(View.GONE);
            binding.tvReviewsListHeading.setVisibility(View.GONE);
            binding.tvNoReviews.setText("No reviews yet. Be the first to share your experience!");
            binding.tvNoReviews.setVisibility(View.VISIBLE);
            binding.rvReviews.setVisibility(View.GONE);
        } else {
            binding.hsvReviewFilters.setVisibility(View.VISIBLE);
            binding.tvReviewsListHeading.setVisibility(View.VISIBLE);
            if (starFilter == 0) {
                binding.tvReviewsListHeading.setText("All Customer Reviews (" + reviewList.size() + ")");
            } else {
                binding.tvReviewsListHeading.setText(starFilter + "★ Reviews (" + reviewList.size() + ")");
            }

            if (reviewList.isEmpty()) {
                binding.tvNoReviews.setText("No " + starFilter + "★ reviews yet — tap All to view all reviews");
                binding.tvNoReviews.setVisibility(View.VISIBLE);
                binding.rvReviews.setVisibility(View.GONE);
            } else {
                binding.tvNoReviews.setVisibility(View.GONE);
                binding.rvReviews.setVisibility(View.VISIBLE);
            }
        }
    }

    private void updateReviewFilterChipStyles(int selectedStar) {
        android.widget.TextView[] chips = {
                binding.chipReviewAll,
                binding.chipReview5,
                binding.chipReview4,
                binding.chipReview3,
                binding.chipReview2,
                binding.chipReview1
        };
        int[] stars = {0, 5, 4, 3, 2, 1};
        int selectedColor = getResources().getColor(R.color.brand_red);
        int defaultColor = android.graphics.Color.parseColor("#374151");

        for (int i = 0; i < chips.length; i++) {
            boolean active = stars[i] == selectedStar;
            chips[i].setBackgroundResource(active ? R.drawable.bg_filter_chip_selected : R.drawable.bg_filter_chip);
            chips[i].setTextColor(active ? selectedColor : defaultColor);
            chips[i].setTypeface(null, active ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        }
    }

    private void calculateAverageRating(List<ReviewModel> reviews) {
        if (reviews == null || reviews.isEmpty()) {
            binding.tvAvgRatingTop.setText("0.0");
            binding.layoutTopRatingPill.setBackgroundTintList(
                    ColorStateList.valueOf(android.graphics.Color.parseColor("#9CA3AF")));
            binding.tvReviewsCountTop.setText("No reviews");
            binding.tvAvgRatingLarge.setText("0.0");
            binding.tvRatingVerdict.setText("No Ratings Yet");
            binding.tvRatingVerdict.setTextColor(getResources().getColor(R.color.text_subtitle));
            binding.avgRatingBar.setRating(0);
            binding.tvTotalReviewsCount.setText("0 ratings & reviews");
            binding.chipReviewAll.setText("All");
            updateStarDistribution(0, 0, 0, 0, 0, 0);
            return;
        }

        float totalRating = 0;
        int c5 = 0, c4 = 0, c3 = 0, c2 = 0, c1 = 0;
        for (ReviewModel review : reviews) {
            int r = review.getRating();
            totalRating += r;
            if (r >= 5) c5++;
            else if (r == 4) c4++;
            else if (r == 3) c3++;
            else if (r == 2) c2++;
            else if (r >= 1) c1++;
        }
        int totalCount = reviews.size();
        float average = totalRating / totalCount;

        String avgStr = String.format(java.util.Locale.getDefault(), "%.1f", average);
        binding.tvAvgRatingTop.setText(avgStr);
        int pillColor = average >= 3.5f
                ? android.graphics.Color.parseColor("#059669")
                : android.graphics.Color.parseColor("#D97706");
        binding.layoutTopRatingPill.setBackgroundTintList(ColorStateList.valueOf(pillColor));
        binding.tvReviewsCountTop.setText(totalCount + (totalCount == 1 ? " review" : " reviews"));

        binding.tvAvgRatingLarge.setText(avgStr);
        binding.avgRatingBar.setRating(average);
        binding.tvTotalReviewsCount.setText(totalCount + (totalCount == 1 ? " rating & review" : " ratings & reviews"));

        String verdict;
        if (average >= 4.5f) verdict = "Excellent";
        else if (average >= 4.0f) verdict = "Very Good";
        else if (average >= 3.0f) verdict = "Good";
        else if (average >= 2.0f) verdict = "Average";
        else verdict = "Needs Improvement";
        binding.tvRatingVerdict.setText(verdict);
        binding.tvRatingVerdict.setTextColor(pillColor);

        binding.chipReviewAll.setText("All (" + totalCount + ")");
        binding.chipReview5.setText("5 ★ (" + c5 + ")");
        binding.chipReview4.setText("4 ★ (" + c4 + ")");
        binding.chipReview3.setText("3 ★ (" + c3 + ")");
        binding.chipReview2.setText("2 ★ (" + c2 + ")");
        binding.chipReview1.setText("1 ★ (" + c1 + ")");

        updateStarDistribution(totalCount, c5, c4, c3, c2, c1);
    }

    private void updateStarDistribution(int total, int c5, int c4, int c3, int c2, int c1) {
        if (binding == null) return;
        binding.pbStar5.setProgress(total > 0 ? (c5 * 100) / total : 0);
        binding.pbStar4.setProgress(total > 0 ? (c4 * 100) / total : 0);
        binding.pbStar3.setProgress(total > 0 ? (c3 * 100) / total : 0);
        binding.pbStar2.setProgress(total > 0 ? (c2 * 100) / total : 0);
        binding.pbStar1.setProgress(total > 0 ? (c1 * 100) / total : 0);
        binding.tvStar5Count.setText(String.valueOf(c5));
        binding.tvStar4Count.setText(String.valueOf(c4));
        binding.tvStar3Count.setText(String.valueOf(c3));
        binding.tvStar2Count.setText(String.valueOf(c2));
        binding.tvStar1Count.setText(String.valueOf(c1));
    }

    private void showAddReviewDialog(int initialRating) {
        if (sessionManager.getUserId().isEmpty()) {
            Toast.makeText(this, "Please login to write a review", Toast.LENGTH_SHORT).show();
            startActivity(new Intent(this, AuthActivity.class));
            return;
        }

        BottomSheetDialog dialog = new BottomSheetDialog(this);
        View dialogView = getLayoutInflater().inflate(R.layout.dialog_add_review, null);
        dialog.setContentView(dialogView);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        dialog.setOnShowListener(d -> {
            View sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (sheet != null) {
                sheet.setBackgroundColor(Color.TRANSPARENT);
                BottomSheetBehavior<View> behavior = BottomSheetBehavior.from(sheet);
                behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
                behavior.setSkipCollapsed(true);
            }
        });

        ImageView ivThumb = dialogView.findViewById(R.id.iv_review_product_thumb);
        TextView tvProductName = dialogView.findViewById(R.id.tv_review_product_name);
        TextView tvProductMeta = dialogView.findViewById(R.id.tv_review_product_meta);
        View btnClose = dialogView.findViewById(R.id.btn_close_review);

        ImageView[] starViews = {
                dialogView.findViewById(R.id.iv_star_1),
                dialogView.findViewById(R.id.iv_star_2),
                dialogView.findViewById(R.id.iv_star_3),
                dialogView.findViewById(R.id.iv_star_4),
                dialogView.findViewById(R.id.iv_star_5)
        };
        TextView tvVerdictPill = dialogView.findViewById(R.id.tv_rating_verdict_pill);
        TextView tvQuickTagsLabel = dialogView.findViewById(R.id.tv_quick_tags_label);
        ChipGroup cgReviewTags = dialogView.findViewById(R.id.cg_review_tags);

        TextInputEditText etTitle = dialogView.findViewById(R.id.et_review_title);
        TextInputEditText etComment = dialogView.findViewById(R.id.et_comment);
        TextView tvCharCount = dialogView.findViewById(R.id.tv_char_count);
        TextView tvQualityHint = dialogView.findViewById(R.id.tv_review_quality_hint);
        TextView tvPostingAs = dialogView.findViewById(R.id.tv_posting_as);
        MaterialButton btnSubmit = dialogView.findViewById(R.id.btn_submit_review);

        if (product != null) {
            Glide.with(this)
                    .load(product.getProductImage())
                    .placeholder(R.drawable.ic_box)
                    .error(R.drawable.ic_box)
                    .into(ivThumb);
            tvProductName.setText(product.getProductName() != null ? product.getProductName() : "UP Mart Product");

            StringBuilder metaBuilder = new StringBuilder();
            if (selectedSize != null && !selectedSize.trim().isEmpty()) {
                metaBuilder.append("Variant: ").append(selectedSize.trim());
            }
            int priceInt = PriceUtils.parsePriceInt(selectedPrice);
            if (priceInt > 0) {
                if (metaBuilder.length() > 0) metaBuilder.append("  •  ");
                metaBuilder.append("₹").append(priceInt);
            }
            if (metaBuilder.length() > 0) {
                tvProductMeta.setVisibility(View.VISIBLE);
                tvProductMeta.setText(metaBuilder.toString());
            } else {
                tvProductMeta.setVisibility(View.GONE);
            }
        }

        String rawUserName = sessionManager.getUserName() != null ? sessionManager.getUserName().trim() : "";
        String reviewerName = rawUserName.isEmpty() || "null".equalsIgnoreCase(rawUserName) ? "UP Mart Customer" : rawUserName;
        tvPostingAs.setText("Posting publicly as " + reviewerName + " • Verified Reviewer");

        btnClose.setOnClickListener(v -> dialog.dismiss());

        final int[] selectedRating = {0};
        final boolean[] titleManuallyEdited = {false};
        final boolean[] programmaticTitleChange = {false};
        final Set<String> activeTags = new LinkedHashSet<>();

        etTitle.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (!programmaticTitleChange[0]) {
                    titleManuallyEdited[0] = s != null && !s.toString().trim().isEmpty();
                }
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });

        etComment.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                int len = s != null ? s.length() : 0;
                tvCharCount.setText(len + " / 500");
                if (len >= 15) {
                    tvQualityHint.setText("✓ Detailed review — helpful for other shoppers");
                    tvQualityHint.setTextColor(Color.parseColor("#059669"));
                } else if (len > 0) {
                    tvQualityHint.setText("Add " + (15 - len) + " more characters for a helpful review");
                    tvQualityHint.setTextColor(Color.parseColor("#6B7280"));
                } else {
                    tvQualityHint.setText("Tip: Reviews with 15+ characters help other shoppers decide");
                    tvQualityHint.setTextColor(Color.parseColor("#6B7280"));
                }
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });

        Runnable refreshTags = () -> populateReviewTagChips(
                cgReviewTags,
                tvQuickTagsLabel,
                selectedRating[0],
                activeTags,
                etComment
        );

        for (int i = 0; i < starViews.length; i++) {
            final int starValue = i + 1;
            starViews[i].setOnClickListener(v -> {
                selectedRating[0] = starValue;
                applyComposerStarVisuals(starViews, tvVerdictPill, starValue, true);
                if (!titleManuallyEdited[0]) {
                    programmaticTitleChange[0] = true;
                    etTitle.setText(getSuggestedReviewTitle(starValue));
                    if (etTitle.getText() != null) {
                        etTitle.setSelection(etTitle.getText().length());
                    }
                    programmaticTitleChange[0] = false;
                }
                refreshTags.run();
            });
        }

        if (initialRating >= 1 && initialRating <= 5) {
            selectedRating[0] = initialRating;
            applyComposerStarVisuals(starViews, tvVerdictPill, initialRating, false);
            programmaticTitleChange[0] = true;
            etTitle.setText(getSuggestedReviewTitle(initialRating));
            programmaticTitleChange[0] = false;
        }
        refreshTags.run();

        btnSubmit.setOnClickListener(v -> {
            if (selectedRating[0] <= 0) {
                animateTapPop(tvVerdictPill, 1.08f);
                Toast.makeText(this, "Please select at least 1 star", Toast.LENGTH_SHORT).show();
                return;
            }

            String title = etTitle.getText() != null ? etTitle.getText().toString().trim() : "";
            String body = etComment.getText() != null ? etComment.getText().toString().trim() : "";

            String finalComment;
            if (!title.isEmpty() && !body.isEmpty()) {
                finalComment = title + "\n" + body;
            } else if (!body.isEmpty()) {
                finalComment = body;
            } else {
                finalComment = title;
            }

            btnSubmit.setEnabled(false);
            btnSubmit.setText("Submitting...");
            submitReviewToSupabase(selectedRating[0], finalComment, dialog, btnSubmit);
        });

        dialog.show();
    }

    private void applyComposerStarVisuals(ImageView[] starViews, TextView tvVerdictPill, int rating, boolean animate) {
        int activeColor;
        int pillBgColor;
        String verdictText;

        if (rating >= 5) {
            activeColor = Color.parseColor("#059669");
            pillBgColor = Color.parseColor("#ECFDF5");
            verdictText = "5 ★  Super! Terrific";
        } else if (rating == 4) {
            activeColor = Color.parseColor("#10B981");
            pillBgColor = Color.parseColor("#ECFDF5");
            verdictText = "4 ★  Very Good";
        } else if (rating == 3) {
            activeColor = Color.parseColor("#D97706");
            pillBgColor = Color.parseColor("#FFFBEB");
            verdictText = "3 ★  Good";
        } else if (rating == 2) {
            activeColor = Color.parseColor("#EA580C");
            pillBgColor = Color.parseColor("#FFF7ED");
            verdictText = "2 ★  Fair";
        } else {
            activeColor = Color.parseColor("#DC2626");
            pillBgColor = Color.parseColor("#FEF2F2");
            verdictText = "1 ★  Very Bad";
        }

        int inactiveColor = Color.parseColor("#D1D5DB");
        for (int i = 0; i < starViews.length; i++) {
            boolean filled = i < rating;
            starViews[i].setImageTintList(ColorStateList.valueOf(filled ? activeColor : inactiveColor));
        }

        if (animate && rating >= 1 && rating <= starViews.length) {
            animateTapPop(starViews[rating - 1], 1.22f);
        }

        tvVerdictPill.setText(verdictText);
        tvVerdictPill.setTextColor(activeColor);
        tvVerdictPill.setBackgroundTintList(ColorStateList.valueOf(pillBgColor));
    }

    private String getSuggestedReviewTitle(int rating) {
        if (rating >= 5) return "Terrific purchase!";
        if (rating == 4) return "Very good product";
        if (rating == 3) return "Nice and decent";
        if (rating == 2) return "Could be better";
        return "Not satisfied";
    }

    private void populateReviewTagChips(
            ChipGroup chipGroup,
            TextView labelView,
            int rating,
            Set<String> activeTags,
            TextInputEditText etComment
    ) {
        String[] suggestions;
        if (rating >= 4 || rating == 0) {
            labelView.setText("What did you like? (Tap to add)");
            suggestions = new String[]{"Value for money", "Great quality", "Worth buying", "Fast delivery", "Nice packaging", "True to image"};
        } else if (rating == 3) {
            labelView.setText("Share what stood out (Tap to add)");
            suggestions = new String[]{"Decent quality", "Fair price", "Good packaging", "Average fit"};
        } else {
            labelView.setText("What went wrong? (Tap to add)");
            suggestions = new String[]{"Quality could be better", "Not worth price", "Different from image", "Packaging issue"};
        }

        chipGroup.removeAllViews();
        int brandRed = ContextCompat.getColor(this, R.color.brand_red);
        int brandRedLight = ContextCompat.getColor(this, R.color.brand_red_light);
        int textPrimary = ContextCompat.getColor(this, R.color.text_primary);
        int neutralBg = Color.parseColor("#F3F4F6");
        int neutralStroke = Color.parseColor("#E5E7EB");

        for (String tag : suggestions) {
            Chip chip = new Chip(this);
            chip.setText(tag);
            chip.setCheckable(true);
            chip.setClickable(true);
            chip.setTextSize(12f);
            chip.setEnsureMinTouchTargetSize(false);
            chip.setShapeAppearanceModel(
                    chip.getShapeAppearanceModel().toBuilder()
                            .setAllCornerSizes(PriceUtils.dpToPx(this, 16))
                            .build()
            );
            chip.setCheckedIconVisible(false);

            boolean isSelected = activeTags.contains(tag);
            chip.setChecked(isSelected);
            styleReviewTagChip(chip, isSelected, brandRed, brandRedLight, textPrimary, neutralBg, neutralStroke);

            chip.setOnCheckedChangeListener((buttonView, isChecked) -> {
                styleReviewTagChip(chip, isChecked, brandRed, brandRedLight, textPrimary, neutralBg, neutralStroke);
                if (isChecked) {
                    activeTags.add(tag);
                    appendTagToComment(etComment, tag);
                } else {
                    activeTags.remove(tag);
                    removeTagFromComment(etComment, tag);
                }
            });

            chipGroup.addView(chip);
        }
    }

    private void styleReviewTagChip(
            Chip chip,
            boolean selected,
            int brandRed,
            int brandRedLight,
            int textPrimary,
            int neutralBg,
            int neutralStroke
    ) {
        chip.setChipBackgroundColor(ColorStateList.valueOf(selected ? brandRedLight : neutralBg));
        chip.setChipStrokeColor(ColorStateList.valueOf(selected ? brandRed : neutralStroke));
        chip.setChipStrokeWidth(PriceUtils.dpToPx(this, selected ? 1.2f : 1f));
        chip.setTextColor(selected ? brandRed : textPrimary);
    }

    private void appendTagToComment(TextInputEditText etComment, String tag) {
        String current = etComment.getText() != null ? etComment.getText().toString().trim() : "";
        if (current.toLowerCase(java.util.Locale.getDefault()).contains(tag.toLowerCase(java.util.Locale.getDefault()))) return;
        String updated = current.isEmpty() ? tag : (current + ", " + tag);
        if (updated.length() <= 500) {
            etComment.setText(updated);
            if (etComment.getText() != null) {
                etComment.setSelection(etComment.getText().length());
            }
        }
    }

    private void removeTagFromComment(TextInputEditText etComment, String tag) {
        String current = etComment.getText() != null ? etComment.getText().toString() : "";
        String cleaned = current
                .replace(", " + tag, "")
                .replace(tag + ", ", "")
                .replace(tag, "")
                .trim();
        if (cleaned.startsWith(",")) cleaned = cleaned.substring(1).trim();
        if (cleaned.endsWith(",")) cleaned = cleaned.substring(0, cleaned.length() - 1).trim();
        etComment.setText(cleaned);
        if (etComment.getText() != null) {
            etComment.setSelection(etComment.getText().length());
        }
    }

    private void submitReviewToSupabase(float rating, String comment, BottomSheetDialog dialog, MaterialButton btnSubmit) {
        ReviewModel newReview = new ReviewModel();
        newReview.setProductId(product.getProductId());
        newReview.setUserId(sessionManager.getUserId());
        newReview.setUserName(sessionManager.getUserName() != null ? sessionManager.getUserName() : "User");
        newReview.setRating((int) rating);
        newReview.setComment(comment);

        SupabaseClient.getApiService().addData(
                "reviews",
                SupabaseClient.SUPABASE_ANON_KEY,
                "Bearer " + (sessionManager.getToken() != null ? sessionManager.getToken() : SupabaseClient.SUPABASE_ANON_KEY),
                "return=representation",
                newReview
        ).enqueue(new Callback<List<Map<String, Object>>>() {
            @Override
            public void onResponse(@NonNull Call<List<Map<String, Object>>> call, @NonNull Response<List<Map<String, Object>>> response) {
                if (response.isSuccessful()) {
                    Toast.makeText(ProductDetailActivity.this, "Review submitted! Thank you", Toast.LENGTH_SHORT).show();
                    dialog.dismiss();
                    fetchReviews(); // Refresh the list
                } else {
                    btnSubmit.setEnabled(true);
                    btnSubmit.setText("Submit Review");
                    Toast.makeText(ProductDetailActivity.this, "Failed to submit review", Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<Map<String, Object>>> call, @NonNull Throwable t) {
                btnSubmit.setEnabled(true);
                btnSubmit.setText("Submit Review");
                Toast.makeText(ProductDetailActivity.this, "Network error", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void fetchWishlistProductIds() {
        String userId = sessionManager.getUserId();
        if (userId.isEmpty()) return;

        String authHeader = "Bearer " + sessionManager.getToken();
        SupabaseClient.getApiService().fetchWishlist(
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                "eq." + userId,
                "product_id"
        ).enqueue(new Callback<List<WishlistModel>>() {
            @Override
            public void onResponse(Call<List<WishlistModel>> call, Response<List<WishlistModel>> response) {
                if (response.isSuccessful() && response.body() != null) {
                    for (WishlistModel item : response.body()) {
                        if (item.getProductId() != null) {
                            wishlistProductIds.add(String.valueOf(item.getProductId()));
                        }
                    }
                    if (youMayLikeAdapter != null) youMayLikeAdapter.notifyDataSetChanged();
                    if (moreAdapter != null) moreAdapter.notifyDataSetChanged();
                }
            }
            @Override
            public void onFailure(Call<List<WishlistModel>> call, Throwable t) {}
        });
    }

    private void fetchFullProductDetails(String productId) {
        if (productId == null || productId.isEmpty() || productId.equalsIgnoreCase("null")) return;

        String authHeader = "Bearer " + SupabaseClient.SUPABASE_ANON_KEY;
        Map<String, String> filters = new HashMap<>();
        filters.put("product_id", "eq." + productId);

        SupabaseClient.getApiService().fetchProductsWithFilter(
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                "*",
                filters
        ).enqueue(new Callback<List<ProductModel>>() {
            @Override
            public void onResponse(@NonNull Call<List<ProductModel>> call, @NonNull Response<List<ProductModel>> response) {
                if (isFinishing() || isDestroyed()) return;

                if (response.isSuccessful() && response.body() != null && !response.body().isEmpty()) {
                    ProductModel fullProduct = response.body().get(0);
                    product = fullProduct;

                    setupUI();
                    checkWishlistStatus();
                    checkCartStatus();
                    fetchWishlistProductIds();
                    setupRecommendations();
                    setupReviews();
                    sessionManager.addToRecentlyViewed(product);
                    updateCartBadge();
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<ProductModel>> call, @NonNull Throwable t) {
                Log.e("ProductDetailActivity", "Failed to fetch full product details: " + t.getMessage());
            }
        });
    }

    private void fetchRecommendations() {
        String authHeader = "Bearer " + SupabaseClient.SUPABASE_ANON_KEY;
        String subCat = product.getSubCategory();

        if (subCat != null && !subCat.isEmpty()) {
            Map<String, String> filters = new HashMap<>();
            filters.put("product_sub_category", "eq." + subCat);
            
            SupabaseClient.getApiService().fetchProductsWithFilter(
                    SupabaseClient.SUPABASE_ANON_KEY,
                    authHeader,
                    "*",
                    filters
            ).enqueue(new Callback<List<ProductModel>>() {
                @Override
                public void onResponse(@NonNull Call<List<ProductModel>> call, @NonNull Response<List<ProductModel>> response) {
                    if (binding.shimmerProductDetail != null) {
                        binding.shimmerProductDetail.stopShimmer();
                        binding.shimmerProductDetail.setVisibility(View.GONE);
                    }
                    binding.scrollViewContent.setVisibility(View.VISIBLE);

                    if (response.isSuccessful() && response.body() != null) {
                        List<ProductModel> products = new ArrayList<>(response.body());
                        // Remove current product from recommendations
                        for (int i = 0; i < products.size(); i++) {
                            if (products.get(i).getProductId().equals(product.getProductId())) {
                                products.remove(i);
                                break;
                            }
                        }
                        
                        if (!products.isEmpty()) {
                            youMayLikeAdapter = new RecommendationAdapter(ProductDetailActivity.this, products, wishlistProductIds);
                            binding.rvYouMayAlsoLike.setAdapter(youMayLikeAdapter);
                            CarouselZoomHelper.refresh(binding.rvYouMayAlsoLike, true);
                        }
                    }
                    // Fetch other generic recommendations if needed, or just stop here.
                    // For now, let's also fetch general products for "More Products"
                    fetchMoreProducts();
                }

                @Override
                public void onFailure(@NonNull Call<List<ProductModel>> call, @NonNull Throwable t) {
                    if (binding.shimmerProductDetail != null) {
                        binding.shimmerProductDetail.stopShimmer();
                        binding.shimmerProductDetail.setVisibility(View.GONE);
                    }
                    binding.scrollViewContent.setVisibility(View.VISIBLE);
                    fetchMoreProducts();
                }
            });
        } else {
            if (binding.shimmerProductDetail != null) {
                binding.shimmerProductDetail.stopShimmer();
                binding.shimmerProductDetail.setVisibility(View.GONE);
            }
            binding.scrollViewContent.setVisibility(View.VISIBLE);
            fetchMoreProducts();
        }
    }

    private void fetchMoreProducts() {
        String authHeader = "Bearer " + SupabaseClient.SUPABASE_ANON_KEY;
        SupabaseClient.getApiService().fetchProducts(
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                "*"
        ).enqueue(new Callback<List<ProductModel>>() {
            @Override
            public void onResponse(@NonNull Call<List<ProductModel>> call, @NonNull Response<List<ProductModel>> response) {
                if (response.isSuccessful() && response.body() != null) {
                    List<ProductModel> products = response.body();
                    int size = products.size();
                    
                    if (size > 0) {
                        // If youMayLikeAdapter is still null (maybe subCat was empty or fetch failed)
                        if (youMayLikeAdapter == null) {
                            youMayLikeAdapter = new RecommendationAdapter(ProductDetailActivity.this, products.subList(0, Math.min(size, 8)), wishlistProductIds);
                            binding.rvYouMayAlsoLike.setAdapter(youMayLikeAdapter);
                            CarouselZoomHelper.refresh(binding.rvYouMayAlsoLike, true);
                        }

                        moreAdapter = new RecommendationAdapter(ProductDetailActivity.this, products, wishlistProductIds);
                        binding.rvMoreProducts.setAdapter(moreAdapter);
                        CarouselZoomHelper.refresh(binding.rvMoreProducts, true);
                    }
                }
            }
            @Override
            public void onFailure(@NonNull Call<List<ProductModel>> call, @NonNull Throwable t) {}
        });
    }


    private void updateCartBadge() {
        if (sessionManager == null) return;
        String userId = sessionManager.getUserId();
        if (userId.isEmpty()) {
            updateBadgeUI(0);
            return;
        }

        // Immediately reflect local CartManager count on UI
        updateBadgeUI(CartManager.getInstance().getTotalItemCount());

        String authHeader = "Bearer " + sessionManager.getToken();
        SupabaseClient.getApiService().fetchCart(
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                "eq." + userId,
                "*"
        ).enqueue(new Callback<List<Map<String, Object>>>() {
            @Override
            public void onResponse(@NonNull Call<List<Map<String, Object>>> call, @NonNull Response<List<Map<String, Object>>> response) {
                if (isFinishing() || isDestroyed()) return;

                if (response.isSuccessful() && response.body() != null) {
                    List<CartItem> fetchedItems = new ArrayList<>();
                    boolean foundCurrentInCart = false;

                    for (Map<String, Object> map : response.body()) {
                        try {
                            ProductModel p = new ProductModel();
                            p.setProductId(getStringFromMap(map, "product_id", "PRODUCT_ID"));
                            p.setProductName(getStringFromMap(map, "product_name"));

                            String sellingPrice = getStringFromMap(map, "product_price", "product_selling_price");
                            p.setSellingPrice(sellingPrice);
                            p.setProductImage(getStringFromMap(map, "product_image"));

                            String mrp = getStringFromMap(map, "product_mrp");
                            p.setMrp(mrp != null && !mrp.isEmpty() ? mrp : sellingPrice);
                            p.setSize(getStringFromMap(map, "product_size"));

                            int qty = 1;
                            Object qtyObj = map.get("quantity");
                            if (qtyObj instanceof Number) {
                                qty = ((Number) qtyObj).intValue();
                            } else if (qtyObj instanceof String) {
                                try {
                                    qty = Integer.parseInt((String) qtyObj);
                                } catch (NumberFormatException ignored) {}
                            }

                            fetchedItems.add(new CartItem(p, qty));

                            if (product != null && product.getProductId() != null && product.getProductId().equals(p.getProductId())) {
                                String itemSize = ProductModel.getCleanSize(p.getSize());
                                String targetSize = ProductModel.getCleanSize(selectedSize);
                                if (!targetSize.isEmpty()) {
                                    if (targetSize.equalsIgnoreCase(itemSize)) {
                                        foundCurrentInCart = true;
                                    }
                                } else {
                                    foundCurrentInCart = true;
                                }
                            }
                        } catch (Exception e) {
                            Log.e("ProductDetailActivity", "Error parsing cart item", e);
                        }
                    }

                    CartManager.getInstance().setCartItems(fetchedItems);
                    isAlreadyInCart = foundCurrentInCart;
                    updateCartUI();
                    updateBadgeUI(CartManager.getInstance().getTotalItemCount());
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<Map<String, Object>>> call, @NonNull Throwable t) {
                if (isFinishing() || isDestroyed()) return;
                Log.e("ProductDetailActivity", "Error fetching cart data: " + t.getMessage());
            }
        });
    }

    private void updateBadgeUI(int count) {
        if (binding == null || binding.tvCartBadge == null) return;
        if (count > 0) {
            if (count > 99) {
                binding.tvCartBadge.setText("99+");
            } else {
                binding.tvCartBadge.setText(String.valueOf(count));
            }
            binding.tvCartBadge.setVisibility(View.VISIBLE);
        } else {
            binding.tvCartBadge.setVisibility(View.GONE);
        }
    }

    private String getStringFromMap(Map<String, Object> map, String... keys) {
        for (String key : keys) {
            Object value = map.get(key);
            if (value != null) {
                String strValue = String.valueOf(value);
                if (!strValue.equalsIgnoreCase("null") && !strValue.isEmpty()) {
                    return strValue;
                }
            }
        }
        return "";
    }

    private void removeFromCartManager(String productId, String size) {
        List<CartItem> items = CartManager.getInstance().getCartItems();
        if (items == null) return;
        for (int i = 0; i < items.size(); i++) {
            CartItem item = items.get(i);
            if (item != null && item.getProduct() != null && productId.equals(item.getProduct().getProductId())) {
                String itemSize = ProductModel.getCleanSize(item.getProduct().getSize());
                String targetSize = ProductModel.getCleanSize(size);
                if (itemSize.equalsIgnoreCase(targetSize)) {
                    items.remove(i);
                    break;
                }
            }
        }
    }

    private void setupClickListeners() {
        binding.ivBack.setOnClickListener(v -> onBackPressed());

        binding.scrollViewContent.setOnScrollChangeListener((androidx.core.widget.NestedScrollView.OnScrollChangeListener) (v, scrollX, scrollY, oldScrollX, oldScrollY) -> {
            float progress = Math.max(0f, Math.min(1f, (scrollY - 220f) / 140f));
            int alpha = Math.round(progress * 255f);
            binding.header.setBackgroundColor(android.graphics.Color.argb(alpha, 255, 255, 255));
            binding.tvToolbarTitle.setAlpha(progress);
            binding.headerDivider.setAlpha(progress);
        });

        binding.btnZoomHint.setOnClickListener(v -> {
            animateTapPop(v, 1.08f);
            openFullScreenGallery(selectedGalleryIndex);
        });

        binding.btnPlus.setOnClickListener(v -> {
            animateTapPop(v, 1.18f);
            int maxStock = 999;
            String currentStockStr = product.getStock();
            List<ProductModel.SizeVariant> variants = product.getVariants();
            if (variants != null) {
                for (ProductModel.SizeVariant vItem : variants) {
                    if (vItem.sizeName != null && vItem.sizeName.equalsIgnoreCase(selectedSize)) {
                        currentStockStr = vItem.getEffectiveVariantStock(product.getStock());
                        break;
                    }
                }
            }
            try {
                if (currentStockStr != null) {
                    maxStock = Integer.parseInt(currentStockStr.replaceAll("[^0-9]", ""));
                }
            } catch (Exception ignored) {}

            if (quantity < maxStock) {
                quantity++;
                binding.tvQuantity.setText(String.valueOf(quantity));
                animateTapPop(binding.tvQuantity, 1.16f);
                updateSubtotalAndBuyNowText();
            } else {
                Toast.makeText(this, "Maximum available stock reached", Toast.LENGTH_SHORT).show();
            }
        });

        binding.btnMinus.setOnClickListener(v -> {
            if (quantity > 1) {
                animateTapPop(v, 1.18f);
                quantity--;
                binding.tvQuantity.setText(String.valueOf(quantity));
                animateTapPop(binding.tvQuantity, 1.16f);
                updateSubtotalAndBuyNowText();
            }
        });

        binding.btnAddToCart.setOnClickListener(v -> {
            animateTapPop(v, 0.96f);
            if (isAlreadyInCart) {
                startActivity(new Intent(this, CartActivity.class));
            } else {
                if (binding.layoutSizeSelection.getVisibility() == View.VISIBLE && selectedSize.isEmpty()) {
                    Toast.makeText(this, "Please select a size", Toast.LENGTH_SHORT).show();
                    return;
                }
                addToCart();
            }
        });

        binding.btnHeroWishlist.setOnClickListener(v -> {
            animateTapPop(v, 1.22f);
            toggleWishlist();
        });

        binding.btnShare.setOnClickListener(v -> shareProduct());

        binding.layoutTopRating.setOnClickListener(v -> {
            if (binding.scrollViewContent != null && binding.sectionReviews != null) {
                binding.scrollViewContent.smoothScrollTo(0, binding.sectionReviews.getTop());
            }
        });

        binding.ivSearch.setOnClickListener(v -> {
            Intent intent = new Intent(this, SearchActivity.class);
            startActivity(intent);
        });

        View.OnClickListener openCartListener = v -> {
            Intent intent = new Intent(this, CartActivity.class);
            startActivity(intent);
        };
        binding.ivCart.setOnClickListener(openCartListener);
        if (binding.cartContainer != null) {
            binding.cartContainer.setOnClickListener(openCartListener);
        }

        binding.btnWriteReview.setOnClickListener(v -> showAddReviewDialog(0));
        binding.ivQuickStar1.setOnClickListener(v -> showAddReviewDialog(1));
        binding.ivQuickStar2.setOnClickListener(v -> showAddReviewDialog(2));
        binding.ivQuickStar3.setOnClickListener(v -> showAddReviewDialog(3));
        binding.ivQuickStar4.setOnClickListener(v -> showAddReviewDialog(4));
        binding.ivQuickStar5.setOnClickListener(v -> showAddReviewDialog(5));

        binding.btnBuyNow.setOnClickListener(v -> {
            animateTapPop(v, 0.96f);
            if (sessionManager.getUserId().isEmpty()) {
                Toast.makeText(this, "Please login to continue buying", Toast.LENGTH_SHORT).show();
                startActivity(new Intent(this, AuthActivity.class));
                return;
            }
            if (binding.layoutSizeSelection.getVisibility() == View.VISIBLE && selectedSize.isEmpty()) {
                Toast.makeText(this, "Please select a size", Toast.LENGTH_SHORT).show();
                return;
            }
            launchExpressBuyNowCheckout();
        });
    }

    private void animateTapPop(View view, float targetScale) {
        if (view == null) return;
        view.animate().cancel();
        view.animate()
                .scaleX(targetScale)
                .scaleY(targetScale)
                .setDuration(90)
                .withEndAction(() -> view.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(150)
                        .setInterpolator(new android.view.animation.OvershootInterpolator(1.8f))
                        .start())
                .start();
    }

    private void shareProduct() {
        if (product == null) return;
        String name = product.getProductName() != null ? product.getProductName() : "UPmart Product";
        int priceInt = PriceUtils.parsePriceInt(selectedPrice);
        String shareBody = "Check out " + name + " at ₹" + priceInt + " on UPmart!";
        Intent shareIntent = new Intent(Intent.ACTION_SEND);
        shareIntent.setType("text/plain");
        shareIntent.putExtra(Intent.EXTRA_SUBJECT, name);
        shareIntent.putExtra(Intent.EXTRA_TEXT, shareBody);
        startActivity(Intent.createChooser(shareIntent, "Share product via"));
    }

    private void launchExpressBuyNowCheckout() {
        if (product == null || product.getProductId() == null) {
            Toast.makeText(this, "Something went wrong. Please contact the developer.", Toast.LENGTH_SHORT).show();
            return;
        }
        Intent intent = new Intent(ProductDetailActivity.this, CheckoutActivity.class);
        intent.putExtra("buy_now_mode", true);
        intent.putExtra("buy_now_product", product);
        intent.putExtra("buy_now_quantity", quantity);
        intent.putExtra("buy_now_size", selectedSize);
        intent.putExtra("buy_now_price", selectedPrice);
        intent.putExtra("buy_now_mrp", selectedMrp);
        startActivity(intent);
    }

    private void addToCart() {
        if (product == null || product.getProductId() == null) {
            Toast.makeText(this, "Something went wrong. Please contact the developer.", Toast.LENGTH_SHORT).show();
            return;
        }

        if (isAlreadyInCart) {
            startActivity(new Intent(this, CartActivity.class));
            return;
        }

        binding.btnAddToCart.setEnabled(false);
        binding.btnAddToCart.setText("Adding...");

        CartHelper.addToCart(this, product, quantity, selectedSize, selectedPrice, selectedMrp, new CartHelper.CartCallback() {
            @Override
            public void onSuccess() {
                if (product != null && product.getProductId() != null) {
                    DataCache.getInstance().addCartProductId(product.getProductId());
                }
                binding.btnAddToCart.setEnabled(true);
                Toast.makeText(ProductDetailActivity.this, "Added to Cart", Toast.LENGTH_SHORT).show();
                isAlreadyInCart = true;
                updateCartUI();
                updateCartBadge();
            }

            @Override
            public void onFailure(String error) {
                binding.btnAddToCart.setEnabled(true);
                updateCartUI();
                Toast.makeText(ProductDetailActivity.this, "Something went wrong. Please contact the developer.", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void checkCartStatus() {
        updateCartBadge();
    }

    private void checkCartStatusForSelectedSize() {
        if (product == null || product.getProductId() == null) return;
        List<CartItem> items = CartManager.getInstance().getCartItems();
        boolean found = false;
        if (items != null) {
            String targetSize = ProductModel.getCleanSize(selectedSize);
            for (CartItem item : items) {
                if (item != null && item.getProduct() != null && product.getProductId().equals(item.getProduct().getProductId())) {
                    String itemSize = ProductModel.getCleanSize(item.getProduct().getSize());
                    if (targetSize.isEmpty()) {
                        found = true;
                        break;
                    } else if (itemSize.equalsIgnoreCase(targetSize)) {
                        found = true;
                        break;
                    }
                }
            }
        }
        isAlreadyInCart = found;
        updateCartUI();
    }

    private void updateCartUI() {
        if (isAlreadyInCart) {
            binding.btnAddToCart.setText("Go to Cart");
            binding.btnAddToCart.setIconResource(R.drawable.ic_check);
            binding.btnAddToCart.setIconTintResource(R.color.white);
            binding.btnAddToCart.setTextColor(getResources().getColor(R.color.white));
            binding.btnAddToCart.setBackgroundTintList(ColorStateList.valueOf(getResources().getColor(R.color.savings_green)));
        } else {
            binding.btnAddToCart.setText("Add to Cart");
            binding.btnAddToCart.setIconResource(R.drawable.ic_cart);
            binding.btnAddToCart.setIconTintResource(R.color.white);
            binding.btnAddToCart.setTextColor(getResources().getColor(R.color.white));
            binding.btnAddToCart.setBackgroundTintList(ColorStateList.valueOf(android.graphics.Color.parseColor("#111827")));
        }
    }

    private void removeFromCart() {
        String userId = sessionManager.getUserId();
        if (userId.isEmpty()) return;

        String authHeader = "Bearer " + sessionManager.getToken();
        Map<String, String> filters = new HashMap<>();
        filters.put("user_id", "eq." + userId);
        filters.put("product_id", "eq." + product.getProductId());
        if (selectedSize != null && !selectedSize.trim().isEmpty()) {
            filters.put("product_size", "eq." + selectedSize.trim());
        }

        binding.btnAddToCart.setEnabled(false);
        binding.btnAddToCart.setText("Removing...");

        SupabaseClient.getApiService().deleteDataByFilters(
                "cart",
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                filters
        ).enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(@NonNull Call<ResponseBody> call, @NonNull Response<ResponseBody> response) {
                binding.btnAddToCart.setEnabled(true);
                if (response.isSuccessful()) {
                    if (product != null && product.getProductId() != null) {
                        DataCache.getInstance().removeCartProductId(product.getProductId());
                    }
                    isAlreadyInCart = false;
                    removeFromCartManager(product.getProductId(), selectedSize);
                    updateCartUI();
                    updateCartBadge();
                    Toast.makeText(ProductDetailActivity.this, "Removed from Cart", Toast.LENGTH_SHORT).show();
                } else {
                    updateCartUI();
                    Toast.makeText(ProductDetailActivity.this, "Something went wrong. Please contact the developer.", Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onFailure(@NonNull Call<ResponseBody> call, @NonNull Throwable t) {
                binding.btnAddToCart.setEnabled(true);
                updateCartUI();
                Toast.makeText(ProductDetailActivity.this, "Something went wrong. Please contact the developer.", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void checkWishlistStatus() {
        String userId = sessionManager.getUserId();
        if (userId.isEmpty()) return;

        String authHeader = "Bearer " + sessionManager.getToken();
        SupabaseClient.getApiService().fetchWishlist(
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                "eq." + userId,
                "product_id"
        ).enqueue(new Callback<List<WishlistModel>>() {
            @Override
            public void onResponse(Call<List<WishlistModel>> call, Response<List<WishlistModel>> response) {
                if (response.isSuccessful() && response.body() != null) {
                    for (WishlistModel item : response.body()) {
                        if (String.valueOf(item.getProductId()).equals(product.getProductId())) {
                            isWishlisted = true;
                            updateWishlistUI();
                            break;
                        }
                    }
                }
            }

            @Override
            public void onFailure(Call<List<WishlistModel>> call, Throwable t) {
                Log.e("SupabaseError", "Wishlist Status Check Failed", t);
            }
        });
    }

    private void toggleWishlist() {
        if (isWishlisted) {
            removeFromWishlist();
        } else {
            addToWishlist();
        }
    }

    private void addToWishlist() {
        String userId = sessionManager.getUserId();
        if (userId.isEmpty()) return;

        Map<String, Object> data = new HashMap<>();
        data.put("user_id", userId);
        data.put("product_id", product.getProductId());
        data.put("product_name", product.getProductName());
        
        String rawPrice = product.getEffectiveSellingPrice();
        double priceValue = PriceUtils.parsePrice(rawPrice);
        data.put("product_price", String.valueOf(priceValue));
        
        data.put("product_image", product.getProductImage());

        String authHeader = "Bearer " + sessionManager.getToken();
        SupabaseClient.getApiService().addData(
                "wishlist",
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                "return=representation",
                data
        ).enqueue(new Callback<List<Map<String, Object>>>() {
            @Override
            public void onResponse(@NonNull Call<List<Map<String, Object>>> call, @NonNull Response<List<Map<String, Object>>> response) {
                if (response.isSuccessful()) {
                    if (product != null && product.getProductId() != null) {
                        DataCache.getInstance().addWishlistProductId(product.getProductId());
                    }
                    isWishlisted = true;
                    updateWishlistUI();
                    Toast.makeText(ProductDetailActivity.this, "Added to Wishlist", Toast.LENGTH_SHORT).show();
                }
            }
            @Override
            public void onFailure(@NonNull Call<List<Map<String, Object>>> call, @NonNull Throwable t) {}
        });
    }

    private void removeFromWishlist() {
        String userId = sessionManager.getUserId();
        if (userId.isEmpty()) return;

        String authHeader = "Bearer " + sessionManager.getToken();
        Map<String, String> filters = new HashMap<>();
        filters.put("user_id", "eq." + userId);
        filters.put("product_id", "eq." + product.getProductId());

        SupabaseClient.getApiService().deleteDataByFilters(
                "wishlist",
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                filters
            ).enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(@NonNull Call<ResponseBody> call, @NonNull Response<ResponseBody> response) {
                if (response.isSuccessful()) {
                    if (product != null && product.getProductId() != null) {
                        DataCache.getInstance().removeWishlistProductId(product.getProductId());
                    }
                    isWishlisted = false;
                    updateWishlistUI();
                    Toast.makeText(ProductDetailActivity.this, "Removed from Wishlist", Toast.LENGTH_SHORT).show();
                }
            }
            @Override
            public void onFailure(@NonNull Call<ResponseBody> call, @NonNull Throwable t) {}
        });
    }

    private void updateWishlistUI() {
        if (binding == null) return;
        if (isWishlisted) {
            binding.ivHeroWishlist.setImageResource(R.drawable.ic_heart_filled);
            binding.ivHeroWishlist.setColorFilter(getResources().getColor(R.color.brand_red));
        } else {
            binding.ivHeroWishlist.setImageResource(R.drawable.ic_heart_outline);
            binding.ivHeroWishlist.setColorFilter(getResources().getColor(R.color.text_subtitle));
        }
    }
}

