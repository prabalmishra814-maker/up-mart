package com.amstudio.upmart;

import android.content.Intent;
import android.os.Bundle;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import com.amstudio.upmart.utils.StatusBarUtils;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;

public class SuccessActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_success);
        StatusBarUtils.applyRedStatusBar(this, R.id.success_root, R.id.status_bar_bg);

        String orderId = getIntent().getStringExtra("order_id");
        if (orderId != null && !orderId.isEmpty()) {
            TextView tvOrderId = findViewById(R.id.tv_order_id);
            tvOrderId.setText(getString(R.string.order_id_label, orderId));
        }

        String deliveryOtp = getIntent().getStringExtra("delivery_otp");
        if (deliveryOtp != null && !deliveryOtp.trim().isEmpty()) {
            android.view.View otpLayout = findViewById(R.id.layout_success_otp);
            TextView tvOtp = findViewById(R.id.tv_success_otp);
            if (otpLayout != null && tvOtp != null) {
                tvOtp.setText("Delivery OTP: " + deliveryOtp.trim());
                otpLayout.setVisibility(android.view.View.VISIBLE);
            }
        }

        setEstimatedDelivery();

        findViewById(R.id.btn_go_home).setOnClickListener(v -> {
            Intent intent = new Intent(SuccessActivity.this, HomeActivity.class);
            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
        });

        findViewById(R.id.btn_view_orders).setOnClickListener(v -> {
            // Since MyOrdersFragment is inside HomeActivity, we tell HomeActivity to switch tab
            Intent intent = new Intent(SuccessActivity.this, HomeActivity.class);
            intent.putExtra("navigate_to", "orders");
            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
        });

        // Handle back press
        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                Intent intent = new Intent(SuccessActivity.this, HomeActivity.class);
                intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(intent);
                finish();
            }
        });
    }

    private void setEstimatedDelivery() {
        Calendar calendar = Calendar.getInstance();
        calendar.add(Calendar.HOUR_OF_DAY, 24);
        
        SimpleDateFormat sdf = new SimpleDateFormat("EEE, dd MMM", Locale.getDefault());
        SimpleDateFormat timeSdf = new SimpleDateFormat("hh:mm a", Locale.getDefault());
        
        String date = sdf.format(calendar.getTime());
        String time = timeSdf.format(calendar.getTime());
        
        TextView tvDelivery = findViewById(R.id.tv_delivery_date);
        tvDelivery.setText("By " + date + ", " + time);
    }
}

