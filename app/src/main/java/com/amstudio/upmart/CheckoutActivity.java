package com.amstudio.upmart;

import android.Manifest;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import java.util.Locale;
import android.location.Location;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.app.ActivityCompat;
import com.amstudio.upmart.api.SessionManager;
import com.amstudio.upmart.api.SupabaseClient;
import com.amstudio.upmart.models.CartItem;
import com.amstudio.upmart.models.ProductModel;
import com.amstudio.upmart.utils.CartManager;
import com.amstudio.upmart.utils.PriceUtils;
import com.amstudio.upmart.utils.StatusBarUtils;
import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.gms.tasks.CancellationTokenSource;
import com.google.gson.Gson;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.amstudio.upmart.models.StoreDeliveryConfig;
import com.amstudio.upmart.utils.LocationAddressHelper;
import android.util.Log;
import java.util.Random;
import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class CheckoutActivity extends AppCompatActivity {

    private TextView tvItemsCount, tvTotalPriceMrp, tvTotalDiscount, tvTotalSellingPrice, tvSavingsMessage, tvDeliveryCharges, tvDeliveryChargesLabel;
    private Button btnContinue;
    private SessionManager sessionManager;
    private FusedLocationProviderClient fusedLocationClient;
    private Double latitude = null;
    private Double longitude = null;
    private StoreDeliveryConfig storeConfig = null;
    private List<double[]> activeHubCoords = new ArrayList<>();
    private int calculatedDeliveryFee = 0;
    private double calculatedDistanceKm = 0.0;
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
        
        initViews();
        updatePriceDetails();
        fetchUserAddress();
        fetchStoreDeliveryConfig();
        fetchActiveDeliveryHubs();
        prefetchLocationIfPermitted();
        syncProductDeliveryFlags();

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnChangeAddress).setOnClickListener(v -> {
            Intent intent = new Intent(CheckoutActivity.this, AddAddressActivity.class);
            startActivity(intent);
        });
        btnContinue.setOnClickListener(v -> checkLocationPermissionAndPlaceOrder());
    }

    private void initViews() {
        tvItemsCount = findViewById(R.id.tvItemsCount);
        tvTotalPriceMrp = findViewById(R.id.tvTotalPriceMrp);
        tvTotalDiscount = findViewById(R.id.tvTotalDiscount);
        tvTotalSellingPrice = findViewById(R.id.tvTotalSellingPrice);
        tvSavingsMessage = findViewById(R.id.tvSavingsMessage);
        tvDeliveryCharges = findViewById(R.id.tvDeliveryCharges);
        tvDeliveryChargesLabel = findViewById(R.id.tvDeliveryChargesLabel);
        btnContinue = findViewById(R.id.btnContinue);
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

        // Check if GPS / Location services are turned ON on device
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

        btnContinue.setEnabled(false);
        btnContinue.setText("FETCHING LOCATION...");

        // 1. First check fast getLastLocation from FusedLocationClient (INSTANT - <0.1s)
        fusedLocationClient.getLastLocation().addOnCompleteListener(this, lastTask -> {
            if (lastTask.isSuccessful() && lastTask.getResult() != null) {
                Location location = lastTask.getResult();
                latitude = location.getLatitude();
                longitude = location.getLongitude();
                placeOrder();
                return;
            }

            // 2. Second check system LocationManager's last known location (INSTANT)
            Location fastLoc = getFastLastKnownLocation();
            if (fastLoc != null) {
                latitude = fastLoc.getLatitude();
                longitude = fastLoc.getLongitude();
                placeOrder();
                return;
            }

            // 3. Fallback: Request live location with 3.5s timeout & balanced power accuracy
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
            btnContinue.setEnabled(true);
            btnContinue.setText("PLACE ORDER");
            return;
        }

        CancellationTokenSource cancellationTokenSource = new CancellationTokenSource();

        // 3.5-second max timeout handler so button/UI is never stuck
        Handler timeoutHandler = new Handler(Looper.getMainLooper());
        Runnable timeoutRunnable = () -> {
            cancellationTokenSource.cancel();
            if (latitude == null || longitude == null) {
                btnContinue.setEnabled(true);
                btnContinue.setText("PLACE ORDER");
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
                                btnContinue.setEnabled(true);
                                btnContinue.setText("PLACE ORDER");
                                Toast.makeText(CheckoutActivity.this, "Unable to get GPS location. Please ensure GPS is ON and try again.", Toast.LENGTH_LONG).show();
                            }
                        }
                    });
        } catch (Exception e) {
            timeoutHandler.removeCallbacks(timeoutRunnable);
            btnContinue.setEnabled(true);
            btnContinue.setText("PLACE ORDER");
            Toast.makeText(this, "Unable to get GPS location. Please try again.", Toast.LENGTH_LONG).show();
        }
    }

    private void fetchStoreDeliveryConfig() {
        String authHeader = "Bearer " + (sessionManager.getToken() != null ? sessionManager.getToken() : SupabaseClient.SUPABASE_ANON_KEY);
        SupabaseClient.getApiService().fetchStoreDeliveryConfig(
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                "*"
        ).enqueue(new Callback<List<StoreDeliveryConfig>>() {
            @Override
            public void onResponse(Call<List<StoreDeliveryConfig>> call, Response<List<StoreDeliveryConfig>> response) {
                if (response.isSuccessful() && response.body() != null && !response.body().isEmpty()) {
                    storeConfig = response.body().get(0);
                    recalculateDeliveryFee();
                }
            }

            @Override
            public void onFailure(Call<List<StoreDeliveryConfig>> call, Throwable t) {
                Log.e("CheckoutActivity", "Failed to fetch store delivery config", t);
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

    private void recalculateDeliveryFee() {
        CartManager manager = CartManager.getInstance();
        boolean hasChargeableItem = manager.hasDeliveryChargeableItem();

        if (!hasChargeableItem) {
            calculatedDeliveryFee = 0;
            calculatedDistanceKm = 0.0;
        } else if (latitude != null && longitude != null && (!activeHubCoords.isEmpty() || storeConfig != null)) {
            calculatedDistanceKm = LocationAddressHelper.computeNearestDistanceKm(
                    latitude, longitude, activeHubCoords, storeConfig);
            calculatedDeliveryFee = LocationAddressHelper.calculateDeliveryFee(calculatedDistanceKm);
        } else {
            calculatedDeliveryFee = 0;
            calculatedDistanceKm = 0.0;
        }

        updatePriceDetails();
    }

    private void placeOrder() {
        if (latitude == null || longitude == null) {
            btnContinue.setEnabled(true);
            btnContinue.setText("PLACE ORDER");
            Toast.makeText(this, "GPS Location is required to place order. Please try again.", Toast.LENGTH_LONG).show();
            return;
        }

        recalculateDeliveryFee();

        String userId = sessionManager.getUserId();
        if (userId.isEmpty()) return;

        String authHeader = "Bearer " + sessionManager.getToken();
        
        btnContinue.setEnabled(false);
        btnContinue.setText("PLACING ORDER...");

        // Prepare Order Data
        CartManager manager = CartManager.getInstance();
        int deliveryFee = calculatedDeliveryFee; 
        int finalAmount = manager.getTotalSellingPrice() + deliveryFee;

        Map<String, Object> orderData = new HashMap<>();
        orderData.put("user_id", userId);
        orderData.put("customer_name", ((TextView)findViewById(R.id.tvCustomerName)).getText().toString());
        orderData.put("customer_email", sessionManager.getUserEmail());
        // Clean customer phone (remove "Phone:" or "Phone: " prefix so 74663 isn't prepended)
        String phoneVal = (String) findViewById(R.id.tvPhone).getTag();
        if (phoneVal == null || phoneVal.isEmpty()) {
            phoneVal = ((TextView)findViewById(R.id.tvPhone)).getText().toString();
        }
        if (phoneVal != null && phoneVal.toLowerCase().startsWith("phone:")) {
            phoneVal = phoneVal.substring(6).trim();
        }
        String cleanPhone = phoneVal != null ? phoneVal : "";

        orderData.put("customer_phone", cleanPhone);
        
        // Detailed Address Snapshot
        String fullName = ((TextView)findViewById(R.id.tvCustomerName)).getText().toString();
        String addressLines = ((TextView)findViewById(R.id.tvAddressLines)).getText().toString();

        Map<String, Object> addressMap = new HashMap<>();
        addressMap.put("full_name", fullName);
        addressMap.put("full_address", addressLines);
        addressMap.put("phone", cleanPhone);
        pendingDeliveryOtp = String.format(Locale.US, "%04d", 1000 + new Random().nextInt(9000));
        addressMap.put("delivery_otp", pendingDeliveryOtp);
        orderData.put("delivery_address", addressMap);

        if (latitude != null && longitude != null) {
            orderData.put("latitude", latitude);
            orderData.put("longitude", longitude);
        }

        // Detailed Items Snapshot for Admin
        List<Map<String, Object>> itemsList = new ArrayList<>();
        String firstProdName = "";
        for (CartItem item : manager.getCartItems()) {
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

        // Overall Totals
        orderData.put("total_mrp", manager.getTotalMrp());
        orderData.put("total_discount", manager.getTotalDiscount());
        orderData.put("delivery_fee", deliveryFee);
        orderData.put("final_amount", finalAmount);
        
        // Status & Payment Details
        orderData.put("order_status", "Pending"); 
        orderData.put("payment_method", "COD");
        orderData.put("payment_status", "Pending");
        orderData.put("payment_type", "Cash on Delivery");

        // Fetch next sequential order number (#LB-01, #LB-02, ...) and insert
        fetchNextOrderNumberAndInsert(authHeader, orderData, manager, userId);
    }

    private void fetchNextOrderNumberAndInsert(String authHeader, Map<String, Object> orderData, CartManager manager, String userId) {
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
                            if (numStr.startsWith("#LB-")) {
                                try {
                                    int val = Integer.parseInt(numStr.replace("#LB-", "").trim());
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
                String orderNumber = String.format(Locale.US, "#LB-%02d", finalCount);
                orderData.put("order_number", orderNumber);

                insertOrderToSupabase(authHeader, orderData, manager, userId, orderNumber);
            }

            @Override
            public void onFailure(Call<List<Map<String, Object>>> call, Throwable t) {
                int finalCount = localNextCount;
                orderPrefs.edit().putInt("order_counter", finalCount + 1).apply();
                String orderNumber = String.format(Locale.US, "#LB-%02d", finalCount);
                orderData.put("order_number", orderNumber);

                insertOrderToSupabase(authHeader, orderData, manager, userId, orderNumber);
            }
        });
    }

    private void insertOrderToSupabase(String authHeader, Map<String, Object> orderData, CartManager manager, String userId, String orderNumber) {
        // Step 1: Insert into 'orders' table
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
                    // Step 2: Decrease Stock
                    decreaseStock(manager.getCartItems(), userId, authHeader, orderNumber);
                } else {
                    btnContinue.setEnabled(true);
                    btnContinue.setText("PLACE ORDER");
                    Toast.makeText(CheckoutActivity.this, "Something went wrong. Please contact the developer.", Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onFailure(Call<List<Map<String, Object>>> call, Throwable t) {
                btnContinue.setEnabled(true);
                btnContinue.setText("PLACE ORDER");
                Toast.makeText(CheckoutActivity.this, "Something went wrong. Please contact the developer.", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void decreaseStock(List<CartItem> items, String userId, String authHeader, String orderNumber) {
        if (items == null || items.isEmpty()) {
            clearCart(userId, authHeader, orderNumber);
            return;
        }

        final int[] updatedCount = {0};
        for (CartItem item : items) {
            String productId = item.getProduct().getProductId();
            int quantityOrdered = item.getQuantity();

            // First fetch current stock to ensure we have the latest value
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

                        // Update the stock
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
                                        clearCart(userId, authHeader, orderNumber);
                                    }
                                }
                            }

                            @Override
                            public void onFailure(Call<ResponseBody> call, Throwable t) {
                                synchronized (updatedCount) {
                                    updatedCount[0]++;
                                    if (updatedCount[0] == items.size()) {
                                        clearCart(userId, authHeader, orderNumber);
                                    }
                                }
                            }
                        });
                    } else {
                        // If fetch fails, still count as processed
                        synchronized (updatedCount) {
                            updatedCount[0]++;
                            if (updatedCount[0] == items.size()) {
                                clearCart(userId, authHeader, orderNumber);
                            }
                        }
                    }
                }

                @Override
                public void onFailure(Call<List<Map<String, Object>>> call, Throwable t) {
                    synchronized (updatedCount) {
                        updatedCount[0]++;
                        if (updatedCount[0] == items.size()) {
                            clearCart(userId, authHeader, orderNumber);
                        }
                    }
                }
            });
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
                // Even if clearing cart fails, order is placed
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
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void updatePriceDetails() {
        CartManager manager = CartManager.getInstance();
        int totalItems = manager.getTotalItemCount();
        int deliveryFee = calculatedDeliveryFee;
        int totalSelling = manager.getTotalSellingPrice() + deliveryFee;

        if (tvItemsCount != null) {
            String itemText = totalItems == 1 ? "Price (1 item)" : "Price (" + totalItems + " items)";
            tvItemsCount.setText(itemText);
        }

        tvTotalPriceMrp.setText(PriceUtils.formatPrice(manager.getTotalMrp()));
        tvTotalDiscount.setText("-" + PriceUtils.formatPrice(manager.getTotalDiscount()));

        if (tvDeliveryChargesLabel != null) {
            if (calculatedDistanceKm > 0 && manager.hasDeliveryChargeableItem()) {
                tvDeliveryChargesLabel.setText(String.format(Locale.US, "Delivery Charges (%.1f km)", calculatedDistanceKm));
            } else {
                tvDeliveryChargesLabel.setText("Delivery Charges");
            }
        }

        if (!manager.hasDeliveryChargeableItem() || deliveryFee == 0) {
            tvDeliveryCharges.setText("FREE");
            tvDeliveryCharges.setTextColor(getResources().getColor(R.color.savings_green));
        } else {
            tvDeliveryCharges.setText(PriceUtils.formatPrice(deliveryFee));
            tvDeliveryCharges.setTextColor(getResources().getColor(android.R.color.black));
        }
        
        tvTotalSellingPrice.setText(PriceUtils.formatPrice(totalSelling));
        tvSavingsMessage.setText("You will save " + PriceUtils.formatPrice(manager.getTotalDiscount()) + " on this order");
    }

    @Override
    protected void onResume() {
        super.onResume();
        fetchUserAddress();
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

            ((TextView) findViewById(R.id.tvCustomerName)).setText(name);
            String fullAddress = house + ", " + road + "\n" + city + ", " + state + " - " + pincode;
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

