package com.amstudio.upmart.chat.ui;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.view.animation.TranslateAnimation;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;
import com.amstudio.upmart.R;
import com.amstudio.upmart.api.SessionManager;
import com.amstudio.upmart.chat.security.HiddenChatLockManager;
import com.amstudio.upmart.chat.utils.HiddenChatThemeHelper;
import com.google.android.material.button.MaterialButton;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;

public class HiddenChatLockActivity extends AppCompatActivity {

    private HiddenChatLockManager lockManager;
    private LinearLayout containerDots;
    private TextView tvTitle, tvSubtitle, tvError;
    private View layoutKeypad;
    private MaterialButton btnBiometricOnly;
    private ImageButton btnKeyBiometric;

    private final List<View> dotViews = new ArrayList<>();
    private final StringBuilder currentInput = new StringBuilder();
    private int expectedPinLength = 4;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        HiddenChatThemeHelper.applyLocalTheme(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_hidden_chat_lock);
        HiddenChatThemeHelper.applyChatSystemBars(this, R.id.chat_lock_root, R.id.status_bar_bg);

        lockManager = new HiddenChatLockManager(this);
        if (!lockManager.isLockRequired()) {
            proceedToMessages();
            return;
        }

        View btnBack = findViewById(R.id.btn_lock_back);
        if (btnBack != null) btnBack.setOnClickListener(v -> finish());

        tvTitle = findViewById(R.id.tv_lock_title);
        tvSubtitle = findViewById(R.id.tv_lock_subtitle);
        tvError = findViewById(R.id.tv_lock_error);
        containerDots = findViewById(R.id.container_lock_dots);
        layoutKeypad = findViewById(R.id.layout_lock_keypad);
        btnBiometricOnly = findViewById(R.id.btn_unlock_biometric_only);
        btnKeyBiometric = findViewById(R.id.key_biometric);

        boolean canUseBiometric = lockManager.isBiometricEnabled() && isBiometricAvailable();

        if (!lockManager.isPinEnabled()) {
            containerDots.setVisibility(View.GONE);
            layoutKeypad.setVisibility(View.GONE);
            tvTitle.setText("Hidden Space Locked");
            tvSubtitle.setText("Use fingerprint or face unlock to open chats");
            if (canUseBiometric) {
                btnBiometricOnly.setVisibility(View.VISIBLE);
                btnBiometricOnly.setOnClickListener(v -> showBiometricPrompt());
            }
        } else {
            expectedPinLength = Math.max(4, Math.min(6, lockManager.getPinLength()));
            buildPinDots(expectedPinLength);
            setupKeypad(canUseBiometric);
        }

        if (canUseBiometric) {
            showBiometricPrompt();
        }
    }

    private void buildPinDots(int count) {
        containerDots.removeAllViews();
        dotViews.clear();
        float density = getResources().getDisplayMetrics().density;
        int size = (int) (14 * density);
        int margin = (int) (10 * density);
        for (int i = 0; i < count; i++) {
            View dot = new View(this);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(size, size);
            params.setMargins(margin, 0, margin, 0);
            dot.setLayoutParams(params);
            dot.setBackgroundResource(R.drawable.bg_passcode_dot_empty);
            containerDots.addView(dot);
            dotViews.add(dot);
        }
    }

    private void setupKeypad(boolean canUseBiometric) {
        int[] keyIds = new int[]{
                R.id.key_0, R.id.key_1, R.id.key_2, R.id.key_3, R.id.key_4,
                R.id.key_5, R.id.key_6, R.id.key_7, R.id.key_8, R.id.key_9
        };
        for (int i = 0; i < keyIds.length; i++) {
            final String digit = String.valueOf(i);
            View key = findViewById(keyIds[i]);
            if (key != null) {
                key.setOnClickListener(v -> onDigitPressed(digit));
            }
        }

        View backspace = findViewById(R.id.key_backspace);
        if (backspace != null) {
            backspace.setOnClickListener(v -> {
                if (currentInput.length() > 0) {
                    currentInput.deleteCharAt(currentInput.length() - 1);
                    tvError.setText("");
                    updateDots();
                }
            });
        }

        if (btnKeyBiometric != null) {
            if (canUseBiometric) {
                btnKeyBiometric.setVisibility(View.VISIBLE);
                btnKeyBiometric.setOnClickListener(v -> showBiometricPrompt());
            } else {
                btnKeyBiometric.setVisibility(View.INVISIBLE);
            }
        }
    }

    private void onDigitPressed(@NonNull String digit) {
        if (currentInput.length() >= expectedPinLength) return;
        currentInput.append(digit);
        tvError.setText("");
        updateDots();

        if (currentInput.length() == expectedPinLength) {
            String candidate = currentInput.toString();
            containerDots.postDelayed(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (lockManager.verifyPin(candidate)) {
                    proceedToMessages();
                } else {
                    shakeDots();
                    tvError.setText("Wrong passcode. Please try again.");
                    currentInput.setLength(0);
                    updateDots();
                }
            }, 90L);
        }
    }

    private void updateDots() {
        int len = currentInput.length();
        for (int i = 0; i < dotViews.size(); i++) {
            dotViews.get(i).setBackgroundResource(i < len
                    ? R.drawable.bg_passcode_dot_filled
                    : R.drawable.bg_passcode_dot_empty);
        }
    }

    private void shakeDots() {
        TranslateAnimation shake = new TranslateAnimation(-16f, 16f, 0f, 0f);
        shake.setDuration(55);
        shake.setRepeatCount(4);
        shake.setRepeatMode(TranslateAnimation.REVERSE);
        containerDots.startAnimation(shake);
    }

    private boolean isBiometricAvailable() {
        BiometricManager bm = BiometricManager.from(this);
        int res = bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK
                | BiometricManager.Authenticators.DEVICE_CREDENTIAL);
        return res == BiometricManager.BIOMETRIC_SUCCESS;
    }

    private void showBiometricPrompt() {
        Executor executor = ContextCompat.getMainExecutor(this);
        BiometricPrompt prompt = new BiometricPrompt(this, executor, new BiometricPrompt.AuthenticationCallback() {
            @Override
            public void onAuthenticationSucceeded(@NonNull BiometricPrompt.AuthenticationResult result) {
                super.onAuthenticationSucceeded(result);
                lockManager.markUnlocked();
                proceedToMessages();
            }

            @Override
            public void onAuthenticationError(int errorCode, @NonNull CharSequence errString) {
                super.onAuthenticationError(errorCode, errString);
                if (!lockManager.isPinEnabled()
                        && errorCode != BiometricPrompt.ERROR_USER_CANCELED
                        && errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON) {
                    Toast.makeText(HiddenChatLockActivity.this, errString, Toast.LENGTH_SHORT).show();
                }
            }
        });

        BiometricPrompt.PromptInfo.Builder infoBuilder = new BiometricPrompt.PromptInfo.Builder()
                .setTitle("Unlock Hidden Space")
                .setSubtitle("Authenticate to view your private chats");

        if (lockManager.isPinEnabled()) {
            infoBuilder.setNegativeButtonText("Use Passcode");
            infoBuilder.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK);
        } else {
            infoBuilder.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK
                    | BiometricManager.Authenticators.DEVICE_CREDENTIAL);
        }

        prompt.authenticate(infoBuilder.build());
    }

    private void proceedToMessages() {
        String userId = new SessionManager(this).getUserId();
        if (TextUtils.isEmpty(lockManager.getCachedUsername(userId))) {
            startActivity(new Intent(this, HiddenChatUsernameActivity.class));
        } else {
            startActivity(new Intent(this, HiddenChatHomeActivity.class));
        }
        finish();
    }
}
