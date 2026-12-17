package com.amstudio.upmart;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognizerIntent;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.widget.NestedScrollView;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import com.amstudio.upmart.models.CategoryModel;
import com.amstudio.upmart.models.NotificationModel;
import com.amstudio.upmart.utils.CarouselZoomHelper;
import com.amstudio.upmart.models.ProductModel;
import com.amstudio.upmart.api.SupabaseClient;
import com.amstudio.upmart.api.SessionManager;
import com.amstudio.upmart.models.WishlistModel;
import com.amstudio.upmart.utils.DataCache;
import com.amstudio.upmart.utils.LocationAddressHelper;
import com.amstudio.upmart.utils.PriceUtils;
import com.amstudio.upmart.utils.ProductSearchHelper;
import com.bumptech.glide.Glide;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.chip.ChipGroup;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

import com.facebook.shimmer.ShimmerFrameLayout;

public class HomeFragment extends Fragment {

    private SessionManager sessionManager;
    private Set<String> cartProductIds = new HashSet<>();
    private Set<String> wishlistProductIds = new HashSet<>();
    private ProductAdapter allProductsAdapter;
    private ProductAdapter popularProductsAdapter;
    private ProductAdapter dealsProductsAdapter;
    private ProductAdapter featuredBrandsAdapter;
    private ProductAdapter homeSearchAdapter;
    private SwipeRefreshLayout swipeRefresh;
    private EditText etHomeSearch;
    private ImageView ivHomeSearchClear;
    private View homeSearchResultsContainer;
    private View homeSearchEmpty;
    private View hsvHomeSearchTags;
    private LinearLayout llHomeSearchTags;
    private TextView tvHomeSearchHeader;
    private TextView tvHomeSearchEmptyTitle;
    private RecyclerView rvHomeSearchResults;
    private OnBackPressedCallback homeSearchBackCallback;
    private boolean isHomeSearchFetching = false;

    private List<ProductModel> allLoadedProducts = new ArrayList<>();
    private List<ProductModel> filteredProducts = new ArrayList<>();
    private List<ProductModel> displayedProducts = new ArrayList<>();
    private String activeFilter = "ALL";
    private String selectedSort = "DEFAULT";
    private String selectedCategory = "ALL";
    private double selectedMaxPrice = 0;
    private boolean filterOffersOnly = false;
    private boolean filterTopRatedOnly = false;
    private Call<List<ProductModel>> activeFilterCall;
    private int currentProductLimit = 10;
    private boolean isLoadingMore = false;
    private boolean homeLocationAttempted = false;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final ActivityResultLauncher<Intent> voiceSearchLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                    ArrayList<String> matches = result.getData().getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                    if (matches != null && !matches.isEmpty() && etHomeSearch != null) {
                        String spoken = matches.get(0);
                        etHomeSearch.setText(spoken);
                        etHomeSearch.setSelection(spoken.length());
                        etHomeSearch.requestFocus();
                    }
                }
            });

    private final ActivityResultLauncher<String[]> locationPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                Boolean fine = result.get(Manifest.permission.ACCESS_FINE_LOCATION);
                Boolean coarse = result.get(Manifest.permission.ACCESS_COARSE_LOCATION);
                if (Boolean.TRUE.equals(fine) || Boolean.TRUE.equals(coarse)) {
                    View root = getView();
                    if (root != null) {
                        TextView tvAddress = root.findViewById(R.id.tv_delivery_address);
                        if (tvAddress != null) {
                            detectHomeCurrentLocation(tvAddress);
                        }
                    }
                }
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_home, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        sessionManager = new SessionManager(requireContext());
        
        swipeRefresh = view.findViewById(R.id.swipe_refresh);
        swipeRefresh.setOnRefreshListener(this::refreshData);
        swipeRefresh.setColorSchemeResources(R.color.brand_red);

        // Load cached cart and wishlist IDs
        cartProductIds.clear();
        cartProductIds.addAll(DataCache.getInstance().getCartProductIds());
        wishlistProductIds.clear();
        wishlistProductIds.addAll(DataCache.getInstance().getWishlistProductIds());

        setupClickListeners(view);
        setupFilterChips(view);
        populateProfessionalHome(view);

        // Setup scroll pagination
        setupScrollPagination(view);

        // Load cached data first if available
        loadCachedData(view);

        // Background fetch or initial fetch
        fetchCartProductIds();
        fetchWishlistProductIds();
        fetchUserAddress(view);
        fetchUnreadNotificationCount();
    }

    private void setupScrollPagination(View view) {
        NestedScrollView nestedScrollView = view.findViewById(R.id.nested_scroll_view);
        ProgressBar pbLoadMore = view.findViewById(R.id.progress_load_more);

        if (nestedScrollView != null) {
            nestedScrollView.setOnScrollChangeListener((NestedScrollView.OnScrollChangeListener) (v, scrollX, scrollY, oldScrollX, oldScrollY) -> {
                if (v.getChildAt(0) != null) {
                    int diff = (v.getChildAt(0).getMeasuredHeight() - (v.getMeasuredHeight() + scrollY));
                    if (diff <= 400 && scrollY > oldScrollY) {
                        if (!isLoadingMore && filteredProducts != null && currentProductLimit < filteredProducts.size()) {
                            loadMoreProducts(pbLoadMore);
                        }
                    }
                }
            });
        }
    }

    private void loadMoreProducts(ProgressBar pbLoadMore) {
        if (isLoadingMore || filteredProducts == null || filteredProducts.isEmpty()) return;
        if (currentProductLimit >= filteredProducts.size()) return;

        isLoadingMore = true;
        if (pbLoadMore != null) pbLoadMore.setVisibility(View.VISIBLE);

        handler.postDelayed(() -> {
            if (!isAdded()) return;
            currentProductLimit = Math.min(currentProductLimit + 10, filteredProducts.size());
            displayedProducts.clear();
            displayedProducts.addAll(filteredProducts.subList(0, currentProductLimit));

            if (allProductsAdapter != null) {
                allProductsAdapter.updateProducts(displayedProducts);
            }

            if (pbLoadMore != null) pbLoadMore.setVisibility(View.GONE);
            isLoadingMore = false;
        }, 400);
    }

    private void updateProductListUI(List<ProductModel> products, View view) {
        allLoadedProducts = products != null ? new ArrayList<>(products) : new ArrayList<>();

        // Populate Popular Products horizontal carousel
        List<ProductModel> popularList = new ArrayList<>();
        for (ProductModel p : allLoadedProducts) {
            if (popularList.size() >= 8) break;
            popularList.add(p);
        }
        RecyclerView rvPopular = view.findViewById(R.id.rv_popular_products);
        if (rvPopular != null && getContext() != null) {
            if (!popularList.isEmpty()) {
                rvPopular.setVisibility(View.VISIBLE);
                if (popularProductsAdapter == null) {
                    popularProductsAdapter = new ProductAdapter(getContext(), popularList, true, ProductAdapter.LAYOUT_MINI_TILE,
                            cartProductIds, wishlistProductIds, sessionManager, () -> updateHomeCartBadge(cartProductIds.size()));
                    rvPopular.setAdapter(popularProductsAdapter);
                } else {
                    popularProductsAdapter.updateProducts(popularList);
                }
                CarouselZoomHelper.refresh(rvPopular, false);
            } else {
                rvPopular.setVisibility(View.GONE);
            }
        }

        // Populate Best Offers & Needs horizontal strip
        List<ProductModel> dealsList = new ArrayList<>();
        for (ProductModel p : allLoadedProducts) {
            double sPrice = PriceUtils.parsePrice(p.getEffectiveSellingPrice());
            double mPrice = PriceUtils.parsePrice(p.getEffectiveMrp());
            if (mPrice > sPrice && mPrice > 0) {
                dealsList.add(p);
            }
            if (dealsList.size() >= 8) break;
        }
        if (dealsList.isEmpty()) {
            dealsList.addAll(popularList);
        }
        RecyclerView rvDeals = view.findViewById(R.id.rv_deals_products);
        if (rvDeals != null && getContext() != null) {
            if (!dealsList.isEmpty()) {
                rvDeals.setVisibility(View.VISIBLE);
                if (dealsProductsAdapter == null) {
                    dealsProductsAdapter = new ProductAdapter(getContext(), dealsList, true, ProductAdapter.LAYOUT_MINI_TILE,
                            cartProductIds, wishlistProductIds, sessionManager, () -> updateHomeCartBadge(cartProductIds.size()));
                    rvDeals.setAdapter(dealsProductsAdapter);
                } else {
                    dealsProductsAdapter.updateProducts(dealsList);
                }
                CarouselZoomHelper.refresh(rvDeals, false);
            } else {
                rvDeals.setVisibility(View.GONE);
            }
        }

        // Populate Featured Brands / Popular & Top Rated horizontal strip
        List<ProductModel> featuredList = new ArrayList<>(allLoadedProducts);
        featuredList.sort((p1, p2) -> Double.compare(parseRating(p2.getRating()), parseRating(p1.getRating())));
        if (featuredList.size() > 8) {
            featuredList = new ArrayList<>(featuredList.subList(0, 8));
        }
        RecyclerView rvFeatured = view.findViewById(R.id.rv_featured_brands);
        View featuredHeader = view.findViewById(R.id.layout_featured_header);
        if (rvFeatured != null && getContext() != null) {
            if (!featuredList.isEmpty()) {
                if (featuredHeader != null) featuredHeader.setVisibility(View.VISIBLE);
                rvFeatured.setVisibility(View.VISIBLE);
                if (featuredBrandsAdapter == null) {
                    featuredBrandsAdapter = new ProductAdapter(getContext(), featuredList, true, ProductAdapter.LAYOUT_FEATURED_ROW,
                            cartProductIds, wishlistProductIds, sessionManager, () -> updateHomeCartBadge(cartProductIds.size()));
                    rvFeatured.setAdapter(featuredBrandsAdapter);
                    CarouselZoomHelper.refresh(rvFeatured, true);
                } else {
                    featuredBrandsAdapter.updateProducts(featuredList);
                    CarouselZoomHelper.refresh(rvFeatured, false);
                }
            } else {
                if (featuredHeader != null) featuredHeader.setVisibility(View.GONE);
                rvFeatured.setVisibility(View.GONE);
            }
        }

        applyProductFilter(view);

        if (etHomeSearch != null) {
            String activeQuery = etHomeSearch.getText() != null ? etHomeSearch.getText().toString().trim() : "";
            if (!activeQuery.isEmpty()) {
                performInlineHomeSearch(activeQuery);
            }
        }
    }

    private void applyProductFilter(View view) {
        applyProductFilterFromList(allLoadedProducts, view);
    }

    private void applyProductFilterFromList(List<ProductModel> sourceProducts, View view) {
        filteredProducts.clear();
        List<ProductModel> baseList = sourceProducts != null ? sourceProducts : new ArrayList<>();

        for (ProductModel product : baseList) {
            if (!"ALL".equals(selectedCategory)) {
                String pCat = product.getCategory();
                if (pCat == null || !pCat.equalsIgnoreCase(selectedCategory)) {
                    continue;
                }
            }

            if (filterOffersOnly || "OFFERS".equals(activeFilter)) {
                double sPrice = PriceUtils.parsePrice(product.getEffectiveSellingPrice());
                double mPrice = PriceUtils.parsePrice(product.getEffectiveMrp());
                if (!(mPrice > sPrice && mPrice > 0)) {
                    continue;
                }
            }

            if (filterTopRatedOnly || "RATING".equals(activeFilter)) {
                double rating = parseRating(product.getRating());
                if (rating < 4.0) {
                    continue;
                }
            }

            double maxLimit = selectedMaxPrice > 0 ? selectedMaxPrice : ("UNDER_500".equals(activeFilter) ? 500 : 0);
            if (maxLimit > 0) {
                double sPrice = PriceUtils.parsePrice(product.getEffectiveSellingPrice());
                if (!(sPrice > 0 && sPrice <= maxLimit)) {
                    continue;
                }
            }

            filteredProducts.add(product);
        }

        String effectiveSort = !"DEFAULT".equals(selectedSort)
                ? selectedSort
                : ("PRICE_LOW".equals(activeFilter) ? "PRICE_LOW" : "DEFAULT");

        if ("PRICE_LOW".equals(effectiveSort)) {
            filteredProducts.sort((p1, p2) -> Double.compare(
                    PriceUtils.parsePrice(p1.getEffectiveSellingPrice()),
                    PriceUtils.parsePrice(p2.getEffectiveSellingPrice())));
        } else if ("PRICE_HIGH".equals(effectiveSort)) {
            filteredProducts.sort((p1, p2) -> Double.compare(
                    PriceUtils.parsePrice(p2.getEffectiveSellingPrice()),
                    PriceUtils.parsePrice(p1.getEffectiveSellingPrice())));
        } else if ("RATING_HIGH".equals(effectiveSort)) {
            filteredProducts.sort((p1, p2) -> Double.compare(
                    parseRating(p2.getRating()),
                    parseRating(p1.getRating())));
        }

        currentProductLimit = 10;
        displayedProducts.clear();
        if (!filteredProducts.isEmpty()) {
            displayedProducts.addAll(filteredProducts.subList(0, Math.min(currentProductLimit, filteredProducts.size())));
        }

        RecyclerView rvBest = view.findViewById(R.id.rv_best_selling);
        View layoutFilterEmpty = view.findViewById(R.id.layout_filter_empty);
        if (rvBest != null && getContext() != null) {
            if (displayedProducts.isEmpty() && !baseList.isEmpty()) {
                rvBest.setVisibility(View.GONE);
                if (layoutFilterEmpty != null) layoutFilterEmpty.setVisibility(View.VISIBLE);
            } else {
                if (layoutFilterEmpty != null) layoutFilterEmpty.setVisibility(View.GONE);
                rvBest.setVisibility(View.VISIBLE);
                if (allProductsAdapter == null) {
                    allProductsAdapter = new ProductAdapter(getContext(), displayedProducts, false,
                            cartProductIds, wishlistProductIds, sessionManager, () -> updateHomeCartBadge(cartProductIds.size()));
                    rvBest.setAdapter(allProductsAdapter);
                } else {
                    allProductsAdapter.resetEntryAnimation();
                    allProductsAdapter.updateProducts(displayedProducts);
                }
            }
        }
    }

    private double parseRating(String ratingStr) {
        if (ratingStr == null || ratingStr.trim().isEmpty()) return 0;
        try {
            return Double.parseDouble(ratingStr.trim());
        } catch (Exception ignored) {
            return 0;
        }
    }

    private void fetchFilteredProductsFromBackend(View view) {
        if (activeFilterCall != null) {
            activeFilterCall.cancel();
        }

        Map<String, String> filters = new HashMap<>();
        if (!"ALL".equals(selectedCategory)) {
            filters.put("product_category", "eq." + selectedCategory);
        }

        String effectiveSort = !"DEFAULT".equals(selectedSort)
                ? selectedSort
                : ("PRICE_LOW".equals(activeFilter) ? "PRICE_LOW" : "DEFAULT");

        if ("PRICE_LOW".equals(effectiveSort)) {
            filters.put("order", "product_selling_price.asc");
        } else if ("PRICE_HIGH".equals(effectiveSort)) {
            filters.put("order", "product_selling_price.desc");
        } else if ("RATING_HIGH".equals(effectiveSort)) {
            filters.put("order", "product_rating.desc");
        }

        ShimmerFrameLayout shimmer = view.findViewById(R.id.shimmer_best_selling);
        RecyclerView rvBest = view.findViewById(R.id.rv_best_selling);
        View layoutFilterEmpty = view.findViewById(R.id.layout_filter_empty);

        if (shimmer != null) {
            shimmer.setVisibility(View.VISIBLE);
            shimmer.startShimmer();
        }
        if (rvBest != null) rvBest.setVisibility(View.GONE);
        if (layoutFilterEmpty != null) layoutFilterEmpty.setVisibility(View.GONE);

        String authHeader = "Bearer " + SupabaseClient.SUPABASE_ANON_KEY;
        activeFilterCall = SupabaseClient.getApiService().fetchProductsWithFilter(
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                "*",
                filters
        );

        activeFilterCall.enqueue(new Callback<List<ProductModel>>() {
            @Override
            public void onResponse(@NonNull Call<List<ProductModel>> call, @NonNull Response<List<ProductModel>> response) {
                if (call.isCanceled() || !isAdded()) return;
                if (shimmer != null) {
                    shimmer.stopShimmer();
                    shimmer.setVisibility(View.GONE);
                }

                if (response.isSuccessful() && response.body() != null) {
                    List<ProductModel> backendProducts = response.body();
                    if ("ALL".equals(selectedCategory) && "DEFAULT".equals(effectiveSort) && !backendProducts.isEmpty()) {
                        allLoadedProducts = new ArrayList<>(backendProducts);
                        DataCache.getInstance().setProducts(backendProducts);
                    }
                    applyProductFilterFromList(backendProducts, view);
                } else {
                    applyProductFilterFromList(allLoadedProducts, view);
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<ProductModel>> call, @NonNull Throwable t) {
                if (call.isCanceled() || !isAdded()) return;
                if (shimmer != null) {
                    shimmer.stopShimmer();
                    shimmer.setVisibility(View.GONE);
                }
                applyProductFilterFromList(allLoadedProducts, view);
            }
        });
    }

    private void setupFilterChips(View view) {
        TextView chipAll = view.findViewById(R.id.chip_all);
        TextView chipOffers = view.findViewById(R.id.chip_offers);
        TextView chipRating = view.findViewById(R.id.chip_rating);
        TextView chipUnder500 = view.findViewById(R.id.chip_under_500);
        TextView chipPriceLow = view.findViewById(R.id.chip_price_low);
        ImageView ivFilterButton = view.findViewById(R.id.iv_filter_reset);
        View btnClearEmpty = view.findViewById(R.id.btn_clear_filter_empty);

        TextView[] chips = {chipAll, chipOffers, chipRating, chipUnder500, chipPriceLow};

        View.OnClickListener chipClickListener = v -> {
            resetAdvancedFilterFlags();
            if (v == chipAll) {
                activeFilter = "ALL";
            } else if (v == chipOffers) {
                activeFilter = "OFFERS";
                filterOffersOnly = true;
            } else if (v == chipRating) {
                activeFilter = "RATING";
                filterTopRatedOnly = true;
            } else if (v == chipUnder500) {
                activeFilter = "UNDER_500";
                selectedMaxPrice = 500;
            } else if (v == chipPriceLow) {
                activeFilter = "PRICE_LOW";
                selectedSort = "PRICE_LOW";
            }

            updateChipStyles(chips, activeFilter);
            updateFilterIconState(ivFilterButton);
            fetchFilteredProductsFromBackend(view);
        };

        for (TextView chip : chips) {
            if (chip != null) chip.setOnClickListener(chipClickListener);
        }
        if (ivFilterButton != null) {
            ivFilterButton.setOnClickListener(v -> showFilterBottomSheet(view, chips, ivFilterButton));
        }
        if (btnClearEmpty != null) {
            btnClearEmpty.setOnClickListener(v -> {
                resetAdvancedFilterFlags();
                activeFilter = "ALL";
                updateChipStyles(chips, activeFilter);
                updateFilterIconState(ivFilterButton);
                fetchFilteredProductsFromBackend(view);
            });
        }
    }

    private void resetAdvancedFilterFlags() {
        selectedSort = "DEFAULT";
        selectedCategory = "ALL";
        selectedMaxPrice = 0;
        filterOffersOnly = false;
        filterTopRatedOnly = false;
    }

    private boolean hasAdvancedFiltersActive() {
        return !"ALL".equals(selectedCategory)
                || !"DEFAULT".equals(selectedSort)
                || selectedMaxPrice > 0
                || filterOffersOnly
                || filterTopRatedOnly;
    }

    private void updateFilterIconState(ImageView ivFilterButton) {
        if (ivFilterButton == null || getContext() == null) return;
        boolean active = hasAdvancedFiltersActive();
        ivFilterButton.setBackgroundResource(active ? R.drawable.bg_filter_chip_selected : R.drawable.bg_filter_chip);
        int tintColor = active ? ContextCompat.getColor(getContext(), R.color.brand_red) : 0xFF374151;
        ivFilterButton.setColorFilter(tintColor);
    }

    private void showFilterBottomSheet(View rootView, TextView[] homeChips, ImageView ivFilterButton) {
        if (getContext() == null) return;

        BottomSheetDialog dialog = new BottomSheetDialog(getContext());
        View sheetView = LayoutInflater.from(getContext()).inflate(R.layout.dialog_home_filter, null);
        dialog.setContentView(sheetView);

        View btnClose = sheetView.findViewById(R.id.btn_close_filter);
        if (btnClose != null) btnClose.setOnClickListener(v -> dialog.dismiss());

        final String[] tempSort = {selectedSort};
        final String[] tempCategory = {selectedCategory};
        final double[] tempMaxPrice = {selectedMaxPrice};
        final boolean[] tempOffers = {filterOffersOnly};
        final boolean[] tempTopRated = {filterTopRatedOnly};

        // Sort pills
        TextView sortDefault = sheetView.findViewById(R.id.sort_default);
        TextView sortPriceLow = sheetView.findViewById(R.id.sort_price_low);
        TextView sortPriceHigh = sheetView.findViewById(R.id.sort_price_high);
        TextView sortRatingHigh = sheetView.findViewById(R.id.sort_rating_high);
        TextView[] sortPills = {sortDefault, sortPriceLow, sortPriceHigh, sortRatingHigh};
        String[] sortKeys = {"DEFAULT", "PRICE_LOW", "PRICE_HIGH", "RATING_HIGH"};

        Runnable refreshSortUI = () -> {
            for (int i = 0; i < sortPills.length; i++) {
                styleFilterPill(sortPills[i], sortKeys[i].equals(tempSort[0]));
            }
        };
        for (int i = 0; i < sortPills.length; i++) {
            final String key = sortKeys[i];
            if (sortPills[i] != null) {
                sortPills[i].setOnClickListener(v -> {
                    tempSort[0] = key;
                    refreshSortUI.run();
                });
            }
        }
        refreshSortUI.run();

        // Category pills dynamically populated from DataCache / Supabase
        ChipGroup groupCategory = sheetView.findViewById(R.id.group_category);
        TextView tvCategoryLabel = sheetView.findViewById(R.id.tv_category_filter_label);
        List<String> categoryNames = new ArrayList<>();
        categoryNames.add("ALL");
        if (DataCache.getInstance().hasCategories()) {
            for (CategoryModel c : DataCache.getInstance().getCategories()) {
                if (c.getCategoryName() != null && !c.getCategoryName().trim().isEmpty()) {
                    categoryNames.add(c.getCategoryName().trim());
                }
            }
        }
        List<TextView> categoryPills = new ArrayList<>();
        if (groupCategory != null) {
            if (categoryNames.size() <= 1 && tvCategoryLabel != null) {
                tvCategoryLabel.setVisibility(View.GONE);
                groupCategory.setVisibility(View.GONE);
            } else {
                for (String catName : categoryNames) {
                    TextView pill = createFilterPillView("ALL".equals(catName) ? "All Categories" : catName);
                    categoryPills.add(pill);
                    groupCategory.addView(pill);
                    pill.setOnClickListener(v -> {
                        tempCategory[0] = catName;
                        for (int j = 0; j < categoryPills.size(); j++) {
                            styleFilterPill(categoryPills.get(j), categoryNames.get(j).equals(tempCategory[0]));
                        }
                    });
                }
                for (int j = 0; j < categoryPills.size(); j++) {
                    styleFilterPill(categoryPills.get(j), categoryNames.get(j).equals(tempCategory[0]));
                }
            }
        }

        // Price pills
        TextView priceAny = sheetView.findViewById(R.id.price_any);
        TextView price200 = sheetView.findViewById(R.id.price_200);
        TextView price500 = sheetView.findViewById(R.id.price_500);
        TextView price1000 = sheetView.findViewById(R.id.price_1000);
        TextView[] pricePills = {priceAny, price200, price500, price1000};
        double[] priceValues = {0, 200, 500, 1000};

        Runnable refreshPriceUI = () -> {
            for (int i = 0; i < pricePills.length; i++) {
                styleFilterPill(pricePills[i], Double.compare(priceValues[i], tempMaxPrice[0]) == 0);
            }
        };
        for (int i = 0; i < pricePills.length; i++) {
            final double val = priceValues[i];
            if (pricePills[i] != null) {
                pricePills[i].setOnClickListener(v -> {
                    tempMaxPrice[0] = val;
                    refreshPriceUI.run();
                });
            }
        }
        refreshPriceUI.run();

        // Highlight toggles
        TextView toggleOffers = sheetView.findViewById(R.id.filter_offers_only);
        TextView toggleTopRated = sheetView.findViewById(R.id.filter_top_rated);
        styleFilterPill(toggleOffers, tempOffers[0]);
        styleFilterPill(toggleTopRated, tempTopRated[0]);

        if (toggleOffers != null) {
            toggleOffers.setOnClickListener(v -> {
                tempOffers[0] = !tempOffers[0];
                styleFilterPill(toggleOffers, tempOffers[0]);
            });
        }
        if (toggleTopRated != null) {
            toggleTopRated.setOnClickListener(v -> {
                tempTopRated[0] = !tempTopRated[0];
                styleFilterPill(toggleTopRated, tempTopRated[0]);
            });
        }

        // Reset & Apply
        View btnReset = sheetView.findViewById(R.id.btn_reset_filters);
        View btnApply = sheetView.findViewById(R.id.btn_apply_filters);

        if (btnReset != null) {
            btnReset.setOnClickListener(v -> {
                resetAdvancedFilterFlags();
                activeFilter = "ALL";
                updateChipStyles(homeChips, activeFilter);
                updateFilterIconState(ivFilterButton);
                dialog.dismiss();
                fetchFilteredProductsFromBackend(rootView);
            });
        }

        if (btnApply != null) {
            btnApply.setOnClickListener(v -> {
                selectedSort = tempSort[0];
                selectedCategory = tempCategory[0];
                selectedMaxPrice = tempMaxPrice[0];
                filterOffersOnly = tempOffers[0];
                filterTopRatedOnly = tempTopRated[0];

                if (!hasAdvancedFiltersActive()) {
                    activeFilter = "ALL";
                } else if (filterOffersOnly && "ALL".equals(selectedCategory) && "DEFAULT".equals(selectedSort) && selectedMaxPrice == 0 && !filterTopRatedOnly) {
                    activeFilter = "OFFERS";
                } else if (filterTopRatedOnly && "ALL".equals(selectedCategory) && "DEFAULT".equals(selectedSort) && selectedMaxPrice == 0 && !filterOffersOnly) {
                    activeFilter = "RATING";
                } else if (selectedMaxPrice == 500 && "ALL".equals(selectedCategory) && "DEFAULT".equals(selectedSort) && !filterOffersOnly && !filterTopRatedOnly) {
                    activeFilter = "UNDER_500";
                } else if ("PRICE_LOW".equals(selectedSort) && "ALL".equals(selectedCategory) && selectedMaxPrice == 0 && !filterOffersOnly && !filterTopRatedOnly) {
                    activeFilter = "PRICE_LOW";
                } else {
                    activeFilter = "CUSTOM";
                }

                updateChipStyles(homeChips, activeFilter);
                updateFilterIconState(ivFilterButton);
                dialog.dismiss();
                fetchFilteredProductsFromBackend(rootView);
            });
        }

        dialog.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        dialog.getBehavior().setSkipCollapsed(true);
        dialog.show();
    }

    private TextView createFilterPillView(String label) {
        TextView tv = new TextView(requireContext());
        int heightPx = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 34, getResources().getDisplayMetrics());
        int padH = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 14, getResources().getDisplayMetrics());
        tv.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, heightPx));
        tv.setPadding(padH, 0, padH, 0);
        tv.setGravity(Gravity.CENTER);
        tv.setText(label);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        return tv;
    }

    private void styleFilterPill(TextView pill, boolean isSelected) {
        if (pill == null || getContext() == null) return;
        int selectedColor = ContextCompat.getColor(getContext(), R.color.brand_red);
        int defaultColor = 0xFF374151;
        pill.setBackgroundResource(isSelected ? R.drawable.bg_filter_chip_selected : R.drawable.bg_filter_chip);
        pill.setTextColor(isSelected ? selectedColor : defaultColor);
        pill.setTypeface(null, isSelected ? Typeface.BOLD : Typeface.NORMAL);
    }

    private void updateChipStyles(TextView[] chips, String filter) {
        if (getContext() == null) return;
        String[] keys = {"ALL", "OFFERS", "RATING", "UNDER_500", "PRICE_LOW"};
        int selectedColor = ContextCompat.getColor(getContext(), R.color.brand_red);
        int defaultColor = 0xFF374151;

        for (int i = 0; i < chips.length; i++) {
            TextView chip = chips[i];
            if (chip == null) continue;
            boolean isSelected = keys[i].equals(filter);
            chip.setBackgroundResource(isSelected ? R.drawable.bg_filter_chip_selected : R.drawable.bg_filter_chip);
            chip.setTextColor(isSelected ? selectedColor : defaultColor);
            chip.setTypeface(null, isSelected ? Typeface.BOLD : Typeface.NORMAL);
        }
    }

    private void loadCachedData(View view) {
        DataCache cache = DataCache.getInstance();

        // 1. Cached Categories
        if (cache.hasCategories()) {
            ShimmerFrameLayout shimmerCat = view.findViewById(R.id.shimmer_categories);
            if (shimmerCat != null) {
                shimmerCat.stopShimmer();
                shimmerCat.setVisibility(View.GONE);
            }
            RecyclerView rvCat = view.findViewById(R.id.rv_home_categories);
            if (rvCat != null && getContext() != null) {
                rvCat.setVisibility(View.VISIBLE);
                rvCat.setAdapter(new CategoryAdapter(cache.getCategories()));
            }
        } else {
            fetchCategoriesFromSupabase(view);
        }

        // 2. Cached Products
        if (cache.hasProducts()) {
            ShimmerFrameLayout shimmerBest = view.findViewById(R.id.shimmer_best_selling);
            if (shimmerBest != null) {
                shimmerBest.stopShimmer();
                shimmerBest.setVisibility(View.GONE);
            }
            updateProductListUI(cache.getProducts(), view);
        } else {
            fetchProductsFromSupabase(view);
        }

        updateHomeCartBadge(cartProductIds.size());
    }

    private void refreshData() {
        if (getView() == null) return;
        
        ShimmerFrameLayout shimmerCat = getView().findViewById(R.id.shimmer_categories);
        ShimmerFrameLayout shimmerBest = getView().findViewById(R.id.shimmer_best_selling);
        RecyclerView rvCat = getView().findViewById(R.id.rv_home_categories);
        RecyclerView rvBest = getView().findViewById(R.id.rv_best_selling);
        
        if (!DataCache.getInstance().hasCategories() && shimmerCat != null) {
            shimmerCat.setVisibility(View.VISIBLE);
            shimmerCat.startShimmer();
            if (rvCat != null) rvCat.setVisibility(View.GONE);
        }
        
        if (!DataCache.getInstance().hasProducts() && shimmerBest != null) {
            shimmerBest.setVisibility(View.VISIBLE);
            shimmerBest.startShimmer();
            if (rvBest != null) rvBest.setVisibility(View.GONE);
        }

        fetchCategoriesFromSupabase(getView());
        fetchProductsFromSupabase(getView());
        fetchCartProductIds();
        fetchWishlistProductIds();
        fetchUserAddress(getView());
        fetchUnreadNotificationCount();
    }

    @Override
    public void onResume() {
        super.onResume();
        syncHomeStateOnShow();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (hidden) {
            if (homeSearchBackCallback != null) {
                homeSearchBackCallback.setEnabled(false);
            }
            hideHomeKeyboard();
        } else {
            syncHomeStateOnShow();
            if (homeSearchBackCallback != null && homeSearchResultsContainer != null) {
                homeSearchBackCallback.setEnabled(homeSearchResultsContainer.getVisibility() == View.VISIBLE);
            }
        }
    }

    private void syncHomeStateOnShow() {
        if (getView() == null) return;
        cartProductIds.clear();
        cartProductIds.addAll(DataCache.getInstance().getCartProductIds());
        wishlistProductIds.clear();
        wishlistProductIds.addAll(DataCache.getInstance().getWishlistProductIds());

        if (allProductsAdapter != null) {
            allProductsAdapter.updateCartAndWishlistSets(cartProductIds, wishlistProductIds);
        }
        if (popularProductsAdapter != null) {
            popularProductsAdapter.updateCartAndWishlistSets(cartProductIds, wishlistProductIds);
        }
        if (dealsProductsAdapter != null) {
            dealsProductsAdapter.updateCartAndWishlistSets(cartProductIds, wishlistProductIds);
        }
        if (featuredBrandsAdapter != null) {
            featuredBrandsAdapter.updateCartAndWishlistSets(cartProductIds, wishlistProductIds);
        }
        if (homeSearchAdapter != null) {
            homeSearchAdapter.updateCartAndWishlistSets(cartProductIds, wishlistProductIds);
        }
        updateHomeCartBadge(cartProductIds.size());
        fetchUserAddress(getView());
        fetchCartProductIds();
        fetchUnreadNotificationCount();
    }

    private void fetchUserAddress(View view) {
        if (view == null) return;
        TextView tvAddress = view.findViewById(R.id.tv_delivery_address);
        String userId = sessionManager.getUserId();
        if (userId.isEmpty()) {
            if (tvAddress != null) {
                tvAddress.setText("Add your address");
                maybeAutoDetectHomeLocation(tvAddress);
            }
            return;
        }

        String token = sessionManager.getToken();
        String authHeader = "Bearer " + (token != null && !token.isEmpty()
                ? token : SupabaseClient.SUPABASE_ANON_KEY);
        Map<String, String> filters = new HashMap<>();
        filters.put("uid", "eq." + userId);
        filters.put("select", "address");

        SupabaseClient.getApiService().fetchDataWithFilters(
                "Users",
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                filters
        ).enqueue(new Callback<List<Map<String, Object>>>() {
            @Override
            public void onResponse(@NonNull Call<List<Map<String, Object>>> call, @NonNull Response<List<Map<String, Object>>> response) {
                if (swipeRefresh != null) swipeRefresh.setRefreshing(false);
                if (!isAdded() || getView() == null) return;

                TextView tvAddressView = view.findViewById(R.id.tv_delivery_address);
                if (tvAddressView == null) return;

                boolean hasSaved = false;
                if (response.isSuccessful() && response.body() != null && !response.body().isEmpty()) {
                    Object addressObj = response.body().get(0).get("address");
                    if (addressObj instanceof Map && !((Map<?, ?>) addressObj).isEmpty()) {
                        @SuppressWarnings("unchecked")
                        Map<String, Object> address = (Map<String, Object>) addressObj;
                        String city = safeAddressString(address.get("city"));
                        String pincode = safeAddressString(address.get("pincode"));

                        if (!city.isEmpty() && !pincode.isEmpty()) {
                            tvAddressView.setText(city + ", " + pincode);
                            hasSaved = true;
                        } else if (!city.isEmpty()) {
                            tvAddressView.setText(city);
                            hasSaved = true;
                        } else if (!pincode.isEmpty()) {
                            tvAddressView.setText(pincode);
                            hasSaved = true;
                        }
                    }
                }
                if (!hasSaved) {
                    tvAddressView.setText("Add your address");
                    maybeAutoDetectHomeLocation(tvAddressView);
                } else {
                    syncSilentUserLocationIfPermitted();
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<Map<String, Object>>> call, @NonNull Throwable t) {
                if (swipeRefresh != null) swipeRefresh.setRefreshing(false);
                if (!isAdded()) return;
                TextView tvAddressView = view.findViewById(R.id.tv_delivery_address);
                if (tvAddressView != null) {
                    tvAddressView.setText("Add your address");
                    maybeAutoDetectHomeLocation(tvAddressView);
                }
            }
        });
    }

    private void syncSilentUserLocationIfPermitted() {
        Context ctx = getContext();
        if (ctx == null || !isAdded()) return;
        if (LocationAddressHelper.hasLocationPermission(ctx) && LocationAddressHelper.isLocationEnabled(ctx)) {
            LocationAddressHelper.fetchCurrentAddress(ctx, false, new LocationAddressHelper.Callback() {
                @Override
                public void onSuccess(LocationAddressHelper.DetectedAddress detected) {
                    if (!isAdded() || getContext() == null) return;
                    LocationAddressHelper.syncUserCurrentLocationToAdmin(getContext(), detected);
                }

                @Override
                public void onError(String reason) {
                    // Silent background sync
                }
            });
        }
    }

    private void maybeAutoDetectHomeLocation(@NonNull TextView tvAddress) {
        Context ctx = getContext();
        if (ctx == null || !isAdded()) return;
        if (LocationAddressHelper.hasLocationPermission(ctx)) {
            detectHomeCurrentLocation(tvAddress);
        } else if (!homeLocationAttempted) {
            homeLocationAttempted = true;
            locationPermissionLauncher.launch(new String[]{
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
            });
        }
    }

    private void detectHomeCurrentLocation(@NonNull TextView tvAddress) {
        Context ctx = getContext();
        if (ctx == null || !isAdded() || !LocationAddressHelper.isLocationEnabled(ctx)) return;
        LocationAddressHelper.fetchCurrentAddress(ctx, false, new LocationAddressHelper.Callback() {
            @Override
            public void onSuccess(LocationAddressHelper.DetectedAddress detected) {
                if (!isAdded()) return;
                if (getContext() != null) {
                    LocationAddressHelper.syncUserCurrentLocationToAdmin(getContext(), detected);
                }
                String currentText = tvAddress.getText() != null ? tvAddress.getText().toString() : "";
                if (!currentText.isEmpty() && !"Select Address".equals(currentText) && !"Add your address".equals(currentText)) {
                    return;
                }
                if (!detected.city.isEmpty() && !detected.pincode.isEmpty()) {
                    tvAddress.setText(detected.city + ", " + detected.pincode);
                } else if (!detected.city.isEmpty()) {
                    tvAddress.setText(detected.city);
                } else if (!detected.pincode.isEmpty()) {
                    tvAddress.setText(detected.pincode);
                }
            }

            @Override
            public void onError(String reason) {
                // Keep default "Add your address" text
            }
        });
    }

    private String safeAddressString(Object val) {
        if (val == null) return "";
        String s = String.valueOf(val).trim();
        if ("null".equalsIgnoreCase(s)) return "";
        if (s.endsWith(".0")) s = s.substring(0, s.length() - 2);
        return s;
    }

    private void populateProfessionalHome(View view) {
        // 1. Categories
        RecyclerView rvCat = view.findViewById(R.id.rv_home_categories);
        if (rvCat != null) {
            rvCat.setLayoutManager(new LinearLayoutManager(getContext(), LinearLayoutManager.HORIZONTAL, false));
        }

        // 2. Popular Products Horizontal Carousel
        RecyclerView rvPopular = view.findViewById(R.id.rv_popular_products);
        if (rvPopular != null) {
            rvPopular.setLayoutManager(new LinearLayoutManager(getContext(), LinearLayoutManager.HORIZONTAL, false));
            CarouselZoomHelper.attach(rvPopular, 78, 1.12f, 0.84f, 0.82f, false);
        }

        // 3. Best Offers Horizontal Carousel
        RecyclerView rvDeals = view.findViewById(R.id.rv_deals_products);
        if (rvDeals != null) {
            rvDeals.setLayoutManager(new LinearLayoutManager(getContext(), LinearLayoutManager.HORIZONTAL, false));
            CarouselZoomHelper.attach(rvDeals, 78, 1.12f, 0.84f, 0.82f, false);
        }

        // 4. Featured Top Rated Horizontal Row
        RecyclerView rvFeatured = view.findViewById(R.id.rv_featured_brands);
        if (rvFeatured != null) {
            rvFeatured.setLayoutManager(new LinearLayoutManager(getContext(), LinearLayoutManager.HORIZONTAL, false));
            CarouselZoomHelper.attach(rvFeatured, 188, 1.06f, 0.86f, 0.84f, true);
        }

        // 5. Explore Products Grid
        RecyclerView rvBest = view.findViewById(R.id.rv_best_selling);
        if (rvBest != null) {
            rvBest.setLayoutManager(new GridLayoutManager(getContext(), 2));
            rvBest.setNestedScrollingEnabled(false);
        }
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
                if (swipeRefresh != null) swipeRefresh.setRefreshing(false);
                if (!isAdded()) return;
                if (response.isSuccessful() && response.body() != null) {
                    wishlistProductIds.clear();
                    for (WishlistModel item : response.body()) {
                        if (item.getProductId() != null) {
                            wishlistProductIds.add(String.valueOf(item.getProductId()));
                        }
                    }
                    DataCache.getInstance().setWishlistProductIds(wishlistProductIds);
                    if (allProductsAdapter != null) {
                        allProductsAdapter.updateCartAndWishlistSets(cartProductIds, wishlistProductIds);
                    }
                    if (popularProductsAdapter != null) {
                        popularProductsAdapter.updateCartAndWishlistSets(cartProductIds, wishlistProductIds);
                    }
                    if (dealsProductsAdapter != null) {
                        dealsProductsAdapter.updateCartAndWishlistSets(cartProductIds, wishlistProductIds);
                    }
                    if (featuredBrandsAdapter != null) {
                        featuredBrandsAdapter.updateCartAndWishlistSets(cartProductIds, wishlistProductIds);
                    }
                    if (homeSearchAdapter != null) {
                        homeSearchAdapter.updateCartAndWishlistSets(cartProductIds, wishlistProductIds);
                    }
                }
            }

            @Override
            public void onFailure(Call<List<WishlistModel>> call, Throwable t) {
                if (swipeRefresh != null) swipeRefresh.setRefreshing(false);
            }
        });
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
            public void onResponse(Call<List<Map<String, Object>>> call, Response<List<Map<String, Object>>> response) {
                if (swipeRefresh != null) swipeRefresh.setRefreshing(false);
                if (!isAdded()) return;
                if (response.isSuccessful() && response.body() != null) {
                    cartProductIds.clear();
                    for (Map<String, Object> item : response.body()) {
                        Object pid = item.get("PRODUCT_ID") != null ? item.get("PRODUCT_ID") : item.get("product_id");
                        if (pid != null) {
                            cartProductIds.add(String.valueOf(pid));
                        }
                    }
                    DataCache.getInstance().setCartProductIds(cartProductIds);
                    if (allProductsAdapter != null) {
                        allProductsAdapter.updateCartAndWishlistSets(cartProductIds, wishlistProductIds);
                    }
                    if (popularProductsAdapter != null) {
                        popularProductsAdapter.updateCartAndWishlistSets(cartProductIds, wishlistProductIds);
                    }
                    if (dealsProductsAdapter != null) {
                        dealsProductsAdapter.updateCartAndWishlistSets(cartProductIds, wishlistProductIds);
                    }
                    if (featuredBrandsAdapter != null) {
                        featuredBrandsAdapter.updateCartAndWishlistSets(cartProductIds, wishlistProductIds);
                    }
                    if (homeSearchAdapter != null) {
                        homeSearchAdapter.updateCartAndWishlistSets(cartProductIds, wishlistProductIds);
                    }
                    updateHomeCartBadge(cartProductIds.size());
                }
            }

            @Override
            public void onFailure(Call<List<Map<String, Object>>> call, Throwable t) {
                if (swipeRefresh != null) swipeRefresh.setRefreshing(false);
            }
        });
    }

    private void updateHomeCartBadge(int count) {
        if (getActivity() instanceof HomeActivity) {
            ((HomeActivity) getActivity()).refreshBottomCartBadge();
        }
    }

    public void refreshNotificationBadge() {
        fetchUnreadNotificationCount();
    }

    private void fetchUnreadNotificationCount() {
        if (!isAdded() || getContext() == null) return;
        String userId = sessionManager != null ? sessionManager.getUserId() : "";
        String token = sessionManager != null ? sessionManager.getToken() : null;
        String authHeader = "Bearer " + (token != null && !token.isEmpty() ? token : SupabaseClient.SUPABASE_ANON_KEY);

        Map<String, String> filters = NotificationFragment.buildNotificationQuery(userId);

        SupabaseClient.getApiService().fetchNotifications(
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                filters
        ).enqueue(new Callback<List<NotificationModel>>() {
            @Override
            public void onResponse(@NonNull Call<List<NotificationModel>> call, @NonNull Response<List<NotificationModel>> response) {
                if (!isAdded() || getContext() == null || getView() == null) return;
                if (response.isSuccessful() && response.body() != null) {
                    int unread = NotificationFragment.countUnread(getContext(), userId, response.body());
                    updateHomeNotificationBadge(unread);
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<NotificationModel>> call, @NonNull Throwable t) {
                // Keep existing badge state on transient failure
            }
        });
    }

    private void updateHomeNotificationBadge(int unreadCount) {
        if (getView() == null) return;
        TextView badge = getView().findViewById(R.id.tv_home_notification_badge);
        if (badge != null) {
            if (unreadCount > 0) {
                badge.setText(unreadCount > 99 ? "99+" : String.valueOf(unreadCount));
                badge.setVisibility(View.VISIBLE);
            } else {
                badge.setVisibility(View.GONE);
            }
        }
    }

    private void fetchProductsFromSupabase(View view) {
        if (view == null) return;
        isHomeSearchFetching = true;
        String authHeader = "Bearer " + SupabaseClient.SUPABASE_ANON_KEY;
        ShimmerFrameLayout shimmer = view.findViewById(R.id.shimmer_best_selling);
        
        SupabaseClient.getApiService().fetchProducts(
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                "*"
        ).enqueue(new Callback<List<ProductModel>>() {
            @Override
            public void onResponse(Call<List<ProductModel>> call, Response<List<ProductModel>> response) {
                isHomeSearchFetching = false;
                if (swipeRefresh != null) swipeRefresh.setRefreshing(false);
                if (!isAdded()) return;
                if (shimmer != null) {
                    shimmer.stopShimmer();
                    shimmer.setVisibility(View.GONE);
                }
                
                if (response.isSuccessful() && response.body() != null) {
                    List<ProductModel> products = response.body();
                    DataCache.getInstance().setProducts(products);
                    updateProductListUI(products, view);
                }
            }

            @Override
            public void onFailure(Call<List<ProductModel>> call, Throwable t) {
                isHomeSearchFetching = false;
                if (swipeRefresh != null) swipeRefresh.setRefreshing(false);
                if (!isAdded()) return;
                if (shimmer != null) {
                    shimmer.stopShimmer();
                    shimmer.setVisibility(View.GONE);
                }
            }
        });
    }

    private void fetchCategoriesFromSupabase(View view) {
        String authHeader = "Bearer " + SupabaseClient.SUPABASE_ANON_KEY;
        ShimmerFrameLayout shimmer = view.findViewById(R.id.shimmer_categories);
        
        SupabaseClient.getApiService().fetchCategories(
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                "*"
        ).enqueue(new Callback<List<CategoryModel>>() {
            @Override
            public void onResponse(Call<List<CategoryModel>> call, Response<List<CategoryModel>> response) {
                if (swipeRefresh != null) swipeRefresh.setRefreshing(false);
                if (!isAdded()) return;
                if (shimmer != null) {
                    shimmer.stopShimmer();
                    shimmer.setVisibility(View.GONE);
                }
                
                if (response.isSuccessful() && response.body() != null) {
                    DataCache.getInstance().setCategories(response.body());
                    RecyclerView rvCat = view.findViewById(R.id.rv_home_categories);
                    if (rvCat != null && getContext() != null) {
                        rvCat.setVisibility(View.VISIBLE);
                        rvCat.setAdapter(new CategoryAdapter(response.body()));
                    }
                }
            }

            @Override
            public void onFailure(Call<List<CategoryModel>> call, Throwable t) {
                if (swipeRefresh != null) swipeRefresh.setRefreshing(false);
                if (!isAdded()) return;
                if (shimmer != null) {
                    shimmer.stopShimmer();
                    shimmer.setVisibility(View.GONE);
                }
                Toast.makeText(getContext(), "Something went wrong. Please contact the developer.", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void setupHomeSearch(View view) {
        etHomeSearch = view.findViewById(R.id.et_home_search);
        ivHomeSearchClear = view.findViewById(R.id.iv_home_search_clear);
        ImageView ivMicSearch = view.findViewById(R.id.iv_mic_search);
        homeSearchResultsContainer = view.findViewById(R.id.home_search_results_container);
        homeSearchEmpty = view.findViewById(R.id.home_search_empty);
        hsvHomeSearchTags = view.findViewById(R.id.hsv_home_search_tags);
        llHomeSearchTags = view.findViewById(R.id.ll_home_search_tags);
        tvHomeSearchHeader = view.findViewById(R.id.tv_home_search_header);
        tvHomeSearchEmptyTitle = view.findViewById(R.id.tv_home_search_empty_title);
        rvHomeSearchResults = view.findViewById(R.id.rv_home_search_results);
        TextView tvOpenFullSearch = view.findViewById(R.id.tv_home_search_open_full);
        View searchCard = view.findViewById(R.id.home_search_card);

        if (rvHomeSearchResults != null && getContext() != null) {
            rvHomeSearchResults.setLayoutManager(new GridLayoutManager(getContext(), 2));
            homeSearchAdapter = new ProductAdapter(
                    getContext(),
                    new ArrayList<>(),
                    false,
                    cartProductIds,
                    wishlistProductIds,
                    sessionManager,
                    () -> updateHomeCartBadge(cartProductIds.size())
            );
            rvHomeSearchResults.setAdapter(homeSearchAdapter);
        }

        homeSearchBackCallback = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackPressed() {
                clearHomeSearch();
            }
        };
        if (getActivity() != null) {
            requireActivity().getOnBackPressedDispatcher().addCallback(getViewLifecycleOwner(), homeSearchBackCallback);
        }

        if (searchCard != null && etHomeSearch != null) {
            searchCard.setOnClickListener(v -> {
                etHomeSearch.requestFocus();
                InputMethodManager imm = (InputMethodManager) requireContext().getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) {
                    imm.showSoftInput(etHomeSearch, 0);
                }
            });
        }

        if (etHomeSearch != null) {
            etHomeSearch.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                    String query = s != null ? s.toString().trim() : "";
                    if (query.isEmpty()) {
                        if (ivHomeSearchClear != null) ivHomeSearchClear.setVisibility(View.GONE);
                        if (homeSearchResultsContainer != null) homeSearchResultsContainer.setVisibility(View.GONE);
                        if (homeSearchBackCallback != null) homeSearchBackCallback.setEnabled(false);
                    } else {
                        if (ivHomeSearchClear != null) ivHomeSearchClear.setVisibility(View.VISIBLE);
                        if (homeSearchResultsContainer != null) homeSearchResultsContainer.setVisibility(View.VISIBLE);
                        if (homeSearchBackCallback != null) homeSearchBackCallback.setEnabled(true);
                        performInlineHomeSearch(query);
                    }
                }

                @Override
                public void afterTextChanged(Editable s) {}
            });

            etHomeSearch.setOnEditorActionListener((v, actionId, event) -> {
                if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                    String query = etHomeSearch.getText() != null ? etHomeSearch.getText().toString().trim() : "";
                    if (!query.isEmpty()) {
                        performInlineHomeSearch(query);
                    }
                    hideHomeKeyboard();
                    return true;
                }
                return false;
            });
        }

        if (ivHomeSearchClear != null) {
            ivHomeSearchClear.setOnClickListener(v -> clearHomeSearch());
        }

        if (ivMicSearch != null) {
            ivMicSearch.setOnClickListener(v -> startHomeVoiceSearch());
        }

        if (tvOpenFullSearch != null) {
            tvOpenFullSearch.setOnClickListener(v -> {
                Intent intent = new Intent(getContext(), SearchActivity.class);
                if (etHomeSearch != null && etHomeSearch.getText() != null) {
                    String query = etHomeSearch.getText().toString().trim();
                    if (!query.isEmpty()) {
                        intent.putExtra("initial_query", query);
                    }
                }
                startActivity(intent);
            });
        }
    }

    private void performInlineHomeSearch(String query) {
        if (!isAdded() || getContext() == null) return;

        List<ProductModel> source = (allLoadedProducts != null && !allLoadedProducts.isEmpty())
                ? allLoadedProducts
                : DataCache.getInstance().getProducts();

        if ((source == null || source.isEmpty()) && !isHomeSearchFetching && getView() != null) {
            fetchProductsFromSupabase(getView());
        }

        ProductSearchHelper.SearchResult result = ProductSearchHelper.search(source, query);

        if (homeSearchAdapter != null) {
            homeSearchAdapter.updateProducts(result.products);
        }

        if (tvHomeSearchHeader != null) {
            int count = result.products.size();
            if (count > 0) {
                tvHomeSearchHeader.setText(String.format(Locale.getDefault(), "%d matching & related items", count));
            } else {
                tvHomeSearchHeader.setText(String.format(Locale.getDefault(), "Results for \"%s\"", query));
            }
        }

        renderSearchTags(result.relatedTags);

        boolean hasResults = !result.products.isEmpty();
        if (rvHomeSearchResults != null) {
            rvHomeSearchResults.setVisibility(hasResults ? View.VISIBLE : View.GONE);
        }
        if (homeSearchEmpty != null) {
            homeSearchEmpty.setVisibility(hasResults ? View.GONE : View.VISIBLE);
        }
        if (!hasResults && tvHomeSearchEmptyTitle != null) {
            tvHomeSearchEmptyTitle.setText(String.format(Locale.getDefault(), "No products matching \"%s\"", query));
        }
    }

    private void renderSearchTags(List<String> tags) {
        if (llHomeSearchTags == null || hsvHomeSearchTags == null || getContext() == null) return;
        llHomeSearchTags.removeAllViews();
        if (tags == null || tags.isEmpty()) {
            hsvHomeSearchTags.setVisibility(View.GONE);
            return;
        }

        hsvHomeSearchTags.setVisibility(View.VISIBLE);
        float density = getResources().getDisplayMetrics().density;
        int padH = (int) (12 * density);
        int padV = (int) (6 * density);
        int marginEnd = (int) (8 * density);

        for (String tag : tags) {
            TextView pill = new TextView(getContext());
            pill.setText(tag);
            pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            pill.setTextColor(ContextCompat.getColor(getContext(), R.color.brand_red));
            pill.setTypeface(null, Typeface.BOLD);
            pill.setBackgroundResource(R.drawable.bg_filter_chip_selected);
            pill.setPadding(padH, padV, padH, padV);

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            lp.setMarginEnd(marginEnd);
            pill.setLayoutParams(lp);

            pill.setOnClickListener(v -> {
                if (etHomeSearch != null) {
                    etHomeSearch.setText(tag);
                    etHomeSearch.setSelection(tag.length());
                }
            });
            llHomeSearchTags.addView(pill);
        }
    }

    private void clearHomeSearch() {
        if (etHomeSearch != null) {
            etHomeSearch.setText("");
            etHomeSearch.clearFocus();
        }
        if (ivHomeSearchClear != null) ivHomeSearchClear.setVisibility(View.GONE);
        if (homeSearchResultsContainer != null) homeSearchResultsContainer.setVisibility(View.GONE);
        if (homeSearchBackCallback != null) homeSearchBackCallback.setEnabled(false);
        hideHomeKeyboard();
    }

    private void startHomeVoiceSearch() {
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault());
        intent.putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to search UP Mart...");
        try {
            voiceSearchLauncher.launch(intent);
        } catch (Exception e) {
            if (getContext() != null) {
                Toast.makeText(getContext(), "Voice search not supported on your device", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void hideHomeKeyboard() {
        if (!isAdded() || getContext() == null || etHomeSearch == null) return;
        InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(etHomeSearch.getWindowToken(), 0);
        }
    }

    private void setupClickListeners(View view) {
        setupHomeSearch(view);

        View wishlistContainer = view.findViewById(R.id.home_wishlist_container);
        if (wishlistContainer != null) {
            wishlistContainer.setOnClickListener(v -> {
                startActivity(new Intent(getContext(), WishlistActivity.class));
            });
        }

        View notificationContainer = view.findViewById(R.id.home_notification_container);
        if (notificationContainer != null) {
            notificationContainer.setOnClickListener(v -> {
                if (getActivity() instanceof HomeActivity) {
                    ((HomeActivity) getActivity()).openNotifications();
                }
            });
        }

        View btnOrderTrending = view.findViewById(R.id.btn_order_now_trending);
        if (btnOrderTrending != null) {
            btnOrderTrending.setOnClickListener(v -> {
                Intent intent = new Intent(getContext(), ProductListActivity.class);
                intent.putExtra("title", "Trending Picks");
                startActivity(intent);
            });
        }

        View btnShopDeals = view.findViewById(R.id.btn_shop_now_deals);
        if (btnShopDeals != null) {
            btnShopDeals.setOnClickListener(v -> {
                Intent intent = new Intent(getContext(), ProductListActivity.class);
                intent.putExtra("title", "Best Offers");
                intent.putExtra("offers_only", true);
                startActivity(intent);
            });
        }

        View tvFeaturedSeeAll = view.findViewById(R.id.tv_featured_see_all);
        if (tvFeaturedSeeAll != null) {
            tvFeaturedSeeAll.setOnClickListener(v -> {
                Intent intent = new Intent(getContext(), ProductListActivity.class);
                intent.putExtra("title", "Popular & Top Rated");
                startActivity(intent);
            });
        }

        View cardPurpleOffers = view.findViewById(R.id.card_best_offers_purple);
        if (cardPurpleOffers != null) {
            cardPurpleOffers.setOnClickListener(v -> {
                Intent intent = new Intent(getContext(), ProductListActivity.class);
                intent.putExtra("title", "Best Offers");
                intent.putExtra("offers_only", true);
                startActivity(intent);
            });
        }

        view.findViewById(R.id.tv_view_all_best).setOnClickListener(v -> {
            Intent intent = new Intent(getContext(), ProductListActivity.class);
            intent.putExtra("title", "Explore Products");
            startActivity(intent);
        });

        View locationContainer = view.findViewById(R.id.location_container);
        if (locationContainer != null) {
            locationContainer.setOnClickListener(v -> {
                startActivity(new Intent(getContext(), AddAddressActivity.class));
            });
        }
    }

    // --- Adapters ---
    public class CategoryAdapter extends RecyclerView.Adapter<CategoryAdapter.ViewHolder> {
        private List<CategoryModel> items;

        CategoryAdapter(List<CategoryModel> items) {
            this.items = items;
        }

        public class ViewHolder extends RecyclerView.ViewHolder {
            TextView name;
            ImageView icon;
            View bg;

            ViewHolder(View view) {
                super(view);
                name = view.findViewById(R.id.cat_name);
                icon = view.findViewById(R.id.cat_icon);
                bg = view.findViewById(R.id.cat_bg);
            }
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_category, parent, false);
            return new ViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            CategoryModel item = items.get(position);
            holder.name.setText(item.getCategoryName());
            
            loadImage(item.getCategoryImage(), holder.icon);

            holder.itemView.setOnClickListener(v -> {
                Intent intent = new Intent(getContext(), ProductListActivity.class);
                intent.putExtra("category", item.getCategoryName());
                intent.putExtra("title", item.getCategoryName());
                startActivity(intent);
            });
        }

        private void loadImage(String imageSource, ImageView imageView) {
            if (imageSource == null || imageSource.isEmpty()) {
                imageView.setImageResource(R.drawable.ic_category);
                return;
            }

            Context context = getContext();
            if (context == null) return;

            if (imageSource.startsWith("http")) {
                Glide.with(context)
                        .load(imageSource)
                        .placeholder(R.drawable.ic_category)
                        .error(R.drawable.ic_category)
                        .into(imageView);
            } else {
                int resId = context.getResources().getIdentifier(imageSource, "drawable", context.getPackageName());
                if (resId != 0) {
                    Glide.with(context)
                            .load(resId)
                            .placeholder(R.drawable.ic_category)
                            .into(imageView);
                } else {
                    Glide.with(context)
                            .load(imageSource)
                            .placeholder(R.drawable.ic_category)
                            .error(R.drawable.ic_category)
                            .into(imageView);
                }
            }
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }
}
