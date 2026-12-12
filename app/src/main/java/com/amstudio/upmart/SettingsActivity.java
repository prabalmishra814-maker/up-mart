package com.amstudio.upmart;

import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;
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
            setupRow(rowAboutApp, "About App", "Know more about UP Mart", R.drawable.ic_info, R.color.divider_color, R.color.text_subtitle);
            rowAboutApp.setOnClickListener(v -> openUrlOrToast(aboutUrl));
        }

        View rowTerms = findViewById(R.id.row_terms);
        if (rowTerms != null) {
            setupRow(rowTerms, "Terms & Conditions", "Read our terms and conditions", R.drawable.ic_description, R.color.cat_electronics_bg, R.color.accent_blue);
            rowTerms.setOnClickListener(v -> openUrlOrToast(termsUrl));
        }

        View rowPrivacy = findViewById(R.id.row_privacy_policy);
        if (rowPrivacy != null) {
            setupRow(rowPrivacy, "Privacy Policy", "Read our privacy policy", R.drawable.ic_privacy, R.color.cat_men_bg, R.color.status_delivered);
            rowPrivacy.setOnClickListener(v -> openUrlOrToast(privacyUrl));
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

    private void openUrlOrToast(String url) {
        if (url != null && !url.isEmpty() && !"null".equals(url)) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
            } catch (Exception e) {
                Toast.makeText(this, "Unable to open link", Toast.LENGTH_SHORT).show();
            }
        } else {
            Toast.makeText(this, "URL not available", Toast.LENGTH_SHORT).show();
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
                if (isFinishing() || isDestroyed()) return;
                if (response.isSuccessful() && response.body() != null && !response.body().isEmpty()) {
                    Map<String, Object> config = response.body().get(0);
                    if (config.containsKey("about_url")) aboutUrl = String.valueOf(config.get("about_url"));
                    if (config.containsKey("terms_conditions_url")) termsUrl = String.valueOf(config.get("terms_conditions_url"));
                    if (config.containsKey("privacy_policy_url")) privacyUrl = String.valueOf(config.get("privacy_policy_url"));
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
