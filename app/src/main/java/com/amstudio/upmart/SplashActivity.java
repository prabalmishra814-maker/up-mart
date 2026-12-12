package com.amstudio.upmart;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import androidx.appcompat.app.AppCompatActivity;

import com.amstudio.upmart.api.SessionManager;
import com.amstudio.upmart.api.SupabaseClient;
import com.amstudio.upmart.utils.StatusBarUtils;

public class SplashActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Check if app was opened via password reset deep link
        Intent launchIntent = getIntent();
        if (launchIntent != null && launchIntent.getData() != null) {
            Uri data = launchIntent.getData();
            if ("com.amstudio.upmart".equalsIgnoreCase(data.getScheme()) && "reset-password".equalsIgnoreCase(data.getHost())) {
                Intent authIntent = new Intent(this, AuthActivity.class);
                authIntent.setData(data);
                startActivity(authIntent);
                finish();
                return;
            }
        }
        setContentView(R.layout.activity_splash);
        StatusBarUtils.applyFullRedSplashBar(this, R.id.splash_root);

        // Initialize Supabase Client with Context for Authenticator
        SupabaseClient.init(this);

        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            SessionManager sessionManager = new SessionManager(SplashActivity.this);
            Intent intent = new Intent(
                    SplashActivity.this,
                    sessionManager.isLoggedIn() ? HomeActivity.class : AuthActivity.class
            );
            startActivity(intent);
            finish();
        }, 2000); // 2 seconds delay
    }
}
