package com.amstudio.upmart.chat.ui;

import android.os.Bundle;
import android.view.View;
import android.view.animation.TranslateAnimation;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.biometric.BiometricManager;
import com.amstudio.upmart.R;
import com.amstudio.upmart.chat.security.HiddenChatLockManager;
import com.amstudio.upmart.chat.utils.HiddenChatThemeHelper;
import com.google.android.material.materialswitch.MaterialSwitch;

public class HiddenChatPasscodeActivity extends AppCompatActivity {

    private static final int PIN_LENGTH = 4;

    private HiddenChatLockManager lockManager;
    private View layoutSettings, layoutKeypad, containerDots;
    private MaterialSwitch swPasscodeEnabled, swBiometric;
    private TextView tvPrompt, tvSubprompt, tvError;
    private final View[] dots = new View[PIN_LENGTH];

    private boolean isBinding = false;
    private boolean isChangingExisting = false;
    private String firstEnteredPin = "";
    private final StringBuilder currentInput = new StringBuilder();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        HiddenChatThemeHelper.applyLocalTheme(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_hidden_chat_passcode);
        HiddenChatThemeHelper.applyChatSystemBars(this, R.id.chat_passcode_root, R.id.status_bar_bg);

        lockManager = new HiddenChatLockManager(this);

        findViewById(R.id.btn_passcode_back).setOnClickListener(v -> handleBackNavigation());
        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                handleBackNavigation();
            }
        });

        layoutSettings = findViewById(R.id.layout_passcode_settings);
        layoutKeypad = findViewById(R.id.layout_passcode_keypad);
        swPasscodeEnabled = findViewById(R.id.switch_passcode_enabled);
        swBiometric = findViewById(R.id.switch_passcode_biometric);

        tvPrompt = findViewById(R.id.tv_passcode_prompt);
        tvSubprompt = findViewById(R.id.tv_passcode_subprompt);
        tvError = findViewById(R.id.tv_passcode_error);
        containerDots = findViewById(R.id.container_passcode_dots);
        dots[0] = findViewById(R.id.dot_1);
        dots[1] = findViewById(R.id.dot_2);
        dots[2] = findViewById(R.id.dot_3);
        dots[3] = findViewById(R.id.dot_4);

        setupKeypad();
        setupSettingsListeners();

        if (lockManager.isPinEnabled()) {
            showSettingsMode();
        } else {
            isChangingExisting = false;
            showKeypadStepOne();
        }
    }

    private void handleBackNavigation() {
        if (isChangingExisting && layoutKeypad.getVisibility() == View.VISIBLE) {
            isChangingExisting = false;
            showSettingsMode();
        } else {
            finish();
        }
    }

    private void showSettingsMode() {
        layoutKeypad.setVisibility(View.GONE);
        layoutSettings.setVisibility(View.VISIBLE);
        isBinding = true;
        swPasscodeEnabled.setChecked(lockManager.isPinEnabled());
        swBiometric.setChecked(lockManager.isBiometricEnabled());
        isBinding = false;
    }

    private void showKeypadStepOne() {
        layoutSettings.setVisibility(View.GONE);
        layoutKeypad.setVisibility(View.VISIBLE);
        firstEnteredPin = "";
        currentInput.setLength(0);
        tvError.setText("");
        tvPrompt.setText(isChangingExisting ? "Enter new passcode" : "Enter a passcode");
        tvSubprompt.setText("Enter 4 digits to lock Hidden Space");
        updateDots();
    }

    private void showKeypadStepTwo() {
        currentInput.setLength(0);
        tvError.setText("");
        tvPrompt.setText("Re-enter your passcode");
        tvSubprompt.setText("Confirm your 4-digit passcode");
        updateDots();
    }

    private void setupSettingsListeners() {
        swPasscodeEnabled.setOnCheckedChangeListener((btn, checked) -> {
            if (isBinding) return;
            if (!checked) {
                lockManager.clearPin();
                Toast.makeText(this, "Passcode lock turned off", Toast.LENGTH_SHORT).show();
                finish();
            }
        });

        findViewById(R.id.row_change_passcode).setOnClickListener(v -> {
            isChangingExisting = true;
            showKeypadStepOne();
        });

        swBiometric.setOnCheckedChangeListener((btn, checked) -> {
            if (isBinding) return;
            if (checked) {
                BiometricManager bm = BiometricManager.from(this);
                int can = bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK
                        | BiometricManager.Authenticators.DEVICE_CREDENTIAL);
                if (can != BiometricManager.BIOMETRIC_SUCCESS) {
                    isBinding = true;
                    swBiometric.setChecked(false);
                    isBinding = false;
                    Toast.makeText(this, "Biometric or screen lock is not set up on this device.", Toast.LENGTH_LONG).show();
                    return;
                }
            }
            lockManager.setBiometricEnabled(checked);
            Toast.makeText(this, checked ? "Biometric unlock enabled" : "Biometric unlock disabled", Toast.LENGTH_SHORT).show();
        });
    }

    private void setupKeypad() {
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
    }

    private void onDigitPressed(@NonNull String digit) {
        if (currentInput.length() >= PIN_LENGTH) return;
        currentInput.append(digit);
        tvError.setText("");
        updateDots();

        if (currentInput.length() == PIN_LENGTH) {
            String entered = currentInput.toString();
            if (firstEnteredPin.isEmpty()) {
                firstEnteredPin = entered;
                containerDots.postDelayed(this::showKeypadStepTwo, 140L);
            } else if (firstEnteredPin.equals(entered)) {
                lockManager.setPin(entered);
                Toast.makeText(this,
                        isChangingExisting ? "Passcode updated" : "Passcode lock enabled",
                        Toast.LENGTH_SHORT).show();
                isChangingExisting = false;
                showSettingsMode();
            } else {
                shakeDots();
                tvError.setText("Passcodes do not match. Try again.");
                firstEnteredPin = "";
                containerDots.postDelayed(this::showKeypadStepOne, 420L);
            }
        }
    }

    private void updateDots() {
        int len = currentInput.length();
        for (int i = 0; i < PIN_LENGTH; i++) {
            if (dots[i] != null) {
                dots[i].setBackgroundResource(i < len
                        ? R.drawable.bg_passcode_dot_filled
                        : R.drawable.bg_passcode_dot_empty);
            }
        }
    }

    private void shakeDots() {
        TranslateAnimation shake = new TranslateAnimation(-16f, 16f, 0f, 0f);
        shake.setDuration(55);
        shake.setRepeatCount(4);
        shake.setRepeatMode(TranslateAnimation.REVERSE);
        containerDots.startAnimation(shake);
    }
}
