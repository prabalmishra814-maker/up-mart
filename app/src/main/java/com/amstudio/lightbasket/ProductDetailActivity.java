package com.amstudio.lightbasket;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Paint;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.RatingBar;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.amstudio.lightbasket.models.CartItem;
import com.amstudio.lightbasket.models.WishlistModel;
import com.amstudio.lightbasket.utils.CartHelper;
import com.amstudio.lightbasket.utils.CartManager;
import com.amstudio.lightbasket.utils.DataCache;
import com.amstudio.lightbasket.utils.PriceUtils;
import com.amstudio.lightbasket.utils.UserUtils;
import com.denzcoskun.imageslider.constants.ScaleTypes;
import com.denzcoskun.imageslider.interfaces.ItemClickListener;
import com.denzcoskun.imageslider.models.SlideModel;
import com.amstudio.lightbasket.api.SupabaseClient;
import com.amstudio.lightbasket.api.SessionManager;
import com.amstudio.lightbasket.databinding.ActivityProductDetailBinding;
import com.amstudio.lightbasket.models.ProductModel;
import com.amstudio.lightbasket.models.ReviewModel;
import com.amstudio.lightbasket.utils.StatusBarUtils;
import com.facebook.shimmer.ShimmerFrameLayout;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.textfield.TextInputEditText;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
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
    private List<ReviewModel> reviewList = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        StatusBarUtils.applyWhiteStatusBar(this);
        binding = ActivityProductDetailBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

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
        binding.tvProductTitle.setText(product.getProductName() != null ? product.getProductName() : "Unknown Product");
        binding.tvProductDescription.setText(product.getDescription() != null ? product.getDescription() : (product.getShortDescription() != null ? product.getShortDescription() : "No description available"));
        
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
                binding.tvStockStatus.setTextColor(getResources().getColor(android.R.color.holo_red_dark));
                binding.btnAddToCart.setEnabled(false);
                binding.btnBuyNow.setEnabled(false);
            } else {
                binding.btnAddToCart.setEnabled(true);
                binding.btnBuyNow.setEnabled(true);
                if (stockCount <= 10) {
                    binding.tvStockStatus.setText("Only " + stockCount + " left in stock!");
                    binding.tvStockStatus.setTextColor(getResources().getColor(android.R.color.holo_red_dark));
                } else {
                    binding.tvStockStatus.setText("In Stock");
                    binding.tvStockStatus.setTextColor(getResources().getColor(R.color.success_green));
                }
            }
        } catch (Exception e) {
            binding.tvStockStatus.setText(stockStr != null ? stockStr : "In Stock");
            binding.btnAddToCart.setEnabled(true);
            binding.btnBuyNow.setEnabled(true);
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
                if (discount > 0) {
                    binding.tvMrp.setText("₹" + (int) Math.round(mPrice));
                    binding.tvMrp.setPaintFlags(binding.tvMrp.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
                    binding.tvMrp.setVisibility(View.VISIBLE);
                    binding.tvDiscountPercent.setText(discount + "% off");
                    binding.tvDiscountPercent.setVisibility(View.VISIBLE);
                } else {
                    binding.tvMrp.setVisibility(View.GONE);
                    binding.tvDiscountPercent.setVisibility(View.GONE);
                }
            } else {
                binding.tvMrp.setVisibility(View.GONE);
                binding.tvDiscountPercent.setVisibility(View.GONE);
            }
        } catch (Exception e) {
            binding.tvPrice.setText("₹" + priceStr);
            binding.tvMrp.setVisibility(View.GONE);
            binding.tvDiscountPercent.setVisibility(View.GONE);
        }
    }

    private void setupSizeSelection() {
        if (product.getSize() == null || product.getSize().trim().isEmpty() 
                || product.getSize().equalsIgnoreCase("NULL") 
                || product.getSize().equalsIgnoreCase("0")) {
            binding.layoutSizeSelection.setVisibility(View.GONE);
            selectedSize = "";
            return;
        }

        List<ProductModel.SizeVariant> variants = product.getVariants();

        if (variants == null || variants.isEmpty()) {
            binding.layoutSizeSelection.setVisibility(View.GONE);
            selectedSize = "";
            return;
        }

        binding.layoutSizeSelection.setVisibility(View.VISIBLE);
        binding.cgSizes.removeAllViews();

        for (ProductModel.SizeVariant variant : variants) {
            if (variant.sizeName != null && !variant.sizeName.trim().isEmpty()) {
                addSizeChip(variant.sizeName, variant);
            }
        }

        if (binding.cgSizes.getChildCount() == 0) {
            binding.layoutSizeSelection.setVisibility(View.GONE);
            selectedSize = "";
            return;
        }

        // Auto-select first size
        ((Chip) binding.cgSizes.getChildAt(0)).setChecked(true);
    }

    private void addSizeChip(String sizeName, ProductModel.SizeVariant variant) {
        if (sizeName == null || sizeName.trim().isEmpty()) return;

        Chip chip = new Chip(this);
        chip.setText(sizeName);
        chip.setCheckable(true);
        chip.setClickable(true);
        
        chip.setChipBackgroundColorResource(android.R.color.white);
        chip.setChipStrokeColor(ColorStateList.valueOf(getResources().getColor(R.color.divider_color)));
        chip.setChipStrokeWidth(PriceUtils.dpToPx(this, 1));
        chip.setTextColor(getResources().getColor(R.color.text_primary));

        chip.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked) {
                selectedSize = sizeName;
                
                // Update price and stock if it's a variant
                if (variant != null) {
                    selectedPrice = variant.getEffectiveVariantSellingPrice(product.getEffectiveSellingPrice());
                    selectedMrp = variant.getEffectiveVariantMrp(product.getEffectiveMrp(), selectedPrice);
                    String variantStock = variant.getEffectiveVariantStock(product.getStock());
                    updatePriceDisplay(selectedPrice, selectedMrp);
                    updateStockDisplay(variantStock);
                    checkCartStatusForSelectedSize();
                } else {
                    selectedPrice = product.getEffectiveSellingPrice();
                    selectedMrp = product.getEffectiveMrp();
                    updatePriceDisplay(selectedPrice, selectedMrp);
                    updateStockDisplay(product.getStock());
                    checkCartStatusForSelectedSize();
                }

                chip.setChipBackgroundColorResource(R.color.icon_blue_bg);
                chip.setChipStrokeColor(ColorStateList.valueOf(getResources().getColor(R.color.primary_blue)));
                chip.setChipStrokeWidth(PriceUtils.dpToPx(this, 2));
                chip.setTextColor(getResources().getColor(R.color.primary_blue));
            } else {
                chip.setChipBackgroundColorResource(android.R.color.white);
                chip.setChipStrokeColor(ColorStateList.valueOf(getResources().getColor(R.color.divider_color)));
                chip.setChipStrokeWidth(PriceUtils.dpToPx(this, 1));
                chip.setTextColor(getResources().getColor(R.color.text_primary));
            }
        });

        binding.cgSizes.addView(chip);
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
            if (binding.tvProductDescription.getLineCount() > 3) {
                binding.tvReadMore.setVisibility(View.VISIBLE);
            } else {
                binding.tvReadMore.setVisibility(View.GONE);
            }
        });

        View.OnClickListener toggleDescription = v -> {
            if (isDescriptionExpanded) {
                binding.tvProductDescription.setMaxLines(3);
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
        List<SlideModel> slideModels = new ArrayList<>();
        
        addImageToSlider(product.getProductImage(), slideModels);
        addImageToSlider(product.getProductImage2(), slideModels);
        addImageToSlider(product.getProductImage3(), slideModels);
        addImageToSlider(product.getProductImage4(), slideModels);
        addImageToSlider(product.getProductImage5(), slideModels);

        if (slideModels.isEmpty()) {
            slideModels.add(new SlideModel(R.drawable.ic_headphones, ScaleTypes.FIT));
        }

        binding.imageSlider.setImageList(slideModels, ScaleTypes.FIT);

        binding.imageSlider.setItemClickListener(new ItemClickListener() {
            @Override
            public void onItemSelected(int position) {
                ArrayList<String> images = new ArrayList<>();
                addImageToList(product.getProductImage(), images);
                addImageToList(product.getProductImage2(), images);
                addImageToList(product.getProductImage3(), images);
                addImageToList(product.getProductImage4(), images);
                addImageToList(product.getProductImage5(), images);

                if (images.isEmpty()) return;

                Intent intent = new Intent(ProductDetailActivity.this, FullScreenImageActivity.class);
                intent.putStringArrayListExtra("images", images);
                intent.putExtra("position", position);
                startActivity(intent);
            }
            
            @Override
            public void doubleClick(int position) {}
        });
    }

    private void addImageToSlider(String imageSource, List<SlideModel> slideModels) {
        if (imageSource == null || imageSource.isEmpty()) return;

        if (imageSource.startsWith("http")) {
            slideModels.add(new SlideModel(imageSource, ScaleTypes.FIT));
        } else {
            // Try to resolve as drawable resource name
            int resId = getResources().getIdentifier(imageSource, "drawable", getPackageName());
            if (resId != 0) {
                slideModels.add(new SlideModel(resId, ScaleTypes.FIT));
            } else if (imageSource.contains("/") || imageSource.contains(".")) {
                // It might be a URL without http or some other path, try as URL anyway
                slideModels.add(new SlideModel(imageSource, ScaleTypes.FIT));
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

        fetchRecommendations();
    }

    private void setupReviews() {
        binding.rvReviews.setLayoutManager(new LinearLayoutManager(this));
        reviewAdapter = new ReviewAdapter(reviewList);
        binding.rvReviews.setAdapter(reviewAdapter);
        fetchReviews();
    }

    private void fetchReviews() {
        String productIdFilter = "eq." + product.getProductId();
        SupabaseClient.getApiService().fetchReviews(
                SupabaseClient.SUPABASE_ANON_KEY,
                "Bearer " + SupabaseClient.SUPABASE_ANON_KEY,
                productIdFilter,
                "*"
        ).enqueue(new Callback<List<ReviewModel>>() {
            @Override
            public void onResponse(Call<List<ReviewModel>> call, Response<List<ReviewModel>> response) {
                if (response.isSuccessful() && response.body() != null) {
                    reviewList.clear();
                    reviewList.addAll(response.body());
                    reviewAdapter.notifyDataSetChanged();
                    calculateAverageRating(reviewList);
                }
            }

            @Override
            public void onFailure(Call<List<ReviewModel>> call, Throwable t) {
                Log.e("ReviewFetch", "Error: " + t.getMessage());
            }
        });
    }

    private void calculateAverageRating(List<ReviewModel> reviews) {
        if (reviews == null || reviews.isEmpty()) {
            binding.tvAvgRatingTop.setText("0.0");
            binding.tvReviewsCountTop.setText("0 reviews");
            binding.tvAvgRatingLarge.setText("0.0");
            binding.avgRatingBar.setRating(0);
            binding.tvTotalReviewsCount.setText("Based on 0 reviews");
            return;
        }

        float totalRating = 0;
        for (ReviewModel review : reviews) {
            totalRating += review.getRating();
        }
        float average = totalRating / reviews.size();

        String avgStr = String.format("%.1f", average);
        binding.tvAvgRatingTop.setText(avgStr);
        binding.tvReviewsCountTop.setText(reviews.size() + " reviews");
        binding.tvAvgRatingLarge.setText(avgStr);
        binding.avgRatingBar.setRating(average);
        binding.tvTotalReviewsCount.setText("Based on " + reviews.size() + " reviews");
    }

    private void showAddReviewDialog() {
        if (sessionManager.getUserId().isEmpty()) {
            Toast.makeText(this, "Please login to write a review", Toast.LENGTH_SHORT).show();
            startActivity(new Intent(this, AuthActivity.class));
            return;
        }

        BottomSheetDialog dialog = new BottomSheetDialog(this);
        View dialogView = getLayoutInflater().inflate(R.layout.dialog_add_review, null);
        dialog.setContentView(dialogView);

        RatingBar ratingBar = dialogView.findViewById(R.id.dialog_rating_bar);
        TextInputEditText etComment = dialogView.findViewById(R.id.et_comment);
        MaterialButton btnSubmit = dialogView.findViewById(R.id.btn_submit_review);

        btnSubmit.setOnClickListener(v -> {
            float rating = ratingBar.getRating();
            if (rating == 0) {
                Toast.makeText(this, "Please select at least 1 star", Toast.LENGTH_SHORT).show();
                return;
            }

            String comment = etComment.getText().toString().trim();
            submitReviewToSupabase(rating, comment, dialog);
        });

        dialog.show();
    }

    private void submitReviewToSupabase(float rating, String comment, BottomSheetDialog dialog) {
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
            public void onResponse(Call<List<Map<String, Object>>> call, Response<List<Map<String, Object>>> response) {
                if (response.isSuccessful()) {
                    Toast.makeText(ProductDetailActivity.this, "Review submitted successfully!", Toast.LENGTH_SHORT).show();
                    dialog.dismiss();
                    fetchReviews(); // Refresh the list
                } else {
                    Toast.makeText(ProductDetailActivity.this, "Failed to submit review", Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onFailure(Call<List<Map<String, Object>>> call, Throwable t) {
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
                        }
                        
                        moreAdapter = new RecommendationAdapter(ProductDetailActivity.this, products, wishlistProductIds);
                        binding.rvMoreProducts.setAdapter(moreAdapter);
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

        binding.btnPlus.setOnClickListener(v -> {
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
            } else {
                Toast.makeText(this, "Maximum available stock reached", Toast.LENGTH_SHORT).show();
            }
        });

        binding.btnMinus.setOnClickListener(v -> {
            if (quantity > 1) {
                quantity--;
                binding.tvQuantity.setText(String.valueOf(quantity));
            }
        });

        binding.btnAddToCart.setOnClickListener(v -> {
            if (isAlreadyInCart) {
                removeFromCart();
            } else {
                if (binding.layoutSizeSelection.getVisibility() == View.VISIBLE && selectedSize.isEmpty()) {
                    Toast.makeText(this, "Please select a size", Toast.LENGTH_SHORT).show();
                    return;
                }
                addToCart();
            }
        });

        binding.btnWishlist.setOnClickListener(v -> toggleWishlist());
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

        binding.btnWriteReview.setOnClickListener(v -> showAddReviewDialog());

        binding.btnBuyNow.setOnClickListener(v -> {
            if (binding.layoutSizeSelection.getVisibility() == View.VISIBLE && selectedSize.isEmpty()) {
                Toast.makeText(this, "Please select a size", Toast.LENGTH_SHORT).show();
                return;
            }
            UserUtils.checkUserAddress(this, hasAddress -> {
                if (hasAddress) {
                    addToCartAndGoToCart();
                } else {
                    Toast.makeText(this, "Please add your delivery address first", Toast.LENGTH_LONG).show();
                    Intent intent = new Intent(this, AddAddressActivity.class);
                    startActivity(intent);
                }
            });
        });
    }

    private void addToCartAndGoToCart() {
        if (product == null || product.getProductId() == null) {
            Toast.makeText(this, "Something went wrong. Please contact the developer.", Toast.LENGTH_SHORT).show();
            return;
        }

        if (isAlreadyInCart) {
            Intent intent = new Intent(ProductDetailActivity.this, CartActivity.class);
            startActivity(intent);
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
            return;
        }

        binding.btnBuyNow.setEnabled(false);
        binding.btnBuyNow.setText("Processing...");

        CartHelper.addToCart(this, product, quantity, selectedSize, selectedPrice, selectedMrp, new CartHelper.CartCallback() {
            @Override
            public void onSuccess() {
                binding.btnBuyNow.setEnabled(true);
                binding.btnBuyNow.setText("Buy Now");
                isAlreadyInCart = true;
                updateCartUI();
                updateCartBadge();
                Intent intent = new Intent(ProductDetailActivity.this, CartActivity.class);
                startActivity(intent);
                overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
            }

            @Override
            public void onFailure(String error) {
                binding.btnBuyNow.setEnabled(true);
                binding.btnBuyNow.setText("Buy Now");
                Toast.makeText(ProductDetailActivity.this, "Something went wrong. Please contact the developer.", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void addToCart() {
        if (product == null || product.getProductId() == null) {
            Toast.makeText(this, "Something went wrong. Please contact the developer.", Toast.LENGTH_SHORT).show();
            return;
        }

        if (isAlreadyInCart) {
            removeFromCart();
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
            binding.btnAddToCart.setText("Remove from Cart");
            binding.btnAddToCart.setBackgroundTintList(ColorStateList.valueOf(getResources().getColor(R.color.color_logout)));
        } else {
            binding.btnAddToCart.setText("🛒 Add to Cart");
            binding.btnAddToCart.setBackgroundTintList(ColorStateList.valueOf(getResources().getColor(R.color.primary_blue)));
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
        if (isWishlisted) {
            binding.btnWishlist.setIconResource(R.drawable.ic_heart_filled);
            binding.btnWishlist.setIconTintResource(R.color.color_logout);
            binding.btnWishlist.setText("Wishlisted");
            binding.btnWishlist.setTextColor(getResources().getColor(R.color.color_logout));
            binding.btnWishlist.setStrokeColor(ColorStateList.valueOf(getResources().getColor(R.color.color_logout)));
        } else {
            binding.btnWishlist.setIconResource(R.drawable.ic_heart_outline);
            binding.btnWishlist.setIconTintResource(R.color.primary_blue);
            binding.btnWishlist.setText("Wishlist");
            binding.btnWishlist.setTextColor(getResources().getColor(R.color.primary_blue));
            binding.btnWishlist.setStrokeColor(ColorStateList.valueOf(getResources().getColor(R.color.primary_blue)));
        }
    }
}

