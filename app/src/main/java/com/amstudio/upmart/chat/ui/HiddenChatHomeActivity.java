package com.amstudio.upmart.chat.ui;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import com.amstudio.upmart.R;
import com.amstudio.upmart.chat.api.HiddenChatAuthHelper;
import com.amstudio.upmart.chat.api.HiddenChatRepository;
import com.amstudio.upmart.chat.api.SupabaseRealtimeClient;
import com.amstudio.upmart.chat.api.ZegoChatClient;
import com.amstudio.upmart.chat.models.ChatConversationItem;
import com.amstudio.upmart.chat.models.ChatProfile;
import com.amstudio.upmart.chat.security.HiddenChatLockManager;
import com.amstudio.upmart.chat.utils.HiddenChatThemeHelper;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public class HiddenChatHomeActivity extends AppCompatActivity {

    public static final String EXTRA_EXIT_TO_PROFILE = "extra_exit_to_profile";

    private TextView tvMyHandle, tvEmptyTitle, tvEmptySubtitle, tvRequestsCount;
    private TextView tvSearchChatsHeader, tvSearchEmpty;
    private EditText etSearch;
    private ImageButton btnClearSearch;
    private View layoutEmpty, layoutSearchResults, cardRequests;
    private ProgressBar pbLoading, pbSearchPeople;
    private SwipeRefreshLayout swipeRefresh;

    private HiddenChatConversationListAdapter adapter;
    private HiddenChatConversationListAdapter searchChatsAdapter;
    private HiddenChatUserSearchAdapter searchPeopleAdapter;
    private final List<ChatConversationItem> allConversations = new ArrayList<>();
    private final List<ChatConversationItem> incomingRequests = new ArrayList<>();
    private String currentUserId = "";
    private SupabaseRealtimeClient realtimeClient;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable searchRunnable;
    private boolean profileVerified = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        HiddenChatThemeHelper.applyLocalTheme(this);
        super.onCreate(savedInstanceState);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        setContentView(R.layout.activity_hidden_chat_home);
        HiddenChatThemeHelper.applyChatSystemBars(this, R.id.chat_home_root, R.id.status_bar_bg);

        if (getIntent().getBooleanExtra(EXTRA_EXIT_TO_PROFILE, false)) {
            exitAndLockToProfile();
            return;
        }
        initViews();
        verifyProfileAndLoad();
    }

    @Override
    protected void onNewIntent(@NonNull Intent intent) {
        super.onNewIntent(intent);
        if (intent.getBooleanExtra(EXTRA_EXIT_TO_PROFILE, false)) {
            exitAndLockToProfile();
        }
    }

    private void initViews() {
        tvMyHandle = findViewById(R.id.tv_my_chat_handle);
        tvEmptyTitle = findViewById(R.id.tv_chats_empty_title);
        tvEmptySubtitle = findViewById(R.id.tv_chats_empty_subtitle);
        tvRequestsCount = findViewById(R.id.tv_message_requests_count);
        tvSearchChatsHeader = findViewById(R.id.tv_search_chats_header);
        tvSearchEmpty = findViewById(R.id.tv_search_empty);
        etSearch = findViewById(R.id.et_chat_home_search);
        btnClearSearch = findViewById(R.id.btn_clear_home_search);
        layoutEmpty = findViewById(R.id.layout_chats_empty);
        layoutSearchResults = findViewById(R.id.layout_search_results);
        cardRequests = findViewById(R.id.card_message_requests);
        pbLoading = findViewById(R.id.pb_chats_loading);
        pbSearchPeople = findViewById(R.id.pb_search_people);
        swipeRefresh = findViewById(R.id.swipe_refresh_chats);
        cardRequests.setOnClickListener(v -> showRequestsPicker());

        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                String q = etSearch.getText() != null ? etSearch.getText().toString().trim() : "";
                if (!q.isEmpty()) {
                    etSearch.setText("");
                } else {
                    exitAndLockToProfile();
                }
            }
        });

        findViewById(R.id.btn_chat_home_back).setOnClickListener(v -> exitAndLockToProfile());
        findViewById(R.id.btn_chat_settings).setOnClickListener(v ->
                startActivity(new Intent(this, HiddenChatSettingsActivity.class)));

        View.OnClickListener focusSearch = v -> focusSearchBar();
        findViewById(R.id.fab_new_chat).setOnClickListener(focusSearch);
        findViewById(R.id.btn_empty_new_chat).setOnClickListener(focusSearch);

        RecyclerView rv = findViewById(R.id.rv_conversations);
        rv.setLayoutManager(new LinearLayoutManager(this));
        adapter = new HiddenChatConversationListAdapter(this::openConversation);
        rv.setAdapter(adapter);

        RecyclerView rvSearchChats = findViewById(R.id.rv_search_chats);
        rvSearchChats.setLayoutManager(new LinearLayoutManager(this));
        searchChatsAdapter = new HiddenChatConversationListAdapter(this::openConversation);
        rvSearchChats.setAdapter(searchChatsAdapter);

        RecyclerView rvSearchPeople = findViewById(R.id.rv_search_people);
        rvSearchPeople.setLayoutManager(new LinearLayoutManager(this));
        searchPeopleAdapter = new HiddenChatUserSearchAdapter(this::startChatWithUser, false);
        rvSearchPeople.setAdapter(searchPeopleAdapter);

        swipeRefresh.setColorSchemeResources(R.color.chat_accent);
        swipeRefresh.setOnRefreshListener(() -> {
            ZegoChatClient.getInstance(this).resetZegoAvailability();
            loadConversations();
        });

        btnClearSearch.setOnClickListener(v -> etSearch.setText(""));
        etSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                if (searchRunnable != null) handler.removeCallbacks(searchRunnable);
                String q = s != null ? s.toString().trim() : "";
                btnClearSearch.setVisibility(q.isEmpty() ? View.GONE : View.VISIBLE);
                if (q.isEmpty()) {
                    layoutSearchResults.setVisibility(View.GONE);
                    swipeRefresh.setVisibility(View.VISIBLE);
                    searchChatsAdapter.submitList(Collections.emptyList());
                    searchPeopleAdapter.submitList(Collections.emptyList());
                    updateEmptyState();
                    return;
                }

                swipeRefresh.setVisibility(View.GONE);
                layoutEmpty.setVisibility(View.GONE);
                layoutSearchResults.setVisibility(View.VISIBLE);
                filterLocalChats(q);
                pbSearchPeople.setVisibility(View.VISIBLE);
                tvSearchEmpty.setVisibility(View.GONE);
                searchRunnable = () -> searchGlobalUsers(q);
                handler.postDelayed(searchRunnable, 300L);
            }
        });
    }

    private void focusSearchBar() {
        etSearch.requestFocus();
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.showSoftInput(etSearch, InputMethodManager.SHOW_IMPLICIT);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        HiddenChatLockManager lockManager = new HiddenChatLockManager(this);
        if (lockManager.isLockRequired()) {
            startActivity(new Intent(this, HiddenChatLockActivity.class));
            finish();
            return;
        }
        if (profileVerified) {
            HiddenChatRepository.getInstance(this).updatePresence(this, true);
            loadConversations();
            connectRealtimeInbox();
        }
    }

    private void exitAndLockToProfile() {
        new HiddenChatLockManager(this).lockNow();
        finish();
    }

    @Override
    protected void onPause() {
        super.onPause();
        ZegoChatClient.getInstance(this).setInboxListener(null);
        if (realtimeClient != null) {
            realtimeClient.disconnect();
        }
        if (profileVerified) {
            HiddenChatRepository.getInstance(this).updatePresence(this, false);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (searchRunnable != null) handler.removeCallbacks(searchRunnable);
    }

    private void verifyProfileAndLoad() {
        pbLoading.setVisibility(View.VISIBLE);
        layoutEmpty.setVisibility(View.GONE);
        HiddenChatRepository.getInstance(this).fetchMyProfile(this, new HiddenChatRepository.ResultCallback<>() {
            @Override
            public void onSuccess(ChatProfile profile) {
                if (isFinishing() || isDestroyed()) return;
                if (profile == null || TextUtils.isEmpty(profile.username)) {
                    startActivity(new Intent(HiddenChatHomeActivity.this, HiddenChatUsernameActivity.class));
                    finish();
                    return;
                }
                profileVerified = true;
                currentUserId = profile.userId != null ? profile.userId : "";
                new HiddenChatLockManager(HiddenChatHomeActivity.this)
                        .setCachedUsername(profile.userId, profile.username);
                HiddenChatRepository repo = HiddenChatRepository.getInstance(HiddenChatHomeActivity.this);
                repo.ensureE2eeKeyPublished(HiddenChatHomeActivity.this, profile);
                repo.ensureMessageRequestsEnabled(HiddenChatHomeActivity.this);
                repo.updatePresence(HiddenChatHomeActivity.this, true);
                tvMyHandle.setText("@" + profile.username);
                loadConversations();
                connectRealtimeInbox();
            }

            @Override
            public void onError(@NonNull String message) {
                if (isFinishing() || isDestroyed()) return;
                pbLoading.setVisibility(View.GONE);
                Toast.makeText(HiddenChatHomeActivity.this, message, Toast.LENGTH_LONG).show();
                layoutEmpty.setVisibility(View.VISIBLE);
                tvEmptyTitle.setText("Unable to connect");
                tvEmptySubtitle.setText(message);
            }
        });
    }

    private void loadConversations() {
        HiddenChatRepository.getInstance(this).listConversations(this, new HiddenChatRepository.ResultCallback<>() {
            @Override
            public void onSuccess(List<ChatConversationItem> data) {
                if (isFinishing() || isDestroyed()) return;
                pbLoading.setVisibility(View.GONE);
                swipeRefresh.setRefreshing(false);
                allConversations.clear();
                incomingRequests.clear();
                if (data != null) {
                    for (ChatConversationItem item : data) {
                        if ("declined".equalsIgnoreCase(item.requestStatus)) {
                            continue;
                        }
                        boolean isPending = "pending".equalsIgnoreCase(item.requestStatus);
                        boolean isIncoming = isPending
                                && !TextUtils.isEmpty(item.requestSenderId)
                                && !currentUserId.equals(item.requestSenderId);
                        if (isIncoming) {
                            if (!TextUtils.isEmpty(item.lastMessageAt)
                                    || !TextUtils.isEmpty(item.lastMessagePreview)
                                    || !TextUtils.isEmpty(item.lastSenderId)) {
                                incomingRequests.add(item);
                            }
                        } else {
                            allConversations.add(item);
                        }
                    }
                }
                if (incomingRequests.isEmpty()) {
                    cardRequests.setVisibility(View.GONE);
                } else {
                    cardRequests.setVisibility(View.VISIBLE);
                    tvRequestsCount.setText("Message Requests (" + incomingRequests.size() + ")");
                }
                adapter.submitList(allConversations);
                String q = etSearch.getText() != null ? etSearch.getText().toString().trim() : "";
                if (q.isEmpty()) {
                    updateEmptyState();
                } else {
                    filterLocalChats(q);
                }
            }

            @Override
            public void onError(@NonNull String message) {
                if (isFinishing() || isDestroyed()) return;
                pbLoading.setVisibility(View.GONE);
                swipeRefresh.setRefreshing(false);
                Toast.makeText(HiddenChatHomeActivity.this, message, Toast.LENGTH_SHORT).show();
                updateEmptyState();
            }
        });
    }

    private void showRequestsPicker() {
        if (incomingRequests.isEmpty()) return;
        if (incomingRequests.size() == 1) {
            openConversation(incomingRequests.get(0));
            return;
        }
        String[] labels = new String[incomingRequests.size()];
        for (int i = 0; i < incomingRequests.size(); i++) {
            ChatConversationItem req = incomingRequests.get(i);
            labels[i] = req.getPeerHandle() + " — Tap to view message";
        }
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Message Requests")
                .setItems(labels, (d, which) -> openConversation(incomingRequests.get(which)))
                .setNegativeButton("Close", null)
                .show();
    }

    private void updateEmptyState() {
        if (allConversations.isEmpty()) {
            layoutEmpty.setVisibility(View.VISIBLE);
            tvEmptyTitle.setText("No chats yet");
            tvEmptySubtitle.setText("Search any @username above to start chatting.");
        } else {
            layoutEmpty.setVisibility(View.GONE);
        }
    }

    private void filterLocalChats(@NonNull String query) {
        String lower = query.toLowerCase(Locale.US);
        if (lower.startsWith("@")) lower = lower.substring(1);
        List<ChatConversationItem> filtered = new ArrayList<>();
        for (ChatConversationItem item : allConversations) {
            String u = item.peerUsername != null ? item.peerUsername.toLowerCase(Locale.US) : "";
            String d = item.peerDisplayName != null ? item.peerDisplayName.toLowerCase(Locale.US) : "";
            if (u.contains(lower) || d.contains(lower)) {
                filtered.add(item);
            }
        }
        searchChatsAdapter.submitList(filtered);
        tvSearchChatsHeader.setVisibility(filtered.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void searchGlobalUsers(@NonNull String query) {
        HiddenChatRepository.getInstance(this).searchUsers(this, query, new HiddenChatRepository.ResultCallback<>() {
            @Override
            public void onSuccess(List<ChatProfile> data) {
                if (isFinishing() || isDestroyed()) return;
                String current = etSearch.getText() != null ? etSearch.getText().toString().trim() : "";
                if (!query.equals(current)) return;

                pbSearchPeople.setVisibility(View.GONE);
                List<ChatProfile> list = data != null ? data : Collections.emptyList();
                searchPeopleAdapter.submitList(list);
                tvSearchEmpty.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
                if (list.isEmpty()) {
                    tvSearchEmpty.setText("No users found for \"" + query + "\"");
                }
            }

            @Override
            public void onError(@NonNull String message) {
                if (isFinishing() || isDestroyed()) return;
                pbSearchPeople.setVisibility(View.GONE);
                searchPeopleAdapter.submitList(Collections.emptyList());
                tvSearchEmpty.setVisibility(View.VISIBLE);
                tvSearchEmpty.setText(message);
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
                        etSearch.setText("");
                        Intent intent = new Intent(HiddenChatHomeActivity.this, HiddenChatConversationActivity.class);
                        intent.putExtra(HiddenChatConversationActivity.EXTRA_CONVERSATION_ID, conversationId);
                        intent.putExtra(HiddenChatConversationActivity.EXTRA_CURRENT_USER_ID, currentUserId);
                        intent.putExtra(HiddenChatConversationActivity.EXTRA_PEER_USER_ID, profile.userId);
                        intent.putExtra(HiddenChatConversationActivity.EXTRA_PEER_USERNAME, profile.username);
                        intent.putExtra(HiddenChatConversationActivity.EXTRA_PEER_DISPLAY_NAME, profile.displayName);
                        intent.putExtra(HiddenChatConversationActivity.EXTRA_PEER_AVATAR_URL, profile.avatarUrl);
                        intent.putExtra(HiddenChatConversationActivity.EXTRA_PEER_E2EE_PUBLIC_KEY, profile.e2eePublicKey);
                        intent.putExtra(HiddenChatConversationActivity.EXTRA_PEER_IS_ONLINE, profile.isOnline);
                        intent.putExtra(HiddenChatConversationActivity.EXTRA_PEER_LAST_SEEN, profile.lastSeen);
                        startActivity(intent);
                    }

                    @Override
                    public void onError(@NonNull String message) {
                        if (isFinishing() || isDestroyed()) return;
                        pbLoading.setVisibility(View.GONE);
                        Toast.makeText(HiddenChatHomeActivity.this, message, Toast.LENGTH_LONG).show();
                    }
                });
    }

    private void connectRealtimeInbox() {
        HiddenChatAuthHelper.resolveAuth(this, new HiddenChatAuthHelper.TokenCallback() {
            @Override
            public void onTokenReady(@NonNull String userId, @NonNull String bearerHeader, @NonNull String rawJwt) {
                if (isFinishing() || isDestroyed()) return;
                if (realtimeClient == null) {
                    realtimeClient = new SupabaseRealtimeClient();
                }
                realtimeClient.connectForInbox(rawJwt, userId, () -> {
                    if (!isFinishing() && !isDestroyed()) {
                        loadConversations();
                    }
                });

                ZegoChatClient zego = ZegoChatClient.getInstance(HiddenChatHomeActivity.this);
                String myHandle = new HiddenChatLockManager(HiddenChatHomeActivity.this).getCachedUsername(userId);
                zego.setInboxListener(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        loadConversations();
                    }
                });
                if (!zego.isZegoUnavailable()) {
                    zego.ensureConnected(HiddenChatHomeActivity.this, userId, myHandle, new ZegoChatClient.ConnectCallback() {
                        @Override
                        public void onConnected() {}

                        @Override
                        public void onError(@NonNull String message) {}
                    });
                }
            }

            @Override
            public void onAuthError(@NonNull String message) {}
        });
    }

    private void openConversation(@NonNull ChatConversationItem item) {
        Intent intent = new Intent(this, HiddenChatConversationActivity.class);
        intent.putExtra(HiddenChatConversationActivity.EXTRA_CONVERSATION_ID, item.conversationId);
        intent.putExtra(HiddenChatConversationActivity.EXTRA_CURRENT_USER_ID, currentUserId);
        intent.putExtra(HiddenChatConversationActivity.EXTRA_PEER_USER_ID, item.peerUserId);
        intent.putExtra(HiddenChatConversationActivity.EXTRA_PEER_USERNAME, item.peerUsername);
        intent.putExtra(HiddenChatConversationActivity.EXTRA_PEER_DISPLAY_NAME, item.peerDisplayName);
        intent.putExtra(HiddenChatConversationActivity.EXTRA_PEER_AVATAR_URL, item.peerAvatarUrl);
        intent.putExtra(HiddenChatConversationActivity.EXTRA_PEER_E2EE_PUBLIC_KEY, item.peerE2eePublicKey);
        intent.putExtra(HiddenChatConversationActivity.EXTRA_PEER_IS_ONLINE, item.peerIsOnline);
        intent.putExtra(HiddenChatConversationActivity.EXTRA_PEER_LAST_SEEN, item.peerLastSeen);
        intent.putExtra(HiddenChatConversationActivity.EXTRA_DISAPPEARING_SECONDS, item.disappearingSeconds);
        intent.putExtra(HiddenChatConversationActivity.EXTRA_IS_MUTED, item.isMuted);
        intent.putExtra(HiddenChatConversationActivity.EXTRA_HIDE_PREVIEW, item.hidePreview);
        intent.putExtra(HiddenChatConversationActivity.EXTRA_REQUEST_ID, item.requestId);
        intent.putExtra(HiddenChatConversationActivity.EXTRA_REQUEST_SENDER_ID, item.requestSenderId);
        intent.putExtra(HiddenChatConversationActivity.EXTRA_REQUEST_STATUS, item.requestStatus);
        intent.putExtra(HiddenChatConversationActivity.EXTRA_IS_BLOCKED_BY_ME, item.isBlockedByMe);
        intent.putExtra(HiddenChatConversationActivity.EXTRA_HAS_BLOCKED_ME, item.hasBlockedMe);
        startActivity(intent);
    }
}
