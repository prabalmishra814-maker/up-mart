package com.amstudio.upmart.chat.ui;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.amstudio.upmart.R;
import com.amstudio.upmart.api.SessionManager;
import com.amstudio.upmart.chat.api.HiddenChatAuthHelper;
import com.amstudio.upmart.chat.api.HiddenChatRepository;
import com.amstudio.upmart.chat.api.SupabaseRealtimeClient;
import com.amstudio.upmart.chat.api.ZegoChatClient;
import com.amstudio.upmart.chat.models.ChatConversationRequestState;
import com.amstudio.upmart.chat.models.ChatMessage;
import com.amstudio.upmart.chat.models.ChatProfile;
import com.amstudio.upmart.chat.utils.HiddenChatThemeHelper;
import com.amstudio.upmart.chat.utils.HiddenChatTimeUtils;
import com.bumptech.glide.Glide;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import java.util.List;

public class HiddenChatConversationActivity extends AppCompatActivity {

    public static final String EXTRA_CONVERSATION_ID = "extra_conversation_id";
    public static final String EXTRA_PEER_USER_ID = "extra_peer_user_id";
    public static final String EXTRA_PEER_USERNAME = "extra_peer_username";
    public static final String EXTRA_PEER_DISPLAY_NAME = "extra_peer_display_name";
    public static final String EXTRA_PEER_AVATAR_URL = "extra_peer_avatar_url";
    public static final String EXTRA_PEER_E2EE_PUBLIC_KEY = "extra_peer_e2ee_public_key";
    public static final String EXTRA_PEER_IS_ONLINE = "extra_peer_is_online";
    public static final String EXTRA_PEER_LAST_SEEN = "extra_peer_last_seen";
    public static final String EXTRA_DISAPPEARING_SECONDS = "extra_disappearing_seconds";
    public static final String EXTRA_IS_MUTED = "extra_is_muted";
    public static final String EXTRA_HIDE_PREVIEW = "extra_hide_preview";
    public static final String EXTRA_REQUEST_ID = "extra_request_id";
    public static final String EXTRA_REQUEST_SENDER_ID = "extra_request_sender_id";
    public static final String EXTRA_REQUEST_STATUS = "extra_request_status";
    public static final String EXTRA_IS_BLOCKED_BY_ME = "extra_is_blocked_by_me";
    public static final String EXTRA_HAS_BLOCKED_ME = "extra_has_blocked_me";

    private static final String[] QUICK_EMOJIS = new String[]{
            "😀", "😂", "😍", "🥰", "😎", "🤩", "🙏", "👍", "🔥", "❤️",
            "🎉", "👏", "🤔", "😢", "😮", "🤝", "✨", "💯", "🥳", "🤗"
    };

    private String conversationId;
    private String peerUserId;
    private String peerUsername;
    private String peerDisplayName;
    private String peerAvatarUrl;
    private String peerE2eePublicKey;
    private boolean peerIsOnline;
    private String peerLastSeen;
    private int disappearingSeconds;
    private String requestId = "";
    private String requestSenderId = "";
    private String requestStatus = "accepted";
    private boolean isBlockedByMe;
    private boolean hasBlockedMe;
    private String currentUserId;

    private TextView tvPeerName, tvPeerStatus, tvEmpty, tvBlockedBanner;
    private ImageView ivPeerAvatar;
    private ProgressBar pbLoading, pbSendingMedia;
    private RecyclerView rvMessages;
    private EditText etMessage;
    private FloatingActionButton btnSend;
    private View layoutComposer, layoutBlockedBanner, layoutEmojiTray;
    private MaterialButton btnUnblockInline;

    private HiddenChatMessageAdapter adapter;
    private SupabaseRealtimeClient realtimeClient;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean peerTyping = false;
    private boolean sentTyping = false;

    private final Runnable clearRemoteTypingRunnable = () -> {
        peerTyping = false;
        updateStatusSubtitle();
    };

    private final Runnable stopLocalTypingRunnable = () -> {
        if (sentTyping) {
            sentTyping = false;
            ZegoChatClient.getInstance(this).sendTyping(conversationId, peerUserId, false);
            if (realtimeClient != null) realtimeClient.sendTyping(false);
        }
    };

    private final ActivityResultLauncher<PickVisualMediaRequest> pickMediaLauncher =
            registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), uri -> {
                if (uri != null) {
                    uploadAndSendPhoto(uri);
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        HiddenChatThemeHelper.applyLocalTheme(this);
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        setContentView(R.layout.activity_hidden_chat_conversation);
        HiddenChatThemeHelper.applyChatSystemBars(this, R.id.chat_conversation_root, R.id.status_bar_bg);

        readExtras();
        currentUserId = new SessionManager(this).getUserId();

        if (TextUtils.isEmpty(conversationId) || TextUtils.isEmpty(currentUserId)) {
            Toast.makeText(this, "Unable to open conversation", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        initViews();
        populateHeader();
        setupEmojiTray();
        updateBottomControlsUi();
        ensurePeerPublicKey();
        refreshRequestState();
        loadMessages();
    }

    private void readExtras() {
        Intent i = getIntent();
        conversationId = i.getStringExtra(EXTRA_CONVERSATION_ID);
        peerUserId = i.getStringExtra(EXTRA_PEER_USER_ID);
        peerUsername = i.getStringExtra(EXTRA_PEER_USERNAME);
        peerDisplayName = i.getStringExtra(EXTRA_PEER_DISPLAY_NAME);
        peerAvatarUrl = i.getStringExtra(EXTRA_PEER_AVATAR_URL);
        peerE2eePublicKey = i.getStringExtra(EXTRA_PEER_E2EE_PUBLIC_KEY);
        peerIsOnline = i.getBooleanExtra(EXTRA_PEER_IS_ONLINE, false);
        peerLastSeen = i.getStringExtra(EXTRA_PEER_LAST_SEEN);
        disappearingSeconds = i.getIntExtra(EXTRA_DISAPPEARING_SECONDS, 0);
        requestId = i.getStringExtra(EXTRA_REQUEST_ID);
        requestSenderId = i.getStringExtra(EXTRA_REQUEST_SENDER_ID);
        String reqStatusExtra = i.getStringExtra(EXTRA_REQUEST_STATUS);
        if (!TextUtils.isEmpty(reqStatusExtra)) requestStatus = reqStatusExtra;
        isBlockedByMe = i.getBooleanExtra(EXTRA_IS_BLOCKED_BY_ME, false);
        hasBlockedMe = i.getBooleanExtra(EXTRA_HAS_BLOCKED_ME, false);
    }

    private void ensurePeerPublicKey() {
        if (!TextUtils.isEmpty(peerE2eePublicKey) || TextUtils.isEmpty(peerUserId)) return;
        HiddenChatRepository.getInstance(this).fetchPeerProfile(this, peerUserId,
                new HiddenChatRepository.ResultCallback<>() {
                    @Override
                    public void onSuccess(ChatProfile profile) {
                        if (isFinishing() || isDestroyed() || profile == null) return;
                        if (!TextUtils.isEmpty(profile.e2eePublicKey)) {
                            peerE2eePublicKey = profile.e2eePublicKey;
                        }
                    }

                    @Override
                    public void onError(@NonNull String message) {}
                });
    }

    private void refreshRequestState() {
        HiddenChatRepository.getInstance(this).fetchConversationRequestState(this, conversationId,
                new HiddenChatRepository.ResultCallback<>() {
                    @Override
                    public void onSuccess(ChatConversationRequestState state) {
                        if (isFinishing() || isDestroyed()) return;
                        if (state != null) {
                            requestId = state.requestId != null ? state.requestId : "";
                            requestSenderId = state.senderId != null ? state.senderId : "";
                            requestStatus = state.status != null ? state.status : "accepted";
                        } else {
                            requestStatus = "accepted";
                        }
                        if ("pending".equalsIgnoreCase(requestStatus)
                                && !TextUtils.isEmpty(requestId)
                                && !TextUtils.isEmpty(requestSenderId)
                                && !currentUserId.equals(requestSenderId)) {
                            HiddenChatRepository.getInstance(HiddenChatConversationActivity.this)
                                    .respondMessageRequest(HiddenChatConversationActivity.this,
                                            requestId, conversationId, peerUserId, "accepted",
                                            new HiddenChatRepository.ResultCallback<>() {
                                                @Override
                                                public void onSuccess(Void data) {
                                                    requestStatus = "accepted";
                                                    updateBottomControlsUi();
                                                }

                                                @Override
                                                public void onError(@NonNull String message) {}
                                            });
                        }
                        updateBottomControlsUi();
                    }

                    @Override
                    public void onError(@NonNull String message) {}
                });
    }

    private void initViews() {
        findViewById(R.id.btn_chat_back).setOnClickListener(v -> finish());
        findViewById(R.id.btn_chat_more).setOnClickListener(this::showChatMenu);

        tvPeerName = findViewById(R.id.tv_chat_peer_name);
        tvPeerStatus = findViewById(R.id.tv_chat_peer_status);
        tvEmpty = findViewById(R.id.tv_chat_empty);
        tvBlockedBanner = findViewById(R.id.tv_blocked_banner_text);
        ivPeerAvatar = findViewById(R.id.iv_chat_peer_avatar);
        pbLoading = findViewById(R.id.pb_chat_loading);
        pbSendingMedia = findViewById(R.id.pb_sending_media);
        rvMessages = findViewById(R.id.rv_chat_messages);
        etMessage = findViewById(R.id.et_message_input);
        btnSend = findViewById(R.id.btn_send_message);
        layoutComposer = findViewById(R.id.layout_composer);
        layoutBlockedBanner = findViewById(R.id.layout_blocked_banner);
        layoutEmojiTray = findViewById(R.id.layout_emoji_tray);
        btnUnblockInline = findViewById(R.id.btn_unblock_inline);

        LinearLayoutManager lm = new LinearLayoutManager(this);
        lm.setStackFromEnd(true);
        rvMessages.setLayoutManager(lm);

        adapter = new HiddenChatMessageAdapter(currentUserId, new HiddenChatMessageAdapter.OnMessageActionListener() {
            @Override
            public void onMessageLongClick(@NonNull ChatMessage message) {
                showMessageActionSheet(message);
            }

            @Override
            public void onImageClick(@NonNull byte[] decryptedBytes) {
                HiddenChatImageViewerActivity.setPendingImageBytes(decryptedBytes);
                startActivity(new Intent(HiddenChatConversationActivity.this, HiddenChatImageViewerActivity.class));
            }
        });
        rvMessages.setAdapter(adapter);

        btnSend.setOnClickListener(v -> sendText());

        ImageButton btnEmoji = findViewById(R.id.btn_emoji_toggle);
        btnEmoji.setOnClickListener(v -> {
            boolean show = layoutEmojiTray.getVisibility() != View.VISIBLE;
            layoutEmojiTray.setVisibility(show ? View.VISIBLE : View.GONE);
        });

        findViewById(R.id.btn_attach_image).setOnClickListener(v -> {
            if (isBlockedByMe || hasBlockedMe) return;
            pickMediaLauncher.launch(new PickVisualMediaRequest.Builder()
                    .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                    .build());
        });

        btnUnblockInline.setOnClickListener(v -> unblockPeer());

        etMessage.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                if (isBlockedByMe || hasBlockedMe) return;
                boolean hasText = s != null && !TextUtils.isEmpty(s.toString().trim());
                if (hasText && !sentTyping) {
                    sentTyping = true;
                    ZegoChatClient.getInstance(HiddenChatConversationActivity.this)
                            .sendTyping(conversationId, peerUserId, true);
                    if (realtimeClient != null) realtimeClient.sendTyping(true);
                }
                handler.removeCallbacks(stopLocalTypingRunnable);
                if (hasText) {
                    handler.postDelayed(stopLocalTypingRunnable, 2200L);
                } else if (sentTyping) {
                    sentTyping = false;
                    ZegoChatClient.getInstance(HiddenChatConversationActivity.this)
                            .sendTyping(conversationId, peerUserId, false);
                    if (realtimeClient != null) realtimeClient.sendTyping(false);
                }
            }
        });
    }

    private void populateHeader() {
        String handle = !TextUtils.isEmpty(peerUsername) ? "@" + peerUsername : "Private User";
        String title = !TextUtils.isEmpty(peerDisplayName) ? peerDisplayName : handle;
        tvPeerName.setText(title);

        com.amstudio.upmart.chat.utils.HiddenChatAvatarHelper.bindAvatar(
                this, ivPeerAvatar, peerAvatarUrl, peerDisplayName, peerUsername);
        updateStatusSubtitle();
    }

    private void updateStatusSubtitle() {
        if (peerTyping) {
            tvPeerStatus.setText("typing...");
            return;
        }
        if (peerIsOnline) {
            tvPeerStatus.setText("online");
        } else if (!TextUtils.isEmpty(peerLastSeen)) {
            tvPeerStatus.setText(HiddenChatTimeUtils.formatLastSeen(peerLastSeen));
        } else if (!TextUtils.isEmpty(peerUsername)) {
            tvPeerStatus.setText("@" + peerUsername);
        } else {
            tvPeerStatus.setText("");
        }
    }

    private void setupEmojiTray() {
        LinearLayout row = findViewById(R.id.container_emoji_row);
        row.removeAllViews();
        int pad = (int) (10 * getResources().getDisplayMetrics().density);
        for (String emoji : QUICK_EMOJIS) {
            TextView tv = new TextView(this);
            tv.setText(emoji);
            tv.setTextSize(24f);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(pad, pad / 2, pad, pad / 2);
            tv.setOnClickListener(v -> {
                int start = Math.max(etMessage.getSelectionStart(), 0);
                int end = Math.max(etMessage.getSelectionEnd(), 0);
                Editable text = etMessage.getText();
                if (text != null) {
                    text.replace(Math.min(start, end), Math.max(start, end), emoji);
                }
            });
            row.addView(tv);
        }
    }

    private void updateBottomControlsUi() {
        layoutBlockedBanner.setVisibility(View.GONE);
        layoutComposer.setVisibility(View.GONE);

        if (isBlockedByMe) {
            layoutBlockedBanner.setVisibility(View.VISIBLE);
            tvBlockedBanner.setText("You blocked @" + peerUsername + ".");
            btnUnblockInline.setVisibility(View.VISIBLE);
            layoutEmojiTray.setVisibility(View.GONE);
            return;
        }
        if (hasBlockedMe) {
            layoutBlockedBanner.setVisibility(View.VISIBLE);
            tvBlockedBanner.setText("You can no longer message this user.");
            btnUnblockInline.setVisibility(View.GONE);
            layoutEmojiTray.setVisibility(View.GONE);
            return;
        }

        layoutComposer.setVisibility(View.VISIBLE);
    }

    @Override
    protected void onResume() {
        super.onResume();
        HiddenChatRepository repo = HiddenChatRepository.getInstance(this);
        repo.updatePresence(this, true);
        repo.markDelivered(this, conversationId);
        repo.markRead(this, conversationId, peerUserId);
        refreshRequestState();
        connectRealtime();
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(stopLocalTypingRunnable);
        handler.removeCallbacks(clearRemoteTypingRunnable);
        ZegoChatClient zego = ZegoChatClient.getInstance(this);
        if (sentTyping) {
            sentTyping = false;
            zego.sendTyping(conversationId, peerUserId, false);
            if (realtimeClient != null) realtimeClient.sendTyping(false);
        }
        if (realtimeClient != null) {
            realtimeClient.disconnect();
        }
        zego.setConversationListener(null, null, null);
        HiddenChatRepository.getInstance(this).updatePresence(this, false);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (adapter != null) {
            adapter.wipeAllFromMemory();
        }
    }

    private void loadMessages() {
        pbLoading.setVisibility(View.VISIBLE);
        HiddenChatRepository repo = HiddenChatRepository.getInstance(this);
        repo.fetchMessages(this, conversationId, peerUserId, disappearingSeconds,
                new HiddenChatRepository.ResultCallback<>() {
                    @Override
                    public void onSuccess(List<ChatMessage> data) {
                        if (isFinishing() || isDestroyed()) return;
                        pbLoading.setVisibility(View.GONE);
                        adapter.setMessages(data);
                        tvEmpty.setText("No messages yet. Say hello!");
                        tvEmpty.setVisibility(data.isEmpty() ? View.VISIBLE : View.GONE);
                        if (!data.isEmpty()) {
                            rvMessages.scrollToPosition(data.size() - 1);
                        }
                        repo.markDelivered(HiddenChatConversationActivity.this, conversationId);
                        repo.markRead(HiddenChatConversationActivity.this, conversationId, peerUserId);
                        updateBottomControlsUi();
                    }

                    @Override
                    public void onError(@NonNull String message) {
                        if (isFinishing() || isDestroyed()) return;
                        pbLoading.setVisibility(View.GONE);
                        if (adapter.getItemCount() == 0) {
                            tvEmpty.setVisibility(View.VISIBLE);
                        }
                        Toast.makeText(HiddenChatConversationActivity.this, message, Toast.LENGTH_LONG).show();
                    }
                });
    }

    private void connectRealtime() {
        HiddenChatAuthHelper.resolveAuth(this, new HiddenChatAuthHelper.TokenCallback() {
            @Override
            public void onTokenReady(@NonNull String userId, @NonNull String bearerHeader, @NonNull String rawJwt) {
                if (isFinishing() || isDestroyed()) return;

                if (realtimeClient == null) {
                    realtimeClient = new SupabaseRealtimeClient();
                }
                realtimeClient.connectForConversation(rawJwt, userId, conversationId, new SupabaseRealtimeClient.ConversationListener() {
                    @Override
                    public void onMessageInserted(@NonNull ChatMessage message) {
                        if (isFinishing() || isDestroyed()) return;
                        HiddenChatRepository repo = HiddenChatRepository.getInstance(HiddenChatConversationActivity.this);
                        repo.decryptSingleMessageInPlace(HiddenChatConversationActivity.this, currentUserId, message);
                        tvEmpty.setVisibility(View.GONE);
                        adapter.addOrUpdateMessage(message);
                        rvMessages.smoothScrollToPosition(Math.max(0, adapter.getItemCount() - 1));
                        if (!currentUserId.equals(message.senderId)) {
                            repo.markRead(HiddenChatConversationActivity.this, conversationId, peerUserId);
                        }
                        updateBottomControlsUi();
                    }

                    @Override
                    public void onMessageUpdated(@NonNull ChatMessage message) {
                        if (isFinishing() || isDestroyed()) return;
                        HiddenChatRepository.getInstance(HiddenChatConversationActivity.this)
                                .decryptSingleMessageInPlace(HiddenChatConversationActivity.this, currentUserId, message);
                        adapter.addOrUpdateMessage(message);
                    }

                    @Override
                    public void onTypingChanged(@NonNull String uid, boolean isTyping) {
                        if (isFinishing() || isDestroyed()) return;
                        peerTyping = isTyping;
                        updateStatusSubtitle();
                        handler.removeCallbacks(clearRemoteTypingRunnable);
                        if (isTyping) {
                            handler.postDelayed(clearRemoteTypingRunnable, 4000L);
                        }
                    }

                    @Override
                    public void onRequestStatusChanged(@NonNull String status) {
                        if (isFinishing() || isDestroyed()) return;
                        requestStatus = status;
                        updateBottomControlsUi();
                    }

                    @Override
                    public void onConnectionStateChanged(boolean connected) {}
                });

                ZegoChatClient zego = ZegoChatClient.getInstance(HiddenChatConversationActivity.this);
                zego.setConversationListener(conversationId, peerUserId, new ZegoChatClient.ConversationListener() {
                    @Override
                    public void onMessageReceived(@NonNull ChatMessage message) {
                        if (isFinishing() || isDestroyed()) return;
                        tvEmpty.setVisibility(View.GONE);
                        adapter.addOrUpdateMessage(message);
                        rvMessages.smoothScrollToPosition(Math.max(0, adapter.getItemCount() - 1));
                        if (!currentUserId.equals(message.senderId)) {
                            HiddenChatRepository.getInstance(HiddenChatConversationActivity.this)
                                    .markRead(HiddenChatConversationActivity.this, conversationId, peerUserId);
                        }
                        updateBottomControlsUi();
                    }

                    @Override
                    public void onMessageDeleted(@NonNull String messageId) {
                        if (isFinishing() || isDestroyed()) return;
                        adapter.removeMessageById(messageId);
                        if (adapter.getItemCount() == 0) {
                            tvEmpty.setVisibility(View.VISIBLE);
                        }
                    }

                    @Override
                    public void onConversationBurned() {
                        if (isFinishing() || isDestroyed()) return;
                        adapter.wipeAllFromMemory();
                        tvEmpty.setVisibility(View.VISIBLE);
                    }

                    @Override
                    public void onMessagesReadByPeer() {
                        if (isFinishing() || isDestroyed()) return;
                        adapter.markAllOutgoingAsRead();
                    }

                    @Override
                    public void onTypingChanged(boolean isTyping) {
                        if (isFinishing() || isDestroyed()) return;
                        peerTyping = isTyping;
                        updateStatusSubtitle();
                        handler.removeCallbacks(clearRemoteTypingRunnable);
                        if (isTyping) {
                            handler.postDelayed(clearRemoteTypingRunnable, 4000L);
                        }
                    }

                    @Override
                    public void onRequestStatusChanged(@NonNull String status) {
                        if (isFinishing() || isDestroyed()) return;
                        requestStatus = status;
                        updateBottomControlsUi();
                    }
                });

                if (!zego.isZegoUnavailable()) {
                    String myHandle = new com.amstudio.upmart.chat.security.HiddenChatLockManager(
                            HiddenChatConversationActivity.this).getCachedUsername(userId);
                    zego.ensureConnected(HiddenChatConversationActivity.this, userId, myHandle,
                            new ZegoChatClient.ConnectCallback() {
                                @Override
                                public void onConnected() {
                                    if (!isFinishing() && !isDestroyed()) {
                                        HiddenChatRepository.getInstance(HiddenChatConversationActivity.this)
                                                .markRead(HiddenChatConversationActivity.this, conversationId, peerUserId);
                                    }
                                }

                                @Override
                                public void onError(@NonNull String message) {}
                            });
                }
            }

            @Override
            public void onAuthError(@NonNull String message) {}
        });
    }

    private void sendText() {
        String text = etMessage.getText() != null ? etMessage.getText().toString().trim() : "";
        android.util.Log.d("UPmartChat", "sendText clicked textLen=" + text.length()
                + " peerPubPresent=" + !TextUtils.isEmpty(peerE2eePublicKey));
        if (TextUtils.isEmpty(text)) return;

        if (TextUtils.isEmpty(peerE2eePublicKey)) {
            btnSend.setEnabled(false);
            HiddenChatRepository.getInstance(this).fetchPeerProfile(this, peerUserId,
                    new HiddenChatRepository.ResultCallback<>() {
                        @Override
                        public void onSuccess(ChatProfile profile) {
                            if (isFinishing() || isDestroyed()) return;
                            btnSend.setEnabled(true);
                            if (profile != null && !TextUtils.isEmpty(profile.e2eePublicKey)) {
                                peerE2eePublicKey = profile.e2eePublicKey;
                                sendText();
                            } else {
                                android.util.Log.w("UPmartChat", "Peer missing E2EE public key for " + peerUserId);
                                Toast.makeText(HiddenChatConversationActivity.this,
                                        "Recipient hasn't opened Hidden Space yet to enable encryption.",
                                        Toast.LENGTH_LONG).show();
                            }
                        }

                        @Override
                        public void onError(@NonNull String message) {
                            if (isFinishing() || isDestroyed()) return;
                            btnSend.setEnabled(true);
                            android.util.Log.e("UPmartChat", "fetchPeerProfile error: " + message);
                            Toast.makeText(HiddenChatConversationActivity.this, message, Toast.LENGTH_SHORT).show();
                        }
                    });
            return;
        }

        etMessage.setText("");
        if (sentTyping) {
            sentTyping = false;
            ZegoChatClient.getInstance(this).sendTyping(conversationId, peerUserId, false);
            if (realtimeClient != null) realtimeClient.sendTyping(false);
        }

        HiddenChatRepository.getInstance(this).sendEncryptedTextMessage(
                this, conversationId, peerUserId, peerE2eePublicKey, text,
                new HiddenChatRepository.ResultCallback<>() {
                    @Override
                    public void onSuccess(ChatMessage msg) {
                        if (isFinishing() || isDestroyed()) return;
                        android.util.Log.d("UPmartChat", "sendEncryptedTextMessage SUCCESS msgId=" + msg.id);
                        tvEmpty.setVisibility(View.GONE);
                        adapter.addOrUpdateMessage(msg);
                        rvMessages.smoothScrollToPosition(Math.max(0, adapter.getItemCount() - 1));
                        updateBottomControlsUi();
                    }

                    @Override
                    public void onError(@NonNull String message) {
                        if (isFinishing() || isDestroyed()) return;
                        android.util.Log.e("UPmartChat", "sendEncryptedTextMessage ERROR: " + message);
                        etMessage.setText(text);
                        etMessage.setSelection(text.length());
                        Toast.makeText(HiddenChatConversationActivity.this, message, Toast.LENGTH_LONG).show();
                    }
                });
    }

    private void uploadAndSendPhoto(@NonNull Uri uri) {
        if (TextUtils.isEmpty(peerE2eePublicKey)) {
            Toast.makeText(this, "Recipient hasn't activated E2EE keys yet.", Toast.LENGTH_SHORT).show();
            return;
        }
        setMediaUploading(true);
        HiddenChatRepository.getInstance(this).uploadAndSendEncryptedImage(
                this, conversationId, peerUserId, peerE2eePublicKey, uri,
                new HiddenChatRepository.ResultCallback<>() {
                    @Override
                    public void onSuccess(ChatMessage msg) {
                        if (isFinishing() || isDestroyed()) return;
                        setMediaUploading(false);
                        tvEmpty.setVisibility(View.GONE);
                        adapter.addOrUpdateMessage(msg);
                        rvMessages.smoothScrollToPosition(Math.max(0, adapter.getItemCount() - 1));
                        updateBottomControlsUi();
                    }

                    @Override
                    public void onError(@NonNull String message) {
                        if (isFinishing() || isDestroyed()) return;
                        setMediaUploading(false);
                        Toast.makeText(HiddenChatConversationActivity.this, message, Toast.LENGTH_LONG).show();
                    }
                });
    }

    private void setMediaUploading(boolean uploading) {
        btnSend.setVisibility(uploading ? View.INVISIBLE : View.VISIBLE);
        pbSendingMedia.setVisibility(uploading ? View.VISIBLE : View.GONE);
    }

    private void showMessageActionSheet(@NonNull ChatMessage msg) {
        boolean isMine = currentUserId.equals(msg.senderId);
        boolean canCopy = !msg.deletedForEveryone && !msg.decryptionFailed
                && "text".equalsIgnoreCase(msg.messageType) && !TextUtils.isEmpty(msg.content);
        boolean canDeleteForAll = isMine && !msg.deletedForEveryone;

        java.util.List<String> options = new java.util.ArrayList<>();
        if (canCopy) options.add("Copy text");
        options.add("Delete for me");
        if (canDeleteForAll) options.add("Delete for everyone");

        new AlertDialog.Builder(this)
                .setItems(options.toArray(new String[0]), (d, which) -> {
                    String chosen = options.get(which);
                    if ("Copy text".equals(chosen)) {
                        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                        if (cm != null) {
                            cm.setPrimaryClip(ClipData.newPlainText("Message", msg.content));
                            Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show();
                        }
                    } else if ("Delete for me".equals(chosen)) {
                        deleteForMe(msg);
                    } else if ("Delete for everyone".equals(chosen)) {
                        deleteForEveryone(msg);
                    }
                })
                .show();
    }

    private void deleteForMe(@NonNull ChatMessage msg) {
        HiddenChatRepository.getInstance(this).deleteMessageForMe(this, peerUserId, msg,
                new HiddenChatRepository.ResultCallback<>() {
                    @Override
                    public void onSuccess(Void data) {
                        if (!isFinishing() && !isDestroyed()) {
                            adapter.removeMessageById(msg.id);
                        }
                    }

                    @Override
                    public void onError(@NonNull String message) {
                        Toast.makeText(HiddenChatConversationActivity.this, message, Toast.LENGTH_SHORT).show();
                    }
                });
    }

    private void deleteForEveryone(@NonNull ChatMessage msg) {
        HiddenChatRepository.getInstance(this).deleteMessageForEveryone(this, conversationId, peerUserId, msg,
                new HiddenChatRepository.ResultCallback<>() {
                    @Override
                    public void onSuccess(Void data) {
                        if (!isFinishing() && !isDestroyed()) {
                            adapter.removeMessageById(msg.id);
                            Toast.makeText(HiddenChatConversationActivity.this, "Message permanently deleted", Toast.LENGTH_SHORT).show();
                        }
                    }

                    @Override
                    public void onError(@NonNull String message) {
                        Toast.makeText(HiddenChatConversationActivity.this, message, Toast.LENGTH_SHORT).show();
                    }
                });
    }

    private void showChatMenu(@NonNull View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add(0, 1, 0, isBlockedByMe ? "Unblock @" + peerUsername : "Block @" + peerUsername);
        menu.getMenu().add(0, 2, 1, "Report @" + peerUsername);

        menu.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id == 1) {
                if (isBlockedByMe) unblockPeer();
                else confirmBlockPeer();
                return true;
            } else if (id == 2) {
                showReportPeerDialog();
                return true;
            }
            return false;
        });
        menu.show();
    }

    private void confirmBlockPeer() {
        new AlertDialog.Builder(this)
                .setTitle("Block @" + peerUsername + "?")
                .setMessage("Blocked users cannot send you messages or see your online status.")
                .setPositiveButton("Block", (d, w) -> HiddenChatRepository.getInstance(this)
                        .blockUser(this, peerUserId, new HiddenChatRepository.ResultCallback<>() {
                            @Override
                            public void onSuccess(Void data) {
                                isBlockedByMe = true;
                                updateBottomControlsUi();
                                Toast.makeText(HiddenChatConversationActivity.this, "Blocked @" + peerUsername, Toast.LENGTH_SHORT).show();
                            }

                            @Override
                            public void onError(@NonNull String message) {
                                Toast.makeText(HiddenChatConversationActivity.this, message, Toast.LENGTH_SHORT).show();
                            }
                        }))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void unblockPeer() {
        HiddenChatRepository.getInstance(this).unblockUser(this, peerUserId,
                new HiddenChatRepository.ResultCallback<>() {
                    @Override
                    public void onSuccess(Void data) {
                        isBlockedByMe = false;
                        updateBottomControlsUi();
                        Toast.makeText(HiddenChatConversationActivity.this, "Unblocked @" + peerUsername, Toast.LENGTH_SHORT).show();
                    }

                    @Override
                    public void onError(@NonNull String message) {
                        Toast.makeText(HiddenChatConversationActivity.this, message, Toast.LENGTH_SHORT).show();
                    }
                });
    }

    private void showReportPeerDialog() {
        String[] reasons = new String[]{
                "Spam or unwanted messages",
                "Harassment or abuse",
                "Impersonation",
                "Inappropriate content"
        };
        final int[] selected = {0};
        new AlertDialog.Builder(this)
                .setTitle("Report @" + peerUsername)
                .setSingleChoiceItems(reasons, 0, (d, which) -> selected[0] = which)
                .setPositiveButton("Submit Report", (d, w) -> HiddenChatRepository.getInstance(this)
                        .reportUser(this, peerUserId, conversationId, null, reasons[selected[0]], "",
                                new HiddenChatRepository.ResultCallback<>() {
                                    @Override
                                    public void onSuccess(Void data) {
                                        Toast.makeText(HiddenChatConversationActivity.this,
                                                "Report submitted. Thank you.", Toast.LENGTH_SHORT).show();
                                    }

                                    @Override
                                    public void onError(@NonNull String message) {
                                        Toast.makeText(HiddenChatConversationActivity.this, message, Toast.LENGTH_SHORT).show();
                                    }
                                }))
                .setNegativeButton("Cancel", null)
                .show();
    }
}
