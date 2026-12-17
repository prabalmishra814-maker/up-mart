package com.amstudio.upmart;

import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.widget.Button;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.amstudio.upmart.utils.CartManager;
import com.amstudio.upmart.utils.PriceUtils;
import com.amstudio.upmart.utils.StatusBarUtils;

import android.view.View;
import android.widget.Toast;
import com.amstudio.upmart.api.SessionManager;
import com.amstudio.upmart.api.SupabaseClient;
import com.amstudio.upmart.models.CartItem;
import com.amstudio.upmart.models.ProductModel;
import com.amstudio.upmart.utils.UserUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import android.Manifest;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.location.Location;
import android.view.ViewGroup;
import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.annotation.NonNull;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import com.amstudio.upmart.models.StoreDeliveryConfig;
import com.amstudio.upmart.utils.LocationAddressHelper;
import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.gms.tasks.CancellationTokenSource;
import java.util.Locale;
import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class CartActivity extends AppCompatActivity implements CartAdapter.OnCartUpdateListener {

    private RecyclerView rvCartItems;
    private CartAdapter adapter;
    private TextView tvCartTitle, tvItemsCount, tvTotalPriceMrp, tvTotalDiscount, tvTotalSellingPrice, tvSavingsMessage, tvDeliveryCharges, tvDeliveryChargesLabel;
    private Button btnPlaceOrder, btnShopNow;
    private View layoutEmptyCart, nestedScrollViewCart, cardPriceDetails, productPriceCard, cardAddress, bottomBar;
    private SessionManager sessionManager;
    private List<CartItem> cartItems = new ArrayList<>();
    private FusedLocationProviderClient fusedLocationClient;
    private Double latitude = null;
    private Double longitude = null;
    private StoreDeliveryConfig storeConfig = null;
    private List<double[]> activeHubCoords = new ArrayList<>();
    private int calculatedDeliveryFee = 0;
    private double calculatedDistanceKm = 0.0;
    private boolean isUserFirstOrder = false;
    private boolean isFirstOrderFreeApplied = false;
    private static final int LOCATION_PERMISSION_REQUEST_CODE = 1001;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(
                this,
                SystemBarStyle.dark(Color.TRANSPARENT),
                SystemBarStyle.light(Color.WHITE, Color.WHITE)
        );
        setContentView(R.layout.activity_cart);
        setupRedStatusBar();

        sessionManager = new SessionManager(this);
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this);
        initViews();
        setupRecyclerView();
        updatePriceDetails();
        fetchCartItems();
        fetchUserAddress();
        fetchStoreDeliveryConfig();
        fetchFirstOrderEligibility();
        fetchActiveDeliveryHubs();
        checkLocationAndFetch();

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        View wishlistBtn = findViewById(R.id.btnCartWishlist);
        if (wishlistBtn != null) {
            wishlistBtn.setOnClickListener(v -> startActivity(new Intent(this, WishlistActivity.class)));
        }
        findViewById(R.id.btnChangeAddress).setOnClickListener(v -> {
            startActivity(new Intent(this, AddAddressActivity.class));
        });

        btnPlaceOrder.setOnClickListener(v -> {
            UserUtils.checkUserAddress(this, hasAddress -> {
                if (hasAddress) {
                    startActivity(new Intent(this, CheckoutActivity.class));
                } else {
                    Toast.makeText(this, "Please add your delivery address first", Toast.LENGTH_LONG).show();
                    startActivity(new Intent(this, AddAddressActivity.class));
                }
            });
        });
    }

    private void setupRedStatusBar() {
        View statusBarBg = findViewById(R.id.status_bar_bg);
        View root = findViewById(R.id.cart_root);
        int red = ContextCompat.getColor(this, R.color.brand_red);
        if (statusBarBg != null) statusBarBg.setBackgroundColor(red);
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

    private void fetchCartItems() {
        String userId = sessionManager.getUserId();
        if (userId.isEmpty()) {
            updatePriceDetails();
            return;
        }

        String userToken = sessionManager.getToken();
        String authHeader = "Bearer " + (userToken != null ? userToken : SupabaseClient.SUPABASE_ANON_KEY);

        SupabaseClient.getApiService().fetchCart(
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                "eq." + userId,
                "*"
        ).enqueue(new Callback<List<Map<String, Object>>>() {
            @Override
            public void onResponse(Call<List<Map<String, Object>>> call, Response<List<Map<String, Object>>> response) {
                if (response.isSuccessful() && response.body() != null) {
                    List<CartItem> fetchedItems = new ArrayList<>();
                    if (response.body().isEmpty()) {
                        // Cart is empty
                    }
                    
                    List<String> productIds = new ArrayList<>();
                    for (Map<String, Object> map : response.body()) {
                        try {
                            ProductModel p = new ProductModel();
                            // Mapping correct columns from DB to ProductModel
                            p.setProductId(getStringFromMap(map, "product_id", "PRODUCT_ID"));
                            p.setProductName(getStringFromMap(map, "product_name"));
                            
                            String sellingPrice = getStringFromMap(map, "product_price", "product_selling_price");
                            p.setSellingPrice(sellingPrice);
                            p.setProductImage(getStringFromMap(map, "product_image"));
                            
                            String mrp = getStringFromMap(map, "product_mrp");
                            p.setMrp(mrp != null && !mrp.isEmpty() ? mrp : sellingPrice);
                            
                            p.setSize(getStringFromMap(map, "product_size"));
                            p.setDeliveryChargeApplicable(getBooleanFromMap(map, "is_delivery_charge_applicable"));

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
                            if (p.getProductId() != null && !p.getProductId().isEmpty()) {
                                productIds.add(p.getProductId());
                            }
                        } catch (Exception e) {
                            Log.e("CartActivity", "Error parsing item", e);
                        }
                    }

                    // Reverse the list to show latest items at the top
                    Collections.reverse(fetchedItems);
                    
                    // Sync with Manager
                    CartManager.getInstance().setCartItems(fetchedItems);
                    
                    // Update Activity's local reference and notify
                    cartItems.clear();
                    cartItems.addAll(fetchedItems);
                    adapter.notifyDataSetChanged();
                    updatePriceDetails();

                    syncProductDeliveryFlags(authHeader);
                } else {
                    Toast.makeText(CartActivity.this, "Something went wrong. Please contact the developer.", Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onFailure(Call<List<Map<String, Object>>> call, Throwable t) {
                Toast.makeText(CartActivity.this, "Something went wrong. Please contact the developer.", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void syncProductDeliveryFlags(String authHeader) {
        SupabaseClient.getApiService().fetchProducts(
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                "*"
        ).enqueue(new Callback<List<ProductModel>>() {
            @Override
            public void onResponse(Call<List<ProductModel>> call, Response<List<ProductModel>> response) {
                if (response.isSuccessful() && response.body() != null) {
                    Map<String, Boolean> flagMap = new HashMap<>();
                    for (ProductModel p : response.body()) {
                        if (p.getProductId() != null) {
                            flagMap.put(p.getProductId(), p.isDeliveryChargeApplicable());
                        }
                    }

                    for (CartItem item : CartManager.getInstance().getCartItems()) {
                        if (item.getProduct() != null && item.getProduct().getProductId() != null) {
                            String pid = item.getProduct().getProductId();
                            if (flagMap.containsKey(pid)) {
                                Boolean flag = flagMap.get(pid);
                                item.getProduct().setDeliveryChargeApplicable(flag != null ? flag : true);
                            }
                        }
                    }

                    recalculateDeliveryFee();
                }
            }

            @Override
            public void onFailure(Call<List<ProductModel>> call, Throwable t) {
                Log.e("CartActivity", "Failed to sync delivery flags", t);
            }
        });
    }

    private void initViews() {
        rvCartItems = findViewById(R.id.rvCartItems);
        tvCartTitle = findViewById(R.id.tvCartTitle);
        tvItemsCount = findViewById(R.id.tvItemsCount);
        tvTotalPriceMrp = findViewById(R.id.tvTotalPriceMrp);
        tvTotalDiscount = findViewById(R.id.tvTotalDiscount);
        tvTotalSellingPrice = findViewById(R.id.tvTotalSellingPrice);
        tvSavingsMessage = findViewById(R.id.tvSavingsMessage);
        tvDeliveryCharges = findViewById(R.id.tvDeliveryCharges);
        tvDeliveryChargesLabel = findViewById(R.id.tvDeliveryChargesLabel);
        btnPlaceOrder = findViewById(R.id.btnPlaceOrder);

        layoutEmptyCart = findViewById(R.id.layoutEmptyCart);
        nestedScrollViewCart = findViewById(R.id.nestedScrollViewCart);
        cardPriceDetails = findViewById(R.id.cardPriceDetails);
        productPriceCard = findViewById(R.id.product_price_card);
        cardAddress = findViewById(R.id.cardAddress);
        bottomBar = findViewById(R.id.bottomBar);
        btnShopNow = findViewById(R.id.btnShopNow);

        if (btnShopNow != null) {
            btnShopNow.setOnClickListener(v -> {
                Intent intent = new Intent(CartActivity.this, ProductListActivity.class);
                intent.putExtra("title", "All Products");
                startActivity(intent);
            });
        }
    }

    private void setupRecyclerView() {
        adapter = new CartAdapter(cartItems, this); // Use the local list directly
        rvCartItems.setLayoutManager(new LinearLayoutManager(this));
        rvCartItems.setAdapter(adapter);
    }

    private void fetchStoreDeliveryConfig() {
        LocationAddressHelper.fetchStoreDeliveryConfig(config -> {
            if (isFinishing() || isDestroyed()) return;
            if (config != null) {
                storeConfig = config;
                recalculateDeliveryFee();
            }
        });
    }

    private void checkLocationAndFetch() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED
                && ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[]{
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
            }, LOCATION_PERMISSION_REQUEST_CODE);
        } else {
            fetchLocation();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == LOCATION_PERMISSION_REQUEST_CODE) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                fetchLocation();
            }
        }
    }

    private void fetchLocation() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED
                && ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            return;
        }

        fusedLocationClient.getLastLocation().addOnCompleteListener(this, task -> {
            if (task.isSuccessful() && task.getResult() != null) {
                Location loc = task.getResult();
                latitude = loc.getLatitude();
                longitude = loc.getLongitude();
                recalculateDeliveryFee();
            } else {
                CancellationTokenSource tokenSource = new CancellationTokenSource();
                fusedLocationClient.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, tokenSource.getToken())
                        .addOnCompleteListener(this, currentTask -> {
                            if (currentTask.isSuccessful() && currentTask.getResult() != null) {
                                Location loc = currentTask.getResult();
                                latitude = loc.getLatitude();
                                longitude = loc.getLongitude();
                                recalculateDeliveryFee();
                            }
                        });
            }
        });
    }

    private void fetchActiveDeliveryHubs() {
        LocationAddressHelper.fetchActiveDeliveryHubCoords(this, hubCoords -> {
            if (isFinishing() || isDestroyed()) return;
            activeHubCoords = hubCoords != null ? hubCoords : new ArrayList<>();
            recalculateDeliveryFee();
        });
    }

    private void fetchFirstOrderEligibility() {
        LocationAddressHelper.checkUserFirstOrderEligibility(
                sessionManager.getUserId(),
                sessionManager.getToken(),
                isFirstOrder -> {
                    if (isFinishing() || isDestroyed()) return;
                    isUserFirstOrder = isFirstOrder;
                    recalculateDeliveryFee();
                }
        );
    }

    private void recalculateDeliveryFee() {
        CartManager manager = CartManager.getInstance();
        boolean hasChargeableItem = manager.hasDeliveryChargeableItem();
        boolean freeFirstOrderEnabled = storeConfig != null && storeConfig.isFreeFirstOrder();

        if (!hasChargeableItem) {
            calculatedDeliveryFee = 0;
            calculatedDistanceKm = 0.0;
            isFirstOrderFreeApplied = false;
        } else if (freeFirstOrderEnabled && isUserFirstOrder) {
            if (latitude != null && longitude != null && (!activeHubCoords.isEmpty() || storeConfig != null)) {
                calculatedDistanceKm = LocationAddressHelper.computeNearestDistanceKm(
                        latitude, longitude, activeHubCoords, storeConfig);
            } else {
                calculatedDistanceKm = 0.0;
            }
            calculatedDeliveryFee = 0;
            isFirstOrderFreeApplied = true;
        } else if (latitude != null && longitude != null && (!activeHubCoords.isEmpty() || storeConfig != null)) {
            calculatedDistanceKm = LocationAddressHelper.computeNearestDistanceKm(
                    latitude, longitude, activeHubCoords, storeConfig);
            calculatedDeliveryFee = LocationAddressHelper.calculateDeliveryFee(calculatedDistanceKm, storeConfig);
            isFirstOrderFreeApplied = false;
        } else {
            calculatedDeliveryFee = 0;
            calculatedDistanceKm = 0.0;
            isFirstOrderFreeApplied = false;
        }

        updatePriceDetails();
    }

    private void updatePriceDetails() {
        CartManager manager = CartManager.getInstance();
        int cartSize = manager.getCartItems().size();
        int totalItems = manager.getTotalItemCount();

        tvCartTitle.setText("My Cart (" + cartSize + ")");

        if (cartSize == 0) {
            if (layoutEmptyCart != null) layoutEmptyCart.setVisibility(View.VISIBLE);
            if (nestedScrollViewCart != null) nestedScrollViewCart.setVisibility(View.GONE);
            if (cardPriceDetails != null) cardPriceDetails.setVisibility(View.GONE);
            if (productPriceCard != null) productPriceCard.setVisibility(View.GONE);
            if (cardAddress != null) cardAddress.setVisibility(View.GONE);
            if (rvCartItems != null) rvCartItems.setVisibility(View.GONE);
            if (bottomBar != null) bottomBar.setVisibility(View.GONE);
        } else {
            if (layoutEmptyCart != null) layoutEmptyCart.setVisibility(View.GONE);
            if (nestedScrollViewCart != null) nestedScrollViewCart.setVisibility(View.VISIBLE);
            if (cardPriceDetails != null) cardPriceDetails.setVisibility(View.VISIBLE);
            if (productPriceCard != null) productPriceCard.setVisibility(View.VISIBLE);
            if (cardAddress != null) cardAddress.setVisibility(View.VISIBLE);
            if (rvCartItems != null) rvCartItems.setVisibility(View.VISIBLE);
            if (bottomBar != null) bottomBar.setVisibility(View.VISIBLE);

            String itemText = totalItems == 1 ? "Price (1 item)" : "Price (" + totalItems + " items)";
            tvItemsCount.setText(itemText);
            tvTotalPriceMrp.setText(PriceUtils.formatPrice(manager.getTotalMrp()));
            tvTotalDiscount.setText("-" + PriceUtils.formatPrice(manager.getTotalDiscount()));

            if (tvDeliveryChargesLabel != null) {
                if (isFirstOrderFreeApplied) {
                    tvDeliveryChargesLabel.setText("Delivery Charges (First Order Free)");
                } else if (calculatedDistanceKm > 0 && manager.hasDeliveryChargeableItem()) {
                    tvDeliveryChargesLabel.setText(String.format(Locale.US, "Delivery Charges (%.1f km)", calculatedDistanceKm));
                } else {
                    tvDeliveryChargesLabel.setText("Delivery Charges");
                }
            }

            int deliveryFee = calculatedDeliveryFee;
            if (tvDeliveryCharges != null) {
                if (!manager.hasDeliveryChargeableItem() || deliveryFee == 0) {
                    tvDeliveryCharges.setText("FREE");
                    tvDeliveryCharges.setTextColor(getResources().getColor(R.color.savings_green));
                } else {
                    tvDeliveryCharges.setText(PriceUtils.formatPrice(deliveryFee));
                    tvDeliveryCharges.setTextColor(getResources().getColor(android.R.color.black));
                }
            }

            int totalSelling = manager.getTotalSellingPrice() + deliveryFee;
            tvTotalSellingPrice.setText(PriceUtils.formatPrice(totalSelling));
            tvSavingsMessage.setText("You will save " + PriceUtils.formatPrice(manager.getTotalDiscount()) + " on this order");

            btnPlaceOrder.setText("Proceed to Checkout • " + PriceUtils.formatPrice(totalSelling));
            btnPlaceOrder.setEnabled(true);
        }
    }

    @Override
    public void onQuantityChanged(int position, int delta) {
        if (position < 0 || position >= cartItems.size()) return;

        CartItem item = cartItems.get(position);
        int oldQty = item.getQuantity();
        int newQty = oldQty + delta;

        if (newQty <= 0) {
            onRemoveItem(position);
            return;
        }

        // Optimistic Update
        item.setQuantity(newQty);
        CartManager.getInstance().updateQuantityByProductId(item.getProduct().getProductId(), item.getProduct().getSize(), newQty);
        adapter.notifyItemChanged(position);
        updatePriceDetails();

        String userId = sessionManager.getUserId();
        String authHeader = "Bearer " + (sessionManager.getToken() != null ? sessionManager.getToken() : SupabaseClient.SUPABASE_ANON_KEY);

        Map<String, Object> updateData = new HashMap<>();
        updateData.put("quantity", newQty);

        Map<String, String> filters = new HashMap<>();
        filters.put("user_id", "eq." + userId);
        filters.put("product_id", "eq." + item.getProduct().getProductId());
        if (item.getProduct().getSize() != null && !item.getProduct().getSize().isEmpty() && !item.getProduct().getSize().equals("0")) {
            filters.put("product_size", "eq." + item.getProduct().getSize());
        }

        SupabaseClient.getApiService().updateDataByColumn(
                "cart",
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                filters,
                updateData
        ).enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(Call<ResponseBody> call, Response<ResponseBody> response) {
                if (!response.isSuccessful()) {
                    // Rollback
                    item.setQuantity(oldQty);
                    CartManager.getInstance().updateQuantityByProductId(item.getProduct().getProductId(), item.getProduct().getSize(), oldQty);
                    adapter.notifyItemChanged(position);
                    updatePriceDetails();
                    Toast.makeText(CartActivity.this, "Something went wrong. Please contact the developer.", Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onFailure(Call<ResponseBody> call, Throwable t) {
                // Rollback
                item.setQuantity(oldQty);
                CartManager.getInstance().updateQuantityByProductId(item.getProduct().getProductId(), item.getProduct().getSize(), oldQty);
                adapter.notifyItemChanged(position);
                updatePriceDetails();
                Toast.makeText(CartActivity.this, "Something went wrong. Please contact the developer.", Toast.LENGTH_SHORT).show();
            }
        });
    }

    @Override
    public void onRemoveItem(int position) {
        if (position < 0 || position >= cartItems.size()) return;

        CartItem item = cartItems.get(position);
        String userId = sessionManager.getUserId();
        String authHeader = "Bearer " + sessionManager.getToken();

        Map<String, String> filters = new HashMap<>();
        filters.put("user_id", "eq." + userId);
        filters.put("product_id", "eq." + item.getProduct().getProductId());
        if (item.getProduct().getSize() != null && !item.getProduct().getSize().isEmpty() && !item.getProduct().getSize().equals("0")) {
            filters.put("product_size", "eq." + item.getProduct().getSize());
        }

        SupabaseClient.getApiService().deleteDataByFilters(
                "cart",
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                filters
        ).enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(Call<ResponseBody> call, Response<ResponseBody> response) {
                if (response.isSuccessful()) {
                    // Remove from local list to sync with UI
                    cartItems.remove(position);
                    CartManager.getInstance().removeItem(position);
                    
                    adapter.notifyItemRemoved(position);
                    adapter.notifyItemRangeChanged(position, cartItems.size());
                    updatePriceDetails();
                }
            }

            @Override
            public void onFailure(Call<ResponseBody> call, Throwable t) {
                Toast.makeText(CartActivity.this, "Something went wrong. Please contact the developer.", Toast.LENGTH_SHORT).show();
            }
        });
    }

    @Override
    public void onMoveToWishlist(int position) {
        if (position < 0 || position >= cartItems.size()) return;

        CartItem item = cartItems.get(position);
        ProductModel product = item.getProduct();
        String userId = sessionManager.getUserId();
        String userToken = sessionManager.getToken();
        String authHeader = "Bearer " + (userToken != null ? userToken : SupabaseClient.SUPABASE_ANON_KEY);

        // 1. Add to Wishlist
        Map<String, Object> wishlistData = new HashMap<>();
        wishlistData.put("user_id", userId);
        wishlistData.put("product_id", product.getProductId());
        wishlistData.put("product_name", product.getProductName());
        wishlistData.put("product_price", product.getEffectiveSellingPrice());
        wishlistData.put("product_image", product.getProductImage());

        SupabaseClient.getApiService().addData(
                "wishlist",
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                "return=representation",
                wishlistData
        ).enqueue(new Callback<List<Map<String, Object>>>() {
            @Override
            public void onResponse(Call<List<Map<String, Object>>> call, Response<List<Map<String, Object>>> response) {
                if (response.isSuccessful()) {
                    // 2. Remove from Cart
                    onRemoveItem(position);
                    Toast.makeText(CartActivity.this, "Moved to Wishlist", Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(CartActivity.this, "Something went wrong. Please contact the developer.", Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onFailure(Call<List<Map<String, Object>>> call, Throwable t) {
                Toast.makeText(CartActivity.this, "Something went wrong. Please contact the developer.", Toast.LENGTH_SHORT).show();
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        fetchUserAddress();
        fetchCartItems();
        fetchStoreDeliveryConfig();
        fetchFirstOrderEligibility();
    }

    private void fetchUserAddress() {
        String userId = sessionManager.getUserId();
        if (userId == null || userId.isEmpty()) return;

        String userToken = sessionManager.getToken();
        String authHeader = "Bearer " + (userToken != null ? userToken : SupabaseClient.SUPABASE_ANON_KEY);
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
            public void onResponse(Call<List<Map<String, Object>>> call, Response<List<Map<String, Object>>> response) {
                if (response.isSuccessful() && response.body() != null && !response.body().isEmpty()) {
                    Object addressObj = response.body().get(0).get("address");
                    if (addressObj instanceof Map) {
                        Map<String, Object> address = (Map<String, Object>) addressObj;
                        updateAddressUI(address);
                    }
                }
            }

            @Override
            public void onFailure(Call<List<Map<String, Object>>> call, Throwable t) {}
        });
    }

    private void moveAllToWishlist() {
        String userId = sessionManager.getUserId();
        String userToken = sessionManager.getToken();
        String authHeader = "Bearer " + (userToken != null ? userToken : SupabaseClient.SUPABASE_ANON_KEY);
        
        List<Map<String, Object>> wishlistItems = new ArrayList<>();
        for (CartItem item : cartItems) {
            Map<String, Object> data = new HashMap<>();
            data.put("user_id", userId);
            data.put("product_id", item.getProduct().getProductId());
            data.put("product_name", item.getProduct().getProductName());
            data.put("product_price", item.getProduct().getEffectiveSellingPrice());
            data.put("product_image", item.getProduct().getProductImage());
            wishlistItems.add(data);
        }

        // 1. Add all to Wishlist
        SupabaseClient.getApiService().addData(
                "wishlist",
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                "return=representation",
                wishlistItems
        ).enqueue(new Callback<List<Map<String, Object>>>() {
            @Override
            public void onResponse(Call<List<Map<String, Object>>> call, Response<List<Map<String, Object>>> response) {
                if (response.isSuccessful()) {
                    // 2. Clear Cart in DB
                    clearCartFromDb(userId, authHeader);
                } else {
                    Toast.makeText(CartActivity.this, "Something went wrong. Please contact the developer.", Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onFailure(Call<List<Map<String, Object>>> call, Throwable t) {
                Toast.makeText(CartActivity.this, "Something went wrong. Please contact the developer.", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void clearCartFromDb(String userId, String authHeader) {
        Map<String, String> filters = new HashMap<>();
        filters.put("user_id", "eq." + userId);

        SupabaseClient.getApiService().deleteDataByFilters(
                "cart",
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                filters
        ).enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(Call<ResponseBody> call, Response<ResponseBody> response) {
                if (response.isSuccessful()) {
                    cartItems.clear();
                    CartManager.getInstance().getCartItems().clear();
                    adapter.notifyDataSetChanged();
                    updatePriceDetails();
                    Toast.makeText(CartActivity.this, "All items moved to wishlist", Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onFailure(Call<ResponseBody> call, Throwable t) {
                Toast.makeText(CartActivity.this, "Something went wrong. Please contact the developer.", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void updateAddressUI(Map<String, Object> address) {
        try {
            String city = (String) address.get("city");
            String pincode = (String) address.get("pincode");
            if (city != null && pincode != null) {
                ((TextView) findViewById(R.id.tvDeliverTo)).setText(city + " " + pincode);
            }
            if (latitude == null || longitude == null) {
                Object latObj = address.get("latitude");
                Object lngObj = address.get("longitude");
                if (latObj instanceof Number && lngObj instanceof Number) {
                    double aLat = ((Number) latObj).doubleValue();
                    double aLng = ((Number) lngObj).doubleValue();
                    if (!(aLat == 0.0 && aLng == 0.0)) {
                        latitude = aLat;
                        longitude = aLng;
                        recalculateDeliveryFee();
                    }
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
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
        return "0";
    }

    private Boolean getBooleanFromMap(Map<String, Object> map, String... keys) {
        for (String key : keys) {
            Object value = map.get(key);
            if (value instanceof Boolean) {
                return (Boolean) value;
            } else if (value instanceof String) {
                String str = (String) value;
                if ("true".equalsIgnoreCase(str) || "1".equals(str)) return true;
                if ("false".equalsIgnoreCase(str) || "0".equals(str)) return false;
            } else if (value instanceof Number) {
                return ((Number) value).intValue() == 1;
            }
        }
        return true;
    }
}

