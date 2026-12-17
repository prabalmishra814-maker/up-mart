package com.amstudio.upmart;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognizerIntent;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.viewpager2.widget.ViewPager2;
import com.amstudio.upmart.CategoryHeroAdapter.HeroSlide;
import com.amstudio.upmart.ShopCategoryAdapter.ShopCategoryItem;
import com.amstudio.upmart.TrendingCategoryAdapter.TrendingCategoryItem;
import com.amstudio.upmart.api.SessionManager;
import com.amstudio.upmart.api.SupabaseClient;
import com.amstudio.upmart.databinding.FragmentCategoryBinding;
import com.amstudio.upmart.models.CategoryModel;
import com.amstudio.upmart.models.ProductModel;
import com.amstudio.upmart.utils.CategoryIconHelper;
import com.amstudio.upmart.utils.DataCache;
import com.amstudio.upmart.utils.ProductSearchHelper;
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

public class CategoryFragment extends Fragment {

    private static final long HERO_AUTO_SLIDE_MS = 4500L;

    private FragmentCategoryBinding binding;
    private ShopCategoryAdapter shopCategoryAdapter;
    private TrendingCategoryAdapter trendingCategoryAdapter;
    private ProductAdapter catSearchAdapter;

    private final List<CategoryModel> rawCategories = new ArrayList<>();
    private final List<ProductModel> allProducts = new ArrayList<>();
    private final List<HeroSlide> heroSlides = new ArrayList<>();

    private SessionManager sessionManager;
    private OnBackPressedCallback catSearchBackCallback;
    private boolean isCatSearchFetching = false;

    private final Handler autoSlideHandler = new Handler(Looper.getMainLooper());
    private final Runnable autoSlideRunnable = new Runnable() {
        @Override
        public void run() {
            if (binding == null || !isAdded() || heroSlides.size() <= 1 || isHidden()) return;
            int next = (binding.vpCatHeroBanner.getCurrentItem() + 1) % heroSlides.size();
            binding.vpCatHeroBanner.setCurrentItem(next, true);
            autoSlideHandler.postDelayed(this, HERO_AUTO_SLIDE_MS);
        }
    };

    private final ActivityResultLauncher<Intent> voiceSearchLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null && binding != null) {
                    ArrayList<String> matches = result.getData().getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                    if (matches != null && !matches.isEmpty()) {
                        String spoken = matches.get(0);
                        binding.etCatSearch.setText(spoken);
                        binding.etCatSearch.setSelection(spoken.length());
                        binding.etCatSearch.requestFocus();
                    }
                }
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = FragmentCategoryBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        sessionManager = new SessionManager(requireContext());

        setupHeaderActions();
        setupInlineCategorySearch();
        setupHeroCarousel();
        setupCategoryLists();
        setupSectionActions();
        setupSwipeRefresh();
        updateCartBadge();

        if (DataCache.getInstance().hasCategories()) {
            rawCategories.clear();
            rawCategories.addAll(DataCache.getInstance().getCategories());
            rebuildCategorySections();
        } else {
            rebuildCategorySections();
            fetchCategories();
        }

        if (DataCache.getInstance().hasProducts()) {
            allProducts.clear();
            allProducts.addAll(DataCache.getInstance().getProducts());
        } else {
            fetchProducts();
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        updateCartBadge();
        syncSearchAdapterCartAndWishlist();
        scheduleHeroAutoSlide();
    }

    @Override
    public void onPause() {
        super.onPause();
        autoSlideHandler.removeCallbacks(autoSlideRunnable);
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (hidden) {
            if (catSearchBackCallback != null) {
                catSearchBackCallback.setEnabled(false);
            }
            autoSlideHandler.removeCallbacks(autoSlideRunnable);
            hideCatKeyboard();
        } else {
            updateCartBadge();
            syncSearchAdapterCartAndWishlist();
            scheduleHeroAutoSlide();
            if (catSearchBackCallback != null && binding != null) {
                catSearchBackCallback.setEnabled(binding.catSearchResultsContainer.getVisibility() == View.VISIBLE);
            }
        }
    }

    private void syncSearchAdapterCartAndWishlist() {
        if (catSearchAdapter != null) {
            catSearchAdapter.updateCartAndWishlistSets(
                    DataCache.getInstance().getCartProductIds(),
                    DataCache.getInstance().getWishlistProductIds()
            );
        }
    }

    private void setupHeaderActions() {
        binding.catWishlistContainer.setOnClickListener(v ->
                startActivity(new Intent(getContext(), WishlistActivity.class)));

        binding.catCartContainer.setOnClickListener(v ->
                startActivity(new Intent(getContext(), CartActivity.class)));
    }

    private void updateCartBadge() {
        if (binding == null) return;
        int count = DataCache.getInstance().getCartProductIds().size();
        if (count > 0) {
            binding.tvCatCartBadge.setText(String.valueOf(count));
            binding.tvCatCartBadge.setVisibility(View.VISIBLE);
        } else {
            binding.tvCatCartBadge.setVisibility(View.GONE);
        }
    }

    private void setupHeroCarousel() {
        heroSlides.clear();
        heroSlides.add(new HeroSlide(
                "Explore Our",
                "Categories",
                "Shop Everything\nYou Need in One Place!",
                "Start Shopping →",
                R.drawable.bg_cat_hero_banner,
                R.drawable.ic_cat_hero_cart,
                true,
                false,
                false
        ));
        heroSlides.add(new HeroSlide(
                "Fresh & Fast",
                "Daily Needs",
                "Groceries, Produce & Food\nin 30-40 Minutes!",
                "Order Now →",
                R.drawable.bg_cat_hero_banner_2,
                R.drawable.img_cat_groceries,
                false,
                false,
                true
        ));
        heroSlides.add(new HeroSlide(
                "Best Value",
                "Top Offers",
                "Save Big on Trending\nBrands & Essentials!",
                "Grab Deals →",
                R.drawable.bg_cat_hero_banner_3,
                R.drawable.img_cat_fast_food,
                false,
                true,
                false
        ));

        CategoryHeroAdapter heroAdapter = new CategoryHeroAdapter(heroSlides, slide -> {
            Intent intent = new Intent(getContext(), ProductListActivity.class);
            if (slide.offersOnly) {
                intent.putExtra("title", "Best Offers");
                intent.putExtra("offers_only", true);
            } else if (slide.foodOnly) {
                intent.putExtra("title", "Fresh Food & Daily Needs");
                intent.putExtra("food_only", true);
            } else {
                intent.putExtra("title", "All Products");
            }
            startActivity(intent);
        });

        binding.vpCatHeroBanner.setAdapter(heroAdapter);
        binding.vpCatHeroBanner.setOffscreenPageLimit(1);
        renderHeroDots(0);

        binding.vpCatHeroBanner.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(int position) {
                renderHeroDots(position);
                scheduleHeroAutoSlide();
            }
        });

        scheduleHeroAutoSlide();
    }

    private void scheduleHeroAutoSlide() {
        autoSlideHandler.removeCallbacks(autoSlideRunnable);
        if (binding != null && isAdded() && !isHidden() && heroSlides.size() > 1) {
            autoSlideHandler.postDelayed(autoSlideRunnable, HERO_AUTO_SLIDE_MS);
        }
    }

    private void renderHeroDots(int activeIndex) {
        if (binding == null || getContext() == null) return;
        binding.llCatBannerDots.removeAllViews();
        float density = getResources().getDisplayMetrics().density;
        int dotSize = (int) (7 * density);
        int activeWidth = (int) (16 * density);
        int margin = (int) (4 * density);

        for (int i = 0; i < heroSlides.size(); i++) {
            View dot = new View(getContext());
            boolean isActive = (i == activeIndex);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    isActive ? activeWidth : dotSize,
                    dotSize
            );
            lp.setMargins(margin, 0, margin, 0);
            dot.setLayoutParams(lp);

            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.RECTANGLE);
            bg.setCornerRadius(dotSize / 2f);
            bg.setColor(isActive ? Color.parseColor("#C81010") : Color.parseColor("#CBD5E1"));
            dot.setBackground(bg);

            binding.llCatBannerDots.addView(dot);
        }
    }

    private void setupCategoryLists() {
        shopCategoryAdapter = new ShopCategoryAdapter(new ArrayList<>(), this::openShopCategory);
        binding.rvShopCategories.setLayoutManager(new GridLayoutManager(getContext(), 4));
        binding.rvShopCategories.setAdapter(shopCategoryAdapter);

        trendingCategoryAdapter = new TrendingCategoryAdapter(new ArrayList<>(), this::openTrendingCategory);
        binding.rvTrendingCategories.setLayoutManager(
                new LinearLayoutManager(getContext(), LinearLayoutManager.HORIZONTAL, false)
        );
        binding.rvTrendingCategories.setAdapter(trendingCategoryAdapter);
    }

    private void setupSectionActions() {
        binding.tvShopCatViewAll.setOnClickListener(v -> {
            Intent intent = new Intent(getContext(), ProductListActivity.class);
            intent.putExtra("title", "All Categories");
            startActivity(intent);
        });

        binding.tvTrendingViewAll.setOnClickListener(v -> {
            Intent intent = new Intent(getContext(), ProductListActivity.class);
            intent.putExtra("title", "Trending Offers");
            intent.putExtra("offers_only", true);
            startActivity(intent);
        });
    }

    private void rebuildCategorySections() {
        if (binding == null) return;

        Map<String, CategoryModel> remoteByKeyword = new HashMap<>();
        for (CategoryModel remote : rawCategories) {
            if (remote != null && remote.getCategoryName() != null) {
                remoteByKeyword.put(remote.getCategoryName().trim().toLowerCase(Locale.ROOT), remote);
            }
        }

        List<ShopCategoryItem> shopItems = new ArrayList<>();
        shopItems.add(createShopItem(remoteByKeyword, "Groceries", "Daily Essentials", R.drawable.img_cat_groceries, 0xFFFFF0F3, "grocer", "staple", "rice", "atta", "oil"));
        shopItems.add(createShopItem(remoteByKeyword, "Fast Food", "Tasty & Fresh", R.drawable.img_cat_fast_food, 0xFFFFF4E8, "fast food", "burger", "pizza", "food"));
        shopItems.add(createShopItem(remoteByKeyword, "Fruits & Vegetables", "Fresh & Healthy", R.drawable.img_cat_fruits_veg, 0xFFECF9F1, "fruit", "veg", "apple", "tomato"));
        shopItems.add(createShopItem(remoteByKeyword, "Dairy & Bakery", "Pure & Healthy", R.drawable.img_cat_dairy_bakery, 0xFFF2F6FF, "dairy", "milk", "bakery", "cheese", "bread"));
        shopItems.add(createShopItem(remoteByKeyword, "Personal Care", "Feel Fresh", R.drawable.img_cat_personal_care, 0xFFEFF4FF, "personal care", "shampoo", "soap", "lotion"));
        shopItems.add(createShopItem(remoteByKeyword, "Home & Kitchen", "Smart Living", R.drawable.img_cat_home_kitchen, 0xFFF8F0F8, "home", "kitchen", "cook", "pan"));
        shopItems.add(createShopItem(remoteByKeyword, "Electronics", "Latest Tech", R.drawable.img_cat_electronics, 0xFFEEF5FF, "electr", "headphone", "mobile", "gadget"));
        shopItems.add(createShopItem(remoteByKeyword, "Fashion & Lifestyle", "Trendy You", R.drawable.img_cat_fashion, 0xFFF6F0FF, "fashion", "lifestyle", "cloth", "men", "women"));
        shopItems.add(createShopItem(remoteByKeyword, "Cleaning & Household", "Clean Home", R.drawable.img_cat_cleaning, 0xFFF2FAF4, "clean", "household", "detergent", "wash"));
        shopItems.add(createShopItem(remoteByKeyword, "Snacks & Beverages", "Munch More", R.drawable.img_cat_snacks_bev, 0xFFFFF5EB, "snack", "beverage", "chips", "cola", "drink"));
        shopItems.add(createShopItem(remoteByKeyword, "Health & Medicine", "Stay Healthy", R.drawable.ic_cat_health_med, 0xFFFFF0F5, "health", "medicine", "pharma", "wellness"));
        shopItems.add(createShopItem(remoteByKeyword, "Baby Care", "Little Care", R.drawable.ic_cat_baby_care, 0xFFFFF2F0, "baby", "kids", "diaper", "toy"));

        // Append any extra custom categories configured in Supabase Admin Panel
        Set<String> matchedRemoteNames = new HashSet<>();
        for (ShopCategoryItem item : shopItems) {
            if (item.categoryQuery != null) {
                matchedRemoteNames.add(item.categoryQuery.toLowerCase(Locale.ROOT));
            }
        }
        int[] extraPastels = {0xFFFFF0F3, 0xFFECF9F1, 0xFFEEF5FF, 0xFFFFF4E8};
        int extraIdx = 0;
        for (CategoryModel remote : rawCategories) {
            if (remote == null || remote.getCategoryName() == null) continue;
            String remoteName = remote.getCategoryName().trim();
            if (!remoteName.isEmpty() && !matchedRemoteNames.contains(remoteName.toLowerCase(Locale.ROOT))) {
                shopItems.add(new ShopCategoryItem(
                        remoteName,
                        "Explore All",
                        remote.getCategoryImage(),
                        CategoryIconHelper.getShowcaseDrawableRes(remoteName),
                        extraPastels[extraIdx % extraPastels.length],
                        remoteName,
                        remoteName
                ));
                extraIdx++;
            }
        }
        shopCategoryAdapter.updateItems(shopItems);

        List<TrendingCategoryItem> trendingItems = new ArrayList<>();
        trendingItems.add(createTrendingItem(remoteByKeyword, "Snacks", R.drawable.ic_trend_snacks, true, "snacks"));
        trendingItems.add(createTrendingItem(remoteByKeyword, "Beverages", R.drawable.img_trend_beverages, true, "beverages"));
        trendingItems.add(createTrendingItem(remoteByKeyword, "Beauty", R.drawable.img_trend_beauty, false, "beauty"));
        trendingItems.add(createTrendingItem(remoteByKeyword, "Frozen Foods", R.drawable.ic_trend_frozen, false, "frozen"));
        trendingItems.add(createTrendingItem(remoteByKeyword, "Kitchen Items", R.drawable.img_trend_kitchen, false, "kitchen"));
        trendingCategoryAdapter.updateItems(trendingItems);
    }

    private ShopCategoryItem createShopItem(
            Map<String, CategoryModel> remoteMap,
            String displayTitle,
            String subtitle,
            int localRes,
            int pastelBgColor,
            String... matchKeywords
    ) {
        CategoryModel matched = findMatchingRemoteCategory(remoteMap, displayTitle, matchKeywords);
        String query = matched != null ? matched.getCategoryName() : displayTitle;
        String remoteImg = matched != null ? matched.getCategoryImage() : null;
        return new ShopCategoryItem(
                displayTitle,
                subtitle,
                remoteImg,
                localRes,
                pastelBgColor,
                query,
                matchKeywords
        );
    }

    private TrendingCategoryItem createTrendingItem(
            Map<String, CategoryModel> remoteMap,
            String title,
            int localRes,
            boolean isHot,
            String keyword
    ) {
        CategoryModel matched = findMatchingRemoteCategory(remoteMap, title, keyword);
        String remoteImg = matched != null ? matched.getCategoryImage() : null;
        return new TrendingCategoryItem(title, remoteImg, localRes, isHot, keyword);
    }

    @Nullable
    private CategoryModel findMatchingRemoteCategory(
            Map<String, CategoryModel> remoteMap,
            String displayTitle,
            String... keywords
    ) {
        String lowerTitle = displayTitle.toLowerCase(Locale.ROOT);
        if (remoteMap.containsKey(lowerTitle)) {
            return remoteMap.get(lowerTitle);
        }
        for (Map.Entry<String, CategoryModel> entry : remoteMap.entrySet()) {
            String key = entry.getKey();
            if (key.contains(lowerTitle) || lowerTitle.contains(key)) {
                return entry.getValue();
            }
            for (String kw : keywords) {
                if (kw != null && !kw.isEmpty() && key.contains(kw.toLowerCase(Locale.ROOT))) {
                    return entry.getValue();
                }
            }
        }
        return null;
    }

    private void openShopCategory(ShopCategoryItem item) {
        if (getContext() == null) return;
        String targetCategory = resolveProductCategoryName(item.categoryQuery, item.fallbackKeywords);
        if (targetCategory != null) {
            Intent intent = new Intent(getContext(), ProductListActivity.class);
            intent.putExtra("category", targetCategory);
            intent.putExtra("title", item.title);
            startActivity(intent);
            return;
        }

        String searchMatch = findMatchingSearchKeyword(item.title, item.fallbackKeywords);
        if (searchMatch != null) {
            Intent intent = new Intent(getContext(), SearchActivity.class);
            intent.putExtra("initial_query", searchMatch);
            startActivity(intent);
            return;
        }

        Intent intent = new Intent(getContext(), ProductListActivity.class);
        intent.putExtra("category", item.categoryQuery);
        intent.putExtra("title", item.title);
        startActivity(intent);
    }

    private void openTrendingCategory(TrendingCategoryItem item) {
        if (getContext() == null) return;
        String targetCategory = resolveProductCategoryName(item.title, item.searchKeyword);
        if (targetCategory != null) {
            Intent intent = new Intent(getContext(), ProductListActivity.class);
            intent.putExtra("category", targetCategory);
            intent.putExtra("title", item.title);
            startActivity(intent);
            return;
        }

        Intent intent = new Intent(getContext(), SearchActivity.class);
        intent.putExtra("initial_query", item.searchKeyword != null ? item.searchKeyword : item.title);
        startActivity(intent);
    }

    @Nullable
    private String resolveProductCategoryName(String primary, String... keywords) {
        List<ProductModel> products = !allProducts.isEmpty()
                ? allProducts
                : DataCache.getInstance().getProducts();
        if (products == null || products.isEmpty()) {
            for (CategoryModel c : rawCategories) {
                if (c != null && c.getCategoryName() != null
                        && c.getCategoryName().trim().equalsIgnoreCase(primary)) {
                    return c.getCategoryName().trim();
                }
            }
            return null;
        }

        for (ProductModel p : products) {
            if (p != null && p.getCategory() != null
                    && p.getCategory().trim().equalsIgnoreCase(primary)) {
                return p.getCategory().trim();
            }
        }
        if (keywords != null) {
            for (String kw : keywords) {
                if (kw == null || kw.trim().isEmpty()) continue;
                String lowerKw = kw.trim().toLowerCase(Locale.ROOT);
                for (ProductModel p : products) {
                    if (p != null && p.getCategory() != null
                            && p.getCategory().trim().toLowerCase(Locale.ROOT).contains(lowerKw)) {
                        return p.getCategory().trim();
                    }
                }
            }
        }
        return null;
    }

    @Nullable
    private String findMatchingSearchKeyword(String title, String... keywords) {
        List<ProductModel> products = !allProducts.isEmpty()
                ? allProducts
                : DataCache.getInstance().getProducts();
        if (products == null || products.isEmpty()) return null;

        if (!ProductSearchHelper.search(products, title).products.isEmpty()) {
            return title;
        }
        if (keywords != null) {
            for (String kw : keywords) {
                if (kw != null && !kw.trim().isEmpty()
                        && !ProductSearchHelper.search(products, kw).products.isEmpty()) {
                    return kw;
                }
            }
        }
        return null;
    }

    private void setupInlineCategorySearch() {
        if (binding == null || getContext() == null) return;

        Set<String> cartIds = new HashSet<>(DataCache.getInstance().getCartProductIds());
        Set<String> wishIds = new HashSet<>(DataCache.getInstance().getWishlistProductIds());
        catSearchAdapter = new ProductAdapter(
                requireContext(),
                new ArrayList<>(),
                false,
                cartIds,
                wishIds,
                sessionManager,
                this::updateCartBadge
        );
        binding.rvCatSearchResults.setLayoutManager(new GridLayoutManager(getContext(), 2));
        binding.rvCatSearchResults.setAdapter(catSearchAdapter);

        catSearchBackCallback = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackPressed() {
                clearCatSearch();
            }
        };
        if (getActivity() != null) {
            requireActivity().getOnBackPressedDispatcher().addCallback(getViewLifecycleOwner(), catSearchBackCallback);
        }

        binding.catSearchCard.setOnClickListener(v -> {
            binding.etCatSearch.requestFocus();
            InputMethodManager imm = (InputMethodManager) requireContext().getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.showSoftInput(binding.etCatSearch, 0);
            }
        });

        binding.etCatSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (binding == null) return;
                String query = s != null ? s.toString().trim() : "";
                if (query.isEmpty()) {
                    binding.ivCatSearchClear.setVisibility(View.GONE);
                    binding.catSearchResultsContainer.setVisibility(View.GONE);
                    if (catSearchBackCallback != null) catSearchBackCallback.setEnabled(false);
                } else {
                    binding.ivCatSearchClear.setVisibility(View.VISIBLE);
                    binding.catSearchResultsContainer.setVisibility(View.VISIBLE);
                    if (catSearchBackCallback != null) catSearchBackCallback.setEnabled(true);
                    performInlineCatSearch(query);
                }
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });

        binding.etCatSearch.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                String query = binding.etCatSearch.getText() != null ? binding.etCatSearch.getText().toString().trim() : "";
                if (!query.isEmpty()) {
                    performInlineCatSearch(query);
                }
                hideCatKeyboard();
                return true;
            }
            return false;
        });

        binding.ivCatSearchClear.setOnClickListener(v -> clearCatSearch());

        binding.ivCatSearchMic.setOnClickListener(v -> {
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
        });

        binding.tvCatSearchOpenFull.setOnClickListener(v -> {
            Intent intent = new Intent(getContext(), SearchActivity.class);
            if (binding.etCatSearch.getText() != null) {
                String query = binding.etCatSearch.getText().toString().trim();
                if (!query.isEmpty()) {
                    intent.putExtra("initial_query", query);
                }
            }
            startActivity(intent);
        });
    }

    private void performInlineCatSearch(String query) {
        if (binding == null || !isAdded() || getContext() == null) return;

        List<ProductModel> source = !allProducts.isEmpty()
                ? allProducts
                : DataCache.getInstance().getProducts();

        if ((source == null || source.isEmpty()) && !isCatSearchFetching) {
            fetchProducts();
        }

        ProductSearchHelper.SearchResult result = ProductSearchHelper.search(source, query);
        if (catSearchAdapter != null) {
            catSearchAdapter.updateProducts(result.products);
        }

        int count = result.products.size();
        if (count > 0) {
            binding.tvCatSearchHeader.setText(String.format(
                    Locale.getDefault(),
                    "%d matching & related items",
                    count
            ));
        } else {
            binding.tvCatSearchHeader.setText(String.format(Locale.getDefault(), "Results for \"%s\"", query));
        }

        renderCatSearchTags(result.relatedTags);

        boolean hasResults = !result.products.isEmpty();
        binding.rvCatSearchResults.setVisibility(hasResults ? View.VISIBLE : View.GONE);
        binding.catSearchEmpty.setVisibility(hasResults ? View.GONE : View.VISIBLE);
        if (!hasResults) {
            binding.tvCatSearchEmptyTitle.setText(String.format(Locale.getDefault(), "No products matching \"%s\"", query));
        }
    }

    private void renderCatSearchTags(List<String> tags) {
        if (binding == null || getContext() == null) return;
        binding.llCatSearchTags.removeAllViews();
        if (tags == null || tags.isEmpty()) {
            binding.hsvCatSearchTags.setVisibility(View.GONE);
            return;
        }

        binding.hsvCatSearchTags.setVisibility(View.VISIBLE);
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
                if (binding != null) {
                    binding.etCatSearch.setText(tag);
                    binding.etCatSearch.setSelection(tag.length());
                }
            });
            binding.llCatSearchTags.addView(pill);
        }
    }

    private void clearCatSearch() {
        if (binding == null) return;
        binding.etCatSearch.setText("");
        binding.etCatSearch.clearFocus();
        binding.ivCatSearchClear.setVisibility(View.GONE);
        binding.catSearchResultsContainer.setVisibility(View.GONE);
        if (catSearchBackCallback != null) catSearchBackCallback.setEnabled(false);
        hideCatKeyboard();
    }

    private void hideCatKeyboard() {
        if (!isAdded() || getContext() == null || binding == null) return;
        InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(binding.etCatSearch.getWindowToken(), 0);
        }
    }

    private void setupSwipeRefresh() {
        binding.swipeRefresh.setOnRefreshListener(() -> {
            fetchCategories();
            fetchProducts();
        });
        binding.swipeRefresh.setColorSchemeResources(R.color.brand_red);
    }

    private void fetchCategories() {
        String authHeader = "Bearer " + SupabaseClient.SUPABASE_ANON_KEY;
        SupabaseClient.getApiService().fetchCategories(
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                "*"
        ).enqueue(new Callback<List<CategoryModel>>() {
            @Override
            public void onResponse(@NonNull Call<List<CategoryModel>> call, @NonNull Response<List<CategoryModel>> response) {
                if (binding != null) binding.swipeRefresh.setRefreshing(false);
                if (binding == null || !isAdded()) return;
                if (response.isSuccessful() && response.body() != null) {
                    rawCategories.clear();
                    rawCategories.addAll(response.body());
                    DataCache.getInstance().setCategories(response.body());
                    rebuildCategorySections();
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<CategoryModel>> call, @NonNull Throwable t) {
                if (binding != null) binding.swipeRefresh.setRefreshing(false);
                if (getContext() != null && rawCategories.isEmpty()) {
                    Toast.makeText(getContext(), "Unable to refresh categories", Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    private void fetchProducts() {
        isCatSearchFetching = true;
        String authHeader = "Bearer " + SupabaseClient.SUPABASE_ANON_KEY;
        SupabaseClient.getApiService().fetchProducts(
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                "*"
        ).enqueue(new Callback<List<ProductModel>>() {
            @Override
            public void onResponse(@NonNull Call<List<ProductModel>> call, @NonNull Response<List<ProductModel>> response) {
                isCatSearchFetching = false;
                if (binding != null) binding.swipeRefresh.setRefreshing(false);
                if (binding == null || !isAdded()) return;
                if (response.isSuccessful() && response.body() != null) {
                    allProducts.clear();
                    allProducts.addAll(response.body());
                    DataCache.getInstance().setProducts(response.body());
                    if (binding.etCatSearch.getText() != null) {
                        String q = binding.etCatSearch.getText().toString().trim();
                        if (!q.isEmpty()) performInlineCatSearch(q);
                    }
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<ProductModel>> call, @NonNull Throwable t) {
                isCatSearchFetching = false;
                if (binding != null) binding.swipeRefresh.setRefreshing(false);
            }
        });
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        autoSlideHandler.removeCallbacks(autoSlideRunnable);
        binding = null;
    }
}
