package com.amstudio.upmart;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.ContextCompat;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.amstudio.upmart.api.SessionManager;
import com.amstudio.upmart.api.SupabaseClient;
import com.amstudio.upmart.models.ProductModel;
import com.amstudio.upmart.utils.DateUtils;
import com.amstudio.upmart.utils.StatusBarUtils;
import com.bumptech.glide.Glide;
import com.google.android.material.button.MaterialButton;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class ReplaceDetailsActivity extends AppCompatActivity {

    private TextView tvReplaceNumber, tvReplaceDate, tvCustomerName, tvCustomerPhone, tvFullAddress;
    private TextView tvProductName, tvPriceQty, tvPaymentMethod, tvTotalAmount, tvReplacementReason;
    private ImageView ivProduct;
    private View cardProduct;
    private ImageView dotRequested, dotApproved, dotScheduled, dotPickedUp, dotOutDelivery, dotDelivered;
    private View lineRequested, lineApproved, lineScheduled, linePickedUp, lineOutDelivery;
    private TextView labelRequested, labelApproved, labelScheduled, labelPickedUp, labelOutDelivery, labelDelivered;
    private TextView subRequested, subApproved, subScheduled, subPickedUp, subOutDelivery, subDelivered;
    private MaterialButton btnCancelReplacement;
    private SwipeRefreshLayout swipeRefresh;

    private String currentReplaceId;
    private String currentOrderId;
    private String currentProductId;
    private String currentStatus = "Replacement Requested";
    private Map<String, Object> currentReplaceData = new HashMap<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO);

        SessionManager sessionManager = new SessionManager(this);
        if (!sessionManager.isLoggedIn()) {
            Toast.makeText(this, "Please log in to view replacement details.", Toast.LENGTH_SHORT).show();
            startActivity(new Intent(this, AuthActivity.class));
            finish();
            return;
        }

        setContentView(R.layout.activity_replace_details);
        StatusBarUtils.applyRedStatusBar(this, R.id.replace_details_root, R.id.status_bar_bg);

        initViews();
        handleIntentData();

        if (swipeRefresh != null) {
            swipeRefresh.setColorSchemeResources(R.color.accent_blue, R.color.savings_green);
            swipeRefresh.setOnRefreshListener(this::fetchReplacementDetails);
        }

        fetchReplacementDetails();

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnHelp).setOnClickListener(v -> 
            Toast.makeText(this, "Support will contact you regarding replacement", Toast.LENGTH_SHORT).show()
        );
    }

    private void initViews() {
        tvReplaceNumber = findViewById(R.id.tvReplaceNumber);
        tvReplaceDate = findViewById(R.id.tvReplaceDate);
        tvCustomerName = findViewById(R.id.tvCustomerName);
        tvCustomerPhone = findViewById(R.id.tvCustomerPhone);
        tvFullAddress = findViewById(R.id.tvFullAddress);
        tvProductName = findViewById(R.id.tvProductName);
        tvPriceQty = findViewById(R.id.tvPriceQty);
        tvPaymentMethod = findViewById(R.id.tvPaymentMethod);
        tvTotalAmount = findViewById(R.id.tvTotalAmount);
        tvReplacementReason = findViewById(R.id.tvReplacementReason);
        ivProduct = findViewById(R.id.ivProduct);
        cardProduct = findViewById(R.id.cardProduct);
        btnCancelReplacement = findViewById(R.id.btnCancelReplacement);
        swipeRefresh = findViewById(R.id.swipe_refresh);

        dotRequested = findViewById(R.id.dot_requested);
        dotApproved = findViewById(R.id.dot_approved);
        dotScheduled = findViewById(R.id.dot_scheduled);
        dotPickedUp = findViewById(R.id.dot_picked_up);
        dotOutDelivery = findViewById(R.id.dot_out_delivery);
        dotDelivered = findViewById(R.id.dot_delivered);

        lineRequested = findViewById(R.id.line_requested);
        lineApproved = findViewById(R.id.line_approved);
        lineScheduled = findViewById(R.id.line_scheduled);
        linePickedUp = findViewById(R.id.line_picked_up);
        lineOutDelivery = findViewById(R.id.line_out_delivery);

        labelRequested = findViewById(R.id.tv_label_requested);
        labelApproved = findViewById(R.id.tv_label_approved);
        labelScheduled = findViewById(R.id.tv_label_scheduled);
        labelPickedUp = findViewById(R.id.tv_label_picked_up);
        labelOutDelivery = findViewById(R.id.tv_label_out_delivery);
        labelDelivered = findViewById(R.id.tv_label_delivered);

        subRequested = findViewById(R.id.tv_sub_requested);
        subApproved = findViewById(R.id.tv_sub_approved);
        subScheduled = findViewById(R.id.tv_sub_scheduled);
        subPickedUp = findViewById(R.id.tv_sub_picked_up);
        subOutDelivery = findViewById(R.id.tv_sub_out_delivery);
        subDelivered = findViewById(R.id.tv_sub_delivered);
    }

    private void handleIntentData() {
        Intent intent = getIntent();
        if (intent == null) return;

        currentReplaceId = intent.getStringExtra("replace_id");
        if (currentReplaceId == null) currentReplaceId = intent.getStringExtra("id");

        currentOrderId = intent.getStringExtra("order_id");
        currentProductId = intent.getStringExtra("product_id");

        String numStr = intent.getStringExtra("order_number");
        if (numStr == null || numStr.isEmpty()) numStr = intent.getStringExtra("order_id");
        if (numStr != null && !numStr.startsWith("#REP-") && !numStr.startsWith("#")) {
            numStr = "#REP-" + numStr;
        } else if (numStr != null && numStr.startsWith("#") && !numStr.startsWith("#REP-")) {
            numStr = "#REP-" + numStr.substring(1);
        }
        tvReplaceNumber.setText(numStr != null ? numStr : "#REP-REQUEST");

        String orderDateStr = intent.getStringExtra("order_date");
        if (orderDateStr != null && !orderDateStr.isEmpty()) {
            tvReplaceDate.setText("Requested: " + orderDateStr);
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

        String priceQtyText = "₹" + (price != null ? price : "0") + " | Qty: " + qty;
        if (!cleanSize.isEmpty()) {
            priceQtyText += " | Size: " + cleanSize;
        }
        priceQtyText += " • Replacement Request";
        tvPriceQty.setText(priceQtyText);

        tvPaymentMethod.setText(intent.getStringExtra("payment_method"));
        tvTotalAmount.setText("₹" + (intent.getStringExtra("final_amount") != null ? intent.getStringExtra("final_amount") : "0"));

        String reasonStr = intent.getStringExtra("replacement_reason");
        if (reasonStr == null || reasonStr.isEmpty()) {
            reasonStr = intent.getStringExtra("reason");
        }
        if (reasonStr != null && !reasonStr.isEmpty()) {
            tvReplacementReason.setText(reasonStr);
        }

        String imageUrl = intent.getStringExtra("image_url");
        Glide.with(this).load(imageUrl).placeholder(R.drawable.ic_headphones).into(ivProduct);

        if (cardProduct != null) {
            cardProduct.setOnClickListener(v -> openProductDetails());
        }

        String status = intent.getStringExtra("status");
        if (status != null && !status.isEmpty() && !status.equalsIgnoreCase("null")) {
            currentStatus = status.trim();
        }

        updateStepper(currentStatus);
        updateCancelButtonVisibility(currentStatus);
    }

    private void fetchReplacementDetails() {
        if (swipeRefresh != null && !swipeRefresh.isRefreshing()) {
            swipeRefresh.setRefreshing(true);
        }

        String authHeader = "Bearer " + new SessionManager(this).getToken();
        Map<String, String> filters = new HashMap<>();

        if (currentReplaceId != null && !currentReplaceId.isEmpty()) {
            filters.put("id", "eq." + currentReplaceId);
        } else if (currentOrderId != null && !currentOrderId.isEmpty()) {
            filters.put("order_id", "eq." + currentOrderId);
        } else {
            if (swipeRefresh != null) swipeRefresh.setRefreshing(false);
            return;
        }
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
                    if (swipeRefresh != null) swipeRefresh.setRefreshing(false);
                    Map<String, Object> data = response.body().get(0);
                    updateUI(data);
                    Toast.makeText(ReplaceDetailsActivity.this, "Replacement details refreshed", Toast.LENGTH_SHORT).show();
                } else {
                    fetchReplaceByOrderId(authHeader);
                }
            }

            @Override
            public void onFailure(Call<List<Map<String, Object>>> call, Throwable t) {
                fetchReplaceByOrderId(authHeader);
            }
        });
    }

    private void fetchReplaceByOrderId(String authHeader) {
        if (currentOrderId == null || currentOrderId.isEmpty()) {
            if (swipeRefresh != null) swipeRefresh.setRefreshing(false);
            return;
        }

        Map<String, String> filters = new HashMap<>();
        filters.put("select", "*");
        filters.put("order_id", "eq." + currentOrderId);

        SupabaseClient.getApiService().fetchDataWithFilters(
                "replace",
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                filters
        ).enqueue(new Callback<List<Map<String, Object>>>() {
            @Override
            public void onResponse(Call<List<Map<String, Object>>> call, Response<List<Map<String, Object>>> response) {
                if (swipeRefresh != null) swipeRefresh.setRefreshing(false);
                if (response.isSuccessful() && response.body() != null && !response.body().isEmpty()) {
                    Map<String, Object> data = response.body().get(0);
                    updateUI(data);
                    Toast.makeText(ReplaceDetailsActivity.this, "Replacement details refreshed", Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onFailure(Call<List<Map<String, Object>>> call, Throwable t) {
                if (swipeRefresh != null) swipeRefresh.setRefreshing(false);
            }
        });
    }

    private void updateUI(Map<String, Object> data) {
        if (data == null) return;

        // Ownership Verification
        SessionManager sessionManager = new SessionManager(this);
        String currentUserId = sessionManager.getUserId();
        String orderUserId = data.get("user_id") != null ? String.valueOf(data.get("user_id")) : "";
        if (!currentUserId.isEmpty() && !orderUserId.isEmpty() && !orderUserId.equalsIgnoreCase("null") && !orderUserId.equals(currentUserId)) {
            Toast.makeText(this, "Access Denied: This replacement request belongs to another account.", Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        this.currentReplaceData = data;

        if (data.get("id") != null) {
            currentReplaceId = String.valueOf(data.get("id"));
        }

        String orderNum = String.valueOf(data.get("order_number"));
        if (orderNum == null || orderNum.equalsIgnoreCase("null") || orderNum.isEmpty()) {
            orderNum = String.valueOf(data.get("order_id"));
        }
        if (orderNum != null && !orderNum.startsWith("#REP-") && !orderNum.startsWith("#")) {
            orderNum = "#REP-" + orderNum;
        } else if (orderNum != null && orderNum.startsWith("#") && !orderNum.startsWith("#REP-")) {
            orderNum = "#REP-" + orderNum.substring(1);
        }
        tvReplaceNumber.setText(orderNum != null ? orderNum : "#REP-REQUEST");

        Object createdAtObj = data.get("created_at");
        if (createdAtObj == null) createdAtObj = data.get("order_date");
        if (createdAtObj != null) {
            String formattedDate = DateUtils.formatOrderDateTime(String.valueOf(createdAtObj));
            tvReplaceDate.setText("Requested: " + formattedDate);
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

        String reasonText = data.get("reason") != null ? String.valueOf(data.get("reason")) : String.valueOf(data.get("replacement_reason"));
        if (reasonText != null && !reasonText.isEmpty() && !reasonText.equalsIgnoreCase("null")) {
            tvReplacementReason.setText(reasonText);
        }

        // Product Details
        String pName = String.valueOf(data.get("product_name"));
        if (pName != null && !pName.isEmpty() && !pName.equalsIgnoreCase("null")) {
            tvProductName.setText(pName);
        }

        String price = data.get("price_per_unit") != null ? String.valueOf(data.get("price_per_unit")) : String.valueOf(data.get("final_amount"));
        int qty = 1;
        Object qtyObj = data.get("quantity");
        if (qtyObj instanceof Number) qty = ((Number) qtyObj).intValue();

        String size = data.get("product_size") != null ? String.valueOf(data.get("product_size")) : "";
        String cleanSize = ProductModel.getCleanSize(size);

        String priceQtyText = "₹" + price + " | Qty: " + qty;
        if (!cleanSize.isEmpty()) {
            priceQtyText += " | Size: " + cleanSize;
        }
        priceQtyText += " • Replacement Request";
        tvPriceQty.setText(priceQtyText);

        if (data.get("product_image") != null) {
            String imageUrl = String.valueOf(data.get("product_image"));
            Glide.with(this).load(imageUrl).placeholder(R.drawable.ic_headphones).into(ivProduct);
        }

        if (data.get("product_id") != null) {
            currentProductId = String.valueOf(data.get("product_id"));
        }

        // Address Parse & Location
        double lat = 0.0, lng = 0.0;
        Object topLatObj = data.get("latitude");
        Object topLngObj = data.get("longitude");
        if (topLatObj instanceof Number) lat = ((Number) topLatObj).doubleValue();
        if (topLngObj instanceof Number) lng = ((Number) topLngObj).doubleValue();

        if (data.get("full_address") != null && !String.valueOf(data.get("full_address")).isEmpty()) {
            tvFullAddress.setText(String.valueOf(data.get("full_address")));
        } else if (addrObj instanceof Map) {
            Map<String, Object> addrMap = (Map<String, Object>) addrObj;
            tvFullAddress.setText(String.valueOf(addrMap.get("full_address")));

            if (lat == 0.0 && lng == 0.0) {
                Object latObj = addrMap.get("latitude");
                Object lngObj = addrMap.get("longitude");
                if (latObj instanceof Number) lat = ((Number) latObj).doubleValue();
                if (lngObj instanceof Number) lng = ((Number) lngObj).doubleValue();
            }
        }

        String status = data.get("status") != null ? String.valueOf(data.get("status")) : String.valueOf(data.get("order_status"));
        if (status != null && !status.isEmpty() && !status.equalsIgnoreCase("null")) {
            currentStatus = status.trim();
        }

        updateStepper(currentStatus);
        updateCancelButtonVisibility(currentStatus);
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

    private void updateCancelButtonVisibility(String status) {
        if (status == null) {
            btnCancelReplacement.setVisibility(View.GONE);
            return;
        }

        boolean canCancel = status.equalsIgnoreCase("Replacement Requested") 
                || status.equalsIgnoreCase("Replacement Request") 
                || status.equalsIgnoreCase("Pending Replacement")
                || status.equalsIgnoreCase("Pending");

        if (canCancel) {
            btnCancelReplacement.setVisibility(View.VISIBLE);
            btnCancelReplacement.setOnClickListener(v -> showCancelConfirmationDialog());
        } else {
            btnCancelReplacement.setVisibility(View.GONE);
        }
    }

    private void showCancelConfirmationDialog() {
        new AlertDialog.Builder(this)
                .setTitle("Cancel Replacement Request?")
                .setMessage("Are you sure you want to cancel this product replacement request?")
                .setPositiveButton("Yes, Cancel Request", (dialog, which) -> cancelReplacementOnSupabase())
                .setNegativeButton("No", null)
                .show();
    }

    private void cancelReplacementOnSupabase() {
        if (currentReplaceId == null && currentOrderId == null) {
            Toast.makeText(this, "Something went wrong.", Toast.LENGTH_SHORT).show();
            return;
        }

        btnCancelReplacement.setEnabled(false);
        btnCancelReplacement.setText("CANCELLING...");

        String authHeader = "Bearer " + new SessionManager(this).getToken();
        Map<String, String> filters = new HashMap<>();

        if (currentReplaceId != null && !currentReplaceId.isEmpty()) {
            filters.put("id", "eq." + currentReplaceId);
        } else {
            filters.put("order_id", "eq." + currentOrderId);
        }

        Map<String, Object> updateData = new HashMap<>();
        updateData.put("status", "Cancelled");
        updateData.put("order_status", "Cancelled");

        SupabaseClient.getApiService().updateDataByColumn(
                "replace",
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                filters,
                updateData
        ).enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(Call<ResponseBody> call, Response<ResponseBody> response) {
                btnCancelReplacement.setEnabled(true);
                btnCancelReplacement.setText("Cancel Replacement Request");
                if (response.isSuccessful()) {
                    Toast.makeText(ReplaceDetailsActivity.this, "Replacement Request Cancelled", Toast.LENGTH_SHORT).show();
                    currentStatus = "Cancelled";
                    updateStepper("Cancelled");
                    btnCancelReplacement.setVisibility(View.GONE);
                } else {
                    Toast.makeText(ReplaceDetailsActivity.this, "Failed to cancel request.", Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onFailure(Call<ResponseBody> call, Throwable t) {
                btnCancelReplacement.setEnabled(true);
                btnCancelReplacement.setText("Cancel Replacement Request");
                Toast.makeText(ReplaceDetailsActivity.this, "Network error: " + t.getMessage(), Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void updateStepper(String status) {
        if (status == null || status.equalsIgnoreCase("null")) return;
        status = status.trim();

        int activeColor = ContextCompat.getColor(this, R.color.savings_green);
        ColorStateList activeTint = ColorStateList.valueOf(activeColor);

        resetStepper();

        labelRequested.setText("Replacement Requested");
        subRequested.setText("Your request is under review");
        labelApproved.setText("Replacement Approved");
        subApproved.setText("Request approved by seller");
        labelScheduled.setText("Pickup Scheduled");
        subScheduled.setText("Courier partner assigned for pickup");
        labelPickedUp.setText("Item Picked Up");
        subPickedUp.setText("Product picked up from address");
        labelOutDelivery.setText("Out for Delivery");
        subOutDelivery.setText("Replacement product is out for delivery");
        labelDelivered.setText("Replacement Delivered");
        subDelivered.setText("Replacement product delivered successfully");

        // Step 1: "Replacement Requested" is active
        setStepActive(dotRequested, null, labelRequested, subRequested, activeTint);

        // Handle the 7 exact statuses:
        if (status.equalsIgnoreCase("Replacement Requested") || status.equalsIgnoreCase("Replacement Request") || status.equalsIgnoreCase("Pending Replacement") || status.equalsIgnoreCase("Pending")) {
            // Only Step 1 active
        } else if (status.equalsIgnoreCase("Replacement Approved") || status.equalsIgnoreCase("Approved") || status.equalsIgnoreCase("Replacement Processing")) {
            // Step 1 & 2 active
            setStepActive(dotApproved, lineRequested, labelApproved, subApproved, activeTint);
        } else if (status.equalsIgnoreCase("Pickup Scheduled")) {
            // Step 1, 2 & 3 active
            setStepActive(dotApproved, lineRequested, labelApproved, subApproved, activeTint);
            setStepActive(dotScheduled, lineApproved, labelScheduled, subScheduled, activeTint);
        } else if (status.equalsIgnoreCase("Item Picked Up") || status.equalsIgnoreCase("Picked Up")) {
            // Step 1, 2, 3 & 4 active
            setStepActive(dotApproved, lineRequested, labelApproved, subApproved, activeTint);
            setStepActive(dotScheduled, lineApproved, labelScheduled, subScheduled, activeTint);
            setStepActive(dotPickedUp, lineScheduled, labelPickedUp, subPickedUp, activeTint);
        } else if (status.equalsIgnoreCase("Out for Delivery")) {
            // Step 1, 2, 3, 4 & 5 active
            setStepActive(dotApproved, lineRequested, labelApproved, subApproved, activeTint);
            setStepActive(dotScheduled, lineApproved, labelScheduled, subScheduled, activeTint);
            setStepActive(dotPickedUp, lineScheduled, labelPickedUp, subPickedUp, activeTint);
            setStepActive(dotOutDelivery, linePickedUp, labelOutDelivery, subOutDelivery, activeTint);
        } else if (status.equalsIgnoreCase("Replacement Delivered") || status.equalsIgnoreCase("Replaced") || status.equalsIgnoreCase("Completed") || status.equalsIgnoreCase("Delivered")) {
            // Step 1, 2, 3, 4, 5 & 6 active
            setStepActive(dotApproved, lineRequested, labelApproved, subApproved, activeTint);
            setStepActive(dotScheduled, lineApproved, labelScheduled, subScheduled, activeTint);
            setStepActive(dotPickedUp, lineScheduled, labelPickedUp, subPickedUp, activeTint);
            setStepActive(dotOutDelivery, linePickedUp, labelOutDelivery, subOutDelivery, activeTint);
            setStepActive(dotDelivered, lineOutDelivery, labelDelivered, subDelivered, activeTint);
        } else if (status.equalsIgnoreCase("Rejected") || status.equalsIgnoreCase("Replacement Rejected") || status.equalsIgnoreCase("Cancelled")) {
            int cancelColor = ContextCompat.getColor(this, R.color.status_cancelled);
            ColorStateList cancelTint = ColorStateList.valueOf(cancelColor);
            setStepActive(dotApproved, lineRequested, labelApproved, subApproved, cancelTint);
            if (status.equalsIgnoreCase("Cancelled")) {
                labelApproved.setText("Request Cancelled");
                subApproved.setText("You cancelled this replacement request");
            } else {
                labelApproved.setText("Request Rejected");
                subApproved.setText("Your replacement request was rejected");
            }
        }
    }

    private void resetStepper() {
        int inactiveColor = Color.parseColor("#E0E0E0");
        dotApproved.setBackgroundTintList(ColorStateList.valueOf(inactiveColor));
        dotApproved.setImageResource(0);
        dotScheduled.setBackgroundTintList(ColorStateList.valueOf(inactiveColor));
        dotScheduled.setImageResource(0);
        dotPickedUp.setBackgroundTintList(ColorStateList.valueOf(inactiveColor));
        dotPickedUp.setImageResource(0);
        dotOutDelivery.setBackgroundTintList(ColorStateList.valueOf(inactiveColor));
        dotOutDelivery.setImageResource(0);
        dotDelivered.setBackgroundTintList(ColorStateList.valueOf(inactiveColor));
        dotDelivered.setImageResource(0);

        lineRequested.setBackgroundColor(inactiveColor);
        lineApproved.setBackgroundColor(inactiveColor);
        lineScheduled.setBackgroundColor(inactiveColor);
        linePickedUp.setBackgroundColor(inactiveColor);
        lineOutDelivery.setBackgroundColor(inactiveColor);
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

        if (currentProductId != null && !currentProductId.isEmpty() && !currentProductId.equalsIgnoreCase("null")) {
            product.setProductId(currentProductId);
        }

        String priceStr = tvPriceQty.getText() != null ? tvPriceQty.getText().toString() : "";
        if (priceStr.contains("₹")) {
            String cleanPrice = priceStr.substring(priceStr.indexOf("₹") + 1).split("\\|")[0].trim();
            product.setPrice(cleanPrice);
            product.setSellingPrice(cleanPrice);
            product.setMrp(cleanPrice);
        }

        Intent intent = new Intent(this, ProductDetailActivity.class);
        intent.putExtra("product", product);
        if (currentProductId != null && !currentProductId.isEmpty() && !currentProductId.equalsIgnoreCase("null")) {
            intent.putExtra("product_id", currentProductId);
        }
        startActivity(intent);
    }
}
