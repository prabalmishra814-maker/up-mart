package com.amstudio.lightbasket;

import android.os.Bundle;
import android.text.TextUtils;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.Button;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;

import com.amstudio.lightbasket.api.SessionManager;
import com.amstudio.lightbasket.api.SupabaseClient;
import com.amstudio.lightbasket.utils.StatusBarUtils;
import com.google.android.material.textfield.TextInputEditText;

import java.util.List;
import java.util.Map;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class AddAddressActivity extends AppCompatActivity {

    private TextInputEditText etFullName, etPhone, etPincode, etCity, etHouseNo, etRoadName;
    private AutoCompleteTextView spinnerState;
    private RadioGroup rgAddressType;
    private Button btnSaveAddress;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        StatusBarUtils.applyWhiteStatusBar(this);
        setContentView(R.layout.activity_add_address);

        initViews();
        setupToolbar();
        setupStates();
        fetchExistingAddress();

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
        
        // Clean phone number for 'numeric' column in DB (digits only)
        String phoneDigits = phoneInput.replaceAll("[^0-9]", "");
        
        String pincode = etPincode.getText() != null ? etPincode.getText().toString().trim() : "";
        String state = spinnerState.getText().toString().trim();
        String houseNo = etHouseNo.getText() != null ? etHouseNo.getText().toString().trim() : "";
        String roadName = etRoadName.getText() != null ? etRoadName.getText().toString().trim() : "";

        if (TextUtils.isEmpty(fullName)) {
            etFullName.setError("Required");
            return;
        }
        if (TextUtils.isEmpty(phoneInput)) {
            etPhone.setError("Required");
            return;
        }
        if (TextUtils.isEmpty(pincode)) {
            etPincode.setError("Required");
            return;
        }
        if (TextUtils.isEmpty(state)) {
            spinnerState.setError("Required");
            return;
        }
        if (TextUtils.isEmpty(city)) {
            etCity.setError("Required");
            return;
        }
        if (TextUtils.isEmpty(houseNo)) {
            etHouseNo.setError("Required");
            return;
        }
        if (TextUtils.isEmpty(roadName)) {
            etRoadName.setError("Required");
            return;
        }

        // --- DELIVERY AVAILABILITY CHECK ---
        checkDeliveryAvailability(city, isAvailable -> {
            if (isAvailable) {
                int selectedTypeId = rgAddressType.getCheckedRadioButtonId();
                RadioButton selectedType = findViewById(selectedTypeId);
                String addressType = selectedType.getText().toString();
                saveAddressToSupabase(fullName, phoneDigits, pincode, state, city, houseNo, roadName, addressType);
            } else {
                Toast.makeText(this, "Sorry! Delivery is currently unavailable in " + city, Toast.LENGTH_LONG).show();
                etCity.setError("Delivery unavailable here");
            }
        });
    }

    private void checkDeliveryAvailability(String city, com.amstudio.lightbasket.utils.UserUtils.AddressCheckCallback callback) {
        String authHeader = "Bearer " + SupabaseClient.SUPABASE_ANON_KEY;
        java.util.Map<String, String> filters = new java.util.HashMap<>();
        // Case-insensitive search (ilike) or exact match (eq)
        // We use lowercase for better matching
        filters.put("city_name", "ilike." + city.toLowerCase().trim());
        filters.put("is_active", "eq.true");

        btnSaveAddress.setEnabled(false);
        btnSaveAddress.setText("Checking availability...");

        SupabaseClient.getApiService().fetchDataWithFilters(
                "serviceable_locations",
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                filters
        ).enqueue(new Callback<List<Map<String, Object>>>() {
            @Override
            public void onResponse(@NonNull Call<List<Map<String, Object>>> call, @NonNull Response<List<Map<String, Object>>> response) {
                btnSaveAddress.setEnabled(true);
                btnSaveAddress.setText("Save Address");
                
                if (response.isSuccessful() && response.body() != null && !response.body().isEmpty()) {
                    callback.onResult(true); // City found, delivery available
                } else {
                    callback.onResult(false); // City not found
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<Map<String, Object>>> call, @NonNull Throwable t) {
                btnSaveAddress.setEnabled(true);
                btnSaveAddress.setText("Save Address");
                Toast.makeText(AddAddressActivity.this, "Something went wrong. Please contact the developer.", Toast.LENGTH_SHORT).show();
                callback.onResult(false);
            }
        });
    }

    private void saveAddressToSupabase(String fullName, String phone, String pincode, String state, String city, String houseNo, String roadName, String addressType) {
        SessionManager sessionManager = new SessionManager(this);
        String userId = sessionManager.getUserId();
        
        if (TextUtils.isEmpty(userId)) {
            Toast.makeText(this, "Session expired. Please login again.", Toast.LENGTH_SHORT).show();
            return;
        }

        Map<String, Object> addressJson = new java.util.HashMap<>();
        addressJson.put("name", fullName);
        addressJson.put("number", phone);
        addressJson.put("house_no", houseNo);
        addressJson.put("road_name", roadName);
        addressJson.put("city", city);
        addressJson.put("state", state);
        addressJson.put("pincode", pincode);
        addressJson.put("type", addressType);

        Map<String, Object> updateData = new java.util.HashMap<>();
        updateData.put("uid", userId);
        updateData.put("address", addressJson);
        updateData.put("name", fullName);
        
        // Convert phone to Long/Double for 'numeric' column to avoid casting issues
        try {
            updateData.put("number", Long.parseLong(phone));
        } catch (Exception e) {
            updateData.put("number", phone);
        }
        
        btnSaveAddress.setEnabled(false);
        btnSaveAddress.setText("Saving...");

        String userToken = sessionManager.getToken();
        String authHeader = "Bearer " + (userToken != null ? userToken : SupabaseClient.SUPABASE_ANON_KEY);
        
        SupabaseClient.getApiService().addData(
                "Users", // Keep capitalized if that's what's working for Fetch
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                "resolution=merge-duplicates,return=representation",
                updateData
        ).enqueue(new Callback<java.util.List<Map<String, Object>>>() {
            @Override
            public void onResponse(@NonNull Call<java.util.List<Map<String, Object>>> call, @NonNull Response<java.util.List<Map<String, Object>>> response) {
                btnSaveAddress.setEnabled(true);
                btnSaveAddress.setText("Save Address");

                if (response.isSuccessful()) {
                    sessionManager.setUserPhone(phone); // Save phone locally
                    Toast.makeText(AddAddressActivity.this, "Address saved successfully!", Toast.LENGTH_SHORT).show();
                    finish();
                } else {
                    // Try lowercase 'users' if 'Users' returns 404
                    if (response.code() == 404) {
                        retryWithLowercaseUsers(updateData, authHeader, phone);
                    } else {
                        Toast.makeText(AddAddressActivity.this, "Something went wrong. Please contact the developer.", Toast.LENGTH_SHORT).show();
                        try {
                            if (response.errorBody() != null) {
                                android.util.Log.e("SupabaseUpdate", "Error Body: " + response.errorBody().string());
                            }
                        } catch (Exception e) { e.printStackTrace(); }
                    }
                }
            }

            @Override
            public void onFailure(@NonNull Call<java.util.List<Map<String, Object>>> call, @NonNull Throwable t) {
                btnSaveAddress.setEnabled(true);
                btnSaveAddress.setText("Save Address");
                Toast.makeText(AddAddressActivity.this, "Something went wrong. Please contact the developer.", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void retryWithLowercaseUsers(Map<String, Object> updateData, String authHeader, String phone) {
        SupabaseClient.getApiService().addData(
                "users", // Lowercase retry
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                "resolution=merge-duplicates,return=representation",
                updateData
        ).enqueue(new Callback<java.util.List<Map<String, Object>>>() {
            @Override
            public void onResponse(@NonNull Call<java.util.List<Map<String, Object>>> call, @NonNull Response<java.util.List<Map<String, Object>>> response) {
                btnSaveAddress.setEnabled(true);
                btnSaveAddress.setText("Save Address");
                if (response.isSuccessful()) {
                    new SessionManager(AddAddressActivity.this).setUserPhone(phone); // Save phone locally
                    Toast.makeText(AddAddressActivity.this, "Address saved successfully!", Toast.LENGTH_SHORT).show();
                    finish();
                } else {
                    Toast.makeText(AddAddressActivity.this, "Something went wrong. Please contact the developer.", Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onFailure(@NonNull Call<java.util.List<Map<String, Object>>> call, @NonNull Throwable t) {
                btnSaveAddress.setEnabled(true);
                btnSaveAddress.setText("Save Address");
            }
        });
    }

    private void fetchExistingAddress() {
        SessionManager sessionManager = new SessionManager(this);
        String userId = sessionManager.getUserId();
        if (TextUtils.isEmpty(userId)) return;

        String authHeader = "Bearer " + sessionManager.getToken();
        java.util.Map<String, String> filters = new java.util.HashMap<>();
        filters.put("uid", "eq." + userId);
        filters.put("select", "address");

        SupabaseClient.getApiService().fetchDataWithFilters(
                "Users",
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                filters
        ).enqueue(new Callback<java.util.List<java.util.Map<String, Object>>>() {
            @Override
            public void onResponse(@NonNull Call<java.util.List<java.util.Map<String, Object>>> call, @NonNull Response<java.util.List<java.util.Map<String, Object>>> response) {
                if (response.isSuccessful() && response.body() != null && !response.body().isEmpty()) {
                    Object addressObj = response.body().get(0).get("address");
                    if (addressObj instanceof java.util.Map) {
                        java.util.Map<String, Object> address = (java.util.Map<String, Object>) addressObj;
                        populateFields(address);
                    }
                }
            }

            @Override
            public void onFailure(@NonNull Call<java.util.List<java.util.Map<String, Object>>> call, @NonNull Throwable t) {}
        });
    }

    private void populateFields(java.util.Map<String, Object> address) {
        try {
            if (address.containsKey("name")) etFullName.setText((String) address.get("name"));
            if (address.containsKey("number")) {
                String fullPhone = (String) address.get("number");
                String displayPhone = fullPhone;
                if (displayPhone != null) {
                    if (displayPhone.toLowerCase().startsWith("phone:")) {
                        displayPhone = displayPhone.substring(6).trim();
                    }
                    if (displayPhone.startsWith("+91 ")) {
                        displayPhone = displayPhone.substring(4);
                    } else if (displayPhone.startsWith("+91")) {
                        displayPhone = displayPhone.substring(3);
                    }
                }
                etPhone.setText(displayPhone);
                new SessionManager(this).setUserPhone(displayPhone); // Sync to session
            }
            if (address.containsKey("pincode")) etPincode.setText((String) address.get("pincode"));
            if (address.containsKey("city")) etCity.setText((String) address.get("city"));
            if (address.containsKey("state")) spinnerState.setText((String) address.get("state"), false);
            if (address.containsKey("house_no")) etHouseNo.setText((String) address.get("house_no"));
            if (address.containsKey("road_name")) etRoadName.setText((String) address.get("road_name"));
            
            if (address.containsKey("type")) {
                String type = (String) address.get("type");
                if ("Home".equalsIgnoreCase(type)) {
                    rgAddressType.check(R.id.rb_home);
                } else if ("Work".equalsIgnoreCase(type)) {
                    rgAddressType.check(R.id.rb_work);
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
