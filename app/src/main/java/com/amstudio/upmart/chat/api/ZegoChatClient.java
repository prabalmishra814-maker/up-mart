package com.amstudio.upmart.chat.api;

import android.app.Application;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.amstudio.upmart.BuildConfig;
import com.amstudio.upmart.chat.models.ChatMessage;
import com.amstudio.upmart.chat.security.E2eeCryptoEngine;
import com.amstudio.upmart.chat.security.HiddenChatE2EEKeyManager;
import com.amstudio.upmart.chat.security.HiddenChatLockManager;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import im.zego.zim.ZIM;
import im.zego.zim.callback.ZIMConversationListQueriedCallback;
import im.zego.zim.callback.ZIMConversationMessageReceiptReadSentCallback;
import im.zego.zim.callback.ZIMEventHandler;
import im.zego.zim.callback.ZIMLoggedInCallback;
import im.zego.zim.callback.ZIMMediaDownloadedCallback;
import im.zego.zim.callback.ZIMMediaMessageSentCallback;
import im.zego.zim.callback.ZIMMessageDeletedCallback;
import im.zego.zim.callback.ZIMMessageQueriedCallback;
import im.zego.zim.callback.ZIMMessageSentCallback;
import im.zego.zim.entity.ZIMAppConfig;
import im.zego.zim.entity.ZIMCommandMessage;
import im.zego.zim.entity.ZIMConversation;
import im.zego.zim.entity.ZIMConversationChangeInfo;
import im.zego.zim.entity.ZIMConversationQueryConfig;
import im.zego.zim.entity.ZIMError;
import im.zego.zim.entity.ZIMFileMessage;
import im.zego.zim.entity.ZIMLoginConfig;
import im.zego.zim.entity.ZIMMediaMessage;
import im.zego.zim.entity.ZIMMessage;
import im.zego.zim.entity.ZIMMessageDeleteConfig;
import im.zego.zim.entity.ZIMMessageDeletedInfo;
import im.zego.zim.entity.ZIMMessageQueryConfig;
import im.zego.zim.entity.ZIMMessageReceiptInfo;
import im.zego.zim.entity.ZIMMessageReceivedInfo;
import im.zego.zim.entity.ZIMMessageSendConfig;
import im.zego.zim.entity.ZIMTextMessage;
import im.zego.zim.enums.ZIMConnectionEvent;
import im.zego.zim.enums.ZIMConnectionState;
import im.zego.zim.enums.ZIMConversationType;
import im.zego.zim.enums.ZIMErrorCode;
import im.zego.zim.enums.ZIMMediaFileType;
import im.zego.zim.enums.ZIMMessageDirection;
import im.zego.zim.enums.ZIMMessagePriority;
import im.zego.zim.enums.ZIMMessageReceiptStatus;
import im.zego.zim.enums.ZIMMessageType;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;
import org.json.JSONObject;

/**
 * ZEGOCLOUD In-app Chat (ZIM) client for UP Mart Hidden Space.
 * Carries End-to-End Encrypted (E2EE) text & encrypted photo payloads, typing signals,
 * read receipts, and After-Seen / 24h auto-purge without persisting chat content in Supabase.
 */
public class ZegoChatClient {

    public interface ConnectCallback {
        void onConnected();
        void onError(@NonNull String message);
    }

    public interface InboxListener {
        void onInboxUpdated();
    }

    public interface ConversationListener {
        void onMessageReceived(@NonNull ChatMessage message);
        void onMessageDeleted(@NonNull String messageId);
        void onConversationBurned();
        void onMessagesReadByPeer();
        void onTypingChanged(boolean isTyping);
        void onRequestStatusChanged(@NonNull String status);
    }

    public static class ConversationSummary {
        public final int unreadCount;
        public final String lastMessageAtIso;
        public final String lastMessageType;
        public final String lastMessagePreview;
        public final long lastTimestampMs;

        public ConversationSummary(int unreadCount,
                                   String lastMessageAtIso,
                                   String lastMessageType,
                                   String lastMessagePreview,
                                   long lastTimestampMs) {
            this.unreadCount = unreadCount;
            this.lastMessageAtIso = lastMessageAtIso;
            this.lastMessageType = lastMessageType;
            this.lastMessagePreview = lastMessagePreview;
            this.lastTimestampMs = lastTimestampMs;
        }
    }

    private static final String TAG = "UPmartChat";
    private static final long LOGIN_TIMEOUT_MS = 5_000L;
    private static final int ZIM_TEXT_MAX_CIPHER_BYTES = 1850;
    private static final Pattern UUID_PATTERN = Pattern.compile(
            "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");
    private static final Pattern SAFE_ZIM_ID_PATTERN = Pattern.compile(
            "^[a-zA-Z0-9!#$%&()+\\-:;<=>.?@\\[\\]^_{}|~]{1,32}$");

    private static volatile ZegoChatClient instance;

    private final Context appContext;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService cryptoExecutor = Executors.newFixedThreadPool(2);
    private final List<ConnectCallback> pendingConnectCallbacks = new ArrayList<>();

    private ZIM zim;
    private boolean isLoggedIn = false;
    private boolean isLoggingIn = false;
    private volatile boolean zegoFailedThisSession = false;
    private String currentCanonicalUserId = "";
    private String loggedInZegoUserId = "";
    private Runnable loginTimeoutRunnable;

    private InboxListener inboxListener;
    private String activeConversationId = "";
    private String activePeerZegoId = "";
    private ConversationListener activeConversationListener;

    private ZegoChatClient(@NonNull Context context) {
        this.appContext = context.getApplicationContext();
        initZimIfNeeded();
    }

    public static ZegoChatClient getInstance(@NonNull Context context) {
        if (instance == null) {
            synchronized (ZegoChatClient.class) {
                if (instance == null) {
                    instance = new ZegoChatClient(context);
                }
            }
        }
        return instance;
    }

    @NonNull
    public static String toZegoUserId(@NonNull String canonicalUserId) {
        String clean = canonicalUserId.trim();
        if (clean.isEmpty()) return "";
        if (UUID_PATTERN.matcher(clean).matches()) {
            return clean.replace("-", "").toLowerCase(Locale.US);
        }
        if (SAFE_ZIM_ID_PATTERN.matcher(clean).matches()
                && clean.getBytes(StandardCharsets.UTF_8).length <= 32) {
            return clean;
        }
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(clean.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(32);
            for (int i = 0; i < 16; i++) {
                sb.append(String.format(Locale.US, "%02x", hash[i] & 0xff));
            }
            return sb.toString();
        } catch (Exception e) {
            String safe = clean.replaceAll("[^a-zA-Z0-9_]", "");
            return safe.length() > 32 ? safe.substring(0, 32) : safe;
        }
    }

    private synchronized void initZimIfNeeded() {
        if (zim != null) return;
        zim = ZIM.getInstance();
        if (zim == null) {
            if (BuildConfig.ZEGO_APP_ID <= 0L || TextUtils.isEmpty(BuildConfig.ZEGO_APP_SIGN)) {
                Log.e(TAG, "initZimIfNeeded: missing ZEGO_APP_ID/ZEGO_APP_SIGN");
                return;
            }
            if (!(appContext instanceof Application)) {
                Log.e(TAG, "initZimIfNeeded: appContext is not Application");
                return;
            }
            ZIMAppConfig appConfig = new ZIMAppConfig();
            appConfig.appID = BuildConfig.ZEGO_APP_ID;
            appConfig.appSign = BuildConfig.ZEGO_APP_SIGN;
            zim = ZIM.create(appConfig, (Application) appContext);
            Log.d(TAG, "ZIM.create result=" + (zim != null) + " appId=" + BuildConfig.ZEGO_APP_ID);
        }
        if (zim != null) {
            zim.setEventHandler(createEventHandler());
        }
    }

    public void setInboxListener(@Nullable InboxListener listener) {
        this.inboxListener = listener;
    }

    public void setConversationListener(@Nullable String conversationId,
                                        @Nullable String peerUserId,
                                        @Nullable ConversationListener listener) {
        this.activeConversationId = conversationId != null ? conversationId : "";
        this.activePeerZegoId = !TextUtils.isEmpty(peerUserId) ? toZegoUserId(peerUserId) : "";
        this.activeConversationListener = listener;
    }

    public boolean isZegoConnected() {
        return isLoggedIn;
    }

    public boolean isZegoUnavailable() {
        return zegoFailedThisSession;
    }

    public void resetZegoAvailability() {
        zegoFailedThisSession = false;
    }

    public synchronized void ensureConnected(@NonNull Context context,
                                             @NonNull String canonicalUserId,
                                             @Nullable String username,
                                             @NonNull ConnectCallback callback) {
        initZimIfNeeded();
        if (zim == null) {
            zegoFailedThisSession = true;
            mainHandler.post(() -> callback.onError("ZEGOCLOUD AppID / AppSign is not configured."));
            return;
        }
        String targetZegoId = toZegoUserId(canonicalUserId);
        if (TextUtils.isEmpty(targetZegoId)) {
            mainHandler.post(() -> callback.onError("Invalid user identity."));
            return;
        }

        if (isLoggedIn && targetZegoId.equals(loggedInZegoUserId)) {
            mainHandler.post(callback::onConnected);
            return;
        }

        if (zegoFailedThisSession) {
            mainHandler.post(() -> callback.onError("ZEGOCLOUD unavailable in this session."));
            return;
        }

        if (isLoggedIn && !targetZegoId.equals(loggedInZegoUserId)) {
            zim.logout();
            isLoggedIn = false;
            loggedInZegoUserId = "";
        }

        pendingConnectCallbacks.add(callback);
        if (isLoggingIn) {
            return;
        }
        isLoggingIn = true;
        currentCanonicalUserId = canonicalUserId;

        String safeName = username;
        if (TextUtils.isEmpty(safeName)) {
            safeName = new HiddenChatLockManager(context).getCachedUsername(canonicalUserId);
        }
        if (TextUtils.isEmpty(safeName)) {
            safeName = "upmart_user";
        } else if (!safeName.startsWith("@")) {
            safeName = "@" + safeName;
        }

        ZIMLoginConfig loginConfig = new ZIMLoginConfig();
        loginConfig.userName = safeName;
        loginConfig.token = "";
        loginConfig.isOfflineLogin = false;

        if (loginTimeoutRunnable != null) {
            mainHandler.removeCallbacks(loginTimeoutRunnable);
        }
        loginTimeoutRunnable = () -> {
            List<ConnectCallback> timedOut;
            synchronized (ZegoChatClient.this) {
                if (!isLoggingIn) return;
                isLoggingIn = false;
                isLoggedIn = false;
                zegoFailedThisSession = true;
                loggedInZegoUserId = "";
                timedOut = new ArrayList<>(pendingConnectCallbacks);
                pendingConnectCallbacks.clear();
            }
            Log.e(TAG, "zim.login timed out after " + LOGIN_TIMEOUT_MS + "ms; falling back cleanly");
            for (ConnectCallback cb : timedOut) {
                cb.onError("ZEGOCLOUD connection timed out");
            }
        };
        mainHandler.postDelayed(loginTimeoutRunnable, LOGIN_TIMEOUT_MS);

        Log.d(TAG, "Calling zim.login targetZegoId=" + targetZegoId + " userName=" + safeName);
        zim.login(targetZegoId, loginConfig, errorInfo -> {
            if (loginTimeoutRunnable != null) {
                mainHandler.removeCallbacks(loginTimeoutRunnable);
            }
            List<ConnectCallback> toNotify;
            boolean ok;
            String errMsg = "";
            synchronized (ZegoChatClient.this) {
                isLoggingIn = false;
                ok = errorInfo == null || errorInfo.code == ZIMErrorCode.SUCCESS
                        || (errorInfo.message != null && errorInfo.message.toLowerCase(Locale.US).contains("already logged"));
                if (ok) {
                    isLoggedIn = true;
                    zegoFailedThisSession = false;
                    loggedInZegoUserId = targetZegoId;
                    Log.d(TAG, "zim.login SUCCESS targetZegoId=" + targetZegoId);
                } else {
                    isLoggedIn = false;
                    zegoFailedThisSession = true;
                    loggedInZegoUserId = "";
                    errMsg = !TextUtils.isEmpty(errorInfo.message)
                            ? "ZEGOCLOUD login failed (" + errorInfo.code.value() + "): " + errorInfo.message
                            : "ZEGOCLOUD login failed (" + errorInfo.code.value() + ")";
                    Log.e(TAG, errMsg);
                }
                toNotify = new ArrayList<>(pendingConnectCallbacks);
                pendingConnectCallbacks.clear();
            }
            final String finalErr = errMsg;
            mainHandler.post(() -> {
                for (ConnectCallback cb : toNotify) {
                    if (ok) cb.onConnected();
                    else cb.onError(finalErr);
                }
            });
        });
    }

    public synchronized void logout() {
        inboxListener = null;
        activeConversationListener = null;
        activeConversationId = "";
        activePeerZegoId = "";
        isLoggedIn = false;
        isLoggingIn = false;
        zegoFailedThisSession = false;
        currentCanonicalUserId = "";
        loggedInZegoUserId = "";
        pendingConnectCallbacks.clear();
        if (loginTimeoutRunnable != null) {
            mainHandler.removeCallbacks(loginTimeoutRunnable);
        }
        if (zim != null) {
            try {
                zim.logout();
            } catch (Exception ignored) {
            }
        }
    }

    public void queryConversationSummaries(@NonNull Context context,
                                           @NonNull String canonicalUserId,
                                           @Nullable String username,
                                           @NonNull HiddenChatRepository.ResultCallback<Map<String, ConversationSummary>> callback) {
        ensureConnected(context, canonicalUserId, username, new ConnectCallback() {
            @Override
            public void onConnected() {
                ZIMConversationQueryConfig config = new ZIMConversationQueryConfig();
                config.nextConversation = null;
                config.count = 100;
                zim.queryConversationList(config, (conversationList, errorInfo) -> {
                    if (errorInfo != null && errorInfo.code != ZIMErrorCode.SUCCESS) {
                        mainHandler.post(() -> callback.onError(formatError("Load chats", errorInfo)));
                        return;
                    }
                    cryptoExecutor.execute(() -> {
                        Map<String, ConversationSummary> map = new HashMap<>();
                        if (conversationList != null) {
                            for (ZIMConversation conv : conversationList) {
                                if (conv.type != ZIMConversationType.PEER || TextUtils.isEmpty(conv.conversationID)) {
                                    continue;
                                }
                                long ts = conv.lastMessage != null ? conv.lastMessage.getTimestamp() : 0L;
                                String iso = ts > 0 ? toIsoUtc(ts) : "";
                                String msgType = detectMessageType(conv.lastMessage);
                                String preview = "";
                                if (conv.lastMessage != null) {
                                    if ("image".equals(msgType)) {
                                        preview = "Photo";
                                    } else {
                                        ChatMessage dec = convertAndDecryptSync(appContext, canonicalUserId, "", conv.lastMessage);
                                        if (dec != null && !TextUtils.isEmpty(dec.content)) {
                                            preview = dec.content;
                                        }
                                    }
                                }
                                map.put(conv.conversationID,
                                        new ConversationSummary(conv.unreadMessageCount, iso, msgType, preview, ts));
                            }
                        }
                        mainHandler.post(() -> callback.onSuccess(map));
                    });
                });
            }

            @Override
            public void onError(@NonNull String message) {
                callback.onError(message);
            }
        });
    }

    public void fetchMessages(@NonNull Context context,
                              @NonNull String canonicalUserId,
                              @Nullable String username,
                              @NonNull String conversationId,
                              @NonNull String peerUserId,
                              int disappearingSeconds,
                              @NonNull HiddenChatRepository.ResultCallback<List<ChatMessage>> callback) {
        ensureConnected(context, canonicalUserId, username, new ConnectCallback() {
            @Override
            public void onConnected() {
                String peerZegoId = toZegoUserId(peerUserId);
                ZIMMessageQueryConfig config = new ZIMMessageQueryConfig();
                config.count = 100;
                config.reverse = true;
                config.nextMessage = null;

                Log.d(TAG, "fetchMessages: querying history peerZegoId=" + peerZegoId + " convId=" + conversationId);
                zim.queryHistoryMessage(peerZegoId, ZIMConversationType.PEER, config, (convId, convType, messageList, errorInfo) -> {
                    if (errorInfo != null && errorInfo.code != ZIMErrorCode.SUCCESS) {
                        Log.e(TAG, "queryHistoryMessage error: " + errorInfo.code + " " + errorInfo.message);
                        mainHandler.post(() -> callback.onError(formatError("Load messages", errorInfo)));
                        return;
                    }
                    Log.d(TAG, "queryHistoryMessage returned count=" + (messageList != null ? messageList.size() : 0));
                    cryptoExecutor.execute(() -> {
                        List<ChatMessage> result = new ArrayList<>();
                        List<ZIMMessage> expiredZim = new ArrayList<>();
                        long nowMs = System.currentTimeMillis();

                        if (messageList != null) {
                            for (ZIMMessage zimMsg : messageList) {
                                if (zimMsg.getType() == ZIMMessageType.COMMAND) continue;
                                if (disappearingSeconds > 0
                                        && zimMsg.getTimestamp() > 0
                                        && (zimMsg.getTimestamp() + (disappearingSeconds * 1000L)) <= nowMs) {
                                    expiredZim.add(zimMsg);
                                    continue;
                                }
                                ChatMessage converted = convertAndDecryptSync(context, canonicalUserId, conversationId, zimMsg);
                                if (converted != null) {
                                    result.add(converted);
                                } else {
                                    Log.w(TAG, "convertAndDecryptSync returned null for msgId=" + zimMsg.getMessageID()
                                            + " sender=" + zimMsg.getSenderUserID());
                                }
                            }
                        }
                        if (!expiredZim.isEmpty()) {
                            ZIMMessageDeleteConfig delCfg = new ZIMMessageDeleteConfig();
                            delCfg.isAlsoDeleteServerMessage = true;
                            zim.deleteMessages(expiredZim, peerZegoId, ZIMConversationType.PEER, delCfg, (cId, t, err) -> {});
                        }
                        Collections.sort(result, (a, b) -> Long.compare(a.zimTimestamp, b.zimTimestamp));
                        mainHandler.post(() -> callback.onSuccess(result));
                    });
                });
            }

            @Override
            public void onError(@NonNull String message) {
                callback.onError(message);
            }
        });
    }

    public void sendEncryptedTextMessage(@NonNull Context context,
                                         @NonNull String canonicalUserId,
                                         @Nullable String username,
                                         @NonNull String conversationId,
                                         @NonNull String peerUserId,
                                         @NonNull String peerPublicKeyB64,
                                         @NonNull String plainText,
                                         @NonNull HiddenChatRepository.ResultCallback<ChatMessage> callback) {
        ensureConnected(context, canonicalUserId, username, new ConnectCallback() {
            @Override
            public void onConnected() {
                cryptoExecutor.execute(() -> {
                    try {
                        PublicKey peerPub = E2eeCryptoEngine.decodePublicKey(peerPublicKeyB64);
                        PublicKey myPub = new HiddenChatE2EEKeyManager(context).getMyPublicKey(canonicalUserId);
                        if (myPub == null) {
                            String myPubB64 = new HiddenChatE2EEKeyManager(context).getOrCreatePublicKeyBase64(canonicalUserId);
                            myPub = E2eeCryptoEngine.decodePublicKey(myPubB64);
                        }

                        E2eeCryptoEngine.EncryptedPayload[] holder = new E2eeCryptoEngine.EncryptedPayload[1];
                        String cipherB64 = E2eeCryptoEngine.encryptText(
                                plainText,
                                conversationId,
                                canonicalUserId,
                                peerUserId,
                                peerPub,
                                myPub,
                                holder
                        );
                        E2eeCryptoEngine.EncryptedPayload payload = holder[0];
                        String peerZegoId = toZegoUserId(peerUserId);
                        String envJson = buildEnvelopeJson("text", conversationId, canonicalUserId, peerUserId, payload);
                        String inlinePayload = buildInlineTextEnvelope(conversationId, canonicalUserId, peerUserId, payload, cipherB64);

                        if (inlinePayload.getBytes(StandardCharsets.UTF_8).length <= ZIM_TEXT_MAX_CIPHER_BYTES) {
                            ZIMTextMessage textMsg = new ZIMTextMessage(inlinePayload);
                            textMsg.extendedData = envJson;

                            ZIMMessageSendConfig sendConfig = new ZIMMessageSendConfig();
                            sendConfig.priority = ZIMMessagePriority.HIGH;
                            sendConfig.hasReceipt = true;

                            zim.sendMessage(textMsg, peerZegoId, ZIMConversationType.PEER, sendConfig, new ZIMMessageSentCallback() {
                                @Override
                                public void onMessageAttached(ZIMMessage message) {}

                                @Override
                                public void onMessageSent(ZIMMessage sentZim, ZIMError errorInfo) {
                                    if (errorInfo != null && errorInfo.code != ZIMErrorCode.SUCCESS) {
                                        mainHandler.post(() -> callback.onError(formatError("Send message", errorInfo)));
                                        return;
                                    }
                                    ChatMessage out = buildOutgoingChatMessage(
                                            sentZim, conversationId, canonicalUserId, "text", plainText, null, payload);
                                    mainHandler.post(() -> callback.onSuccess(out));
                                }
                            });
                        } else {
                            // Large text fallback: encrypt bytes into temp file via ZIMFileMessage
                            byte[] plainBytes = plainText.getBytes(StandardCharsets.UTF_8);
                            E2eeCryptoEngine.EncryptedPayload longEnc = E2eeCryptoEngine.encryptBytes(
                                    plainBytes, true, conversationId, canonicalUserId, peerUserId, peerPub, myPub);
                            File tempFile = writeTempEncryptedFile(context, longEnc.ciphertextBytes);

                            ZIMFileMessage fileMsg = new ZIMFileMessage(tempFile.getAbsolutePath());
                            fileMsg.extendedData = buildEnvelopeJson("long_text", conversationId, canonicalUserId, peerUserId, longEnc);

                            ZIMMessageSendConfig sendConfig = new ZIMMessageSendConfig();
                            sendConfig.priority = ZIMMessagePriority.HIGH;
                            sendConfig.hasReceipt = true;

                            zim.sendMediaMessage(fileMsg, peerZegoId, ZIMConversationType.PEER, sendConfig, new ZIMMediaMessageSentCallback() {
                                @Override
                                public void onMessageAttached(ZIMMediaMessage message) {}

                                @Override
                                public void onMediaUploadingProgress(ZIMMediaMessage message, long currentFileSize, long totalFileSize) {}

                                @Override
                                public void onMessageSent(ZIMMediaMessage sentZim, ZIMError errorInfo) {
                                    //noinspection ResultOfMethodCallIgnored
                                    tempFile.delete();
                                    if (errorInfo != null && errorInfo.code != ZIMErrorCode.SUCCESS) {
                                        mainHandler.post(() -> callback.onError(formatError("Send message", errorInfo)));
                                        return;
                                    }
                                    ChatMessage out = buildOutgoingChatMessage(
                                            sentZim, conversationId, canonicalUserId, "text", plainText, null, longEnc);
                                    mainHandler.post(() -> callback.onSuccess(out));
                                }
                            });
                        }
                    } catch (Exception e) {
                        mainHandler.post(() -> callback.onError("E2EE encryption failed: " + e.getLocalizedMessage()));
                    }
                });
            }

            @Override
            public void onError(@NonNull String message) {
                callback.onError(message);
            }
        });
    }

    public void sendEncryptedImageBytes(@NonNull Context context,
                                          @NonNull String canonicalUserId,
                                          @Nullable String username,
                                          @NonNull String conversationId,
                                          @NonNull String peerUserId,
                                          @NonNull String peerPublicKeyB64,
                                          @NonNull byte[] jpegBytes,
                                          @NonNull HiddenChatRepository.ResultCallback<ChatMessage> callback) {
        ensureConnected(context, canonicalUserId, username, new ConnectCallback() {
            @Override
            public void onConnected() {
                cryptoExecutor.execute(() -> {
                    File tempFile = null;
                    try {
                        PublicKey peerPub = E2eeCryptoEngine.decodePublicKey(peerPublicKeyB64);
                        PublicKey myPub = new HiddenChatE2EEKeyManager(context).getMyPublicKey(canonicalUserId);
                        if (myPub == null) {
                            String myPubB64 = new HiddenChatE2EEKeyManager(context).getOrCreatePublicKeyBase64(canonicalUserId);
                            myPub = E2eeCryptoEngine.decodePublicKey(myPubB64);
                        }

                        E2eeCryptoEngine.EncryptedPayload encrypted = E2eeCryptoEngine.encryptBytes(
                                jpegBytes, false, conversationId, canonicalUserId, peerUserId, peerPub, myPub);
                        tempFile = writeTempEncryptedFile(context, encrypted.ciphertextBytes);

                        ZIMFileMessage fileMsg = new ZIMFileMessage(tempFile.getAbsolutePath());
                        fileMsg.extendedData = buildEnvelopeJson("image", conversationId, canonicalUserId, peerUserId, encrypted);

                        ZIMMessageSendConfig sendConfig = new ZIMMessageSendConfig();
                        sendConfig.priority = ZIMMessagePriority.MEDIUM;
                        sendConfig.hasReceipt = true;

                        final File cleanupFile = tempFile;
                        String peerZegoId = toZegoUserId(peerUserId);
                        zim.sendMediaMessage(fileMsg, peerZegoId, ZIMConversationType.PEER, sendConfig, new ZIMMediaMessageSentCallback() {
                            @Override
                            public void onMessageAttached(ZIMMediaMessage message) {}

                            @Override
                            public void onMediaUploadingProgress(ZIMMediaMessage message, long currentFileSize, long totalFileSize) {}

                            @Override
                            public void onMessageSent(ZIMMediaMessage sentZim, ZIMError errorInfo) {
                                //noinspection ResultOfMethodCallIgnored
                                cleanupFile.delete();
                                if (errorInfo != null && errorInfo.code != ZIMErrorCode.SUCCESS) {
                                    mainHandler.post(() -> callback.onError(formatError("Send photo", errorInfo)));
                                    return;
                                }
                                ChatMessage out = buildOutgoingChatMessage(
                                        sentZim, conversationId, canonicalUserId, "image", null, jpegBytes, encrypted);
                                mainHandler.post(() -> callback.onSuccess(out));
                            }
                        });
                    } catch (Exception e) {
                        if (tempFile != null) {
                            //noinspection ResultOfMethodCallIgnored
                            tempFile.delete();
                        }
                        mainHandler.post(() -> callback.onError("Encrypted photo send failed: " + e.getLocalizedMessage()));
                    }
                });
            }

            @Override
            public void onError(@NonNull String message) {
                callback.onError(message);
            }
        });
    }

    public void downloadAndDecryptImage(@NonNull Context context,
                                        @NonNull String canonicalUserId,
                                        @NonNull ChatMessage msg,
                                        @NonNull HiddenChatRepository.ResultCallback<byte[]> callback) {
        if (msg.decryptedImageBytes != null && msg.decryptedImageBytes.length > 0) {
            callback.onSuccess(msg.decryptedImageBytes);
            return;
        }
        if (!(msg.zimMessage instanceof ZIMMediaMessage)) {
            callback.onError("Encrypted media handle unavailable");
            return;
        }
        initZimIfNeeded();
        if (zim == null) {
            callback.onError("ZEGOCLOUD is not initialized");
            return;
        }

        ZIMMediaMessage mediaMsg = (ZIMMediaMessage) msg.zimMessage;
        String localPath = mediaMsg.getFileLocalPath();
        if (!TextUtils.isEmpty(localPath) && new File(localPath).exists()) {
            decryptFileIntoRamAndDelete(context, canonicalUserId, msg, new File(localPath), callback);
            return;
        }

        zim.downloadMediaFile(mediaMsg, ZIMMediaFileType.ORIGINAL_FILE, new ZIMMediaDownloadedCallback() {
            @Override
            public void onMediaDownloaded(ZIMMediaMessage message, ZIMError errorInfo) {
                if (errorInfo != null && errorInfo.code != ZIMErrorCode.SUCCESS) {
                    mainHandler.post(() -> callback.onError(formatError("Download photo", errorInfo)));
                    return;
                }
                String path = message != null ? message.getFileLocalPath() : "";
                if (TextUtils.isEmpty(path)) {
                    mainHandler.post(() -> callback.onError("Downloaded encrypted file missing"));
                    return;
                }
                decryptFileIntoRamAndDelete(context, canonicalUserId, msg, new File(path), callback);
            }

            @Override
            public void onMediaDownloadingProgress(ZIMMediaMessage message, long currentFileSize, long totalFileSize) {}
        });
    }

    private void decryptFileIntoRamAndDelete(@NonNull Context context,
                                             @NonNull String canonicalUserId,
                                             @NonNull ChatMessage msg,
                                             @NonNull File cipherFile,
                                             @NonNull HiddenChatRepository.ResultCallback<byte[]> callback) {
        cryptoExecutor.execute(() -> {
            try {
                byte[] cipherBytes = readAllBytes(cipherFile);
                // Zero-disk policy: immediately remove ciphertext file once loaded into RAM
                //noinspection ResultOfMethodCallIgnored
                cipherFile.delete();

                PrivateKey myPrivKey = new HiddenChatE2EEKeyManager(context).getMyPrivateKey(canonicalUserId);
                if (myPrivKey == null) {
                    mainHandler.post(() -> callback.onError("Device decryption key unavailable"));
                    return;
                }
                String wrappedKey = canonicalUserId.equals(msg.senderId) ? msg.wrappedKeySender : msg.wrappedKeyRecipient;
                if (TextUtils.isEmpty(wrappedKey) || TextUtils.isEmpty(msg.ivB64) || TextUtils.isEmpty(msg.ephemeralPubB64)) {
                    mainHandler.post(() -> callback.onError("Missing encryption envelope"));
                    return;
                }
                byte[] plain = E2eeCryptoEngine.decryptBytes(
                        cipherBytes,
                        msg.ivB64,
                        msg.ephemeralPubB64,
                        wrappedKey,
                        msg.conversationId,
                        msg.senderId,
                        canonicalUserId,
                        myPrivKey
                );
                msg.decryptedImageBytes = plain;
                mainHandler.post(() -> callback.onSuccess(plain));
            } catch (Exception e) {
                msg.decryptionFailed = true;
                mainHandler.post(() -> callback.onError("Unable to decrypt photo"));
            }
        });
    }

    public void sendTyping(@NonNull String conversationId, @NonNull String peerUserId, boolean isTyping) {
        JsonObject obj = new JsonObject();
        obj.addProperty("cmd", "typing");
        obj.addProperty("cid", conversationId);
        obj.addProperty("typing", isTyping);
        sendCommand(peerUserId, obj);
    }

    public void sendRequestStatusUpdate(@NonNull String conversationId, @NonNull String peerUserId, @NonNull String status) {
        JsonObject obj = new JsonObject();
        obj.addProperty("cmd", "req_status");
        obj.addProperty("cid", conversationId);
        obj.addProperty("status", status);
        sendCommand(peerUserId, obj);
    }

    public void markConversationRead(@NonNull String peerUserId) {
        if (zim == null || !isLoggedIn || TextUtils.isEmpty(peerUserId)) return;
        zim.sendConversationMessageReceiptRead(
                toZegoUserId(peerUserId),
                ZIMConversationType.PEER,
                (convId, type, errorInfo) -> {}
        );
    }

    public void deleteMessageForMe(@NonNull String peerUserId,
                                   @NonNull ChatMessage msg,
                                   @NonNull HiddenChatRepository.ResultCallback<Void> callback) {
        if (zim == null || !isLoggedIn || !(msg.zimMessage instanceof ZIMMessage)) {
            callback.onSuccess(null);
            return;
        }
        ZIMMessageDeleteConfig config = new ZIMMessageDeleteConfig();
        config.isAlsoDeleteServerMessage = false;
        List<ZIMMessage> list = Collections.singletonList((ZIMMessage) msg.zimMessage);
        zim.deleteMessages(list, toZegoUserId(peerUserId), ZIMConversationType.PEER, config, (convId, type, errorInfo) -> {
            if (errorInfo != null && errorInfo.code != ZIMErrorCode.SUCCESS) {
                mainHandler.post(() -> callback.onError(formatError("Delete message", errorInfo)));
            } else {
                mainHandler.post(() -> callback.onSuccess(null));
            }
        });
    }

    public void deleteMessageForEveryone(@NonNull String conversationId,
                                         @NonNull String peerUserId,
                                         @NonNull ChatMessage msg,
                                         @NonNull HiddenChatRepository.ResultCallback<Void> callback) {
        if (zim == null || !isLoggedIn || !(msg.zimMessage instanceof ZIMMessage)) {
            callback.onSuccess(null);
            return;
        }
        ZIMMessageDeleteConfig config = new ZIMMessageDeleteConfig();
        config.isAlsoDeleteServerMessage = true;
        List<ZIMMessage> list = Collections.singletonList((ZIMMessage) msg.zimMessage);
        zim.deleteMessages(list, toZegoUserId(peerUserId), ZIMConversationType.PEER, config, (convId, type, errorInfo) -> {
            if (errorInfo != null && errorInfo.code != ZIMErrorCode.SUCCESS) {
                mainHandler.post(() -> callback.onError(formatError("Delete for everyone", errorInfo)));
            } else {
                JsonObject cmd = new JsonObject();
                cmd.addProperty("cmd", "del_msg");
                cmd.addProperty("cid", conversationId);
                cmd.addProperty("msgId", msg.id);
                sendCommand(peerUserId, cmd);
                mainHandler.post(() -> callback.onSuccess(null));
            }
        });
    }

    public void purgeSeenMessagesOnExit(@NonNull String canonicalUserId,
                                        @NonNull String peerUserId,
                                        @NonNull List<ChatMessage> displayedMessages) {
        if (zim == null || !isLoggedIn || displayedMessages.isEmpty()) return;
        List<ZIMMessage> seenToPurge = new ArrayList<>();
        for (ChatMessage m : displayedMessages) {
            if (!(m.zimMessage instanceof ZIMMessage)) continue;
            boolean isIncoming = !canonicalUserId.equals(m.senderId);
            boolean isReadOutgoing = canonicalUserId.equals(m.senderId) && "read".equalsIgnoreCase(m.status);
            if (isIncoming || isReadOutgoing) {
                seenToPurge.add((ZIMMessage) m.zimMessage);
            }
        }
        if (seenToPurge.isEmpty()) return;

        ZIMMessageDeleteConfig config = new ZIMMessageDeleteConfig();
        config.isAlsoDeleteServerMessage = true;
        zim.deleteMessages(seenToPurge, toZegoUserId(peerUserId), ZIMConversationType.PEER, config,
                (convId, type, err) -> {});
    }

    public void purgeAllConversationMessages(@NonNull String conversationId,
                                             @NonNull String peerUserId,
                                             boolean notifyPeer,
                                             @NonNull HiddenChatRepository.ResultCallback<Void> callback) {
        if (zim == null || !isLoggedIn) {
            callback.onSuccess(null);
            return;
        }
        ZIMMessageDeleteConfig config = new ZIMMessageDeleteConfig();
        config.isAlsoDeleteServerMessage = true;
        zim.deleteAllMessage(toZegoUserId(peerUserId), ZIMConversationType.PEER, config, (convId, type, errorInfo) -> {
            if (errorInfo != null && errorInfo.code != ZIMErrorCode.SUCCESS) {
                mainHandler.post(() -> callback.onError(formatError("Clear chat", errorInfo)));
            } else {
                if (notifyPeer) {
                    JsonObject cmd = new JsonObject();
                    cmd.addProperty("cmd", "burn_chat");
                    cmd.addProperty("cid", conversationId);
                    sendCommand(peerUserId, cmd);
                }
                mainHandler.post(() -> callback.onSuccess(null));
            }
        });
    }

    private void sendCommand(@NonNull String peerUserId, @NonNull JsonObject payload) {
        if (zim == null || !isLoggedIn || TextUtils.isEmpty(peerUserId)) return;
        byte[] bytes = payload.toString().getBytes(StandardCharsets.UTF_8);
        ZIMCommandMessage cmdMsg = new ZIMCommandMessage(bytes);
        ZIMMessageSendConfig cfg = new ZIMMessageSendConfig();
        cfg.priority = ZIMMessagePriority.LOW;
        zim.sendMessage(cmdMsg, toZegoUserId(peerUserId), ZIMConversationType.PEER, cfg, new ZIMMessageSentCallback() {
            @Override
            public void onMessageAttached(ZIMMessage message) {}

            @Override
            public void onMessageSent(ZIMMessage message, ZIMError errorInfo) {}
        });
    }

    private ZIMEventHandler createEventHandler() {
        return new ZIMEventHandler() {
            @Override
            public void onConnectionStateChanged(ZIM zim,
                                                 ZIMConnectionState state,
                                                 ZIMConnectionEvent event,
                                                 JSONObject extendedData) {
                Log.d(TAG, "onConnectionStateChanged state=" + state + " event=" + event);
                if (state == ZIMConnectionState.DISCONNECTED && event == ZIMConnectionEvent.KICKED_OUT) {
                    isLoggedIn = false;
                    loggedInZegoUserId = "";
                }
            }

            @Override
            public void onError(ZIM zim, ZIMError errorInfo) {
                if (errorInfo != null) {
                    Log.e(TAG, "ZIM onError code=" + errorInfo.code + " msg=" + errorInfo.message);
                }
            }

            @Override
            public void onConversationChanged(ZIM zim, ArrayList<ZIMConversationChangeInfo> conversationChangeInfoList) {
                InboxListener inbox = inboxListener;
                if (inbox != null) {
                    mainHandler.post(inbox::onInboxUpdated);
                }
            }

            @Override
            public void onConversationMessageReceiptChanged(ZIM zim, ArrayList<ZIMMessageReceiptInfo> infos) {
                handleReceiptChange(infos);
            }

            @Override
            public void onMessageReceiptChanged(ZIM zim, ArrayList<ZIMMessageReceiptInfo> infos) {
                handleReceiptChange(infos);
            }

            @Override
            public void onMessageDeleted(ZIM zim, ZIMMessageDeletedInfo deletedInfo) {
                if (deletedInfo == null || TextUtils.isEmpty(activePeerZegoId)) return;
                if (!activePeerZegoId.equals(deletedInfo.conversationID)) return;
                ConversationListener listener = activeConversationListener;
                if (listener == null) return;

                if (deletedInfo.isDeleteConversationAllMessage) {
                    mainHandler.post(listener::onConversationBurned);
                } else if (deletedInfo.messageList != null) {
                    for (ZIMMessage zm : deletedInfo.messageList) {
                        String id = String.valueOf(zm.getMessageID());
                        mainHandler.post(() -> listener.onMessageDeleted(id));
                    }
                }
            }

            @Override
            public void onPeerMessageReceived(ZIM zim,
                                              ArrayList<ZIMMessage> messageList,
                                              ZIMMessageReceivedInfo info,
                                              String fromUserID) {
                if (messageList == null || messageList.isEmpty()) return;

                boolean hasChatMessage = false;
                for (ZIMMessage zm : messageList) {
                    if (zm instanceof ZIMCommandMessage) {
                        handleIncomingCommand((ZIMCommandMessage) zm, fromUserID);
                    } else {
                        hasChatMessage = true;
                        handleIncomingDataMessage(zm, fromUserID);
                    }
                }

                if (hasChatMessage) {
                    InboxListener inbox = inboxListener;
                    if (inbox != null) {
                        mainHandler.post(inbox::onInboxUpdated);
                    }
                }
            }
        };
    }

    private void handleReceiptChange(@Nullable ArrayList<ZIMMessageReceiptInfo> infos) {
        if (infos == null || TextUtils.isEmpty(activePeerZegoId)) return;
        ConversationListener listener = activeConversationListener;
        if (listener == null) return;
        for (ZIMMessageReceiptInfo info : infos) {
            if (activePeerZegoId.equals(info.conversationID)) {
                mainHandler.post(listener::onMessagesReadByPeer);
                break;
            }
        }
    }

    private void handleIncomingCommand(@NonNull ZIMCommandMessage cmdMsg, @NonNull String fromZegoId) {
        ConversationListener listener = activeConversationListener;
        if (listener == null || !fromZegoId.equals(activePeerZegoId)) return;
        try {
            String raw = new String(cmdMsg.message, StandardCharsets.UTF_8);
            JsonObject obj = JsonParser.parseString(raw).getAsJsonObject();
            String cid = obj.has("cid") ? obj.get("cid").getAsString() : "";
            if (!TextUtils.isEmpty(activeConversationId) && !activeConversationId.equals(cid)) {
                return;
            }
            String cmd = obj.has("cmd") ? obj.get("cmd").getAsString() : "";
            switch (cmd) {
                case "typing": {
                    boolean typing = obj.has("typing") && obj.get("typing").getAsBoolean();
                    mainHandler.post(() -> listener.onTypingChanged(typing));
                    break;
                }
                case "del_msg": {
                    String msgId = obj.has("msgId") ? obj.get("msgId").getAsString() : "";
                    if (!TextUtils.isEmpty(msgId)) {
                        mainHandler.post(() -> listener.onMessageDeleted(msgId));
                    }
                    break;
                }
                case "burn_chat": {
                    mainHandler.post(listener::onConversationBurned);
                    break;
                }
                case "req_status": {
                    String status = obj.has("status") ? obj.get("status").getAsString() : "";
                    if (!TextUtils.isEmpty(status)) {
                        mainHandler.post(() -> listener.onRequestStatusChanged(status));
                    }
                    break;
                }
                default:
                    break;
            }
        } catch (Exception ignored) {
        }
    }

    private void handleIncomingDataMessage(@NonNull ZIMMessage zimMsg, @NonNull String fromZegoId) {
        ConversationListener listener = activeConversationListener;
        String activeConvId = activeConversationId;
        String myUid = !TextUtils.isEmpty(currentCanonicalUserId)
                ? currentCanonicalUserId
                : new com.amstudio.upmart.api.SessionManager(appContext).getUserId();
        if (listener == null || !fromZegoId.equals(activePeerZegoId) || TextUtils.isEmpty(myUid)) {
            return;
        }
        cryptoExecutor.execute(() -> {
            ChatMessage msg = convertAndDecryptSync(appContext, myUid, activeConvId, zimMsg);
            if (msg != null) {
                mainHandler.post(() -> listener.onMessageReceived(msg));
            }
        });
    }

    @Nullable
    private ChatMessage convertAndDecryptSync(@NonNull Context context,
                                              @NonNull String currentUserId,
                                              @NonNull String expectedConvId,
                                              @NonNull ZIMMessage zimMsg) {
        try {
            JsonObject env = null;
            String inlineCipher = null;
            if (zimMsg instanceof ZIMTextMessage) {
                String rawMsg = ((ZIMTextMessage) zimMsg).message;
                if (rawMsg != null && rawMsg.startsWith("UPM1:")) {
                    env = JsonParser.parseString(rawMsg.substring(5)).getAsJsonObject();
                    if (env.has("c")) {
                        inlineCipher = env.get("c").getAsString();
                    }
                }
            }
            if (env == null) {
                String ext = zimMsg.getExtendedData();
                if (!TextUtils.isEmpty(ext)) {
                    env = JsonParser.parseString(ext).getAsJsonObject();
                }
            }
            if (env == null) return null;

            String type = env.has("t") ? env.get("t").getAsString() : "text";
            String cid = env.has("cid") ? env.get("cid").getAsString() : expectedConvId;
            String sid = env.has("sid") ? env.get("sid").getAsString() : "";
            String iv = env.has("iv") ? env.get("iv").getAsString() : "";
            String epk = env.has("epk") ? env.get("epk").getAsString() : "";
            String wkr = env.has("wkr") ? env.get("wkr").getAsString() : "";
            String wks = env.has("wks") ? env.get("wks").getAsString() : "";

            // Anti-spoofing: verify envelope sender matches ZIM authenticated senderUserID
            if (TextUtils.isEmpty(sid) || !toZegoUserId(sid).equals(zimMsg.getSenderUserID())) {
                return null;
            }
            if (!TextUtils.isEmpty(expectedConvId) && !expectedConvId.equals(cid)) {
                return null;
            }

            ChatMessage msg = new ChatMessage();
            msg.id = String.valueOf(zimMsg.getMessageID());
            msg.conversationId = cid;
            msg.senderId = sid;
            msg.ivB64 = iv;
            msg.ephemeralPubB64 = epk;
            msg.wrappedKeyRecipient = wkr;
            msg.wrappedKeySender = wks;
            msg.createdAt = toIsoUtc(zimMsg.getTimestamp());
            msg.zimTimestamp = zimMsg.getTimestamp();
            msg.zimMessage = zimMsg;
            msg.status = mapReceiptStatus(zimMsg);

            String wrappedKey = currentUserId.equals(sid) ? wks : wkr;
            PrivateKey myPriv = new HiddenChatE2EEKeyManager(context).getMyPrivateKey(currentUserId);

            if ("image".equals(type) && zimMsg instanceof ZIMFileMessage) {
                msg.messageType = "image";
                msg.mediaPath = "zim://" + msg.id;
                return msg;
            }

            msg.messageType = "text";
            if ("text".equals(type) && zimMsg instanceof ZIMTextMessage) {
                msg.ciphertextB64 = !TextUtils.isEmpty(inlineCipher)
                        ? inlineCipher
                        : ((ZIMTextMessage) zimMsg).message;
                if (myPriv == null || TextUtils.isEmpty(wrappedKey)) {
                    Log.w(TAG, "convertAndDecryptSync missing key privNull=" + (myPriv == null)
                            + " wrappedEmpty=" + TextUtils.isEmpty(wrappedKey) + " msgId=" + msg.id);
                    msg.decryptionFailed = true;
                } else {
                    try {
                        msg.content = E2eeCryptoEngine.decryptText(
                                msg.ciphertextB64, iv, epk, wrappedKey, cid, sid, currentUserId, myPriv);
                    } catch (Exception e) {
                        Log.w(TAG, "convertAndDecryptSync decrypt failed (" + e.getClass().getSimpleName()
                                + ") msgId=" + msg.id + " sid=" + sid);
                        msg.decryptionFailed = true;
                    }
                }
                return msg;
            }

            if ("long_text".equals(type) && zimMsg instanceof ZIMFileMessage) {
                msg.mediaPath = "zim_long_text://" + msg.id;
                msg.content = null;
                return msg;
            }

            return null;
        } catch (Exception e) {
            return null;
        }
    }

    private String buildInlineTextEnvelope(@NonNull String conversationId,
                                           @NonNull String senderId,
                                           @NonNull String recipientId,
                                           @NonNull E2eeCryptoEngine.EncryptedPayload payload,
                                           @NonNull String cipherB64) {
        JsonObject obj = new JsonObject();
        obj.addProperty("v", 1);
        obj.addProperty("t", "text");
        obj.addProperty("cid", conversationId);
        obj.addProperty("sid", senderId);
        obj.addProperty("rid", recipientId);
        obj.addProperty("iv", payload.ivB64);
        obj.addProperty("epk", payload.ephemeralPubB64);
        obj.addProperty("wkr", payload.wrappedKeyRecipient);
        obj.addProperty("wks", payload.wrappedKeySender);
        obj.addProperty("c", cipherB64);
        return "UPM1:" + obj.toString();
    }

    private ChatMessage buildOutgoingChatMessage(@NonNull ZIMMessage sentZim,
                                                 @NonNull String conversationId,
                                                 @NonNull String senderId,
                                                 @NonNull String messageType,
                                                 @Nullable String plainText,
                                                 @Nullable byte[] plainImageBytes,
                                                 @NonNull E2eeCryptoEngine.EncryptedPayload payload) {
        ChatMessage msg = new ChatMessage();
        msg.id = String.valueOf(sentZim.getMessageID());
        msg.conversationId = conversationId;
        msg.senderId = senderId;
        msg.messageType = messageType;
        msg.content = plainText;
        msg.decryptedImageBytes = plainImageBytes;
        msg.ivB64 = payload.ivB64;
        msg.ephemeralPubB64 = payload.ephemeralPubB64;
        msg.wrappedKeyRecipient = payload.wrappedKeyRecipient;
        msg.wrappedKeySender = payload.wrappedKeySender;
        if ("image".equals(messageType)) {
            msg.mediaPath = "zim://" + msg.id;
        }
        msg.status = mapReceiptStatus(sentZim);
        msg.createdAt = toIsoUtc(sentZim.getTimestamp() > 0 ? sentZim.getTimestamp() : System.currentTimeMillis());
        msg.zimTimestamp = sentZim.getTimestamp();
        msg.zimMessage = sentZim;
        return msg;
    }

    private String buildEnvelopeJson(@NonNull String type,
                                     @NonNull String conversationId,
                                     @NonNull String senderId,
                                     @NonNull String recipientId,
                                     @NonNull E2eeCryptoEngine.EncryptedPayload payload) {
        JsonObject obj = new JsonObject();
        obj.addProperty("v", 1);
        obj.addProperty("t", type);
        obj.addProperty("cid", conversationId);
        obj.addProperty("sid", senderId);
        obj.addProperty("rid", recipientId);
        obj.addProperty("iv", payload.ivB64);
        obj.addProperty("epk", payload.ephemeralPubB64);
        obj.addProperty("wkr", payload.wrappedKeyRecipient);
        obj.addProperty("wks", payload.wrappedKeySender);
        return obj.toString();
    }

    private String mapReceiptStatus(@NonNull ZIMMessage zimMsg) {
        if (zimMsg.getDirection() != ZIMMessageDirection.SEND) {
            return "read";
        }
        ZIMMessageReceiptStatus rs = zimMsg.getReceiptStatus();
        if (rs == ZIMMessageReceiptStatus.DONE) {
            return "read";
        }
        if (rs == ZIMMessageReceiptStatus.PROCESSING) {
            return "delivered";
        }
        return "sent";
    }

    private String detectMessageType(@Nullable ZIMMessage lastMessage) {
        if (lastMessage == null) return "text";
        try {
            String ext = lastMessage.getExtendedData();
            if (!TextUtils.isEmpty(ext)) {
                JsonObject env = JsonParser.parseString(ext).getAsJsonObject();
                if (env.has("t") && "image".equals(env.get("t").getAsString())) {
                    return "image";
                }
            }
        } catch (Exception ignored) {
        }
        if (lastMessage instanceof ZIMFileMessage || lastMessage.getType() == ZIMMessageType.IMAGE) {
            return "image";
        }
        return "text";
    }

    private File writeTempEncryptedFile(@NonNull Context context, @NonNull byte[] bytes) throws Exception {
        File dir = new File(context.getCacheDir(), "zego_e2ee_tmp");
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        File file = new File(dir, "e2ee_" + UUID.randomUUID().toString() + ".bin");
        try (FileOutputStream fos = new FileOutputStream(file)) {
            fos.write(bytes);
            fos.flush();
        }
        return file;
    }

    private byte[] readAllBytes(@NonNull File file) throws Exception {
        try (FileInputStream fis = new FileInputStream(file);
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = fis.read(buf)) != -1) {
                bos.write(buf, 0, n);
            }
            return bos.toByteArray();
        }
    }

    private String toIsoUtc(long millis) {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US);
        sdf.setTimeZone(TimeZone.getTimeZone("UTC"));
        return sdf.format(new Date(millis));
    }

    private String formatError(@NonNull String action, @NonNull ZIMError error) {
        String msg = !TextUtils.isEmpty(error.message) ? error.message : String.valueOf(error.code);
        return action + " failed: " + msg;
    }
}
