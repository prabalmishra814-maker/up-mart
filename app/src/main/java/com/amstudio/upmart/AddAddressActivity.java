package com.amstudio.upmart;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.app.ActivityCompat;

import com.amstudio.upmart.api.SessionManager;
import com.amstudio.upmart.api.SupabaseClient;
import com.amstudio.upmart.utils.LocationAddressHelper;
import com.amstudio.upmart.utils.StatusBarUtils;
import com.google.android.material.textfield.TextInputEditText;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class AddAddressActivity extends AppCompatActivity {

    private static final int LOCATION_PERMISSION_REQUEST_CODE = 301;
    private static final double DEFAULT_DELIVERY_RADIUS_KM = 17.0;

    private TextInputEditText etFullName, etPhone, etPincode, etCity, etHouseNo, etRoadName;
    private AutoCompleteTextView spinnerState;
    private RadioGroup rgAddressType;
    private Button btnSaveAddress;
    private View cardUseCurrentLocation;
    private TextView tvCurrentLocationTitle, tvCurrentLocationSub, tvDeliveryZoneStatus;
    private ProgressBar progressCurrentLocation;
    private boolean pendingLocationIsAuto = true;
    private boolean autoLocationAttempted = false;
    private Double detectedLat = null;
    private Double detectedLng = null;
    private String detectedCityKey = "";
    private String detectedPinKey = "";

    private interface DeliveryCheckCallback {
        void onResult(boolean available, String message, Double resolvedLat, Double resolvedLng);
    }

    private static class ServiceableZone {
        String cityName = "";
        String areaLabel = "";
        String pincode = "";
        Double latitude = null;
        Double longitude = null;
        double radiusKm = DEFAULT_DELIVERY_RADIUS_KM;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_add_address);
        StatusBarUtils.applyRedStatusBar(this, R.id.add_address_root, R.id.status_bar_bg);

        initViews();
        setupToolbar();
        setupStates();
        prefillFromSession();
        fetchExistingAddress();

        if (cardUseCurrentLocation != null) {
            cardUseCurrentLocation.setOnClickListener(v -> startCurrentLocationFlow(false));
        }
        btnSaveAddress.setOnClickListener(v -> validateAndSaveAddress());
    }

    private void initViews() {
        etFullName = findViewById(R.id.et_full_name);
        etPhone = findViewById(R.id.et_phone);
        etPincode = findViewById(R.id.et_pincode);
        spinnerState = findViewById(R.id.spinner_state);
        etCity = findViewById(R.id.et_city);
        etHouseNo = findViewById(R.id.et_house_no);
        etRoadName = findViewById(R.id.et_road_name);
        rgAddressType = findViewById(R.id.rg_address_type);
        btnSaveAddress = findViewById(R.id.btn_save_address);
        cardUseCurrentLocation = findViewById(R.id.card_use_current_location);
        tvCurrentLocationTitle = findViewById(R.id.tv_current_location_title);
        tvCurrentLocationSub = findViewById(R.id.tv_current_location_sub);
        tvDeliveryZoneStatus = findViewById(R.id.tv_delivery_zone_status);
        progressCurrentLocation = findViewById(R.id.progress_current_location);
    }

    private void prefillFromSession() {
        SessionManager sessionManager = new SessionManager(this);
        String name = sessionManager.getUserName();
        if (name != null && !name.trim().isEmpty() && !"User".equalsIgnoreCase(name.trim())) {
            etFullName.setText(name.trim());
        }
        String phone = sessionManager.getUserPhone();
        if (phone != null && !phone.trim().isEmpty() && !"null".equalsIgnoreCase(phone.trim())) {
            etPhone.setText(cleanPhone(phone));
        }
    }

    private void setupStates() {
        String[] states = getResources().getStringArray(R.array.india_states);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                this,
                android.R.layout.simple_dropdown_item_1line,
                states
        );
        spinnerState.setAdapter(adapter);
    }

    private void setupToolbar() {
        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setDisplayShowTitleEnabled(false);
        }
        toolbar.setNavigationOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
    }

    private void validateAndSaveAddress() {
        String fullName = etFullName.getText() != null ? etFullName.getText().toString().trim() : "";
        String phoneInput = etPhone.getText() != null ? etPhone.getText().toString().trim() : "";
        String city = etCity.getText() != null ? etCity.getText().toString().trim() : "";
        String phoneDigits = phoneInput.replaceAll("[^0-9]", "");
        String pincode = etPincode.getText() != null ? etPincode.getText().toString().trim() : "";
        String state = spinnerState.getText() != null ? spinnerState.getText().toString().trim() : "";
        String houseNo = etHouseNo.getText() != null ? etHouseNo.getText().toString().trim() : "";
        String roadName = etRoadName.getText() != null ? etRoadName.getText().toString().trim() : "";

        if (TextUtils.isEmpty(fullName)) {
            etFullName.setError("Required");
            etFullName.requestFocus();
            return;
        }
        if (TextUtils.isEmpty(phoneDigits)) {
            etPhone.setError("Required");
            etPhone.requestFocus();
            return;
        }
        if (TextUtils.isEmpty(pincode)) {
            etPincode.setError("Required");
            etPincode.requestFocus();
            return;
        }
        if (TextUtils.isEmpty(state)) {
            spinnerState.setError("Required");
            spinnerState.requestFocus();
            return;
        }
        if (TextUtils.isEmpty(city)) {
            etCity.setError("Required");
            etCity.requestFocus();
            return;
        }
        if (TextUtils.isEmpty(houseNo)) {
            etHouseNo.setError("Required");
            etHouseNo.requestFocus();
            return;
        }
        if (TextUtils.isEmpty(roadName)) {
            etRoadName.setError("Required");
            etRoadName.requestFocus();
            return;
        }

        int selectedTypeId = rgAddressType != null ? rgAddressType.getCheckedRadioButtonId() : -1;
        RadioButton selectedType = selectedTypeId != -1 ? findViewById(selectedTypeId) : null;
        String addressType = (selectedType != null && selectedType.getText() != null)
                ? selectedType.getText().toString()
                : "Home";

        checkDeliveryAvailability(city, pincode, state, roadName, true, (isAvailable, message, resolvedLat, resolvedLng) -> {
            updateZoneStatusBanner(false, isAvailable, message);
            if (isAvailable) {
                saveAddressToSupabase(fullName, phoneDigits, pincode, state, city, houseNo, roadName, addressType, resolvedLat, resolvedLng);
            } else {
                Toast.makeText(this, message, Toast.LENGTH_LONG).show();
                etCity.setError("Outside delivery area");
            }
        });
    }

    private void previewDeliveryZoneStatus(String city, String pincode, String state, String roadName) {
        if (TextUtils.isEmpty(city) && TextUtils.isEmpty(pincode)) return;
        checkDeliveryAvailability(city, pincode, state, roadName, false, (isAvailable, message, resolvedLat, resolvedLng) -> {
            if (isFinishing() || isDestroyed()) return;
            updateZoneStatusBanner(false, isAvailable, message);
            if (resolvedLat != null && resolvedLng != null && detectedLat == null) {
                detectedLat = resolvedLat;
                detectedLng = resolvedLng;
                detectedCityKey = normalizeKey(city);
                detectedPinKey = normalizeKey(pincode);
            }
        });
    }

    private void updateZoneStatusBanner(boolean isChecking, boolean isAvailable, String message) {
        if (tvDeliveryZoneStatus == null) return;
        if (TextUtils.isEmpty(message)) {
            tvDeliveryZoneStatus.setVisibility(View.GONE);
            return;
        }
        tvDeliveryZoneStatus.setVisibility(View.VISIBLE);
        tvDeliveryZoneStatus.setText(message);

        int bgColor;
        int strokeColor;
        int textColor;
        if (isChecking) {
            bgColor = Color.parseColor("#FFFBEB");
            strokeColor = Color.parseColor("#FDE68A");
            textColor = Color.parseColor("#B45309");
        } else if (isAvailable) {
            bgColor = Color.parseColor("#ECFDF5");
            strokeColor = Color.parseColor("#A7F3D0");
            textColor = Color.parseColor("#047857");
        } else {
            bgColor = Color.parseColor("#FEF2F2");
            strokeColor = Color.parseColor("#FECACA");
            textColor = Color.parseColor("#B91C1C");
        }

        float density = getResources().getDisplayMetrics().density;
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgColor);
        bg.setCornerRadius(10f * density);
        bg.setStroke(Math.max(1, Math.round(1f * density)), strokeColor);
        tvDeliveryZoneStatus.setBackground(bg);
        tvDeliveryZoneStatus.setTextColor(textColor);
    }

    private void checkDeliveryAvailability(String city, String pincode, String state, String roadName,
                                           boolean forSave, DeliveryCheckCallback callback) {
        String authHeader = "Bearer " + SupabaseClient.SUPABASE_ANON_KEY;
        Map<String, String> filters = new HashMap<>();
        filters.put("is_active", "eq.true");
        filters.put("select", "*");

        if (forSave) {
            btnSaveAddress.setEnabled(false);
            btnSaveAddress.setText("Checking 17 km delivery area...");
        } else {
            updateZoneStatusBanner(true, true, "Checking 17 km delivery availability...");
        }

        SupabaseClient.getApiService().fetchDataWithFilters(
                "serviceable_locations",
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                filters
        ).enqueue(new Callback<List<Map<String, Object>>>() {
            @Override
            public void onResponse(@NonNull Call<List<Map<String, Object>>> call, @NonNull Response<List<Map<String, Object>>> response) {
                if (response.isSuccessful() && response.body() != null) {
                    if (response.body().isEmpty()) {
                        restoreSaveButton(forSave);
                        callback.onResult(true, "Delivery available in your area",
                                getMatchingDetectedLat(city, pincode), getMatchingDetectedLng(city, pincode));
                        return;
                    }
                    List<ServiceableZone> zones = parseZones(response.body(), false);
                    evaluateZones(zones, city, pincode, state, roadName, forSave, callback);
                } else {
                    checkDeliveryAvailabilityFallback(city, pincode, state, roadName, authHeader, forSave, callback);
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<Map<String, Object>>> call, @NonNull Throwable t) {
                restoreSaveButton(forSave);
                callback.onResult(true, "", getMatchingDetectedLat(city, pincode), getMatchingDetectedLng(city, pincode));
            }
        });
    }

    private void checkDeliveryAvailabilityFallback(String city, String pincode, String state, String roadName,
                                                   String authHeader, boolean forSave, DeliveryCheckCallback callback) {
        Map<String, String> filters = new HashMap<>();
        filters.put("user_id", "eq.__DELIVERY_LOCATION__");
        filters.put("select", "title,order_id,message,is_read");

        SupabaseClient.getApiService().fetchDataWithFilters(
                "notifications",
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                filters
        ).enqueue(new Callback<List<Map<String, Object>>>() {
            @Override
            public void onResponse(@NonNull Call<List<Map<String, Object>>> call, @NonNull Response<List<Map<String, Object>>> response) {
                if (!response.isSuccessful() || response.body() == null || response.body().isEmpty()) {
                    restoreSaveButton(forSave);
                    callback.onResult(true, "Delivery available in your area",
                            getMatchingDetectedLat(city, pincode), getMatchingDetectedLng(city, pincode));
                    return;
                }
                List<ServiceableZone> zones = parseZones(response.body(), true);
                evaluateZones(zones, city, pincode, state, roadName, forSave, callback);
            }

            @Override
            public void onFailure(@NonNull Call<List<Map<String, Object>>> call, @NonNull Throwable t) {
                restoreSaveButton(forSave);
                callback.onResult(true, "", getMatchingDetectedLat(city, pincode), getMatchingDetectedLng(city, pincode));
            }
        });
    }

    private void restoreSaveButton(boolean forSave) {
        if (forSave && btnSaveAddress != null) {
            btnSaveAddress.setEnabled(true);
            btnSaveAddress.setText("Save Address");
        }
    }

    private List<ServiceableZone> parseZones(List<Map<String, Object>> rows, boolean isNotificationFallback) {
        List<ServiceableZone> zones = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            ServiceableZone zone = new ServiceableZone();
            if (isNotificationFallback) {
                boolean active = true;
                Object isReadObj = row.get("is_read");
                if (isReadObj instanceof Boolean) {
                    active = (Boolean) isReadObj;
                }
                String msg = safeString(row.get("message"));
                JSONObject msgJson = null;
                if (msg.startsWith("{")) {
                    try {
                        msgJson = new JSONObject(msg);
                        active = msgJson.optBoolean("is_active", active);
                    } catch (Exception ignored) {}
                } else if (msg.contains("\"is_active\":false")) {
                    active = false;
                }
                if (!active) continue;

                zone.cityName = safeString(row.get("title"));
                zone.pincode = safeString(row.get("order_id"));
                if (msgJson != null) {
                    zone.areaLabel = safeString(msgJson.optString("area_label"));
                    zone.latitude = parseNullableCoord(msgJson.opt("latitude"));
                    zone.longitude = parseNullableCoord(msgJson.opt("longitude"));
                    zone.radiusKm = parsePositiveDouble(msgJson.opt("radius_km"), DEFAULT_DELIVERY_RADIUS_KM);
                }
            } else {
                zone.cityName = safeString(row.get("city_name"));
                zone.areaLabel = safeString(row.get("area_label"));
                zone.pincode = safeString(row.get("pincode"));
                zone.latitude = parseNullableCoord(row.get("latitude"));
                zone.longitude = parseNullableCoord(row.get("longitude"));
                zone.radiusKm = parsePositiveDouble(row.get("radius_km"), DEFAULT_DELIVERY_RADIUS_KM);
            }
            if (zone.latitude == null || zone.longitude == null
                    || (zone.latitude == 0.0 && zone.longitude == 0.0)) {
                zone.latitude = null;
                zone.longitude = null;
            }
            zones.add(zone);
        }
        return zones;
    }

    private void evaluateZones(List<ServiceableZone> zones, String city, String pincode, String state,
                               String roadName, boolean forSave, DeliveryCheckCallback callback) {
        if (zones.isEmpty()) {
            restoreSaveButton(forSave);
            callback.onResult(true, "Delivery available in your area",
                    getMatchingDetectedLat(city, pincode), getMatchingDetectedLng(city, pincode));
            return;
        }

        boolean hasAnyCoords = false;
        for (ServiceableZone z : zones) {
            if (z.latitude != null && z.longitude != null) {
                hasAnyCoords = true;
                break;
            }
        }

        Double userLat = getMatchingDetectedLat(city, pincode);
        Double userLng = getMatchingDetectedLng(city, pincode);

        if (hasAnyCoords && (userLat == null || userLng == null)) {
            String fullQuery = joinNonEmpty(roadName, city, pincode, state, "India");
            LocationAddressHelper.geocodeAddress(this, fullQuery, new LocationAddressHelper.CoordsCallback() {
                @Override
                public void onResult(double lat, double lng) {
                    if (isFinishing() || isDestroyed()) return;
                    finishZoneEvaluation(zones, city, pincode, lat, lng, forSave, callback);
                }

                @Override
                public void onNotFound() {
                    if (isFinishing() || isDestroyed()) return;
                    String cityQuery = joinNonEmpty(city, state, "India");
                    if (!cityQuery.equals(fullQuery) && !cityQuery.isEmpty()) {
                        LocationAddressHelper.geocodeAddress(AddAddressActivity.this, cityQuery, new LocationAddressHelper.CoordsCallback() {
                            @Override
                            public void onResult(double lat, double lng) {
                                if (isFinishing() || isDestroyed()) return;
                                finishZoneEvaluation(zones, city, pincode, lat, lng, forSave, callback);
                            }

                            @Override
                            public void onNotFound() {
                                if (isFinishing() || isDestroyed()) return;
                                finishZoneEvaluation(zones, city, pincode, null, null, forSave, callback);
                            }
                        });
                    } else {
                        finishZoneEvaluation(zones, city, pincode, null, null, forSave, callback);
                    }
                }
            });
            return;
        }

        finishZoneEvaluation(zones, city, pincode, userLat, userLng, forSave, callback);
    }

    private void finishZoneEvaluation(List<ServiceableZone> zones, String city, String pincode,
                                      Double userLat, Double userLng, boolean forSave, DeliveryCheckCallback callback) {
        restoreSaveButton(forSave);
        String normalizedCity = normalizeKey(city);
        String normalizedPincode = pincode != null ? pincode.trim() : "";

        ServiceableZone nearestZone = null;
        double minDistance = Double.MAX_VALUE;
        ServiceableZone bestMatchedZone = null;
        double bestMatchedDist = Double.MAX_VALUE;
        ServiceableZone textMatchedZone = null;

        for (ServiceableZone z : zones) {
            if (z.latitude != null && z.longitude != null && userLat != null && userLng != null) {
                double dist = LocationAddressHelper.distanceKm(userLat, userLng, z.latitude, z.longitude);
                double maxR = z.radiusKm > 0 ? z.radiusKm : DEFAULT_DELIVERY_RADIUS_KM;
                if (dist < minDistance) {
                    minDistance = dist;
                    nearestZone = z;
                }
                if (dist <= maxR && dist < bestMatchedDist) {
                    bestMatchedDist = dist;
                    bestMatchedZone = z;
                }
            } else {
                String allowedCity = normalizeKey(z.cityName);
                String allowedPincode = z.pincode != null ? z.pincode.trim() : "";
                if (!allowedPincode.isEmpty()) {
                    if (allowedPincode.equals(normalizedPincode)) {
                        textMatchedZone = z;
                    }
                } else if (!allowedCity.isEmpty() && !normalizedCity.isEmpty() && (allowedCity.equals(normalizedCity)
                        || normalizedCity.contains(allowedCity)
                        || allowedCity.contains(normalizedCity))) {
                    textMatchedZone = z;
                }
            }
        }

        if (bestMatchedZone != null) {
            String hubName = !bestMatchedZone.cityName.isEmpty()
                    ? bestMatchedZone.cityName
                    : (!bestMatchedZone.areaLabel.isEmpty() ? bestMatchedZone.areaLabel : "delivery hub");
            int maxKm = (int) Math.round(bestMatchedZone.radiusKm > 0 ? bestMatchedZone.radiusKm : DEFAULT_DELIVERY_RADIUS_KM);
            String msg = String.format(Locale.US,
                    "Delivery available! (%.1f km from %s • within %d km)",
                    bestMatchedDist, hubName, maxKm);
            callback.onResult(true, msg, userLat, userLng);
        } else if (textMatchedZone != null) {
            String hubName = !textMatchedZone.cityName.isEmpty() ? textMatchedZone.cityName : city;
            int maxKm = (int) Math.round(textMatchedZone.radiusKm > 0 ? textMatchedZone.radiusKm : DEFAULT_DELIVERY_RADIUS_KM);
            callback.onResult(true, "Delivery available in " + hubName + " (within " + maxKm + " km zone)", userLat, userLng);
        } else if (nearestZone != null) {
            String hubName = !nearestZone.cityName.isEmpty()
                    ? nearestZone.cityName
                    : (!nearestZone.areaLabel.isEmpty() ? nearestZone.areaLabel : "delivery hub");
            int maxKm = (int) Math.round(nearestZone.radiusKm > 0 ? nearestZone.radiusKm : DEFAULT_DELIVERY_RADIUS_KM);
            String msg = String.format(Locale.US,
                    "Delivery unavailable: %.1f km away from %s (allowed within %d km)",
                    minDistance, hubName, maxKm);
            callback.onResult(false, msg, userLat, userLng);
        } else {
            callback.onResult(false, "Sorry! Delivery is currently unavailable in " + city + " (" + pincode + ")", userLat, userLng);
        }
    }

    private Double getMatchingDetectedLat(String city, String pincode) {
        if (detectedLat == null || detectedLng == null || (detectedLat == 0.0 && detectedLng == 0.0)) return null;
        String c = normalizeKey(city);
        String p = normalizeKey(pincode);
        if ((detectedCityKey.isEmpty() && detectedPinKey.isEmpty())
                || (!c.isEmpty() && c.equals(detectedCityKey))
                || (!p.isEmpty() && p.equals(detectedPinKey))) {
            return detectedLat;
        }
        return null;
    }

    private Double getMatchingDetectedLng(String city, String pincode) {
        return getMatchingDetectedLat(city, pincode) != null ? detectedLng : null;
    }

    private String normalizeKey(String s) {
        return s == null ? "" : s.trim().toLowerCase(Locale.US);
    }

    private String joinNonEmpty(String... parts) {
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p != null && !p.trim().isEmpty()) {
                if (sb.length() > 0) sb.append(", ");
                sb.append(p.trim());
            }
        }
        return sb.toString();
    }

    private Double parseNullableCoord(Object val) {
        if (val == null || val == JSONObject.NULL) return null;
        try {
            if (val instanceof Number) return ((Number) val).doubleValue();
            String s = String.valueOf(val).trim();
            if (s.isEmpty() || "null".equalsIgnoreCase(s)) return null;
            return Double.parseDouble(s);
        } catch (Exception e) {
            return null;
        }
    }

    private double parsePositiveDouble(Object val, double fallback) {
        Double parsed = parseNullableCoord(val);
        return (parsed != null && parsed > 0) ? parsed : fallback;
    }

    private void saveAddressToSupabase(String fullName, String phone, String pincode, String state, String city,
                                       String houseNo, String roadName, String addressType, Double lat, Double lng) {
        SessionManager sessionManager = new SessionManager(this);
        String userId = sessionManager.getUserId();

        if (TextUtils.isEmpty(userId)) {
            Toast.makeText(this, "Session expired. Please login again.", Toast.LENGTH_SHORT).show();
            return;
        }

        Map<String, Object> addressJson = new HashMap<>();
        addressJson.put("name", fullName);
        addressJson.put("number", phone);
        addressJson.put("house_no", houseNo);
        addressJson.put("road_name", roadName);
        addressJson.put("city", city);
        addressJson.put("state", state);
        addressJson.put("pincode", pincode);
        addressJson.put("type", addressType);
        if (lat != null && lng != null && !(lat == 0.0 && lng == 0.0)) {
            addressJson.put("latitude", lat);
            addressJson.put("longitude", lng);
        }

        Map<String, Object> updateData = new HashMap<>();
        updateData.put("uid", userId);
        updateData.put("address", addressJson);
        updateData.put("name", fullName);
        updateData.put("number", phone);

        btnSaveAddress.setEnabled(false);
        btnSaveAddress.setText("Saving...");

        String userToken = sessionManager.getToken();
        String authHeader = "Bearer " + (userToken != null && !userToken.isEmpty()
                ? userToken : SupabaseClient.SUPABASE_ANON_KEY);

        SupabaseClient.getApiService().addData(
                "Users",
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                "resolution=merge-duplicates,return=representation",
                updateData
        ).enqueue(new Callback<List<Map<String, Object>>>() {
            @Override
            public void onResponse(@NonNull Call<List<Map<String, Object>>> call, @NonNull Response<List<Map<String, Object>>> response) {
                if (response.isSuccessful()) {
                    onAddressSavedSuccess(sessionManager, fullName, phone);
                } else {
                    Log.w("AddAddressActivity", "Upsert Users failed (" + response.code() + "), trying PATCH fallback");
                    patchUserAddressFallback(userId, updateData, authHeader, sessionManager, fullName, phone);
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<Map<String, Object>>> call, @NonNull Throwable t) {
                patchUserAddressFallback(userId, updateData, authHeader, sessionManager, fullName, phone);
            }
        });
    }

    private void patchUserAddressFallback(String userId, Map<String, Object> updateData, String authHeader,
                                          SessionManager sessionManager, String fullName, String phone) {
        Map<String, String> filters = new HashMap<>();
        filters.put("uid", "eq." + userId);

        Map<String, Object> patchBody = new HashMap<>(updateData);
        patchBody.remove("uid");

        SupabaseClient.getApiService().updateDataByColumn(
                "Users",
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                filters,
                patchBody
        ).enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(@NonNull Call<ResponseBody> call, @NonNull Response<ResponseBody> response) {
                if (response.isSuccessful()) {
                    onAddressSavedSuccess(sessionManager, fullName, phone);
                } else if (response.code() == 404) {
                    retryWithLowercaseUsers(updateData, authHeader, sessionManager, fullName, phone);
                } else {
                    btnSaveAddress.setEnabled(true);
                    btnSaveAddress.setText("Save Address");
                    Toast.makeText(AddAddressActivity.this, "Unable to save address. Please try again.", Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onFailure(@NonNull Call<ResponseBody> call, @NonNull Throwable t) {
                btnSaveAddress.setEnabled(true);
                btnSaveAddress.setText("Save Address");
                Toast.makeText(AddAddressActivity.this, "Network error while saving address.", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void retryWithLowercaseUsers(Map<String, Object> updateData, String authHeader,
                                         SessionManager sessionManager, String fullName, String phone) {
        SupabaseClient.getApiService().addData(
                "users",
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                "resolution=merge-duplicates,return=representation",
                updateData
        ).enqueue(new Callback<List<Map<String, Object>>>() {
            @Override
            public void onResponse(@NonNull Call<List<Map<String, Object>>> call, @NonNull Response<List<Map<String, Object>>> response) {
                btnSaveAddress.setEnabled(true);
                btnSaveAddress.setText("Save Address");
                if (response.isSuccessful()) {
                    onAddressSavedSuccess(sessionManager, fullName, phone);
                } else {
                    Toast.makeText(AddAddressActivity.this, "Unable to save address. Please try again.", Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<Map<String, Object>>> call, @NonNull Throwable t) {
                btnSaveAddress.setEnabled(true);
                btnSaveAddress.setText("Save Address");
                Toast.makeText(AddAddressActivity.this, "Network error while saving address.", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void onAddressSavedSuccess(SessionManager sessionManager, String fullName, String phone) {
        btnSaveAddress.setEnabled(true);
        btnSaveAddress.setText("Save Address");
        sessionManager.setUserName(fullName);
        sessionManager.setUserPhone(phone);
        Toast.makeText(AddAddressActivity.this, "Address saved successfully!", Toast.LENGTH_SHORT).show();
        finish();
    }

    private void fetchExistingAddress() {
        SessionManager sessionManager = new SessionManager(this);
        String userId = sessionManager.getUserId();
        if (TextUtils.isEmpty(userId)) {
            maybeAutoDetectLocation();
            return;
        }

        String token = sessionManager.getToken();
        String authHeader = "Bearer " + (token != null && !token.isEmpty()
                ? token : SupabaseClient.SUPABASE_ANON_KEY);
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
            public void onResponse(@NonNull Call<List<Map<String, Object>>> call, @NonNull Response<List<Map<String, Object>>> response) {
                boolean hasSavedCityOrPin = false;
                if (response.isSuccessful() && response.body() != null && !response.body().isEmpty()) {
                    Object addressObj = response.body().get(0).get("address");
                    if (addressObj instanceof Map) {
                        @SuppressWarnings("unchecked")
                        Map<String, Object> address = (Map<String, Object>) addressObj;
                        populateFields(address);
                        hasSavedCityOrPin = !safeString(address.get("city")).isEmpty()
                                || !safeString(address.get("pincode")).isEmpty();
                    }
                }
                if (!hasSavedCityOrPin) {
                    maybeAutoDetectLocation();
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<Map<String, Object>>> call, @NonNull Throwable t) {
                maybeAutoDetectLocation();
            }
        });
    }

    private void maybeAutoDetectLocation() {
        if (autoLocationAttempted) return;
        autoLocationAttempted = true;
        String currentPin = etPincode.getText() != null ? etPincode.getText().toString().trim() : "";
        String currentCity = etCity.getText() != null ? etCity.getText().toString().trim() : "";
        if (currentPin.isEmpty() && currentCity.isEmpty()) {
            startCurrentLocationFlow(true);
        }
    }

    private void startCurrentLocationFlow(boolean isAuto) {
        if (!LocationAddressHelper.hasLocationPermission(this)) {
            pendingLocationIsAuto = isAuto;
            ActivityCompat.requestPermissions(this, new String[]{
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
            }, LOCATION_PERMISSION_REQUEST_CODE);
            return;
        }

        if (!LocationAddressHelper.isLocationEnabled(this)) {
            if (!isAuto) {
                Toast.makeText(this, "Please turn ON GPS / Location services first.", Toast.LENGTH_LONG).show();
                try {
                    startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
                } catch (Exception ignored) {}
            }
            return;
        }

        setLocationDetectingState(true);
        LocationAddressHelper.fetchCurrentAddress(this, !isAuto, new LocationAddressHelper.Callback() {
            @Override
            public void onSuccess(LocationAddressHelper.DetectedAddress detected) {
                if (isFinishing() || isDestroyed()) return;
                setLocationDetectingState(false);
                applyDetectedAddress(detected, isAuto);
            }

            @Override
            public void onError(String reason) {
                if (isFinishing() || isDestroyed()) return;
                setLocationDetectingState(false);
                if (!isAuto) {
                    Toast.makeText(AddAddressActivity.this, reason, Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    private void applyDetectedAddress(LocationAddressHelper.DetectedAddress detected, boolean isAuto) {
        boolean filledAny = false;

        if (!detected.pincode.isEmpty() && (!isAuto || isFieldEmpty(etPincode))) {
            etPincode.setText(detected.pincode);
            etPincode.setError(null);
            filledAny = true;
        }
        if (!detected.state.isEmpty() && (!isAuto || isFieldEmpty(spinnerState))) {
            spinnerState.setText(detected.state, false);
            spinnerState.setError(null);
            filledAny = true;
        }
        if (!detected.city.isEmpty() && (!isAuto || isFieldEmpty(etCity))) {
            etCity.setText(detected.city);
            etCity.setError(null);
            filledAny = true;
        }
        if (!detected.roadArea.isEmpty() && (!isAuto || isFieldEmpty(etRoadName))) {
            etRoadName.setText(detected.roadArea);
            etRoadName.setError(null);
            filledAny = true;
        }
        if (!detected.houseBuilding.isEmpty() && isFieldEmpty(etHouseNo)) {
            etHouseNo.setText(detected.houseBuilding);
            etHouseNo.setError(null);
            filledAny = true;
        }

        if (!(detected.latitude == 0.0 && detected.longitude == 0.0)) {
            detectedLat = detected.latitude;
            detectedLng = detected.longitude;
            detectedCityKey = normalizeKey(etCity.getText() != null ? etCity.getText().toString() : detected.city);
            detectedPinKey = normalizeKey(etPincode.getText() != null ? etPincode.getText().toString() : detected.pincode);
            LocationAddressHelper.syncUserCurrentLocationToAdmin(this, detected);
        }

        String previewCity = etCity.getText() != null ? etCity.getText().toString().trim() : detected.city;
        String previewPin = etPincode.getText() != null ? etPincode.getText().toString().trim() : detected.pincode;
        String previewState = spinnerState.getText() != null ? spinnerState.getText().toString().trim() : detected.state;
        String previewRoad = etRoadName.getText() != null ? etRoadName.getText().toString().trim() : detected.roadArea;
        previewDeliveryZoneStatus(previewCity, previewPin, previewState, previewRoad);

        if (filledAny && !isAuto) {
            Toast.makeText(this, "Current location filled!", Toast.LENGTH_SHORT).show();
        }
    }

    private boolean isFieldEmpty(TextView field) {
        return field == null || field.getText() == null || field.getText().toString().trim().isEmpty();
    }

    private void setLocationDetectingState(boolean detecting) {
        if (cardUseCurrentLocation != null) cardUseCurrentLocation.setEnabled(!detecting);
        if (progressCurrentLocation != null) {
            progressCurrentLocation.setVisibility(detecting ? View.VISIBLE : View.GONE);
        }
        if (tvCurrentLocationTitle != null) {
            tvCurrentLocationTitle.setText(detecting ? "Detecting Current Location..." : "Use Current Location");
        }
        if (tvCurrentLocationSub != null) {
            tvCurrentLocationSub.setText(detecting
                    ? "Fetching GPS & address details"
                    : "Auto-fill Pincode, City, State & Area");
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == LOCATION_PERMISSION_REQUEST_CODE) {
            boolean granted = false;
            for (int result : grantResults) {
                if (result == PackageManager.PERMISSION_GRANTED) {
                    granted = true;
                    break;
                }
            }
            if (granted) {
                startCurrentLocationFlow(pendingLocationIsAuto);
            } else if (!pendingLocationIsAuto) {
                Toast.makeText(this, "Location permission denied. You can enter address manually.", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void populateFields(Map<String, Object> address) {
        try {
            String name = safeString(address.get("name"));
            if (!name.isEmpty()) etFullName.setText(name);

            String rawPhone = safeString(address.get("number"));
            if (!rawPhone.isEmpty()) {
                String displayPhone = cleanPhone(rawPhone);
                etPhone.setText(displayPhone);
                new SessionManager(this).setUserPhone(displayPhone);
            }

            String pincode = safeString(address.get("pincode"));
            if (!pincode.isEmpty()) etPincode.setText(pincode);

            String city = safeString(address.get("city"));
            if (!city.isEmpty()) etCity.setText(city);

            String state = safeString(address.get("state"));
            if (!state.isEmpty()) spinnerState.setText(state, false);

            String houseNo = safeString(address.get("house_no"));
            if (!houseNo.isEmpty()) etHouseNo.setText(houseNo);

            String roadName = safeString(address.get("road_name"));
            if (!roadName.isEmpty()) etRoadName.setText(roadName);

            String type = safeString(address.get("type"));
            if ("Home".equalsIgnoreCase(type)) {
                rgAddressType.check(R.id.rb_home);
            } else if ("Work".equalsIgnoreCase(type)) {
                rgAddressType.check(R.id.rb_work);
            }

            Double savedLat = parseNullableCoord(address.get("latitude"));
            Double savedLng = parseNullableCoord(address.get("longitude"));
            if (savedLat != null && savedLng != null && !(savedLat == 0.0 && savedLng == 0.0)) {
                detectedLat = savedLat;
                detectedLng = savedLng;
                detectedCityKey = normalizeKey(city);
                detectedPinKey = normalizeKey(pincode);
            }
            if (!city.isEmpty() || !pincode.isEmpty()) {
                previewDeliveryZoneStatus(city, pincode, state, roadName);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private String cleanPhone(String rawPhone) {
        String displayPhone = rawPhone.trim();
        if (displayPhone.toLowerCase().startsWith("phone:")) {
            displayPhone = displayPhone.substring(6).trim();
        }
        if (displayPhone.startsWith("+91 ")) {
            displayPhone = displayPhone.substring(4).trim();
        } else if (displayPhone.startsWith("+91")) {
            displayPhone = displayPhone.substring(3).trim();
        }
        if (displayPhone.endsWith(".0")) {
            displayPhone = displayPhone.substring(0, displayPhone.length() - 2);
        }
        return displayPhone;
    }

    private String safeString(Object val) {
        if (val == null) return "";
        String s = String.valueOf(val).trim();
        if ("null".equalsIgnoreCase(s)) return "";
        if (s.endsWith(".0")) s = s.substring(0, s.length() - 2);
        return s;
    }
}
