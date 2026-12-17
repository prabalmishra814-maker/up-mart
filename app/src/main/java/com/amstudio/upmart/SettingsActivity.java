package com.amstudio.upmart;

import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import com.amstudio.upmart.api.SessionManager;
import com.amstudio.upmart.api.SupabaseClient;
import com.amstudio.upmart.utils.DataCache;
import com.google.firebase.auth.FirebaseAuth;
import java.util.List;
import java.util.Map;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class SettingsActivity extends AppCompatActivity {

    private String aboutUrl = "";
    private String termsUrl = "";
    private String privacyUrl = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(
                this,
                SystemBarStyle.dark(Color.TRANSPARENT),
                SystemBarStyle.light(Color.WHITE, Color.WHITE)
        );
        setContentView(R.layout.activity_settings);
        setupRedStatusBar();

        SessionManager sessionManager = new SessionManager(this);

        View btnBack = findViewById(R.id.btn_back);
        if (btnBack != null) {
            btnBack.setOnClickListener(v -> finish());
        }

        // About & Legal
        View rowAboutApp = findViewById(R.id.row_about_app);
        if (rowAboutApp != null) {
            setupRow(rowAboutApp, "About App", "Know more about UP Mart", R.drawable.ic_info, R.color.brand_red_light, R.color.brand_red);
            rowAboutApp.setOnClickListener(v -> openUrlOrFallback(
                    aboutUrl,
                    "About UP Mart",
                    "UP Mart is your fast local shopping companion by AM Studio for groceries, snacks, daily essentials, and more.\n\n• Fast local delivery\n• Fresh products & transparent pricing\n• Support: support@upmart.com"
            ));
        }

        View rowTerms = findViewById(R.id.row_terms);
        if (rowTerms != null) {
            setupRow(rowTerms, "Terms & Conditions", "Read our terms and conditions", R.drawable.ic_description, R.color.brand_red_light, R.color.brand_red);
            rowTerms.setOnClickListener(v -> openUrlOrFallback(
                    termsUrl,
                    "Terms & Conditions",
                    "By using UP Mart, you agree to provide accurate delivery details, pay applicable order and delivery charges, and follow our 7-day replacement/cancellation policies for eligible items.\n\nFor assistance, contact support@upmart.com."
            ));
        }

        View rowPrivacy = findViewById(R.id.row_privacy_policy);
        if (rowPrivacy != null) {
            setupRow(rowPrivacy, "Privacy Policy", "Read our privacy policy", R.drawable.ic_privacy, R.color.cat_men_bg, R.color.status_delivered);
            rowPrivacy.setOnClickListener(v -> openUrlOrFallback(
                    privacyUrl,
                    "Privacy Policy",
                    "UP Mart respects your privacy. We only collect account details (name, email, phone) and delivery location/address needed to fulfill your orders and keep your account secure.\n\nWe never sell your personal data. Questions: support@upmart.com."
            ));
        }

        TextView tvAppVersion = findViewById(R.id.tv_app_version);
        if (tvAppVersion != null) {
            try {
                String versionName = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
                if (versionName != null && !versionName.isEmpty()) {
                    tvAppVersion.setText(getString(R.string.app_version_format, versionName));
                }
            } catch (Exception ignored) {
            }
        }

        // Logout
        View btnLogout = findViewById(R.id.btn_logout);
        if (btnLogout != null) {
            btnLogout.setOnClickListener(v -> showLogoutDialog(sessionManager));
        }

        fetchAppConfig();
    }

    private void setupRedStatusBar() {
        int red = ContextCompat.getColor(this, R.color.brand_red);
        View statusBarBg = findViewById(R.id.status_bar_bg);
        View root = findViewById(R.id.settings_root);
        if (root != null) {
            ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
                Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
                if (statusBarBg != null) {
                    ViewGroup.LayoutParams params = statusBarBg.getLayoutParams();
                    params.height = systemBars.top;
                    statusBarBg.setLayoutParams(params);
                }
                v.setPadding(systemBars.left, 0, systemBars.right, systemBars.bottom);
                return WindowInsetsCompat.CONSUMED;
            });
        }
        if (getWindow() != null) {
            getWindow().setStatusBarColor(red);
            getWindow().setNavigationBarColor(Color.WHITE);
            WindowInsetsControllerCompat controller =
                    new WindowInsetsControllerCompat(getWindow(), getWindow().getDecorView());
            controller.setAppearanceLightStatusBars(false);
            controller.setAppearanceLightNavigationBars(true);
        }
    }

    private void openUrlOrFallback(String url, String fallbackTitle, String fallbackMessage) {
        if (url != null && !url.trim().isEmpty() && !"null".equalsIgnoreCase(url.trim())) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url.trim())));
                return;
            } catch (Exception ignored) {
            }
        }
        new AlertDialog.Builder(this)
                .setTitle(fallbackTitle)
                .setMessage(fallbackMessage)
                .setPositiveButton("OK", null)
                .show();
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
                if (isFinishing() || isDestroyed()) return;
                if (response.isSuccessful() && response.body() != null && !response.body().isEmpty()) {
                    Map<String, Object> config = response.body().get(0);
                    if (config.get("about_url") != null) {
                        String val = String.valueOf(config.get("about_url")).trim();
                        if (!val.isEmpty() && !"null".equalsIgnoreCase(val)) aboutUrl = val;
                    }
                    if (config.get("terms_conditions_url") != null) {
                        String val = String.valueOf(config.get("terms_conditions_url")).trim();
                        if (!val.isEmpty() && !"null".equalsIgnoreCase(val)) termsUrl = val;
                    }
                    if (config.get("privacy_policy_url") != null) {
                        String val = String.valueOf(config.get("privacy_policy_url")).trim();
                        if (!val.isEmpty() && !"null".equalsIgnoreCase(val)) privacyUrl = val;
                    }
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<Map<String, Object>>> call, @NonNull Throwable t) {
                // Keep default values
            }
        });
    }

    private void showLogoutDialog(SessionManager sessionManager) {
        new AlertDialog.Builder(this)
                .setTitle("Log Out")
                .setMessage("Are you sure you want to log out?")
                .setPositiveButton("Log Out", (dialog, which) -> {
                    FirebaseAuth.getInstance().signOut();
                    sessionManager.logout();
                    DataCache.getInstance().clearAll();
                    Intent intent = new Intent(this, AuthActivity.class);
                    intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    startActivity(intent);
                    finish();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void setupRow(View view, String title, String subtitle, int iconRes, int bgTintRes, int iconTintRes) {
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
        ivIcon.setBackgroundTintList(ContextCompat.getColorStateList(this, bgTintRes));
        ivIcon.setImageTintList(ContextCompat.getColorStateList(this, iconTintRes));
    }
}
