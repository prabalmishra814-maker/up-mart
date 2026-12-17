package com.amstudio.upmart.chat.api;

import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.amstudio.upmart.BuildConfig;
import com.amstudio.upmart.chat.models.ChatMessage;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;

/**
 * Lightweight Supabase Realtime (Phoenix Channels v1) WebSocket client in Java.
 * Supports postgres_changes for live messages/updates and broadcast events for typing indicators.
 */
public class SupabaseRealtimeClient {

    private static final String TAG = "SupabaseRealtime";
    private static final long HEARTBEAT_INTERVAL_MS = 25_000L;

    public interface ConversationListener {
        void onMessageInserted(@NonNull ChatMessage message);
        void onMessageUpdated(@NonNull ChatMessage message);
        void onTypingChanged(@NonNull String userId, boolean isTyping);
        void onRequestStatusChanged(@NonNull String status);
        void onConnectionStateChanged(boolean connected);
        default void onPeerPresenceChanged(boolean isOnline, @Nullable String lastSeen) {}
    }

    public interface InboxListener {
        void onInboxUpdated();
    }

    private final OkHttpClient okHttpClient;
    private final Gson gson = new Gson();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AtomicInteger refCounter = new AtomicInteger(1);

    private WebSocket webSocket;
    private String activeJwt = "";
    private String activeConversationId = "";
    private String activePeerUserId = "";
    private String currentUserId = "";
    private boolean subscribeInbox = false;
    private boolean isDisposed = false;
    private boolean isConnected = false;

    private ConversationListener conversationListener;
    private InboxListener inboxListener;

    private final Runnable heartbeatRunnable = new Runnable() {
        @Override
        public void run() {
            if (isDisposed || webSocket == null) return;
            sendPhoenixMessage("phoenix", "heartbeat", new JsonObject());
            mainHandler.postDelayed(this, HEARTBEAT_INTERVAL_MS);
        }
    };

    public SupabaseRealtimeClient() {
        okHttpClient = new OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(0, TimeUnit.MILLISECONDS)
                .pingInterval(20, TimeUnit.SECONDS)
                .build();
    }

    public void connectForConversation(@NonNull String jwt,
                                       @NonNull String userId,
                                       @NonNull String conversationId,
                                       @NonNull ConversationListener listener) {
        connectForConversation(jwt, userId, conversationId, "", listener);
    }

    public void connectForConversation(@NonNull String jwt,
                                       @NonNull String userId,
                                       @NonNull String conversationId,
                                       @Nullable String peerUserId,
                                       @NonNull ConversationListener listener) {
        this.activeJwt = jwt;
        this.currentUserId = userId;
        this.activeConversationId = conversationId;
        this.activePeerUserId = peerUserId != null ? peerUserId : "";
        this.conversationListener = listener;
        this.subscribeInbox = false;
        this.isDisposed = false;
        openSocket();
    }

    public void connectForInbox(@NonNull String jwt,
                                @NonNull String userId,
                                @NonNull InboxListener listener) {
        this.activeJwt = jwt;
        this.currentUserId = userId;
        this.activeConversationId = "";
        this.inboxListener = listener;
        this.subscribeInbox = true;
        this.isDisposed = false;
        openSocket();
    }

    public void sendTyping(boolean isTyping) {
        if (!isConnected || webSocket == null || TextUtils.isEmpty(activeConversationId)) return;
        JsonObject payload = new JsonObject();
        payload.addProperty("type", "broadcast");
        payload.addProperty("event", "typing");
        JsonObject data = new JsonObject();
        data.addProperty("user_id", currentUserId);
        data.addProperty("is_typing", isTyping);
        payload.add("payload", data);
        sendPhoenixMessage("realtime:chat_" + activeConversationId, "broadcast", payload);
    }

    public void disconnect() {
        isDisposed = true;
        isConnected = false;
        mainHandler.removeCallbacks(heartbeatRunnable);
        if (webSocket != null) {
            try {
                webSocket.close(1000, "Client closed");
            } catch (Exception ignored) {
            }
            webSocket = null;
        }
    }

    private void openSocket() {
        if (webSocket != null) {
            try {
                webSocket.close(1000, "Reconnecting");
            } catch (Exception ignored) {
            }
            webSocket = null;
        }
        mainHandler.removeCallbacks(heartbeatRunnable);

        String wsUrl = buildRealtimeUrl();
        Request request = new Request.Builder().url(wsUrl).build();
        webSocket = okHttpClient.newWebSocket(request, new WebSocketListener() {
            @Override
            public void onOpen(@NonNull WebSocket ws, @NonNull Response response) {
                if (isDisposed) return;
                isConnected = true;
                mainHandler.post(() -> {
                    if (conversationListener != null) conversationListener.onConnectionStateChanged(true);
                });
                mainHandler.postDelayed(heartbeatRunnable, HEARTBEAT_INTERVAL_MS);

                if (!TextUtils.isEmpty(activeConversationId)) {
                    joinConversationChannel(activeConversationId);
                }
                if (subscribeInbox) {
                    joinInboxChannel();
                }
            }

            @Override
            public void onMessage(@NonNull WebSocket ws, @NonNull String text) {
                if (isDisposed) return;
                handleSocketMessage(text);
            }

            @Override
            public void onFailure(@NonNull WebSocket ws, @NonNull Throwable t, @Nullable Response response) {
                Log.w(TAG, "Realtime socket failure: " + t.getMessage());
                isConnected = false;
                mainHandler.removeCallbacks(heartbeatRunnable);
                mainHandler.post(() -> {
                    if (conversationListener != null) conversationListener.onConnectionStateChanged(false);
                });
                if (!isDisposed) {
                    mainHandler.postDelayed(() -> {
                        if (!isDisposed) openSocket();
                    }, 3500L);
                }
            }

            @Override
            public void onClosed(@NonNull WebSocket ws, int code, @NonNull String reason) {
                isConnected = false;
                mainHandler.removeCallbacks(heartbeatRunnable);
                mainHandler.post(() -> {
                    if (conversationListener != null) conversationListener.onConnectionStateChanged(false);
                });
            }
        });
    }

    private String buildRealtimeUrl() {
        String base = BuildConfig.SUPABASE_URL;
        if (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        if (base.startsWith("https://")) {
            base = "wss://" + base.substring("https://".length());
        } else if (base.startsWith("http://")) {
            base = "ws://" + base.substring("http://".length());
        }
        return base + "/realtime/v1/websocket?apikey=" + BuildConfig.SUPABASE_ANON_KEY + "&vsn=1.0.0";
    }

    private void joinConversationChannel(@NonNull String conversationId) {
        JsonObject joinPayload = new JsonObject();
        JsonObject config = new JsonObject();

        JsonObject broadcast = new JsonObject();
        broadcast.addProperty("self", false);
        broadcast.addProperty("ack", false);
        config.add("broadcast", broadcast);

        JsonArray pgChanges = new JsonArray();
        JsonObject msgFilter = new JsonObject();
        msgFilter.addProperty("event", "*");
        msgFilter.addProperty("schema", "public");
        msgFilter.addProperty("table", "chat_messages");
        msgFilter.addProperty("filter", "conversation_id=eq." + conversationId);
        pgChanges.add(msgFilter);

        JsonObject reqFilter = new JsonObject();
        reqFilter.addProperty("event", "*");
        reqFilter.addProperty("schema", "public");
        reqFilter.addProperty("table", "chat_message_requests");
        reqFilter.addProperty("filter", "conversation_id=eq." + conversationId);
        pgChanges.add(reqFilter);

        if (!TextUtils.isEmpty(activePeerUserId)) {
            JsonObject presenceFilter = new JsonObject();
            presenceFilter.addProperty("event", "UPDATE");
            presenceFilter.addProperty("schema", "public");
            presenceFilter.addProperty("table", "user_profiles");
            presenceFilter.addProperty("filter", "user_id=eq." + activePeerUserId);
            pgChanges.add(presenceFilter);
        }

        config.add("postgres_changes", pgChanges);

        joinPayload.add("config", config);
        if (!TextUtils.isEmpty(activeJwt)) {
            joinPayload.addProperty("access_token", activeJwt);
        }

        sendPhoenixMessage("realtime:chat_" + conversationId, "phx_join", joinPayload);
    }

    private void joinInboxChannel() {
        JsonObject joinPayload = new JsonObject();
        JsonObject config = new JsonObject();

        JsonArray pgChanges = new JsonArray();

        JsonObject partFilter = new JsonObject();
        partFilter.addProperty("event", "*");
        partFilter.addProperty("schema", "public");
        partFilter.addProperty("table", "chat_participants");
        partFilter.addProperty("filter", "user_id=eq." + currentUserId);
        pgChanges.add(partFilter);

        JsonObject reqFilter = new JsonObject();
        reqFilter.addProperty("event", "*");
        reqFilter.addProperty("schema", "public");
        reqFilter.addProperty("table", "chat_message_requests");
        reqFilter.addProperty("filter", "recipient_id=eq." + currentUserId);
        pgChanges.add(reqFilter);

        JsonObject convFilter = new JsonObject();
        convFilter.addProperty("event", "UPDATE");
        convFilter.addProperty("schema", "public");
        convFilter.addProperty("table", "chat_conversations");
        pgChanges.add(convFilter);

        config.add("postgres_changes", pgChanges);
        joinPayload.add("config", config);
        if (!TextUtils.isEmpty(activeJwt)) {
            joinPayload.addProperty("access_token", activeJwt);
        }

        sendPhoenixMessage("realtime:inbox_" + currentUserId, "phx_join", joinPayload);
    }

    private void sendPhoenixMessage(@NonNull String topic, @NonNull String event, @NonNull JsonObject payload) {
        if (webSocket == null) return;
        JsonObject frame = new JsonObject();
        frame.addProperty("topic", topic);
        frame.addProperty("event", event);
        frame.add("payload", payload);
        frame.addProperty("ref", String.valueOf(refCounter.getAndIncrement()));
        webSocket.send(gson.toJson(frame));
    }

    private void handleSocketMessage(@NonNull String raw) {
        try {
            JsonElement parsed = JsonParser.parseString(raw);
            if (!parsed.isJsonObject()) return;
            JsonObject obj = parsed.getAsJsonObject();
            String event = obj.has("event") && !obj.get("event").isJsonNull() ? obj.get("event").getAsString() : "";
            JsonObject payload = obj.has("payload") && obj.get("payload").isJsonObject()
                    ? obj.getAsJsonObject("payload") : null;
            if (payload == null) return;

            if ("postgres_changes".equals(event)) {
                JsonObject data = payload.has("data") && payload.get("data").isJsonObject()
                        ? payload.getAsJsonObject("data") : null;
                if (data == null) return;
                String table = data.has("table") ? data.get("table").getAsString() : "";
                String type = data.has("type") ? data.get("type").getAsString() : "";

                if ("chat_messages".equals(table) && conversationListener != null) {
                    JsonObject record = data.has("record") && data.get("record").isJsonObject()
                            ? data.getAsJsonObject("record") : null;
                    if (record != null) {
                        ChatMessage msg = gson.fromJson(record, ChatMessage.class);
                        if (msg != null) {
                            mainHandler.post(() -> {
                                if ("INSERT".equalsIgnoreCase(type)) {
                                    conversationListener.onMessageInserted(msg);
                                } else if ("UPDATE".equalsIgnoreCase(type)) {
                                    conversationListener.onMessageUpdated(msg);
                                }
                            });
                        }
                    }
                } else if ("chat_message_requests".equals(table)) {
                    if (conversationListener != null) {
                        JsonObject record = data.has("record") && data.get("record").isJsonObject()
                                ? data.getAsJsonObject("record") : null;
                        if (record != null && record.has("status")) {
                            String reqStatus = record.get("status").getAsString();
                            mainHandler.post(() -> conversationListener.onRequestStatusChanged(reqStatus));
                        }
                    }
                    if (inboxListener != null) {
                        mainHandler.post(() -> inboxListener.onInboxUpdated());
                    }
                } else if ("user_profiles".equals(table) && conversationListener != null) {
                    JsonObject record = data.has("record") && data.get("record").isJsonObject()
                            ? data.getAsJsonObject("record") : null;
                    if (record != null) {
                        String uid = record.has("user_id") && !record.get("user_id").isJsonNull()
                                ? record.get("user_id").getAsString() : "";
                        if (TextUtils.isEmpty(activePeerUserId) || activePeerUserId.equals(uid)) {
                            boolean online = record.has("is_online") && !record.get("is_online").isJsonNull()
                                    && record.get("is_online").getAsBoolean();
                            String lastSeen = record.has("last_seen") && !record.get("last_seen").isJsonNull()
                                    ? record.get("last_seen").getAsString() : null;
                            mainHandler.post(() -> conversationListener.onPeerPresenceChanged(online, lastSeen));
                        }
                    }
                } else if (("chat_participants".equals(table) || "chat_conversations".equals(table))
                        && inboxListener != null) {
                    mainHandler.post(() -> inboxListener.onInboxUpdated());
                }
            } else if ("broadcast".equals(event) && conversationListener != null) {
                String bEvent = payload.has("event") ? payload.get("event").getAsString() : "";
                if ("typing".equals(bEvent) && payload.has("payload") && payload.get("payload").isJsonObject()) {
                    JsonObject data = payload.getAsJsonObject("payload");
                    String sender = data.has("user_id") ? data.get("user_id").getAsString() : "";
                    boolean isTyping = data.has("is_typing") && data.get("is_typing").getAsBoolean();
                    if (!TextUtils.isEmpty(sender) && !sender.equals(currentUserId)) {
                        mainHandler.post(() -> conversationListener.onTypingChanged(sender, isTyping));
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error parsing realtime message: " + e.getMessage());
        }
    }
}
