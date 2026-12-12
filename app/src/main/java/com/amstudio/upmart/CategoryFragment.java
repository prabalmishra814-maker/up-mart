package com.amstudio.upmart;

import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.ActivityOptionsCompat;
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
import com.amstudio.upmart.utils.DataCache;
import com.amstudio.upmart.utils.PriceUtils;
import com.bumptech.glide.Glide;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class CategoryFragment extends Fragment {

    private FragmentCategoryBinding binding;
    private SidebarAdapter sidebarAdapter;
    private CategoryAdapter subCategoryAdapter;
    private ProductAdapter topPicksAdapter;
    private final List<CategoryModel> sidebarCategories = new ArrayList<>();
    private final List<CategoryModel> rawCategories = new ArrayList<>();
    private final List<ProductModel> allProducts = new ArrayList<>();
    private SessionManager sessionManager;
    private CategoryModel currentSelectedCategory;
    private boolean dealsMode = false;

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
        if (topPicksAdapter != null) {
            topPicksAdapter.updateCartAndWishlistSets(
                    DataCache.getInstance().getCartProductIds(),
                    DataCache.getInstance().getWishlistProductIds()
            );
        }
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden) {
            updateCartBadge();
            if (topPicksAdapter != null) {
                topPicksAdapter.updateCartAndWishlistSets(
                        DataCache.getInstance().getCartProductIds(),
                        DataCache.getInstance().getWishlistProductIds()
                );
            }
        }
    }

    private void setupHeaderActions() {
        binding.btnCatBack.setOnClickListener(v -> {
            if (getActivity() instanceof HomeActivity) {
                ((HomeActivity) getActivity()).switchToHome();
            }
        });

        binding.catSearchCard.setOnClickListener(v -> {
            Intent intent = new Intent(getContext(), SearchActivity.class);
            if (getActivity() != null) {
                ActivityOptionsCompat options = ActivityOptionsCompat.makeSceneTransitionAnimation(
                        getActivity(), binding.catSearchCard, "search_bar_transition");
                startActivity(intent, options.toBundle());
            } else {
                startActivity(intent);
            }
        });

        binding.catWishlistContainer.setOnClickListener(v ->
                startActivity(new Intent(getContext(), WishlistActivity.class)));

        binding.catCartContainer.setOnClickListener(v ->
                startActivity(new Intent(getContext(), CartActivity.class)));
    }

    private void setupModeToggle() {
        binding.btnModeAll.setOnClickListener(v -> {
            if (!dealsMode) return;
            dealsMode = false;
            updateModeToggleUI();
            rebuildSidebarList();
            refreshTopPicks();
        });

        binding.btnModeDeals.setOnClickListener(v -> {
            if (dealsMode) return;
            dealsMode = true;
            updateModeToggleUI();
            rebuildSidebarList();
            refreshTopPicks();
        });
        updateModeToggleUI();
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
        } else {
            binding.btnModeDeals.setBackgroundResource(R.drawable.bg_red_button);
            binding.ivModeDeals.setColorFilter(white);
            binding.tvModeDeals.setTextColor(white);

            binding.btnModeAll.setBackgroundColor(Color.TRANSPARENT);
            binding.ivModeAll.setColorFilter(darkGray);
            binding.tvModeAll.setTextColor(darkGray);
        }
    }

    private void setupBannerAndLinks() {
        View.OnClickListener openSelectedCategory = v -> {
            Intent intent = new Intent(getContext(), ProductListActivity.class);
            if (currentSelectedCategory != null && currentSelectedCategory.getId() != -1) {
                intent.putExtra("category", currentSelectedCategory.getCategoryName());
                intent.putExtra("title", currentSelectedCategory.getCategoryName());
            } else {
                intent.putExtra("title", dealsMode ? "Deals & Daily" : "All Products");
                if (dealsMode) intent.putExtra("offers_only", true);
            }
            startActivity(intent);
        };

        View.OnClickListener openBestOffers = v -> {
            Intent intent = new Intent(getContext(), ProductListActivity.class);
            intent.putExtra("title", "Best Offers");
            intent.putExtra("offers_only", true);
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
    }

    private void rebuildSidebarList() {
        sidebarCategories.clear();

        CategoryModel allTab = new CategoryModel();
        allTab.setId(-1);
        allTab.setCategoryName("All");
        sidebarCategories.add(allTab);

        sidebarCategories.addAll(rawCategories);
        sidebarAdapter.setSelectedPosition(0);
        sidebarAdapter.notifyDataSetChanged();

        onCategorySelected(allTab);
    }

    private void onCategorySelected(CategoryModel selected) {
        currentSelectedCategory = selected;
        if (selected.getId() == -1) {
            updateSectionLabel(dealsMode ? "Popular Daily & Deals" : "Popular Categories");
            binding.tvCatBannerTitle.setText(dealsMode ? "Best Daily\nDeals & Savings" : "Trending\nPicks For You");
            loadAllPopularSubCategories();
        } else {
            updateSectionLabel("Popular " + selected.getCategoryName());
            binding.tvCatBannerTitle.setText(selected.getCategoryName() + "\nFresh & Fast");
            fetchSubCategories(selected.getId(), selected.getCategoryName());
        }
        refreshTopPicks();
    }

    private void loadAllPopularSubCategories() {
        List<SubCategoryModel> combined = new ArrayList<>();
        List<CategoryModel> missing = new ArrayList<>();

        for (CategoryModel cat : rawCategories) {
            if (DataCache.getInstance().hasSubCategories(cat.getId())) {
                combined.addAll(DataCache.getInstance().getSubCategories(cat.getId()));
            } else {
                missing.add(cat);
            }
        }

        if (!combined.isEmpty()) {
            subCategoryAdapter.updateData(combined);
        } else {
            // Fallback to displaying top-level categories as tiles until subcategories load
            List<SubCategoryModel> catFallback = new ArrayList<>();
            for (CategoryModel cat : rawCategories) {
                SubCategoryModel m = new SubCategoryModel();
                m.setId(cat.getId());
                m.setCategoryId(cat.getId());
                m.setSubCategoryName(cat.getCategoryName());
                m.setSubCategoryImage(cat.getCategoryImage());
                catFallback.add(m);
            }
            subCategoryAdapter.updateData(catFallback);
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
                        for (CategoryModel cat : rawCategories) {
                            if (DataCache.getInstance().hasSubCategories(cat.getId())) {
                                allSubs.addAll(DataCache.getInstance().getSubCategories(cat.getId()));
                            }
                        }
                        if (!allSubs.isEmpty()) {
                            subCategoryAdapter.updateData(allSubs);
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
            subCategoryAdapter.updateData(DataCache.getInstance().getSubCategories(categoryId));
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
                    subCategoryAdapter.updateData(response.body());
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
        String authHeader = "Bearer " + SupabaseClient.SUPABASE_ANON_KEY;
        SupabaseClient.getApiService().fetchProducts(
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                "*"
        ).enqueue(new Callback<List<ProductModel>>() {
            @Override
            public void onResponse(@NonNull Call<List<ProductModel>> call, @NonNull Response<List<ProductModel>> response) {
                if (binding != null) binding.swipeRefresh.setRefreshing(false);
                if (binding == null || !isAdded()) return;
                if (response.isSuccessful() && response.body() != null) {
                    allProducts.clear();
                    allProducts.addAll(response.body());
                    DataCache.getInstance().setProducts(response.body());
                    refreshTopPicks();
                    bindHeroBannerImage();
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<ProductModel>> call, @NonNull Throwable t) {
                if (binding != null) binding.swipeRefresh.setRefreshing(false);
            }
        });
    }

    private void refreshTopPicks() {
        if (binding == null || topPicksAdapter == null) return;
        List<ProductModel> picks = new ArrayList<>();
        boolean filterCat = currentSelectedCategory != null && currentSelectedCategory.getId() != -1;
        String targetCat = filterCat ? currentSelectedCategory.getCategoryName() : "";

        for (ProductModel p : allProducts) {
            if (filterCat && (p.getCategory() == null || !p.getCategory().equalsIgnoreCase(targetCat))) {
                continue;
            }
            if (dealsMode) {
                double s = PriceUtils.parsePrice(p.getEffectiveSellingPrice());
                double m = PriceUtils.parsePrice(p.getEffectiveMrp());
                if (!(m > s && m > 0)) continue;
            }
            picks.add(p);
            if (picks.size() >= 10) break;
        }

        if (picks.isEmpty() && !allProducts.isEmpty()) {
            for (ProductModel p : allProducts) {
                if (filterCat && (p.getCategory() == null || !p.getCategory().equalsIgnoreCase(targetCat))) {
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
