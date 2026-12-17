package com.amstudio.upmart;

import android.Manifest;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.widget.NestedScrollView;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.amstudio.upmart.api.SessionManager;
import com.amstudio.upmart.api.SupabaseClient;
import com.amstudio.upmart.models.CartItem;
import com.amstudio.upmart.models.ProductModel;
import com.amstudio.upmart.models.StoreDeliveryConfig;
import com.amstudio.upmart.utils.CartManager;
import com.amstudio.upmart.utils.LocationAddressHelper;
import com.amstudio.upmart.utils.PriceUtils;
import com.amstudio.upmart.utils.StatusBarUtils;
import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.gms.tasks.CancellationTokenSource;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class CheckoutActivity extends AppCompatActivity {

    private TextView tvItemsCount, tvTotalPriceMrp, tvTotalDiscount, tvTotalSellingPrice,
            tvSavingsMessage, tvDeliveryCharges, tvDeliveryChargesLabel, tvBottomTotal,
            tvOrderSummaryCount, tvProcessingStatus, tvHeaderTitle, tvHeaderSubtitle;
    private Button btnContinue;
    private View layoutAddressDetails, layoutNoAddress, layoutOrderProcessing, cardPriceDetails;
    private NestedScrollView checkoutScrollView;
    private RecyclerView rvCheckoutItems;
    private CheckoutAdapter checkoutAdapter;
    private final List<CartItem> checkoutItems = new ArrayList<>();
    private boolean isBuyNowMode = false;
    private boolean hasSavedAddress = false;
    private int buyNowMaxStock = 999;

    private SessionManager sessionManager;
    private FusedLocationProviderClient fusedLocationClient;
    private Double latitude = null;
    private Double longitude = null;
    private StoreDeliveryConfig storeConfig = null;
    private List<double[]> activeHubCoords = new ArrayList<>();
    private int calculatedDeliveryFee = 0;
    private double calculatedDistanceKm = 0.0;
    private boolean isUserFirstOrder = false;
    private boolean isFirstOrderFreeApplied = false;
    private String pendingDeliveryOtp = "";
    private String pendingInsertedOrderId = "";
    private String pendingOrderSummary = "";
    private int pendingFinalAmount = 0;
    private static final int LOCATION_PERMISSION_REQUEST_CODE = 1001;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_checkout);
        StatusBarUtils.applyRedStatusBar(this, R.id.checkout_root, R.id.status_bar_bg);

        sessionManager = new SessionManager(this);
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this);

        initCheckoutItems();
        initViews();
        setupOrderItemsRecycler();
        updatePriceDetails();
        fetchUserAddress();
        fetchStoreDeliveryConfig();
        fetchFirstOrderEligibility();
        fetchActiveDeliveryHubs();
        prefetchLocationIfPermitted();
        syncProductDeliveryFlags();

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());

        View.OnClickListener openAddressEditor = v -> {
            Intent intent = new Intent(CheckoutActivity.this, AddAddressActivity.class);
            startActivity(intent);
        };
        findViewById(R.id.btnChangeAddress).setOnClickListener(openAddressEditor);
        View btnAddAddress = findViewById(R.id.btnAddAddress);
        if (btnAddAddress != null) btnAddAddress.setOnClickListener(openAddressEditor);

        View cardUpiOption = findViewById(R.id.cardUpiOption);
        if (cardUpiOption != null) {
            cardUpiOption.setOnClickListener(v ->
                    Toast.makeText(this, "Online UPI payment is coming soon. Cash on Delivery is active!", Toast.LENGTH_SHORT).show()
            );
        }

        View layoutBottomPrice = findViewById(R.id.layoutBottomPriceInfo);
        if (layoutBottomPrice != null && checkoutScrollView != null && cardPriceDetails != null) {
            layoutBottomPrice.setOnClickListener(v ->
                    checkoutScrollView.smoothScrollTo(0, cardPriceDetails.getTop())
            );
        }

        btnContinue.setOnClickListener(v -> {
            if (!hasSavedAddress) {
                Toast.makeText(this, "Please add your delivery address first", Toast.LENGTH_LONG).show();
                startActivity(new Intent(CheckoutActivity.this, AddAddressActivity.class));
                return;
            }
            if (checkoutItems.isEmpty()) {
                Toast.makeText(this, "Your order has no items", Toast.LENGTH_SHORT).show();
                finish();
                return;
            }
            checkLocationPermissionAndPlaceOrder();
        });
    }

    private void initCheckoutItems() {
        checkoutItems.clear();
        isBuyNowMode = getIntent().getBooleanExtra("buy_now_mode", false);
        if (isBuyNowMode) {
            ProductModel sourceProduct = (ProductModel) getIntent().getSerializableExtra("buy_now_product");
            int qty = Math.max(1, getIntent().getIntExtra("buy_now_quantity", 1));
            String selectedSize = getIntent().getStringExtra("buy_now_size");
            String selectedPrice = getIntent().getStringExtra("buy_now_price");
            String selectedMrp = getIntent().getStringExtra("buy_now_mrp");

            if (sourceProduct != null) {
                ProductModel itemProduct = new ProductModel();
                itemProduct.setProductId(sourceProduct.getProductId());
                itemProduct.setProductName(sourceProduct.getProductName());
                itemProduct.setProductImage(sourceProduct.getProductImage());
                itemProduct.setShortDescription(sourceProduct.getShortDescription());
                itemProduct.setDescription(sourceProduct.getDescription());
                itemProduct.setCategory(sourceProduct.getCategory());
                itemProduct.setSubCategory(sourceProduct.getSubCategory());
                itemProduct.setBrand(sourceProduct.getBrand());
                itemProduct.setStock(sourceProduct.getStock());
                itemProduct.setDeliveryChargeApplicable(sourceProduct.isDeliveryChargeApplicable());

                if (selectedSize != null && !selectedSize.trim().isEmpty()) {
                    itemProduct.setSize(selectedSize.trim());
                } else {
                    itemProduct.setSize("");
                }

                String effPrice = (selectedPrice != null && !selectedPrice.trim().isEmpty())
                        ? selectedPrice : sourceProduct.getEffectiveSellingPrice();
                String effMrp = (selectedMrp != null && !selectedMrp.trim().isEmpty())
                        ? selectedMrp : sourceProduct.getEffectiveMrp();

                itemProduct.setSellingPrice(effPrice);
                itemProduct.setMrp(effMrp);

                // Determine max stock for stepper
                String stockStr = sourceProduct.getStock();
                List<ProductModel.SizeVariant> variants = sourceProduct.getVariants();
                if (variants != null && selectedSize != null) {
                    for (ProductModel.SizeVariant v : variants) {
                        if (v.sizeName != null && v.sizeName.equalsIgnoreCase(selectedSize)) {
                            stockStr = v.getEffectiveVariantStock(sourceProduct.getStock());
                            break;
                        }
                    }
                }
                try {
                    if (stockStr != null) {
                        int parsed = Integer.parseInt(stockStr.replaceAll("[^0-9]", ""));
                        if (parsed > 0) buyNowMaxStock = parsed;
                    }
                } catch (Exception ignored) {}

                checkoutItems.add(new CartItem(itemProduct, qty));
            }
        } else {
            List<CartItem> cartItems = CartManager.getInstance().getCartItems();
            if (cartItems != null) {
                checkoutItems.addAll(cartItems);
            }
        }
    }

    private void initViews() {
        tvHeaderTitle = findViewById(R.id.tvHeaderTitle);
        tvHeaderSubtitle = findViewById(R.id.tvHeaderSubtitle);
        tvItemsCount = findViewById(R.id.tvItemsCount);
        tvTotalPriceMrp = findViewById(R.id.tvTotalPriceMrp);
        tvTotalDiscount = findViewById(R.id.tvTotalDiscount);
        tvTotalSellingPrice = findViewById(R.id.tvTotalSellingPrice);
        tvSavingsMessage = findViewById(R.id.tvSavingsMessage);
        tvDeliveryCharges = findViewById(R.id.tvDeliveryCharges);
        tvDeliveryChargesLabel = findViewById(R.id.tvDeliveryChargesLabel);
        tvBottomTotal = findViewById(R.id.tvBottomTotal);
        tvOrderSummaryCount = findViewById(R.id.tvOrderSummaryCount);
        tvProcessingStatus = findViewById(R.id.tvProcessingStatus);
        btnContinue = findViewById(R.id.btnContinue);
        layoutAddressDetails = findViewById(R.id.layoutAddressDetails);
        layoutNoAddress = findViewById(R.id.layoutNoAddress);
        layoutOrderProcessing = findViewById(R.id.layoutOrderProcessing);
        cardPriceDetails = findViewById(R.id.cardPriceDetails);
        checkoutScrollView = findViewById(R.id.checkoutScrollView);
        rvCheckoutItems = findViewById(R.id.rvCheckoutItems);

        if (isBuyNowMode && tvHeaderTitle != null && tvHeaderSubtitle != null) {
            tvHeaderTitle.setText("Express Buy");
            tvHeaderSubtitle.setText("Fast 1-step checkout for your item");
        }
    }

    private void setupOrderItemsRecycler() {
        if (rvCheckoutItems == null) return;
        rvCheckoutItems.setLayoutManager(new LinearLayoutManager(this));
        checkoutAdapter = new CheckoutAdapter(this, checkoutItems, isBuyNowMode, (position, delta) -> {
            if (position < 0 || position >= checkoutItems.size()) return;
            CartItem item = checkoutItems.get(position);
            int currentQty = item.getQuantity();
            int nextQty = currentQty + delta;
            if (nextQty < 1) return;
            if (nextQty > buyNowMaxStock) {
                Toast.makeText(this, "Maximum available stock reached", Toast.LENGTH_SHORT).show();
                return;
            }
            item.setQuantity(nextQty);
            checkoutAdapter.notifyItemChanged(position);
            recalculateDeliveryFee();
        });
        rvCheckoutItems.setAdapter(checkoutAdapter);
    }

    private void showProcessingOverlay(String message) {
        if (layoutOrderProcessing != null) {
            if (tvProcessingStatus != null) tvProcessingStatus.setText(message);
            layoutOrderProcessing.setVisibility(View.VISIBLE);
        }
        btnContinue.setEnabled(false);
    }

    private void hideProcessingOverlay() {
        if (layoutOrderProcessing != null) {
            layoutOrderProcessing.setVisibility(View.GONE);
        }
        btnContinue.setEnabled(true);
        btnContinue.setText("Place Order");
    }

    private void checkLocationPermissionAndPlaceOrder() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED
                && ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[]{
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
            }, LOCATION_PERMISSION_REQUEST_CODE);
        } else {
            fetchLocationAndPlaceOrder();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == LOCATION_PERMISSION_REQUEST_CODE) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                fetchLocationAndPlaceOrder();
            } else {
                Toast.makeText(this, "Location permission is required to place order.", Toast.LENGTH_LONG).show();
            }
        }
    }

    private void fetchLocationAndPlaceOrder() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED
                && ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "Location permission is required to place order.", Toast.LENGTH_LONG).show();
            return;
        }

        LocationManager locationManager = (LocationManager) getSystemService(LOCATION_SERVICE);
        boolean isGpsEnabled = locationManager != null &&
                (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) || locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER));

        if (!isGpsEnabled) {
            Toast.makeText(this, "Please turn ON GPS/Location services to place order.", Toast.LENGTH_LONG).show();
            try {
                startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
            } catch (Exception ignored) {}
            return;
        }

        showProcessingOverlay("Verifying delivery location...");

        fusedLocationClient.getLastLocation().addOnCompleteListener(this, lastTask -> {
            if (lastTask.isSuccessful() && lastTask.getResult() != null) {
                Location location = lastTask.getResult();
                latitude = location.getLatitude();
                longitude = location.getLongitude();
                placeOrder();
                return;
            }

            Location fastLoc = getFastLastKnownLocation();
            if (fastLoc != null) {
                latitude = fastLoc.getLatitude();
                longitude = fastLoc.getLongitude();
                placeOrder();
                return;
            }

            requestLiveLocationWithTimeout();
        });
    }

    private Location getFastLastKnownLocation() {
        LocationManager lm = (LocationManager) getSystemService(LOCATION_SERVICE);
        if (lm == null) return null;
        Location bestLocation = null;
        try {
            List<String> providers = lm.getProviders(true);
            for (String provider : providers) {
                Location l = lm.getLastKnownLocation(provider);
                if (l == null) continue;
                if (bestLocation == null || l.getAccuracy() < bestLocation.getAccuracy()) {
                    bestLocation = l;
                }
            }
        } catch (SecurityException ignored) {}
        return bestLocation;
    }

    private void requestLiveLocationWithTimeout() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED
                && ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            hideProcessingOverlay();
            return;
        }

        CancellationTokenSource cancellationTokenSource = new CancellationTokenSource();

        Handler timeoutHandler = new Handler(Looper.getMainLooper());
        Runnable timeoutRunnable = () -> {
            cancellationTokenSource.cancel();
            if (latitude == null || longitude == null) {
                hideProcessingOverlay();
                Toast.makeText(CheckoutActivity.this, "Unable to get GPS location. Please ensure GPS is ON and try again.", Toast.LENGTH_LONG).show();
            }
        };
        timeoutHandler.postDelayed(timeoutRunnable, 3500);

        try {
            fusedLocationClient.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, cancellationTokenSource.getToken())
                    .addOnCompleteListener(this, task -> {
                        timeoutHandler.removeCallbacks(timeoutRunnable);
                        if (task.isSuccessful() && task.getResult() != null) {
                            Location location = task.getResult();
                            latitude = location.getLatitude();
                            longitude = location.getLongitude();
                            placeOrder();
                        } else {
                            if (latitude == null || longitude == null) {
                                hideProcessingOverlay();
                                Toast.makeText(CheckoutActivity.this, "Unable to get GPS location. Please ensure GPS is ON and try again.", Toast.LENGTH_LONG).show();
                            }
                        }
                    });
        } catch (Exception e) {
            timeoutHandler.removeCallbacks(timeoutRunnable);
            hideProcessingOverlay();
            Toast.makeText(this, "Unable to get GPS location. Please try again.", Toast.LENGTH_LONG).show();
        }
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

    private void syncProductDeliveryFlags() {
        String authHeader = "Bearer " + (sessionManager.getToken() != null ? sessionManager.getToken() : SupabaseClient.SUPABASE_ANON_KEY);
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

                    for (CartItem item : checkoutItems) {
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
                Log.e("CheckoutActivity", "Failed to sync delivery flags", t);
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

    private void prefetchLocationIfPermitted() {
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
            }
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

    private boolean hasDeliveryChargeableItem() {
        for (CartItem item : checkoutItems) {
            if (item.getProduct() != null && item.getProduct().isDeliveryChargeApplicable()) {
                return true;
            }
        }
        return false;
    }

    private int getTotalItemCount() {
        int total = 0;
        for (CartItem item : checkoutItems) {
            total += Math.max(1, item.getQuantity());
        }
        return total;
    }

    private int getTotalMrp() {
        double total = 0;
        for (CartItem item : checkoutItems) {
            if (item.getProduct() == null) continue;
            double mrp = PriceUtils.parsePrice(item.getProduct().getEffectiveMrp());
            if (mrp <= 0) {
                mrp = PriceUtils.parsePrice(item.getProduct().getEffectiveSellingPrice());
            }
            total += mrp * Math.max(1, item.getQuantity());
        }
        return (int) Math.round(total);
    }

    private int getTotalSellingPrice() {
        double total = 0;
        for (CartItem item : checkoutItems) {
            if (item.getProduct() == null) continue;
            total += PriceUtils.parsePrice(item.getProduct().getEffectiveSellingPrice()) * Math.max(1, item.getQuantity());
        }
        return (int) Math.round(total);
    }

    private int getTotalDiscount() {
        return Math.max(0, getTotalMrp() - getTotalSellingPrice());
    }

    private void recalculateDeliveryFee() {
        boolean hasChargeableItem = hasDeliveryChargeableItem();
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

    private void placeOrder() {
        if (latitude == null || longitude == null) {
            hideProcessingOverlay();
            Toast.makeText(this, "GPS Location is required to place order. Please try again.", Toast.LENGTH_LONG).show();
            return;
        }

        recalculateDeliveryFee();

        String userId = sessionManager.getUserId();
        if (userId.isEmpty()) {
            hideProcessingOverlay();
            return;
        }

        String authHeader = "Bearer " + sessionManager.getToken();

        showProcessingOverlay("Confirming your order...");

        int deliveryFee = calculatedDeliveryFee;
        int finalAmount = getTotalSellingPrice() + deliveryFee;

        Map<String, Object> orderData = new HashMap<>();
        orderData.put("user_id", userId);
        orderData.put("customer_name", ((TextView) findViewById(R.id.tvCustomerName)).getText().toString());
        orderData.put("customer_email", sessionManager.getUserEmail());
        String phoneVal = (String) findViewById(R.id.tvPhone).getTag();
        if (phoneVal == null || phoneVal.isEmpty()) {
            phoneVal = ((TextView) findViewById(R.id.tvPhone)).getText().toString();
        }
        if (phoneVal != null && phoneVal.toLowerCase().startsWith("phone:")) {
            phoneVal = phoneVal.substring(6).trim();
        }
        String cleanPhone = phoneVal != null ? phoneVal : "";
        orderData.put("customer_phone", cleanPhone);

        String fullName = ((TextView) findViewById(R.id.tvCustomerName)).getText().toString();
        String addressLines = ((TextView) findViewById(R.id.tvAddressLines)).getText().toString();

        Map<String, Object> addressMap = new HashMap<>();
        addressMap.put("full_name", fullName);
        addressMap.put("full_address", addressLines);
        addressMap.put("phone", cleanPhone);
        pendingDeliveryOtp = String.format(Locale.US, "%04d", 1000 + new Random().nextInt(9000));
        addressMap.put("delivery_otp", pendingDeliveryOtp);
        orderData.put("delivery_address", addressMap);

        orderData.put("latitude", latitude);
        orderData.put("longitude", longitude);

        List<Map<String, Object>> itemsList = new ArrayList<>();
        String firstProdName = "";
        for (CartItem item : checkoutItems) {
            Map<String, Object> itemMap = new HashMap<>();
            itemMap.put("product_id", item.getProduct().getProductId());
            itemMap.put("product_name", item.getProduct().getProductName());
            if (firstProdName.isEmpty() && item.getProduct().getProductName() != null) {
                firstProdName = item.getProduct().getProductName().trim();
            }

            int price = PriceUtils.parsePriceInt(item.getProduct().getEffectiveSellingPrice());

            itemMap.put("price_per_unit", price);
            itemMap.put("quantity", item.getQuantity());
            itemMap.put("item_total", price * item.getQuantity());
            itemMap.put("product_image", item.getProduct().getProductImage());
            itemMap.put("product_size", ProductModel.getCleanSize(item.getProduct().getSize()));
            itemMap.put("item_status", "Pending");
            itemsList.add(itemMap);
        }
        orderData.put("order_items", itemsList);
        pendingFinalAmount = finalAmount;
        if (firstProdName.isEmpty()) {
            pendingOrderSummary = itemsList.size() + " item(s)";
        } else if (itemsList.size() > 1) {
            pendingOrderSummary = firstProdName + " +" + (itemsList.size() - 1) + " more";
        } else {
            pendingOrderSummary = firstProdName;
        }

        orderData.put("total_mrp", getTotalMrp());
        orderData.put("total_discount", getTotalDiscount());
        orderData.put("delivery_fee", deliveryFee);
        orderData.put("final_amount", finalAmount);

        orderData.put("order_status", "Pending");
        orderData.put("payment_method", "COD");
        orderData.put("payment_status", "Pending");
        orderData.put("payment_type", "Cash on Delivery");

        fetchNextOrderNumberAndInsert(authHeader, orderData, userId);
    }

    private void fetchNextOrderNumberAndInsert(String authHeader, Map<String, Object> orderData, String userId) {
        SharedPreferences orderPrefs = getSharedPreferences("OrderPrefs", MODE_PRIVATE);
        int localNextCount = orderPrefs.getInt("order_counter", 1);

        Map<String, String> filters = new HashMap<>();
        filters.put("select", "order_number");
        filters.put("order", "created_at.desc");
        filters.put("limit", "100");

        SupabaseClient.getApiService().fetchDataWithFilters(
                "orders",
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                filters
        ).enqueue(new Callback<List<Map<String, Object>>>() {
            @Override
            public void onResponse(Call<List<Map<String, Object>>> call, Response<List<Map<String, Object>>> response) {
                int maxNumber = 0;
                int totalOrdersCount = 0;
                if (response.isSuccessful() && response.body() != null) {
                    totalOrdersCount = response.body().size();
                    for (Map<String, Object> map : response.body()) {
                        Object numObj = map.get("order_number");
                        if (numObj != null) {
                            String numStr = String.valueOf(numObj).trim();
                            String numericPart = null;
                            if (numStr.startsWith("#UP-")) {
                                numericPart = numStr.replace("#UP-", "").trim();
                            } else if (numStr.startsWith("#UPM-")) {
                                numericPart = numStr.replace("#UPM-", "").trim();
                            } else if (numStr.startsWith("#LB-")) {
                                numericPart = numStr.replace("#LB-", "").trim();
                            }
                            if (numericPart != null) {
                                try {
                                    int val = Integer.parseInt(numericPart);
                                    if (val > maxNumber) maxNumber = val;
                                } catch (Exception ignored) {}
                            }
                        }
                    }
                }

                int finalCount;
                if (maxNumber > 0) {
                    finalCount = maxNumber + 1;
                } else if (totalOrdersCount > 0) {
                    finalCount = totalOrdersCount + 1;
                } else {
                    finalCount = localNextCount;
                }

                orderPrefs.edit().putInt("order_counter", finalCount + 1).apply();
                String orderNumber = String.format(Locale.US, "#UP-%02d", finalCount);
                orderData.put("order_number", orderNumber);

                insertOrderToSupabase(authHeader, orderData, userId, orderNumber);
            }

            @Override
            public void onFailure(Call<List<Map<String, Object>>> call, Throwable t) {
                int finalCount = localNextCount;
                orderPrefs.edit().putInt("order_counter", finalCount + 1).apply();
                String orderNumber = String.format(Locale.US, "#UP-%02d", finalCount);
                orderData.put("order_number", orderNumber);

                insertOrderToSupabase(authHeader, orderData, userId, orderNumber);
            }
        });
    }

    private void insertOrderToSupabase(String authHeader, Map<String, Object> orderData, String userId, String orderNumber) {
        SupabaseClient.getApiService().addData(
                "orders",
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                "return=representation",
                orderData
        ).enqueue(new Callback<List<Map<String, Object>>>() {
            @Override
            public void onResponse(Call<List<Map<String, Object>>> call, Response<List<Map<String, Object>>> response) {
                if (response.isSuccessful()) {
                    pendingInsertedOrderId = "";
                    if (response.body() != null && !response.body().isEmpty()) {
                        Object idObj = response.body().get(0).get("id");
                        if (idObj instanceof Number) {
                            pendingInsertedOrderId = String.valueOf(((Number) idObj).longValue());
                        } else if (idObj != null) {
                            pendingInsertedOrderId = String.valueOf(idObj).replace(".0", "").trim();
                        }
                    }
                    saveOrderOtpLocally(pendingInsertedOrderId, orderNumber, pendingDeliveryOtp);
                    decreaseStock(checkoutItems, userId, authHeader, orderNumber);
                } else {
                    hideProcessingOverlay();
                    Toast.makeText(CheckoutActivity.this, "Something went wrong. Please contact the developer.", Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onFailure(Call<List<Map<String, Object>>> call, Throwable t) {
                hideProcessingOverlay();
                Toast.makeText(CheckoutActivity.this, "Something went wrong. Please contact the developer.", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void decreaseStock(List<CartItem> items, String userId, String authHeader, String orderNumber) {
        if (items == null || items.isEmpty()) {
            onStockUpdated(userId, authHeader, orderNumber);
            return;
        }

        final int[] updatedCount = {0};
        for (CartItem item : items) {
            String productId = item.getProduct().getProductId();
            int quantityOrdered = item.getQuantity();

            Map<String, String> filters = new HashMap<>();
            filters.put("PRODUCT_ID", "eq." + productId);
            filters.put("select", "product_stock");

            SupabaseClient.getApiService().fetchDataWithFilters(
                    "Product",
                    SupabaseClient.SUPABASE_ANON_KEY,
                    authHeader,
                    filters
            ).enqueue(new Callback<List<Map<String, Object>>>() {
                @Override
                public void onResponse(Call<List<Map<String, Object>>> call, Response<List<Map<String, Object>>> response) {
                    if (response.isSuccessful() && response.body() != null && !response.body().isEmpty()) {
                        Object stockObj = response.body().get(0).get("product_stock");
                        int currentStock = 0;
                        try {
                            currentStock = Integer.parseInt(String.valueOf(stockObj));
                        } catch (Exception ignored) {}

                        int newStock = Math.max(0, currentStock - quantityOrdered);

                        Map<String, Object> updateData = new HashMap<>();
                        updateData.put("product_stock", String.valueOf(newStock));

                        Map<String, String> updateFilters = new HashMap<>();
                        updateFilters.put("PRODUCT_ID", "eq." + productId);

                        SupabaseClient.getApiService().updateDataByColumn(
                                "Product",
                                SupabaseClient.SUPABASE_ANON_KEY,
                                authHeader,
                                updateFilters,
                                updateData
                        ).enqueue(new Callback<ResponseBody>() {
                            @Override
                            public void onResponse(Call<ResponseBody> call, Response<ResponseBody> response) {
                                synchronized (updatedCount) {
                                    updatedCount[0]++;
                                    if (updatedCount[0] == items.size()) {
                                        onStockUpdated(userId, authHeader, orderNumber);
                                    }
                                }
                            }

                            @Override
                            public void onFailure(Call<ResponseBody> call, Throwable t) {
                                synchronized (updatedCount) {
                                    updatedCount[0]++;
                                    if (updatedCount[0] == items.size()) {
                                        onStockUpdated(userId, authHeader, orderNumber);
                                    }
                                }
                            }
                        });
                    } else {
                        synchronized (updatedCount) {
                            updatedCount[0]++;
                            if (updatedCount[0] == items.size()) {
                                onStockUpdated(userId, authHeader, orderNumber);
                            }
                        }
                    }
                }

                @Override
                public void onFailure(Call<List<Map<String, Object>>> call, Throwable t) {
                    synchronized (updatedCount) {
                        updatedCount[0]++;
                        if (updatedCount[0] == items.size()) {
                            onStockUpdated(userId, authHeader, orderNumber);
                        }
                    }
                }
            });
        }
    }

    private void onStockUpdated(String userId, String authHeader, String orderNumber) {
        if (isBuyNowMode) {
            // Express Buy Now does not wipe the user's Cart
            sendOrderConfirmationNotification(userId, authHeader, orderNumber);
        } else {
            clearCart(userId, authHeader, orderNumber);
        }
    }

    private void clearCart(String userId, String authHeader, String orderNumber) {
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
                CartManager.getInstance().getCartItems().clear();
                sendOrderConfirmationNotification(userId, authHeader, orderNumber);
            }

            @Override
            public void onFailure(Call<ResponseBody> call, Throwable t) {
                CartManager.getInstance().getCartItems().clear();
                sendOrderConfirmationNotification(userId, authHeader, orderNumber);
            }
        });
    }

    private void saveOrderOtpLocally(String orderId, String orderNumber, String otp) {
        if (otp == null || otp.isEmpty()) return;
        SharedPreferences otpPrefs = getSharedPreferences("OrderOtpPrefs", MODE_PRIVATE);
        SharedPreferences.Editor editor = otpPrefs.edit();
        if (orderId != null && !orderId.isEmpty()) {
            editor.putString("otp_id_" + orderId, otp);
        }
        if (orderNumber != null && !orderNumber.isEmpty()) {
            editor.putString("otp_num_" + orderNumber, otp);
        }
        editor.apply();
    }

    private void sendOrderConfirmationNotification(String userId, String authHeader, String orderNumber) {
        if (userId == null || userId.isEmpty()) {
            showSuccessActivity(orderNumber);
            return;
        }

        String targetOrderRef = (pendingInsertedOrderId != null && !pendingInsertedOrderId.isEmpty())
                ? pendingInsertedOrderId : orderNumber;

        Map<String, Object> notif = new HashMap<>();
        notif.put("user_id", userId);
        notif.put("order_id", targetOrderRef);
        notif.put("title", "Order Confirmed • OTP: " + pendingDeliveryOtp);
        notif.put("message", "Order " + orderNumber + " (" + pendingOrderSummary + ") of ₹"
                + pendingFinalAmount + " is confirmed! Share Delivery OTP " + pendingDeliveryOtp + " at delivery.");
        notif.put("is_read", false);

        SupabaseClient.getApiService().addData(
                "notifications",
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                "return=representation",
                notif
        ).enqueue(new Callback<List<Map<String, Object>>>() {
            @Override
            public void onResponse(Call<List<Map<String, Object>>> call, Response<List<Map<String, Object>>> response) {
                showSuccessActivity(orderNumber);
            }

            @Override
            public void onFailure(Call<List<Map<String, Object>>> call, Throwable t) {
                showSuccessActivity(orderNumber);
            }
        });
    }

    private void showSuccessActivity(String orderNumber) {
        Intent intent = new Intent(this, SuccessActivity.class);
        intent.putExtra("order_id", orderNumber);
        intent.putExtra("delivery_otp", pendingDeliveryOtp);
        intent.putExtra("final_amount", pendingFinalAmount);
        intent.putExtra("order_summary", pendingOrderSummary);
        intent.putExtra("payment_method", "Cash on Delivery");
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void updatePriceDetails() {
        int totalItems = getTotalItemCount();
        int deliveryFee = calculatedDeliveryFee;
        int totalMrp = getTotalMrp();
        int totalDiscount = getTotalDiscount();
        int totalSelling = getTotalSellingPrice() + deliveryFee;

        if (tvOrderSummaryCount != null) {
            tvOrderSummaryCount.setText(totalItems == 1 ? "1 Item" : totalItems + " Items");
        }

        if (tvItemsCount != null) {
            String itemText = totalItems == 1 ? "Price (1 item)" : "Price (" + totalItems + " items)";
            tvItemsCount.setText(itemText);
        }

        tvTotalPriceMrp.setText(PriceUtils.formatPrice(totalMrp));
        tvTotalDiscount.setText("-" + PriceUtils.formatPrice(totalDiscount));

        if (tvDeliveryChargesLabel != null) {
            if (isFirstOrderFreeApplied) {
                tvDeliveryChargesLabel.setText("Delivery Charges (First Order Free)");
            } else if (calculatedDistanceKm > 0 && hasDeliveryChargeableItem()) {
                tvDeliveryChargesLabel.setText(String.format(Locale.US, "Delivery Charges (%.1f km)", calculatedDistanceKm));
            } else {
                tvDeliveryChargesLabel.setText("Delivery Charges");
            }
        }

        if (!hasDeliveryChargeableItem() || deliveryFee == 0) {
            tvDeliveryCharges.setText("FREE");
            tvDeliveryCharges.setTextColor(getResources().getColor(R.color.savings_green));
        } else {
            tvDeliveryCharges.setText(PriceUtils.formatPrice(deliveryFee));
            tvDeliveryCharges.setTextColor(getResources().getColor(R.color.text_primary));
        }

        String formattedTotal = PriceUtils.formatPrice(totalSelling);
        tvTotalSellingPrice.setText(formattedTotal);
        if (tvBottomTotal != null) {
            tvBottomTotal.setText(formattedTotal);
        }

        if (totalDiscount > 0) {
            tvSavingsMessage.setVisibility(View.VISIBLE);
            tvSavingsMessage.setText("You will save " + PriceUtils.formatPrice(totalDiscount) + " on this order");
        } else {
            tvSavingsMessage.setVisibility(View.GONE);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        fetchUserAddress();
        fetchStoreDeliveryConfig();
        fetchFirstOrderEligibility();
    }

    private void fetchUserAddress() {
        String userId = sessionManager.getUserId();
        if (userId == null || userId.isEmpty()) return;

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
            public void onResponse(Call<List<Map<String, Object>>> call, Response<List<Map<String, Object>>> response) {
                if (response.isSuccessful() && response.body() != null && !response.body().isEmpty()) {
                    Object addressObj = response.body().get(0).get("address");
                    if (addressObj instanceof Map && !((Map<?, ?>) addressObj).isEmpty()) {
                        Map<String, Object> address = (Map<String, Object>) addressObj;
                        updateAddressUI(address);
                        return;
                    }
                }
                showNoAddressState();
            }

            @Override
            public void onFailure(Call<List<Map<String, Object>>> call, Throwable t) {}
        });
    }

    private void showNoAddressState() {
        hasSavedAddress = false;
        if (layoutAddressDetails != null) layoutAddressDetails.setVisibility(View.GONE);
        if (layoutNoAddress != null) layoutNoAddress.setVisibility(View.VISIBLE);
    }

    private void updateAddressUI(Map<String, Object> address) {
        try {
            String name = (String) address.get("name");
            String house = (String) address.get("house_no");
            String road = (String) address.get("road_name");
            String city = (String) address.get("city");
            String state = (String) address.get("state");
            String pincode = (String) address.get("pincode");
            String phone = (String) address.get("number");
            if (phone != null && phone.toLowerCase().startsWith("phone:")) {
                phone = phone.substring(6).trim();
            }

            if (name == null || name.trim().isEmpty()) {
                showNoAddressState();
                return;
            }

            hasSavedAddress = true;
            if (layoutAddressDetails != null) layoutAddressDetails.setVisibility(View.VISIBLE);
            if (layoutNoAddress != null) layoutNoAddress.setVisibility(View.GONE);

            ((TextView) findViewById(R.id.tvCustomerName)).setText(name);
            String fullAddress = (house != null ? house : "") + ", " + (road != null ? road : "")
                    + "\n" + (city != null ? city : "") + ", " + (state != null ? state : "")
                    + " - " + (pincode != null ? pincode : "");
            ((TextView) findViewById(R.id.tvAddressLines)).setText(fullAddress);

            TextView tvPhoneView = findViewById(R.id.tvPhone);
            tvPhoneView.setText("Phone: " + (phone != null ? phone : ""));
            tvPhoneView.setTag(phone != null ? phone : "");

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
}
