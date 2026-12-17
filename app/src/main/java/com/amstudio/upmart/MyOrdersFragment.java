package com.amstudio.upmart;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.amstudio.upmart.api.SessionManager;
import com.amstudio.upmart.api.SupabaseClient;
import com.amstudio.upmart.utils.DataCache;
import com.amstudio.upmart.utils.DateUtils;
import com.amstudio.upmart.utils.PriceUtils;
import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class MyOrdersFragment extends Fragment implements OrdersAdapter.OnOrderClickListener {

    private OrdersAdapter adapter;
    private final List<OrderModel> allOrders = new ArrayList<>();
    private final List<OrderModel> replacementOrders = new ArrayList<>();
    private final List<OrderModel> cancellationOrders = new ArrayList<>();
    private SessionManager sessionManager;
    private SwipeRefreshLayout swipeRefresh;
    private View layoutEmptyOrders;
    private TextView tvCartBadge;
    private View searchCard;
    private EditText etSearch;

    private String currentFilter = "ALL";
    private String currentSearchQuery = "";
    private String contactEmail = "support@upmart.com";

    private final List<FilterTabViews> filterTabs = new ArrayList<>();

    private static class FilterTabViews {
        final String key;
        final View card;
        final ImageView icon;
        final TextView text;
        final View indicator;

        FilterTabViews(String key, View card, ImageView icon, TextView text, View indicator) {
            this.key = key;
            this.card = card;
            this.icon = icon;
            this.text = text;
            this.indicator = indicator;
        }
    }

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
        swipeRefresh.setColorSchemeResources(R.color.brand_red);

        layoutEmptyOrders = view.findViewById(R.id.layout_empty_orders);
        tvCartBadge = view.findViewById(R.id.tv_orders_cart_badge);
        searchCard = view.findViewById(R.id.orders_search_card);
        etSearch = view.findViewById(R.id.et_orders_search);

        setupHeaderActions(view);
        setupRecyclerView(view);
        setupFilterTabs(view);
        setupSupportCard(view);
        updateCartBadge();
        fetchSupportConfig();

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
            String userId = sessionManager.getUserId();
            if (userId == null || userId.isEmpty()) {
                applyCurrentTabFilter();
            } else {
                fetchOrdersFromSupabase();
            }
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        updateCartBadge();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden) {
            updateCartBadge();
            if (!DataCache.getInstance().hasOrders()) {
                fetchOrdersFromSupabase();
            }
        }
    }

    private void setupHeaderActions(View view) {
        View btnBack = view.findViewById(R.id.btn_orders_back);
        if (btnBack != null) {
            btnBack.setOnClickListener(v -> {
                if (getActivity() instanceof HomeActivity) {
                    ((HomeActivity) getActivity()).switchToHome();
                }
            });
        }

        View btnSearch = view.findViewById(R.id.btn_orders_search);
        if (btnSearch != null && searchCard != null) {
            btnSearch.setOnClickListener(v -> {
                if (searchCard.getVisibility() == View.VISIBLE) {
                    searchCard.setVisibility(View.GONE);
                    if (etSearch != null) {
                        etSearch.setText("");
                        hideOrdersKeyboard();
                    }
                } else {
                    searchCard.setVisibility(View.VISIBLE);
                    if (etSearch != null) {
                        etSearch.requestFocus();
                        if (getContext() != null) {
                            InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
                            if (imm != null) imm.showSoftInput(etSearch, 0);
                        }
                    }
                }
            });
        }

        View btnClearSearch = view.findViewById(R.id.btn_clear_orders_search);
        if (btnClearSearch != null) {
            btnClearSearch.setOnClickListener(v -> {
                if (etSearch != null) etSearch.setText("");
                if (searchCard != null) searchCard.setVisibility(View.GONE);
                hideOrdersKeyboard();
            });
        }

        if (etSearch != null) {
            etSearch.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                    currentSearchQuery = s != null ? s.toString().trim().toLowerCase(Locale.ROOT) : "";
                    applyCurrentTabFilter();
                }

                @Override
                public void afterTextChanged(Editable s) {}
            });
        }

        View wishlistBtn = view.findViewById(R.id.orders_wishlist_container);
        if (wishlistBtn != null) {
            wishlistBtn.setOnClickListener(v -> startActivity(new Intent(getContext(), WishlistActivity.class)));
        }

        View cartBtn = view.findViewById(R.id.orders_cart_container);
        if (cartBtn != null) {
            cartBtn.setOnClickListener(v -> startActivity(new Intent(getContext(), CartActivity.class)));
        }
    }

    private void setupSupportCard(View view) {
        View cardNeedHelp = view.findViewById(R.id.card_need_help);
        if (cardNeedHelp != null) {
            cardNeedHelp.setOnClickListener(v -> showContactDialog());
        }
    }

    private void fetchSupportConfig() {
        try {
            SupabaseClient.getApiService().fetchData(
                    "app_config",
                    SupabaseClient.SUPABASE_ANON_KEY,
                    "Bearer " + SupabaseClient.SUPABASE_ANON_KEY,
                    "*"
            ).enqueue(new Callback<List<Map<String, Object>>>() {
                @Override
                public void onResponse(@NonNull Call<List<Map<String, Object>>> call, @NonNull Response<List<Map<String, Object>>> response) {
                    if (!isAdded()) return;
                    if (response.isSuccessful() && response.body() != null && !response.body().isEmpty()) {
                        Map<String, Object> config = response.body().get(0);
                        if (config.containsKey("contact_email") && config.get("contact_email") != null) {
                            contactEmail = String.valueOf(config.get("contact_email"));
                        }
                    }
                }

                @Override
                public void onFailure(@NonNull Call<List<Map<String, Object>>> call, @NonNull Throwable t) {}
            });
        } catch (Exception ignored) {}
    }

    private void showContactDialog() {
        if (!isAdded() || getContext() == null) return;
        View dialogView = LayoutInflater.from(getContext()).inflate(R.layout.dialog_contact_us, null);
        AlertDialog dialog = new AlertDialog.Builder(getContext())
                .setView(dialogView)
                .create();

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        TextView tvEmail = dialogView.findViewById(R.id.tv_email_address);
        ImageView btnCopyEmail = dialogView.findViewById(R.id.btn_copy_email);
        MaterialButton btnEmail = dialogView.findViewById(R.id.btn_email_now);
        MaterialButton btnClose = dialogView.findViewById(R.id.btn_close);

        if (tvEmail != null) tvEmail.setText(contactEmail);
        if (btnCopyEmail != null) {
            btnCopyEmail.setOnClickListener(v -> {
                if (getContext() == null) return;
                ClipboardManager clipboard = (ClipboardManager) getContext().getSystemService(Context.CLIPBOARD_SERVICE);
                if (clipboard != null) {
                    clipboard.setPrimaryClip(ClipData.newPlainText("Email Address", contactEmail));
                    Toast.makeText(getContext(), "Email address copied to clipboard", Toast.LENGTH_SHORT).show();
                }
            });
        }
        if (btnEmail != null) {
            btnEmail.setOnClickListener(v -> {
                try {
                    Intent intent = new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"));
                    intent.putExtra(Intent.EXTRA_EMAIL, new String[]{contactEmail});
                    intent.putExtra(Intent.EXTRA_SUBJECT, "Order Support - UP Mart");
                    startActivity(Intent.createChooser(intent, "Send Email"));
                } catch (Exception e) {
                    if (getContext() != null) {
                        Toast.makeText(getContext(), "No email app found", Toast.LENGTH_SHORT).show();
                    }
                }
            });
        }
        if (btnClose != null) btnClose.setOnClickListener(v -> dialog.dismiss());
        dialog.show();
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

    private void setupFilterTabs(View view) {
        filterTabs.clear();
        filterTabs.add(new FilterTabViews("ALL", view.findViewById(R.id.tab_card_all), view.findViewById(R.id.tab_icon_all), view.findViewById(R.id.tab_text_all), view.findViewById(R.id.tab_indicator_all)));
        filterTabs.add(new FilterTabViews("PENDING", view.findViewById(R.id.tab_card_pending), view.findViewById(R.id.tab_icon_pending), view.findViewById(R.id.tab_text_pending), view.findViewById(R.id.tab_indicator_pending)));
        filterTabs.add(new FilterTabViews("CONFIRMED", view.findViewById(R.id.tab_card_confirmed), view.findViewById(R.id.tab_icon_confirmed), view.findViewById(R.id.tab_text_confirmed), view.findViewById(R.id.tab_indicator_confirmed)));
        filterTabs.add(new FilterTabViews("SHIPPED", view.findViewById(R.id.tab_card_shipped), view.findViewById(R.id.tab_icon_shipped), view.findViewById(R.id.tab_text_shipped), view.findViewById(R.id.tab_indicator_shipped)));
        filterTabs.add(new FilterTabViews("DELIVERED", view.findViewById(R.id.tab_card_delivered), view.findViewById(R.id.tab_icon_delivered), view.findViewById(R.id.tab_text_delivered), view.findViewById(R.id.tab_indicator_delivered)));
        filterTabs.add(new FilterTabViews("REPLACE", view.findViewById(R.id.tab_card_replace), view.findViewById(R.id.tab_icon_replace), view.findViewById(R.id.tab_text_replace), view.findViewById(R.id.tab_indicator_replace)));
        filterTabs.add(new FilterTabViews("CANCELLED", view.findViewById(R.id.tab_card_cancelled), view.findViewById(R.id.tab_icon_cancelled), view.findViewById(R.id.tab_text_cancelled), view.findViewById(R.id.tab_indicator_cancelled)));

        for (FilterTabViews tab : filterTabs) {
            if (tab.card != null) {
                tab.card.setOnClickListener(v -> {
                    currentFilter = tab.key;
                    updateFilterTabSelectionUI();
                    filterOrders(currentFilter);
                });
            }
        }
        updateFilterTabSelectionUI();
    }

    private void updateFilterTabSelectionUI() {
        if (getContext() == null) return;
        int darkGray = Color.parseColor("#374151");
        int white = ContextCompat.getColor(getContext(), R.color.white);

        for (FilterTabViews tab : filterTabs) {
            boolean selected = tab.key.equalsIgnoreCase(currentFilter);
            if (tab.card != null) {
                tab.card.setBackgroundResource(selected ? R.drawable.bg_order_tab_selected : R.drawable.bg_order_tab_unselected);
            }
            if (tab.icon != null) {
                tab.icon.setColorFilter(selected ? white : darkGray);
            }
            if (tab.text != null) {
                tab.text.setTextColor(selected ? white : darkGray);
                tab.text.setTypeface(null, selected ? Typeface.BOLD : Typeface.NORMAL);
            }
            if (tab.indicator != null) {
                tab.indicator.setVisibility(selected ? View.VISIBLE : View.INVISIBLE);
            }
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
            public void onResponse(@NonNull Call<List<Map<String, Object>>> call, @NonNull Response<List<Map<String, Object>>> response) {
                if (response.isSuccessful() && response.body() != null) {
                    allOrders.clear();
                    for (Map<String, Object> orderMap : response.body()) {
                        parseOrder(orderMap);
                    }
                }
                fetchReplaceOrdersFromSupabase(authHeader, userId);
            }

            @Override
            public void onFailure(@NonNull Call<List<Map<String, Object>>> call, @NonNull Throwable t) {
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
            public void onResponse(@NonNull Call<List<Map<String, Object>>> call, @NonNull Response<List<Map<String, Object>>> response) {
                replacementOrders.clear();
                if (response.isSuccessful() && response.body() != null) {
                    for (Map<String, Object> replaceMap : response.body()) {
                        parseReplacementOrder(replaceMap);
                    }
                }
                fetchCancelOrdersFromSupabase(authHeader, userId);
            }

            @Override
            public void onFailure(@NonNull Call<List<Map<String, Object>>> call, @NonNull Throwable t) {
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
            public void onResponse(@NonNull Call<List<Map<String, Object>>> call, @NonNull Response<List<Map<String, Object>>> response) {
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
            public void onFailure(@NonNull Call<List<Map<String, Object>>> call, @NonNull Throwable t) {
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
        filterOrders(currentFilter);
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
            String placedTime = "";
            if (dateDisplay.contains(", ")) {
                String[] parts = dateDisplay.split(", ");
                if (parts.length > 1) placedTime = parts[1].trim();
            }

            String customerName = String.valueOf(orderMap.get("customer_name"));
            String customerPhone = String.valueOf(orderMap.get("customer_phone"));
            if (customerPhone != null && customerPhone.toLowerCase().startsWith("phone:")) {
                customerPhone = customerPhone.substring(6).trim();
            }
            String paymentMethod = String.valueOf(orderMap.get("payment_method"));
            String finalAmount = orderMap.get("final_amount") != null ? String.valueOf(orderMap.get("final_amount")) : "0";
            String totalMrpStr = orderMap.get("total_mrp") != null ? String.valueOf(orderMap.get("total_mrp")) : "0";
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
                if (items.isEmpty()) return;

                List<String> itemImages = new ArrayList<>();
                List<String> productNames = new ArrayList<>();
                int totalItemsCount = 0;

                String firstProductName = "Order Items";
                String firstPrice = finalAmount;
                int firstQty = 1;
                String firstImageUrl = "";
                String firstSize = "";
                String firstProductId = "";
                String effectiveStatus = mainStatus;

                for (int i = 0; i < items.size(); i++) {
                    Map<String, Object> item = items.get(i);
                    String pName = item.get("product_name") != null ? String.valueOf(item.get("product_name")) : "Product";
                    String img = item.get("product_image") != null ? String.valueOf(item.get("product_image")) : "";

                    int qty = 1;
                    Object qtyObj = item.get("quantity");
                    if (qtyObj instanceof Number) {
                        qty = Math.max(1, ((Number) qtyObj).intValue());
                    }
                    totalItemsCount += qty;

                    if (!img.isEmpty() && !"null".equalsIgnoreCase(img)) {
                        itemImages.add(img);
                    }
                    productNames.add(pName);

                    if (i == 0) {
                        firstProductName = pName;
                        firstPrice = item.get("price_per_unit") != null ? String.valueOf(item.get("price_per_unit")) : finalAmount;
                        firstQty = qty;
                        firstImageUrl = img;
                        firstSize = item.containsKey("product_size") ? String.valueOf(item.get("product_size")) : "";
                        firstProductId = item.containsKey("product_id") ? String.valueOf(item.get("product_id")) : "";

                        String itemStatusStr = item.get("item_status") != null ? String.valueOf(item.get("item_status")).trim() : null;
                        if (items.size() == 1 && itemStatusStr != null && !itemStatusStr.equalsIgnoreCase("Pending") && !itemStatusStr.equalsIgnoreCase("null")) {
                            effectiveStatus = itemStatusStr;
                        }
                    }
                }

                String summaryName = productNames.size() > 1
                        ? firstProductName + " + " + (productNames.size() - 1) + " more"
                        : firstProductName;

                double mrpVal = PriceUtils.parsePrice(totalMrpStr);
                double finalVal = PriceUtils.parsePrice(finalAmount);
                int savings = (mrpVal > finalVal && finalVal > 0) ? (int) Math.round(mrpVal - finalVal) : 0;

                OrderModel groupedOrder = new OrderModel(
                        orderId, orderNumber, dateDisplay, summaryName, firstPrice, firstQty,
                        effectiveStatus, firstImageUrl, customerName, customerPhone, fullAddress,
                        lat, lng, paymentMethod, finalAmount, replacementReason, firstSize, firstProductId
                );
                groupedOrder.setItemImages(itemImages);
                groupedOrder.setTotalItemsCount(totalItemsCount);
                groupedOrder.setTotalSavings(savings);
                groupedOrder.setPlacedTimeText(placedTime);
                groupedOrder.setSearchableProductNames(TextUtils.join(" ", productNames));
                allOrders.add(groupedOrder);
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
        startActivity(new Intent(getContext(), CheckoutActivity.class));
    }

    @Override
    public void onViewDetailsClick(OrderModel order) {}

    private void filterOrders(String filterStatus) {
        List<OrderModel> tabFiltered = new ArrayList<>();
        if ("REPLACE".equalsIgnoreCase(filterStatus) || "REPLACEMENT".equalsIgnoreCase(filterStatus)) {
            tabFiltered.addAll(replacementOrders);
        } else if ("CANCELLED".equalsIgnoreCase(filterStatus) || "CANCELLATION".equalsIgnoreCase(filterStatus) || "CANCEL".equalsIgnoreCase(filterStatus)) {
            tabFiltered.addAll(cancellationOrders);
            for (OrderModel order : allOrders) {
                String st = order.getStatus();
                if (st != null && (st.equalsIgnoreCase("Cancelled") || st.equalsIgnoreCase("Out of Stock"))) {
                    tabFiltered.add(order);
                }
            }
        } else if ("ALL".equalsIgnoreCase(filterStatus)) {
            tabFiltered.addAll(allOrders);
            tabFiltered.addAll(replacementOrders);
            tabFiltered.addAll(cancellationOrders);
        } else {
            for (OrderModel order : allOrders) {
                String orderStatus = order.getStatus();
                if (orderStatus == null) continue;

                if (orderStatus.equalsIgnoreCase(filterStatus)) {
                    tabFiltered.add(order);
                } else if (filterStatus.equalsIgnoreCase("PENDING") &&
                        (orderStatus.equalsIgnoreCase("Pending") || orderStatus.equalsIgnoreCase("Order Placed") || orderStatus.equalsIgnoreCase("Processing"))) {
                    tabFiltered.add(order);
                } else if (filterStatus.equalsIgnoreCase("CONFIRMED") &&
                        (orderStatus.equalsIgnoreCase("Confirmed") || orderStatus.equalsIgnoreCase("Ready to Ship"))) {
                    tabFiltered.add(order);
                } else if (filterStatus.equalsIgnoreCase("SHIPPED") &&
                        (orderStatus.equalsIgnoreCase("Shipped") || orderStatus.equalsIgnoreCase("Out for Delivery"))) {
                    tabFiltered.add(order);
                } else if (filterStatus.equalsIgnoreCase("DELIVERED") &&
                        (orderStatus.equalsIgnoreCase("Delivered") || orderStatus.equalsIgnoreCase("Replacement Requested") || orderStatus.equalsIgnoreCase("Replacement Request") || orderStatus.equalsIgnoreCase("Replaced"))) {
                    tabFiltered.add(order);
                }
            }
        }

        List<OrderModel> finalList;
        if (currentSearchQuery.isEmpty()) {
            finalList = tabFiltered;
        } else {
            finalList = new ArrayList<>();
            List<int[]> scoredIndices = new ArrayList<>();
            for (int i = 0; i < tabFiltered.size(); i++) {
                int score = computeOrderSearchScore(tabFiltered.get(i), currentSearchQuery);
                if (score > 0) {
                    scoredIndices.add(new int[]{i, score});
                }
            }
            scoredIndices.sort((a, b) -> {
                int cmp = Integer.compare(b[1], a[1]);
                return cmp != 0 ? cmp : Integer.compare(a[0], b[0]);
            });
            for (int[] pair : scoredIndices) {
                finalList.add(tabFiltered.get(pair[0]));
            }
        }

        adapter.updateData(finalList);
        if (layoutEmptyOrders != null) {
            layoutEmptyOrders.setVisibility(finalList.isEmpty() ? View.VISIBLE : View.GONE);
        }
    }

    private int computeOrderSearchScore(OrderModel order, String query) {
        if (order == null || query == null || query.isEmpty()) return 0;
        String prodNames = order.getSearchableProductNames().toLowerCase(Locale.ROOT);
        String prodTitle = order.getProductName() != null ? order.getProductName().toLowerCase(Locale.ROOT) : "";
        String ordNum = order.getOrderNumber() != null ? order.getOrderNumber().toLowerCase(Locale.ROOT) : "";
        String ordId = order.getOrderId() != null ? order.getOrderId().toLowerCase(Locale.ROOT) : "";
        String status = order.getStatus() != null ? order.getStatus().toLowerCase(Locale.ROOT) : "";
        String customer = order.getCustomerName() != null ? order.getCustomerName().toLowerCase(Locale.ROOT) : "";
        String address = order.getFullAddress() != null ? order.getFullAddress().toLowerCase(Locale.ROOT) : "";
        String payment = order.getPaymentMethod() != null ? order.getPaymentMethod().toLowerCase(Locale.ROOT) : "";

        if (prodTitle.startsWith(query) || ordNum.startsWith(query) || prodNames.startsWith(query)) {
            return 1000;
        }
        for (String w : prodNames.split("[\\s,._\\-/()&+]+")) {
            if (!w.isEmpty() && w.startsWith(query)) {
                return 750;
            }
        }
        if (prodNames.contains(query) || ordNum.contains(query) || ordId.contains(query)) {
            return 500;
        }
        if (status.contains(query) || customer.contains(query) || address.contains(query) || payment.contains(query)) {
            return 250;
        }
        String[] tokens = query.split("\\s+");
        if (tokens.length > 1) {
            String combined = prodNames + " " + ordNum + " " + ordId + " " + status + " " + customer + " " + address;
            boolean allMatch = true;
            for (String tok : tokens) {
                if (!tok.isEmpty() && !combined.contains(tok)) {
                    allMatch = false;
                    break;
                }
            }
            if (allMatch) return 300;
        }
        return 0;
    }

    private void hideOrdersKeyboard() {
        if (!isAdded() || getContext() == null || etSearch == null) return;
        InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(etSearch.getWindowToken(), 0);
        }
    }
}
