package com.amstudio.lightbasket;

import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.amstudio.lightbasket.api.SessionManager;
import com.amstudio.lightbasket.api.SupabaseClient;
import com.amstudio.lightbasket.utils.DataCache;
import com.amstudio.lightbasket.utils.DateUtils;
import com.google.android.material.tabs.TabLayout;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class MyOrdersFragment extends Fragment implements OrdersAdapter.OnOrderClickListener {

    private OrdersAdapter adapter;
    private List<OrderModel> allOrders = new ArrayList<>();
    private List<OrderModel> replacementOrders = new ArrayList<>();
    private List<OrderModel> cancellationOrders = new ArrayList<>();
    private SessionManager sessionManager;
    private SwipeRefreshLayout swipeRefresh;
    private TabLayout tabLayout;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_my_orders, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        sessionManager = new SessionManager(requireContext());
        
        swipeRefresh = view.findViewById(R.id.swipe_refresh);
        swipeRefresh.setOnRefreshListener(this::fetchOrdersFromSupabase);
        
        tabLayout = view.findViewById(R.id.tab_layout);
        
        setupRecyclerView(view);
        setupTabLayout();

        if (DataCache.getInstance().hasOrders()) {
            List<OrderModel> cached = DataCache.getInstance().getOrders();
            allOrders.clear();
            replacementOrders.clear();
            cancellationOrders.clear();

            for (OrderModel o : cached) {
                if (o.isReplacement()) {
                    replacementOrders.add(o);
                } else if (o.isCancellation()) {
                    cancellationOrders.add(o);
                } else {
                    allOrders.add(o);
                }
            }
            applyCurrentTabFilter();
        } else {
            fetchOrdersFromSupabase();
        }
    }

    private void fetchOrdersFromSupabase() {
        String userId = sessionManager.getUserId();
        if (userId == null || userId.isEmpty()) {
            if (swipeRefresh != null) swipeRefresh.setRefreshing(false);
            return;
        }

        String authHeader = "Bearer " + sessionManager.getToken();
        
        Map<String, String> filters = new HashMap<>();
        filters.put("select", "*");
        filters.put("user_id", "eq." + userId);
        filters.put("order", "created_at.desc");

        SupabaseClient.getApiService().fetchDataWithFilters(
                "orders",
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                filters
        ).enqueue(new Callback<List<Map<String, Object>>>() {
            @Override
            public void onResponse(Call<List<Map<String, Object>>> call, Response<List<Map<String, Object>>> response) {
                if (response.isSuccessful() && response.body() != null) {
                    allOrders.clear();
                    for (Map<String, Object> orderMap : response.body()) {
                        parseOrder(orderMap);
                    }
                }
                fetchReplaceOrdersFromSupabase(authHeader, userId);
            }

            @Override
            public void onFailure(Call<List<Map<String, Object>>> call, Throwable t) {
                fetchReplaceOrdersFromSupabase(authHeader, userId);
            }
        });
    }

    private void fetchReplaceOrdersFromSupabase(String authHeader, String userId) {
        Map<String, String> filters = new HashMap<>();
        filters.put("select", "*");
        filters.put("user_id", "eq." + userId);
        filters.put("order", "created_at.desc");

        SupabaseClient.getApiService().fetchDataWithFilters(
                "replace",
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                filters
        ).enqueue(new Callback<List<Map<String, Object>>>() {
            @Override
            public void onResponse(Call<List<Map<String, Object>>> call, Response<List<Map<String, Object>>> response) {
                replacementOrders.clear();
                if (response.isSuccessful() && response.body() != null) {
                    for (Map<String, Object> replaceMap : response.body()) {
                        parseReplacementOrder(replaceMap);
                    }
                }
                fetchCancelOrdersFromSupabase(authHeader, userId);
            }

            @Override
            public void onFailure(Call<List<Map<String, Object>>> call, Throwable t) {
                fetchCancelOrdersFromSupabase(authHeader, userId);
            }
        });
    }

    private void fetchCancelOrdersFromSupabase(String authHeader, String userId) {
        Map<String, String> filters = new HashMap<>();
        filters.put("select", "*");
        filters.put("user_id", "eq." + userId);
        filters.put("order", "created_at.desc");

        SupabaseClient.getApiService().fetchDataWithFilters(
                "cancel",
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                filters
        ).enqueue(new Callback<List<Map<String, Object>>>() {
            @Override
            public void onResponse(Call<List<Map<String, Object>>> call, Response<List<Map<String, Object>>> response) {
                if (swipeRefresh != null) swipeRefresh.setRefreshing(false);
                cancellationOrders.clear();
                if (response.isSuccessful() && response.body() != null) {
                    for (Map<String, Object> cancelMap : response.body()) {
                        parseCancellationOrder(cancelMap);
                    }
                }
                saveOrdersToCache();
                applyCurrentTabFilter();
            }

            @Override
            public void onFailure(Call<List<Map<String, Object>>> call, Throwable t) {
                if (swipeRefresh != null) swipeRefresh.setRefreshing(false);
                saveOrdersToCache();
                applyCurrentTabFilter();
            }
        });
    }

    private void saveOrdersToCache() {
        List<OrderModel> combined = new ArrayList<>();
        combined.addAll(allOrders);
        combined.addAll(replacementOrders);
        combined.addAll(cancellationOrders);
        DataCache.getInstance().setOrders(combined);
    }

    private void applyCurrentTabFilter() {
        if (tabLayout == null) return;
        int selectedTabPos = tabLayout.getSelectedTabPosition();
        TabLayout.Tab selectedTab = tabLayout.getTabAt(selectedTabPos);
        String filter = (selectedTab != null && selectedTab.getText() != null) 
                ? selectedTab.getText().toString() : "ALL";
        filterOrders(filter);
    }

    private void parseOrder(Map<String, Object> orderMap) {
        try {
            String orderId = String.valueOf(orderMap.get("id"));
            String orderNumber = String.valueOf(orderMap.get("order_number"));
            
            Object createdAtObj = orderMap.get("created_at");
            if (createdAtObj == null) createdAtObj = orderMap.get("order_date");
            if (createdAtObj == null) createdAtObj = orderMap.get("purchase_date");
            if (createdAtObj == null) createdAtObj = orderMap.get("createdAt");
            if (createdAtObj == null) createdAtObj = orderMap.get("timestamp");
            if (createdAtObj == null) createdAtObj = orderMap.get("ordered_at");
            
            String rawCreatedAt = createdAtObj != null ? String.valueOf(createdAtObj) : null;
            String dateDisplay = DateUtils.formatOrderDateTime(rawCreatedAt);

            String customerName = String.valueOf(orderMap.get("customer_name"));
            String customerPhone = String.valueOf(orderMap.get("customer_phone"));
            if (customerPhone != null && customerPhone.toLowerCase().startsWith("phone:")) {
                customerPhone = customerPhone.substring(6).trim();
            }
            String paymentMethod = String.valueOf(orderMap.get("payment_method"));
            String finalAmount = String.valueOf(orderMap.get("final_amount"));
            String replacementReason = String.valueOf(orderMap.get("replacement_reason"));
            
            String mainStatus = String.valueOf(orderMap.get("order_status"));

            String fullAddress = "";
            double lat = 0.0, lng = 0.0;
            
            Object topLatObj = orderMap.get("latitude");
            Object topLngObj = orderMap.get("longitude");
            if (topLatObj instanceof Number) lat = ((Number) topLatObj).doubleValue();
            if (topLngObj instanceof Number) lng = ((Number) topLngObj).doubleValue();

            Object addrObj = orderMap.get("delivery_address");
            if (addrObj instanceof Map) {
                Map<String, Object> addrMap = (Map<String, Object>) addrObj;
                fullAddress = String.valueOf(addrMap.get("full_address"));
                if ((customerPhone == null || customerPhone.isEmpty() || customerPhone.equalsIgnoreCase("null")) && addrMap.containsKey("phone")) {
                    customerPhone = String.valueOf(addrMap.get("phone"));
                    if (customerPhone != null && customerPhone.toLowerCase().startsWith("phone:")) {
                        customerPhone = customerPhone.substring(6).trim();
                    }
                }
                if (lat == 0.0 && lng == 0.0) {
                    Object latObj = addrMap.get("latitude");
                    Object lngObj = addrMap.get("longitude");
                    if (latObj instanceof Number) lat = ((Number) latObj).doubleValue();
                    if (lngObj instanceof Number) lng = ((Number) lngObj).doubleValue();
                }
            }

            Object itemsObj = orderMap.get("order_items");
            if (itemsObj instanceof List) {
                List<Map<String, Object>> items = (List<Map<String, Object>>) itemsObj;
                for (Map<String, Object> item : items) {
                    String pName = String.valueOf(item.get("product_name"));
                    String price = String.valueOf(item.get("price_per_unit"));
                    
                    int qty = 1;
                    Object qtyObj = item.get("quantity");
                    if (qtyObj instanceof Number) {
                        qty = ((Number) qtyObj).intValue();
                    }
                    
                    String itemStatusStr = item.get("item_status") != null ? String.valueOf(item.get("item_status")).trim() : null;
                    String finalStatus = (itemStatusStr == null || itemStatusStr.equalsIgnoreCase("Pending") || itemStatusStr.equalsIgnoreCase("null")) ? mainStatus : itemStatusStr;
                    
                    String imageUrl = String.valueOf(item.get("product_image"));
                    String pSize = item.containsKey("product_size") ? String.valueOf(item.get("product_size")) : "";
                    String productId = item.containsKey("product_id") ? String.valueOf(item.get("product_id")) : "";

                    allOrders.add(new OrderModel(orderId, orderNumber, dateDisplay, pName, price, qty, finalStatus, imageUrl, customerName, customerPhone, fullAddress, lat, lng, paymentMethod, finalAmount, replacementReason, pSize, productId));
                }
            }
        } catch (Exception e) {
            Log.e("MyOrdersFragment", "Error parsing order", e);
        }
    }

    private void parseReplacementOrder(Map<String, Object> map) {
        try {
            String orderId = map.get("order_id") != null ? String.valueOf(map.get("order_id")) : String.valueOf(map.get("id"));
            String orderNumber = map.get("order_number") != null ? String.valueOf(map.get("order_number")) : orderId;

            Object createdAtObj = map.get("created_at");
            if (createdAtObj == null) createdAtObj = map.get("order_date");
            String rawCreatedAt = createdAtObj != null ? String.valueOf(createdAtObj) : null;
            String dateDisplay = DateUtils.formatOrderDateTime(rawCreatedAt);

            String customerName = map.get("customer_name") != null ? String.valueOf(map.get("customer_name")) : "";
            String customerPhone = map.get("customer_phone") != null ? String.valueOf(map.get("customer_phone")) : "";
            if (customerPhone.toLowerCase().startsWith("phone:")) {
                customerPhone = customerPhone.substring(6).trim();
            }

            String fullAddress = map.get("full_address") != null ? String.valueOf(map.get("full_address")) : "";
            double lat = 0.0, lng = 0.0;
            
            Object topLatObj = map.get("latitude");
            Object topLngObj = map.get("longitude");
            if (topLatObj instanceof Number) lat = ((Number) topLatObj).doubleValue();
            if (topLngObj instanceof Number) lng = ((Number) topLngObj).doubleValue();

            Object addrObj = map.get("delivery_address");
            if (addrObj instanceof Map) {
                Map<String, Object> addrMap = (Map<String, Object>) addrObj;
                if (fullAddress.isEmpty() && addrMap.containsKey("full_address")) {
                    fullAddress = String.valueOf(addrMap.get("full_address"));
                }
                if (lat == 0.0 && lng == 0.0) {
                    Object latObj = addrMap.get("latitude");
                    Object lngObj = addrMap.get("longitude");
                    if (latObj instanceof Number) lat = ((Number) latObj).doubleValue();
                    if (lngObj instanceof Number) lng = ((Number) lngObj).doubleValue();
                }
            }

            String paymentMethod = map.get("payment_method") != null ? String.valueOf(map.get("payment_method")) : "COD";
            String finalAmount = map.get("final_amount") != null ? String.valueOf(map.get("final_amount")) : "0";

            String productName = map.get("product_name") != null ? String.valueOf(map.get("product_name")) : "Product";
            String price = map.get("price_per_unit") != null ? String.valueOf(map.get("price_per_unit")) : finalAmount;

            int qty = 1;
            Object qtyObj = map.get("quantity");
            if (qtyObj instanceof Number) {
                qty = ((Number) qtyObj).intValue();
            }

            String status = map.get("status") != null ? String.valueOf(map.get("status")) : "Replacement Requested";
            if (status.equalsIgnoreCase("Pending") || status.equalsIgnoreCase("null")) {
                status = "Replacement Requested";
            }

            String imageUrl = map.get("product_image") != null ? String.valueOf(map.get("product_image")) : "";
            String pSize = map.get("product_size") != null ? String.valueOf(map.get("product_size")) : "";
            String productId = map.get("product_id") != null ? String.valueOf(map.get("product_id")) : "";

            String reason = map.get("reason") != null ? String.valueOf(map.get("reason")) : (map.get("replacement_reason") != null ? String.valueOf(map.get("replacement_reason")) : "");

            OrderModel repOrder = new OrderModel(orderId, orderNumber, dateDisplay, productName, price, qty, status, imageUrl, customerName, customerPhone, fullAddress, lat, lng, paymentMethod, finalAmount, reason, pSize, productId);
            repOrder.setReplacement(true);
            replacementOrders.add(repOrder);
        } catch (Exception e) {
            Log.e("MyOrdersFragment", "Error parsing replace order", e);
        }
    }

    private void parseCancellationOrder(Map<String, Object> map) {
        try {
            String orderId = map.get("order_id") != null ? String.valueOf(map.get("order_id")) : String.valueOf(map.get("id"));
            String orderNumber = map.get("order_number") != null ? String.valueOf(map.get("order_number")) : orderId;

            Object createdAtObj = map.get("created_at");
            if (createdAtObj == null) createdAtObj = map.get("order_date");
            String rawCreatedAt = createdAtObj != null ? String.valueOf(createdAtObj) : null;
            String dateDisplay = DateUtils.formatOrderDateTime(rawCreatedAt);

            String customerName = map.get("customer_name") != null ? String.valueOf(map.get("customer_name")) : "";
            String customerPhone = map.get("customer_phone") != null ? String.valueOf(map.get("customer_phone")) : "";
            if (customerPhone.toLowerCase().startsWith("phone:")) {
                customerPhone = customerPhone.substring(6).trim();
            }

            String fullAddress = map.get("full_address") != null ? String.valueOf(map.get("full_address")) : "";
            double lat = 0.0, lng = 0.0;

            Object topLatObj = map.get("latitude");
            Object topLngObj = map.get("longitude");
            if (topLatObj instanceof Number) lat = ((Number) topLatObj).doubleValue();
            if (topLngObj instanceof Number) lng = ((Number) topLngObj).doubleValue();

            Object addrObj = map.get("delivery_address");
            if (addrObj instanceof Map) {
                Map<String, Object> addrMap = (Map<String, Object>) addrObj;
                if (fullAddress.isEmpty() && addrMap.containsKey("full_address")) {
                    fullAddress = String.valueOf(addrMap.get("full_address"));
                }
                if (lat == 0.0 && lng == 0.0) {
                    Object latObj = addrMap.get("latitude");
                    Object lngObj = addrMap.get("longitude");
                    if (latObj instanceof Number) lat = ((Number) latObj).doubleValue();
                    if (lngObj instanceof Number) lng = ((Number) lngObj).doubleValue();
                }
            }

            String paymentMethod = map.get("payment_method") != null ? String.valueOf(map.get("payment_method")) : "COD";
            String finalAmount = map.get("final_amount") != null ? String.valueOf(map.get("final_amount")) : "0";

            String productName = map.get("product_name") != null ? String.valueOf(map.get("product_name")) : "Product";
            String price = map.get("price_per_unit") != null ? String.valueOf(map.get("price_per_unit")) : finalAmount;

            int qty = 1;
            Object qtyObj = map.get("quantity");
            if (qtyObj instanceof Number) {
                qty = ((Number) qtyObj).intValue();
            }

            String status = map.get("status") != null ? String.valueOf(map.get("status")) : "Cancellation Requested";
            if (status.equalsIgnoreCase("Pending") || status.equalsIgnoreCase("null")) {
                status = "Cancellation Requested";
            }

            String imageUrl = map.get("product_image") != null ? String.valueOf(map.get("product_image")) : "";
            String pSize = map.get("product_size") != null ? String.valueOf(map.get("product_size")) : "";
            String productId = map.get("product_id") != null ? String.valueOf(map.get("product_id")) : "";

            String reason = map.get("cancellation_reason") != null ? String.valueOf(map.get("cancellation_reason")) : (map.get("reason") != null ? String.valueOf(map.get("reason")) : "");

            OrderModel cancelOrder = new OrderModel(orderId, orderNumber, dateDisplay, productName, price, qty, status, imageUrl, customerName, customerPhone, fullAddress, lat, lng, paymentMethod, finalAmount, reason, pSize, productId);
            cancelOrder.setCancellation(true);
            cancelOrder.setCancellationReason(reason);
            cancellationOrders.add(cancelOrder);
        } catch (Exception e) {
            Log.e("MyOrdersFragment", "Error parsing cancel order", e);
        }
    }

    private void setupRecyclerView(View view) {
        RecyclerView rvOrders = view.findViewById(R.id.rv_orders);
        adapter = new OrdersAdapter(allOrders, this);
        rvOrders.setLayoutManager(new LinearLayoutManager(getContext()));
        rvOrders.setAdapter(adapter);
    }

    @Override
    public void onBuyAgainClick(OrderModel order) {
        Intent intent = new Intent(getContext(), CheckoutActivity.class);
        startActivity(intent);
    }

    @Override
    public void onViewDetailsClick(OrderModel order) {
    }

    private void setupTabLayout() {
        tabLayout.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                String status = tab.getText() != null ? tab.getText().toString() : "ALL";
                filterOrders(status);
            }

            @Override
            public void onTabUnselected(TabLayout.Tab tab) {}
            @Override
            public void onTabReselected(TabLayout.Tab tab) {}
        });
    }

    private void filterOrders(String filterStatus) {
        List<OrderModel> filteredList = new ArrayList<>();
        if ("REPLACE".equalsIgnoreCase(filterStatus) || "REPLACEMENT".equalsIgnoreCase(filterStatus)) {
            filteredList.addAll(replacementOrders);
        } else if ("CANCELLED".equalsIgnoreCase(filterStatus) || "CANCELLATION".equalsIgnoreCase(filterStatus) || "CANCEL".equalsIgnoreCase(filterStatus)) {
            filteredList.addAll(cancellationOrders);
            for (OrderModel order : allOrders) {
                String st = order.getStatus();
                if (st != null && (st.equalsIgnoreCase("Cancelled") || st.equalsIgnoreCase("Out of Stock"))) {
                    filteredList.add(order);
                }
            }
        } else if ("ALL".equalsIgnoreCase(filterStatus)) {
            filteredList.addAll(allOrders);
            filteredList.addAll(replacementOrders);
            filteredList.addAll(cancellationOrders);
        } else {
            for (OrderModel order : allOrders) {
                String orderStatus = order.getStatus();
                if (orderStatus == null) continue;

                if (orderStatus.equalsIgnoreCase(filterStatus)) {
                    filteredList.add(order);
                } else if (filterStatus.equalsIgnoreCase("PENDING") && 
                          (orderStatus.equalsIgnoreCase("Pending") || orderStatus.equalsIgnoreCase("Order Placed"))) {
                    filteredList.add(order);
                } else if (filterStatus.equalsIgnoreCase("CANCELLED") && 
                          (orderStatus.equalsIgnoreCase("Cancelled") || orderStatus.equalsIgnoreCase("Out of Stock"))) {
                    filteredList.add(order);
                } else if (filterStatus.equalsIgnoreCase("CONFIRMED") && 
                          (orderStatus.equalsIgnoreCase("Confirmed") || orderStatus.equalsIgnoreCase("Ready to Ship") || orderStatus.equalsIgnoreCase("Processing"))) {
                    filteredList.add(order);
                } else if (filterStatus.equalsIgnoreCase("SHIPPED") && 
                          (orderStatus.equalsIgnoreCase("Shipped") || orderStatus.equalsIgnoreCase("Out for Delivery"))) {
                    filteredList.add(order);
                } else if (filterStatus.equalsIgnoreCase("DELIVERED") && 
                          (orderStatus.equalsIgnoreCase("Delivered") || orderStatus.equalsIgnoreCase("Replacement Requested") || orderStatus.equalsIgnoreCase("Replacement Request") || orderStatus.equalsIgnoreCase("Replaced"))) {
                    filteredList.add(order);
                }
            }
        }
        adapter.updateData(filteredList);
    }
}
