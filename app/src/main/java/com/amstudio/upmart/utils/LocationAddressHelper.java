package com.amstudio.upmart.utils;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.ActivityCompat;

import com.amstudio.upmart.R;
import com.amstudio.upmart.api.SessionManager;
import com.amstudio.upmart.api.SupabaseClient;
import com.amstudio.upmart.models.StoreDeliveryConfig;
import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.gms.tasks.CancellationTokenSource;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import retrofit2.Call;

public class LocationAddressHelper {

    public static class DetectedAddress {
        public String pincode = "";
        public String state = "";
        public String city = "";
        public String roadArea = "";
        public String houseBuilding = "";
        public double latitude;
        public double longitude;
    }

    public interface Callback {
        void onSuccess(DetectedAddress address);
        void onError(String reason);
    }

    public interface CoordsCallback {
        void onResult(double lat, double lng);
        void onNotFound();
    }

    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool();
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static final OkHttpClient HTTP_CLIENT = new OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .build();

    public static boolean hasLocationPermission(@NonNull Context context) {
        return ActivityCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || ActivityCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    public static boolean isLocationEnabled(@NonNull Context context) {
        LocationManager lm = (LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
        if (lm == null) return false;
        try {
            return lm.isProviderEnabled(LocationManager.GPS_PROVIDER)
                    || lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER);
        } catch (Exception e) {
            return false;
        }
    }

    @SuppressLint("MissingPermission")
    public static void fetchCurrentAddress(@NonNull Context context, boolean preferFresh, @NonNull Callback callback) {
        Context appContext = context.getApplicationContext();
        if (!hasLocationPermission(appContext)) {
            MAIN_HANDLER.post(() -> callback.onError("Location permission not granted"));
            return;
        }
        if (!isLocationEnabled(appContext)) {
            MAIN_HANDLER.post(() -> callback.onError("GPS is turned off"));
            return;
        }

        FusedLocationProviderClient fusedClient = LocationServices.getFusedLocationProviderClient(appContext);

        if (preferFresh) {
            requestCurrentWithFallback(appContext, fusedClient, callback);
        } else {
            fusedClient.getLastLocation().addOnCompleteListener(task -> {
                if (task.isSuccessful() && task.getResult() != null) {
                    Location loc = task.getResult();
                    long ageMs = System.currentTimeMillis() - loc.getTime();
                    if (ageMs >= 0 && ageMs < 2 * 60 * 1000) {
                        reverseGeocode(appContext, loc.getLatitude(), loc.getLongitude(), callback);
                        return;
                    }
                }
                requestCurrentWithFallback(appContext, fusedClient, callback);
            });
        }
    }

    @SuppressLint("MissingPermission")
    private static void requestCurrentWithFallback(@NonNull Context appContext,
                                                   @NonNull FusedLocationProviderClient fusedClient,
                                                   @NonNull Callback callback) {
        CancellationTokenSource cts = new CancellationTokenSource();
        final boolean[] completed = {false};

        Runnable timeoutRunnable = () -> {
            if (completed[0]) return;
            cts.cancel();
            Location fastLoc = getSystemLastKnownLocation(appContext);
            if (fastLoc != null) {
                completed[0] = true;
                reverseGeocode(appContext, fastLoc.getLatitude(), fastLoc.getLongitude(), callback);
            } else {
                completed[0] = true;
                callback.onError("Unable to detect current GPS location. Please try again.");
            }
        };
        MAIN_HANDLER.postDelayed(timeoutRunnable, 6000);

        try {
            fusedClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.getToken())
                    .addOnCompleteListener(task -> {
                        if (completed[0]) return;
                        MAIN_HANDLER.removeCallbacks(timeoutRunnable);
                        if (task.isSuccessful() && task.getResult() != null) {
                            completed[0] = true;
                            Location loc = task.getResult();
                            reverseGeocode(appContext, loc.getLatitude(), loc.getLongitude(), callback);
                        } else {
                            fusedClient.getLastLocation().addOnCompleteListener(lastTask -> {
                                if (completed[0]) return;
                                completed[0] = true;
                                Location loc = (lastTask.isSuccessful() && lastTask.getResult() != null)
                                        ? lastTask.getResult()
                                        : getSystemLastKnownLocation(appContext);
                                if (loc != null) {
                                    reverseGeocode(appContext, loc.getLatitude(), loc.getLongitude(), callback);
                                } else {
                                    callback.onError("Could not get GPS fix. Make sure location is turned on.");
                                }
                            });
                        }
                    });
        } catch (Exception e) {
            MAIN_HANDLER.removeCallbacks(timeoutRunnable);
            if (!completed[0]) {
                completed[0] = true;
                Location fallback = getSystemLastKnownLocation(appContext);
                if (fallback != null) {
                    reverseGeocode(appContext, fallback.getLatitude(), fallback.getLongitude(), callback);
                } else {
                    callback.onError("Location service unavailable.");
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private static Location getSystemLastKnownLocation(@NonNull Context context) {
        LocationManager lm = (LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
        if (lm == null) return null;
        Location best = null;
        try {
            List<String> providers = lm.getProviders(true);
            for (String provider : providers) {
                Location l = lm.getLastKnownLocation(provider);
                if (l == null) continue;
                if (best == null || l.getTime() > best.getTime()) {
                    best = l;
                }
            }
        } catch (SecurityException ignored) {}
        return best;
    }

    private static void reverseGeocode(@NonNull Context appContext, double lat, double lng, @NonNull Callback callback) {
        if (Geocoder.isPresent()) {
            Geocoder geocoder = new Geocoder(appContext, Locale.getDefault());
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                try {
                    geocoder.getFromLocation(lat, lng, 1, new Geocoder.GeocodeListener() {
                        @Override
                        public void onGeocode(@NonNull List<Address> addresses) {
                            if (!addresses.isEmpty()) {
                                DetectedAddress parsed = parseAndroidAddress(appContext, addresses.get(0), lat, lng);
                                MAIN_HANDLER.post(() -> callback.onSuccess(parsed));
                            } else {
                                fallbackNominatim(appContext, lat, lng, callback);
                            }
                        }

                        @Override
                        public void onError(String errorMessage) {
                            fallbackNominatim(appContext, lat, lng, callback);
                        }
                    });
                    return;
                } catch (Exception ignored) {}
            } else {
                EXECUTOR.execute(() -> {
                    try {
                        @SuppressWarnings("deprecation")
                        List<Address> addresses = geocoder.getFromLocation(lat, lng, 1);
                        if (addresses != null && !addresses.isEmpty()) {
                            DetectedAddress parsed = parseAndroidAddress(appContext, addresses.get(0), lat, lng);
                            MAIN_HANDLER.post(() -> callback.onSuccess(parsed));
                            return;
                        }
                    } catch (Exception ignored) {}
                    fallbackNominatim(appContext, lat, lng, callback);
                });
                return;
            }
        }
        fallbackNominatim(appContext, lat, lng, callback);
    }

    private static DetectedAddress parseAndroidAddress(@NonNull Context context, @NonNull Address addr, double lat, double lng) {
        DetectedAddress out = new DetectedAddress();
        out.latitude = lat;
        out.longitude = lng;
        out.pincode = safeTrim(addr.getPostalCode());
        out.state = matchIndianState(context, safeTrim(addr.getAdminArea()));

        String city = safeTrim(addr.getLocality());
        if (city.isEmpty()) city = safeTrim(addr.getSubAdminArea());
        if (city.isEmpty()) city = safeTrim(addr.getSubLocality());
        out.city = city;

        String feature = safeTrim(addr.getFeatureName());
        String subThoroughfare = safeTrim(addr.getSubThoroughfare());
        String thoroughfare = safeTrim(addr.getThoroughfare());
        String subLocality = safeTrim(addr.getSubLocality());

        if (!subThoroughfare.isEmpty() && !subThoroughfare.equalsIgnoreCase(out.pincode)) {
            out.houseBuilding = subThoroughfare;
        } else if (!feature.isEmpty() && !isPlusCode(feature) && !feature.equalsIgnoreCase(city)
                && !feature.equalsIgnoreCase(out.pincode) && !feature.equalsIgnoreCase(thoroughfare)) {
            out.houseBuilding = feature;
        }

        Set<String> roadParts = new LinkedHashSet<>();
        if (!thoroughfare.isEmpty() && !isPlusCode(thoroughfare)) roadParts.add(thoroughfare);
        if (!subLocality.isEmpty() && !subLocality.equalsIgnoreCase(city) && !isPlusCode(subLocality)) {
            roadParts.add(subLocality);
        }

        if (roadParts.isEmpty() && addr.getMaxAddressLineIndex() >= 0) {
            String line = safeTrim(addr.getAddressLine(0));
            if (!line.isEmpty()) {
                String[] tokens = line.split(",");
                List<String> kept = new ArrayList<>();
                for (String token : tokens) {
                    String t = token.trim();
                    if (t.isEmpty() || isPlusCode(t) || t.equalsIgnoreCase(city)
                            || t.equalsIgnoreCase(out.state) || t.equalsIgnoreCase(out.pincode)
                            || "India".equalsIgnoreCase(t)) {
                        continue;
                    }
                    kept.add(t);
                    if (kept.size() >= 2) break;
                }
                roadParts.addAll(kept);
            }
        }
        out.roadArea = String.join(", ", roadParts);
        return out;
    }

    private static void fallbackNominatim(@NonNull Context appContext, double lat, double lng, @NonNull Callback callback) {
        EXECUTOR.execute(() -> {
            try {
                String url = "https://nominatim.openstreetmap.org/reverse?format=jsonv2&lat="
                        + lat + "&lon=" + lng + "&addressdetails=1";
                Request request = new Request.Builder()
                        .url(url)
                        .header("User-Agent", "UPmartAndroidApp/1.0")
                        .build();
                try (Response response = HTTP_CLIENT.newCall(request).execute()) {
                    if (response.isSuccessful() && response.body() != null) {
                        JSONObject root = new JSONObject(response.body().string());
                        JSONObject addr = root.optJSONObject("address");
                        if (addr != null) {
                            DetectedAddress out = new DetectedAddress();
                            out.latitude = lat;
                            out.longitude = lng;
                            out.pincode = safeTrim(addr.optString("postcode"));
                            out.state = matchIndianState(appContext, safeTrim(addr.optString("state")));

                            String city = safeTrim(addr.optString("city"));
                            if (city.isEmpty()) city = safeTrim(addr.optString("town"));
                            if (city.isEmpty()) city = safeTrim(addr.optString("village"));
                            if (city.isEmpty()) city = safeTrim(addr.optString("state_district"));
                            if (city.isEmpty()) city = safeTrim(addr.optString("county"));
                            out.city = city;

                            String house = safeTrim(addr.optString("house_number"));
                            String building = safeTrim(addr.optString("building"));
                            out.houseBuilding = !house.isEmpty() ? house : building;

                            Set<String> roadParts = new LinkedHashSet<>();
                            addIfValid(roadParts, addr.optString("road"), city);
                            addIfValid(roadParts, addr.optString("neighbourhood"), city);
                            addIfValid(roadParts, addr.optString("suburb"), city);
                            addIfValid(roadParts, addr.optString("residential"), city);
                            out.roadArea = String.join(", ", roadParts);

                            MAIN_HANDLER.post(() -> callback.onSuccess(out));
                            return;
                        }
                    }
                }
            } catch (Exception ignored) {}
            MAIN_HANDLER.post(() -> callback.onError("Could not resolve address from location"));
        });
    }

    private static void addIfValid(Set<String> set, String value, String city) {
        String s = safeTrim(value);
        if (!s.isEmpty() && !s.equalsIgnoreCase(city) && !isPlusCode(s)) {
            set.add(s);
        }
    }

    private static boolean isPlusCode(String s) {
        return s.contains("+") && s.length() <= 14;
    }

    private static String matchIndianState(@NonNull Context context, @NonNull String rawState) {
        if (rawState.isEmpty()) return "";
        String[] states = context.getResources().getStringArray(R.array.india_states);
        String normalized = rawState.trim().toLowerCase();
        if (normalized.contains("delhi")) return "Delhi";
        for (String st : states) {
            if (st.equalsIgnoreCase(rawState.trim())) return st;
        }
        for (String st : states) {
            String lower = st.toLowerCase();
            if (normalized.contains(lower) || lower.contains(normalized)) {
                return st;
            }
        }
        return rawState;
    }

    private static String safeTrim(String s) {
        if (s == null) return "";
        String trimmed = s.trim();
        return "null".equalsIgnoreCase(trimmed) ? "" : trimmed;
    }

    public static double distanceKm(double lat1, double lng1, double lat2, double lng2) {
        float[] results = new float[1];
        Location.distanceBetween(lat1, lng1, lat2, lng2, results);
        return results[0] / 1000.0;
    }

    public static void geocodeAddress(@NonNull Context context, @NonNull String query, @NonNull CoordsCallback callback) {
        String cleanQuery = safeTrim(query);
        if (cleanQuery.isEmpty()) {
            MAIN_HANDLER.post(callback::onNotFound);
            return;
        }
        Context appContext = context.getApplicationContext();
        if (Geocoder.isPresent()) {
            Geocoder geocoder = new Geocoder(appContext, Locale.getDefault());
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                try {
                    geocoder.getFromLocationName(cleanQuery, 1, new Geocoder.GeocodeListener() {
                        @Override
                        public void onGeocode(@NonNull List<Address> addresses) {
                            if (!addresses.isEmpty()) {
                                Address addr = addresses.get(0);
                                MAIN_HANDLER.post(() -> callback.onResult(addr.getLatitude(), addr.getLongitude()));
                            } else {
                                fallbackNominatimSearch(cleanQuery, callback);
                            }
                        }

                        @Override
                        public void onError(String errorMessage) {
                            fallbackNominatimSearch(cleanQuery, callback);
                        }
                    });
                    return;
                } catch (Exception ignored) {}
            } else {
                EXECUTOR.execute(() -> {
                    try {
                        @SuppressWarnings("deprecation")
                        List<Address> addresses = geocoder.getFromLocationName(cleanQuery, 1);
                        if (addresses != null && !addresses.isEmpty()) {
                            Address addr = addresses.get(0);
                            MAIN_HANDLER.post(() -> callback.onResult(addr.getLatitude(), addr.getLongitude()));
                            return;
                        }
                    } catch (Exception ignored) {}
                    fallbackNominatimSearch(cleanQuery, callback);
                });
                return;
            }
        }
        fallbackNominatimSearch(cleanQuery, callback);
    }

    private static void fallbackNominatimSearch(@NonNull String query, @NonNull CoordsCallback callback) {
        EXECUTOR.execute(() -> {
            try {
                String encoded = URLEncoder.encode(query, StandardCharsets.UTF_8.name());
                String url = "https://nominatim.openstreetmap.org/search?format=jsonv2&limit=1&countrycodes=in&q=" + encoded;
                Request request = new Request.Builder()
                        .url(url)
                        .header("User-Agent", "UPmartAndroidApp/1.0")
                        .build();
                try (Response response = HTTP_CLIENT.newCall(request).execute()) {
                    if (response.isSuccessful() && response.body() != null) {
                        JSONArray arr = new JSONArray(response.body().string());
                        if (arr.length() > 0) {
                            JSONObject first = arr.getJSONObject(0);
                            double lat = Double.parseDouble(first.getString("lat"));
                            double lng = Double.parseDouble(first.getString("lon"));
                            MAIN_HANDLER.post(() -> callback.onResult(lat, lng));
                            return;
                        }
                    }
                }
            } catch (Exception ignored) {}
            MAIN_HANDLER.post(callback::onNotFound);
        });
    }

    private static final String USER_LIVE_LOCATION_UID = "__USER_LOCATION__";
    private static long lastLocationSyncMs = 0L;
    private static String lastSyncedUserId = "";
    private static double lastSyncedLat = 0.0;
    private static double lastSyncedLng = 0.0;

    public static void syncUserCurrentLocationToAdmin(@NonNull Context context, @NonNull DetectedAddress detected) {
        if (detected.latitude == 0.0 && detected.longitude == 0.0) return;

        Context appContext = context.getApplicationContext();
        SessionManager sessionManager = new SessionManager(appContext);
        String userId = safeTrim(sessionManager.getUserId());
        if (userId.isEmpty()) return;

        long now = System.currentTimeMillis();
        if (userId.equals(lastSyncedUserId)
                && (now - lastLocationSyncMs) < 30_000L
                && distanceKm(lastSyncedLat, lastSyncedLng, detected.latitude, detected.longitude) < 0.1) {
            return;
        }
        lastLocationSyncMs = now;
        lastSyncedUserId = userId;
        lastSyncedLat = detected.latitude;
        lastSyncedLng = detected.longitude;

        String title;
        if (!detected.city.isEmpty() && !detected.pincode.isEmpty()) {
            title = detected.city + ", " + detected.pincode;
        } else if (!detected.city.isEmpty()) {
            title = detected.city;
        } else if (!detected.pincode.isEmpty()) {
            title = detected.pincode;
        } else {
            title = "Live GPS";
        }

        String messageJson;
        try {
            JSONObject meta = new JSONObject();
            meta.put("latitude", detected.latitude);
            meta.put("longitude", detected.longitude);
            meta.put("city", safeTrim(detected.city));
            meta.put("pincode", safeTrim(detected.pincode));
            meta.put("state", safeTrim(detected.state));
            meta.put("road_area", safeTrim(detected.roadArea));
            meta.put("user_name", safeTrim(sessionManager.getUserName()));
            meta.put("user_phone", safeTrim(sessionManager.getUserPhone()));
            meta.put("updated_at", now);
            messageJson = meta.toString();
        } catch (Exception e) {
            return;
        }

        String token = safeTrim(sessionManager.getToken());
        String authHeader = "Bearer " + (!token.isEmpty() ? token : SupabaseClient.SUPABASE_ANON_KEY);

        SimpleDateFormat isoFormat = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US);
        isoFormat.setTimeZone(TimeZone.getTimeZone("UTC"));
        String isoNow = isoFormat.format(new Date(now));

        Map<String, String> filters = new HashMap<>();
        filters.put("user_id", "eq." + USER_LIVE_LOCATION_UID);
        filters.put("order_id", "eq." + userId);
        filters.put("select", "id");
        filters.put("limit", "1");

        SupabaseClient.getApiService().fetchDataWithFilters(
                "notifications",
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                filters
        ).enqueue(new retrofit2.Callback<List<Map<String, Object>>>() {
            @Override
            public void onResponse(@NonNull Call<List<Map<String, Object>>> call,
                                   @NonNull retrofit2.Response<List<Map<String, Object>>> response) {
                if (response.isSuccessful() && response.body() != null && !response.body().isEmpty()) {
                    Map<String, String> patchFilters = new HashMap<>();
                    patchFilters.put("user_id", "eq." + USER_LIVE_LOCATION_UID);
                    patchFilters.put("order_id", "eq." + userId);

                    Map<String, Object> patchBody = new HashMap<>();
                    patchBody.put("title", title);
                    patchBody.put("message", messageJson);
                    patchBody.put("is_read", true);
                    patchBody.put("created_at", isoNow);

                    SupabaseClient.getApiService().updateDataByColumn(
                            "notifications",
                            SupabaseClient.SUPABASE_ANON_KEY,
                            authHeader,
                            patchFilters,
                            patchBody
                    ).enqueue(new retrofit2.Callback<ResponseBody>() {
                        @Override
                        public void onResponse(@NonNull Call<ResponseBody> c, @NonNull retrofit2.Response<ResponseBody> r) {}
                        @Override
                        public void onFailure(@NonNull Call<ResponseBody> c, @NonNull Throwable t) {}
                    });
                } else {
                    Map<String, Object> insertBody = new HashMap<>();
                    insertBody.put("user_id", USER_LIVE_LOCATION_UID);
                    insertBody.put("order_id", userId);
                    insertBody.put("title", title);
                    insertBody.put("message", messageJson);
                    insertBody.put("is_read", true);
                    insertBody.put("created_at", isoNow);

                    SupabaseClient.getApiService().addData(
                            "notifications",
                            SupabaseClient.SUPABASE_ANON_KEY,
                            authHeader,
                            "return=minimal",
                            insertBody
                    ).enqueue(new retrofit2.Callback<List<Map<String, Object>>>() {
                        @Override
                        public void onResponse(@NonNull Call<List<Map<String, Object>>> c, @NonNull retrofit2.Response<List<Map<String, Object>>> r) {}
                        @Override
                        public void onFailure(@NonNull Call<List<Map<String, Object>>> c, @NonNull Throwable t) {}
                    });
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<Map<String, Object>>> call, @NonNull Throwable t) {}
        });
    }

    public static final double DELIVERY_STEP_KM = 1.5;
    public static final int DELIVERY_CHARGE_PER_STEP_RS = 7;
    private static final String DELIVERY_RATE_CONFIG_UID = "__DELIVERY_RATE_CONFIG__";
    private static volatile StoreDeliveryConfig cachedDeliveryConfig = null;

    public interface DeliveryConfigCallback {
        void onConfigLoaded(@Nullable StoreDeliveryConfig config);
    }

    public interface FirstOrderEligibilityCallback {
        void onResult(boolean isFirstOrder);
    }

    public static int calculateDeliveryFee(double distanceKm) {
        return calculateDeliveryFee(distanceKm, null);
    }

    public static int calculateDeliveryFee(double distanceKm, @Nullable StoreDeliveryConfig config) {
        double chargePerStep = (config != null && config.hasPerKmCharge())
                ? config.getPerKmCharge()
                : (cachedDeliveryConfig != null && cachedDeliveryConfig.hasPerKmCharge()
                    ? cachedDeliveryConfig.getPerKmCharge()
                    : DELIVERY_CHARGE_PER_STEP_RS);

        double stepKm = (config != null && config.hasStepKm())
                ? config.getStepKm()
                : (cachedDeliveryConfig != null && cachedDeliveryConfig.hasStepKm()
                    ? cachedDeliveryConfig.getStepKm()
                    : DELIVERY_STEP_KM);

        if (chargePerStep <= 0.0) {
            return 0;
        }
        if (stepKm <= 0.0) {
            stepKm = DELIVERY_STEP_KM;
        }
        if (distanceKm <= 0.0) {
            return (int) Math.round(chargePerStep);
        }
        int steps = (int) Math.ceil(distanceKm / stepKm);
        return (int) Math.round(Math.max(1, steps) * chargePerStep);
    }

    public static void fetchStoreDeliveryConfig(@NonNull DeliveryConfigCallback callback) {
        String authHeader = "Bearer " + SupabaseClient.SUPABASE_ANON_KEY;
        SupabaseClient.getApiService().fetchStoreDeliveryConfig(
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                "*"
        ).enqueue(new retrofit2.Callback<List<StoreDeliveryConfig>>() {
            @Override
            public void onResponse(@NonNull Call<List<StoreDeliveryConfig>> call,
                                   @NonNull retrofit2.Response<List<StoreDeliveryConfig>> response) {
                StoreDeliveryConfig baseConfig = null;
                if (response.isSuccessful() && response.body() != null && !response.body().isEmpty()) {
                    baseConfig = response.body().get(0);
                }
                if (baseConfig != null && baseConfig.hasPerKmCharge() && baseConfig.hasStepKm() && baseConfig.hasFreeFirstOrder()) {
                    cachedDeliveryConfig = baseConfig;
                    StoreDeliveryConfig finalConfig = baseConfig;
                    MAIN_HANDLER.post(() -> callback.onConfigLoaded(finalConfig));
                    return;
                }
                fetchDeliveryRateConfigFallback(authHeader, baseConfig, callback);
            }

            @Override
            public void onFailure(@NonNull Call<List<StoreDeliveryConfig>> call, @NonNull Throwable t) {
                fetchDeliveryRateConfigFallback(authHeader, null, callback);
            }
        });
    }

    private static void fetchDeliveryRateConfigFallback(@NonNull String authHeader,
                                                        @Nullable StoreDeliveryConfig baseConfig,
                                                        @NonNull DeliveryConfigCallback callback) {
        Map<String, String> filters = new HashMap<>();
        filters.put("user_id", "eq." + DELIVERY_RATE_CONFIG_UID);
        filters.put("order", "created_at.desc");
        filters.put("limit", "1");
        filters.put("select", "message,created_at");

        SupabaseClient.getApiService().fetchDataWithFilters(
                "notifications",
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                filters
        ).enqueue(new retrofit2.Callback<List<Map<String, Object>>>() {
            @Override
            public void onResponse(@NonNull Call<List<Map<String, Object>>> call,
                                   @NonNull retrofit2.Response<List<Map<String, Object>>> response) {
                StoreDeliveryConfig merged = baseConfig != null ? baseConfig : new StoreDeliveryConfig();
                boolean hasAnyOverride = baseConfig != null;

                if (response.isSuccessful() && response.body() != null && !response.body().isEmpty()) {
                    Object msgObj = response.body().get(0).get("message");
                    if (msgObj != null) {
                        try {
                            JSONObject json = new JSONObject(String.valueOf(msgObj));
                            if (!merged.hasPerKmCharge() && json.has("per_km_charge")) {
                                double charge = json.optDouble("per_km_charge", -1);
                                if (charge >= 0) {
                                    merged.setPerKmCharge(charge);
                                    hasAnyOverride = true;
                                }
                            }
                            if (!merged.hasStepKm() && json.has("step_km")) {
                                double step = json.optDouble("step_km", -1);
                                if (step > 0) {
                                    merged.setStepKm(step);
                                    hasAnyOverride = true;
                                }
                            }
                            if (!merged.hasFreeFirstOrder() && json.has("free_first_order")) {
                                merged.setFreeFirstOrder(json.optBoolean("free_first_order", false));
                                hasAnyOverride = true;
                            }
                        } catch (Exception ignored) {}
                    }
                }

                if (hasAnyOverride) {
                    cachedDeliveryConfig = merged;
                    MAIN_HANDLER.post(() -> callback.onConfigLoaded(merged));
                } else {
                    MAIN_HANDLER.post(() -> callback.onConfigLoaded(cachedDeliveryConfig));
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<Map<String, Object>>> call, @NonNull Throwable t) {
                StoreDeliveryConfig fallbackCfg = baseConfig != null ? baseConfig : cachedDeliveryConfig;
                if (fallbackCfg != null) {
                    cachedDeliveryConfig = fallbackCfg;
                }
                MAIN_HANDLER.post(() -> callback.onConfigLoaded(fallbackCfg));
            }
        });
    }

    public static void checkUserFirstOrderEligibility(@Nullable String userId,
                                                      @Nullable String token,
                                                      @NonNull FirstOrderEligibilityCallback callback) {
        if (userId == null || userId.trim().isEmpty()) {
            MAIN_HANDLER.post(() -> callback.onResult(false));
            return;
        }
        String trimmedUid = userId.trim();
        String authHeader = "Bearer " + (token != null && !token.trim().isEmpty() ? token.trim() : SupabaseClient.SUPABASE_ANON_KEY);

        Map<String, String> orderFilters = new HashMap<>();
        orderFilters.put("user_id", "eq." + trimmedUid);
        orderFilters.put("select", "id,order_status");

        SupabaseClient.getApiService().fetchDataWithFilters(
                "orders",
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                orderFilters
        ).enqueue(new retrofit2.Callback<List<Map<String, Object>>>() {
            @Override
            public void onResponse(@NonNull Call<List<Map<String, Object>>> call,
                                   @NonNull retrofit2.Response<List<Map<String, Object>>> response) {
                if (!response.isSuccessful() || response.body() == null) {
                    MAIN_HANDLER.post(() -> callback.onResult(false));
                    return;
                }
                for (Map<String, Object> row : response.body()) {
                    Object statusObj = row.get("order_status");
                    String status = statusObj != null ? String.valueOf(statusObj).trim() : "";
                    if (!"Cancelled".equalsIgnoreCase(status)) {
                        MAIN_HANDLER.post(() -> callback.onResult(false));
                        return;
                    }
                }
                // Also verify user has no past replaced orders
                Map<String, String> replaceFilters = new HashMap<>();
                replaceFilters.put("user_id", "eq." + trimmedUid);
                replaceFilters.put("select", "id");
                replaceFilters.put("limit", "1");

                SupabaseClient.getApiService().fetchDataWithFilters(
                        "replace",
                        SupabaseClient.SUPABASE_ANON_KEY,
                        authHeader,
                        replaceFilters
                ).enqueue(new retrofit2.Callback<List<Map<String, Object>>>() {
                    @Override
                    public void onResponse(@NonNull Call<List<Map<String, Object>>> c,
                                           @NonNull retrofit2.Response<List<Map<String, Object>>> r) {
                        if (r.isSuccessful() && r.body() != null && r.body().isEmpty()) {
                            MAIN_HANDLER.post(() -> callback.onResult(true));
                        } else {
                            MAIN_HANDLER.post(() -> callback.onResult(false));
                        }
                    }

                    @Override
                    public void onFailure(@NonNull Call<List<Map<String, Object>>> c, @NonNull Throwable t) {
                        MAIN_HANDLER.post(() -> callback.onResult(false));
                    }
                });
            }

            @Override
            public void onFailure(@NonNull Call<List<Map<String, Object>>> call, @NonNull Throwable t) {
                MAIN_HANDLER.post(() -> callback.onResult(false));
            }
        });
    }

    public interface DeliveryHubCoordsCallback {
        void onHubsLoaded(List<double[]> hubCoords);
    }

    private static final Map<String, double[]> HUB_GEO_CACHE = new HashMap<>();

    public static double computeNearestDistanceKm(double userLat,
                                                  double userLng,
                                                  List<double[]> hubCoords,
                                                  StoreDeliveryConfig storeConfig) {
        if (hubCoords != null && !hubCoords.isEmpty()) {
            double best = Double.MAX_VALUE;
            for (double[] hub : hubCoords) {
                if (hub == null || hub.length < 2) continue;
                if (hub[0] == 0.0 && hub[1] == 0.0) continue;
                double d = distanceKm(hub[0], hub[1], userLat, userLng);
                if (d < best) {
                    best = d;
                }
            }
            if (best < Double.MAX_VALUE) {
                return best;
            }
        }
        if (storeConfig != null && !(storeConfig.getLatitude() == 0.0 && storeConfig.getLongitude() == 0.0)) {
            return distanceKm(storeConfig.getLatitude(), storeConfig.getLongitude(), userLat, userLng);
        }
        return distanceKm(26.8467, 80.9462, userLat, userLng);
    }

    public static void fetchActiveDeliveryHubCoords(@NonNull Context context,
                                                    @NonNull DeliveryHubCoordsCallback callback) {
        Context appContext = context.getApplicationContext();
        String authHeader = "Bearer " + SupabaseClient.SUPABASE_ANON_KEY;
        Map<String, String> filters = new HashMap<>();
        filters.put("is_active", "eq.true");
        filters.put("select", "*");

        SupabaseClient.getApiService().fetchDataWithFilters(
                "serviceable_locations",
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                filters
        ).enqueue(new retrofit2.Callback<List<Map<String, Object>>>() {
            @Override
            public void onResponse(@NonNull Call<List<Map<String, Object>>> call,
                                   @NonNull retrofit2.Response<List<Map<String, Object>>> response) {
                if (response.isSuccessful() && response.body() != null) {
                    resolveHubRows(appContext, response.body(), false, callback);
                } else {
                    fetchActiveDeliveryHubCoordsFallback(appContext, authHeader, callback);
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<Map<String, Object>>> call, @NonNull Throwable t) {
                fetchActiveDeliveryHubCoordsFallback(appContext, authHeader, callback);
            }
        });
    }

    private static void fetchActiveDeliveryHubCoordsFallback(@NonNull Context appContext,
                                                             @NonNull String authHeader,
                                                             @NonNull DeliveryHubCoordsCallback callback) {
        Map<String, String> filters = new HashMap<>();
        filters.put("user_id", "eq.__DELIVERY_LOCATION__");
        filters.put("select", "title,order_id,message,is_read");

        SupabaseClient.getApiService().fetchDataWithFilters(
                "notifications",
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                filters
        ).enqueue(new retrofit2.Callback<List<Map<String, Object>>>() {
            @Override
            public void onResponse(@NonNull Call<List<Map<String, Object>>> call,
                                   @NonNull retrofit2.Response<List<Map<String, Object>>> response) {
                if (response.isSuccessful() && response.body() != null) {
                    resolveHubRows(appContext, response.body(), true, callback);
                } else {
                    MAIN_HANDLER.post(() -> callback.onHubsLoaded(new ArrayList<>()));
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<Map<String, Object>>> call, @NonNull Throwable t) {
                MAIN_HANDLER.post(() -> callback.onHubsLoaded(new ArrayList<>()));
            }
        });
    }

    private static void resolveHubRows(@NonNull Context appContext,
                                       @NonNull List<Map<String, Object>> rows,
                                       boolean isFallback,
                                       @NonNull DeliveryHubCoordsCallback callback) {
        List<double[]> resolved = new ArrayList<>();
        List<String> pendingQueries = new ArrayList<>();

        for (Map<String, Object> row : rows) {
            Double lat = null;
            Double lng = null;
            String city = "";
            String area = "";
            String pincode = "";
            String state = "";
            boolean active = true;

            if (isFallback) {
                Object isReadObj = row.get("is_read");
                if (isReadObj instanceof Boolean) {
                    active = (Boolean) isReadObj;
                }
                city = row.get("title") != null ? String.valueOf(row.get("title")).trim() : "";
                pincode = row.get("order_id") != null ? String.valueOf(row.get("order_id")).trim() : "";
                String msg = row.get("message") != null ? String.valueOf(row.get("message")).trim() : "";
                if (msg.startsWith("{")) {
                    try {
                        JSONObject json = new JSONObject(msg);
                        active = json.optBoolean("is_active", active);
                        area = safeTrim(json.optString("area_label"));
                        state = safeTrim(json.optString("state_name"));
                        if (json.has("latitude") && !json.isNull("latitude")) {
                            lat = json.optDouble("latitude");
                        }
                        if (json.has("longitude") && !json.isNull("longitude")) {
                            lng = json.optDouble("longitude");
                        }
                    } catch (Exception ignored) {}
                }
            } else {
                city = row.get("city_name") != null ? String.valueOf(row.get("city_name")).trim() : "";
                area = row.get("area_label") != null ? String.valueOf(row.get("area_label")).trim() : "";
                pincode = row.get("pincode") != null ? String.valueOf(row.get("pincode")).trim() : "";
                state = row.get("state_name") != null ? String.valueOf(row.get("state_name")).trim() : "";
                lat = parseDoubleObj(row.get("latitude"));
                lng = parseDoubleObj(row.get("longitude"));
            }

            if (!active) continue;

            if (lat != null && lng != null && !(lat == 0.0 && lng == 0.0)) {
                resolved.add(new double[]{lat, lng});
            } else {
                String q = buildHubQuery(area, city, pincode, state);
                if (!q.isEmpty()) {
                    double[] cached = HUB_GEO_CACHE.get(q.toLowerCase(Locale.US));
                    if (cached != null) {
                        resolved.add(cached);
                    } else {
                        pendingQueries.add(q);
                    }
                }
            }
        }

        if (pendingQueries.isEmpty()) {
            MAIN_HANDLER.post(() -> callback.onHubsLoaded(resolved));
            return;
        }

        final int[] remaining = {pendingQueries.size()};
        for (String q : pendingQueries) {
            geocodeAddress(appContext, q, new CoordsCallback() {
                @Override
                public void onResult(double lat, double lng) {
                    if (!(lat == 0.0 && lng == 0.0)) {
                        double[] coords = new double[]{lat, lng};
                        HUB_GEO_CACHE.put(q.toLowerCase(Locale.US), coords);
                        synchronized (resolved) {
                            resolved.add(coords);
                        }
                    }
                    checkDone();
                }

                @Override
                public void onNotFound() {
                    checkDone();
                }

                private void checkDone() {
                    synchronized (remaining) {
                        remaining[0]--;
                        if (remaining[0] <= 0) {
                            MAIN_HANDLER.post(() -> callback.onHubsLoaded(new ArrayList<>(resolved)));
                        }
                    }
                }
            });
        }
    }

    private static Double parseDoubleObj(Object val) {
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

    private static String buildHubQuery(String area, String city, String pincode, String state) {
        List<String> parts = new ArrayList<>();
        if (!safeTrim(area).isEmpty()) parts.add(safeTrim(area));
        if (!safeTrim(city).isEmpty()) parts.add(safeTrim(city));
        if (!safeTrim(pincode).isEmpty()) parts.add(safeTrim(pincode));
        if (!safeTrim(state).isEmpty()) parts.add(safeTrim(state));
        if (parts.isEmpty()) return "";
        parts.add("India");
        return String.join(", ", parts);
    }
}
