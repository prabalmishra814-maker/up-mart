package com.amstudio.upmart;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import com.amstudio.upmart.api.SessionManager;
import com.amstudio.upmart.api.SupabaseClient;
import com.amstudio.upmart.models.WishlistModel;
import com.amstudio.upmart.utils.DataCache;
import com.bumptech.glide.Glide;
import com.google.android.material.button.MaterialButton;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class ProfileFragment extends Fragment {

    private String facebookUrl = "https://www.facebook.com";
    private String instagramUrl = "https://www.instagram.com";
    private String contactEmail = "support@upmart.com";

    private int cachedLiveOrderCount = -1;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_profile, container, false);
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshProfileData();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden) {
            refreshProfileData();
        }
    }

    private void refreshProfileData() {
        if (getView() == null || getContext() == null) return;
        new com.amstudio.upmart.chat.security.HiddenChatLockManager(getContext()).lockNow();
        SessionManager sessionManager = new SessionManager(getContext());

        bindSessionHeader(getView(), sessionManager);
        updateProfileCartBadge(DataCache.getInstance().getCartProductIds().size());
        updateAccountStats();

        if (getActivity() instanceof HomeActivity) {
            ((HomeActivity) getActivity()).refreshBottomCartBadge();
        }

        // Sync live data from Supabase backend
        fetchUserProfile(sessionManager);
        fetchWishlistStats(sessionManager);
        fetchCartStats(sessionManager);
        fetchOrderStats(sessionManager);
        fetchAppConfig();
    }

    private void bindSessionHeader(@NonNull View root, @NonNull SessionManager sessionManager) {
        TextView tvName = root.findViewById(R.id.tv_profile_name);
        if (tvName != null) {
            String name = sessionManager.getUserName();
            tvName.setText(name != null && !name.trim().isEmpty() ? name : "Guest User");
        }

        TextView tvEmail = root.findViewById(R.id.tv_profile_email);
        if (tvEmail != null) {
            String email = sessionManager.getUserEmail();
            tvEmail.setText(email != null && !email.trim().isEmpty() ? email : "Tap Edit to update details");
        }

        TextView tvPhone = root.findViewById(R.id.tv_profile_phone);
        if (tvPhone != null) {
            String phone = sessionManager.getUserPhone();
            if (phone != null && !phone.isEmpty() && !"null".equalsIgnoreCase(phone)) {
                if (phone.toLowerCase().startsWith("phone:")) {
                    phone = phone.substring(6).trim();
                }
                tvPhone.setText("+91 " + phone);
                tvPhone.setVisibility(View.VISIBLE);
            } else {
                tvPhone.setVisibility(View.GONE);
            }
        }

        ImageView ivProfile = root.findViewById(R.id.iv_profile_pic);
        if (ivProfile != null) {
            String profileUrl = sessionManager.getUserProfile();
            if (profileUrl != null && !profileUrl.isEmpty() && !"null".equalsIgnoreCase(profileUrl)) {
                Glide.with(this)
                        .load(profileUrl)
                        .placeholder(R.drawable.ic_person_24)
                        .error(R.drawable.ic_person_24)
                        .circleCrop()
                        .into(ivProfile);
            }
        }
    }

    private void updateAccountStats() {
        if (getView() == null) return;
        int orderCount = DataCache.getInstance().hasOrders()
                ? DataCache.getInstance().getOrders().size()
                : Math.max(0, cachedLiveOrderCount);
        int wishlistCount = DataCache.getInstance().getWishlistProductIds().size();
        int cartCount = DataCache.getInstance().getCartProductIds().size();

        TextView tvOrders = getView().findViewById(R.id.tv_stat_orders_count);
        TextView tvWishlist = getView().findViewById(R.id.tv_stat_wishlist_count);
        TextView tvCart = getView().findViewById(R.id.tv_stat_cart_count);

        if (tvOrders != null) tvOrders.setText(String.valueOf(orderCount));
        if (tvWishlist != null) tvWishlist.setText(String.valueOf(wishlistCount));
        if (tvCart != null) tvCart.setText(String.valueOf(cartCount));

        updateRowSubtitle(R.id.row_orders_nav, orderCount > 0
                ? orderCount + (orderCount == 1 ? " order placed" : " orders placed") + " • Track & manage"
                : "Track, cancel & view past orders");
        updateRowSubtitle(R.id.row_my_orders, cartCount > 0
                ? cartCount + (cartCount == 1 ? " item in your cart" : " items in your cart")
                : "View and manage items in cart");
        updateRowSubtitle(R.id.row_wishlist, wishlistCount > 0
                ? wishlistCount + (wishlistCount == 1 ? " saved product" : " saved products")
                : "Your saved products");
    }

    private void updateRowSubtitle(int rowId, String subtitle) {
        if (getView() == null) return;
        View row = getView().findViewById(rowId);
        if (row != null) {
            TextView tvSubtitle = row.findViewById(R.id.tv_row_subtitle);
            if (tvSubtitle != null && subtitle != null) {
                tvSubtitle.setText(subtitle);
                tvSubtitle.setVisibility(View.VISIBLE);
            }
        }
    }

    private void updateProfileCartBadge(int count) {
        if (getView() == null) return;
        TextView badge = getView().findViewById(R.id.tv_profile_cart_badge);
        if (badge != null) {
            if (count > 0) {
                badge.setText(String.valueOf(count));
                badge.setVisibility(View.VISIBLE);
            } else {
                badge.setVisibility(View.GONE);
            }
        }
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        try {
            Context context = getContext();
            if (context == null) return;

            View btnBackHeader = view.findViewById(R.id.btn_profile_back);
            if (btnBackHeader != null) {
                btnBackHeader.setOnClickListener(v -> {
                    if (getActivity() instanceof HomeActivity) {
                        ((HomeActivity) getActivity()).switchToHome();
                    }
                });
            }

            View btnWishlistHeader = view.findViewById(R.id.profile_wishlist_container);
            if (btnWishlistHeader != null) {
                btnWishlistHeader.setOnClickListener(v -> startActivity(new Intent(context, WishlistActivity.class)));
            }

            View btnCartHeader = view.findViewById(R.id.profile_cart_container);
            if (btnCartHeader != null) {
                btnCartHeader.setOnClickListener(v -> startActivity(new Intent(context, CartActivity.class)));
            }

            View btnEditHeader = view.findViewById(R.id.btn_edit_profile_header);
            if (btnEditHeader != null) {
                btnEditHeader.setOnClickListener(v -> startActivity(new Intent(context, EditProfileActivity.class)));
            }

            View statOrders = view.findViewById(R.id.stat_orders);
            if (statOrders != null) {
                statOrders.setOnClickListener(v -> {
                    if (getActivity() instanceof HomeActivity) {
                        ((HomeActivity) getActivity()).switchToOrders();
                    }
                });
            }

            View statWishlist = view.findViewById(R.id.stat_wishlist);
            if (statWishlist != null) {
                statWishlist.setOnClickListener(v -> startActivity(new Intent(context, WishlistActivity.class)));
            }

            View statCart = view.findViewById(R.id.stat_cart);
            if (statCart != null) {
                statCart.setOnClickListener(v -> startActivity(new Intent(context, CartActivity.class)));
            }

            // Shopping & Delivery Rows
            View rowOrdersNav = view.findViewById(R.id.row_orders_nav);
            if (rowOrdersNav != null) {
                setupRow(rowOrdersNav, "My Orders", "Track, cancel & view past orders", R.drawable.ic_orders, R.color.brand_red_light, R.color.brand_red);
                rowOrdersNav.setOnClickListener(v -> {
                    if (getActivity() instanceof HomeActivity) {
                        ((HomeActivity) getActivity()).switchToOrders();
                    }
                });
            }

            View rowMyOrders = view.findViewById(R.id.row_my_orders);
            if (rowMyOrders != null) {
                setupRow(rowMyOrders, "My Cart", "View and manage items in cart", R.drawable.ic_cart, R.color.brand_red_light, R.color.brand_red);
                rowMyOrders.setOnClickListener(v -> {
                    if (getContext() != null) startActivity(new Intent(getContext(), CartActivity.class));
                });
            }

            View rowWishlist = view.findViewById(R.id.row_wishlist);
            if (rowWishlist != null) {
                setupRow(rowWishlist, "Wishlist", "Your saved products", R.drawable.ic_heart_outline, R.color.cat_women_bg, R.color.status_cancelled);
                rowWishlist.setOnClickListener(v -> {
                    if (getContext() != null) startActivity(new Intent(getContext(), WishlistActivity.class));
                });
            }

            View rowAddresses = view.findViewById(R.id.row_addresses);
            if (rowAddresses != null) {
                setupRow(rowAddresses, "Saved Address", "Manage your delivery address", R.drawable.ic_location, R.color.brand_red_light, R.color.brand_red);
                rowAddresses.setOnClickListener(v -> {
                    if (getContext() != null) startActivity(new Intent(getContext(), AddAddressActivity.class));
                });
            }

            // Hidden Space Entry (Profile Only)
            View rowHiddenChat = view.findViewById(R.id.row_hidden_chat);
            if (rowHiddenChat != null) {
                setupRow(rowHiddenChat, "Hidden Space", "Secret end-to-end encrypted chat", R.drawable.ic_lock_chat, R.color.chat_accent_soft, R.color.chat_accent);
                rowHiddenChat.setOnClickListener(v -> onHiddenSpaceClicked());
            }

            // Support Section
            View rowContactUs = view.findViewById(R.id.row_contact_us);
            if (rowContactUs != null) {
                setupRow(rowContactUs, "Contact Us", "Get in touch with our support team", R.drawable.ic_headphones, R.color.cat_home_bg, R.color.status_processing);
                rowContactUs.setOnClickListener(v -> showContactDialog());
            }

            // Social Section
            View rowFacebook = view.findViewById(R.id.row_facebook);
            if (rowFacebook != null) {
                setupRow(rowFacebook, "Facebook", "Follow us on Facebook", R.drawable.ic_facebook, R.color.cat_electronics_bg, R.color.accent_blue);
                rowFacebook.setOnClickListener(v -> {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(facebookUrl)));
                    } catch (Exception e) { e.printStackTrace(); }
                });
            }

            View rowInstagram = view.findViewById(R.id.row_instagram);
            if (rowInstagram != null) {
                setupRow(rowInstagram, "Instagram", "Follow us on Instagram", R.drawable.ic_instagram, R.color.cat_women_bg, R.color.status_cancelled);
                rowInstagram.setOnClickListener(v -> {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(instagramUrl)));
                    } catch (Exception e) { e.printStackTrace(); }
                });
            }

            // Settings & More Section
            View rowSettings = view.findViewById(R.id.row_settings);
            if (rowSettings != null) {
                setupRow(rowSettings, "Settings & More", "About, legal info & log out", R.drawable.ic_settings, R.color.brand_red_light, R.color.brand_red);
                rowSettings.setOnClickListener(v -> {
                    if (getContext() != null) startActivity(new Intent(getContext(), SettingsActivity.class));
                });
            }

            refreshProfileData();

        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void onHiddenSpaceClicked() {
        if (!isAdded() || getContext() == null) return;
        SessionManager sessionManager = new SessionManager(getContext());
        String userId = sessionManager.getUserId();
        if (!sessionManager.isLoggedIn() || userId.isEmpty()) {
            Toast.makeText(getContext(), "Please sign in first to use Hidden Space", Toast.LENGTH_SHORT).show();
            startActivity(new Intent(getContext(), AuthActivity.class));
            return;
        }

        com.amstudio.upmart.chat.security.HiddenChatLockManager lockManager =
                new com.amstudio.upmart.chat.security.HiddenChatLockManager(getContext());
        if (android.text.TextUtils.isEmpty(lockManager.getCachedUsername(userId))) {
            showHiddenChatWelcomeDialog();
        } else {
            openHiddenChatFlow();
        }
    }

    private void showHiddenChatWelcomeDialog() {
        if (!isAdded() || getContext() == null) return;

        View dialogView = LayoutInflater.from(getContext()).inflate(R.layout.dialog_hidden_chat_welcome, null);
        AlertDialog dialog = new AlertDialog.Builder(getContext())
                .setView(dialogView)
                .create();

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        MaterialButton btnCancel = dialogView.findViewById(R.id.btn_hidden_chat_cancel);
        MaterialButton btnOk = dialogView.findViewById(R.id.btn_hidden_chat_ok);

        if (btnCancel != null) {
            btnCancel.setOnClickListener(v -> dialog.dismiss());
        }

        if (btnOk != null) {
            btnOk.setOnClickListener(v -> {
                dialog.dismiss();
                openHiddenChatFlow();
            });
        }

        dialog.show();
    }

    private void openHiddenChatFlow() {
        if (!isAdded() || getContext() == null) return;
        SessionManager sessionManager = new SessionManager(getContext());
        if (!sessionManager.isLoggedIn() || sessionManager.getUserId().isEmpty()) {
            Toast.makeText(getContext(), "Please sign in first to use Hidden Space", Toast.LENGTH_SHORT).show();
            startActivity(new Intent(getContext(), AuthActivity.class));
            return;
        }

        com.amstudio.upmart.chat.security.HiddenChatLockManager lockManager =
                new com.amstudio.upmart.chat.security.HiddenChatLockManager(getContext());
        // Always require PIN / biometric lock each time user enters Hidden Space from Profile
        lockManager.lockNow();
        if (lockManager.isLockRequired()) {
            Intent lockIntent = new Intent(getContext(), com.amstudio.upmart.chat.ui.HiddenChatLockActivity.class);
            lockIntent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(lockIntent);
        } else if (android.text.TextUtils.isEmpty(lockManager.getCachedUsername(sessionManager.getUserId()))) {
            startActivity(new Intent(getContext(), com.amstudio.upmart.chat.ui.HiddenChatUsernameActivity.class));
        } else {
            startActivity(new Intent(getContext(), com.amstudio.upmart.chat.ui.HiddenChatHomeActivity.class));
        }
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
                ClipData clip = ClipData.newPlainText("Email Address", contactEmail);
                if (clipboard != null) {
                    clipboard.setPrimaryClip(clip);
                    Toast.makeText(getContext(), "Email address copied to clipboard", Toast.LENGTH_SHORT).show();
                }
            });
        }

        if (btnEmail != null) {
            btnEmail.setOnClickListener(v -> {
                try {
                    Intent intent = new Intent(Intent.ACTION_SENDTO);
                    intent.setData(Uri.parse("mailto:"));
                    intent.putExtra(Intent.EXTRA_EMAIL, new String[]{contactEmail});
                    intent.putExtra(Intent.EXTRA_SUBJECT, "Support Request - UPmart App");
                    startActivity(Intent.createChooser(intent, "Send Email"));
                } catch (Exception e) {
                    e.printStackTrace();
                    if (isAdded() && getContext() != null) {
                        Toast.makeText(getContext(), "No email app found", Toast.LENGTH_SHORT).show();
                    }
                }
            });
        }

        btnClose.setOnClickListener(v -> dialog.dismiss());

        dialog.show();
    }

    private void fetchAppConfig() {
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
                    try {
                        if (response.isSuccessful() && response.body() != null && !response.body().isEmpty()) {
                            Map<String, Object> config = response.body().get(0);
                            if (config.get("facebook_url") != null) {
                                String fb = String.valueOf(config.get("facebook_url"));
                                if (!fb.isEmpty() && !"null".equalsIgnoreCase(fb)) facebookUrl = fb;
                            }
                            if (config.get("instagram_url") != null) {
                                String ig = String.valueOf(config.get("instagram_url"));
                                if (!ig.isEmpty() && !"null".equalsIgnoreCase(ig)) instagramUrl = ig;
                            }
                            if (config.get("contact_email") != null) {
                                String email = String.valueOf(config.get("contact_email"));
                                if (!email.isEmpty() && !"null".equalsIgnoreCase(email)) contactEmail = email;
                            }
                        }
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                }

                @Override
                public void onFailure(@NonNull Call<List<Map<String, Object>>> call, @NonNull Throwable t) {
                    // Keep default values
                }
            });
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void fetchUserProfile(@NonNull SessionManager sessionManager) {
        try {
            String userId = sessionManager.getUserId();
            if (userId == null || userId.isEmpty()) return;

            String token = sessionManager.getToken();
            String authHeader = "Bearer " + (token != null ? token : SupabaseClient.SUPABASE_ANON_KEY);
            Map<String, String> filters = new HashMap<>();
            filters.put("uid", "eq." + userId);
            filters.put("select", "*");

            SupabaseClient.getApiService().fetchDataWithFilters(
                    "Users",
                    SupabaseClient.SUPABASE_ANON_KEY,
                    authHeader,
                    filters
            ).enqueue(new Callback<List<Map<String, Object>>>() {
                @Override
                public void onResponse(@NonNull Call<List<Map<String, Object>>> call, @NonNull Response<List<Map<String, Object>>> response) {
                    if (!isAdded() || getView() == null) return;
                    try {
                        if (response.isSuccessful() && response.body() != null && !response.body().isEmpty()) {
                            Map<String, Object> userMap = response.body().get(0);

                            Object nameObj = userMap.get("name");
                            if (nameObj != null) {
                                String name = String.valueOf(nameObj).trim();
                                if (!name.isEmpty() && !"null".equalsIgnoreCase(name)) {
                                    sessionManager.setUserName(name);
                                    TextView tvName = getView().findViewById(R.id.tv_profile_name);
                                    if (tvName != null) tvName.setText(name);
                                }
                            }

                            Object profileObj = userMap.get("profile_url");
                            if (profileObj != null) {
                                String profileUrl = String.valueOf(profileObj).trim();
                                if (!profileUrl.isEmpty() && !"null".equalsIgnoreCase(profileUrl)) {
                                    sessionManager.setUserProfile(profileUrl);
                                    ImageView ivProfile = getView().findViewById(R.id.iv_profile_pic);
                                    if (ivProfile != null) {
                                        Glide.with(ProfileFragment.this)
                                                .load(profileUrl)
                                                .placeholder(R.drawable.ic_person_24)
                                                .error(R.drawable.ic_person_24)
                                                .circleCrop()
                                                .into(ivProfile);
                                    }
                                }
                            }

                            String resolvedPhone = null;
                            Object addressObj = userMap.get("address");
                            if (addressObj instanceof Map) {
                                @SuppressWarnings("unchecked")
                                Map<String, Object> address = (Map<String, Object>) addressObj;
                                if (address.get("number") != null) {
                                    resolvedPhone = String.valueOf(address.get("number"));
                                }
                                String summary = formatAddressSummary(address);
                                updateRowSubtitle(R.id.row_addresses, summary != null ? summary : "Add your delivery address");
                            } else {
                                updateRowSubtitle(R.id.row_addresses, "Add your delivery address");
                            }

                            if ((resolvedPhone == null || resolvedPhone.isEmpty() || "null".equalsIgnoreCase(resolvedPhone))
                                    && userMap.get("number") != null) {
                                resolvedPhone = String.valueOf(userMap.get("number"));
                            }

                            if (resolvedPhone != null && !resolvedPhone.isEmpty() && !"null".equalsIgnoreCase(resolvedPhone)) {
                                if (resolvedPhone.toLowerCase().startsWith("phone:")) {
                                    resolvedPhone = resolvedPhone.substring(6).trim();
                                }
                                // Handle numeric formatting e.g. 9.87654321E9 if returned as Double
                                if (resolvedPhone.endsWith(".0")) {
                                    resolvedPhone = resolvedPhone.substring(0, resolvedPhone.length() - 2);
                                }
                                sessionManager.setUserPhone(resolvedPhone);
                                TextView tvPhone = getView().findViewById(R.id.tv_profile_phone);
                                if (tvPhone != null) {
                                    tvPhone.setText("+91 " + resolvedPhone);
                                    tvPhone.setVisibility(View.VISIBLE);
                                }
                            }
                        }
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                }

                @Override
                public void onFailure(@NonNull Call<List<Map<String, Object>>> call, @NonNull Throwable t) {
                    // Silent fail; retain cached SessionManager values
                }
            });
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    @Nullable
    private String formatAddressSummary(@NonNull Map<String, Object> address) {
        List<String> parts = new ArrayList<>();
        String type = safeString(address.get("type"));
        String house = safeString(address.get("house_no"));
        String road = safeString(address.get("road_name"));
        String city = safeString(address.get("city"));
        String pincode = safeString(address.get("pincode"));

        if (!house.isEmpty()) parts.add(house);
        if (!road.isEmpty()) parts.add(road);
        if (!city.isEmpty()) parts.add(city);

        if (parts.isEmpty() && pincode.isEmpty()) return null;

        StringBuilder sb = new StringBuilder();
        if (!type.isEmpty()) {
            sb.append(type).append(" • ");
        }
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append(parts.get(i));
        }
        if (!pincode.isEmpty()) {
            if (sb.length() > 0) sb.append(" - ");
            sb.append(pincode);
        }
        return sb.toString();
    }

    private String safeString(Object value) {
        if (value == null) return "";
        String str = String.valueOf(value).trim();
        return "null".equalsIgnoreCase(str) ? "" : str;
    }

    private void fetchWishlistStats(@NonNull SessionManager sessionManager) {
        String userId = sessionManager.getUserId();
        if (userId == null || userId.isEmpty()) return;

        String token = sessionManager.getToken();
        String authHeader = "Bearer " + (token != null ? token : SupabaseClient.SUPABASE_ANON_KEY);

        SupabaseClient.getApiService().fetchWishlist(
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                "eq." + userId,
                "product_id"
        ).enqueue(new Callback<List<WishlistModel>>() {
            @Override
            public void onResponse(@NonNull Call<List<WishlistModel>> call, @NonNull Response<List<WishlistModel>> response) {
                if (!isAdded() || getView() == null) return;
                if (response.isSuccessful() && response.body() != null) {
                    Set<String> wishlistIds = new HashSet<>();
                    for (WishlistModel item : response.body()) {
                        if (item.getProductId() != null) {
                            wishlistIds.add(String.valueOf(item.getProductId()));
                        }
                    }
                    DataCache.getInstance().setWishlistProductIds(wishlistIds);
                    updateAccountStats();
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<WishlistModel>> call, @NonNull Throwable t) {
                // Silent fail
            }
        });
    }

    private void fetchCartStats(@NonNull SessionManager sessionManager) {
        String userId = sessionManager.getUserId();
        if (userId == null || userId.isEmpty()) return;

        String token = sessionManager.getToken();
        String authHeader = "Bearer " + (token != null ? token : SupabaseClient.SUPABASE_ANON_KEY);

        SupabaseClient.getApiService().fetchCart(
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                "eq." + userId,
                "*"
        ).enqueue(new Callback<List<Map<String, Object>>>() {
            @Override
            public void onResponse(@NonNull Call<List<Map<String, Object>>> call, @NonNull Response<List<Map<String, Object>>> response) {
                if (!isAdded() || getView() == null) return;
                if (response.isSuccessful() && response.body() != null) {
                    Set<String> cartIds = new HashSet<>();
                    for (Map<String, Object> item : response.body()) {
                        Object pid = item.get("PRODUCT_ID") != null ? item.get("PRODUCT_ID") : item.get("product_id");
                        if (pid != null) {
                            cartIds.add(String.valueOf(pid));
                        }
                    }
                    DataCache.getInstance().setCartProductIds(cartIds);
                    updateProfileCartBadge(cartIds.size());
                    updateAccountStats();
                    if (getActivity() instanceof HomeActivity) {
                        ((HomeActivity) getActivity()).refreshBottomCartBadge();
                    }
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<Map<String, Object>>> call, @NonNull Throwable t) {
                // Silent fail
            }
        });
    }

    private void fetchOrderStats(@NonNull SessionManager sessionManager) {
        String userId = sessionManager.getUserId();
        if (userId == null || userId.isEmpty()) return;

        String token = sessionManager.getToken();
        String authHeader = "Bearer " + (token != null ? token : SupabaseClient.SUPABASE_ANON_KEY);

        Map<String, String> orderFilters = new HashMap<>();
        orderFilters.put("select", "id,order_items");
        orderFilters.put("user_id", "eq." + userId);

        SupabaseClient.getApiService().fetchDataWithFilters(
                "orders",
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                orderFilters
        ).enqueue(new Callback<List<Map<String, Object>>>() {
            @Override
            public void onResponse(@NonNull Call<List<Map<String, Object>>> call, @NonNull Response<List<Map<String, Object>>> response) {
                if (!isAdded()) return;
                int baseOrdersCount = 0;
                if (response.isSuccessful() && response.body() != null) {
                    for (Map<String, Object> orderMap : response.body()) {
                        Object itemsObj = orderMap.get("order_items");
                        if (itemsObj instanceof List) {
                            if (!((List<?>) itemsObj).isEmpty()) {
                                baseOrdersCount++;
                            }
                        } else {
                            baseOrdersCount++;
                        }
                    }
                }
                fetchReplaceOrderCount(authHeader, userId, baseOrdersCount);
            }

            @Override
            public void onFailure(@NonNull Call<List<Map<String, Object>>> call, @NonNull Throwable t) {
                // Silent fail
            }
        });
    }

    private void fetchReplaceOrderCount(String authHeader, String userId, int runningCount) {
        Map<String, String> filters = new HashMap<>();
        filters.put("select", "id");
        filters.put("user_id", "eq." + userId);

        SupabaseClient.getApiService().fetchDataWithFilters(
                "replace",
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                filters
        ).enqueue(new Callback<List<Map<String, Object>>>() {
            @Override
            public void onResponse(@NonNull Call<List<Map<String, Object>>> call, @NonNull Response<List<Map<String, Object>>> response) {
                if (!isAdded()) return;
                int replaceCount = (response.isSuccessful() && response.body() != null) ? response.body().size() : 0;
                fetchCancelOrderCount(authHeader, userId, runningCount + replaceCount);
            }

            @Override
            public void onFailure(@NonNull Call<List<Map<String, Object>>> call, @NonNull Throwable t) {
                if (!isAdded()) return;
                fetchCancelOrderCount(authHeader, userId, runningCount);
            }
        });
    }

    private void fetchCancelOrderCount(String authHeader, String userId, int runningCount) {
        Map<String, String> filters = new HashMap<>();
        filters.put("select", "id");
        filters.put("user_id", "eq." + userId);

        SupabaseClient.getApiService().fetchDataWithFilters(
                "cancel",
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                filters
        ).enqueue(new Callback<List<Map<String, Object>>>() {
            @Override
            public void onResponse(@NonNull Call<List<Map<String, Object>>> call, @NonNull Response<List<Map<String, Object>>> response) {
                if (!isAdded() || getView() == null) return;
                int cancelCount = (response.isSuccessful() && response.body() != null) ? response.body().size() : 0;
                cachedLiveOrderCount = runningCount + cancelCount;
                applyLiveOrderCount(cachedLiveOrderCount);
            }

            @Override
            public void onFailure(@NonNull Call<List<Map<String, Object>>> call, @NonNull Throwable t) {
                if (!isAdded() || getView() == null) return;
                cachedLiveOrderCount = runningCount;
                applyLiveOrderCount(cachedLiveOrderCount);
            }
        });
    }

    private void applyLiveOrderCount(int count) {
        if (getView() == null) return;
        TextView tvOrders = getView().findViewById(R.id.tv_stat_orders_count);
        if (tvOrders != null) tvOrders.setText(String.valueOf(count));
        updateRowSubtitle(R.id.row_orders_nav, count > 0
                ? count + (count == 1 ? " order placed" : " orders placed") + " • Track & manage"
                : "Track, cancel & view past orders");
    }

    private void setupRow(View view, String title, String subtitle, int iconRes, int bgTintRes, int iconTintRes) {
        if (view == null || getContext() == null) return;
        TextView tvTitle = view.findViewById(R.id.tv_row_title);
        TextView tvSubtitle = view.findViewById(R.id.tv_row_subtitle);
        ImageView ivIcon = view.findViewById(R.id.iv_row_icon);

        tvTitle.setText(title);
        if (subtitle != null) {
            tvSubtitle.setText(subtitle);
            tvSubtitle.setVisibility(View.VISIBLE);
        } else {
            tvSubtitle.setVisibility(View.GONE);
        }

        ivIcon.setImageResource(iconRes);
        ivIcon.setBackgroundTintList(ContextCompat.getColorStateList(getContext(), bgTintRes));
        ivIcon.setImageTintList(ContextCompat.getColorStateList(getContext(), iconTintRes));
    }
}
