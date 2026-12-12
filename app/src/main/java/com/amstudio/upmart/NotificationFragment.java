package com.amstudio.upmart;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import com.amstudio.upmart.api.SessionManager;
import com.amstudio.upmart.api.SupabaseClient;
import com.amstudio.upmart.models.NotificationModel;
import com.amstudio.upmart.models.ProductModel;
import com.amstudio.upmart.utils.DataCache;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class NotificationFragment extends Fragment {

    private static final String PREF_NOTIF = "UpMartNotifPrefs";
    private static final String KEY_READ_PREFIX = "read_ids_";
    private static final Pattern OTP_PATTERN = Pattern.compile("(?i)OTP\\s*[:\\-]?\\s*(\\d{4,6})");

    private SessionManager sessionManager;
    private SwipeRefreshLayout swipeRefresh;
    private RecyclerView rvNotifications;
    private ProgressBar progressBar;
    private LinearLayout emptyLayout;
    private TextView tvMarkAllRead;
    private NotificationAdapter adapter;
    private final List<NotificationModel> notificationList = new ArrayList<>();

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_notification, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        sessionManager = new SessionManager(requireContext());

        swipeRefresh = view.findViewById(R.id.swipe_refresh_notifications);
        rvNotifications = view.findViewById(R.id.rv_notifications);
        progressBar = view.findViewById(R.id.progress_notifications);
        emptyLayout = view.findViewById(R.id.layout_notifications_empty);
        tvMarkAllRead = view.findViewById(R.id.tv_mark_all_read);

        View btnBack = view.findViewById(R.id.btn_notification_back);
        if (btnBack != null) {
            btnBack.setOnClickListener(v -> {
                if (getActivity() instanceof HomeActivity) {
                    ((HomeActivity) getActivity()).closeNotifications();
                }
            });
        }

        if (tvMarkAllRead != null) {
            tvMarkAllRead.setOnClickListener(v -> markAllNotificationsAsRead());
        }

        if (swipeRefresh != null) {
            swipeRefresh.setColorSchemeResources(R.color.brand_red);
            swipeRefresh.setOnRefreshListener(this::fetchNotifications);
        }

        String userId = sessionManager.getUserId();
        adapter = new NotificationAdapter(requireContext(), userId, this::handleNotificationClick);
        rvNotifications.setLayoutManager(new LinearLayoutManager(getContext()));
        rvNotifications.setAdapter(adapter);

        fetchNotifications();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (isAdded() && !isHidden()) {
            fetchNotifications();
        }
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && isAdded()) {
            fetchNotifications();
        }
    }

    public void fetchNotifications() {
        if (!isAdded() || getContext() == null) return;

        if (notificationList.isEmpty() && progressBar != null && (swipeRefresh == null || !swipeRefresh.isRefreshing())) {
            progressBar.setVisibility(View.VISIBLE);
        }

        String userId = sessionManager != null ? sessionManager.getUserId() : "";
        String token = sessionManager != null ? sessionManager.getToken() : null;
        String authHeader = "Bearer " + (token != null && !token.isEmpty() ? token : SupabaseClient.SUPABASE_ANON_KEY);

        Map<String, String> filters = buildNotificationQuery(userId);

        SupabaseClient.getApiService().fetchNotifications(
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                filters
        ).enqueue(new Callback<List<NotificationModel>>() {
            @Override
            public void onResponse(@NonNull Call<List<NotificationModel>> call, @NonNull Response<List<NotificationModel>> response) {
                if (swipeRefresh != null) swipeRefresh.setRefreshing(false);
                if (progressBar != null) progressBar.setVisibility(View.GONE);
                if (!isAdded() || getContext() == null) return;

                if (response.isSuccessful() && response.body() != null) {
                    notificationList.clear();
                    notificationList.addAll(response.body());
                    applyLocalFallbacks(notificationList);
                    adapter.setItems(notificationList);
                    updateEmptyAndActionsState();
                    notifyHomeBadgeRefresh();
                    enrichWithUserOrders(userId, authHeader);
                } else {
                    updateEmptyAndActionsState();
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<NotificationModel>> call, @NonNull Throwable t) {
                if (swipeRefresh != null) swipeRefresh.setRefreshing(false);
                if (progressBar != null) progressBar.setVisibility(View.GONE);
                if (!isAdded() || getContext() == null) return;
                updateEmptyAndActionsState();
                Toast.makeText(getContext(), "Unable to load notifications", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void applyLocalFallbacks(List<NotificationModel> list) {
        if (getContext() == null) return;
        SharedPreferences otpPrefs = getContext().getSharedPreferences("OrderOtpPrefs", Context.MODE_PRIVATE);
        List<ProductModel> cachedProducts = DataCache.getInstance().getProducts();

        for (NotificationModel item : list) {
            if (item.getDeliveryOtp().isEmpty()) {
                String parsedOtp = extractOtpFromText(item.getTitle());
                if (parsedOtp.isEmpty()) {
                    parsedOtp = extractOtpFromText(item.getMessage());
                }
                if (parsedOtp.isEmpty() && !item.getOrderId().isEmpty()) {
                    String ref = item.getOrderId().trim();
                    parsedOtp = otpPrefs.getString("otp_id_" + ref, "");
                    if (parsedOtp.isEmpty()) {
                        parsedOtp = otpPrefs.getString("otp_num_" + ref, "");
                    }
                }
                if (!parsedOtp.isEmpty()) {
                    item.setDeliveryOtp(parsedOtp);
                }
            }

            // If broadcast/general notification mentions a cached product, link that product & image
            if (item.getOrderId().isEmpty() && item.getProductId().isEmpty() && cachedProducts != null) {
                String haystack = (item.getTitle() + " " + item.getMessage()).toLowerCase();
                for (ProductModel product : cachedProducts) {
                    String pName = product.getProductName();
                    if (pName != null && pName.trim().length() >= 4 && haystack.contains(pName.trim().toLowerCase())) {
                        item.setProductId(product.getProductId());
                        item.setProductName(pName.trim());
                        item.setProductImageUrl(product.getProductImage());
                        String price = product.getEffectiveSellingPrice();
                        if (price != null && !price.isEmpty()) {
                            item.setProductDetailsSummary("₹" + cleanAmount(price));
                        }
                        break;
                    }
                }
            }
        }
    }

    private void enrichWithUserOrders(String userId, String authHeader) {
        if (userId == null || userId.trim().isEmpty() || notificationList.isEmpty()) return;

        boolean hasOrderRef = false;
        for (NotificationModel item : notificationList) {
            if (!item.getOrderId().isEmpty() && !"null".equalsIgnoreCase(item.getOrderId())) {
                hasOrderRef = true;
                break;
            }
        }
        if (!hasOrderRef) return;

        Map<String, String> orderFilters = new HashMap<>();
        orderFilters.put("select", "id,order_number,order_status,final_amount,order_items,delivery_address,customer_name,customer_phone,payment_method");
        orderFilters.put("user_id", "eq." + userId.trim());
        orderFilters.put("order", "created_at.desc");
        orderFilters.put("limit", "60");

        SupabaseClient.getApiService().fetchDataWithFilters(
                "orders",
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                orderFilters
        ).enqueue(new Callback<List<Map<String, Object>>>() {
            @Override
            public void onResponse(@NonNull Call<List<Map<String, Object>>> call, @NonNull Response<List<Map<String, Object>>> response) {
                if (!isAdded() || getContext() == null) return;
                if (!response.isSuccessful() || response.body() == null || response.body().isEmpty()) return;

                Map<String, Map<String, Object>> byId = new HashMap<>();
                Map<String, Map<String, Object>> byOrderNum = new HashMap<>();

                for (Map<String, Object> order : response.body()) {
                    String idStr = cleanNumericId(order.get("id"));
                    if (!idStr.isEmpty()) byId.put(idStr, order);

                    Object numObj = order.get("order_number");
                    if (numObj != null) {
                        String num = String.valueOf(numObj).trim();
                        if (!num.isEmpty()) {
                            byOrderNum.put(num, order);
                            if (num.startsWith("#")) {
                                byOrderNum.put(num.substring(1), order);
                            }
                        }
                    }
                }

                boolean changed = false;
                for (NotificationModel item : notificationList) {
                    String ref = item.getOrderId().trim();
                    if (ref.isEmpty() || "null".equalsIgnoreCase(ref)) continue;

                    Map<String, Object> matchedOrder = byId.get(ref);
                    if (matchedOrder == null) matchedOrder = byOrderNum.get(ref);
                    if (matchedOrder == null && ref.startsWith("#")) {
                        matchedOrder = byOrderNum.get(ref.substring(1));
                    }

                    if (matchedOrder != null) {
                        bindOrderDataToNotification(item, matchedOrder);
                        changed = true;
                    }
                }

                if (changed && adapter != null) {
                    adapter.setItems(notificationList);
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<Map<String, Object>>> call, @NonNull Throwable t) {
                // Keep basic notification list visible
            }
        });
    }

    @SuppressWarnings("unchecked")
    private void bindOrderDataToNotification(NotificationModel item, Map<String, Object> order) {
        String idStr = cleanNumericId(order.get("id"));
        if (!idStr.isEmpty()) item.setResolvedOrderId(idStr);

        String orderNum = safeStr(order.get("order_number"));
        item.setOrderNumber(orderNum);
        item.setOrderStatus(safeStr(order.get("order_status")));
        item.setFinalAmount(cleanAmount(safeStr(order.get("final_amount"))));
        item.setCustomerName(safeStr(order.get("customer_name")));
        item.setCustomerPhone(safeStr(order.get("customer_phone")));
        item.setPaymentMethod(safeStr(order.get("payment_method")));

        String otp = safeStr(order.get("delivery_otp"));
        Object addrObj = order.get("delivery_address");
        if (addrObj instanceof Map) {
            Map<String, Object> addrMap = (Map<String, Object>) addrObj;
            item.setFullAddress(safeStr(addrMap.get("full_address")));
            if (otp.isEmpty()) {
                otp = safeStr(addrMap.get("delivery_otp"));
            }
        }
        if (!otp.isEmpty()) {
            item.setDeliveryOtp(otp);
        }

        Object itemsObj = order.get("order_items");
        if (itemsObj instanceof List && !((List<?>) itemsObj).isEmpty()) {
            List<Map<String, Object>> orderItems = (List<Map<String, Object>>) itemsObj;
            Map<String, Object> first = orderItems.get(0);
            String firstName = safeStr(first.get("product_name"));
            String firstImg = safeStr(first.get("product_image"));
            String firstPid = safeStr(first.get("product_id"));
            String firstPrice = cleanAmount(safeStr(first.get("price_per_unit")));
            String firstSize = safeStr(first.get("product_size"));

            int totalQty = 0;
            int firstQty = 1;
            for (int i = 0; i < orderItems.size(); i++) {
                int q = 1;
                Object qObj = orderItems.get(i).get("quantity");
                if (qObj instanceof Number) q = Math.max(1, ((Number) qObj).intValue());
                if (i == 0) firstQty = q;
                totalQty += q;
            }

            if (orderItems.size() > 1 && !firstName.isEmpty()) {
                item.setProductName(firstName + " (+" + (orderItems.size() - 1) + " more)");
            } else {
                item.setProductName(firstName);
            }
            item.setProductImageUrl(firstImg);
            item.setProductId(firstPid);
            item.setProductPrice(firstPrice);
            item.setProductQuantity(firstQty);
            item.setProductSize(firstSize);

            StringBuilder meta = new StringBuilder();
            if (!orderNum.isEmpty()) meta.append(orderNum);
            if (totalQty > 0) {
                if (meta.length() > 0) meta.append(" • ");
                meta.append(totalQty == 1 ? "Qty: 1" : "Qty: " + totalQty);
            }
            if (!item.getFinalAmount().isEmpty()) {
                if (meta.length() > 0) meta.append(" • ");
                meta.append("₹").append(item.getFinalAmount());
            }
            if (!item.getOrderStatus().isEmpty()) {
                if (meta.length() > 0) meta.append(" • ");
                meta.append(item.getOrderStatus());
            }
            item.setProductDetailsSummary(meta.toString());
        }
    }

    private void updateEmptyAndActionsState() {
        if (emptyLayout != null && rvNotifications != null) {
            boolean empty = notificationList.isEmpty();
            emptyLayout.setVisibility(empty ? View.VISIBLE : View.GONE);
            rvNotifications.setVisibility(empty ? View.GONE : View.VISIBLE);
        }
        if (tvMarkAllRead != null && getContext() != null) {
            String userId = sessionManager != null ? sessionManager.getUserId() : "";
            int unread = countUnread(getContext(), userId, notificationList);
            tvMarkAllRead.setVisibility(unread > 0 ? View.VISIBLE : View.GONE);
        }
    }

    private void handleNotificationClick(NotificationModel item, int position) {
        if (getContext() == null) return;
        String userId = sessionManager != null ? sessionManager.getUserId() : "";

        if (!isNotificationRead(getContext(), userId, item)) {
            markLocallyRead(getContext(), userId, item.getId());
            if (!item.isBroadcast()) {
                item.setRead(true);
                patchNotificationReadInSupabase(item.getId());
            }
            if (adapter != null) {
                adapter.notifyItemChanged(position);
            }
            updateEmptyAndActionsState();
            notifyHomeBadgeRefresh();
        }

        String orderId = item.getResolvedOrderId();
        if (orderId != null && !orderId.trim().isEmpty() && !"null".equalsIgnoreCase(orderId.trim())) {
            Intent intent = new Intent(getContext(), OrderDetailsActivity.class);
            intent.putExtra("order_id", orderId.trim());
            intent.putExtra("order_number", !item.getOrderNumber().isEmpty() ? item.getOrderNumber() : "#" + orderId.trim());
            intent.putExtra("product_id", item.getProductId());
            intent.putExtra("product_name", item.getProductName());
            intent.putExtra("image_url", item.getProductImageUrl());
            intent.putExtra("price", !item.getProductPrice().isEmpty() ? item.getProductPrice() : "0");
            intent.putExtra("quantity", item.getProductQuantity());
            intent.putExtra("product_size", item.getProductSize());
            intent.putExtra("final_amount", !item.getFinalAmount().isEmpty() ? item.getFinalAmount() : "0");
            intent.putExtra("status", !item.getOrderStatus().isEmpty() ? item.getOrderStatus() : "Pending");
            intent.putExtra("delivery_otp", item.getDeliveryOtp());
            intent.putExtra("customer_name", item.getCustomerName());
            intent.putExtra("customer_phone", item.getCustomerPhone());
            intent.putExtra("full_address", item.getFullAddress());
            intent.putExtra("payment_method", !item.getPaymentMethod().isEmpty() ? item.getPaymentMethod() : "COD");
            startActivity(intent);
            return;
        }

        String productId = item.getProductId();
        if (productId != null && !productId.trim().isEmpty() && !"null".equalsIgnoreCase(productId.trim())) {
            ProductModel matchedProduct = findCachedProductById(productId.trim());
            if (matchedProduct != null && getActivity() instanceof HomeActivity) {
                ((HomeActivity) getActivity()).openProductDetail(matchedProduct);
            } else {
                Intent intent = new Intent(getContext(), ProductDetailActivity.class);
                intent.putExtra("product_id", productId.trim());
                startActivity(intent);
            }
        }
    }

    @Nullable
    private ProductModel findCachedProductById(String productId) {
        List<ProductModel> products = DataCache.getInstance().getProducts();
        if (products == null) return null;
        for (ProductModel p : products) {
            if (productId.equals(p.getProductId())) {
                return p;
            }
        }
        return null;
    }

    private void markAllNotificationsAsRead() {
        if (getContext() == null || notificationList.isEmpty()) return;
        String userId = sessionManager != null ? sessionManager.getUserId() : "";

        boolean hasUserUnread = false;
        for (NotificationModel item : notificationList) {
            markLocallyRead(getContext(), userId, item.getId());
            if (!item.isBroadcast() && !item.isRead()) {
                item.setRead(true);
                hasUserUnread = true;
            }
        }

        if (adapter != null) {
            adapter.notifyDataSetChanged();
        }
        updateEmptyAndActionsState();
        notifyHomeBadgeRefresh();

        if (hasUserUnread && userId != null && !userId.isEmpty()) {
            String token = sessionManager != null ? sessionManager.getToken() : null;
            String authHeader = "Bearer " + (token != null && !token.isEmpty() ? token : SupabaseClient.SUPABASE_ANON_KEY);

            Map<String, String> filters = new HashMap<>();
            filters.put("user_id", "eq." + userId);
            filters.put("is_read", "eq.false");

            Map<String, Object> body = new HashMap<>();
            body.put("is_read", true);

            SupabaseClient.getApiService().updateDataByColumn(
                    "notifications",
                    SupabaseClient.SUPABASE_ANON_KEY,
                    authHeader,
                    filters,
                    body
            ).enqueue(new Callback<ResponseBody>() {
                @Override
                public void onResponse(@NonNull Call<ResponseBody> call, @NonNull Response<ResponseBody> response) {
                    // Updated on server
                }

                @Override
                public void onFailure(@NonNull Call<ResponseBody> call, @NonNull Throwable t) {
                    // Already marked locally
                }
            });
        }
    }

    private void patchNotificationReadInSupabase(long notificationId) {
        String token = sessionManager != null ? sessionManager.getToken() : null;
        String authHeader = "Bearer " + (token != null && !token.isEmpty() ? token : SupabaseClient.SUPABASE_ANON_KEY);

        Map<String, Object> body = new HashMap<>();
        body.put("is_read", true);

        SupabaseClient.getApiService().updateData(
                "notifications",
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                "eq." + notificationId,
                body
        ).enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(@NonNull Call<ResponseBody> call, @NonNull Response<ResponseBody> response) {
                // Updated on server
            }

            @Override
            public void onFailure(@NonNull Call<ResponseBody> call, @NonNull Throwable t) {
                // Already marked locally
            }
        });
    }

    private void notifyHomeBadgeRefresh() {
        if (getActivity() instanceof HomeActivity) {
            ((HomeActivity) getActivity()).refreshHomeNotificationBadge();
        }
    }

    private static String extractOtpFromText(String text) {
        if (text == null || text.isEmpty()) return "";
        Matcher matcher = OTP_PATTERN.matcher(text);
        if (matcher.find() && matcher.group(1) != null) {
            return matcher.group(1);
        }
        return "";
    }

    private static String cleanNumericId(Object obj) {
        if (obj == null) return "";
        if (obj instanceof Number) {
            return String.valueOf(((Number) obj).longValue());
        }
        String s = String.valueOf(obj).trim();
        if ("null".equalsIgnoreCase(s)) return "";
        if (s.endsWith(".0")) s = s.substring(0, s.length() - 2);
        return s;
    }

    private static String safeStr(Object obj) {
        if (obj == null) return "";
        String s = String.valueOf(obj).trim();
        return "null".equalsIgnoreCase(s) ? "" : s;
    }

    private static String cleanAmount(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        return raw.endsWith(".0") ? raw.substring(0, raw.length() - 2) : raw;
    }

    public static Map<String, String> buildNotificationQuery(@Nullable String userId) {
        Map<String, String> filters = new HashMap<>();
        filters.put("select", "*");
        filters.put("order", "created_at.desc");
        if (userId != null && !userId.trim().isEmpty()) {
            filters.put("or", "(user_id.eq." + userId.trim() + ",user_id.is.null,user_id.eq.all,user_id.eq.ALL)");
        } else {
            filters.put("or", "(user_id.is.null,user_id.eq.all,user_id.eq.ALL)");
        }
        return filters;
    }

    public static boolean isNotificationRead(@NonNull Context context, @Nullable String userId, @NonNull NotificationModel item) {
        if (!item.isBroadcast() && item.isRead()) {
            return true;
        }
        return getLocalReadIds(context, userId).contains(String.valueOf(item.getId()));
    }

    public static int countUnread(@NonNull Context context, @Nullable String userId, @Nullable List<NotificationModel> items) {
        if (items == null || items.isEmpty()) return 0;
        Set<String> localRead = getLocalReadIds(context, userId);
        int unread = 0;
        for (NotificationModel item : items) {
            boolean read = (!item.isBroadcast() && item.isRead()) || localRead.contains(String.valueOf(item.getId()));
            if (!read) unread++;
        }
        return unread;
    }

    private static Set<String> getLocalReadIds(@NonNull Context context, @Nullable String userId) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NOTIF, Context.MODE_PRIVATE);
        String key = KEY_READ_PREFIX + (userId != null ? userId.trim() : "guest");
        Set<String> stored = prefs.getStringSet(key, null);
        return stored != null ? new HashSet<>(stored) : new HashSet<>();
    }

    private static void markLocallyRead(@NonNull Context context, @Nullable String userId, long notificationId) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NOTIF, Context.MODE_PRIVATE);
        String key = KEY_READ_PREFIX + (userId != null ? userId.trim() : "guest");
        Set<String> updated = new HashSet<>(getLocalReadIds(context, userId));
        updated.add(String.valueOf(notificationId));
        prefs.edit().putStringSet(key, updated).apply();
    }
}
