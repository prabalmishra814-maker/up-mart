package com.amstudio.upmart;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import com.amstudio.upmart.utils.PriceUtils;
import com.amstudio.upmart.utils.StatusBarUtils;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;

public class SuccessActivity extends AppCompatActivity {

    private MediaPlayer confirmationPlayer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_success);
        StatusBarUtils.applyColoredStatusBar(this, R.id.success_root, R.id.status_bar_bg, Color.parseColor("#047857"));

        if (savedInstanceState == null) {
            playOrderConfirmationSound();
        }

        String orderId = getIntent().getStringExtra("order_id");
        if (orderId != null && !orderId.isEmpty()) {
            TextView tvOrderId = findViewById(R.id.tv_order_id);
            tvOrderId.setText(getString(R.string.order_id_label, orderId));

            View copyContainer = findViewById(R.id.layout_order_id_copy);
            if (copyContainer != null) {
                copyContainer.setOnClickListener(v -> {
                    ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    if (clipboard != null) {
                        clipboard.setPrimaryClip(ClipData.newPlainText("Order ID", orderId));
                        Toast.makeText(this, "Order ID copied: " + orderId, Toast.LENGTH_SHORT).show();
                    }
                });
            }
        }

        String deliveryOtp = getIntent().getStringExtra("delivery_otp");
        if (deliveryOtp != null && !deliveryOtp.trim().isEmpty()) {
            View otpLayout = findViewById(R.id.layout_success_otp);
            TextView tvOtp = findViewById(R.id.tv_success_otp);
            if (otpLayout != null && tvOtp != null) {
                tvOtp.setText("Delivery OTP: " + deliveryOtp.trim());
                otpLayout.setVisibility(View.VISIBLE);
            }
        }

        int finalAmount = getIntent().getIntExtra("final_amount", 0);
        String orderSummary = getIntent().getStringExtra("order_summary");
        String paymentMethod = getIntent().getStringExtra("payment_method");
        View receiptLayout = findViewById(R.id.layout_order_receipt);
        TextView tvReceiptSummary = findViewById(R.id.tv_receipt_summary);
        TextView tvReceiptAmount = findViewById(R.id.tv_receipt_amount);
        if (receiptLayout != null && finalAmount > 0) {
            receiptLayout.setVisibility(View.VISIBLE);
            if (tvReceiptSummary != null) {
                tvReceiptSummary.setText(orderSummary != null && !orderSummary.isEmpty() ? orderSummary : "Confirmed items");
            }
            if (tvReceiptAmount != null) {
                String method = (paymentMethod != null && !paymentMethod.isEmpty()) ? paymentMethod : "Cash on Delivery";
                tvReceiptAmount.setText(PriceUtils.formatPrice(finalAmount) + " • " + method);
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

    private void playOrderConfirmationSound() {
        releaseConfirmationSound();
        try {
            confirmationPlayer = MediaPlayer.create(this, R.raw.order_confirm_chime);
            if (confirmationPlayer != null) {
                confirmationPlayer.setOnCompletionListener(mp -> releaseConfirmationSound());
                confirmationPlayer.setOnErrorListener((mp, what, extra) -> {
                    releaseConfirmationSound();
                    return true;
                });
                confirmationPlayer.start();
            }
        } catch (Exception ignored) {
            releaseConfirmationSound();
        }
    }

    private void releaseConfirmationSound() {
        if (confirmationPlayer != null) {
            try {
                if (confirmationPlayer.isPlaying()) {
                    confirmationPlayer.stop();
                }
            } catch (Exception ignored) {}
            try {
                confirmationPlayer.release();
            } catch (Exception ignored) {}
            confirmationPlayer = null;
        }
    }

    @Override
    protected void onDestroy() {
        releaseConfirmationSound();
        super.onDestroy();
    }
}
