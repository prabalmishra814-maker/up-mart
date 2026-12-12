package com.amstudio.upmart;

import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.amstudio.upmart.api.SessionManager;
import com.amstudio.upmart.api.SupabaseClient;
import com.amstudio.upmart.models.ProductModel;
import com.amstudio.upmart.models.WishlistModel;
import com.amstudio.upmart.utils.CartHelper;
import com.amstudio.upmart.utils.DataCache;
import com.facebook.shimmer.ShimmerFrameLayout;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class WishlistActivity extends AppCompatActivity implements WishlistAdapter.OnWishlistInteractionListener {

    private RecyclerView rvWishlist;
    private View layoutEmpty;
    private TextView tvWishlistSubtitle;
    private TextView tvCartBadge;
    private WishlistAdapter adapter;
    private final List<ProductModel> wishlistList = new ArrayList<>();
    private SessionManager sessionManager;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(
                this,
                SystemBarStyle.dark(Color.TRANSPARENT),
                SystemBarStyle.light(Color.WHITE, Color.WHITE)
        );
        setContentView(R.layout.activity_wishlist);
        setupRedStatusBar();

        sessionManager = new SessionManager(this);
        initViews();
        setupRecyclerView();
        fetchWishlist();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateCartBadge();
    }

    private void setupRedStatusBar() {
        int red = ContextCompat.getColor(this, R.color.brand_red);
        View statusBarBg = findViewById(R.id.status_bar_bg);
        View root = findViewById(R.id.wishlist_root);
        if (root != null) {
            ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
                Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
                if (statusBarBg != null) {
                    ViewGroup.LayoutParams params = statusBarBg.getLayoutParams();
                    params.height = systemBars.top;
                    statusBarBg.setLayoutParams(params);
                }
                v.setPadding(systemBars.left, 0, systemBars.right, systemBars.bottom);
                return WindowInsetsCompat.CONSUMED;
            });
        }
        if (getWindow() != null) {
            getWindow().setStatusBarColor(red);
            getWindow().setNavigationBarColor(Color.WHITE);
            WindowInsetsControllerCompat controller =
                    new WindowInsetsControllerCompat(getWindow(), getWindow().getDecorView());
            controller.setAppearanceLightStatusBars(false);
            controller.setAppearanceLightNavigationBars(true);
        }
    }

    private void initViews() {
        rvWishlist = findViewById(R.id.rvWishlist);
        layoutEmpty = findViewById(R.id.layoutEmpty);
        tvWishlistSubtitle = findViewById(R.id.tv_wishlist_subtitle);
        tvCartBadge = findViewById(R.id.tv_wishlist_cart_badge);

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnCart).setOnClickListener(v -> {
            startActivity(new Intent(this, CartActivity.class));
        });
        findViewById(R.id.btnContinueShopping).setOnClickListener(v -> finish());

        updateCartBadge();
    }

    private void updateCartBadge() {
        if (tvCartBadge == null) return;
        int count = DataCache.getInstance().getCartProductIds().size();
        if (count > 0) {
            tvCartBadge.setText(String.valueOf(count));
            tvCartBadge.setVisibility(View.VISIBLE);
        } else {
            tvCartBadge.setVisibility(View.GONE);
        }
    }

    private void setupRecyclerView() {
        adapter = new WishlistAdapter(wishlistList, this);
        rvWishlist.setLayoutManager(new GridLayoutManager(this, 2));
        rvWishlist.setAdapter(adapter);
    }

    private void fetchWishlist() {
        String userId = sessionManager.getUserId();
        ShimmerFrameLayout shimmer = findViewById(R.id.shimmer_wishlist);

        if (userId.isEmpty()) {
            if (shimmer != null) {
                shimmer.stopShimmer();
                shimmer.setVisibility(View.GONE);
            }
            updateUI();
            return;
        }

        String userToken = sessionManager.getToken();
        String authHeader = "Bearer " + (userToken != null && !userToken.isEmpty() ? userToken : SupabaseClient.SUPABASE_ANON_KEY);

        SupabaseClient.getApiService().fetchWishlist(
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                "eq." + userId,
                "*"
        ).enqueue(new Callback<List<WishlistModel>>() {
            @Override
            public void onResponse(@NonNull Call<List<WishlistModel>> call, @NonNull Response<List<WishlistModel>> response) {
                if (shimmer != null) {
                    shimmer.stopShimmer();
                    shimmer.setVisibility(View.GONE);
                }

                if (response.isSuccessful() && response.body() != null) {
                    wishlistList.clear();
                    for (WishlistModel item : response.body()) {
                        ProductModel p = new ProductModel();
                        p.setProductId(item.getProductId());
                        p.setProductName(item.getProductName());
                        p.setSellingPrice(item.getProductPrice());
                        p.setMrp(item.getProductPrice());
                        p.setProductImage(item.getProductImage());
                        wishlistList.add(p);
                    }
                    adapter.notifyDataSetChanged();
                } else {
                    Toast.makeText(WishlistActivity.this, "Something went wrong. Please contact the developer.", Toast.LENGTH_SHORT).show();
                }
                updateUI();
            }

            @Override
            public void onFailure(@NonNull Call<List<WishlistModel>> call, @NonNull Throwable t) {
                if (shimmer != null) {
                    shimmer.stopShimmer();
                    shimmer.setVisibility(View.GONE);
                }
                updateUI();
                Toast.makeText(WishlistActivity.this, "Something went wrong. Please contact the developer.", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void updateUI() {
        if (tvWishlistSubtitle != null) {
            if (wishlistList.isEmpty()) {
                tvWishlistSubtitle.setText("Your saved favorites");
            } else {
                int count = wishlistList.size();
                tvWishlistSubtitle.setText(count + (count == 1 ? " item saved" : " items saved"));
            }
        }

        if (wishlistList.isEmpty()) {
            rvWishlist.setVisibility(View.GONE);
            layoutEmpty.setVisibility(View.VISIBLE);
        } else {
            rvWishlist.setVisibility(View.VISIBLE);
            layoutEmpty.setVisibility(View.GONE);
        }
    }

    @Override
    public void onRemoveItem(int position) {
        if (position < 0 || position >= wishlistList.size()) return;
        ProductModel product = wishlistList.get(position);
        String userId = sessionManager.getUserId();

        Map<String, String> filters = new HashMap<>();
        filters.put("user_id", "eq." + userId);
        filters.put("product_id", "eq." + product.getProductId());

        String userToken = sessionManager.getToken();
        String authHeader = "Bearer " + (userToken != null && !userToken.isEmpty() ? userToken : SupabaseClient.SUPABASE_ANON_KEY);

        SupabaseClient.getApiService().deleteDataByFilters(
                "wishlist",
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                filters
        ).enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(@NonNull Call<ResponseBody> call, @NonNull Response<ResponseBody> response) {
                if (response.isSuccessful()) {
                    if (product.getProductId() != null) {
                        DataCache.getInstance().removeWishlistProductId(product.getProductId());
                    }
                    int idx = wishlistList.indexOf(product);
                    if (idx != -1) {
                        wishlistList.remove(idx);
                        adapter.notifyItemRemoved(idx);
                        adapter.notifyItemRangeChanged(idx, wishlistList.size());
                    }
                    updateUI();
                    Toast.makeText(WishlistActivity.this, "Removed from wishlist", Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(WishlistActivity.this, "Something went wrong. Please contact the developer.", Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onFailure(@NonNull Call<ResponseBody> call, @NonNull Throwable t) {
                Toast.makeText(WishlistActivity.this, "Something went wrong. Please contact the developer.", Toast.LENGTH_SHORT).show();
            }
        });
    }

    @Override
    public void onAddToCart(int position) {
        if (position < 0 || position >= wishlistList.size()) return;
        ProductModel product = wishlistList.get(position);

        CartHelper.addToCart(this, product, 1, null, null, null, new CartHelper.CartCallback() {
            @Override
            public void onSuccess() {
                if (product.getProductId() != null) {
                    DataCache.getInstance().addCartProductId(product.getProductId());
                }
                updateCartBadge();
                Toast.makeText(WishlistActivity.this, "Added to cart", Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onFailure(String error) {
                Toast.makeText(WishlistActivity.this, "Something went wrong. Please contact the developer.", Toast.LENGTH_SHORT).show();
            }
        });
    }

    @Override
    public void onItemClick(ProductModel product) {
        if (product == null) return;
        Intent intent = new Intent(this, ProductDetailActivity.class);
        intent.putExtra("product", product);
        startActivity(intent);
    }
}
