package com.amstudio.upmart.chat.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.biometric.BiometricManager;
import androidx.core.content.ContextCompat;
import com.amstudio.upmart.R;
import com.amstudio.upmart.chat.api.HiddenChatRepository;
import com.amstudio.upmart.chat.models.BlockedUserItem;
import com.amstudio.upmart.chat.models.ChatProfile;
import com.amstudio.upmart.chat.models.ChatSettings;
import com.amstudio.upmart.chat.security.HiddenChatLockManager;
import com.amstudio.upmart.chat.utils.HiddenChatAvatarHelper;
import com.amstudio.upmart.chat.utils.HiddenChatThemeHelper;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.materialswitch.MaterialSwitch;
import java.util.List;

public class HiddenChatSettingsActivity extends AppCompatActivity {

    private HiddenChatLockManager lockManager;
    private boolean isBinding = false;

    private TextView tvUsername, tvPinStatus, tvAutoDeleteStatus, tvBlockedCount;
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
        tvAutoDeleteStatus = findViewById(R.id.tv_auto_delete_status);
        tvBlockedCount = findViewById(R.id.tv_blocked_users_count);
        swBiometric = findViewById(R.id.switch_biometric_lock);

        findViewById(R.id.card_edit_chat_profile).setOnClickListener(v -> {
            Intent i = new Intent(this, HiddenChatUsernameActivity.class);
            i.putExtra(HiddenChatUsernameActivity.EXTRA_EDIT_MODE, true);
            startActivity(i);
        });

        findViewById(R.id.row_configure_pin).setOnClickListener(v ->
                startActivity(new Intent(this, HiddenChatPasscodeActivity.class)));
        findViewById(R.id.row_auto_delete).setOnClickListener(v -> showAutoDeleteSheet());
        findViewById(R.id.row_blocked_users).setOnClickListener(v ->
                startActivity(new Intent(this, HiddenChatBlockedUsersActivity.class)));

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
        bindLocalLockUi();
        loadProfile();
    }

    private void bindLocalLockUi() {
        isBinding = true;
        tvPinStatus.setText(lockManager.isPinEnabled() ? "On" : "Off");
        if (tvAutoDeleteStatus != null) {
            tvAutoDeleteStatus.setText(lockManager.getAutoDeleteLabel());
        }
        swBiometric.setChecked(lockManager.isBiometricEnabled());
        isBinding = false;
    }

    private void loadProfile() {
        HiddenChatRepository repo = HiddenChatRepository.getInstance(this);
        repo.fetchMyProfile(this, new HiddenChatRepository.ResultCallback<>() {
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

        repo.listBlockedUsers(this, new HiddenChatRepository.ResultCallback<>() {
            @Override
            public void onSuccess(List<BlockedUserItem> data) {
                if (isFinishing() || isDestroyed() || tvBlockedCount == null) return;
                int count = data != null ? data.size() : 0;
                tvBlockedCount.setText(count == 0 ? "No blocked users" : count + " blocked");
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

    private void showAutoDeleteSheet() {
        View sheetView = getLayoutInflater().inflate(R.layout.sheet_hidden_chat_auto_delete, null);
        BottomSheetDialog sheet = new BottomSheetDialog(this);
        sheet.setContentView(sheetView);
        if (sheet.getWindow() != null) {
            View bottomSheet = sheet.getWindow().findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (bottomSheet != null) {
                bottomSheet.setBackgroundResource(android.R.color.transparent);
            }
        }

        MaterialCardView cardAfterSeen = sheetView.findViewById(R.id.card_opt_after_seen);
        MaterialCardView card24h = sheetView.findViewById(R.id.card_opt_24h);
        MaterialCardView cardOff = sheetView.findViewById(R.id.card_opt_off);
        ImageView checkAfterSeen = sheetView.findViewById(R.id.iv_check_after_seen);
        ImageView check24h = sheetView.findViewById(R.id.iv_check_24h);
        ImageView checkOff = sheetView.findViewById(R.id.iv_check_off);

        String currentMode = lockManager.getAutoDeleteMode();
        highlightAutoDeleteCard(cardAfterSeen, checkAfterSeen,
                HiddenChatLockManager.AUTO_DELETE_AFTER_SEEN.equals(currentMode));
        highlightAutoDeleteCard(card24h, check24h,
                HiddenChatLockManager.AUTO_DELETE_24_HOURS.equals(currentMode));
        highlightAutoDeleteCard(cardOff, checkOff,
                HiddenChatLockManager.AUTO_DELETE_OFF.equals(currentMode));

        cardAfterSeen.setOnClickListener(v -> {
            applyAutoDeleteSelection(HiddenChatLockManager.AUTO_DELETE_AFTER_SEEN, 0, "After Seen enabled");
            sheet.dismiss();
        });
        card24h.setOnClickListener(v -> {
            applyAutoDeleteSelection(HiddenChatLockManager.AUTO_DELETE_24_HOURS, 86400, "24-hour auto-delete enabled");
            sheet.dismiss();
        });
        cardOff.setOnClickListener(v -> {
            applyAutoDeleteSelection(HiddenChatLockManager.AUTO_DELETE_OFF, 0, "Auto-delete turned off");
            sheet.dismiss();
        });

        sheet.show();
    }

    private void highlightAutoDeleteCard(@NonNull MaterialCardView card,
                                         @NonNull ImageView checkIcon,
                                         boolean selected) {
        int strokeColor = ContextCompat.getColor(this, selected ? R.color.chat_accent : R.color.chat_divider);
        int bgColor = ContextCompat.getColor(this, selected ? R.color.chat_accent_soft : R.color.chat_surface_elevated);
        card.setStrokeColor(strokeColor);
        card.setCardBackgroundColor(bgColor);
        checkIcon.setVisibility(selected ? View.VISIBLE : View.GONE);
    }

    private void applyAutoDeleteSelection(@NonNull String mode, int seconds, @NonNull String toastMsg) {
        lockManager.setAutoDeleteMode(mode);
        bindLocalLockUi();
        Toast.makeText(this, toastMsg, Toast.LENGTH_SHORT).show();

        HiddenChatRepository repo = HiddenChatRepository.getInstance(this);
        repo.fetchSettings(this, new HiddenChatRepository.ResultCallback<>() {
            @Override
            public void onSuccess(ChatSettings data) {
                ChatSettings updated = data != null ? data : new ChatSettings();
                updated.defaultDisappearingSeconds = seconds;
                updated.allowMessageRequests = true;
                repo.saveSettings(HiddenChatSettingsActivity.this, updated, new HiddenChatRepository.ResultCallback<>() {
                    @Override
                    public void onSuccess(ChatSettings saved) {}

                    @Override
                    public void onError(@NonNull String message) {}
                });
            }

            @Override
            public void onError(@NonNull String message) {}
        });
    }
}
