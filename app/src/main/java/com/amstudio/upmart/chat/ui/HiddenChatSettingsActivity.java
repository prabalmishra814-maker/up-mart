package com.amstudio.upmart.chat.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.biometric.BiometricManager;
import com.amstudio.upmart.R;
import com.amstudio.upmart.chat.api.HiddenChatRepository;
import com.amstudio.upmart.chat.models.BlockedUserItem;
import com.amstudio.upmart.chat.models.ChatProfile;
import com.amstudio.upmart.chat.security.HiddenChatLockManager;
import com.amstudio.upmart.chat.utils.HiddenChatAvatarHelper;
import com.amstudio.upmart.chat.utils.HiddenChatThemeHelper;
import com.google.android.material.materialswitch.MaterialSwitch;
import java.util.List;

public class HiddenChatSettingsActivity extends AppCompatActivity {

    private HiddenChatLockManager lockManager;
    private boolean isBinding = false;

    private TextView tvUsername, tvPinStatus;
    private ImageView ivAvatar;
    private MaterialSwitch swBiometric;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        HiddenChatThemeHelper.applyLocalTheme(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_hidden_chat_settings);
        HiddenChatThemeHelper.applyChatSystemBars(this, R.id.chat_settings_root, R.id.status_bar_bg);

        lockManager = new HiddenChatLockManager(this);

        findViewById(R.id.btn_settings_back).setOnClickListener(v -> finish());
        tvUsername = findViewById(R.id.tv_settings_username);
        ivAvatar = findViewById(R.id.iv_settings_avatar);
        tvPinStatus = findViewById(R.id.tv_pin_status);
        swBiometric = findViewById(R.id.switch_biometric_lock);

        findViewById(R.id.card_edit_chat_profile).setOnClickListener(v -> {
            Intent i = new Intent(this, HiddenChatUsernameActivity.class);
            i.putExtra(HiddenChatUsernameActivity.EXTRA_EDIT_MODE, true);
            startActivity(i);
        });

        findViewById(R.id.row_configure_pin).setOnClickListener(v -> showPinDialog());
        findViewById(R.id.row_blocked_users).setOnClickListener(v -> showBlockedUsersDialog());

        findViewById(R.id.btn_lock_exit_chat).setOnClickListener(v -> {
            lockManager.lockNow();
            Intent intent = new Intent(this, HiddenChatHomeActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            intent.putExtra(HiddenChatHomeActivity.EXTRA_EXIT_TO_PROFILE, true);
            startActivity(intent);
            finish();
        });

        bindLocalLockUi();
        setupSwitchListeners();
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadProfile();
    }

    private void bindLocalLockUi() {
        isBinding = true;
        tvPinStatus.setText(lockManager.isPinEnabled() ? "Enabled" : "Off");
        swBiometric.setChecked(lockManager.isBiometricEnabled());
        isBinding = false;
    }

    private void loadProfile() {
        HiddenChatRepository.getInstance(this).fetchMyProfile(this, new HiddenChatRepository.ResultCallback<>() {
            @Override
            public void onSuccess(ChatProfile profile) {
                if (isFinishing() || isDestroyed() || profile == null) return;
                tvUsername.setText("@" + profile.username);
                HiddenChatAvatarHelper.bindAvatar(
                        HiddenChatSettingsActivity.this, ivAvatar, profile.avatarUrl,
                        profile.displayName, profile.username);
            }

            @Override
            public void onError(@NonNull String message) {}
        });
    }

    private void setupSwitchListeners() {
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
                    Toast.makeText(this, "Biometric or device screen lock is not set up on this device.", Toast.LENGTH_LONG).show();
                    return;
                }
            }
            lockManager.setBiometricEnabled(checked);
            Toast.makeText(this, checked ? "Biometric unlock enabled" : "Biometric unlock disabled", Toast.LENGTH_SHORT).show();
        });
    }

    private void showPinDialog() {
        if (lockManager.isPinEnabled()) {
            new AlertDialog.Builder(this)
                    .setTitle("PIN Lock")
                    .setItems(new String[]{"Change PIN", "Remove PIN"}, (d, which) -> {
                        if (which == 0) {
                            promptNewPin();
                        } else {
                            lockManager.clearPin();
                            bindLocalLockUi();
                            Toast.makeText(this, "PIN lock removed", Toast.LENGTH_SHORT).show();
                        }
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        } else {
            promptNewPin();
        }
    }

    private void promptNewPin() {
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_hidden_chat_set_pin, null);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(dialogView)
                .create();

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        com.google.android.material.textfield.TextInputLayout tilPin = dialogView.findViewById(R.id.til_new_pin);
        com.google.android.material.textfield.TextInputLayout tilConfirm = dialogView.findViewById(R.id.til_confirm_pin);
        com.google.android.material.textfield.TextInputEditText etPin = dialogView.findViewById(R.id.et_new_pin);
        com.google.android.material.textfield.TextInputEditText etConfirm = dialogView.findViewById(R.id.et_confirm_pin);
        com.google.android.material.button.MaterialButton btnCancel = dialogView.findViewById(R.id.btn_pin_cancel);
        com.google.android.material.button.MaterialButton btnSave = dialogView.findViewById(R.id.btn_pin_save);

        if (btnCancel != null) {
            btnCancel.setOnClickListener(v -> dialog.dismiss());
        }

        if (btnSave != null) {
            btnSave.setOnClickListener(v -> {
                String p1 = etPin.getText() != null ? etPin.getText().toString().trim() : "";
                String p2 = etConfirm.getText() != null ? etConfirm.getText().toString().trim() : "";
                tilPin.setError(null);
                tilConfirm.setError(null);

                if (p1.length() < 4) {
                    tilPin.setError("PIN must be 4–6 digits");
                    return;
                }
                if (!p1.equals(p2)) {
                    tilConfirm.setError("PINs do not match");
                    return;
                }

                lockManager.setPin(p1);
                bindLocalLockUi();
                dialog.dismiss();
                Toast.makeText(this, "PIN lock enabled", Toast.LENGTH_SHORT).show();
            });
        }

        dialog.show();
    }

    private void showBlockedUsersDialog() {
        HiddenChatRepository.getInstance(this).listBlockedUsers(this, new HiddenChatRepository.ResultCallback<>() {
            @Override
            public void onSuccess(List<BlockedUserItem> data) {
                if (isFinishing() || isDestroyed()) return;
                if (data == null || data.isEmpty()) {
                    new AlertDialog.Builder(HiddenChatSettingsActivity.this)
                            .setTitle("Blocked Users")
                            .setMessage("You haven't blocked anyone.")
                            .setPositiveButton("OK", null)
                            .show();
                    return;
                }
                String[] names = new String[data.size()];
                for (int i = 0; i < data.size(); i++) {
                    names[i] = "@" + data.get(i).username + " (Tap to unblock)";
                }
                new AlertDialog.Builder(HiddenChatSettingsActivity.this)
                        .setTitle("Blocked Users")
                        .setItems(names, (d, which) -> {
                            BlockedUserItem item = data.get(which);
                            HiddenChatRepository.getInstance(HiddenChatSettingsActivity.this)
                                    .unblockUser(HiddenChatSettingsActivity.this, item.blockedId,
                                            new HiddenChatRepository.ResultCallback<>() {
                                                @Override
                                                public void onSuccess(Void v) {
                                                    Toast.makeText(HiddenChatSettingsActivity.this,
                                                            "Unblocked @" + item.username, Toast.LENGTH_SHORT).show();
                                                }

                                                @Override
                                                public void onError(@NonNull String message) {
                                                    Toast.makeText(HiddenChatSettingsActivity.this, message, Toast.LENGTH_SHORT).show();
                                                }
                                            });
                        })
                        .setNegativeButton("Close", null)
                        .show();
            }

            @Override
            public void onError(@NonNull String message) {
                Toast.makeText(HiddenChatSettingsActivity.this, message, Toast.LENGTH_SHORT).show();
            }
        });
    }
}
