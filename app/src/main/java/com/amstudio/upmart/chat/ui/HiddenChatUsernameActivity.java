package com.amstudio.upmart.chat.ui;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import com.amstudio.upmart.R;
import com.amstudio.upmart.api.SessionManager;
import com.amstudio.upmart.chat.api.HiddenChatRepository;
import com.amstudio.upmart.chat.models.ChatProfile;
import com.amstudio.upmart.chat.models.ChatSettings;
import com.amstudio.upmart.chat.security.HiddenChatLockManager;
import com.amstudio.upmart.chat.utils.HiddenChatThemeHelper;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import java.util.Locale;
import java.util.regex.Pattern;

public class HiddenChatUsernameActivity extends AppCompatActivity {

    public static final String EXTRA_EDIT_MODE = "extra_edit_mode";
    private static final Pattern USERNAME_PATTERN = Pattern.compile("^[a-z0-9_]{3,24}$");

    private TextInputLayout tilUsername;
    private TextInputEditText etUsername;
    private TextView tvStatus;
    private MaterialButton btnSave;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable checkRunnable;
    private boolean isEditMode = false;
    private String currentUserId = "";
    private String existingDisplayName = "";
    private String existingAvatarUrl = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        HiddenChatThemeHelper.applyLocalTheme(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_hidden_chat_username);
        HiddenChatThemeHelper.applyChatSystemBars(this, R.id.chat_username_root, R.id.status_bar_bg);

        isEditMode = getIntent().getBooleanExtra(EXTRA_EDIT_MODE, false);
        SessionManager sessionManager = new SessionManager(this);
        currentUserId = sessionManager.getUserId();
        existingAvatarUrl = sessionManager.getUserProfile();
        String sessionName = sessionManager.getUserName();
        if (!TextUtils.isEmpty(sessionName) && !"User".equalsIgnoreCase(sessionName)) {
            existingDisplayName = sessionName;
        }

        View btnBack = findViewById(R.id.btn_username_back);
        if (btnBack != null) {
            btnBack.setOnClickListener(v -> {
                if (!isEditMode) {
                    new HiddenChatLockManager(this).lockNow();
                }
                finish();
            });
        }
        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (!isEditMode) {
                    new HiddenChatLockManager(HiddenChatUsernameActivity.this).lockNow();
                }
                finish();
            }
        });

        TextView tvTitle = findViewById(R.id.tv_username_header_title);
        tilUsername = findViewById(R.id.til_username);
        etUsername = findViewById(R.id.et_username);
        tvStatus = findViewById(R.id.tv_username_status);
        btnSave = findViewById(R.id.btn_save_username);

        if (isEditMode) {
            if (tvTitle != null) tvTitle.setText("Edit Username");
            btnSave.setText("Save");
            prefillExistingProfile();
        } else {
            checkIfAlreadyRegistered();
        }

        etUsername.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                if (checkRunnable != null) handler.removeCallbacks(checkRunnable);
                String candidate = s != null ? s.toString().trim().toLowerCase(Locale.US) : "";
                if (TextUtils.isEmpty(candidate)) {
                    tilUsername.setError(null);
                    btnSave.setEnabled(false);
                    setStatus("3–24 letters, numbers, or underscores", R.color.chat_text_secondary);
                    return;
                }
                if (!USERNAME_PATTERN.matcher(candidate).matches()) {
                    tilUsername.setError("3–24 characters: a-z, 0-9, underscore only");
                    btnSave.setEnabled(false);
                    setStatus("Invalid username format", R.color.chat_danger);
                    return;
                }
                tilUsername.setError(null);
                btnSave.setEnabled(true);
                setStatus("Checking availability...", R.color.chat_text_secondary);
                checkRunnable = () -> checkAvailability(candidate);
                handler.postDelayed(checkRunnable, 400L);
            }
        });

        btnSave.setOnClickListener(v -> saveProfile());
    }

    private void checkIfAlreadyRegistered() {
        HiddenChatRepository.getInstance(this).fetchMyProfile(this, new HiddenChatRepository.ResultCallback<>() {
            @Override
            public void onSuccess(ChatProfile data) {
                if (isFinishing() || isDestroyed() || data == null || TextUtils.isEmpty(data.username)) return;
                new HiddenChatLockManager(HiddenChatUsernameActivity.this)
                        .setCachedUsername(currentUserId, data.username);
                startActivity(new Intent(HiddenChatUsernameActivity.this, HiddenChatHomeActivity.class));
                finish();
            }

            @Override
            public void onError(@NonNull String message) {}
        });
    }

    private void prefillExistingProfile() {
        HiddenChatRepository.getInstance(this).fetchMyProfile(this, new HiddenChatRepository.ResultCallback<>() {
            @Override
            public void onSuccess(ChatProfile data) {
                if (isFinishing() || isDestroyed() || data == null) return;
                if (!TextUtils.isEmpty(data.username)) {
                    etUsername.setText(data.username);
                    etUsername.setSelection(data.username.length());
                }
                if (!TextUtils.isEmpty(data.displayName)) existingDisplayName = data.displayName;
                if (!TextUtils.isEmpty(data.avatarUrl)) existingAvatarUrl = data.avatarUrl;
            }

            @Override
            public void onError(@NonNull String message) {}
        });
    }

    private void checkAvailability(@NonNull String candidate) {
        HiddenChatRepository.getInstance(this).checkUsernameAvailable(
                this, candidate, currentUserId,
                new HiddenChatRepository.ResultCallback<>() {
                    @Override
                    public void onSuccess(Boolean available) {
                        if (isFinishing() || isDestroyed()) return;
                        String current = etUsername.getText() != null
                                ? etUsername.getText().toString().trim().toLowerCase(Locale.US) : "";
                        if (!candidate.equals(current)) return;

                        if (Boolean.TRUE.equals(available)) {
                            tilUsername.setError(null);
                            btnSave.setEnabled(true);
                            setStatus("@" + candidate + " is available", R.color.chat_online_green);
                        } else {
                            tilUsername.setError("Username already taken");
                            btnSave.setEnabled(false);
                            setStatus("@" + candidate + " is taken. Try another.", R.color.chat_danger);
                        }
                    }

                    @Override
                    public void onError(@NonNull String message) {
                        if (isFinishing() || isDestroyed()) return;
                        btnSave.setEnabled(true);
                        setStatus("3–24 letters, numbers, or underscores", R.color.chat_text_secondary);
                    }
                });
    }

    private void saveProfile() {
        String username = etUsername.getText() != null
                ? etUsername.getText().toString().trim().toLowerCase(Locale.US) : "";

        if (!USERNAME_PATTERN.matcher(username).matches()) {
            tilUsername.setError("Enter 3–24 characters (a-z, 0-9, _)");
            return;
        }

        btnSave.setEnabled(false);
        btnSave.setText("Saving...");

        HiddenChatRepository repo = HiddenChatRepository.getInstance(this);
        repo.upsertMyProfile(
                this, username, existingDisplayName, existingAvatarUrl, "",
                new HiddenChatRepository.ResultCallback<>() {
                    @Override
                    public void onSuccess(ChatProfile profile) {
                        if (isFinishing() || isDestroyed()) return;
                        new HiddenChatLockManager(HiddenChatUsernameActivity.this)
                                .setCachedUsername(currentUserId, profile.username);
                        if (!isEditMode) {
                            ChatSettings defaults = new ChatSettings();
                            defaults.userId = currentUserId;
                            defaults.allowMessageRequests = false;
                            repo.saveSettings(HiddenChatUsernameActivity.this, defaults,
                                    new HiddenChatRepository.ResultCallback<>() {
                                        @Override
                                        public void onSuccess(ChatSettings data) {}

                                        @Override
                                        public void onError(@NonNull String message) {}
                                    });
                        }
                        Toast.makeText(HiddenChatUsernameActivity.this,
                                "@" + profile.username + " saved", Toast.LENGTH_SHORT).show();
                        if (isEditMode) {
                            setResult(RESULT_OK);
                            finish();
                        } else {
                            startActivity(new Intent(HiddenChatUsernameActivity.this, HiddenChatHomeActivity.class));
                            finish();
                        }
                    }

                    @Override
                    public void onError(@NonNull String message) {
                        if (isFinishing() || isDestroyed()) return;
                        btnSave.setEnabled(true);
                        btnSave.setText(isEditMode ? "Save" : "Continue");
                        tilUsername.setError(message);
                        setStatus(message, R.color.chat_danger);
                        Toast.makeText(HiddenChatUsernameActivity.this, message, Toast.LENGTH_LONG).show();
                    }
                });
    }

    private void setStatus(String text, int colorRes) {
        if (tvStatus != null) {
            tvStatus.setText(text);
            tvStatus.setTextColor(ContextCompat.getColor(this, colorRes));
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (checkRunnable != null) handler.removeCallbacks(checkRunnable);
    }
}
