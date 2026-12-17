package com.amstudio.upmart.chat.ui;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;
import com.amstudio.upmart.R;
import com.amstudio.upmart.chat.security.HiddenChatLockManager;
import com.amstudio.upmart.chat.utils.HiddenChatThemeHelper;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import java.util.concurrent.Executor;

public class HiddenChatLockActivity extends AppCompatActivity {

    private HiddenChatLockManager lockManager;
    private TextInputLayout tilPin;
    private TextInputEditText etPin;
    private MaterialButton btnUnlockPin, btnBiometric;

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

        tilPin = findViewById(R.id.til_lock_pin);
        etPin = findViewById(R.id.et_lock_pin);
        btnUnlockPin = findViewById(R.id.btn_unlock_pin);
        btnBiometric = findViewById(R.id.btn_unlock_biometric);
        TextView tvSubtitle = findViewById(R.id.tv_lock_subtitle);

        if (!lockManager.isPinEnabled()) {
            tilPin.setVisibility(View.GONE);
            btnUnlockPin.setVisibility(View.GONE);
            if (tvSubtitle != null) {
                tvSubtitle.setText("Use your fingerprint or face unlock to open Hidden Space");
            }
        }

        btnUnlockPin.setOnClickListener(v -> attemptPinUnlock());
        etPin.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                attemptPinUnlock();
                return true;
            }
            return false;
        });

        boolean canUseBiometric = lockManager.isBiometricEnabled() && isBiometricAvailable();
        if (canUseBiometric) {
            btnBiometric.setVisibility(View.VISIBLE);
            btnBiometric.setOnClickListener(v -> showBiometricPrompt());
            showBiometricPrompt();
        }
    }

    private void attemptPinUnlock() {
        String pin = etPin.getText() != null ? etPin.getText().toString().trim() : "";
        if (TextUtils.isEmpty(pin) || pin.length() < 4) {
            tilPin.setError("Enter your 4–6 digit PIN");
            return;
        }
        tilPin.setError(null);
        if (lockManager.verifyPin(pin)) {
            proceedToMessages();
        } else {
            tilPin.setError("Incorrect PIN. Please try again.");
            etPin.setText("");
        }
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
                .setSubtitle("Authenticate to view your private messages");

        if (lockManager.isPinEnabled()) {
            infoBuilder.setNegativeButtonText("Use PIN");
            infoBuilder.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK);
        } else {
            infoBuilder.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK
                    | BiometricManager.Authenticators.DEVICE_CREDENTIAL);
        }

        prompt.authenticate(infoBuilder.build());
    }

    private void proceedToMessages() {
        String userId = new com.amstudio.upmart.api.SessionManager(this).getUserId();
        if (TextUtils.isEmpty(lockManager.getCachedUsername(userId))) {
            startActivity(new Intent(this, HiddenChatUsernameActivity.class));
        } else {
            startActivity(new Intent(this, HiddenChatHomeActivity.class));
        }
        finish();
    }
}
