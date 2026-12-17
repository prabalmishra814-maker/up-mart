package com.amstudio.upmart;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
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
import com.amstudio.upmart.api.SessionManager;
import com.amstudio.upmart.api.SupabaseClient;
import com.amstudio.upmart.databinding.FragmentCategoryBinding;
import com.amstudio.upmart.models.CategoryModel;
import com.amstudio.upmart.models.ProductModel;
import com.amstudio.upmart.models.SubCategoryModel;
import com.amstudio.upmart.utils.CarouselZoomHelper;
import com.amstudio.upmart.utils.DataCache;
import com.amstudio.upmart.utils.ProductSearchHelper;
import com.bumptech.glide.Glide;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class CategoryFragment extends Fragment {

    private FragmentCategoryBinding binding;
    private SidebarAdapter sidebarAdapter;
    private CategoryAdapter subCategoryAdapter;
    private ProductAdapter topPicksAdapter;
    private ProductAdapter catSearchAdapter;
    private final List<CategoryModel> sidebarCategories = new ArrayList<>();
    private final List<CategoryModel> rawCategories = new ArrayList<>();
    private final List<ProductModel> allProducts = new ArrayList<>();
    private SessionManager sessionManager;
    private CategoryModel currentSelectedCategory;
    private boolean dealsMode = false;
    private OnBackPressedCallback catSearchBackCallback;
    private boolean isCatSearchFetching = false;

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
        setupModeToggle();
        setupRecyclerViews();
        setupBannerAndLinks();
        setupSwipeRefresh();
        updateCartBadge();

        if (DataCache.getInstance().hasCategories()) {
            rawCategories.clear();
            rawCategories.addAll(DataCache.getInstance().getCategories());
            rebuildSidebarList();
        } else {
            fetchCategories();
        }

        if (DataCache.getInstance().hasProducts()) {
            allProducts.clear();
            allProducts.addAll(DataCache.getInstance().getProducts());
            refreshTopPicks();
        } else {
            fetchProductsForTopPicks();
        }

        bindHeroBannerImage();
    }

    @Override
    public void onResume() {
        super.onResume();
        updateCartBadge();
        syncAdapterCartAndWishlist();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (hidden) {
            if (catSearchBackCallback != null) {
                catSearchBackCallback.setEnabled(false);
            }
            hideCatKeyboard();
        } else {
            updateCartBadge();
            syncAdapterCartAndWishlist();
            if (catSearchBackCallback != null && binding != null) {
                catSearchBackCallback.setEnabled(binding.catSearchResultsContainer.getVisibility() == View.VISIBLE);
            }
        }
    }

    private void syncAdapterCartAndWishlist() {
        Set<String> cartIds = DataCache.getInstance().getCartProductIds();
        Set<String> wishIds = DataCache.getInstance().getWishlistProductIds();
        if (topPicksAdapter != null) {
            topPicksAdapter.updateCartAndWishlistSets(cartIds, wishIds);
        }
        if (catSearchAdapter != null) {
            catSearchAdapter.updateCartAndWishlistSets(cartIds, wishIds);
        }
    }

    private void setupHeaderActions() {
        binding.btnCatBack.setOnClickListener(v -> {
            if (getActivity() instanceof HomeActivity) {
                ((HomeActivity) getActivity()).switchToHome();
            }
        });

        setupInlineCategorySearch();

        binding.catWishlistContainer.setOnClickListener(v ->
                startActivity(new Intent(getContext(), WishlistActivity.class)));

        binding.catCartContainer.setOnClickListener(v ->
                startActivity(new Intent(getContext(), CartActivity.class)));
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

        List<ProductModel> rawSource = !allProducts.isEmpty()
                ? allProducts
                : DataCache.getInstance().getProducts();

        if ((rawSource == null || rawSource.isEmpty()) && !isCatSearchFetching) {
            fetchProductsForTopPicks();
        }

        final List<ProductModel> source;
        if (dealsMode && rawSource != null) {
            List<ProductModel> foodOnlySource = new ArrayList<>();
            for (ProductModel p : rawSource) {
                if (ProductSearchHelper.isFoodProduct(p)) {
                    foodOnlySource.add(p);
                }
            }
            source = foodOnlySource;
        } else {
            source = rawSource;
        }

        ProductSearchHelper.SearchResult result = ProductSearchHelper.search(source, query);
        if (catSearchAdapter != null) {
            catSearchAdapter.updateProducts(result.products);
        }

        int count = result.products.size();
        if (count > 0) {
            binding.tvCatSearchHeader.setText(String.format(
                    Locale.getDefault(),
                    dealsMode ? "%d food & taste matches" : "%d matching & related items",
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

    private void setupModeToggle() {
        binding.btnModeAll.setOnClickListener(v -> {
            if (!dealsMode) return;
            dealsMode = false;
            updateModeToggleUI();
            rebuildSidebarList();
            refreshTopPicks();
            reapplyInlineSearchIfVisible();
        });

        binding.btnModeDeals.setOnClickListener(v -> {
            if (dealsMode) return;
            dealsMode = true;
            updateModeToggleUI();
            rebuildSidebarList();
            refreshTopPicks();
            reapplyInlineSearchIfVisible();
        });
        updateModeToggleUI();
    }

    private void reapplyInlineSearchIfVisible() {
        if (binding == null) return;
        if (binding.catSearchResultsContainer.getVisibility() == View.VISIBLE
                && binding.etCatSearch.getText() != null) {
            String query = binding.etCatSearch.getText().toString().trim();
            if (!query.isEmpty()) {
                performInlineCatSearch(query);
            }
        }
    }

    private void updateModeToggleUI() {
        if (binding == null || getContext() == null) return;
        int white = ContextCompat.getColor(getContext(), R.color.white);
        int darkGray = Color.parseColor("#374151");

        if (!dealsMode) {
            binding.btnModeAll.setBackgroundResource(R.drawable.bg_red_button);
            binding.ivModeAll.setColorFilter(white);
            binding.tvModeAll.setTextColor(white);

            binding.btnModeDeals.setBackgroundColor(Color.TRANSPARENT);
            binding.ivModeDeals.setColorFilter(darkGray);
            binding.tvModeDeals.setTextColor(darkGray);

            binding.tvTopPicksTitle.setText("Top Picks");
            binding.tvCatOffersTitle.setText("Flat 50% OFF");
            binding.tvCatOffersSubtitle.setText("On Top Rated & Daily Deals");
        } else {
            binding.btnModeDeals.setBackgroundResource(R.drawable.bg_red_button);
            binding.ivModeDeals.setColorFilter(white);
            binding.tvModeDeals.setTextColor(white);

            binding.btnModeAll.setBackgroundColor(Color.TRANSPARENT);
            binding.ivModeAll.setColorFilter(darkGray);
            binding.tvModeAll.setTextColor(darkGray);

            binding.tvTopPicksTitle.setText("Fast Food & Eatables");
            binding.tvCatOffersTitle.setText("Taste You Love");
            binding.tvCatOffersSubtitle.setText("On Fast Food, Snacks & Eatables");
        }
    }

    private void setupBannerAndLinks() {
        View.OnClickListener openSelectedCategory = v -> {
            Intent intent = new Intent(getContext(), ProductListActivity.class);
            if (currentSelectedCategory != null && currentSelectedCategory.getId() != -1) {
                intent.putExtra("category", currentSelectedCategory.getCategoryName());
                intent.putExtra("title", currentSelectedCategory.getCategoryName());
            } else {
                intent.putExtra("title", dealsMode ? "Fast Food & Taste" : "All Products");
            }
            if (dealsMode) {
                intent.putExtra("food_only", true);
            }
            startActivity(intent);
        };

        View.OnClickListener openBestOffers = v -> {
            Intent intent = new Intent(getContext(), ProductListActivity.class);
            if (dealsMode) {
                intent.putExtra("title", "Taste You Love & Food Offers");
                intent.putExtra("food_only", true);
                intent.putExtra("offers_only", true);
            } else {
                intent.putExtra("title", "Best Offers");
                intent.putExtra("offers_only", true);
            }
            startActivity(intent);
        };

        binding.cardCatHeroBanner.setOnClickListener(openSelectedCategory);
        binding.tvCatSeeAll.setOnClickListener(openSelectedCategory);
        binding.tvTopPicksSeeAll.setOnClickListener(openSelectedCategory);
        binding.tvBestOffersSeeAll.setOnClickListener(openBestOffers);
        binding.cardCatBestOffers.setOnClickListener(openBestOffers);
    }

    private void bindHeroBannerImage() {
        if (binding == null) return;
        if (DataCache.getInstance().hasBanners()) {
            List<java.util.Map<String, Object>> banners = DataCache.getInstance().getBanners();
            if (!banners.isEmpty() && banners.get(0).get("image_url") != null) {
                Glide.with(this)
                        .load(String.valueOf(banners.get(0).get("image_url")))
                        .placeholder(R.drawable.ic_upmart_logo)
                        .error(R.drawable.ic_upmart_logo)
                        .centerCrop()
                        .into(binding.ivCatBannerThumb);
                return;
            }
        }
        if (!allProducts.isEmpty() && allProducts.get(0).getProductImage() != null) {
            Glide.with(this)
                    .load(allProducts.get(0).getProductImage())
                    .placeholder(R.drawable.ic_upmart_logo)
                    .centerCrop()
                    .into(binding.ivCatBannerThumb);
        }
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

    private void setupSwipeRefresh() {
        binding.swipeRefresh.setOnRefreshListener(() -> {
            fetchCategories();
            fetchProductsForTopPicks();
        });
        binding.swipeRefresh.setColorSchemeResources(R.color.brand_red);
    }

    private void setupRecyclerViews() {
        sidebarAdapter = new SidebarAdapter(sidebarCategories, position -> {
            if (position >= 0 && position < sidebarCategories.size()) {
                onCategorySelected(sidebarCategories.get(position));
            }
        });
        binding.rvSidebar.setLayoutManager(new LinearLayoutManager(getContext()));
        binding.rvSidebar.setAdapter(sidebarAdapter);

        subCategoryAdapter = new CategoryAdapter(new ArrayList<>());
        binding.rvCategories.setLayoutManager(new GridLayoutManager(getContext(), 3));
        binding.rvCategories.setAdapter(subCategoryAdapter);

        Set<String> cartIds = new HashSet<>(DataCache.getInstance().getCartProductIds());
        Set<String> wishIds = new HashSet<>(DataCache.getInstance().getWishlistProductIds());
        topPicksAdapter = new ProductAdapter(
                requireContext(),
                new ArrayList<>(),
                true,
                ProductAdapter.LAYOUT_TOP_PICK,
                cartIds,
                wishIds,
                sessionManager,
                this::updateCartBadge
        );
        binding.rvCatTopPicks.setLayoutManager(new LinearLayoutManager(getContext(), LinearLayoutManager.HORIZONTAL, false));
        binding.rvCatTopPicks.setAdapter(topPicksAdapter);
        CarouselZoomHelper.attach(binding.rvCatTopPicks, 178, 1.06f, 0.85f, 0.84f, true);
    }

    private boolean isFoodCategoryEntry(CategoryModel cat) {
        if (cat == null || cat.getCategoryName() == null) return false;
        String name = cat.getCategoryName().trim();
        if (ProductSearchHelper.isNonFoodText(name)) return false;
        if (ProductSearchHelper.isFoodCategory(name)) return true;
        for (ProductModel p : allProducts) {
            if (p.getCategory() != null && p.getCategory().trim().equalsIgnoreCase(name)
                    && ProductSearchHelper.isFoodProduct(p)) {
                return true;
            }
        }
        return false;
    }

    private List<CategoryModel> getActiveCategories() {
        if (!dealsMode) {
            return new ArrayList<>(rawCategories);
        }
        List<CategoryModel> foodCats = new ArrayList<>();
        for (CategoryModel cat : rawCategories) {
            if (isFoodCategoryEntry(cat)) {
                foodCats.add(cat);
            }
        }
        foodCats.sort((a, b) -> Integer.compare(
                ProductSearchHelper.getFoodPriority(b.getCategoryName()),
                ProductSearchHelper.getFoodPriority(a.getCategoryName())
        ));
        return foodCats;
    }

    private List<SubCategoryModel> filterAndSortSubCategoriesForMode(List<SubCategoryModel> source) {
        if (source == null) return new ArrayList<>();
        if (!dealsMode) return new ArrayList<>(source);
        List<SubCategoryModel> filtered = new ArrayList<>();
        for (SubCategoryModel sub : source) {
            if (sub != null && !ProductSearchHelper.isNonFoodText(sub.getSubCategoryName())) {
                filtered.add(sub);
            }
        }
        filtered.sort((a, b) -> Integer.compare(
                ProductSearchHelper.getFoodPriority(b.getSubCategoryName()),
                ProductSearchHelper.getFoodPriority(a.getSubCategoryName())
        ));
        return filtered;
    }

    private void rebuildSidebarList() {
        sidebarCategories.clear();

        CategoryModel allTab = new CategoryModel();
        allTab.setId(-1);
        allTab.setCategoryName(dealsMode ? "All Food" : "All");
        sidebarCategories.add(allTab);

        sidebarCategories.addAll(getActiveCategories());
        sidebarAdapter.setSelectedPosition(0);
        sidebarAdapter.notifyDataSetChanged();

        onCategorySelected(allTab);
    }

    private void onCategorySelected(CategoryModel selected) {
        currentSelectedCategory = selected;
        if (selected.getId() == -1) {
            updateSectionLabel(dealsMode ? "Fast Food & Taste You Love" : "Popular Categories");
            binding.tvCatBannerTitle.setText(dealsMode ? "Fast Food &\nTaste You Love" : "Trending\nPicks For You");
            loadAllPopularSubCategories();
        } else {
            updateSectionLabel("Popular " + selected.getCategoryName());
            binding.tvCatBannerTitle.setText(selected.getCategoryName() + "\nFresh & Fast");
            fetchSubCategories(selected.getId(), selected.getCategoryName());
        }
        refreshTopPicks();
    }

    private void loadAllPopularSubCategories() {
        List<CategoryModel> activeCategories = getActiveCategories();
        List<SubCategoryModel> combined = new ArrayList<>();
        List<CategoryModel> missing = new ArrayList<>();

        for (CategoryModel cat : activeCategories) {
            if (DataCache.getInstance().hasSubCategories(cat.getId())) {
                combined.addAll(DataCache.getInstance().getSubCategories(cat.getId()));
            } else {
                missing.add(cat);
            }
        }

        if (!combined.isEmpty()) {
            subCategoryAdapter.updateData(filterAndSortSubCategoriesForMode(combined));
        } else {
            // Fallback to displaying top-level categories as tiles until subcategories load
            List<SubCategoryModel> catFallback = new ArrayList<>();
            for (CategoryModel cat : activeCategories) {
                SubCategoryModel m = new SubCategoryModel();
                m.setId(cat.getId());
                m.setCategoryId(cat.getId());
                m.setSubCategoryName(cat.getCategoryName());
                m.setSubCategoryImage(cat.getCategoryImage());
                catFallback.add(m);
            }
            subCategoryAdapter.updateData(filterAndSortSubCategoriesForMode(catFallback));
        }

        for (CategoryModel cat : missing) {
            prefetchSubCategory(cat.getId());
        }
    }

    private void prefetchSubCategory(int categoryId) {
        String authHeader = "Bearer " + SupabaseClient.SUPABASE_ANON_KEY;
        SupabaseClient.getApiService().fetchSubCategories(
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                "eq." + categoryId,
                "*"
        ).enqueue(new Callback<List<SubCategoryModel>>() {
            @Override
            public void onResponse(@NonNull Call<List<SubCategoryModel>> call, @NonNull Response<List<SubCategoryModel>> response) {
                if (binding == null || !isAdded()) return;
                if (response.isSuccessful() && response.body() != null) {
                    DataCache.getInstance().setSubCategories(categoryId, response.body());
                    if (currentSelectedCategory != null && currentSelectedCategory.getId() == -1) {
                        List<SubCategoryModel> allSubs = new ArrayList<>();
                        for (CategoryModel cat : getActiveCategories()) {
                            if (DataCache.getInstance().hasSubCategories(cat.getId())) {
                                allSubs.addAll(DataCache.getInstance().getSubCategories(cat.getId()));
                            }
                        }
                        if (!allSubs.isEmpty()) {
                            subCategoryAdapter.updateData(filterAndSortSubCategoriesForMode(allSubs));
                        }
                    }
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<SubCategoryModel>> call, @NonNull Throwable t) {}
        });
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
                    rebuildSidebarList();
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<CategoryModel>> call, @NonNull Throwable t) {
                if (binding != null) binding.swipeRefresh.setRefreshing(false);
                if (getContext() != null) {
                    Toast.makeText(getContext(), "Something went wrong. Please contact the developer.", Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    private void fetchSubCategories(int categoryId, String fallbackCategoryName) {
        if (DataCache.getInstance().hasSubCategories(categoryId)) {
            List<SubCategoryModel> filtered = filterAndSortSubCategoriesForMode(
                    DataCache.getInstance().getSubCategories(categoryId)
            );
            if (!filtered.isEmpty()) {
                subCategoryAdapter.updateData(filtered);
            } else {
                showCategoryTileFallback(categoryId, fallbackCategoryName);
            }
            return;
        }

        String authHeader = "Bearer " + SupabaseClient.SUPABASE_ANON_KEY;
        SupabaseClient.getApiService().fetchSubCategories(
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                "eq." + categoryId,
                "*"
        ).enqueue(new Callback<List<SubCategoryModel>>() {
            @Override
            public void onResponse(@NonNull Call<List<SubCategoryModel>> call, @NonNull Response<List<SubCategoryModel>> response) {
                if (binding == null || !isAdded()) return;
                if (response.isSuccessful() && response.body() != null && !response.body().isEmpty()) {
                    DataCache.getInstance().setSubCategories(categoryId, response.body());
                    List<SubCategoryModel> filtered = filterAndSortSubCategoriesForMode(response.body());
                    if (!filtered.isEmpty()) {
                        subCategoryAdapter.updateData(filtered);
                    } else {
                        showCategoryTileFallback(categoryId, fallbackCategoryName);
                    }
                } else {
                    showCategoryTileFallback(categoryId, fallbackCategoryName);
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<SubCategoryModel>> call, @NonNull Throwable t) {
                if (binding != null) showCategoryTileFallback(categoryId, fallbackCategoryName);
            }
        });
    }

    private void showCategoryTileFallback(int categoryId, String catName) {
        List<SubCategoryModel> fallback = new ArrayList<>();
        if (currentSelectedCategory != null && currentSelectedCategory.getId() == categoryId) {
            SubCategoryModel m = new SubCategoryModel();
            m.setId(categoryId);
            m.setCategoryId(categoryId);
            m.setSubCategoryName(catName);
            m.setSubCategoryImage(currentSelectedCategory.getCategoryImage());
            fallback.add(m);
        }
        subCategoryAdapter.updateData(fallback);
    }

    private void fetchProductsForTopPicks() {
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
                    if (dealsMode && getActiveCategories().size() != Math.max(0, sidebarCategories.size() - 1)) {
                        rebuildSidebarList();
                    }
                    refreshTopPicks();
                    bindHeroBannerImage();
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

    private void refreshTopPicks() {
        if (binding == null || topPicksAdapter == null) return;
        List<ProductModel> picks = new ArrayList<>();
        boolean filterCat = currentSelectedCategory != null && currentSelectedCategory.getId() != -1;
        String targetCat = filterCat ? currentSelectedCategory.getCategoryName().trim() : "";

        if (dealsMode) {
            for (ProductModel p : allProducts) {
                if (filterCat && (p.getCategory() == null || !p.getCategory().trim().equalsIgnoreCase(targetCat))) {
                    continue;
                }
                if (!ProductSearchHelper.isFoodProduct(p)) {
                    continue;
                }
                picks.add(p);
            }
            picks.sort((a, b) -> {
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
            if (picks.size() > 60) {
                picks = new ArrayList<>(picks.subList(0, 60));
            }
        } else {
            for (ProductModel p : allProducts) {
                if (filterCat && (p.getCategory() == null || !p.getCategory().trim().equalsIgnoreCase(targetCat))) {
                    continue;
                }
                picks.add(p);
                if (picks.size() >= 10) break;
            }
        }

        if (picks.isEmpty()) {
            binding.layoutTopPicksHeader.setVisibility(View.GONE);
            binding.rvCatTopPicks.setVisibility(View.GONE);
        } else {
            binding.layoutTopPicksHeader.setVisibility(View.VISIBLE);
            binding.rvCatTopPicks.setVisibility(View.VISIBLE);
            topPicksAdapter.updateProducts(picks);
            CarouselZoomHelper.refresh(binding.rvCatTopPicks, true);
        }
    }

    private void updateSectionLabel(String title) {
        if (binding != null) {
            binding.tvSectionLabel.setText(title);
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
