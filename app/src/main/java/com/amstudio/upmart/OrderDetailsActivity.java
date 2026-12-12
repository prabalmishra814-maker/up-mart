package com.amstudio.upmart;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.ImageView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.amstudio.upmart.api.SessionManager;
import com.amstudio.upmart.api.SupabaseClient;
import com.amstudio.upmart.models.ProductModel;
import com.amstudio.upmart.utils.DateUtils;
import com.amstudio.upmart.utils.StatusBarUtils;
import com.bumptech.glide.Glide;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class OrderDetailsActivity extends AppCompatActivity {

    private TextView tvOrderNumber, tvOrderDate, tvCustomerName, tvCustomerPhone, tvFullAddress, tvProductName, tvPriceQty, tvPaymentMethod, tvTotalAmount;
    private TextView tvDeliveryOtp;
    private View layoutDeliveryOtp;
    private ImageView ivProduct;
    private View cardProduct;
    private ImageView dotConfirmed, dotShipped, dotDelivered;
    private View linePlaced, lineConfirmed, lineShipped;
    private TextView labelConfirmed, labelShipped, labelDelivered;
    private TextView subConfirmed, subShipped, subDelivered;
    private MaterialButton btnCancelOrder, btnReplaceProduct;
    private SwipeRefreshLayout swipeRefresh;
    private String currentOrderId;
    private String currentProductId;
    private List<Map<String, Object>> currentOrderItems = new ArrayList<>();
    private Map<String, Object> currentOrderData = new HashMap<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO);

        SessionManager sessionManager = new SessionManager(this);
        if (!sessionManager.isLoggedIn()) {
            Toast.makeText(this, "Please log in to view order details.", Toast.LENGTH_SHORT).show();
            startActivity(new Intent(this, AuthActivity.class));
            finish();
            return;
        }

        setContentView(R.layout.activity_order_details);
        StatusBarUtils.applyRedStatusBar(this, R.id.order_details_root, R.id.status_bar_bg);

        initViews();
        handleIntentData();
        fetchOrderDetails();

        swipeRefresh.setOnRefreshListener(this::fetchOrderDetails);

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnHelp).setOnClickListener(v -> {
            Toast.makeText(this, "Support will contact you soon", Toast.LENGTH_SHORT).show();
        });
    }

    private void initViews() {
        tvOrderNumber = findViewById(R.id.tvOrderNumber);
        tvOrderDate = findViewById(R.id.tvOrderDate);
        tvCustomerName = findViewById(R.id.tvCustomerName);
        tvCustomerPhone = findViewById(R.id.tvCustomerPhone);
        tvFullAddress = findViewById(R.id.tvFullAddress);
        tvProductName = findViewById(R.id.tvProductName);
        tvPriceQty = findViewById(R.id.tvPriceQty);
        tvPaymentMethod = findViewById(R.id.tvPaymentMethod);
        tvTotalAmount = findViewById(R.id.tvTotalAmount);
        tvDeliveryOtp = findViewById(R.id.tv_delivery_otp);
        layoutDeliveryOtp = findViewById(R.id.layout_delivery_otp);
        ivProduct = findViewById(R.id.ivProduct);
        cardProduct = findViewById(R.id.cardProduct);
        btnCancelOrder = findViewById(R.id.btnCancelOrder);
        btnReplaceProduct = findViewById(R.id.btnReplaceProduct);
        swipeRefresh = findViewById(R.id.swipe_refresh);

        dotConfirmed = findViewById(R.id.dot_confirmed);
        dotShipped = findViewById(R.id.dot_shipped);
        dotDelivered = findViewById(R.id.dot_delivered);

        linePlaced = findViewById(R.id.line_placed);
        lineConfirmed = findViewById(R.id.line_confirmed);
        lineShipped = findViewById(R.id.line_shipped);

        labelConfirmed = findViewById(R.id.tv_label_confirmed);
        labelShipped = findViewById(R.id.tv_label_shipped);
        labelDelivered = findViewById(R.id.tv_label_delivered);

        subConfirmed = findViewById(R.id.tv_sub_confirmed);
        subShipped = findViewById(R.id.tv_sub_shipped);
        subDelivered = findViewById(R.id.tv_sub_delivered);
    }

    private void handleIntentData() {
        Intent intent = getIntent();
        if (intent == null) return;

        currentOrderId = intent.getStringExtra("order_id");
        currentProductId = intent.getStringExtra("product_id");
        tvOrderNumber.setText(intent.getStringExtra("order_number"));
        
        String orderDateStr = intent.getStringExtra("order_date");
        if (orderDateStr != null && !orderDateStr.isEmpty() && tvOrderDate != null) {
            tvOrderDate.setText("Purchased: " + orderDateStr);
        }

        tvCustomerName.setText(intent.getStringExtra("customer_name"));
        
        String phoneStr = intent.getStringExtra("customer_phone");
        bindCustomerPhone(phoneStr);

        tvFullAddress.setText(intent.getStringExtra("full_address"));
        tvProductName.setText(intent.getStringExtra("product_name"));
        
        String price = intent.getStringExtra("price");
        int qty = intent.getIntExtra("quantity", 1);
        String size = intent.getStringExtra("product_size");
        String cleanSize = ProductModel.getCleanSize(size);
        
        String priceQtyText = "₹" + price + " | Qty: " + qty;
        if (!cleanSize.isEmpty()) {
            priceQtyText += " | Size: " + cleanSize;
        }
        tvPriceQty.setText(priceQtyText);

        tvPaymentMethod.setText(intent.getStringExtra("payment_method"));
        tvTotalAmount.setText("₹" + intent.getStringExtra("final_amount"));

        String imageUrl = intent.getStringExtra("image_url");
        String productId = intent.getStringExtra("product_id");
        Glide.with(this).load(imageUrl).placeholder(R.drawable.ic_headphones).into(ivProduct);

        if (cardProduct != null) {
            cardProduct.setOnClickListener(v -> openProductDetails());
        }

        // Fallback item in case order_items list is not loaded from Supabase yet
        String pName = intent.getStringExtra("product_name");
        if (pName != null && !pName.isEmpty() && currentOrderItems.isEmpty()) {
            Map<String, Object> fallbackItem = new HashMap<>();
            fallbackItem.put("product_name", pName);
            fallbackItem.put("price_per_unit", price != null ? price : "0");
            fallbackItem.put("quantity", qty);
            fallbackItem.put("product_size", size != null ? size : "");
            fallbackItem.put("product_image", imageUrl != null ? imageUrl : "");
            fallbackItem.put("product_id", productId != null ? productId : "");
            currentOrderItems.add(fallbackItem);
        }

        String status = intent.getStringExtra("status");
        if (status != null) status = status.trim();
        
        updateStepper(status);
        bindDeliveryOtp(intent.getStringExtra("delivery_otp"), currentOrderId, intent.getStringExtra("order_number"), status);

        // Cancellation Logic: Allow only if Pending
        if (status != null && (status.equalsIgnoreCase("Pending") || status.equalsIgnoreCase("Order Placed") || status.equalsIgnoreCase("Processing"))) {
            btnCancelOrder.setVisibility(View.VISIBLE);
            btnCancelOrder.setOnClickListener(v -> showCancelReasonDialog());
            if (intent.getBooleanExtra("open_cancel_dialog", false)) {
                btnCancelOrder.post(this::showCancelReasonDialog);
            }
        } else {
            btnCancelOrder.setVisibility(View.GONE);
        }

        // Replacement Logic: Allow only if Delivered
        if (status != null && status.equalsIgnoreCase("Delivered")) {
            btnReplaceProduct.setVisibility(View.VISIBLE);
            btnReplaceProduct.setOnClickListener(v -> showReplacementReasonDialog());
        } else {
            btnReplaceProduct.setVisibility(View.GONE);
        }
    }

    private void fetchOrderDetails() {
        if (currentOrderId == null) {
            swipeRefresh.setRefreshing(false);
            return;
        }

        String authHeader = "Bearer " + new SessionManager(this).getToken();
        Map<String, String> filters = new HashMap<>();
        filters.put("id", "eq." + currentOrderId);
        filters.put("select", "*");

        SupabaseClient.getApiService().fetchDataWithFilters(
                "orders",
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                filters
        ).enqueue(new Callback<List<Map<String, Object>>>() {
            @Override
            public void onResponse(Call<List<Map<String, Object>>> call, Response<List<Map<String, Object>>> response) {
                if (response.isSuccessful() && response.body() != null && !response.body().isEmpty()) {
                    swipeRefresh.setRefreshing(false);
                    Map<String, Object> data = response.body().get(0);
                    updateUI(data);
                } else {
                    fetchReplaceOrderDetails(authHeader);
                }
            }

            @Override
            public void onFailure(Call<List<Map<String, Object>>> call, Throwable t) {
                fetchReplaceOrderDetails(authHeader);
            }
        });
    }

    private void fetchReplaceOrderDetails(String authHeader) {
        Map<String, String> filters = new HashMap<>();
        filters.put("id", "eq." + currentOrderId);
        filters.put("select", "*");

        SupabaseClient.getApiService().fetchDataWithFilters(
                "replace",
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                filters
        ).enqueue(new Callback<List<Map<String, Object>>>() {
            @Override
            public void onResponse(Call<List<Map<String, Object>>> call, Response<List<Map<String, Object>>> response) {
                if (response.isSuccessful() && response.body() != null && !response.body().isEmpty()) {
                    swipeRefresh.setRefreshing(false);
                    Map<String, Object> data = response.body().get(0);
                    updateUI(data);
                } else {
                    fetchCancelOrderDetails(authHeader);
                }
            }

            @Override
            public void onFailure(Call<List<Map<String, Object>>> call, Throwable t) {
                fetchCancelOrderDetails(authHeader);
            }
        });
    }

    private void fetchCancelOrderDetails(String authHeader) {
        Map<String, String> filters = new HashMap<>();
        filters.put("id", "eq." + currentOrderId);
        filters.put("select", "*");

        SupabaseClient.getApiService().fetchDataWithFilters(
                "cancel",
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                filters
        ).enqueue(new Callback<List<Map<String, Object>>>() {
            @Override
            public void onResponse(Call<List<Map<String, Object>>> call, Response<List<Map<String, Object>>> response) {
                swipeRefresh.setRefreshing(false);
                if (response.isSuccessful() && response.body() != null && !response.body().isEmpty()) {
                    Map<String, Object> data = response.body().get(0);
                    updateUI(data);
                }
            }

            @Override
            public void onFailure(Call<List<Map<String, Object>>> call, Throwable t) {
                swipeRefresh.setRefreshing(false);
            }
        });
    }

    private void bindCustomerPhone(String rawPhone) {
        if (rawPhone != null && !rawPhone.isEmpty() && !rawPhone.equalsIgnoreCase("null")) {
            if (rawPhone.toLowerCase().startsWith("phone:")) {
                rawPhone = rawPhone.substring(6).trim();
            }
            final String cleanPhone = rawPhone;
            tvCustomerPhone.setText("Phone: " + cleanPhone);
            tvCustomerPhone.setVisibility(View.VISIBLE);
            tvCustomerPhone.setOnClickListener(v -> {
                Intent dialIntent = new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + cleanPhone));
                startActivity(dialIntent);
            });
        } else {
            tvCustomerPhone.setVisibility(View.GONE);
        }
    }

    private void updateUI(Map<String, Object> data) {
        if (data == null) return;

        // Verify order ownership
        SessionManager sessionManager = new SessionManager(this);
        String currentUserId = sessionManager.getUserId();
        String orderUserId = data.get("user_id") != null ? String.valueOf(data.get("user_id")) : (data.get("uid") != null ? String.valueOf(data.get("uid")) : "");
        if (!currentUserId.isEmpty() && !orderUserId.isEmpty() && !orderUserId.equalsIgnoreCase("null") && !orderUserId.equals(currentUserId)) {
            Toast.makeText(this, "Access Denied: This order belongs to another user account.", Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        this.currentOrderData = data;

        tvOrderNumber.setText(String.valueOf(data.get("order_number")));
        
        Object createdAtObj = data.get("created_at");
        if (createdAtObj == null) createdAtObj = data.get("order_date");
        if (createdAtObj == null) createdAtObj = data.get("purchase_date");
        if (createdAtObj != null && tvOrderDate != null) {
            String formattedDateTime = DateUtils.formatOrderDateTime(String.valueOf(createdAtObj));
            tvOrderDate.setText("Purchased: " + formattedDateTime);
        }

        tvCustomerName.setText(String.valueOf(data.get("customer_name")));
        
        String phoneFromData = data.get("customer_phone") != null ? String.valueOf(data.get("customer_phone")) : null;
        Object addrObj = data.get("delivery_address");
        if ((phoneFromData == null || phoneFromData.isEmpty() || phoneFromData.equalsIgnoreCase("null")) && addrObj instanceof Map) {
            Map<String, Object> addrMap = (Map<String, Object>) addrObj;
            phoneFromData = addrMap.get("phone") != null ? String.valueOf(addrMap.get("phone")) : null;
        }
        bindCustomerPhone(phoneFromData);

        tvPaymentMethod.setText(String.valueOf(data.get("payment_method")));
        tvTotalAmount.setText("₹" + String.valueOf(data.get("final_amount")));

        // Parse Address & Location
        double lat = 0.0, lng = 0.0;
        Object topLatObj = data.get("latitude");
        Object topLngObj = data.get("longitude");
        if (topLatObj instanceof Number) lat = ((Number) topLatObj).doubleValue();
        if (topLngObj instanceof Number) lng = ((Number) topLngObj).doubleValue();

        if (addrObj instanceof Map) {
            Map<String, Object> addrMap = (Map<String, Object>) addrObj;
            tvFullAddress.setText(String.valueOf(addrMap.get("full_address")));
            
            if (lat == 0.0 && lng == 0.0) {
                Object latObj = addrMap.get("latitude");
                Object lngObj = addrMap.get("longitude");
                if (latObj instanceof Number) lat = ((Number) latObj).doubleValue();
                if (lngObj instanceof Number) lng = ((Number) lngObj).doubleValue();
            }
        }

        // Parse Products from order_items OR directly from product_name/product_image (e.g. replace table)
        Object itemsObj = data.get("order_items");
        if (itemsObj instanceof List && !((List<?>) itemsObj).isEmpty()) {
            currentOrderItems = (List<Map<String, Object>>) itemsObj;
            List<Map<String, Object>> items = currentOrderItems;
            String targetProductName = tvProductName.getText().toString();
            Map<String, Object> targetItem = null;

            // Try to find the item that matches the current displayed product name
            for (Map<String, Object> item : items) {
                if (targetProductName.equals(String.valueOf(item.get("product_name")))) {
                    targetItem = item;
                    break;
                }
            }

            // Fallback to first item if no match found
            if (targetItem == null && !items.isEmpty()) {
                targetItem = items.get(0);
            }

            if (targetItem != null) {
                if (targetItem.get("product_id") != null && !String.valueOf(targetItem.get("product_id")).isEmpty()) {
                    currentProductId = String.valueOf(targetItem.get("product_id"));
                }
                tvProductName.setText(String.valueOf(targetItem.get("product_name")));
                String price = String.valueOf(targetItem.get("price_per_unit"));
                
                int qty = 1;
                Object qtyObj = targetItem.get("quantity");
                if (qtyObj instanceof Number) qty = ((Number) qtyObj).intValue();
                
                String size = targetItem.get("product_size") != null ? String.valueOf(targetItem.get("product_size")) : "";
                String cleanSize = ProductModel.getCleanSize(size);
                String priceQtyText = "₹" + price + " | Qty: " + qty;
                if (!cleanSize.isEmpty()) {
                    priceQtyText += " | Size: " + cleanSize;
                }

                String itemStatus = targetItem.get("item_status") != null ? String.valueOf(targetItem.get("item_status")).trim() : "";
                if (itemStatus.equalsIgnoreCase("Replacement Requested") 
                        || itemStatus.equalsIgnoreCase("Replacement Request") 
                        || itemStatus.equalsIgnoreCase("Replaced")) {
                    priceQtyText += " • Replacement Requested";
                }

                tvPriceQty.setText(priceQtyText);

                String imageUrl = String.valueOf(targetItem.get("product_image"));
                Glide.with(this).load(imageUrl).placeholder(R.drawable.ic_headphones).into(ivProduct);
            }
        } else if (data.get("product_name") != null && !String.valueOf(data.get("product_name")).isEmpty()) {
            String pName = String.valueOf(data.get("product_name"));
            tvProductName.setText(pName);

            String price = data.get("price_per_unit") != null ? String.valueOf(data.get("price_per_unit")) : (data.get("final_amount") != null ? String.valueOf(data.get("final_amount")) : "0");
            int qty = 1;
            Object qtyObj = data.get("quantity");
            if (qtyObj instanceof Number) qty = ((Number) qtyObj).intValue();

            String size = data.get("product_size") != null ? String.valueOf(data.get("product_size")) : "";
            String cleanSize = ProductModel.getCleanSize(size);

            String priceQtyText = "₹" + price + " | Qty: " + qty;
            if (!cleanSize.isEmpty()) {
                priceQtyText += " | Size: " + cleanSize;
            }
            tvPriceQty.setText(priceQtyText);

            if (data.get("product_image") != null) {
                String imageUrl = String.valueOf(data.get("product_image"));
                Glide.with(this).load(imageUrl).placeholder(R.drawable.ic_headphones).into(ivProduct);
            }
            if (data.get("product_id") != null) {
                currentProductId = String.valueOf(data.get("product_id"));
            }
        }

        String status = String.valueOf(data.get("order_status"));
        if (status == null || status.equalsIgnoreCase("null") || status.trim().isEmpty()) {
            status = String.valueOf(data.get("status"));
        }
        if (status != null && !status.equalsIgnoreCase("null")) {
            status = status.trim();
        } else {
            status = "Replacement Requested";
        }
        
        updateStepper(status);

        String otpFromData = data.get("delivery_otp") != null ? String.valueOf(data.get("delivery_otp")) : "";
        if ((otpFromData.isEmpty() || "null".equalsIgnoreCase(otpFromData)) && addrObj instanceof Map) {
            Object addrOtp = ((Map<?, ?>) addrObj).get("delivery_otp");
            if (addrOtp != null) otpFromData = String.valueOf(addrOtp);
        }
        String orderNum = data.get("order_number") != null ? String.valueOf(data.get("order_number")) : "";
        bindDeliveryOtp(otpFromData, currentOrderId, orderNum, status);

        // Cancellation Logic: Allow only if Pending
        if (status != null && status.equalsIgnoreCase("Pending")) {
            btnCancelOrder.setVisibility(View.VISIBLE);
            btnCancelOrder.setOnClickListener(v -> showCancelReasonDialog());
        } else {
            btnCancelOrder.setVisibility(View.GONE);
        }

        // Check if there are any eligible items remaining for replacement
        boolean hasEligibleForReplacement = false;
        if (currentOrderItems != null) {
            for (Map<String, Object> item : currentOrderItems) {
                String st = item.get("item_status") != null ? String.valueOf(item.get("item_status")).trim() : "";
                boolean isReplaced = st.equalsIgnoreCase("Replacement Requested") 
                        || st.equalsIgnoreCase("Replacement Request") 
                        || st.equalsIgnoreCase("Replaced");
                if (!isReplaced) {
                    hasEligibleForReplacement = true;
                    break;
                }
            }
        }

        // Replacement Logic: Allow if status is Delivered and at least one item is eligible
        if (status != null && status.equalsIgnoreCase("Delivered") && hasEligibleForReplacement) {
            btnReplaceProduct.setVisibility(View.VISIBLE);
            btnReplaceProduct.setEnabled(true);
            btnReplaceProduct.setText("Replace Product");
            btnReplaceProduct.setOnClickListener(v -> showReplacementReasonDialog());
        } else {
            btnReplaceProduct.setVisibility(View.GONE);
        }
    }

    private void showCancelReasonDialog() {
        if (currentOrderItems == null || currentOrderItems.isEmpty()) {
            Toast.makeText(this, "No products found for cancellation", Toast.LENGTH_SHORT).show();
            return;
        }

        boolean hasEligible = false;
        for (Map<String, Object> item : currentOrderItems) {
            String itemStatus = item.get("item_status") != null ? String.valueOf(item.get("item_status")).trim() : "";
            boolean isCancelled = itemStatus.equalsIgnoreCase("Cancellation Requested") 
                    || itemStatus.equalsIgnoreCase("Cancellation Request") 
                    || itemStatus.equalsIgnoreCase("Cancelled");
            if (!isCancelled) {
                hasEligible = true;
                break;
            }
        }

        if (!hasEligible) {
            Toast.makeText(this, "All products in this order have already been requested for cancellation", Toast.LENGTH_SHORT).show();
            return;
        }

        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_cancel_product, null);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(dialogView)
                .create();

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        RecyclerView rvCancelProducts = dialogView.findViewById(R.id.rvCancelProducts);
        Spinner spinnerReason = dialogView.findViewById(R.id.spinnerReason);
        TextInputEditText etAdditionalReason = dialogView.findViewById(R.id.etAdditionalReason);
        MaterialButton btnSubmitCancellation = dialogView.findViewById(R.id.btnSubmitCancellation);

        rvCancelProducts.setLayoutManager(new LinearLayoutManager(this));
        CancelProductsAdapter adapter = new CancelProductsAdapter(currentOrderItems);
        rvCancelProducts.setAdapter(adapter);

        String[] reasons = {"Changed my mind", "Found better price elsewhere", "Wrong address selected", "Delayed delivery", "Ordered by mistake", "Other"};
        ArrayAdapter<String> spinnerAdapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item, reasons
        );
        spinnerAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinnerReason.setAdapter(spinnerAdapter);

        btnSubmitCancellation.setOnClickListener(v -> {
            List<Map<String, Object>> selectedItems = adapter.getSelectedItems();
            if (selectedItems.isEmpty()) {
                Toast.makeText(this, "Please select at least one product to cancel", Toast.LENGTH_SHORT).show();
                return;
            }

            btnSubmitCancellation.setEnabled(false);
            btnSubmitCancellation.setText("Submitting...");

            String selectedReason = spinnerReason.getSelectedItem() != null ? spinnerReason.getSelectedItem().toString() : "Other";
            String additionalNotes = etAdditionalReason.getText() != null ? etAdditionalReason.getText().toString().trim() : "";
            String finalReason = selectedReason;
            if (!additionalNotes.isEmpty()) {
                finalReason += " - " + additionalNotes;
            }

            dialog.dismiss();
            submitCancellationToSupabase(selectedItems, finalReason);
        });

        dialog.show();
    }

    private void submitCancellationToSupabase(List<Map<String, Object>> selectedItems, String reason) {
        if (currentOrderId == null || currentOrderId.isEmpty()) {
            Toast.makeText(this, "Something went wrong.", Toast.LENGTH_SHORT).show();
            return;
        }

        btnCancelOrder.setEnabled(false);
        btnCancelOrder.setText("PROCESSING...");

        SessionManager sessionManager = new SessionManager(this);
        String authHeader = "Bearer " + sessionManager.getToken();

        // 1. Gather all customer & order level values with multi-level fallbacks (never null)
        String custName = (currentOrderData != null && currentOrderData.get("customer_name") != null)
                ? String.valueOf(currentOrderData.get("customer_name")) : "";
        if ((custName == null || custName.isEmpty()) && tvCustomerName.getText() != null) {
            custName = tvCustomerName.getText().toString().trim();
        }
        if ((custName == null || custName.isEmpty()) && getIntent() != null && getIntent().getStringExtra("customer_name") != null) {
            custName = getIntent().getStringExtra("customer_name");
        }
        if (custName == null || custName.isEmpty()) {
            custName = sessionManager.getUserName() != null ? sessionManager.getUserName() : "Customer";
        }

        String custPhone = (currentOrderData != null && currentOrderData.get("customer_phone") != null)
                ? String.valueOf(currentOrderData.get("customer_phone")) : "";
        if ((custPhone == null || custPhone.isEmpty()) && tvCustomerPhone.getText() != null) {
            String rawPhone = tvCustomerPhone.getText().toString().trim();
            if (rawPhone.toLowerCase().startsWith("phone:")) {
                rawPhone = rawPhone.substring(6).trim();
            }
            custPhone = rawPhone;
        }
        if ((custPhone == null || custPhone.isEmpty()) && getIntent() != null && getIntent().getStringExtra("customer_phone") != null) {
            custPhone = getIntent().getStringExtra("customer_phone");
        }

        String custEmail = (currentOrderData != null && currentOrderData.get("customer_email") != null)
                ? String.valueOf(currentOrderData.get("customer_email")) : "";
        if (custEmail.isEmpty()) {
            custEmail = sessionManager.getUserEmail() != null ? sessionManager.getUserEmail() : "";
        }

        String fullAddrStr = tvFullAddress.getText() != null ? tvFullAddress.getText().toString().trim() : "";
        if (fullAddrStr.isEmpty() && getIntent() != null && getIntent().getStringExtra("full_address") != null) {
            fullAddrStr = getIntent().getStringExtra("full_address");
        }

        Object deliveryAddrObj = (currentOrderData != null && currentOrderData.get("delivery_address") != null)
                ? currentOrderData.get("delivery_address") : null;
        if (deliveryAddrObj == null) {
            Map<String, Object> fallbackAddrMap = new HashMap<>();
            fallbackAddrMap.put("full_address", fullAddrStr);
            fallbackAddrMap.put("phone", custPhone);
            fallbackAddrMap.put("full_name", custName);
            if (getIntent() != null) {
                fallbackAddrMap.put("latitude", getIntent().getDoubleExtra("latitude", 0.0));
                fallbackAddrMap.put("longitude", getIntent().getDoubleExtra("longitude", 0.0));
            }
            deliveryAddrObj = fallbackAddrMap;
        }

        String totalAmountStr = tvTotalAmount.getText() != null ? tvTotalAmount.getText().toString().replace("₹", "").trim() : "";
        if (totalAmountStr.isEmpty() && getIntent() != null && getIntent().getStringExtra("final_amount") != null) {
            totalAmountStr = getIntent().getStringExtra("final_amount");
        }
        if (totalAmountStr.isEmpty()) totalAmountStr = "0";

        Object finalAmountVal = (currentOrderData != null && currentOrderData.get("final_amount") != null)
                ? currentOrderData.get("final_amount") : totalAmountStr;
        Object totalMrpVal = (currentOrderData != null && currentOrderData.get("total_mrp") != null)
                ? currentOrderData.get("total_mrp") : finalAmountVal;
        Object totalDiscountVal = (currentOrderData != null && currentOrderData.get("total_discount") != null)
                ? currentOrderData.get("total_discount") : "0";
        Object deliveryFeeVal = (currentOrderData != null && currentOrderData.get("delivery_fee") != null)
                ? currentOrderData.get("delivery_fee") : "0";

        Object orderStatusVal = (currentOrderData != null && currentOrderData.get("order_status") != null)
                ? currentOrderData.get("order_status") : (getIntent() != null && getIntent().getStringExtra("status") != null ? getIntent().getStringExtra("status") : "Pending");

        Object paymentMethodVal = (currentOrderData != null && currentOrderData.get("payment_method") != null)
                ? currentOrderData.get("payment_method") : (tvPaymentMethod.getText() != null ? tvPaymentMethod.getText().toString() : "COD");
        Object paymentStatusVal = (currentOrderData != null && currentOrderData.get("payment_status") != null)
                ? currentOrderData.get("payment_status") : "Pending";
        Object paymentTypeVal = (currentOrderData != null && currentOrderData.get("payment_type") != null)
                ? currentOrderData.get("payment_type") : "Cash on Delivery";

        String userId = sessionManager.getUserId();
        if ((userId == null || userId.isEmpty()) && currentOrderData != null && currentOrderData.get("user_id") != null) {
            userId = String.valueOf(currentOrderData.get("user_id"));
        }

        List<Map<String, Object>> cancelRows = new ArrayList<>();
        for (Map<String, Object> item : selectedItems) {
            Map<String, Object> row = new HashMap<>();

            Map<String, Object> selectedItemDetail = new HashMap<>(item);
            selectedItemDetail.put("item_status", "Cancellation Requested");
            List<Map<String, Object>> singleItemOrderItems = new ArrayList<>();
            singleItemOrderItems.add(selectedItemDetail);

            row.put("order_id", currentOrderId);
            row.put("order_number", (currentOrderData != null && currentOrderData.get("order_number") != null)
                    ? String.valueOf(currentOrderData.get("order_number")) : tvOrderNumber.getText().toString());
            row.put("user_id", userId != null ? userId : "");

            row.put("customer_name", custName);
            row.put("customer_email", custEmail);
            row.put("customer_phone", custPhone);
            row.put("delivery_address", deliveryAddrObj);
            row.put("full_address", fullAddrStr);
            row.put("total_mrp", safeNumeric(totalMrpVal));
            row.put("order_items", singleItemOrderItems);
            row.put("total_discount", safeNumeric(totalDiscountVal));
            row.put("delivery_fee", safeNumeric(deliveryFeeVal));
            row.put("final_amount", safeNumeric(finalAmountVal));
            row.put("order_status", orderStatusVal);
            row.put("cancellation_reason", reason);
            row.put("reason", reason);

            row.put("payment_method", paymentMethodVal);
            row.put("payment_status", paymentStatusVal);
            row.put("payment_type", paymentTypeVal);

            Object latVal = (currentOrderData != null && currentOrderData.get("latitude") != null)
                    ? currentOrderData.get("latitude") : (getIntent() != null ? getIntent().getDoubleExtra("latitude", 0.0) : 0.0);
            Object lngVal = (currentOrderData != null && currentOrderData.get("longitude") != null)
                    ? currentOrderData.get("longitude") : (getIntent() != null ? getIntent().getDoubleExtra("longitude", 0.0) : 0.0);
            if (latVal instanceof Number && ((Number) latVal).doubleValue() != 0.0) {
                row.put("latitude", ((Number) latVal).doubleValue());
            }
            if (lngVal instanceof Number && ((Number) lngVal).doubleValue() != 0.0) {
                row.put("longitude", ((Number) lngVal).doubleValue());
            }

            double itemPrice = safeNumeric(item.get("price_per_unit"));
            if (itemPrice == 0.0 && item.get("price") != null) {
                itemPrice = safeNumeric(item.get("price"));
            }
            if (itemPrice == 0.0 && item.get("final_amount") != null) {
                itemPrice = safeNumeric(item.get("final_amount"));
            }

            int qty = 1;
            Object qtyObj = item.get("quantity");
            if (qtyObj instanceof Number) {
                qty = ((Number) qtyObj).intValue();
            } else if (qtyObj != null) {
                try {
                    qty = Integer.parseInt(String.valueOf(qtyObj).replaceAll("[^0-9]", ""));
                } catch (Exception ignored) {}
            }

            double itemTotal = itemPrice * qty;

            row.put("product_id", item.get("product_id") != null ? String.valueOf(item.get("product_id")) : "");
            row.put("product_name", item.get("product_name") != null ? String.valueOf(item.get("product_name")) : "");
            row.put("product_image", item.get("product_image") != null ? String.valueOf(item.get("product_image")) : "");
            row.put("price_per_unit", itemPrice);
            row.put("quantity", qty);
            row.put("total_mrp", itemTotal);
            row.put("final_amount", itemTotal);

            String size = item.get("product_size") != null ? String.valueOf(item.get("product_size")) : "";
            row.put("product_size", size);

            row.put("status", "Cancellation Requested");

            cancelRows.add(row);
        }

        Log.d("OrderDetailsActivity", "==================== CANCEL TABLE COLUMNS & ROW DETAILS ====================");
        for (int i = 0; i < cancelRows.size(); i++) {
            Map<String, Object> row = cancelRows.get(i);
            Log.d("OrderDetailsActivity", "--- CANCEL ROW ITEM #" + (i + 1) + " COLUMNS ---");
            for (Map.Entry<String, Object> entry : row.entrySet()) {
                Log.d("OrderDetailsActivity", "Column: [" + entry.getKey() + "] => Value: " + entry.getValue());
            }
        }

        SupabaseClient.getApiService().addData(
                "cancel",
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                "return=representation",
                cancelRows
        ).enqueue(new Callback<List<Map<String, Object>>>() {
            @Override
            public void onResponse(Call<List<Map<String, Object>>> call, Response<List<Map<String, Object>>> response) {
                if (response.isSuccessful()) {
                    Toast.makeText(OrderDetailsActivity.this, "Cancellation Request Submitted Successfully", Toast.LENGTH_SHORT).show();
                    deleteOrUpdateOrderFromSupabaseForCancel(authHeader, selectedItems, reason);
                } else {
                    String errStr = "";
                    try {
                        if (response.errorBody() != null) errStr = response.errorBody().string();
                    } catch (Exception ignored) {}
                    Log.e("OrderDetailsActivity", "Cancel insert error " + response.code() + ": " + errStr);
                    Toast.makeText(OrderDetailsActivity.this, "Cancel Response (" + response.code() + "): " + errStr, Toast.LENGTH_LONG).show();
                    deleteOrUpdateOrderFromSupabaseForCancel(authHeader, selectedItems, reason);
                }
            }

            @Override
            public void onFailure(Call<List<Map<String, Object>>> call, Throwable t) {
                Log.e("OrderDetailsActivity", "Cancel insert network failure: " + t.getMessage());
                Toast.makeText(OrderDetailsActivity.this, "Network Failure: " + t.getMessage(), Toast.LENGTH_LONG).show();
                deleteOrUpdateOrderFromSupabaseForCancel(authHeader, selectedItems, reason);
            }
        });
    }

    private Map<String, Object> calculateNewOrderTotals(List<Map<String, Object>> remainingItems) {
        double newTotalAmount = 0.0;
        double newTotalMrp = 0.0;

        if (remainingItems != null) {
            for (Map<String, Object> item : remainingItems) {
                double price = safeNumeric(item.get("price_per_unit"));
                if (price == 0.0 && item.get("price") != null) {
                    price = safeNumeric(item.get("price"));
                }
                if (price == 0.0 && item.get("final_amount") != null) {
                    price = safeNumeric(item.get("final_amount"));
                }

                double mrp = safeNumeric(item.get("mrp"));
                if (mrp == 0.0) mrp = price;

                int qty = 1;
                Object qtyObj = item.get("quantity");
                if (qtyObj instanceof Number) {
                    qty = ((Number) qtyObj).intValue();
                } else if (qtyObj != null) {
                    try {
                        qty = Integer.parseInt(String.valueOf(qtyObj).replaceAll("[^0-9]", ""));
                    } catch (Exception ignored) {}
                }

                newTotalAmount += (price * qty);
                newTotalMrp += (mrp * qty);
            }
        }

        double deliveryFee = 0.0;
        if (currentOrderData != null && currentOrderData.get("delivery_fee") != null) {
            deliveryFee = safeNumeric(currentOrderData.get("delivery_fee"));
        }
        newTotalAmount += deliveryFee;

        Map<String, Object> result = new HashMap<>();
        result.put("final_amount", newTotalAmount);
        result.put("total_mrp", newTotalMrp);
        return result;
    }

    private void deleteOrUpdateOrderFromSupabaseForCancel(String authHeader, List<Map<String, Object>> selectedItems, String reason) {
        btnCancelOrder.setEnabled(true);
        btnCancelOrder.setText("Cancel Order");

        List<Map<String, Object>> remainingOrderItems = new ArrayList<>();
        if (currentOrderItems != null) {
            for (Map<String, Object> item : currentOrderItems) {
                String pId = item.get("product_id") != null ? String.valueOf(item.get("product_id")) : "";
                String pName = item.get("product_name") != null ? String.valueOf(item.get("product_name")) : "";

                boolean isSelectedForCancel = false;
                if (selectedItems != null) {
                    for (Map<String, Object> sel : selectedItems) {
                        String selId = sel.get("product_id") != null ? String.valueOf(sel.get("product_id")) : "";
                        String selName = sel.get("product_name") != null ? String.valueOf(sel.get("product_name")) : "";
                        if ((!pId.isEmpty() && pId.equalsIgnoreCase(selId)) || (!pName.isEmpty() && pName.equalsIgnoreCase(selName))) {
                            isSelectedForCancel = true;
                            break;
                        }
                    }
                }

                if (!isSelectedForCancel) {
                    remainingOrderItems.add(item);
                }
            }
        }

        if (remainingOrderItems.isEmpty()) {
            SupabaseClient.getApiService().deleteData(
                    "orders",
                    SupabaseClient.SUPABASE_ANON_KEY,
                    authHeader,
                    "eq." + currentOrderId
            ).enqueue(new Callback<ResponseBody>() {
                @Override
                public void onResponse(Call<ResponseBody> call, Response<ResponseBody> response) {
                    finish();
                }

                @Override
                public void onFailure(Call<ResponseBody> call, Throwable t) {
                    finish();
                }
            });
        } else {
            Map<String, Object> totals = calculateNewOrderTotals(remainingOrderItems);
            double newFinalAmount = (double) totals.get("final_amount");
            double newTotalMrp = (double) totals.get("total_mrp");

            Map<String, Object> updateData = new HashMap<>();
            updateData.put("order_items", remainingOrderItems);
            updateData.put("final_amount", newFinalAmount);
            updateData.put("total_mrp", newTotalMrp);

            Map<String, String> filters = new HashMap<>();
            filters.put("id", "eq." + currentOrderId);

            SupabaseClient.getApiService().updateDataByColumn(
                    "orders",
                    SupabaseClient.SUPABASE_ANON_KEY,
                    authHeader,
                    filters,
                    updateData
            ).enqueue(new Callback<ResponseBody>() {
                @Override
                public void onResponse(Call<ResponseBody> call, Response<ResponseBody> response) {
                    fetchOrderDetails();
                }

                @Override
                public void onFailure(Call<ResponseBody> call, Throwable t) {
                    fetchOrderDetails();
                }
            });
        }
    }

    private void showReplacementReasonDialog() {
        if (currentOrderItems == null || currentOrderItems.isEmpty()) {
            Toast.makeText(this, "No products found for replacement", Toast.LENGTH_SHORT).show();
            return;
        }

        boolean hasEligible = false;
        for (Map<String, Object> item : currentOrderItems) {
            String itemStatus = item.get("item_status") != null ? String.valueOf(item.get("item_status")).trim() : "";
            boolean isReplaced = itemStatus.equalsIgnoreCase("Replacement Requested") 
                    || itemStatus.equalsIgnoreCase("Replacement Request") 
                    || itemStatus.equalsIgnoreCase("Replaced");
            if (!isReplaced) {
                hasEligible = true;
                break;
            }
        }

        if (!hasEligible) {
            Toast.makeText(this, "All products in this order have already been requested for replacement", Toast.LENGTH_SHORT).show();
            return;
        }

        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_replace_product, null);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(dialogView)
                .create();

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        RecyclerView rvReplaceProducts = dialogView.findViewById(R.id.rvReplaceProducts);
        Spinner spinnerReason = dialogView.findViewById(R.id.spinnerReason);
        TextInputEditText etAdditionalReason = dialogView.findViewById(R.id.etAdditionalReason);
        MaterialButton btnSubmitReplacement = dialogView.findViewById(R.id.btnSubmitReplacement);

        rvReplaceProducts.setLayoutManager(new LinearLayoutManager(this));
        ReplaceProductsAdapter adapter = new ReplaceProductsAdapter(currentOrderItems);
        rvReplaceProducts.setAdapter(adapter);

        String[] reasons = {"Defective/Damaged product", "Wrong item received", "Size/Fit issue", "Quality not as expected", "Other"};
        ArrayAdapter<String> spinnerAdapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item, reasons
        );
        spinnerAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinnerReason.setAdapter(spinnerAdapter);

        btnSubmitReplacement.setOnClickListener(v -> {
            List<Map<String, Object>> selectedItems = adapter.getSelectedItems();
            if (selectedItems.isEmpty()) {
                Toast.makeText(this, "Please select at least one product to replace", Toast.LENGTH_SHORT).show();
                return;
            }

            btnSubmitReplacement.setEnabled(false);
            btnSubmitReplacement.setText("Submitting...");

            String selectedReason = spinnerReason.getSelectedItem() != null ? spinnerReason.getSelectedItem().toString() : "Other";
            String additionalNotes = etAdditionalReason.getText() != null ? etAdditionalReason.getText().toString().trim() : "";
            String finalReason = selectedReason;
            if (!additionalNotes.isEmpty()) {
                finalReason += " - " + additionalNotes;
            }

            dialog.dismiss();
            submitReplacementToSupabase(selectedItems, finalReason);
        });

        dialog.show();
    }

    private double safeNumeric(Object val) {
        if (val == null) return 0.0;
        if (val instanceof Number) return ((Number) val).doubleValue();
        try {
            String str = String.valueOf(val).replaceAll("[^0-9.]", "").trim();
            if (str.isEmpty()) return 0.0;
            return Double.parseDouble(str);
        } catch (Exception e) {
            return 0.0;
        }
    }

    private void submitReplacementToSupabase(List<Map<String, Object>> selectedItems, String reason) {
        if (currentOrderId == null || currentOrderId.isEmpty()) {
            Toast.makeText(this, "Something went wrong.", Toast.LENGTH_SHORT).show();
            return;
        }

        btnReplaceProduct.setEnabled(false);
        btnReplaceProduct.setText("PROCESSING...");

        SessionManager sessionManager = new SessionManager(this);
        String authHeader = "Bearer " + sessionManager.getToken();

        // 1. Gather all customer & order level values with multi-level fallbacks (never null)
        String custName = (currentOrderData != null && currentOrderData.get("customer_name") != null)
                ? String.valueOf(currentOrderData.get("customer_name")) : "";
        if ((custName == null || custName.isEmpty()) && tvCustomerName.getText() != null) {
            custName = tvCustomerName.getText().toString().trim();
        }
        if ((custName == null || custName.isEmpty()) && getIntent() != null && getIntent().getStringExtra("customer_name") != null) {
            custName = getIntent().getStringExtra("customer_name");
        }
        if (custName == null || custName.isEmpty()) {
            custName = sessionManager.getUserName() != null ? sessionManager.getUserName() : "Customer";
        }

        String custPhone = (currentOrderData != null && currentOrderData.get("customer_phone") != null)
                ? String.valueOf(currentOrderData.get("customer_phone")) : "";
        if ((custPhone == null || custPhone.isEmpty()) && tvCustomerPhone.getText() != null) {
            String rawPhone = tvCustomerPhone.getText().toString().trim();
            if (rawPhone.toLowerCase().startsWith("phone:")) {
                rawPhone = rawPhone.substring(6).trim();
            }
            custPhone = rawPhone;
        }
        if ((custPhone == null || custPhone.isEmpty()) && getIntent() != null && getIntent().getStringExtra("customer_phone") != null) {
            custPhone = getIntent().getStringExtra("customer_phone");
        }

        String custEmail = (currentOrderData != null && currentOrderData.get("customer_email") != null)
                ? String.valueOf(currentOrderData.get("customer_email")) : "";
        if (custEmail.isEmpty()) {
            custEmail = sessionManager.getUserEmail() != null ? sessionManager.getUserEmail() : "";
        }

        String fullAddrStr = tvFullAddress.getText() != null ? tvFullAddress.getText().toString().trim() : "";
        if (fullAddrStr.isEmpty() && getIntent() != null && getIntent().getStringExtra("full_address") != null) {
            fullAddrStr = getIntent().getStringExtra("full_address");
        }

        Object deliveryAddrObj = (currentOrderData != null && currentOrderData.get("delivery_address") != null)
                ? currentOrderData.get("delivery_address") : null;
        if (deliveryAddrObj == null) {
            Map<String, Object> fallbackAddrMap = new HashMap<>();
            fallbackAddrMap.put("full_address", fullAddrStr);
            fallbackAddrMap.put("phone", custPhone);
            fallbackAddrMap.put("full_name", custName);
            if (getIntent() != null) {
                fallbackAddrMap.put("latitude", getIntent().getDoubleExtra("latitude", 0.0));
                fallbackAddrMap.put("longitude", getIntent().getDoubleExtra("longitude", 0.0));
            }
            deliveryAddrObj = fallbackAddrMap;
        }

        String totalAmountStr = tvTotalAmount.getText() != null ? tvTotalAmount.getText().toString().replace("₹", "").trim() : "";
        if (totalAmountStr.isEmpty() && getIntent() != null && getIntent().getStringExtra("final_amount") != null) {
            totalAmountStr = getIntent().getStringExtra("final_amount");
        }
        if (totalAmountStr.isEmpty()) totalAmountStr = "0";

        Object finalAmountVal = (currentOrderData != null && currentOrderData.get("final_amount") != null)
                ? currentOrderData.get("final_amount") : totalAmountStr;
        Object totalMrpVal = (currentOrderData != null && currentOrderData.get("total_mrp") != null)
                ? currentOrderData.get("total_mrp") : finalAmountVal;
        Object totalDiscountVal = (currentOrderData != null && currentOrderData.get("total_discount") != null)
                ? currentOrderData.get("total_discount") : "0";
        Object deliveryFeeVal = (currentOrderData != null && currentOrderData.get("delivery_fee") != null)
                ? currentOrderData.get("delivery_fee") : "0";

        Object orderStatusVal = (currentOrderData != null && currentOrderData.get("order_status") != null)
                ? currentOrderData.get("order_status") : (getIntent() != null && getIntent().getStringExtra("status") != null ? getIntent().getStringExtra("status") : "Delivered");

        Object paymentMethodVal = (currentOrderData != null && currentOrderData.get("payment_method") != null)
                ? currentOrderData.get("payment_method") : (tvPaymentMethod.getText() != null ? tvPaymentMethod.getText().toString() : "COD");
        Object paymentStatusVal = (currentOrderData != null && currentOrderData.get("payment_status") != null)
                ? currentOrderData.get("payment_status") : "Completed";
        Object paymentTypeVal = (currentOrderData != null && currentOrderData.get("payment_type") != null)
                ? currentOrderData.get("payment_type") : "Cash on Delivery";

        String userId = sessionManager.getUserId();
        if ((userId == null || userId.isEmpty()) && currentOrderData != null && currentOrderData.get("user_id") != null) {
            userId = String.valueOf(currentOrderData.get("user_id"));
        }

        List<Map<String, Object>> replaceRows = new ArrayList<>();
        for (Map<String, Object> item : selectedItems) {
            Map<String, Object> row = new HashMap<>();

            // Create order_items list containing ONLY the user selected product detail
            Map<String, Object> selectedItemDetail = new HashMap<>(item);
            selectedItemDetail.put("item_status", "Replacement Requested");
            List<Map<String, Object>> singleItemOrderItems = new ArrayList<>();
            singleItemOrderItems.add(selectedItemDetail);

            row.put("order_id", currentOrderId);
            row.put("order_number", (currentOrderData != null && currentOrderData.get("order_number") != null)
                    ? String.valueOf(currentOrderData.get("order_number")) : tvOrderNumber.getText().toString());
            row.put("user_id", userId != null ? userId : "");

            row.put("customer_name", custName);
            row.put("customer_email", custEmail);
            row.put("customer_phone", custPhone);
            row.put("delivery_address", deliveryAddrObj);
            row.put("full_address", fullAddrStr);
            row.put("total_mrp", safeNumeric(totalMrpVal));
            row.put("order_items", singleItemOrderItems);
            row.put("total_discount", safeNumeric(totalDiscountVal));
            row.put("delivery_fee", safeNumeric(deliveryFeeVal));
            row.put("final_amount", safeNumeric(finalAmountVal));
            row.put("order_status", orderStatusVal);
            row.put("replacement_reason", reason);
            row.put("reason", reason);

            row.put("payment_method", paymentMethodVal);
            row.put("payment_status", paymentStatusVal);
            row.put("payment_type", paymentTypeVal);

            Object latVal = (currentOrderData != null && currentOrderData.get("latitude") != null)
                    ? currentOrderData.get("latitude") : (getIntent() != null ? getIntent().getDoubleExtra("latitude", 0.0) : 0.0);
            Object lngVal = (currentOrderData != null && currentOrderData.get("longitude") != null)
                    ? currentOrderData.get("longitude") : (getIntent() != null ? getIntent().getDoubleExtra("longitude", 0.0) : 0.0);
            if (latVal instanceof Number && ((Number) latVal).doubleValue() != 0.0) {
                row.put("latitude", ((Number) latVal).doubleValue());
            }
            if (lngVal instanceof Number && ((Number) lngVal).doubleValue() != 0.0) {
                row.put("longitude", ((Number) lngVal).doubleValue());
            }

            double itemPrice = safeNumeric(item.get("price_per_unit"));
            if (itemPrice == 0.0 && item.get("price") != null) {
                itemPrice = safeNumeric(item.get("price"));
            }
            if (itemPrice == 0.0 && item.get("final_amount") != null) {
                itemPrice = safeNumeric(item.get("final_amount"));
            }

            int qty = 1;
            Object qtyObj = item.get("quantity");
            if (qtyObj instanceof Number) {
                qty = ((Number) qtyObj).intValue();
            } else if (qtyObj != null) {
                try {
                    qty = Integer.parseInt(String.valueOf(qtyObj).replaceAll("[^0-9]", ""));
                } catch (Exception ignored) {}
            }

            double itemTotal = itemPrice * qty;

            row.put("product_id", item.get("product_id") != null ? String.valueOf(item.get("product_id")) : "");
            row.put("product_name", item.get("product_name") != null ? String.valueOf(item.get("product_name")) : "");
            row.put("product_image", item.get("product_image") != null ? String.valueOf(item.get("product_image")) : "");
            row.put("price_per_unit", itemPrice);
            row.put("quantity", qty);
            row.put("total_mrp", itemTotal);
            row.put("final_amount", itemTotal);

            String size = item.get("product_size") != null ? String.valueOf(item.get("product_size")) : "";
            row.put("product_size", size);

            row.put("status", "Replacement Requested");

            replaceRows.add(row);
        }

        // Print each column and value of the order table row one by one in Logcat
        Log.d("OrderDetailsActivity", "==================== ORDER TABLE COLUMNS & ROW DETAILS ====================");
        if (currentOrderData != null && !currentOrderData.isEmpty()) {
            Log.d("OrderDetailsActivity", "--- RAW currentOrderData COLUMNS ---");
            for (Map.Entry<String, Object> entry : currentOrderData.entrySet()) {
                Log.d("OrderDetailsActivity", "RAW COLUMN -> Key: [" + entry.getKey() + "], Value: " + entry.getValue());
            }
        }

        for (int i = 0; i < replaceRows.size(); i++) {
            Map<String, Object> row = replaceRows.get(i);
            Log.d("OrderDetailsActivity", "--- REPLACE ROW ITEM #" + (i + 1) + " COLUMNS ---");
            for (Map.Entry<String, Object> entry : row.entrySet()) {
                String colName = entry.getKey();
                Object colValue = entry.getValue();
                Log.d("OrderDetailsActivity", "Column: [" + colName + "] => Value: " + (colValue != null ? colValue.toString() : "NULL"));
            }
            Log.d("OrderDetailsActivity", "--------------------------------------------------");
        }
        Log.d("OrderDetailsActivity", "==========================================================================");

        // Submit all details to 'replace' table in Supabase and delete/update from 'orders' table
        SupabaseClient.getApiService().addData(
                "replace",
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                "return=representation",
                replaceRows
        ).enqueue(new Callback<List<Map<String, Object>>>() {
            @Override
            public void onResponse(Call<List<Map<String, Object>>> call, Response<List<Map<String, Object>>> response) {
                if (response.isSuccessful()) {
                    Toast.makeText(OrderDetailsActivity.this, "Replacement Request Submitted Successfully", Toast.LENGTH_SHORT).show();
                    deleteOrUpdateOrderFromSupabase(authHeader, selectedItems, reason);
                } else {
                    String errStr = "";
                    try {
                        if (response.errorBody() != null) {
                            errStr = response.errorBody().string();
                        }
                    } catch (Exception ignored) {}

                    Log.e("OrderDetailsActivity", "Replace insert error " + response.code() + ": " + errStr);
                    Toast.makeText(OrderDetailsActivity.this, "Replace Response (" + response.code() + "): " + errStr, Toast.LENGTH_LONG).show();

                    deleteOrUpdateOrderFromSupabase(authHeader, selectedItems, reason);
                }
            }

            @Override
            public void onFailure(Call<List<Map<String, Object>>> call, Throwable t) {
                Log.e("OrderDetailsActivity", "Replace insert network failure: " + t.getMessage());
                Toast.makeText(OrderDetailsActivity.this, "Network Failure: " + t.getMessage(), Toast.LENGTH_LONG).show();
                deleteOrUpdateOrderFromSupabase(authHeader, selectedItems, reason);
            }
        });
    }

    private void deleteOrUpdateOrderFromSupabase(String authHeader, List<Map<String, Object>> selectedItems, String reason) {
        btnReplaceProduct.setEnabled(true);
        btnReplaceProduct.setText("Replace Product");

        List<Map<String, Object>> remainingOrderItems = new ArrayList<>();
        if (currentOrderItems != null) {
            for (Map<String, Object> item : currentOrderItems) {
                String pId = item.get("product_id") != null ? String.valueOf(item.get("product_id")) : "";
                String pName = item.get("product_name") != null ? String.valueOf(item.get("product_name")) : "";

                boolean isSelectedForReplacement = false;
                if (selectedItems != null) {
                    for (Map<String, Object> sel : selectedItems) {
                        String selId = sel.get("product_id") != null ? String.valueOf(sel.get("product_id")) : "";
                        String selName = sel.get("product_name") != null ? String.valueOf(sel.get("product_name")) : "";
                        if ((!pId.isEmpty() && pId.equalsIgnoreCase(selId)) || (!pName.isEmpty() && pName.equalsIgnoreCase(selName))) {
                            isSelectedForReplacement = true;
                            break;
                        }
                    }
                }

                if (!isSelectedForReplacement) {
                    remainingOrderItems.add(item);
                }
            }
        }

        String orderNumStr = tvOrderNumber.getText() != null ? tvOrderNumber.getText().toString() : "";
        String customerNameStr = tvCustomerName.getText() != null ? tvCustomerName.getText().toString() : "";

        // If all items replaced or no remaining items -> Delete row from 'orders' table in Supabase!
        if (remainingOrderItems.isEmpty()) {
            SupabaseClient.getApiService().deleteData(
                    "orders",
                    SupabaseClient.SUPABASE_ANON_KEY,
                    authHeader,
                    "eq." + currentOrderId
            ).enqueue(new Callback<ResponseBody>() {
                @Override
                public void onResponse(Call<ResponseBody> call, Response<ResponseBody> response) {
                    finish();
                }

                @Override
                public void onFailure(Call<ResponseBody> call, Throwable t) {
                    finish();
                }
            });
        } else {
            // Some other items remain -> Update orders table with remaining order_items and updated final_amount/total_mrp
            Map<String, Object> totals = calculateNewOrderTotals(remainingOrderItems);
            double newFinalAmount = (double) totals.get("final_amount");
            double newTotalMrp = (double) totals.get("total_mrp");

            Map<String, Object> updateData = new HashMap<>();
            updateData.put("order_items", remainingOrderItems);
            updateData.put("final_amount", newFinalAmount);
            updateData.put("total_mrp", newTotalMrp);

            Map<String, String> filters = new HashMap<>();
            filters.put("id", "eq." + currentOrderId);

            SupabaseClient.getApiService().updateDataByColumn(
                    "orders",
                    SupabaseClient.SUPABASE_ANON_KEY,
                    authHeader,
                    filters,
                    updateData
            ).enqueue(new Callback<ResponseBody>() {
                @Override
                public void onResponse(Call<ResponseBody> call, Response<ResponseBody> response) {
                    fetchOrderDetails();
                }

                @Override
                public void onFailure(Call<ResponseBody> call, Throwable t) {
                    fetchOrderDetails();
                }
            });
        }
    }

    private void updateStepper(String status) {
        if (status == null || status.equalsIgnoreCase("null")) return;
        status = status.trim();

        int activeColor = ContextCompat.getColor(this, R.color.savings_green);
        ColorStateList activeTint = ColorStateList.valueOf(activeColor);

        resetStepper();

        // 1. Reset default labels
        labelConfirmed.setText("Order Confirmed");
        subConfirmed.setText("Your order has been verified");
        labelShipped.setText("Order Shipped");
        subShipped.setText("Package is on the way");
        labelDelivered.setText("Order Delivered");
        subDelivered.setText("Package delivered successfully");

        // 2. Check if status is a Replacement Status
        if (status.equalsIgnoreCase("Replacement Requested") || status.equalsIgnoreCase("Replacement Request") || status.equalsIgnoreCase("Pending Replacement")) {
            setStepActive(dotConfirmed, linePlaced, labelConfirmed, subConfirmed, activeTint);
            labelConfirmed.setText("Replacement Requested");
            subConfirmed.setText("Your request is under review");
            labelShipped.setText("Replacement Approved");
            subShipped.setText("Awaiting seller approval");
            labelDelivered.setText("Replacement Delivered");
            subDelivered.setText("Pending delivery");
        } else if (status.equalsIgnoreCase("Replacement Approved") || status.equalsIgnoreCase("Approved") || status.equalsIgnoreCase("Replacement Processing")) {
            setStepActive(dotConfirmed, linePlaced, labelConfirmed, subConfirmed, activeTint);
            setStepActive(dotShipped, lineConfirmed, labelShipped, subShipped, activeTint);
            labelConfirmed.setText("Replacement Requested");
            subConfirmed.setText("Your request was submitted");
            labelShipped.setText("Replacement Approved");
            subShipped.setText("Request approved by seller");
            labelDelivered.setText("Replacement Delivered");
            subDelivered.setText("Pending pickup & delivery");
        } else if (status.equalsIgnoreCase("Pickup Scheduled")) {
            setStepActive(dotConfirmed, linePlaced, labelConfirmed, subConfirmed, activeTint);
            setStepActive(dotShipped, lineConfirmed, labelShipped, subShipped, activeTint);
            labelConfirmed.setText("Replacement Approved");
            subConfirmed.setText("Approved by seller");
            labelShipped.setText("Pickup Scheduled");
            subShipped.setText("Courier partner assigned for pickup");
            labelDelivered.setText("Replacement Delivered");
            subDelivered.setText("Pending pickup & delivery");
        } else if (status.equalsIgnoreCase("Item Picked Up") || status.equalsIgnoreCase("Picked Up")) {
            setStepActive(dotConfirmed, linePlaced, labelConfirmed, subConfirmed, activeTint);
            setStepActive(dotShipped, lineConfirmed, labelShipped, subShipped, activeTint);
            labelConfirmed.setText("Pickup Scheduled");
            subConfirmed.setText("Courier assigned");
            labelShipped.setText("Item Picked Up");
            subShipped.setText("Product picked up from your address");
            labelDelivered.setText("Replacement Delivered");
            subDelivered.setText("In transit for replacement");
        } else if (status.equalsIgnoreCase("Out for Delivery")) {
            setStepActive(dotConfirmed, linePlaced, labelConfirmed, subConfirmed, activeTint);
            setStepActive(dotShipped, lineConfirmed, labelShipped, subShipped, activeTint);
            labelConfirmed.setText("Item Picked Up");
            subConfirmed.setText("Product picked up");
            labelShipped.setText("Out for Delivery");
            subShipped.setText("Replacement product is out for delivery today");
            labelDelivered.setText("Replacement Delivered");
            subDelivered.setText("Arriving soon");
        } else if (status.equalsIgnoreCase("Replacement Delivered") || status.equalsIgnoreCase("Replaced") || status.equalsIgnoreCase("Completed")) {
            setStepActive(dotConfirmed, linePlaced, labelConfirmed, subConfirmed, activeTint);
            setStepActive(dotShipped, lineConfirmed, labelShipped, subShipped, activeTint);
            setStepActive(dotDelivered, lineShipped, labelDelivered, subDelivered, activeTint);
            labelConfirmed.setText("Item Picked Up");
            subConfirmed.setText("Product picked up");
            labelShipped.setText("Out for Delivery");
            subShipped.setText("Replacement product out for delivery");
            labelDelivered.setText("Replacement Delivered");
            subDelivered.setText("Replacement product delivered successfully");
        } else if (status.equalsIgnoreCase("Replacement Rejected") || status.equalsIgnoreCase("Rejected")) {
            int cancelColor = ContextCompat.getColor(this, R.color.status_cancelled);
            ColorStateList cancelTint = ColorStateList.valueOf(cancelColor);
            setStepActive(dotConfirmed, linePlaced, labelConfirmed, subConfirmed, cancelTint);
            labelConfirmed.setText("Replacement Rejected");
            subConfirmed.setText("Your replacement request was rejected");
        } else {
            // Standard order statuses
            if (status.equalsIgnoreCase("Pending")) {
                labelConfirmed.setText("Order Placed");
                subConfirmed.setText("Order placed successfully, pending confirmation");
            } else if (status.equalsIgnoreCase("Confirmed") || status.equalsIgnoreCase("Ready to Ship") || 
                status.equalsIgnoreCase("Processing") || status.equalsIgnoreCase("Shipped") || 
                status.equalsIgnoreCase("Out for Delivery") || status.equalsIgnoreCase("Delivered")) {
                setStepActive(dotConfirmed, linePlaced, labelConfirmed, subConfirmed, activeTint);
                if (status.equalsIgnoreCase("Processing")) {
                    subConfirmed.setText("Your order is being processed");
                }
            }

            if (status.equalsIgnoreCase("Shipped") || status.equalsIgnoreCase("Out for Delivery") || status.equalsIgnoreCase("Delivered")) {
                setStepActive(dotShipped, lineConfirmed, labelShipped, subShipped, activeTint);
                if (status.equalsIgnoreCase("Out for Delivery")) {
                    labelShipped.setText("Out for Delivery");
                    subShipped.setText("Package is out for delivery today");
                }
            }

            if (status.equalsIgnoreCase("Delivered")) {
                setStepActive(dotDelivered, lineShipped, labelDelivered, subDelivered, activeTint);
            }
            
            if (status.equalsIgnoreCase("Cancelled") || status.equalsIgnoreCase("Out of Stock")) {
                int cancelColor = ContextCompat.getColor(this, R.color.status_cancelled);
                ColorStateList cancelTint = ColorStateList.valueOf(cancelColor);
                setStepActive(dotConfirmed, linePlaced, labelConfirmed, subConfirmed, cancelTint);
                labelConfirmed.setText("Order " + status);
                subConfirmed.setText("This item has been marked as " + status.toLowerCase());
            }
        }
    }

    private void resetStepper() {
        int inactiveColor = Color.parseColor("#E0E0E0");
        dotConfirmed.setBackgroundTintList(ColorStateList.valueOf(inactiveColor));
        dotConfirmed.setImageResource(0);
        dotShipped.setBackgroundTintList(ColorStateList.valueOf(inactiveColor));
        dotShipped.setImageResource(0);
        dotDelivered.setBackgroundTintList(ColorStateList.valueOf(inactiveColor));
        dotDelivered.setImageResource(0);
        linePlaced.setBackgroundColor(inactiveColor);
        lineConfirmed.setBackgroundColor(inactiveColor);
        lineShipped.setBackgroundColor(inactiveColor);
    }

    private void setStepActive(ImageView dot, View line, TextView label, TextView subLabel, ColorStateList tint) {
        dot.setBackgroundTintList(tint);
        dot.setImageResource(R.drawable.ic_check);
        dot.setImageTintList(ColorStateList.valueOf(Color.WHITE));
        if (line != null) line.setBackgroundColor(tint.getDefaultColor());
        label.setTextColor(ContextCompat.getColor(this, R.color.black));
        label.setTypeface(null, Typeface.BOLD);
        if (subLabel != null) subLabel.setTextColor(ContextCompat.getColor(this, R.color.text_subtitle));
    }

    private void openProductDetails() {
        String pName = tvProductName.getText() != null ? tvProductName.getText().toString() : "";
        if (pName.isEmpty() || pName.equals("Product Name")) {
            Toast.makeText(this, "Product details not available", Toast.LENGTH_SHORT).show();
            return;
        }

        ProductModel product = new ProductModel();
        product.setProductName(pName);

        if (currentOrderItems != null && !currentOrderItems.isEmpty()) {
            Map<String, Object> targetItem = null;
            for (Map<String, Object> item : currentOrderItems) {
                if (pName.equals(String.valueOf(item.get("product_name")))) {
                    targetItem = item;
                    break;
                }
            }
            if (targetItem == null) {
                targetItem = currentOrderItems.get(0);
            }

            if (targetItem.get("product_id") != null) {
                String pid = String.valueOf(targetItem.get("product_id"));
                if (!pid.isEmpty() && !pid.equalsIgnoreCase("null")) {
                    currentProductId = pid;
                }
            }

            if (targetItem.get("product_image") != null) {
                product.setProductImage(String.valueOf(targetItem.get("product_image")));
            }

            if (targetItem.get("price_per_unit") != null) {
                String pr = String.valueOf(targetItem.get("price_per_unit"));
                product.setPrice(pr);
                product.setSellingPrice(pr);
                product.setMrp(pr);
            }

            if (targetItem.get("product_size") != null) {
                product.setSize(String.valueOf(targetItem.get("product_size")));
            }
        }

        if (currentProductId != null && !currentProductId.isEmpty() && !currentProductId.equalsIgnoreCase("null")) {
            product.setProductId(currentProductId);
        }

        Intent intent = new Intent(this, ProductDetailActivity.class);
        intent.putExtra("product", product);
        if (currentProductId != null && !currentProductId.isEmpty() && !currentProductId.equalsIgnoreCase("null")) {
            intent.putExtra("product_id", currentProductId);
        }
        startActivity(intent);
    }

    private void bindDeliveryOtp(String otp, String orderId, String orderNumber, String status) {
        if (layoutDeliveryOtp == null || tvDeliveryOtp == null) return;
        String resolved = (otp != null && !"null".equalsIgnoreCase(otp.trim())) ? otp.trim() : "";
        if (resolved.isEmpty()) {
            android.content.SharedPreferences prefs = getSharedPreferences("OrderOtpPrefs", MODE_PRIVATE);
            if (orderId != null && !orderId.isEmpty()) {
                resolved = prefs.getString("otp_id_" + orderId, "");
            }
            if (resolved.isEmpty() && orderNumber != null && !orderNumber.isEmpty()) {
                resolved = prefs.getString("otp_num_" + orderNumber, "");
            }
        }
        String lower = status != null ? status.toLowerCase() : "";
        boolean hideForStatus = lower.contains("cancel") || lower.contains("reject");
        if (!resolved.isEmpty() && !hideForStatus) {
            tvDeliveryOtp.setText(resolved);
            layoutDeliveryOtp.setVisibility(View.VISIBLE);
        } else {
            layoutDeliveryOtp.setVisibility(View.GONE);
        }
    }
}
