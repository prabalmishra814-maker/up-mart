package com.amstudio.upmart.chat.ui;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.amstudio.upmart.R;
import com.amstudio.upmart.chat.api.HiddenChatRepository;
import com.amstudio.upmart.chat.models.ChatProfile;
import com.amstudio.upmart.chat.utils.HiddenChatThemeHelper;
import java.util.Collections;
import java.util.List;

public class HiddenChatSearchActivity extends AppCompatActivity {

    public static final String EXTRA_INITIAL_QUERY = "extra_initial_query";

    private EditText etSearch;
    private ImageButton btnClear;
    private View layoutEmpty;
    private TextView tvEmptyMsg;
    private ProgressBar pbLoading;
    private HiddenChatUserSearchAdapter adapter;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable searchRunnable;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        HiddenChatThemeHelper.applyLocalTheme(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_hidden_chat_search);
        HiddenChatThemeHelper.applyChatSystemBars(this, R.id.chat_search_root, R.id.status_bar_bg);

        findViewById(R.id.btn_search_back).setOnClickListener(v -> finish());

        etSearch = findViewById(R.id.et_search_username);
        btnClear = findViewById(R.id.btn_clear_username_search);
        layoutEmpty = findViewById(R.id.layout_search_empty);
        tvEmptyMsg = findViewById(R.id.tv_search_empty_msg);
        pbLoading = findViewById(R.id.pb_search_loading);

        RecyclerView rv = findViewById(R.id.rv_search_users);
        rv.setLayoutManager(new LinearLayoutManager(this));
        adapter = new HiddenChatUserSearchAdapter(new HiddenChatUserSearchAdapter.OnUserActionListener() {
            @Override
            public void onMessageClick(@NonNull ChatProfile profile) {
                startChatWithUser(profile);
            }

            @Override
            public void onMoreClick(@NonNull ChatProfile profile, @NonNull View anchor) {
                showUserOptionsMenu(profile, anchor);
            }
        });
        rv.setAdapter(adapter);

        btnClear.setOnClickListener(v -> etSearch.setText(""));
        etSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                if (searchRunnable != null) handler.removeCallbacks(searchRunnable);
                String q = s != null ? s.toString().trim() : "";
                btnClear.setVisibility(q.isEmpty() ? View.GONE : View.VISIBLE);
                if (q.isEmpty()) {
                    adapter.submitList(Collections.emptyList());
                    pbLoading.setVisibility(View.GONE);
                    layoutEmpty.setVisibility(View.VISIBLE);
                    tvEmptyMsg.setText("Type a @username to search UP Mart members.\nPhone numbers are never visible.");
                    return;
                }
                searchRunnable = () -> performSearch(q);
                handler.postDelayed(searchRunnable, 350L);
            }
        });

        String initialQuery = getIntent().getStringExtra(EXTRA_INITIAL_QUERY);
        if (!TextUtils.isEmpty(initialQuery)) {
            etSearch.setText(initialQuery);
            etSearch.setSelection(initialQuery.length());
        } else {
            etSearch.requestFocus();
        }
    }

    private void performSearch(@NonNull String query) {
        pbLoading.setVisibility(View.VISIBLE);
        layoutEmpty.setVisibility(View.GONE);

        HiddenChatRepository.getInstance(this).searchUsers(this, query, new HiddenChatRepository.ResultCallback<>() {
            @Override
            public void onSuccess(List<ChatProfile> data) {
                if (isFinishing() || isDestroyed()) return;
                pbLoading.setVisibility(View.GONE);
                adapter.submitList(data);
                if (data == null || data.isEmpty()) {
                    layoutEmpty.setVisibility(View.VISIBLE);
                    tvEmptyMsg.setText("No users found matching \"" + query + "\"");
                } else {
                    layoutEmpty.setVisibility(View.GONE);
                }
            }

            @Override
            public void onError(@NonNull String message) {
                if (isFinishing() || isDestroyed()) return;
                pbLoading.setVisibility(View.GONE);
                layoutEmpty.setVisibility(View.VISIBLE);
                tvEmptyMsg.setText(message);
            }
        });
    }

    private void startChatWithUser(@NonNull ChatProfile profile) {
        pbLoading.setVisibility(View.VISIBLE);
        HiddenChatRepository.getInstance(this).getOrCreateDirectConversation(
                this, profile.userId,
                new HiddenChatRepository.ResultCallback<>() {
                    @Override
                    public void onSuccess(String conversationId) {
                        if (isFinishing() || isDestroyed()) return;
                        pbLoading.setVisibility(View.GONE);
                        Intent intent = new Intent(HiddenChatSearchActivity.this, HiddenChatConversationActivity.class);
                        intent.putExtra(HiddenChatConversationActivity.EXTRA_CONVERSATION_ID, conversationId);
                        intent.putExtra(HiddenChatConversationActivity.EXTRA_PEER_USER_ID, profile.userId);
                        intent.putExtra(HiddenChatConversationActivity.EXTRA_PEER_USERNAME, profile.username);
                        intent.putExtra(HiddenChatConversationActivity.EXTRA_PEER_DISPLAY_NAME, profile.displayName);
                        intent.putExtra(HiddenChatConversationActivity.EXTRA_PEER_AVATAR_URL, profile.avatarUrl);
                        intent.putExtra(HiddenChatConversationActivity.EXTRA_PEER_E2EE_PUBLIC_KEY, profile.e2eePublicKey);
                        intent.putExtra(HiddenChatConversationActivity.EXTRA_PEER_IS_ONLINE, profile.isOnline);
                        intent.putExtra(HiddenChatConversationActivity.EXTRA_PEER_LAST_SEEN, profile.lastSeen);
                        startActivity(intent);
                        finish();
                    }

                    @Override
                    public void onError(@NonNull String message) {
                        if (isFinishing() || isDestroyed()) return;
                        pbLoading.setVisibility(View.GONE);
                        Toast.makeText(HiddenChatSearchActivity.this, message, Toast.LENGTH_LONG).show();
                    }
                });
    }

    private void showUserOptionsMenu(@NonNull ChatProfile profile, @NonNull View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add(0, 1, 0, profile.isBlockedByMe ? "Unblock @" + profile.username : "Block @" + profile.username);
        menu.getMenu().add(0, 2, 1, "Report @" + profile.username);
        menu.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 1) {
                toggleBlock(profile);
                return true;
            } else if (item.getItemId() == 2) {
                showReportDialog(profile);
                return true;
            }
            return false;
        });
        menu.show();
    }

    private void toggleBlock(@NonNull ChatProfile profile) {
        HiddenChatRepository repo = HiddenChatRepository.getInstance(this);
        if (profile.isBlockedByMe) {
            repo.unblockUser(this, profile.userId, new HiddenChatRepository.ResultCallback<>() {
                @Override
                public void onSuccess(Void data) {
                    Toast.makeText(HiddenChatSearchActivity.this, "Unblocked @" + profile.username, Toast.LENGTH_SHORT).show();
                    String q = etSearch.getText() != null ? etSearch.getText().toString().trim() : "";
                    if (!q.isEmpty()) performSearch(q);
                }

                @Override
                public void onError(@NonNull String message) {
                    Toast.makeText(HiddenChatSearchActivity.this, message, Toast.LENGTH_SHORT).show();
                }
            });
        } else {
            new AlertDialog.Builder(this)
                    .setTitle("Block @" + profile.username + "?")
                    .setMessage("They won't be able to send you messages or start a chat with you.")
                    .setPositiveButton("Block", (d, w) -> repo.blockUser(this, profile.userId,
                            new HiddenChatRepository.ResultCallback<>() {
                                @Override
                                public void onSuccess(Void data) {
                                    Toast.makeText(HiddenChatSearchActivity.this, "Blocked @" + profile.username, Toast.LENGTH_SHORT).show();
                                    String q = etSearch.getText() != null ? etSearch.getText().toString().trim() : "";
                                    if (!q.isEmpty()) performSearch(q);
                                }

                                @Override
                                public void onError(@NonNull String message) {
                                    Toast.makeText(HiddenChatSearchActivity.this, message, Toast.LENGTH_SHORT).show();
                                }
                            }))
                    .setNegativeButton("Cancel", null)
                    .show();
        }
    }

    private void showReportDialog(@NonNull ChatProfile profile) {
        String[] reasons = new String[]{
                "Spam or unwanted messages",
                "Harassment or abuse",
                "Impersonation",
                "Inappropriate content"
        };
        final int[] selected = {0};
        new AlertDialog.Builder(this)
                .setTitle("Report @" + profile.username)
                .setSingleChoiceItems(reasons, 0, (d, which) -> selected[0] = which)
                .setPositiveButton("Submit Report", (d, w) -> HiddenChatRepository.getInstance(this)
                        .reportUser(this, profile.userId, null, null, reasons[selected[0]], "",
                                new HiddenChatRepository.ResultCallback<>() {
                                    @Override
                                    public void onSuccess(Void data) {
                                        Toast.makeText(HiddenChatSearchActivity.this,
                                                "Report submitted. Thank you for helping keep UP Mart safe.", Toast.LENGTH_LONG).show();
                                    }

                                    @Override
                                    public void onError(@NonNull String message) {
                                        Toast.makeText(HiddenChatSearchActivity.this, message, Toast.LENGTH_SHORT).show();
                                    }
                                }))
                .setNegativeButton("Cancel", null)
                .show();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (searchRunnable != null) handler.removeCallbacks(searchRunnable);
    }
}
