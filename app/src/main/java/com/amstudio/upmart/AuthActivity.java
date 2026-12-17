package com.amstudio.upmart;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.text.style.ForegroundColorSpan;
import android.transition.Fade;
import android.transition.Slide;
import android.transition.TransitionManager;
import android.transition.TransitionSet;
import android.util.Log;
import android.util.Patterns;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.SystemBarStyle;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AlertDialog;
import androidx.credentials.CredentialManager;
import androidx.credentials.CredentialManagerCallback;
import androidx.credentials.CustomCredential;
import androidx.credentials.GetCredentialRequest;
import androidx.credentials.GetCredentialResponse;
import androidx.credentials.exceptions.GetCredentialCancellationException;
import androidx.credentials.exceptions.GetCredentialException;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.credentials.exceptions.NoCredentialException;

import com.amstudio.upmart.api.SessionManager;
import com.amstudio.upmart.api.SupabaseClient;
import com.amstudio.upmart.models.AuthModels;

import com.google.android.libraries.identity.googleid.GetGoogleIdOption;
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential;
import com.google.android.material.button.MaterialButton;
import com.google.firebase.auth.AuthCredential;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.GoogleAuthProvider;
import com.google.gson.Gson;

import java.net.URLDecoder;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class AuthActivity extends AppCompatActivity {

    private TextView tvTitle, tvSubtitle;
    private LinearLayout loginContainer, registerContainer;
    private TextView tvFooterLogin, tvFooterRegister, tvLoginTerms, tvForgotPassword;
    private TextView tabLogin, tabRegister;
    private View authHeroHeader;
    private CheckBox cbTerms;
    private View btnLogin, btnRegister, btnGoogle;

    private String termsUrl = "";
    private String privacyUrl = "";

    private static final String GOOGLE_WEB_CLIENT_ID = "747309016350-gfdf5jscq3q5ipbc755aqiad81sfdoau.apps.googleusercontent.com";

    // Input fields
    private EditText etLoginEmail, etLoginPassword;
    private EditText etRegName, etRegEmail, etRegPassword, etRegConfirm;
    private SessionManager sessionManager;
    private AlertDialog loadingDialog;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(
                this,
                SystemBarStyle.dark(Color.TRANSPARENT),
                SystemBarStyle.light(Color.parseColor("#F4F5F7"), Color.parseColor("#F4F5F7"))
        );

        sessionManager = new SessionManager(this);

        Intent intent = getIntent();
        boolean isResetLink = isResetPasswordIntent(intent);

        if (sessionManager.isLoggedIn() && !isResetLink) {
            startActivity(new Intent(this, HomeActivity.class));
            finish();
            return;
        }

        setContentView(R.layout.activity_auth);

        if (getWindow() != null) {
            WindowInsetsControllerCompat controller =
                    new WindowInsetsControllerCompat(getWindow(), getWindow().getDecorView());
            controller.setAppearanceLightStatusBars(false);
            controller.setAppearanceLightNavigationBars(true);
        }

        View root = findViewById(R.id.auth_root);
        authHeroHeader = findViewById(R.id.auth_hero_header);
        final int baseHeroTopPadding = authHeroHeader != null ? authHeroHeader.getPaddingTop() : 0;

        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            if (authHeroHeader != null) {
                authHeroHeader.setPadding(
                        authHeroHeader.getPaddingLeft(),
                        baseHeroTopPadding + systemBars.top,
                        authHeroHeader.getPaddingRight(),
                        authHeroHeader.getPaddingBottom()
                );
            }
            v.setPadding(systemBars.left, 0, systemBars.right, Math.max(systemBars.bottom, ime.bottom));
            return insets;
        });

        initViews();
        fetchAppConfig();
        setupSpannables();
        setupBackNavigation();

        if (isResetLink) {
            handleResetPasswordDeepLink(intent);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (isResetPasswordIntent(intent)) {
            handleResetPasswordDeepLink(intent);
        }
    }

    private void fetchAppConfig() {
        SupabaseClient.getApiService().fetchData(
                "app_config",
                SupabaseClient.SUPABASE_ANON_KEY,
                "Bearer " + SupabaseClient.SUPABASE_ANON_KEY,
                "*"
        ).enqueue(new Callback<List<Map<String, Object>>>() {
            @Override
            public void onResponse(@NonNull Call<List<Map<String, Object>>> call, @NonNull Response<List<Map<String, Object>>> response) {
                if (response.isSuccessful() && response.body() != null && !response.body().isEmpty()) {
                    Map<String, Object> config = response.body().get(0);
                    if (config.get("terms_conditions_url") != null) {
                        String val = String.valueOf(config.get("terms_conditions_url")).trim();
                        if (!val.isEmpty() && !"null".equalsIgnoreCase(val)) termsUrl = val;
                    }
                    if (config.get("privacy_policy_url") != null) {
                        String val = String.valueOf(config.get("privacy_policy_url")).trim();
                        if (!val.isEmpty() && !"null".equalsIgnoreCase(val)) privacyUrl = val;
                    }
                    setupSpannables(); // Re-setup to ensure links are ready
                }
            }
            @Override
            public void onFailure(@NonNull Call<List<Map<String, Object>>> call, @NonNull Throwable t) {}
        });
    }

    private void initViews() {
        tvTitle = findViewById(R.id.tv_title);
        tvSubtitle = findViewById(R.id.tv_subtitle);
        loginContainer = findViewById(R.id.loginContainer);
        registerContainer = findViewById(R.id.registerContainer);
        tvFooterLogin = findViewById(R.id.tv_footer_login);
        tvFooterRegister = findViewById(R.id.tv_footer_register);
        tvLoginTerms = findViewById(R.id.tv_login_terms);
        cbTerms = findViewById(R.id.cb_terms);
        btnLogin = findViewById(R.id.btn_login);
        btnRegister = findViewById(R.id.btn_register);
        btnGoogle = findViewById(R.id.btn_google);
        tvForgotPassword = findViewById(R.id.tv_forgot_password);
        tabLogin = findViewById(R.id.tab_login);
        tabRegister = findViewById(R.id.tab_register);

        // Initialize Input fields
        etLoginEmail = findViewById(R.id.et_login_email);
        etLoginPassword = findViewById(R.id.et_login_password);
        etRegName = findViewById(R.id.et_reg_name);
        etRegEmail = findViewById(R.id.et_reg_email);
        etRegPassword = findViewById(R.id.et_reg_password);
        etRegConfirm = findViewById(R.id.et_reg_confirm);

        btnLogin.setOnClickListener(v -> handleLogin());
        btnRegister.setOnClickListener(v -> handleRegister());
        btnGoogle.setOnClickListener(v -> handleGoogleLogin());
        tvForgotPassword.setOnClickListener(v -> handleForgotPassword());
        if (tabLogin != null) tabLogin.setOnClickListener(v -> showLogin());
        if (tabRegister != null) tabRegister.setOnClickListener(v -> showRegister());

    }

    private void setupBackNavigation() {
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (registerContainer.getVisibility() == View.VISIBLE) {
                    showLogin();
                } else {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                }
            }
        });
    }

    private void setAuthLoadingState(boolean isLoading, View activeBtn, String loadingText, String defaultText) {
        if (btnLogin != null) btnLogin.setEnabled(!isLoading);
        if (btnRegister != null) btnRegister.setEnabled(!isLoading);
        if (btnGoogle != null) btnGoogle.setEnabled(!isLoading);
        if (tvForgotPassword != null) tvForgotPassword.setEnabled(!isLoading);
        if (tabLogin != null) tabLogin.setEnabled(!isLoading);
        if (tabRegister != null) tabRegister.setEnabled(!isLoading);

        if (isLoading) {
            showLoadingDialog(loadingText);
            if (activeBtn instanceof MaterialButton) {
                ((MaterialButton) activeBtn).setText(loadingText);
            }
        } else {
            hideLoadingDialog();
            if (activeBtn instanceof MaterialButton) {
                ((MaterialButton) activeBtn).setText(defaultText);
            }
        }
    }

    private void handleGoogleLogin() {
        setAuthLoadingState(true, btnGoogle, "Connecting to Google...", "Continue with Google");

        CredentialManager credentialManager = CredentialManager.create(this);

        GetGoogleIdOption googleIdOption = new GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(false)
                .setServerClientId(GOOGLE_WEB_CLIENT_ID)
                .setAutoSelectEnabled(false)
                .build();

        GetCredentialRequest request = new GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build();

        credentialManager.getCredentialAsync(this, request, null, ContextCompat.getMainExecutor(this),
                new CredentialManagerCallback<GetCredentialResponse, GetCredentialException>() {
                    @Override
                    public void onResult(GetCredentialResponse result) {
                        if (result.getCredential() instanceof CustomCredential) {
                            CustomCredential custom = (CustomCredential) result.getCredential();
                            if (GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL.equals(custom.getType())) {
                                try {
                                    GoogleIdTokenCredential googleIdTokenCredential = GoogleIdTokenCredential.createFrom(custom.getData());
                                    String idToken = googleIdTokenCredential.getIdToken();
                                    if (idToken != null && !idToken.isEmpty()) {
                                        signInWithSupabaseGoogle(idToken);
                                    } else {
                                        setAuthLoadingState(false, btnGoogle, "", "Continue with Google");
                                        Toast.makeText(AuthActivity.this, "Google sign-in failed. Please try again.", Toast.LENGTH_SHORT).show();
                                    }
                                } catch (Exception e) {
                                    setAuthLoadingState(false, btnGoogle, "", "Continue with Google");
                                    Toast.makeText(AuthActivity.this, "Google sign-in error: " + e.getLocalizedMessage(), Toast.LENGTH_SHORT).show();
                                }
                            } else {
                                setAuthLoadingState(false, btnGoogle, "", "Continue with Google");
                                Toast.makeText(AuthActivity.this, "Google sign-in failed. Invalid credential type.", Toast.LENGTH_SHORT).show();
                            }
                        } else {
                            setAuthLoadingState(false, btnGoogle, "", "Continue with Google");
                            Toast.makeText(AuthActivity.this, "Google sign-in failed. Invalid credential.", Toast.LENGTH_SHORT).show();
                        }
                    }

                    @Override
                    public void onError(@NonNull GetCredentialException e) {
                        setAuthLoadingState(false, btnGoogle, "", "Continue with Google");

                        Log.e("GoogleAuth", "Google Sign-In failed: " + e.getClass().getName() + " - " + e.getMessage(), e);

                        String message = e.getLocalizedMessage() != null ? e.getLocalizedMessage() : e.getMessage();
                        if (e instanceof GetCredentialCancellationException
                                || (message != null && (message.toLowerCase().contains("cancel") || message.toLowerCase().contains("back")))) {
                            // User canceled sign-in gracefully
                            Log.d("GoogleAuth", "Google sign-in canceled by user.");
                        } else if (e instanceof NoCredentialException) {
                            Toast.makeText(AuthActivity.this, "No Google account found or Play Store SHA-1 fingerprint mismatch in Firebase.", Toast.LENGTH_LONG).show();
                        } else {
                            Toast.makeText(AuthActivity.this, "Google Sign-In Error: " + message, Toast.LENGTH_LONG).show();
                        }
                    }
                });
    }

    private void signInWithSupabaseGoogle(String idToken) {
        updateLoadingMessage("Finalizing login...");
        String authHeader = "Bearer " + SupabaseClient.SUPABASE_ANON_KEY;
        AuthModels.IdTokenRequest request = new AuthModels.IdTokenRequest(idToken);

        SupabaseClient.getAuthService().loginWithIdToken(SupabaseClient.SUPABASE_ANON_KEY, authHeader, request)
                .enqueue(new Callback<AuthModels.AuthResponse>() {
                    @Override
                    public void onResponse(@NonNull Call<AuthModels.AuthResponse> call, @NonNull Response<AuthModels.AuthResponse> response) {
                        if (response.isSuccessful() && response.body() != null) {
                            AuthModels.AuthResponse authResponse = response.body();
                            if (authResponse.accessToken != null) {
                                String name = "User";
                                String email = "";
                                String userId = "";
                                String profileUrl = "";
                                if (authResponse.user != null) {
                                    userId = authResponse.user.id != null ? authResponse.user.id : "";
                                    email = authResponse.user.email != null ? authResponse.user.email : "";
                                    if (authResponse.user.userMetadata != null) {
                                        name = authResponse.user.userMetadata.getDisplayName();
                                        profileUrl = authResponse.user.userMetadata.getDisplayAvatar();
                                    }
                                }
                                if (name.equals("User") && !email.isEmpty()) {
                                    int atIndex = email.indexOf("@");
                                    if (atIndex > 0) {
                                        name = email.substring(0, atIndex);
                                    }
                                }

                                sessionManager.saveSession(authResponse.accessToken, authResponse.refreshToken, userId, email, name, profileUrl);
                                Toast.makeText(AuthActivity.this, "Signed in successfully with Google!", Toast.LENGTH_SHORT).show();
                                syncUserToDatabase(userId, name, profileUrl, authResponse.accessToken);
                            } else {
                                setAuthLoadingState(false, btnGoogle, "", "Continue with Google");
                                String errorMsg = parseError(response);
                                Toast.makeText(AuthActivity.this, errorMsg, Toast.LENGTH_LONG).show();
                            }
                        } else {
                            String errorMsg = parseError(response);
                            String lower = errorMsg.toLowerCase();
                            if (lower.contains("not enabled") || lower.contains("provider")) {
                                Log.w("GoogleAuth", "Supabase Google provider disabled, falling back to Firebase Auth.");
                                signInWithFirebaseGoogle(idToken);
                            } else {
                                setAuthLoadingState(false, btnGoogle, "", "Continue with Google");
                                Toast.makeText(AuthActivity.this, errorMsg, Toast.LENGTH_LONG).show();
                            }
                        }
                    }

                    @Override
                    public void onFailure(@NonNull Call<AuthModels.AuthResponse> call, @NonNull Throwable t) {
                        setAuthLoadingState(false, btnGoogle, "", "Continue with Google");
                        Toast.makeText(AuthActivity.this, "Error: " + t.getLocalizedMessage(), Toast.LENGTH_LONG).show();
                    }
                });
    }

    private void signInWithFirebaseGoogle(String idToken) {
        updateLoadingMessage("Signing in with Google...");
        AuthCredential credential = GoogleAuthProvider.getCredential(idToken, null);
        FirebaseAuth.getInstance().signInWithCredential(credential)
                .addOnSuccessListener(this, authResult -> {
                    FirebaseUser user = authResult.getUser();
                    if (user == null) {
                        setAuthLoadingState(false, btnGoogle, "", "Continue with Google");
                        Toast.makeText(AuthActivity.this, "Google sign-in failed. Please try again.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String userId = user.getUid();
                    String email = user.getEmail() != null ? user.getEmail() : "";
                    String name = user.getDisplayName() != null && !user.getDisplayName().trim().isEmpty()
                            ? user.getDisplayName().trim() : "User";
                    if (name.equals("User") && !email.isEmpty()) {
                        int atIndex = email.indexOf("@");
                        if (atIndex > 0) {
                            name = email.substring(0, atIndex);
                        }
                    }
                    String profileUrl = user.getPhotoUrl() != null ? user.getPhotoUrl().toString() : "";

                    sessionManager.saveSession(SupabaseClient.SUPABASE_ANON_KEY, "", userId, email, name, profileUrl);
                    Toast.makeText(AuthActivity.this, "Signed in successfully with Google!", Toast.LENGTH_SHORT).show();
                    syncUserToDatabase(userId, name, profileUrl, SupabaseClient.SUPABASE_ANON_KEY);
                })
                .addOnFailureListener(this, e -> {
                    setAuthLoadingState(false, btnGoogle, "", "Continue with Google");
                    Log.e("GoogleAuth", "Firebase Google Auth failed: " + e.getMessage(), e);
                    Toast.makeText(AuthActivity.this, "Google sign-in failed: " + e.getLocalizedMessage(), Toast.LENGTH_LONG).show();
                });
    }

    private void syncUserToDatabase(String userId, String name, String profileUrl, String accessToken) {
        Map<String, Object> userData = new HashMap<>();
        userData.put("uid", userId);
        userData.put("name", name);
        if (profileUrl != null && !profileUrl.isEmpty()) {
            userData.put("profile_url", profileUrl);
        }

        String authHeader = "Bearer " + accessToken;

        SupabaseClient.getApiService().addData(
                "Users",
                SupabaseClient.SUPABASE_ANON_KEY,
                authHeader,
                "resolution=merge-duplicates,return=representation",
                userData
        ).enqueue(new Callback<List<Map<String, Object>>>() {
            @Override
            public void onResponse(@NonNull Call<List<Map<String, Object>>> call, @NonNull Response<List<Map<String, Object>>> response) {
                hideLoadingDialog();
                if (response.isSuccessful()) {
                    Log.d("SupabaseSync", "User synced successfully");
                } else {
                    Log.e("SupabaseSync", "Sync status code: " + response.code());
                }
                startActivity(new Intent(AuthActivity.this, HomeActivity.class));
                finish();
            }

            @Override
            public void onFailure(@NonNull Call<List<Map<String, Object>>> call, @NonNull Throwable t) {
                hideLoadingDialog();
                Log.e("SupabaseSync", "Network Error: " + t.getMessage());
                startActivity(new Intent(AuthActivity.this, HomeActivity.class));
                finish();
            }
        });
    }

    private void handleLogin() {
        String email = etLoginEmail.getText().toString().trim();
        String password = etLoginPassword.getText().toString().trim();

        if (email.isEmpty()) {
            etLoginEmail.setError("Email is required");
            etLoginEmail.requestFocus();
            Toast.makeText(this, "Please enter your email address", Toast.LENGTH_SHORT).show();
            return;
        }

        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            etLoginEmail.setError("Please enter a valid email address");
            etLoginEmail.requestFocus();
            Toast.makeText(this, "Please enter a valid email address", Toast.LENGTH_SHORT).show();
            return;
        }

        if (password.isEmpty()) {
            etLoginPassword.setError("Password is required");
            etLoginPassword.requestFocus();
            Toast.makeText(this, "Please enter your password", Toast.LENGTH_SHORT).show();
            return;
        }

        setAuthLoadingState(true, btnLogin, "Signing in...", "Sign In");
        String authHeader = "Bearer " + SupabaseClient.SUPABASE_ANON_KEY;
        AuthModels.LoginRequest request = new AuthModels.LoginRequest(email, password);

        SupabaseClient.getAuthService().login(SupabaseClient.SUPABASE_ANON_KEY, authHeader, request)
                .enqueue(new Callback<AuthModels.AuthResponse>() {
                    @Override
                    public void onResponse(@NonNull Call<AuthModels.AuthResponse> call, @NonNull Response<AuthModels.AuthResponse> response) {
                        if (response.isSuccessful() && response.body() != null && response.body().accessToken != null) {
                            AuthModels.AuthResponse authResponse = response.body();
                            String name = "User";
                            String userEmail = email;
                            String userId = "";
                            String profileUrl = "";
                            if (authResponse.user != null) {
                                userId = authResponse.user.id != null ? authResponse.user.id : "";
                                if (authResponse.user.email != null && !authResponse.user.email.isEmpty()) {
                                    userEmail = authResponse.user.email;
                                }
                                if (authResponse.user.userMetadata != null) {
                                    name = authResponse.user.userMetadata.getDisplayName();
                                    profileUrl = authResponse.user.userMetadata.getDisplayAvatar();
                                }
                            }
                            if (name.equals("User") && !userEmail.isEmpty()) {
                                int atIndex = userEmail.indexOf("@");
                                if (atIndex > 0) {
                                    name = userEmail.substring(0, atIndex);
                                }
                            }

                            sessionManager.saveSession(authResponse.accessToken, authResponse.refreshToken, userId, userEmail, name, profileUrl);
                            Toast.makeText(AuthActivity.this, "Welcome back, " + name + "!", Toast.LENGTH_SHORT).show();
                            syncUserToDatabase(userId, name, profileUrl, authResponse.accessToken);
                        } else {
                            setAuthLoadingState(false, btnLogin, "", "Sign In");
                            String errorMsg = parseError(response);
                            Toast.makeText(AuthActivity.this, errorMsg, Toast.LENGTH_LONG).show();
                        }
                    }

                    @Override
                    public void onFailure(@NonNull Call<AuthModels.AuthResponse> call, @NonNull Throwable t) {
                        setAuthLoadingState(false, btnLogin, "", "Sign In");
                        Toast.makeText(AuthActivity.this, "Error: " + t.getLocalizedMessage(), Toast.LENGTH_LONG).show();
                    }
                });
    }

    private boolean isResetPasswordIntent(Intent intent) {
        if (intent == null) return false;
        Uri data = intent.getData();
        if (data == null) return false;

        String scheme = data.getScheme();
        String host = data.getHost();

        return "com.amstudio.upmart".equalsIgnoreCase(scheme) && "reset-password".equalsIgnoreCase(host);
    }

    private void handleResetPasswordDeepLink(Intent intent) {
        if (intent == null) return;
        Uri uri = intent.getData();
        if (uri == null) return;

        Map<String, String> params = parseUriParameters(uri);

        String error = params.get("error");
        String errorDesc = params.get("error_description");
        String errorCode = params.get("error_code");

        if (error != null || errorDesc != null || errorCode != null) {
            String userMsg = "Reset link is invalid.";
            if (errorDesc != null && !errorDesc.isEmpty()) {
                String lower = errorDesc.toLowerCase();
                if (lower.contains("expired")) {
                    userMsg = "Reset link expired. Please request a new one.";
                } else if (lower.contains("invalid")) {
                    userMsg = "Reset link is invalid.";
                } else {
                    userMsg = errorDesc;
                }
            } else if (errorCode != null && errorCode.toLowerCase().contains("expired")) {
                userMsg = "Reset link expired. Please request a new one.";
            }
            Toast.makeText(this, userMsg, Toast.LENGTH_LONG).show();
            showLogin();
            return;
        }

        String accessToken = params.get("access_token");
        String tokenHash = params.get("token_hash");
        String code = params.get("code");

        if (accessToken != null && !accessToken.isEmpty()) {
            showSetNewPasswordDialog(accessToken);
        } else if (tokenHash != null && !tokenHash.isEmpty()) {
            verifyTokenHashAndSetPassword(tokenHash);
        } else if (code != null && !code.isEmpty()) {
            verifyCodeAndSetPassword(code);
        } else {
            Toast.makeText(this, "Reset link is invalid.", Toast.LENGTH_LONG).show();
            showLogin();
        }
    }

    private Map<String, String> parseUriParameters(Uri uri) {
        Map<String, String> params = new HashMap<>();
        if (uri == null) return params;

        if (uri.isHierarchical()) {
            try {
                for (String paramName : uri.getQueryParameterNames()) {
                    String val = uri.getQueryParameter(paramName);
                    if (val != null) {
                        params.put(paramName, val);
                    }
                }
            } catch (Exception ignored) {}
        }

        String fragment = uri.getFragment();
        if (fragment != null && !fragment.isEmpty()) {
            String[] pairs = fragment.split("&");
            for (String pair : pairs) {
                String[] keyValue = pair.split("=", 2);
                if (keyValue.length == 2) {
                    try {
                        String key = URLDecoder.decode(keyValue[0], "UTF-8");
                        String value = URLDecoder.decode(keyValue[1], "UTF-8");
                        params.put(key, value);
                    } catch (Exception e) {
                        params.put(keyValue[0], keyValue[1]);
                    }
                }
            }
        }

        return params;
    }

    private void showSetNewPasswordDialog(String userAccessToken) {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("Reset Password");
        builder.setCancelable(false);

        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        int padding = (int) (20 * getResources().getDisplayMetrics().density);
        container.setPadding(padding, padding / 2, padding, 0);

        TextView tvInstructions = new TextView(this);
        tvInstructions.setText("Please enter your new password below.");
        tvInstructions.setTextSize(14);
        tvInstructions.setPadding(0, 0, 0, (int) (12 * getResources().getDisplayMetrics().density));
        container.addView(tvInstructions);

        final EditText etNewPassword = new EditText(this);
        etNewPassword.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        etNewPassword.setHint("New password");
        container.addView(etNewPassword);

        final EditText etConfirmPassword = new EditText(this);
        etConfirmPassword.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        etConfirmPassword.setHint("Confirm password");
        container.addView(etConfirmPassword);

        builder.setView(container);

        builder.setPositiveButton("Update Password", null);
        builder.setNegativeButton("Cancel", (dialog, which) -> {
            dialog.dismiss();
            showLogin();
        });

        AlertDialog dialog = builder.create();
        dialog.show();

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String newPass = etNewPassword.getText().toString().trim();
            String confirmPass = etConfirmPassword.getText().toString().trim();

            if (newPass.isEmpty()) {
                etNewPassword.setError("Password is required");
                etNewPassword.requestFocus();
                Toast.makeText(AuthActivity.this, "Please enter a new password", Toast.LENGTH_SHORT).show();
                return;
            }

            if (newPass.length() < 6) {
                etNewPassword.setError("Password must be at least 6 characters");
                etNewPassword.requestFocus();
                Toast.makeText(AuthActivity.this, "Password must be at least 6 characters", Toast.LENGTH_SHORT).show();
                return;
            }

            if (confirmPass.isEmpty()) {
                etConfirmPassword.setError("Please confirm your password");
                etConfirmPassword.requestFocus();
                Toast.makeText(AuthActivity.this, "Please confirm your password", Toast.LENGTH_SHORT).show();
                return;
            }

            if (!newPass.equals(confirmPass)) {
                etConfirmPassword.setError("Passwords do not match");
                etConfirmPassword.requestFocus();
                Toast.makeText(AuthActivity.this, "Passwords do not match.", Toast.LENGTH_SHORT).show();
                return;
            }

            dialog.dismiss();
            updateUserPassword(userAccessToken, newPass);
        });
    }

    private void verifyTokenHashAndSetPassword(String tokenHash) {
        showLoadingDialog("Verifying reset link...");
        String authHeader = "Bearer " + SupabaseClient.SUPABASE_ANON_KEY;
        AuthModels.VerifyTokenHashRequest request = new AuthModels.VerifyTokenHashRequest(tokenHash);

        SupabaseClient.getAuthService().verifyTokenHash(SupabaseClient.SUPABASE_ANON_KEY, authHeader, request)
                .enqueue(new Callback<AuthModels.AuthResponse>() {
                    @Override
                    public void onResponse(@NonNull Call<AuthModels.AuthResponse> call, @NonNull Response<AuthModels.AuthResponse> response) {
                        hideLoadingDialog();
                        if (response.isSuccessful() && response.body() != null && response.body().accessToken != null) {
                            showSetNewPasswordDialog(response.body().accessToken);
                        } else {
                            String errorMsg = parseGeneralError(response);
                            Toast.makeText(AuthActivity.this, "Reset link is invalid: " + errorMsg, Toast.LENGTH_LONG).show();
                            showLogin();
                        }
                    }

                    @Override
                    public void onFailure(@NonNull Call<AuthModels.AuthResponse> call, @NonNull Throwable t) {
                        hideLoadingDialog();
                        Toast.makeText(AuthActivity.this, "Unable to connect to server. Please try again.", Toast.LENGTH_SHORT).show();
                        showLogin();
                    }
                });
    }

    private void verifyCodeAndSetPassword(String code) {
        showLoadingDialog("Verifying reset code...");
        String authHeader = "Bearer " + SupabaseClient.SUPABASE_ANON_KEY;
        AuthModels.VerifyRequest verifyRequest = new AuthModels.VerifyRequest("", code);

        SupabaseClient.getAuthService().verifyOtp(SupabaseClient.SUPABASE_ANON_KEY, authHeader, verifyRequest)
                .enqueue(new Callback<AuthModels.AuthResponse>() {
                    @Override
                    public void onResponse(@NonNull Call<AuthModels.AuthResponse> call, @NonNull Response<AuthModels.AuthResponse> response) {
                        hideLoadingDialog();
                        if (response.isSuccessful() && response.body() != null && response.body().accessToken != null) {
                            showSetNewPasswordDialog(response.body().accessToken);
                        } else {
                            String errorMsg = parseGeneralError(response);
                            Toast.makeText(AuthActivity.this, "Reset link is invalid: " + errorMsg, Toast.LENGTH_LONG).show();
                            showLogin();
                        }
                    }

                    @Override
                    public void onFailure(@NonNull Call<AuthModels.AuthResponse> call, @NonNull Throwable t) {
                        hideLoadingDialog();
                        Toast.makeText(AuthActivity.this, "Unable to connect to server. Please try again.", Toast.LENGTH_SHORT).show();
                        showLogin();
                    }
                });
    }

    private void handleForgotPassword() {
        String email = etLoginEmail.getText().toString().trim();

        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("Forgot Password");

        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        input.setHint("Enter your registered email");
        input.setText(email);

        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        params.setMargins(48, 20, 48, 0);
        input.setLayoutParams(params);
        container.addView(input);

        builder.setView(container);

        builder.setPositiveButton("Send Reset Link", (dialog, which) -> {
            String resetEmail = input.getText().toString().trim();
            if (resetEmail.isEmpty()) {
                Toast.makeText(this, "Please enter your email address", Toast.LENGTH_SHORT).show();
                return;
            }
            if (!Patterns.EMAIL_ADDRESS.matcher(resetEmail).matches()) {
                Toast.makeText(this, "Please enter a valid email address", Toast.LENGTH_SHORT).show();
                return;
            }
            sendResetPasswordEmail(resetEmail);
        });
        builder.setNeutralButton("Enter Code", (dialog, which) -> {
            String resetEmail = input.getText().toString().trim();
            showResetPasswordOtpDialog(resetEmail);
        });
        builder.setNegativeButton("Cancel", (dialog, which) -> dialog.cancel());

        builder.show();
    }

    private void sendResetPasswordEmail(String email) {
        showLoadingDialog("Sending reset link...");
        String authHeader = "Bearer " + SupabaseClient.SUPABASE_ANON_KEY;
        String redirectTo = "com.amstudio.upmart://reset-password";
        AuthModels.RecoverRequest request = new AuthModels.RecoverRequest(email, redirectTo);

        SupabaseClient.getAuthService().recover(SupabaseClient.SUPABASE_ANON_KEY, authHeader, redirectTo, request)
                .enqueue(new Callback<ResponseBody>() {
                    @Override
                    public void onResponse(@NonNull Call<ResponseBody> call, @NonNull Response<ResponseBody> response) {
                        hideLoadingDialog();
                        if (response.isSuccessful()) {
                            Toast.makeText(AuthActivity.this, "Reset link sent to your email.", Toast.LENGTH_LONG).show();
                        } else {
                            String errorMsg = parseGeneralError(response);
                            Toast.makeText(AuthActivity.this, "Failed: " + errorMsg, Toast.LENGTH_LONG).show();
                        }
                    }

                    @Override
                    public void onFailure(@NonNull Call<ResponseBody> call, @NonNull Throwable t) {
                        hideLoadingDialog();
                        Toast.makeText(AuthActivity.this, "Unable to connect to server. Please try again.", Toast.LENGTH_SHORT).show();
                    }
                });
    }

    private void showResetPasswordOtpDialog(String email) {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("Verify Code & Set Password");

        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        int padding = (int) (16 * getResources().getDisplayMetrics().density);
        container.setPadding(padding, padding / 2, padding, 0);

        final EditText etEmailInput = new EditText(this);
        etEmailInput.setInputType(InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        etEmailInput.setHint("Email address");
        etEmailInput.setText(email);
        container.addView(etEmailInput);

        final EditText etOtpInput = new EditText(this);
        etOtpInput.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        etOtpInput.setHint("Enter 6-digit OTP / Code");
        container.addView(etOtpInput);

        final EditText etNewPassword = new EditText(this);
        etNewPassword.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        etNewPassword.setHint("Enter new password");
        container.addView(etNewPassword);

        final EditText etConfirmPassword = new EditText(this);
        etConfirmPassword.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        etConfirmPassword.setHint("Confirm new password");
        container.addView(etConfirmPassword);

        builder.setView(container);

        builder.setPositiveButton("Reset Password", (dialog, which) -> {
            String userEmail = etEmailInput.getText().toString().trim();
            String code = etOtpInput.getText().toString().trim();
            String newPass = etNewPassword.getText().toString().trim();
            String confirmPass = etConfirmPassword.getText().toString().trim();

            if (userEmail.isEmpty() || !Patterns.EMAIL_ADDRESS.matcher(userEmail).matches()) {
                Toast.makeText(this, "Please enter a valid email address", Toast.LENGTH_SHORT).show();
                return;
            }
            if (code.isEmpty()) {
                Toast.makeText(this, "Please enter the OTP / reset code", Toast.LENGTH_SHORT).show();
                return;
            }
            if (newPass.length() < 6) {
                Toast.makeText(this, "Password must be at least 6 characters", Toast.LENGTH_SHORT).show();
                return;
            }
            if (!newPass.equals(confirmPass)) {
                Toast.makeText(this, "Passwords do not match.", Toast.LENGTH_SHORT).show();
                return;
            }

            verifyResetCodeAndSetPassword(userEmail, code, newPass);
        });

        builder.setNegativeButton("Cancel", (dialog, which) -> dialog.cancel());
        builder.show();
    }

    private void verifyResetCodeAndSetPassword(String email, String code, String newPassword) {
        showLoadingDialog("Verifying reset code...");
        String authHeader = "Bearer " + SupabaseClient.SUPABASE_ANON_KEY;
        AuthModels.VerifyRequest verifyRequest = new AuthModels.VerifyRequest(email, code);

        SupabaseClient.getAuthService().verifyOtp(SupabaseClient.SUPABASE_ANON_KEY, authHeader, verifyRequest)
                .enqueue(new Callback<AuthModels.AuthResponse>() {
                    @Override
                    public void onResponse(@NonNull Call<AuthModels.AuthResponse> call, @NonNull Response<AuthModels.AuthResponse> response) {
                        if (response.isSuccessful() && response.body() != null && response.body().accessToken != null) {
                            String userAccessToken = response.body().accessToken;
                            updateLoadingMessage("Updating password...");
                            updateUserPassword(userAccessToken, newPassword);
                        } else {
                            hideLoadingDialog();
                            String errorMsg = parseGeneralError(response);
                            Toast.makeText(AuthActivity.this, "Invalid code: " + errorMsg, Toast.LENGTH_LONG).show();
                        }
                    }

                    @Override
                    public void onFailure(@NonNull Call<AuthModels.AuthResponse> call, @NonNull Throwable t) {
                        hideLoadingDialog();
                        Toast.makeText(AuthActivity.this, "Unable to connect to server. Please try again.", Toast.LENGTH_SHORT).show();
                    }
                });
    }

    private void updateUserPassword(String userAccessToken, String newPassword) {
        showLoadingDialog("Updating password...");
        String authHeader = "Bearer " + userAccessToken;
        AuthModels.UpdateUserRequest updateRequest = new AuthModels.UpdateUserRequest(newPassword);

        SupabaseClient.getAuthService().updateUser(SupabaseClient.SUPABASE_ANON_KEY, authHeader, updateRequest)
                .enqueue(new Callback<AuthModels.AuthResponse>() {
                    @Override
                    public void onResponse(@NonNull Call<AuthModels.AuthResponse> call, @NonNull Response<AuthModels.AuthResponse> response) {
                        hideLoadingDialog();
                        if (response.isSuccessful()) {
                            Toast.makeText(AuthActivity.this, "Password updated successfully.", Toast.LENGTH_LONG).show();
                            if (etLoginPassword != null) {
                                etLoginPassword.setText("");
                            }
                            showLogin();
                        } else {
                            String errorMsg = parseGeneralError(response);
                            Toast.makeText(AuthActivity.this, "Failed to update password: " + errorMsg, Toast.LENGTH_LONG).show();
                        }
                    }

                    @Override
                    public void onFailure(@NonNull Call<AuthModels.AuthResponse> call, @NonNull Throwable t) {
                        hideLoadingDialog();
                        Toast.makeText(AuthActivity.this, "Unable to connect to server. Please try again.", Toast.LENGTH_SHORT).show();
                    }
                });
    }

    private void handleRegister() {
        String name = etRegName.getText().toString().trim();
        String email = etRegEmail.getText().toString().trim();
        String password = etRegPassword.getText().toString().trim();
        String confirm = etRegConfirm.getText().toString().trim();

        if (name.isEmpty()) {
            etRegName.setError("Full name is required");
            etRegName.requestFocus();
            Toast.makeText(this, "Please enter your full name", Toast.LENGTH_SHORT).show();
            return;
        }

        if (email.isEmpty()) {
            etRegEmail.setError("Email is required");
            etRegEmail.requestFocus();
            Toast.makeText(this, "Please enter your email address", Toast.LENGTH_SHORT).show();
            return;
        }

        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            etRegEmail.setError("Please enter a valid email address");
            etRegEmail.requestFocus();
            Toast.makeText(this, "Please enter a valid email address", Toast.LENGTH_SHORT).show();
            return;
        }

        if (password.isEmpty()) {
            etRegPassword.setError("Password is required");
            etRegPassword.requestFocus();
            Toast.makeText(this, "Please enter your password", Toast.LENGTH_SHORT).show();
            return;
        }

        if (password.length() < 6) {
            etRegPassword.setError("Password must be at least 6 characters");
            etRegPassword.requestFocus();
            Toast.makeText(this, "Password must be at least 6 characters long", Toast.LENGTH_SHORT).show();
            return;
        }

        if (confirm.isEmpty()) {
            etRegConfirm.setError("Please confirm your password");
            etRegConfirm.requestFocus();
            Toast.makeText(this, "Please confirm your password", Toast.LENGTH_SHORT).show();
            return;
        }

        if (!password.equals(confirm)) {
            etRegConfirm.setError("Passwords do not match");
            etRegConfirm.requestFocus();
            Toast.makeText(this, "Passwords do not match. Please re-enter.", Toast.LENGTH_SHORT).show();
            return;
        }

        if (!cbTerms.isChecked()) {
            Toast.makeText(this, "Please accept the Terms & Conditions to proceed", Toast.LENGTH_SHORT).show();
            return;
        }

        setAuthLoadingState(true, btnRegister, "Creating account...", "Create Account");
        String authHeader = "Bearer " + SupabaseClient.SUPABASE_ANON_KEY;
        AuthModels.SignUpRequest request = new AuthModels.SignUpRequest(email, password, name);
        SupabaseClient.getAuthService().signUp(SupabaseClient.SUPABASE_ANON_KEY, authHeader, request)
                .enqueue(new Callback<AuthModels.AuthResponse>() {
                    @Override
                    public void onResponse(@NonNull Call<AuthModels.AuthResponse> call, @NonNull Response<AuthModels.AuthResponse> response) {
                        if (response.isSuccessful() && response.body() != null) {
                            AuthModels.AuthResponse authResponse = response.body();

                            if (authResponse.accessToken != null) {
                                String userName = name;
                                String userEmail = email;
                                String userId = "";
                                String profileUrl = "";
                                if (authResponse.user != null) {
                                    userId = authResponse.user.id != null ? authResponse.user.id : "";
                                    if (authResponse.user.email != null && !authResponse.user.email.isEmpty()) {
                                        userEmail = authResponse.user.email;
                                    }
                                    if (authResponse.user.userMetadata != null) {
                                        String metaName = authResponse.user.userMetadata.getDisplayName();
                                        if (!metaName.equals("User")) {
                                            userName = metaName;
                                        }
                                        profileUrl = authResponse.user.userMetadata.getDisplayAvatar();
                                    }
                                }

                                sessionManager.saveSession(authResponse.accessToken, authResponse.refreshToken, userId, userEmail, userName, profileUrl);
                                syncUserToDatabase(userId, userName, profileUrl, authResponse.accessToken);
                                Toast.makeText(AuthActivity.this, "Welcome! Account created successfully.", Toast.LENGTH_SHORT).show();
                            } else {
                                setAuthLoadingState(false, btnRegister, "", "Create Account");
                                Toast.makeText(AuthActivity.this, "Account created! Please verify the confirmation link sent to your email before logging in.", Toast.LENGTH_LONG).show();
                                showLogin();
                            }
                        } else {
                            setAuthLoadingState(false, btnRegister, "", "Create Account");
                            String errorMsg = parseError(response);
                            Toast.makeText(AuthActivity.this, errorMsg, Toast.LENGTH_LONG).show();
                        }
                    }

                    @Override
                    public void onFailure(@NonNull Call<AuthModels.AuthResponse> call, @NonNull Throwable t) {
                        setAuthLoadingState(false, btnRegister, "", "Create Account");
                        Toast.makeText(AuthActivity.this, "Error: " + t.getLocalizedMessage(), Toast.LENGTH_LONG).show();
                    }
                });
    }

    private void showLoadingDialog(String message) {
        if (loadingDialog == null) {
            View view = getLayoutInflater().inflate(R.layout.dialog_loading, null);
            loadingDialog = new AlertDialog.Builder(this)
                    .setView(view)
                    .setCancelable(false)
                    .create();
            if (loadingDialog.getWindow() != null) {
                loadingDialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            }
        }

        TextView tvMessage = loadingDialog.findViewById(R.id.tv_loading_message);
        if (tvMessage != null) tvMessage.setText(message);

        if (!loadingDialog.isShowing() && !isFinishing()) {
            loadingDialog.show();
        }
    }

    private void updateLoadingMessage(String message) {
        if (loadingDialog != null && loadingDialog.isShowing()) {
            TextView tvMessage = loadingDialog.findViewById(R.id.tv_loading_message);
            if (tvMessage != null) tvMessage.setText(message);
        }
    }

    private void hideLoadingDialog() {
        if (loadingDialog != null && loadingDialog.isShowing()) {
            loadingDialog.dismiss();
        }
    }

    private void setupSpannables() {
        // Footer Login
        setupClickableFooter(tvFooterLogin, "Don't have an account? Create Account", "Create Account", this::showRegister);

        // Footer Register
        setupClickableFooter(tvFooterRegister, "Already have an account? Sign In", "Sign In", this::showLogin);

        // Login Page Terms Notice
        String loginTermsText = "By logging in, you agree to our Terms & Conditions and Privacy Policy";
        SpannableString ssLoginTerms = new SpannableString(loginTermsText);
        setLinkSpan(ssLoginTerms, "Terms & Conditions", termsUrl);
        setLinkSpan(ssLoginTerms, "Privacy Policy", privacyUrl);
        tvLoginTerms.setText(ssLoginTerms);
        tvLoginTerms.setMovementMethod(LinkMovementMethod.getInstance());
        tvLoginTerms.setHighlightColor(Color.TRANSPARENT);

        // Register Page Checkbox Terms
        String regTermsText = "I agree to the Terms & Conditions and Privacy Policy";
        SpannableString ssRegTerms = new SpannableString(regTermsText);
        setLinkSpan(ssRegTerms, "Terms & Conditions", termsUrl);
        setLinkSpan(ssRegTerms, "Privacy Policy", privacyUrl);
        cbTerms.setText(ssRegTerms);
        cbTerms.setMovementMethod(LinkMovementMethod.getInstance());
    }

    private void setupClickableFooter(TextView textView, String fullText, String clickablePart, Runnable action) {
        SpannableString ss = new SpannableString(fullText);
        int start = fullText.indexOf(clickablePart);
        if (start == -1) return;
        int end = start + clickablePart.length();

        ClickableSpan clickableSpan = new ClickableSpan() {
            @Override
            public void onClick(@NonNull View widget) {
                action.run();
            }
            @Override
            public void updateDrawState(@NonNull TextPaint ds) {
                super.updateDrawState(ds);
                ds.setUnderlineText(false);
                ds.setFakeBoldText(true);
            }
        };

        ss.setSpan(clickableSpan, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        ss.setSpan(new ForegroundColorSpan(getColor(R.color.brand_red)), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        textView.setText(ss);
        textView.setMovementMethod(LinkMovementMethod.getInstance());
        textView.setHighlightColor(Color.TRANSPARENT);
    }

    private void setLinkSpan(SpannableString ss, String linkText, String url) {
        int start = ss.toString().indexOf(linkText);
        if (start == -1) return;
        int end = start + linkText.length();

        ClickableSpan clickableSpan = new ClickableSpan() {
            @Override
            public void onClick(@NonNull View widget) {
                if (url != null && !url.trim().isEmpty() && !"null".equalsIgnoreCase(url.trim())) {
                    try {
                        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url.trim()));
                        startActivity(intent);
                        return;
                    } catch (Exception ignored) {
                    }
                }
                String msg = "Privacy Policy".equals(linkText)
                        ? "UP Mart only collects account and delivery information required to process and deliver your orders safely. Contact: support@upmart.com."
                        : "By creating an account or signing in to UP Mart, you agree to provide accurate delivery information and follow our order and replacement terms. Contact: support@upmart.com.";
                new AlertDialog.Builder(AuthActivity.this)
                        .setTitle(linkText)
                        .setMessage(msg)
                        .setPositiveButton("OK", null)
                        .show();
            }
            @Override
            public void updateDrawState(@NonNull TextPaint ds) {
                super.updateDrawState(ds);
                ds.setUnderlineText(false);
                ds.setColor(getColor(R.color.brand_red));
                ds.setFakeBoldText(true);
            }
        };
        ss.setSpan(clickableSpan, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private void showLogin() {
        if (loginContainer.getVisibility() == View.VISIBLE) return;

        applyTransition(Gravity.START);

        tvTitle.setText("Welcome Back");
        tvSubtitle.setText("Sign in to shop groceries,\nelectronics & daily essentials");

        loginContainer.setVisibility(View.VISIBLE);
        registerContainer.setVisibility(View.GONE);
        if (tvFooterLogin != null) tvFooterLogin.setVisibility(View.VISIBLE);
        if (tvFooterRegister != null) tvFooterRegister.setVisibility(View.GONE);
        updateAuthTabs(true);
    }

    private void showRegister() {
        if (registerContainer.getVisibility() == View.VISIBLE) return;

        applyTransition(Gravity.END);

        tvTitle.setText("Create Account");
        tvSubtitle.setText("Join UP Mart for fast local\ndelivery & exclusive deals");

        loginContainer.setVisibility(View.GONE);
        registerContainer.setVisibility(View.VISIBLE);
        if (tvFooterLogin != null) tvFooterLogin.setVisibility(View.GONE);
        if (tvFooterRegister != null) tvFooterRegister.setVisibility(View.VISIBLE);
        updateAuthTabs(false);
    }

    private void updateAuthTabs(boolean isLoginSelected) {
        if (tabLogin == null || tabRegister == null) return;
        float selectedElevation = getResources().getDisplayMetrics().density;
        int selectedColor = ContextCompat.getColor(this, R.color.brand_red);
        int unselectedColor = ContextCompat.getColor(this, R.color.text_subtitle);

        if (isLoginSelected) {
            tabLogin.setBackgroundResource(R.drawable.bg_auth_tab_selected);
            tabLogin.setTextColor(selectedColor);
            tabLogin.setElevation(selectedElevation);

            tabRegister.setBackgroundColor(Color.TRANSPARENT);
            tabRegister.setTextColor(unselectedColor);
            tabRegister.setElevation(0f);
        } else {
            tabRegister.setBackgroundResource(R.drawable.bg_auth_tab_selected);
            tabRegister.setTextColor(selectedColor);
            tabRegister.setElevation(selectedElevation);

            tabLogin.setBackgroundColor(Color.TRANSPARENT);
            tabLogin.setTextColor(unselectedColor);
            tabLogin.setElevation(0f);
        }
    }

    private void applyTransition(int gravity) {
        TransitionSet transition = new TransitionSet();
        transition.addTransition(new Fade());
        transition.addTransition(new Slide(gravity));
        transition.setDuration(250);
        TransitionManager.beginDelayedTransition(findViewById(android.R.id.content), transition);
    }



    private String parseError(Response<AuthModels.AuthResponse> response) {
        return parseGeneralError(response);
    }

    private String parseGeneralError(Response<?> response) {
        try {
            if (response.errorBody() != null) {
                String errorJson = response.errorBody().string();
                if (errorJson != null && !errorJson.trim().isEmpty()) {
                    AuthModels.AuthResponse errorResponse = new Gson().fromJson(errorJson, AuthModels.AuthResponse.class);
                    if (errorResponse != null) {
                        String desc = errorResponse.errorDescription != null ? errorResponse.errorDescription : errorResponse.error;
                        if (desc == null || desc.isEmpty()) {
                            desc = errorResponse.msg != null ? errorResponse.msg : errorResponse.message;
                        }
                        if (desc != null && !desc.isEmpty()) {
                            String lower = desc.toLowerCase();
                            if (lower.contains("user_already_exists") || lower.contains("already registered") || lower.contains("already exists")) {
                                return "Account already exists with this email. Please login.";
                            }
                            if (lower.contains("invalid login credentials") || lower.contains("invalid_grant")) {
                                return "Incorrect email or password. Please try again.";
                            }
                            if (lower.contains("email not confirmed")) {
                                return "Please verify your email link first (check inbox/spam) before logging in.";
                            }
                            if (lower.contains("password should be at least")) {
                                return "Password must be at least 6 characters long.";
                            }
                            if (lower.contains("rate limit")) {
                                return "Too many requests. Please wait a few moments and try again.";
                            }
                            return desc;
                        }
                    }
                    return errorJson;
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        if (response.code() == 400 || response.code() == 401) {
            return "Invalid request or credentials. Please check your details.";
        }
        return "Server error (" + response.code() + "). Please try again.";
    }
}

