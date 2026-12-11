package com.amstudio.lightbasket;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.ActivityOptionsCompat;
import androidx.core.widget.NestedScrollView;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import com.amstudio.lightbasket.models.ProductModel;
import com.amstudio.lightbasket.models.CategoryModel;
import com.amstudio.lightbasket.api.SupabaseClient;
import com.amstudio.lightbasket.api.SessionManager;
import com.amstudio.lightbasket.models.WishlistModel;
import com.amstudio.lightbasket.utils.CartHelper;
import com.amstudio.lightbasket.utils.CartManager;
import com.amstudio.lightbasket.utils.DataCache;
import com.bumptech.glide.Glide;
import com.denzcoskun.imageslider.ImageSlider;
import com.denzcoskun.imageslider.constants.ScaleTypes;
import com.denzcoskun.imageslider.models.SlideModel;
import okhttp3.ResponseBody;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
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
    private SwipeRefreshLayout swipeRefresh;

    private List<ProductModel> allLoadedProducts = new ArrayList<>();
    private List<ProductModel> displayedProducts = new ArrayList<>();
    private int currentProductLimit = 10;
    private boolean isLoadingMore = false;
    private final Handler handler = new Handler(Looper.getMainLooper());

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
        swipeRefresh.setColorSchemeResources(R.color.primary_blue);

        // Load cached cart and wishlist IDs
        cartProductIds.clear();
        cartProductIds.addAll(DataCache.getInstance().getCartProductIds());
        wishlistProductIds.clear();
        wishlistProductIds.addAll(DataCache.getInstance().getWishlistProductIds());

        setupClickListeners(view);
        populateProfessionalHome(view);

        // Setup scroll pagination
        setupScrollPagination(view);

        // Load cached data first if available
        loadCachedData(view);

        // Background fetch or initial fetch
        setupImageSlider(view);
        fetchCartProductIds();
        fetchWishlistProductIds();
        fetchUserAddress(view);
    }

    private void setupScrollPagination(View view) {
        NestedScrollView nestedScrollView = view.findViewById(R.id.nested_scroll_view);
        ProgressBar pbLoadMore = view.findViewById(R.id.progress_load_more);

        if (nestedScrollView != null) {
            nestedScrollView.setOnScrollChangeListener((NestedScrollView.OnScrollChangeListener) (v, scrollX, scrollY, oldScrollX, oldScrollY) -> {
                if (v.getChildAt(0) != null) {
                    int diff = (v.getChildAt(0).getMeasuredHeight() - (v.getMeasuredHeight() + scrollY));
                    if (diff <= 400 && scrollY > oldScrollY) {
                        if (!isLoadingMore && allLoadedProducts != null && currentProductLimit < allLoadedProducts.size()) {
                            loadMoreProducts(pbLoadMore);
                        }
                    }
                }
            });
        }
    }

    private void loadMoreProducts(ProgressBar pbLoadMore) {
        if (isLoadingMore || allLoadedProducts == null || allLoadedProducts.isEmpty()) return;
        if (currentProductLimit >= allLoadedProducts.size()) return;

        isLoadingMore = true;
        if (pbLoadMore != null) pbLoadMore.setVisibility(View.VISIBLE);

        handler.postDelayed(() -> {
            if (!isAdded()) return;
            currentProductLimit = Math.min(currentProductLimit + 10, allLoadedProducts.size());
            displayedProducts.clear();
            displayedProducts.addAll(allLoadedProducts.subList(0, currentProductLimit));
            
            if (allProductsAdapter != null) {
                allProductsAdapter.updateProducts(displayedProducts);
            }

            if (pbLoadMore != null) pbLoadMore.setVisibility(View.GONE);
            isLoadingMore = false;
        }, 400);
    }

    private void updateProductListUI(List<ProductModel> products, View view) {
        allLoadedProducts = products != null ? new ArrayList<>(products) : new ArrayList<>();
        currentProductLimit = 10;
        displayedProducts.clear();
        if (!allLoadedProducts.isEmpty()) {
            displayedProducts.addAll(allLoadedProducts.subList(0, Math.min(currentProductLimit, allLoadedProducts.size())));
        }

        RecyclerView rvBest = view.findViewById(R.id.rv_best_selling);
        if (rvBest != null && getContext() != null) {
            rvBest.setVisibility(View.VISIBLE);
            if (allProductsAdapter == null) {
                allProductsAdapter = new ProductAdapter(getContext(), displayedProducts, false, 
                    cartProductIds, wishlistProductIds, sessionManager, () -> updateHomeCartBadge(cartProductIds.size()));
                rvBest.setAdapter(allProductsAdapter);
            } else {
                allProductsAdapter.updateProducts(displayedProducts);
            }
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

        setupImageSlider(getView());
        fetchCategoriesFromSupabase(getView());
        fetchProductsFromSupabase(getView());
        fetchCartProductIds();
        fetchWishlistProductIds();
        fetchUserAddress(getView());
    }

    @Override
    public void onResume() {
        super.onResume();
        if (getView() != null) {
            // Update sets from DataCache
            cartProductIds.clear();
            cartProductIds.addAll(DataCache.getInstance().getCartProductIds());
            wishlistProductIds.clear();
            wishlistProductIds.addAll(DataCache.getInstance().getWishlistProductIds());

            if (allProductsAdapter != null) {
                allProductsAdapter.updateCartAndWishlistSets(cartProductIds, wishlistProductIds);
            }
            updateHomeCartBadge(cartProductIds.size());
            fetchUserAddress(getView());
            fetchCartProductIds();
        }
    }

    private void fetchUserAddress(View view) {
        String userId = sessionManager.getUserId();
        if (userId.isEmpty()) return;

        String authHeader = "Bearer " + sessionManager.getToken();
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
                
                TextView tvAddress = view.findViewById(R.id.tv_delivery_address);
                TextView tvChange = view.findViewById(R.id.tv_change_address);
                if (tvAddress == null) return;

                if (response.isSuccessful() && response.body() != null && !response.body().isEmpty()) {
                    Object addressObj = response.body().get(0).get("address");
                    if (addressObj instanceof Map && !((Map<?, ?>) addressObj).isEmpty()) {
                        Map<String, Object> address = (Map<String, Object>) addressObj;
                        String city = (String) address.get("city");
                        String pincode = (String) address.get("pincode");
                        
                        if (city != null && pincode != null) {
                            tvAddress.setText(city + ", " + pincode);
                        } else if (pincode != null) {
                            tvAddress.setText(pincode);
                        } else {
                            tvAddress.setText("Add your address");
                        }
                        if (tvChange != null) tvChange.setText(getString(R.string.change));
                    } else {
                        tvAddress.setText("Add your address");
                        if (tvChange != null) tvChange.setText("Add");
                    }
                } else {
                    tvAddress.setText("Add your address");
                    if (tvChange != null) tvChange.setText("Add");
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<Map<String, Object>>> call, @NonNull Throwable t) {
                if (swipeRefresh != null) swipeRefresh.setRefreshing(false);
                if (!isAdded()) return;
                TextView tvAddress = view.findViewById(R.id.tv_delivery_address);
                TextView tvChange = view.findViewById(R.id.tv_change_address);
                if (tvAddress != null) {
                    tvAddress.setText("Add your address");
                }
                if (tvChange != null) tvChange.setText("Add");
            }
        });
    }

    private void populateProfessionalHome(View view) {
        // 1. Categories
        RecyclerView rvCat = view.findViewById(R.id.rv_home_categories);
        if (rvCat != null) {
            rvCat.setLayoutManager(new LinearLayoutManager(getContext(), LinearLayoutManager.HORIZONTAL, false));
        }

        // 2. Explore Products Grid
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
        if (getView() == null) return;
        TextView badge = getView().findViewById(R.id.tv_home_cart_badge);
        if (badge != null) {
            if (count > 0) {
                badge.setText(String.valueOf(count));
                badge.setVisibility(View.VISIBLE);
            } else {
                badge.setVisibility(View.GONE);
            }
        }
    }

    private void setupImageSlider(View view) {
        ImageSlider imageSlider = view.findViewById(R.id.home_image_slider);
        if (imageSlider == null) return;

        if (DataCache.getInstance().hasBanners()) {
            ArrayList<SlideModel> imageList = new ArrayList<>();
            for (Map<String, Object> map : DataCache.getInstance().getBanners()) {
                Object url = map.get("image_url");
                if (url != null) {
                    imageList.add(new SlideModel(String.valueOf(url), ScaleTypes.FIT));
                }
            }
            if (!imageList.isEmpty()) {
                imageSlider.setImageList(imageList, ScaleTypes.FIT);
                return;
            }
        }

        String authHeader = "Bearer " + SupabaseClient.SUPABASE_ANON_KEY;
        SupabaseClient.getApiService().fetchData(
                "banners",
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                "*"
        ).enqueue(new Callback<List<Map<String, Object>>>() {
            @Override
            public void onResponse(@NonNull Call<List<Map<String, Object>>> call, @NonNull Response<List<Map<String, Object>>> response) {
                if (!isAdded()) return;
                if (response.isSuccessful() && response.body() != null && !response.body().isEmpty()) {
                    DataCache.getInstance().setBanners(response.body());
                    ArrayList<SlideModel> imageList = new ArrayList<>();
                    for (Map<String, Object> map : response.body()) {
                        Object url = map.get("image_url");
                        if (url != null) {
                            imageList.add(new SlideModel(String.valueOf(url), ScaleTypes.FIT));
                        }
                    }
                    if (!imageList.isEmpty()) {
                        imageSlider.setImageList(imageList, ScaleTypes.FIT);
                    }
                } else {
                    showDefaultBanners(imageSlider);
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<Map<String, Object>>> call, @NonNull Throwable t) {
                if (swipeRefresh != null) swipeRefresh.setRefreshing(false);
                if (!isAdded()) return;
                showDefaultBanners(imageSlider);
            }
        });
    }

    private void showDefaultBanners(ImageSlider imageSlider) {
        ArrayList<SlideModel> imageList = new ArrayList<>();
        imageList.add(new SlideModel("https://img.freepik.com/free-vector/shopping-day-banner-with-realistic-bags-shopping-cart-gifts-boxes_1361-2983.jpg", ScaleTypes.FIT));
        imageList.add(new SlideModel("https://img.freepik.com/free-vector/flat-shopping-background-with-sales_23-2149363065.jpg", ScaleTypes.FIT));
        imageList.add(new SlideModel("https://img.freepik.com/free-vector/gradient-sale-background_23-2148817454.jpg", ScaleTypes.FIT));
        imageSlider.setImageList(imageList, ScaleTypes.FIT);
    }

    private void fetchProductsFromSupabase(View view) {
        String authHeader = "Bearer " + SupabaseClient.SUPABASE_ANON_KEY;
        ShimmerFrameLayout shimmer = view.findViewById(R.id.shimmer_best_selling);
        
        SupabaseClient.getApiService().fetchProducts(
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                "*"
        ).enqueue(new Callback<List<ProductModel>>() {
            @Override
            public void onResponse(Call<List<ProductModel>> call, Response<List<ProductModel>> response) {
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

    private void setupClickListeners(View view) {
        View searchCard = view.findViewById(R.id.home_search_card);
        searchCard.setOnClickListener(v -> {
            Intent intent = new Intent(getContext(), SearchActivity.class);
            if (getActivity() != null) {
                ActivityOptionsCompat options = ActivityOptionsCompat.makeSceneTransitionAnimation(
                        getActivity(), searchCard, "search_bar_transition");
                startActivity(intent, options.toBundle());
            } else {
                startActivity(intent);
            }
        });

        EditText etHomeSearch = view.findViewById(R.id.et_home_search);
        if (etHomeSearch != null) {
            etHomeSearch.setFocusable(false);
            etHomeSearch.setClickable(true);
            etHomeSearch.setOnClickListener(v -> view.findViewById(R.id.home_search_card).performClick());
        }

        view.findViewById(R.id.home_cart_container).setOnClickListener(v -> {
            startActivity(new Intent(getContext(), CartActivity.class));
        });

        view.findViewById(R.id.tv_view_all_best).setOnClickListener(v -> {
            Intent intent = new Intent(getContext(), ProductListActivity.class);
            intent.putExtra("title", "Explore Product");
            startActivity(intent);
        });

        view.findViewById(R.id.tv_change_address).setOnClickListener(v -> {
            startActivity(new Intent(getContext(), AddAddressActivity.class));
        });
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
