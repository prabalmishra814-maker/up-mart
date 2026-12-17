package com.amstudio.upmart;

import android.graphics.Typeface;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.amstudio.upmart.api.SessionManager;
import com.amstudio.upmart.api.SupabaseClient;
import com.amstudio.upmart.models.CategoryModel;
import com.amstudio.upmart.models.ProductModel;
import com.amstudio.upmart.models.WishlistModel;
import com.amstudio.upmart.utils.DataCache;
import com.amstudio.upmart.utils.PriceUtils;
import com.amstudio.upmart.utils.ProductSearchHelper;
import com.amstudio.upmart.utils.StatusBarUtils;
import com.facebook.shimmer.ShimmerFrameLayout;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class ProductListActivity extends AppCompatActivity {

    private RecyclerView rvProducts;
    private View emptyProductsLayout;
    private TextView tvProductCountBadge;
    private HorizontalScrollView scrollCategoryChips;
    private LinearLayout layoutCategoryChips;
    private ProductAdapter adapter;
    private final List<ProductModel> allProducts = new ArrayList<>();
    private final List<ProductModel> productList = new ArrayList<>();
    private SessionManager sessionManager;
    private final Set<String> cartProductIds = new HashSet<>();
    private final Set<String> wishlistProductIds = new HashSet<>();

    private String categoryName;
    private String subCategoryName;
    private String selectedCategory = "ALL";
    private boolean offersOnly = false;
    private boolean foodOnly = false;
    private final List<String> categoryOptions = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_product_list);
        StatusBarUtils.applyWhiteStatusBar(this);

        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());
        tvProductCountBadge = findViewById(R.id.tv_product_count_badge);

        String title = getIntent().getStringExtra("title");
        categoryName = getIntent().getStringExtra("category");
        subCategoryName = getIntent().getStringExtra("subcategory");
        offersOnly = getIntent().getBooleanExtra("offers_only", false);
        foodOnly = getIntent().getBooleanExtra("food_only", false);

        if (categoryName != null && !categoryName.trim().isEmpty()) {
            selectedCategory = categoryName.trim();
        }

        if (title != null && getSupportActionBar() != null) {
            getSupportActionBar().setTitle(title);
        }

        rvProducts = findViewById(R.id.rv_products);
        rvProducts.setLayoutManager(new GridLayoutManager(this, 2));
        emptyProductsLayout = findViewById(R.id.layout_empty_products);
        scrollCategoryChips = findViewById(R.id.scroll_category_chips);
        layoutCategoryChips = findViewById(R.id.layout_category_chips);

        sessionManager = new SessionManager(this);

        // Load cached cart and wishlist product IDs
        cartProductIds.clear();
        cartProductIds.addAll(DataCache.getInstance().getCartProductIds());
        wishlistProductIds.clear();
        wishlistProductIds.addAll(DataCache.getInstance().getWishlistProductIds());

        adapter = new ProductAdapter(this, productList, false, cartProductIds, wishlistProductIds, sessionManager, null);
        rvProducts.setAdapter(adapter);

        boolean hasSubCategory = subCategoryName != null && !subCategoryName.trim().isEmpty();
        if (!hasSubCategory) {
            loadCategoriesForFilter();
        }

        if (!hasSubCategory && DataCache.getInstance().hasProducts()) {
            ShimmerFrameLayout shimmer = findViewById(R.id.shimmer_product_list);
            if (shimmer != null) {
                shimmer.stopShimmer();
                shimmer.setVisibility(View.GONE);
            }
            allProducts.clear();
            allProducts.addAll(DataCache.getInstance().getProducts());
            if (!hasSubCategory) {
                rebuildCategoryOptionsAndChips();
            }
            applyCategoryAndOfferFilter();
        } else {
            fetchProducts();
        }

        fetchCartProductIds();
        fetchWishlistProductIds();
    }

    private void loadCategoriesForFilter() {
        if (DataCache.getInstance().hasCategories()) {
            rebuildCategoryOptionsAndChips();
            return;
        }
        String authHeader = "Bearer " + SupabaseClient.SUPABASE_ANON_KEY;
        SupabaseClient.getApiService().fetchCategories(
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                "*"
        ).enqueue(new Callback<List<CategoryModel>>() {
            @Override
            public void onResponse(@NonNull Call<List<CategoryModel>> call, @NonNull Response<List<CategoryModel>> response) {
                if (isFinishing() || isDestroyed()) return;
                if (response.isSuccessful() && response.body() != null) {
                    DataCache.getInstance().setCategories(response.body());
                    rebuildCategoryOptionsAndChips();
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<CategoryModel>> call, @NonNull Throwable t) {
                // Fallback to categories extracted from loaded products
            }
        });
    }

    private boolean isFoodCategoryAllowed(String catName) {
        if (!foodOnly) return true;
        if (catName == null || catName.trim().isEmpty()) return false;
        String trimmed = catName.trim();
        if (ProductSearchHelper.isNonFoodText(trimmed)) return false;
        if (ProductSearchHelper.isFoodCategory(trimmed)) return true;
        for (ProductModel p : allProducts) {
            if (p.getCategory() != null && p.getCategory().trim().equalsIgnoreCase(trimmed)
                    && ProductSearchHelper.isFoodProduct(p)) {
                return true;
            }
        }
        return false;
    }

    private void rebuildCategoryOptionsAndChips() {
        if (layoutCategoryChips == null || scrollCategoryChips == null) return;

        Map<String, String> uniqueCategories = new LinkedHashMap<>();
        if (DataCache.getInstance().hasCategories()) {
            for (CategoryModel cat : DataCache.getInstance().getCategories()) {
                if (cat.getCategoryName() != null && !cat.getCategoryName().trim().isEmpty()) {
                    String trimmed = cat.getCategoryName().trim();
                    if (isFoodCategoryAllowed(trimmed)) {
                        uniqueCategories.putIfAbsent(trimmed.toLowerCase(), trimmed);
                    }
                }
            }
        }
        for (ProductModel p : allProducts) {
            if (p.getCategory() != null && !p.getCategory().trim().isEmpty()) {
                String trimmed = p.getCategory().trim();
                if (isFoodCategoryAllowed(trimmed)) {
                    uniqueCategories.putIfAbsent(trimmed.toLowerCase(), trimmed);
                }
            }
        }
        if (!"ALL".equalsIgnoreCase(selectedCategory) && !selectedCategory.isEmpty()
                && (!foodOnly || isFoodCategoryAllowed(selectedCategory))) {
            uniqueCategories.putIfAbsent(selectedCategory.toLowerCase(), selectedCategory);
        }

        List<String> sortedCats = new ArrayList<>(uniqueCategories.values());
        if (foodOnly) {
            sortedCats.sort((a, b) -> Integer.compare(
                    ProductSearchHelper.getFoodPriority(b),
                    ProductSearchHelper.getFoodPriority(a)
            ));
        }

        categoryOptions.clear();
        categoryOptions.add("ALL");
        categoryOptions.addAll(sortedCats);

        if (categoryOptions.size() <= 1) {
            scrollCategoryChips.setVisibility(View.GONE);
            return;
        }

        scrollCategoryChips.setVisibility(View.VISIBLE);
        renderCategoryChips();
    }

    private void renderCategoryChips() {
        if (layoutCategoryChips == null) return;
        layoutCategoryChips.removeAllViews();

        int heightPx = dpToPx(33);
        int marginEndPx = dpToPx(8);
        int padHPx = dpToPx(14);
        int selectedColor = ContextCompat.getColor(this, R.color.brand_red);
        int defaultColor = 0xFF374151;

        for (int i = 0; i < categoryOptions.size(); i++) {
            final String option = categoryOptions.get(i);
            boolean isSelected = ("ALL".equals(option) && "ALL".equalsIgnoreCase(selectedCategory))
                    || option.equalsIgnoreCase(selectedCategory);

            TextView chip = new TextView(this);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, heightPx);
            if (i < categoryOptions.size() - 1) {
                params.setMarginEnd(marginEndPx);
            }
            chip.setLayoutParams(params);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(padHPx, 0, padHPx, 0);
            chip.setText("ALL".equals(option) ? "All" : option);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            chip.setBackgroundResource(isSelected ? R.drawable.bg_filter_chip_selected : R.drawable.bg_filter_chip);
            chip.setTextColor(isSelected ? selectedColor : defaultColor);
            chip.setTypeface(null, isSelected ? Typeface.BOLD : Typeface.NORMAL);
            chip.setClickable(true);
            chip.setFocusable(true);
            chip.setOnClickListener(v -> {
                if (!selectedCategory.equalsIgnoreCase(option)) {
                    selectedCategory = option;
                    if (adapter != null) {
                        adapter.resetEntryAnimation();
                    }
                    renderCategoryChips();
                    applyCategoryAndOfferFilter();
                }
            });
            layoutCategoryChips.addView(chip);
        }
    }

    private int dpToPx(int dp) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, dp, getResources().getDisplayMetrics()));
    }

    private void fetchProducts() {
        String authHeader = "Bearer " + SupabaseClient.SUPABASE_ANON_KEY;
        ShimmerFrameLayout shimmer = findViewById(R.id.shimmer_product_list);

        Call<List<ProductModel>> call;
        if (subCategoryName != null && !subCategoryName.trim().isEmpty()) {
            Map<String, String> filters = new HashMap<>();
            filters.put("product_sub_category", "eq." + subCategoryName.trim());
            call = SupabaseClient.getApiService().fetchProductsWithFilter(
                    SupabaseClient.SUPABASE_ANON_KEY,
                    authHeader,
                    "*",
                    filters
            );
        } else {
            call = SupabaseClient.getApiService().fetchProducts(
                    SupabaseClient.SUPABASE_ANON_KEY,
                    authHeader,
                    "*"
            );
        }

        call.enqueue(new Callback<List<ProductModel>>() {
            @Override
            public void onResponse(@NonNull Call<List<ProductModel>> call, @NonNull Response<List<ProductModel>> response) {
                if (isFinishing() || isDestroyed()) return;
                if (shimmer != null) {
                    shimmer.stopShimmer();
                    shimmer.setVisibility(View.GONE);
                }

                if (response.isSuccessful() && response.body() != null) {
                    allProducts.clear();
                    allProducts.addAll(response.body());
                    if (subCategoryName == null || subCategoryName.trim().isEmpty()) {
                        DataCache.getInstance().setProducts(response.body());
                        rebuildCategoryOptionsAndChips();
                    }
                    applyCategoryAndOfferFilter();
                } else {
                    rvProducts.setVisibility(View.VISIBLE);
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<ProductModel>> call, @NonNull Throwable t) {
                if (isFinishing() || isDestroyed()) return;
                if (shimmer != null) {
                    shimmer.stopShimmer();
                    shimmer.setVisibility(View.GONE);
                }
                Toast.makeText(ProductListActivity.this, "Something went wrong. Please contact the developer.", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void applyCategoryAndOfferFilter() {
        List<ProductModel> byCategory = new ArrayList<>();
        if ("ALL".equalsIgnoreCase(selectedCategory)) {
            for (ProductModel p : allProducts) {
                if (!foodOnly || ProductSearchHelper.isFoodProduct(p)) {
                    byCategory.add(p);
                }
            }
        } else {
            for (ProductModel p : allProducts) {
                if (p.getCategory() != null && p.getCategory().trim().equalsIgnoreCase(selectedCategory)) {
                    if (!foodOnly || ProductSearchHelper.isFoodProduct(p)) {
                        byCategory.add(p);
                    }
                }
            }
        }

        if (foodOnly) {
            byCategory.sort((a, b) -> {
                int pa = Math.max(
                        ProductSearchHelper.getFoodPriority(a.getCategory()),
                        Math.max(ProductSearchHelper.getFoodPriority(a.getSubCategory()),
                                ProductSearchHelper.getFoodPriority(a.getProductName()))
                );
                int pb = Math.max(
                        ProductSearchHelper.getFoodPriority(b.getCategory()),
                        Math.max(ProductSearchHelper.getFoodPriority(b.getSubCategory()),
                                ProductSearchHelper.getFoodPriority(b.getProductName()))
                );
                return Integer.compare(pb, pa);
            });
        }

        List<ProductModel> finalItems = filterAndSortIfOffers(byCategory, offersOnly);
        adapter.updateProducts(finalItems);

        if (tvProductCountBadge != null) {
            int count = finalItems.size();
            tvProductCountBadge.setText(count == 1 ? "1 item" : count + " items");
            tvProductCountBadge.setVisibility(View.VISIBLE);
            tvProductCountBadge.animate().cancel();
            tvProductCountBadge.setScaleX(0.9f);
            tvProductCountBadge.setScaleY(0.9f);
            tvProductCountBadge.animate().scaleX(1f).scaleY(1f).setDuration(220).start();
        }

        boolean empty = finalItems.isEmpty();
        if (!empty && rvProducts.getVisibility() != View.VISIBLE) {
            rvProducts.setAlpha(0f);
            rvProducts.setTranslationY(24f);
            rvProducts.setVisibility(View.VISIBLE);
            rvProducts.animate().alpha(1f).translationY(0f).setDuration(260).start();
        } else {
            rvProducts.setVisibility(empty ? View.GONE : View.VISIBLE);
        }
        if (emptyProductsLayout != null) {
            emptyProductsLayout.setVisibility(empty ? View.VISIBLE : View.GONE);
        }
    }

    private List<ProductModel> filterAndSortIfOffers(List<ProductModel> source, boolean offersOnly) {
        if (!offersOnly || source == null) return source != null ? source : new ArrayList<>();
        List<ProductModel> discounted = new ArrayList<>();
        for (ProductModel p : source) {
            double s = PriceUtils.parsePrice(p.getEffectiveSellingPrice());
            double m = PriceUtils.parsePrice(p.getEffectiveMrp());
            if (m > s && m > 0) {
                discounted.add(p);
            }
        }
        if (discounted.isEmpty()) return source;
        discounted.sort((a, b) -> {
            double sa = PriceUtils.parsePrice(a.getEffectiveSellingPrice());
            double ma = PriceUtils.parsePrice(a.getEffectiveMrp());
            double sb = PriceUtils.parsePrice(b.getEffectiveSellingPrice());
            double mb = PriceUtils.parsePrice(b.getEffectiveMrp());
            double da = ma > 0 ? (ma - sa) / ma : 0;
            double db = mb > 0 ? (mb - sb) / mb : 0;
            return Double.compare(db, da);
        });
        return discounted;
    }

    private void fetchCartProductIds() {
        String userId = sessionManager.getUserId();
        if (userId.isEmpty()) return;

        String authHeader = "Bearer " + sessionManager.getToken();
        SupabaseClient.getApiService().fetchCart(
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                "eq." + userId,
                "*"
        ).enqueue(new Callback<List<Map<String, Object>>>() {
            @Override
            public void onResponse(@NonNull Call<List<Map<String, Object>>> call, @NonNull Response<List<Map<String, Object>>> response) {
                if (response.isSuccessful() && response.body() != null) {
                    cartProductIds.clear();
                    for (Map<String, Object> item : response.body()) {
                        Object pid = item.get("PRODUCT_ID") != null ? item.get("PRODUCT_ID") : item.get("product_id");
                        if (pid != null) cartProductIds.add(String.valueOf(pid));
                    }
                    DataCache.getInstance().setCartProductIds(cartProductIds);
                    adapter.updateCartAndWishlistSets(cartProductIds, wishlistProductIds);
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<Map<String, Object>>> call, @NonNull Throwable t) {}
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
            public void onResponse(@NonNull Call<List<WishlistModel>> call, @NonNull Response<List<WishlistModel>> response) {
                if (response.isSuccessful() && response.body() != null) {
                    wishlistProductIds.clear();
                    for (WishlistModel item : response.body()) {
                        if (item.getProductId() != null) wishlistProductIds.add(String.valueOf(item.getProductId()));
                    }
                    DataCache.getInstance().setWishlistProductIds(wishlistProductIds);
                    adapter.updateCartAndWishlistSets(cartProductIds, wishlistProductIds);
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<WishlistModel>> call, @NonNull Throwable t) {}
        });
    }
}
