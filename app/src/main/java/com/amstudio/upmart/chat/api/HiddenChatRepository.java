package com.amstudio.upmart.chat.api;

import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.amstudio.upmart.BuildConfig;
import com.amstudio.upmart.api.SessionManager;
import com.amstudio.upmart.api.SupabaseAuthService;
import com.amstudio.upmart.api.SupabaseClient;
import com.amstudio.upmart.chat.models.BlockedUserItem;
import com.amstudio.upmart.chat.models.ChatConversationItem;
import com.amstudio.upmart.chat.models.ChatMessage;
import com.amstudio.upmart.chat.models.ChatMessageRequest;
import com.amstudio.upmart.chat.models.ChatProfile;
import com.amstudio.upmart.chat.models.ChatSettings;
import com.amstudio.upmart.chat.security.E2eeCryptoEngine;
import com.amstudio.upmart.chat.security.HiddenChatE2EEKeyManager;
import com.amstudio.upmart.chat.security.HiddenChatLockManager;
import com.amstudio.upmart.chat.utils.HiddenChatTimeUtils;
import com.amstudio.upmart.models.AuthModels;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import okhttp3.Authenticator;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.ResponseBody;
import okhttp3.logging.HttpLoggingInterceptor;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

public class HiddenChatRepository {

    public interface ResultCallback<T> {
        void onSuccess(T data);
        void onError(@NonNull String message);
    }

    private static final String BUCKET_CHAT_MEDIA = "chat-media";

    private static volatile HiddenChatRepository instance;
    private final HiddenChatApiService apiService;
    private final OkHttpClient rawHttpClient;
    private final ExecutorService ioExecutor = Executors.newFixedThreadPool(2);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private HiddenChatRepository(@NonNull Context context) {
        Context appContext = context.getApplicationContext();

        HttpLoggingInterceptor logging = new HttpLoggingInterceptor();
        logging.setLevel(BuildConfig.DEBUG ? HttpLoggingInterceptor.Level.BASIC : HttpLoggingInterceptor.Level.NONE);

        this.rawHttpClient = new OkHttpClient.Builder()
                .addInterceptor(logging)
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .authenticator(createTokenAuthenticator(appContext))
                .build();

        Retrofit retrofit = new Retrofit.Builder()
                .baseUrl(getNormalizedBaseUrl())
                .addConverterFactory(GsonConverterFactory.create())
                .client(rawHttpClient)
                .build();

        this.apiService = retrofit.create(HiddenChatApiService.class);
    }

    public static HiddenChatRepository getInstance(@NonNull Context context) {
        if (instance == null) {
            synchronized (HiddenChatRepository.class) {
                if (instance == null) {
                    instance = new HiddenChatRepository(context);
                }
            }
        }
        return instance;
    }

    public void clearCache() {
        // Zero-storage policy: no persistent media URL or message cache is retained.
    }

    private static String getNormalizedBaseUrl() {
        String url = SupabaseClient.SUPABASE_URL;
        if (url.endsWith("/rest/v1")) {
            url = url.substring(0, url.length() - 8);
        } else if (url.endsWith("/rest/v1/")) {
            url = url.substring(0, url.length() - 9);
        }
        if (!url.endsWith("/")) {
            url += "/";
        }
        return url;
    }

    private static Authenticator createTokenAuthenticator(@NonNull Context appContext) {
        return (route, response) -> {
            int count = 1;
            okhttp3.Response prior = response.priorResponse();
            while (prior != null) {
                count++;
                prior = prior.priorResponse();
            }
            if (count >= 2) return null;

            SessionManager sessionManager = new SessionManager(appContext);
            String refreshToken = sessionManager.getRefreshToken();
            if (TextUtils.isEmpty(refreshToken)) return null;

            Retrofit refreshRetrofit = new Retrofit.Builder()
                    .baseUrl(getNormalizedBaseUrl())
                    .addConverterFactory(GsonConverterFactory.create())
                    .build();
            SupabaseAuthService authService = refreshRetrofit.create(SupabaseAuthService.class);
            Map<String, String> body = new HashMap<>();
            body.put("refresh_token", refreshToken);

            Response<AuthModels.AuthResponse> refreshResponse = authService.refreshToken(
                    SupabaseClient.SUPABASE_ANON_KEY,
                    "Bearer " + SupabaseClient.SUPABASE_ANON_KEY,
                    body
            ).execute();

            if (refreshResponse.isSuccessful() && refreshResponse.body() != null
                    && !TextUtils.isEmpty(refreshResponse.body().accessToken)) {
                AuthModels.AuthResponse auth = refreshResponse.body();
                sessionManager.updateAccessToken(auth.accessToken, auth.refreshToken);
                return response.request().newBuilder()
                        .header("Authorization", "Bearer " + auth.accessToken)
                        .build();
            }
            return null;
        };
    }

    public void fetchMyProfile(@NonNull Context context, @NonNull ResultCallback<ChatProfile> callback) {
        HiddenChatAuthHelper.resolveAuth(context, new HiddenChatAuthHelper.TokenCallback() {
            @Override
            public void onTokenReady(@NonNull String userId, @NonNull String bearerHeader, @NonNull String rawJwt) {
                fetchProfileByUserId(userId, bearerHeader, callback);
            }

            @Override
            public void onAuthError(@NonNull String message) {
                callback.onError(message);
            }
        });
    }

    public void fetchPeerProfile(@NonNull Context context,
                                 @NonNull String peerUserId,
                                 @NonNull ResultCallback<ChatProfile> callback) {
        HiddenChatAuthHelper.resolveAuth(context, new HiddenChatAuthHelper.TokenCallback() {
            @Override
            public void onTokenReady(@NonNull String userId, @NonNull String bearerHeader, @NonNull String rawJwt) {
                fetchProfileByUserId(peerUserId, bearerHeader, callback);
            }

            @Override
            public void onAuthError(@NonNull String message) {
                callback.onError(message);
            }
        });
    }

    private void fetchProfileByUserId(@NonNull String targetUserId,
                                      @NonNull String bearerHeader,
                                      @NonNull ResultCallback<ChatProfile> callback) {
        apiService.fetchUserProfile(
                SupabaseClient.SUPABASE_ANON_KEY,
                bearerHeader,
                "eq." + targetUserId,
                "user_id,username,display_name,avatar_url,bio,e2ee_public_key,is_online,last_seen"
        ).enqueue(new Callback<>() {
            @Override
            public void onResponse(@NonNull Call<List<ChatProfile>> call, @NonNull Response<List<ChatProfile>> response) {
                if (response.isSuccessful() && response.body() != null) {
                    callback.onSuccess(response.body().isEmpty() ? null : response.body().get(0));
                } else {
                    callback.onError(parseError(response));
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<ChatProfile>> call, @NonNull Throwable t) {
                callback.onError("Network error: " + t.getLocalizedMessage());
            }
        });
    }

    public void ensureE2eeKeyPublished(@NonNull Context context, @NonNull ChatProfile currentProfile) {
        HiddenChatAuthHelper.resolveAuth(context, new HiddenChatAuthHelper.TokenCallback() {
            @Override
            public void onTokenReady(@NonNull String userId, @NonNull String bearerHeader, @NonNull String rawJwt) {
                ioExecutor.execute(() -> {
                    try {
                        String localPub = new HiddenChatE2EEKeyManager(context).getOrCreatePublicKeyBase64(userId);
                        if (localPub.equals(currentProfile.e2eePublicKey)) return;

                        Map<String, Object> body = new HashMap<>();
                        body.put("p_e2ee_public_key", localPub);
                        Response<ResponseBody> rpcResp = apiService
                                .publishE2eeKey(SupabaseClient.SUPABASE_ANON_KEY, bearerHeader, body)
                                .execute();
                        if (!rpcResp.isSuccessful()) {
                            Map<String, Object> patch = new HashMap<>();
                            patch.put("e2ee_public_key", localPub);
                            String patchUrl = getNormalizedBaseUrl() + "rest/v1/user_profiles?user_id=eq." + userId;
                            RequestBody rb = RequestBody.create(
                                    new com.google.gson.Gson().toJson(patch),
                                    MediaType.parse("application/json")
                            );
                            Request req = new Request.Builder()
                                    .url(patchUrl)
                                    .patch(rb)
                                    .header("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                                    .header("Authorization", bearerHeader)
                                    .build();
                            try (okhttp3.Response ignored = rawHttpClient.newCall(req).execute()) {
                            }
                        }
                    } catch (Exception e) {
                        android.util.Log.w("UPmartChat", "ensureE2eeKeyPublished failed: " + e.getMessage());
                    }
                });
            }

            @Override
            public void onAuthError(@NonNull String message) {}
        });
    }

    public void checkUsernameAvailable(@NonNull Context context,
                                       @NonNull String username,
                                       @NonNull String currentUserId,
                                       @NonNull ResultCallback<Boolean> callback) {
        HiddenChatAuthHelper.resolveAuth(context, new HiddenChatAuthHelper.TokenCallback() {
            @Override
            public void onTokenReady(@NonNull String userId, @NonNull String bearerHeader, @NonNull String rawJwt) {
                Map<String, Object> body = new HashMap<>();
                body.put("p_username", username.trim().toLowerCase());
                apiService.isUsernameAvailable(
                        SupabaseClient.SUPABASE_ANON_KEY,
                        bearerHeader,
                        body
                ).enqueue(new Callback<>() {
                    @Override
                    public void onResponse(@NonNull Call<Boolean> call, @NonNull Response<Boolean> response) {
                        if (response.isSuccessful() && response.body() != null) {
                            callback.onSuccess(response.body());
                        } else {
                            callback.onError(parseError(response));
                        }
                    }

                    @Override
                    public void onFailure(@NonNull Call<Boolean> call, @NonNull Throwable t) {
                        callback.onError("Network error checking username");
                    }
                });
            }

            @Override
            public void onAuthError(@NonNull String message) {
                callback.onError(message);
            }
        });
    }

    public void upsertMyProfile(@NonNull Context context,
                                @NonNull String username,
                                @NonNull String displayName,
                                @NonNull String avatarUrl,
                                @NonNull String bio,
                                @NonNull ResultCallback<ChatProfile> callback) {
        HiddenChatAuthHelper.resolveAuth(context, new HiddenChatAuthHelper.TokenCallback() {
            @Override
            public void onTokenReady(@NonNull String userId, @NonNull String bearerHeader, @NonNull String rawJwt) {
                ioExecutor.execute(() -> {
                    try {
                        String pubKey = new HiddenChatE2EEKeyManager(context).getOrCreatePublicKeyBase64(userId);
                        Map<String, Object> body = new HashMap<>();
                        body.put("p_username", username.trim().toLowerCase());
                        body.put("p_display_name", displayName.trim());
                        body.put("p_avatar_url", avatarUrl.trim());
                        body.put("p_bio", bio.trim());
                        body.put("p_e2ee_public_key", pubKey);

                        Response<ChatProfile> response = apiService
                                .upsertProfile(SupabaseClient.SUPABASE_ANON_KEY, bearerHeader, body)
                                .execute();
                        if (response.isSuccessful() && response.body() != null) {
                            ChatProfile saved = response.body();
                            mainHandler.post(() -> callback.onSuccess(saved));
                        } else {
                            postError(callback, parseError(response));
                        }
                    } catch (Exception e) {
                        postError(callback, "Profile setup failed: " + e.getLocalizedMessage());
                    }
                });
            }

            @Override
            public void onAuthError(@NonNull String message) {
                callback.onError(message);
            }
        });
    }

    public void searchUsers(@NonNull Context context,
                            @NonNull String query,
                            @NonNull ResultCallback<List<ChatProfile>> callback) {
        HiddenChatAuthHelper.resolveAuth(context, new HiddenChatAuthHelper.TokenCallback() {
            @Override
            public void onTokenReady(@NonNull String userId, @NonNull String bearerHeader, @NonNull String rawJwt) {
                Map<String, Object> body = new HashMap<>();
                body.put("p_query", query.trim());
                body.put("p_limit", 30);

                apiService.searchUsers(SupabaseClient.SUPABASE_ANON_KEY, bearerHeader, body)
                        .enqueue(new Callback<>() {
                            @Override
                            public void onResponse(@NonNull Call<List<ChatProfile>> call, @NonNull Response<List<ChatProfile>> response) {
                                if (response.isSuccessful()) {
                                    callback.onSuccess(response.body() != null ? response.body() : Collections.emptyList());
                                } else {
                                    callback.onError(parseError(response));
                                }
                            }

                            @Override
                            public void onFailure(@NonNull Call<List<ChatProfile>> call, @NonNull Throwable t) {
                                callback.onError("Search failed: " + t.getLocalizedMessage());
                            }
                        });
            }

            @Override
            public void onAuthError(@NonNull String message) {
                callback.onError(message);
            }
        });
    }

    public void listConversations(@NonNull Context context,
                                  @NonNull ResultCallback<List<ChatConversationItem>> callback) {
        HiddenChatAuthHelper.resolveAuth(context, new HiddenChatAuthHelper.TokenCallback() {
            @Override
            public void onTokenReady(@NonNull String userId, @NonNull String bearerHeader, @NonNull String rawJwt) {
                apiService.listConversations(SupabaseClient.SUPABASE_ANON_KEY, bearerHeader, new HashMap<>())
                        .enqueue(new Callback<>() {
                            @Override
                            public void onResponse(@NonNull Call<List<ChatConversationItem>> call,
                                                   @NonNull Response<List<ChatConversationItem>> response) {
                                if (response.isSuccessful()) {
                                    List<ChatConversationItem> items = response.body() != null
                                            ? new ArrayList<>(response.body())
                                            : new ArrayList<>();
                                    mergeZegoConversationSummaries(context, userId, items, callback);
                                } else {
                                    listConversationsDirectFallback(context, userId, bearerHeader, callback);
                                }
                            }

                            @Override
                            public void onFailure(@NonNull Call<List<ChatConversationItem>> call, @NonNull Throwable t) {
                                callback.onError("Unable to load messages: " + t.getLocalizedMessage());
                            }
                        });
            }

            @Override
            public void onAuthError(@NonNull String message) {
                callback.onError(message);
            }
        });
    }

    private void listConversationsDirectFallback(@NonNull Context context,
                                                 @NonNull String userId,
                                                 @NonNull String bearerHeader,
                                                 @NonNull ResultCallback<List<ChatConversationItem>> callback) {
        ioExecutor.execute(() -> {
            try {
                String url = getNormalizedBaseUrl()
                        + "rest/v1/chat_participants?select=conversation_id,user_id,unread_count,is_muted,hide_preview,"
                        + "chat_conversations(id,last_message_preview,last_message_type,last_message_at,last_sender_id,disappearing_seconds,created_at),"
                        + "user_profiles(user_id,username,display_name,avatar_url,e2ee_public_key,is_online,last_seen)";
                Request request = new Request.Builder()
                        .url(url)
                        .get()
                        .header("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                        .header("Authorization", bearerHeader)
                        .build();

                try (okhttp3.Response response = rawHttpClient.newCall(request).execute()) {
                    if (!response.isSuccessful() || response.body() == null) {
                        postError(callback, "Unable to load chats (" + response.code() + ")");
                        return;
                    }
                    String json = response.body().string();
                    JsonArray rows = JsonParser.parseString(json).getAsJsonArray();
                    Map<String, ChatConversationItem> byConv = new HashMap<>();
                    Map<String, Long> sortTimes = new HashMap<>();

                    for (JsonElement elem : rows) {
                        if (!elem.isJsonObject()) continue;
                        JsonObject row = elem.getAsJsonObject();
                        String convId = getJsonString(row, "conversation_id");
                        String rowUserId = getJsonString(row, "user_id");
                        if (TextUtils.isEmpty(convId) || TextUtils.isEmpty(rowUserId)) continue;

                        ChatConversationItem item = byConv.get(convId);
                        if (item == null) {
                            item = new ChatConversationItem();
                            item.conversationId = convId;
                            item.requestStatus = "accepted";
                            byConv.put(convId, item);
                        }

                        if (row.has("chat_conversations") && row.get("chat_conversations").isJsonObject()) {
                            JsonObject conv = row.getAsJsonObject("chat_conversations");
                            item.lastMessagePreview = getJsonString(conv, "last_message_preview");
                            item.lastMessageType = getJsonString(conv, "last_message_type");
                            item.lastMessageAt = getJsonString(conv, "last_message_at");
                            item.lastSenderId = getJsonString(conv, "last_sender_id");
                            if (conv.has("disappearing_seconds") && !conv.get("disappearing_seconds").isJsonNull()) {
                                item.disappearingSeconds = conv.get("disappearing_seconds").getAsInt();
                            }
                            String createdAt = getJsonString(conv, "created_at");
                            String sortIso = !TextUtils.isEmpty(item.lastMessageAt) ? item.lastMessageAt : createdAt;
                            sortTimes.put(convId, parseIsoMillis(sortIso));
                        }

                        if (userId.equals(rowUserId)) {
                            if (row.has("unread_count") && !row.get("unread_count").isJsonNull()) {
                                item.unreadCount = row.get("unread_count").getAsInt();
                            }
                            if (row.has("is_muted") && !row.get("is_muted").isJsonNull()) {
                                item.isMuted = row.get("is_muted").getAsBoolean();
                            }
                            if (row.has("hide_preview") && !row.get("hide_preview").isJsonNull()) {
                                item.hidePreview = row.get("hide_preview").getAsBoolean();
                            }
                        } else if (row.has("user_profiles") && row.get("user_profiles").isJsonObject()) {
                            JsonObject peer = row.getAsJsonObject("user_profiles");
                            item.peerUserId = getJsonString(peer, "user_id");
                            item.peerUsername = getJsonString(peer, "username");
                            item.peerDisplayName = getJsonString(peer, "display_name");
                            item.peerAvatarUrl = getJsonString(peer, "avatar_url");
                            item.peerE2eePublicKey = getJsonString(peer, "e2ee_public_key");
                            if (peer.has("is_online") && !peer.get("is_online").isJsonNull()) {
                                item.peerIsOnline = peer.get("is_online").getAsBoolean();
                            }
                            item.peerLastSeen = getJsonString(peer, "last_seen");
                        }
                    }

                    Map<String, JsonObject> reqByConv = fetchMyRequestsMapSync(bearerHeader);
                    List<ChatConversationItem> items = new ArrayList<>();
                    for (ChatConversationItem item : byConv.values()) {
                        if (!TextUtils.isEmpty(item.peerUserId)) {
                            JsonObject req = reqByConv.get(item.conversationId);
                            if (req != null) {
                                item.requestId = getJsonString(req, "id");
                                item.requestSenderId = getJsonString(req, "sender_id");
                                String st = getJsonString(req, "status");
                                if (!TextUtils.isEmpty(st)) item.requestStatus = st;
                            }
                            items.add(item);
                        }
                    }
                    Collections.sort(items, (a, b) -> {
                        Long tb = sortTimes.get(b.conversationId);
                        Long ta = sortTimes.get(a.conversationId);
                        return Long.compare(tb != null ? tb : 0L, ta != null ? ta : 0L);
                    });

                    mainHandler.post(() -> mergeZegoConversationSummaries(context, userId, items, callback));
                }
            } catch (Exception e) {
                postError(callback, "Unable to load chats: " + e.getLocalizedMessage());
            }
        });
    }

    @NonNull
    private Map<String, JsonObject> fetchMyRequestsMapSync(@NonNull String bearerHeader) {
        Map<String, JsonObject> map = new HashMap<>();
        try {
            String url = getNormalizedBaseUrl()
                    + "rest/v1/chat_message_requests?select=id,conversation_id,sender_id,recipient_id,status";
            Request req = new Request.Builder()
                    .url(url)
                    .get()
                    .header("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                    .header("Authorization", bearerHeader)
                    .build();
            try (okhttp3.Response resp = rawHttpClient.newCall(req).execute()) {
                if (resp.isSuccessful() && resp.body() != null) {
                    JsonArray arr = JsonParser.parseString(resp.body().string()).getAsJsonArray();
                    for (JsonElement elem : arr) {
                        if (!elem.isJsonObject()) continue;
                        JsonObject obj = elem.getAsJsonObject();
                        String cid = getJsonString(obj, "conversation_id");
                        if (!TextUtils.isEmpty(cid)) {
                            map.put(cid, obj);
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return map;
    }

    @NonNull
    private static String getJsonString(@NonNull JsonObject obj, @NonNull String key) {
        if (!obj.has(key) || obj.get(key).isJsonNull()) return "";
        return obj.get(key).getAsString();
    }

    private static long parseIsoMillis(@Nullable String iso) {
        java.util.Date parsed = com.amstudio.upmart.chat.utils.HiddenChatTimeUtils.parseIso(iso);
        return parsed != null ? parsed.getTime() : 0L;
    }

    public void getOrCreateDirectConversation(@NonNull Context context,
                                              @NonNull String targetUserId,
                                              @NonNull ResultCallback<String> callback) {
        HiddenChatAuthHelper.resolveAuth(context, new HiddenChatAuthHelper.TokenCallback() {
            @Override
            public void onTokenReady(@NonNull String userId, @NonNull String bearerHeader, @NonNull String rawJwt) {
                if (userId.equals(targetUserId)) {
                    callback.onError("You cannot message yourself.");
                    return;
                }
                Map<String, Object> body = new HashMap<>();
                body.put("p_target_user_id", targetUserId);
                apiService.getOrCreateDirectConversation(SupabaseClient.SUPABASE_ANON_KEY, bearerHeader, body)
                        .enqueue(new Callback<>() {
                            @Override
                            public void onResponse(@NonNull Call<String> call, @NonNull Response<String> response) {
                                if (response.isSuccessful() && !TextUtils.isEmpty(response.body())) {
                                    String convId = response.body();
                                    ioExecutor.execute(() -> {
                                        ensurePendingRequestIfNewConversationSync(
                                                bearerHeader, userId, targetUserId, convId);
                                        mainHandler.post(() -> callback.onSuccess(convId));
                                    });
                                } else {
                                    callback.onError(parseError(response));
                                }
                            }

                            @Override
                            public void onFailure(@NonNull Call<String> call, @NonNull Throwable t) {
                                callback.onError("Unable to open chat: " + t.getLocalizedMessage());
                            }
                        });
            }

            @Override
            public void onAuthError(@NonNull String message) {
                callback.onError(message);
            }
        });
    }

    private void mergeZegoConversationSummaries(@NonNull Context context,
                                                @NonNull String userId,
                                                @NonNull List<ChatConversationItem> items,
                                                @NonNull ResultCallback<List<ChatConversationItem>> callback) {
        ZegoChatClient zego = ZegoChatClient.getInstance(context);
        if (items.isEmpty() || zego.isZegoUnavailable()) {
            callback.onSuccess(items);
            return;
        }
        zego.queryConversationSummaries(
                context, userId, null,
                new ResultCallback<>() {
                    @Override
                    public void onSuccess(Map<String, ZegoChatClient.ConversationSummary> summaries) {
                        Map<String, Long> sortTs = new HashMap<>();
                        for (ChatConversationItem item : items) {
                            String zegoId = ZegoChatClient.toZegoUserId(item.peerUserId != null ? item.peerUserId : "");
                            ZegoChatClient.ConversationSummary s = summaries != null ? summaries.get(zegoId) : null;
                            if (s != null) {
                                item.unreadCount = s.unreadCount;
                                if (!TextUtils.isEmpty(s.lastMessageAtIso)) {
                                    item.lastMessageAt = s.lastMessageAtIso;
                                }
                                if (!TextUtils.isEmpty(s.lastMessageType)) {
                                    item.lastMessageType = s.lastMessageType;
                                }
                                if (!item.hidePreview && !TextUtils.isEmpty(s.lastMessagePreview)) {
                                    item.lastMessagePreview = s.lastMessagePreview;
                                }
                                sortTs.put(item.conversationId, s.lastTimestampMs);
                            } else {
                                sortTs.put(item.conversationId, parseIsoMillis(item.lastMessageAt));
                            }
                        }
                        Collections.sort(items, (a, b) -> {
                            long ta = sortTs.getOrDefault(a.conversationId, 0L);
                            long tb = sortTs.getOrDefault(b.conversationId, 0L);
                            return Long.compare(tb, ta);
                        });
                        callback.onSuccess(items);
                    }

                    @Override
                    public void onError(@NonNull String message) {
                        callback.onSuccess(items);
                    }
                });
    }

    public void fetchMessages(@NonNull Context context,
                              @NonNull String conversationId,
                              @NonNull String peerUserId,
                              int disappearingSeconds,
                              @NonNull ResultCallback<List<ChatMessage>> callback) {
        HiddenChatAuthHelper.resolveAuth(context, new HiddenChatAuthHelper.TokenCallback() {
            @Override
            public void onTokenReady(@NonNull String userId, @NonNull String bearerHeader, @NonNull String rawJwt) {
                ZegoChatClient zego = ZegoChatClient.getInstance(context);
                if (zego.isZegoUnavailable()) {
                    fetchMessagesFromSupabase(context, userId, bearerHeader, conversationId, callback);
                    return;
                }
                zego.fetchMessages(context, userId, null, conversationId, peerUserId, disappearingSeconds,
                        new ResultCallback<>() {
                            @Override
                            public void onSuccess(List<ChatMessage> zegoData) {
                                fetchMessagesFromSupabase(context, userId, bearerHeader, conversationId,
                                        new ResultCallback<>() {
                                            @Override
                                            public void onSuccess(List<ChatMessage> supaData) {
                                                List<ChatMessage> merged = mergeZegoAndSupabaseMessages(zegoData, supaData);
                                                callback.onSuccess(merged);
                                            }

                                            @Override
                                            public void onError(@NonNull String message) {
                                                if (zegoData != null && !zegoData.isEmpty()) {
                                                    callback.onSuccess(zegoData);
                                                } else {
                                                    callback.onError(message);
                                                }
                                            }
                                        });
                            }

                            @Override
                            public void onError(@NonNull String message) {
                                fetchMessagesFromSupabase(context, userId, bearerHeader, conversationId, callback);
                            }
                        });
            }

            @Override
            public void onAuthError(@NonNull String message) {
                callback.onError(message);
            }
        });
    }

    private void fetchMessagesFromSupabase(@NonNull Context context,
                                           @NonNull String userId,
                                           @NonNull String bearerHeader,
                                           @NonNull String conversationId,
                                           @NonNull ResultCallback<List<ChatMessage>> callback) {
        apiService.fetchMessages(
                SupabaseClient.SUPABASE_ANON_KEY,
                bearerHeader,
                "eq." + conversationId,
                "id,conversation_id,sender_id,message_type,ciphertext_b64,iv_b64,ephemeral_pub_b64,wrapped_key_recipient,wrapped_key_sender,media_path,status,delivered_at,read_at,deleted_for,deleted_for_everyone,expires_at,created_at",
                "created_at.asc",
                200
        ).enqueue(new Callback<>() {
            @Override
            public void onResponse(@NonNull Call<List<ChatMessage>> call, @NonNull Response<List<ChatMessage>> response) {
                if (response.isSuccessful()) {
                    List<ChatMessage> rawList = response.body() != null ? response.body() : Collections.emptyList();
                    long nowMs = System.currentTimeMillis();
                    List<ChatMessage> activeList = new ArrayList<>();
                    List<ChatMessage> expiredList = new ArrayList<>();
                    for (ChatMessage msg : rawList) {
                        long expMs = parseIsoMillis(msg.expiresAt);
                        if (expMs > 0 && expMs <= nowMs) {
                            expiredList.add(msg);
                        } else {
                            activeList.add(msg);
                        }
                    }
                    cleanupExpiredMessagesAsync(bearerHeader, conversationId, expiredList);
                    decryptMessageListInPlace(context, userId, activeList);
                    callback.onSuccess(activeList);
                } else {
                    callback.onError(parseError(response));
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<ChatMessage>> call, @NonNull Throwable t) {
                callback.onError("Unable to load messages: " + t.getLocalizedMessage());
            }
        });
    }

    public void decryptMessageListInPlace(@NonNull Context context,
                                          @NonNull String myUserId,
                                          @NonNull List<ChatMessage> messages) {
        PrivateKey myPrivKey = new HiddenChatE2EEKeyManager(context).getMyPrivateKey(myUserId);
        for (ChatMessage msg : messages) {
            decryptSingleTextMessage(myUserId, myPrivKey, msg);
        }
    }

    public void decryptSingleMessageInPlace(@NonNull Context context,
                                            @NonNull String myUserId,
                                            @NonNull ChatMessage msg) {
        PrivateKey myPrivKey = new HiddenChatE2EEKeyManager(context).getMyPrivateKey(myUserId);
        decryptSingleTextMessage(myUserId, myPrivKey, msg);
    }

    private void decryptSingleTextMessage(@NonNull String myUserId,
                                          @Nullable PrivateKey myPrivKey,
                                          @NonNull ChatMessage msg) {
        if (msg.deletedForEveryone || !"text".equalsIgnoreCase(msg.messageType)) return;
        if (!TextUtils.isEmpty(msg.content)) return;
        if (myPrivKey == null || TextUtils.isEmpty(msg.ciphertextB64)
                || TextUtils.isEmpty(msg.ivB64) || TextUtils.isEmpty(msg.ephemeralPubB64)) {
            android.util.Log.w("UPmartChat", "decryptSingleTextMessage missing parts privNull="
                    + (myPrivKey == null) + " msgId=" + msg.id);
            msg.decryptionFailed = true;
            return;
        }
        String wrappedKey = myUserId.equals(msg.senderId) ? msg.wrappedKeySender : msg.wrappedKeyRecipient;
        if (TextUtils.isEmpty(wrappedKey)) {
            android.util.Log.w("UPmartChat", "decryptSingleTextMessage missing wrappedKey myUserId="
                    + myUserId + " sender=" + msg.senderId + " msgId=" + msg.id);
            msg.decryptionFailed = true;
            return;
        }
        try {
            msg.content = E2eeCryptoEngine.decryptText(
                    msg.ciphertextB64,
                    msg.ivB64,
                    msg.ephemeralPubB64,
                    wrappedKey,
                    msg.conversationId,
                    msg.senderId,
                    myUserId,
                    myPrivKey
            );
            msg.decryptionFailed = false;
        } catch (Exception e) {
            android.util.Log.w("UPmartChat", "decryptSingleTextMessage failed ("
                    + e.getClass().getSimpleName() + ") msgId=" + msg.id + " sender=" + msg.senderId);
            msg.decryptionFailed = true;
        }
    }

    @NonNull
    private List<ChatMessage> mergeZegoAndSupabaseMessages(@Nullable List<ChatMessage> zegoData,
                                                            @Nullable List<ChatMessage> supaData) {
        List<ChatMessage> merged = new ArrayList<>();
        java.util.Set<String> seenIds = new java.util.HashSet<>();
        if (supaData != null) {
            for (ChatMessage m : supaData) {
                merged.add(m);
                if (!TextUtils.isEmpty(m.id)) seenIds.add(m.id);
            }
        }
        if (zegoData != null) {
            for (ChatMessage m : zegoData) {
                if (TextUtils.isEmpty(m.id) || !seenIds.contains(m.id)) {
                    merged.add(m);
                }
            }
        }
        Collections.sort(merged, (a, b) -> {
            long ta = a.zimTimestamp > 0 ? a.zimTimestamp : parseIsoMillis(a.createdAt);
            long tb = b.zimTimestamp > 0 ? b.zimTimestamp : parseIsoMillis(b.createdAt);
            return Long.compare(ta, tb);
        });
        return merged;
    }

    public void sendEncryptedTextMessage(@NonNull Context context,
                                         @NonNull String conversationId,
                                         @NonNull String peerUserId,
                                         @Nullable String peerPublicKeyB64,
                                         @NonNull String plaintext,
                                         @NonNull ResultCallback<ChatMessage> callback) {
        if (TextUtils.isEmpty(peerPublicKeyB64)) {
            callback.onError("Recipient hasn't activated E2EE keys yet. Ask them to open Hidden Space once.");
            return;
        }

        HiddenChatAuthHelper.resolveAuth(context, new HiddenChatAuthHelper.TokenCallback() {
            @Override
            public void onTokenReady(@NonNull String userId, @NonNull String bearerHeader, @NonNull String rawJwt) {
                ioExecutor.execute(() -> {
                    String pendingError = checkPendingRequestSendGuardSync(bearerHeader, conversationId, userId, peerUserId);
                    if (!TextUtils.isEmpty(pendingError)) {
                        postError(callback, pendingError);
                        return;
                    }
                    String freshPeerPub = fetchLatestPeerPublicKeySync(bearerHeader, peerUserId, peerPublicKeyB64);
                    mainHandler.post(() -> {
                        ZegoChatClient zego = ZegoChatClient.getInstance(context);
                        if (zego.isZegoUnavailable()) {
                            sendEncryptedTextViaSupabase(context, userId, bearerHeader, conversationId, peerUserId, freshPeerPub, plaintext, callback);
                            return;
                        }
                        zego.sendEncryptedTextMessage(
                                context, userId, null, conversationId, peerUserId, freshPeerPub, plaintext,
                                new ResultCallback<>() {
                                    @Override
                                    public void onSuccess(ChatMessage data) {
                                        ioExecutor.execute(() -> {
                                            markConversationActivityAfterZegoSendSync(
                                                    bearerHeader, conversationId, userId, "text",
                                                    data != null ? data.createdAt : null);
                                            mainHandler.post(() -> callback.onSuccess(data));
                                        });
                                    }

                                    @Override
                                    public void onError(@NonNull String message) {
                                        sendEncryptedTextViaSupabase(context, userId, bearerHeader, conversationId, peerUserId, freshPeerPub, plaintext, callback);
                                    }
                                });
                    });
                });
            }

            @Override
            public void onAuthError(@NonNull String message) {
                callback.onError(message);
            }
        });
    }

    private void sendEncryptedTextViaSupabase(@NonNull Context context,
                                              @NonNull String userId,
                                              @NonNull String bearerHeader,
                                              @NonNull String conversationId,
                                              @NonNull String peerUserId,
                                              @NonNull String peerPublicKeyB64,
                                              @NonNull String plaintext,
                                              @NonNull ResultCallback<ChatMessage> callback) {
        ioExecutor.execute(() -> {
            try {
                String pendingError = checkPendingRequestSendGuardSync(bearerHeader, conversationId, userId, peerUserId);
                if (!TextUtils.isEmpty(pendingError)) {
                    postError(callback, pendingError);
                    return;
                }
                String effectivePeerPub = fetchLatestPeerPublicKeySync(bearerHeader, peerUserId, peerPublicKeyB64);
                HiddenChatE2EEKeyManager keyManager = new HiddenChatE2EEKeyManager(context);
                PublicKey recipientPub = E2eeCryptoEngine.decodePublicKey(effectivePeerPub);
                PublicKey myPub = keyManager.getMyPublicKey(userId);

                E2eeCryptoEngine.EncryptedPayload[] envelope = new E2eeCryptoEngine.EncryptedPayload[1];
                String cipherB64 = E2eeCryptoEngine.encryptText(
                        plaintext, conversationId, userId, peerUserId, recipientPub, myPub, envelope
                );
                E2eeCryptoEngine.EncryptedPayload payload = envelope[0];
                String expiresAtIso = resolveExpiresAtIso(context);

                ChatMessage sent = sendMessageDirectFallback(
                        bearerHeader, userId, conversationId, "text",
                        cipherB64, payload, "", expiresAtIso
                );
                if (sent != null) {
                    sent.content = plaintext;
                    mainHandler.post(() -> callback.onSuccess(sent));
                } else {
                    postError(callback, "Unable to send message");
                }
            } catch (Exception e) {
                postError(callback, "Encryption failed: " + e.getLocalizedMessage());
            }
        });
    }

    public void uploadAndSendEncryptedImage(@NonNull Context context,
                                            @NonNull String conversationId,
                                            @NonNull String peerUserId,
                                            @Nullable String peerPublicKeyB64,
                                            @NonNull Uri imageUri,
                                            @NonNull ResultCallback<ChatMessage> callback) {
        if (TextUtils.isEmpty(peerPublicKeyB64)) {
            callback.onError("Recipient hasn't activated E2EE keys yet. Ask them to open Hidden Space once.");
            return;
        }

        HiddenChatAuthHelper.resolveAuth(context, new HiddenChatAuthHelper.TokenCallback() {
            @Override
            public void onTokenReady(@NonNull String userId, @NonNull String bearerHeader, @NonNull String rawJwt) {
                ioExecutor.execute(() -> {
                    try {
                        byte[] jpegBytes = compressImageToJpeg(context.getContentResolver(), imageUri);
                        if (jpegBytes == null || jpegBytes.length == 0) {
                            postError(callback, "Unable to read selected image.");
                            return;
                        }
                        if (jpegBytes.length > 4 * 1024 * 1024) {
                            postError(callback, "Image is too large. Please select an image under 4 MB.");
                            return;
                        }
                        String pendingError = checkPendingRequestSendGuardSync(bearerHeader, conversationId, userId, peerUserId);
                        if (!TextUtils.isEmpty(pendingError)) {
                            postError(callback, pendingError);
                            return;
                        }
                        String freshPeerPub = fetchLatestPeerPublicKeySync(bearerHeader, peerUserId, peerPublicKeyB64);
                        ZegoChatClient zego = ZegoChatClient.getInstance(context);
                        if (zego.isZegoUnavailable()) {
                            sendEncryptedImageViaSupabase(context, userId, bearerHeader, conversationId, peerUserId, freshPeerPub, jpegBytes, callback);
                            return;
                        }
                        mainHandler.post(() -> zego.sendEncryptedImageBytes(
                                context, userId, null, conversationId, peerUserId, freshPeerPub, jpegBytes,
                                new ResultCallback<>() {
                                    @Override
                                    public void onSuccess(ChatMessage data) {
                                        ioExecutor.execute(() -> {
                                            markConversationActivityAfterZegoSendSync(
                                                    bearerHeader, conversationId, userId, "image",
                                                    data != null ? data.createdAt : null);
                                            mainHandler.post(() -> callback.onSuccess(data));
                                        });
                                    }

                                    @Override
                                    public void onError(@NonNull String message) {
                                        ioExecutor.execute(() -> sendEncryptedImageViaSupabase(
                                                context, userId, bearerHeader, conversationId, peerUserId, freshPeerPub, jpegBytes, callback));
                                    }
                                }));
                    } catch (Exception e) {
                        postError(callback, "Encrypted photo send failed: " + e.getLocalizedMessage());
                    }
                });
            }

            @Override
            public void onAuthError(@NonNull String message) {
                callback.onError(message);
            }
        });
    }

    private void sendEncryptedImageViaSupabase(@NonNull Context context,
                                               @NonNull String userId,
                                               @NonNull String bearerHeader,
                                               @NonNull String conversationId,
                                               @NonNull String peerUserId,
                                               @NonNull String peerPublicKeyB64,
                                               @NonNull byte[] jpegBytes,
                                               @NonNull ResultCallback<ChatMessage> callback) {
        try {
            String pendingError = checkPendingRequestSendGuardSync(bearerHeader, conversationId, userId, peerUserId);
            if (!TextUtils.isEmpty(pendingError)) {
                postError(callback, pendingError);
                return;
            }
            String effectivePeerPub = fetchLatestPeerPublicKeySync(bearerHeader, peerUserId, peerPublicKeyB64);
            HiddenChatE2EEKeyManager keyManager = new HiddenChatE2EEKeyManager(context);
            PublicKey recipientPub = E2eeCryptoEngine.decodePublicKey(effectivePeerPub);
            PublicKey myPub = keyManager.getMyPublicKey(userId);

            E2eeCryptoEngine.EncryptedPayload encrypted = E2eeCryptoEngine.encryptBytes(
                    jpegBytes, false, conversationId, userId, peerUserId, recipientPub, myPub
            );

            String objectPath = conversationId + "/" + userId + "/" + UUID.randomUUID() + ".enc";
            String uploadUrl = getNormalizedBaseUrl() + "storage/v1/object/" + BUCKET_CHAT_MEDIA + "/" + objectPath;

            RequestBody requestBody = RequestBody.create(
                    encrypted.ciphertextBytes,
                    MediaType.parse("application/octet-stream")
            );
            Request uploadRequest = new Request.Builder()
                    .url(uploadUrl)
                    .put(requestBody)
                    .header("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                    .header("Authorization", bearerHeader)
                    .header("x-upsert", "false")
                    .header("Content-Type", "application/octet-stream")
                    .build();

            try (okhttp3.Response uploadResponse = rawHttpClient.newCall(uploadRequest).execute()) {
                if (!uploadResponse.isSuccessful()) {
                    String err = uploadResponse.body() != null ? uploadResponse.body().string() : ("HTTP " + uploadResponse.code());
                    postError(callback, "Encrypted upload failed: " + extractMessage(err));
                    return;
                }
            }

            String expiresAtIso = resolveExpiresAtIso(context);
            ChatMessage sent = sendMessageDirectFallback(
                    bearerHeader, userId, conversationId, "image",
                    "", encrypted, objectPath, expiresAtIso
            );
            if (sent != null) {
                sent.decryptedImageBytes = jpegBytes;
                mainHandler.post(() -> callback.onSuccess(sent));
            } else {
                postError(callback, "Unable to send encrypted photo");
            }
        } catch (Exception e) {
            postError(callback, "Encrypted image send failed: " + e.getLocalizedMessage());
        }
    }

    @Nullable
    private JsonObject fetchConversationRequestRowSync(@NonNull String bearerHeader,
                                                     @NonNull String conversationId) {
        try {
            String reqUrl = getNormalizedBaseUrl()
                    + "rest/v1/chat_message_requests?conversation_id=eq." + conversationId
                    + "&select=id,sender_id,recipient_id,status&limit=1";
            Request req = new Request.Builder()
                    .url(reqUrl)
                    .get()
                    .header("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                    .header("Authorization", bearerHeader)
                    .build();
            try (okhttp3.Response resp = rawHttpClient.newCall(req).execute()) {
                if (!resp.isSuccessful() || resp.body() == null) return null;
                JsonArray arr = JsonParser.parseString(resp.body().string()).getAsJsonArray();
                return !arr.isEmpty() && arr.get(0).isJsonObject() ? arr.get(0).getAsJsonObject() : null;
            }
        } catch (Exception ignored) {
            return null;
        }
    }

    private void ensurePendingRequestIfNewConversationSync(@NonNull String bearerHeader,
                                                           @NonNull String currentUserId,
                                                           @NonNull String targetUserId,
                                                           @NonNull String conversationId) {
        try {
            if (currentUserId.equals(targetUserId)) return;
            if (fetchConversationRequestRowSync(bearerHeader, conversationId) != null) return;

            // Check if this pair already exchanged messages (e.g. peer already replied).
            String msgUrl = getNormalizedBaseUrl()
                    + "rest/v1/chat_messages?conversation_id=eq." + conversationId
                    + "&sender_id=eq." + targetUserId
                    + "&select=id&limit=1";
            Request msgReq = new Request.Builder()
                    .url(msgUrl)
                    .get()
                    .header("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                    .header("Authorization", bearerHeader)
                    .build();
            try (okhttp3.Response msgResp = rawHttpClient.newCall(msgReq).execute()) {
                if (msgResp.isSuccessful() && msgResp.body() != null) {
                    JsonArray peerMsgs = JsonParser.parseString(msgResp.body().string()).getAsJsonArray();
                    if (!peerMsgs.isEmpty()) return;
                }
            }

            JsonObject convObj = fetchConversationMetaSync(bearerHeader, conversationId);
            if (convObj != null) {
                String lastSender = getJsonString(convObj, "last_sender_id");
                if (targetUserId.equals(lastSender)) return;
            }

            String payloadJson = "{\"conversation_id\":\"" + conversationId
                    + "\",\"sender_id\":\"" + currentUserId
                    + "\",\"recipient_id\":\"" + targetUserId
                    + "\",\"status\":\"pending\"}";
            RequestBody reqBody = RequestBody.create(payloadJson, MediaType.parse("application/json"));
            Request insertReq = new Request.Builder()
                    .url(getNormalizedBaseUrl() + "rest/v1/chat_message_requests")
                    .post(reqBody)
                    .header("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                    .header("Authorization", bearerHeader)
                    .header("Prefer", "resolution=ignore-duplicates,return=minimal")
                    .build();
            try (okhttp3.Response ignored = rawHttpClient.newCall(insertReq).execute()) {
            }
        } catch (Exception ignored) {
        }
    }

    @Nullable
    private JsonObject fetchConversationMetaSync(@NonNull String bearerHeader,
                                                 @NonNull String conversationId) {
        try {
            String url = getNormalizedBaseUrl()
                    + "rest/v1/chat_conversations?id=eq." + conversationId
                    + "&select=last_message_at,last_sender_id&limit=1";
            Request req = new Request.Builder()
                    .url(url)
                    .get()
                    .header("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                    .header("Authorization", bearerHeader)
                    .build();
            try (okhttp3.Response resp = rawHttpClient.newCall(req).execute()) {
                if (!resp.isSuccessful() || resp.body() == null) return null;
                JsonArray arr = JsonParser.parseString(resp.body().string()).getAsJsonArray();
                return arr.size() > 0 && arr.get(0).isJsonObject() ? arr.get(0).getAsJsonObject() : null;
            }
        } catch (Exception ignored) {
            return null;
        }
    }

    private void markConversationActivityAfterZegoSendSync(@NonNull String bearerHeader,
                                                           @NonNull String conversationId,
                                                           @NonNull String userId,
                                                           @NonNull String messageType,
                                                           @Nullable String createdAtIso) {
        try {
            Map<String, Object> convUpdate = new HashMap<>();
            convUpdate.put("last_message_preview", "image".equals(messageType) ? "Encrypted photo" : "Encrypted message");
            convUpdate.put("last_message_type", messageType);
            convUpdate.put("last_message_at", !TextUtils.isEmpty(createdAtIso)
                    ? createdAtIso : HiddenChatTimeUtils.toIsoUtc(System.currentTimeMillis()));
            convUpdate.put("last_sender_id", userId);
            apiService.updateConversation(
                    SupabaseClient.SUPABASE_ANON_KEY,
                    bearerHeader,
                    "eq." + conversationId,
                    convUpdate
            ).execute();
        } catch (Exception ignored) {
        }
    }

    @Nullable
    private String checkPendingRequestSendGuardSync(@NonNull String bearerHeader,
                                                    @NonNull String conversationId,
                                                    @NonNull String userId,
                                                    @NonNull String peerUserId) {
        try {
            JsonObject obj = fetchConversationRequestRowSync(bearerHeader, conversationId);
            if (obj == null) {
                ensurePendingRequestIfNewConversationSync(bearerHeader, userId, peerUserId, conversationId);
                obj = fetchConversationRequestRowSync(bearerHeader, conversationId);
            }
            if (obj == null) return null;

            String status = getJsonString(obj, "status");
            String senderId = getJsonString(obj, "sender_id");
            String recipientId = getJsonString(obj, "recipient_id");

            if ("declined".equalsIgnoreCase(status)) {
                return "Message request was deleted.";
            }
            if ("pending".equalsIgnoreCase(status)) {
                if (userId.equals(recipientId)) {
                    return "Accept the message request to reply.";
                }
                if (userId.equals(senderId)) {
                    String msgUrl = getNormalizedBaseUrl()
                            + "rest/v1/chat_messages?conversation_id=eq." + conversationId
                            + "&select=id&limit=1";
                    Request msgReq = new Request.Builder()
                            .url(msgUrl)
                            .get()
                            .header("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                            .header("Authorization", bearerHeader)
                            .build();
                    try (okhttp3.Response msgResp = rawHttpClient.newCall(msgReq).execute()) {
                        if (msgResp.isSuccessful() && msgResp.body() != null) {
                            JsonArray msgs = JsonParser.parseString(msgResp.body().string()).getAsJsonArray();
                            if (msgs.size() > 0) {
                                return "Waiting for recipient to accept your first message.";
                            }
                        }
                    }
                    JsonObject convObj = fetchConversationMetaSync(bearerHeader, conversationId);
                    if (convObj != null) {
                        String lastAt = getJsonString(convObj, "last_message_at");
                        String lastSender = getJsonString(convObj, "last_sender_id");
                        if (!TextUtils.isEmpty(lastAt) || !TextUtils.isEmpty(lastSender)) {
                            return "Waiting for recipient to accept your first message.";
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    @NonNull
    private String fetchLatestPeerPublicKeySync(@NonNull String bearerHeader,
                                                @NonNull String peerUserId,
                                                @NonNull String fallbackKey) {
        try {
            Response<List<ChatProfile>> resp = apiService.fetchUserProfile(
                    SupabaseClient.SUPABASE_ANON_KEY,
                    bearerHeader,
                    "eq." + peerUserId,
                    "e2ee_public_key"
            ).execute();
            if (resp.isSuccessful() && resp.body() != null && !resp.body().isEmpty()) {
                String freshKey = resp.body().get(0).e2eePublicKey;
                if (!TextUtils.isEmpty(freshKey)) {
                    return freshKey;
                }
            }
        } catch (Exception ignored) {
        }
        return fallbackKey;
    }

    @Nullable
    private String resolveExpiresAtIso(@NonNull Context context) {
        String mode = new HiddenChatLockManager(context).getAutoDeleteMode();
        if (HiddenChatLockManager.AUTO_DELETE_24_HOURS.equals(mode)) {
            return HiddenChatTimeUtils.toIsoUtc(System.currentTimeMillis() + 86_400_000L);
        }
        return null;
    }

    private boolean isStorageDirectDeleteError(@Nullable String errorMessage) {
        if (TextUtils.isEmpty(errorMessage)) return false;
        String lower = errorMessage.toLowerCase(java.util.Locale.US);
        return lower.contains("storage") && (lower.contains("direct deletion") || lower.contains("not allowed"));
    }

    @NonNull
    private ChatMessage sendMessageDirectFallback(@NonNull String bearerHeader,
                                                  @NonNull String userId,
                                                  @NonNull String conversationId,
                                                  @NonNull String messageType,
                                                  @NonNull String ciphertextB64,
                                                  @NonNull E2eeCryptoEngine.EncryptedPayload payload,
                                                  @NonNull String mediaPath,
                                                  @Nullable String expiresAtIso) throws Exception {
        Map<String, Object> row = new HashMap<>();
        row.put("conversation_id", conversationId);
        row.put("sender_id", userId);
        row.put("message_type", messageType);
        row.put("content", "");
        row.put("ciphertext_b64", ciphertextB64);
        row.put("iv_b64", payload.ivB64);
        row.put("ephemeral_pub_b64", payload.ephemeralPubB64);
        row.put("wrapped_key_recipient", payload.wrappedKeyRecipient);
        row.put("wrapped_key_sender", payload.wrappedKeySender);
        row.put("media_path", mediaPath);
        row.put("status", "sent");
        if (!TextUtils.isEmpty(expiresAtIso)) {
            row.put("expires_at", expiresAtIso);
        }

        Response<List<ChatMessage>> insertResp = apiService.insertMessageDirect(
                SupabaseClient.SUPABASE_ANON_KEY,
                bearerHeader,
                "return=representation",
                row
        ).execute();

        if (insertResp.isSuccessful() && insertResp.body() != null && !insertResp.body().isEmpty()) {
            ChatMessage sent = insertResp.body().get(0);
            Map<String, Object> convUpdate = new HashMap<>();
            convUpdate.put("last_message_preview", "image".equals(messageType) ? "Encrypted photo" : "Encrypted message");
            convUpdate.put("last_message_type", messageType);
            if (!TextUtils.isEmpty(sent.createdAt)) {
                convUpdate.put("last_message_at", sent.createdAt);
            }
            convUpdate.put("last_sender_id", userId);
            try {
                apiService.updateConversation(
                        SupabaseClient.SUPABASE_ANON_KEY,
                        bearerHeader,
                        "eq." + conversationId,
                        convUpdate
                ).execute();
            } catch (Exception ignored) {
            }
            return sent;
        }
        String err = parseError(insertResp);
        throw new IllegalStateException(err);
    }

    public void downloadAndDecryptImage(@NonNull Context context,
                                        @NonNull ChatMessage msg,
                                        @NonNull ResultCallback<byte[]> callback) {
        if (msg.decryptedImageBytes != null && msg.decryptedImageBytes.length > 0) {
            callback.onSuccess(msg.decryptedImageBytes);
            return;
        }
        if (msg.zimMessage != null) {
            HiddenChatAuthHelper.resolveAuth(context, new HiddenChatAuthHelper.TokenCallback() {
                @Override
                public void onTokenReady(@NonNull String userId, @NonNull String bearerHeader, @NonNull String rawJwt) {
                    ZegoChatClient.getInstance(context).downloadAndDecryptImage(context, userId, msg, callback);
                }

                @Override
                public void onAuthError(@NonNull String message) {
                    callback.onError(message);
                }
            });
            return;
        }
        if (TextUtils.isEmpty(msg.mediaPath)) {
            callback.onError("Encrypted media unavailable");
            return;
        }
        HiddenChatAuthHelper.resolveAuth(context, new HiddenChatAuthHelper.TokenCallback() {
            @Override
            public void onTokenReady(@NonNull String userId, @NonNull String bearerHeader, @NonNull String rawJwt) {
                ioExecutor.execute(() -> {
                    try {
                        PrivateKey myPrivKey = new HiddenChatE2EEKeyManager(context).getMyPrivateKey(userId);
                        if (myPrivKey == null) {
                            postError(callback, "Device decryption key unavailable");
                            return;
                        }
                        String wrappedKey = userId.equals(msg.senderId) ? msg.wrappedKeySender : msg.wrappedKeyRecipient;
                        if (TextUtils.isEmpty(wrappedKey) || TextUtils.isEmpty(msg.ivB64) || TextUtils.isEmpty(msg.ephemeralPubB64)) {
                            postError(callback, "Missing encryption envelope");
                            return;
                        }

                        String downloadUrl = getNormalizedBaseUrl()
                                + "storage/v1/object/authenticated/" + BUCKET_CHAT_MEDIA + "/" + msg.mediaPath;
                        Request request = new Request.Builder()
                                .url(downloadUrl)
                                .get()
                                .header("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                                .header("Authorization", bearerHeader)
                                .build();

                        byte[] cipherBytes;
                        try (okhttp3.Response response = rawHttpClient.newCall(request).execute()) {
                            if (!response.isSuccessful() || response.body() == null) {
                                postError(callback, "Unable to fetch encrypted media");
                                return;
                            }
                            cipherBytes = response.body().bytes();
                        }

                        byte[] plainJpeg = E2eeCryptoEngine.decryptBytes(
                                cipherBytes,
                                msg.ivB64,
                                msg.ephemeralPubB64,
                                wrappedKey,
                                msg.conversationId,
                                msg.senderId,
                                userId,
                                myPrivKey
                        );
                        msg.decryptedImageBytes = plainJpeg;
                        mainHandler.post(() -> callback.onSuccess(plainJpeg));
                    } catch (Exception e) {
                        msg.decryptionFailed = true;
                        postError(callback, "Unable to decrypt image");
                    }
                });
            }

            @Override
            public void onAuthError(@NonNull String message) {
                callback.onError(message);
            }
        });
    }

    public void markDelivered(@NonNull Context context, @NonNull String conversationId) {
        HiddenChatAuthHelper.resolveAuth(context, new HiddenChatAuthHelper.TokenCallback() {
            @Override
            public void onTokenReady(@NonNull String userId, @NonNull String bearerHeader, @NonNull String rawJwt) {
                Map<String, Object> body = new HashMap<>();
                body.put("p_conversation_id", conversationId);
                apiService.markDelivered(SupabaseClient.SUPABASE_ANON_KEY, bearerHeader, body)
                        .enqueue(new EmptyCallback());
            }

            @Override
            public void onAuthError(@NonNull String message) {}
        });
    }

    public void markRead(@NonNull Context context, @NonNull String conversationId, @NonNull String peerUserId) {
        ZegoChatClient zego = ZegoChatClient.getInstance(context);
        if (zego.isZegoConnected()) {
            zego.markConversationRead(peerUserId);
        }
        HiddenChatAuthHelper.resolveAuth(context, new HiddenChatAuthHelper.TokenCallback() {
            @Override
            public void onTokenReady(@NonNull String userId, @NonNull String bearerHeader, @NonNull String rawJwt) {
                Map<String, Object> readBody = new HashMap<>();
                readBody.put("p_conversation_id", conversationId);
                apiService.markRead(SupabaseClient.SUPABASE_ANON_KEY, bearerHeader, readBody)
                        .enqueue(new EmptyCallback());
            }

            @Override
            public void onAuthError(@NonNull String message) {}
        });
    }

    /**
     * Permanently deletes seen messages (and their encrypted Storage media)
     * from both ZEGOCLOUD ZIM and Supabase when After-Seen auto-delete is enabled.
     */
    public void purgeSeenMessagesOnExit(@NonNull Context context,
                                        @NonNull String conversationId,
                                        @NonNull String peerUserId,
                                        @NonNull List<ChatMessage> displayedMessages) {
        if (displayedMessages.isEmpty()) return;
        HiddenChatAuthHelper.resolveAuth(context, new HiddenChatAuthHelper.TokenCallback() {
            @Override
            public void onTokenReady(@NonNull String userId, @NonNull String bearerHeader, @NonNull String rawJwt) {
                ZegoChatClient zego = ZegoChatClient.getInstance(context);
                if (zego.isZegoConnected()) {
                    zego.purgeSeenMessagesOnExit(userId, peerUserId, displayedMessages);
                }

                ioExecutor.execute(() -> {
                    List<String> idsToDelete = new ArrayList<>();
                    List<String> mediaToDelete = new ArrayList<>();
                    for (ChatMessage msg : displayedMessages) {
                        if (msg == null || TextUtils.isEmpty(msg.id) || msg.zimMessage != null) continue;
                        boolean isSeenByMe = !userId.equals(msg.senderId);
                        boolean isSeenByPeer = userId.equals(msg.senderId)
                                && ("read".equalsIgnoreCase(msg.status) || !TextUtils.isEmpty(msg.readAt));
                        if (isSeenByMe || isSeenByPeer) {
                            idsToDelete.add(msg.id);
                            if (!TextUtils.isEmpty(msg.mediaPath)) {
                                mediaToDelete.add(msg.mediaPath);
                            }
                        }
                    }

                    if (idsToDelete.isEmpty()) return;

                    for (String path : mediaToDelete) {
                        deleteStorageObjectSync(bearerHeader, path);
                    }

                    deleteMessagesByIdsSync(bearerHeader, conversationId, idsToDelete);

                    if (idsToDelete.size() >= displayedMessages.size()) {
                        Map<String, Object> convUpdate = new HashMap<>();
                        convUpdate.put("last_message_preview", "");
                        try {
                            apiService.updateConversation(
                                    SupabaseClient.SUPABASE_ANON_KEY,
                                    bearerHeader,
                                    "eq." + conversationId,
                                    convUpdate
                            ).execute();
                        } catch (Exception ignored) {
                        }
                    }
                });
            }

            @Override
            public void onAuthError(@NonNull String message) {}
        });
    }

    private void cleanupExpiredMessagesAsync(@NonNull String bearerHeader,
                                             @NonNull String conversationId,
                                             @NonNull List<ChatMessage> expiredClientSide) {
        ioExecutor.execute(() -> {
            for (ChatMessage msg : expiredClientSide) {
                if (!TextUtils.isEmpty(msg.mediaPath)) {
                    deleteStorageObjectSync(bearerHeader, msg.mediaPath);
                }
            }
            try {
                String nowIso = HiddenChatTimeUtils.toIsoUtc(System.currentTimeMillis());
                String deleteUrl = getNormalizedBaseUrl()
                        + "rest/v1/chat_messages?conversation_id=eq." + conversationId
                        + "&expires_at=lte." + nowIso;
                Request request = new Request.Builder()
                        .url(deleteUrl)
                        .delete()
                        .header("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                        .header("Authorization", bearerHeader)
                        .build();
                try (okhttp3.Response ignored = rawHttpClient.newCall(request).execute()) {
                }
            } catch (Exception ignored) {
            }
        });
    }

    private void deleteMessagesByIdsSync(@NonNull String bearerHeader,
                                         @NonNull String conversationId,
                                         @NonNull List<String> ids) {
        if (ids.isEmpty()) return;
        try {
            String joined = TextUtils.join(",", ids);
            String deleteUrl = getNormalizedBaseUrl()
                    + "rest/v1/chat_messages?conversation_id=eq." + conversationId
                    + "&id=in.(" + joined + ")";
            Request request = new Request.Builder()
                    .url(deleteUrl)
                    .delete()
                    .header("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                    .header("Authorization", bearerHeader)
                    .build();
            try (okhttp3.Response ignored = rawHttpClient.newCall(request).execute()) {
            }
        } catch (Exception ignored) {
        }
    }

    private void deleteStorageObjectSync(@NonNull String bearerHeader, @NonNull String mediaPath) {
        try {
            String deleteUrl = getNormalizedBaseUrl() + "storage/v1/object/" + BUCKET_CHAT_MEDIA + "/" + mediaPath;
            Request request = new Request.Builder()
                    .url(deleteUrl)
                    .delete()
                    .header("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                    .header("Authorization", bearerHeader)
                    .build();
            try (okhttp3.Response ignored = rawHttpClient.newCall(request).execute()) {
            }
        } catch (Exception ignored) {
        }
    }

    public void purgeAllConversationMessages(@NonNull Context context,
                                             @NonNull String conversationId,
                                             @NonNull String peerUserId,
                                             @NonNull ResultCallback<Void> callback) {
        ZegoChatClient zego = ZegoChatClient.getInstance(context);
        if (zego.isZegoConnected()) {
            zego.purgeAllConversationMessages(conversationId, peerUserId, true, new ResultCallback<>() {
                @Override
                public void onSuccess(Void data) {}

                @Override
                public void onError(@NonNull String message) {}
            });
        }
        HiddenChatAuthHelper.resolveAuth(context, new HiddenChatAuthHelper.TokenCallback() {
            @Override
            public void onTokenReady(@NonNull String userId, @NonNull String bearerHeader, @NonNull String rawJwt) {
                ioExecutor.execute(() -> {
                    try {
                        String fetchUrl = getNormalizedBaseUrl()
                                + "rest/v1/chat_messages?conversation_id=eq." + conversationId
                                + "&select=id,media_path";
                        Request fetchReq = new Request.Builder()
                                .url(fetchUrl)
                                .get()
                                .header("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                                .header("Authorization", bearerHeader)
                                .build();
                        try (okhttp3.Response fetchResp = rawHttpClient.newCall(fetchReq).execute()) {
                            if (fetchResp.isSuccessful() && fetchResp.body() != null) {
                                JsonArray arr = JsonParser.parseString(fetchResp.body().string()).getAsJsonArray();
                                for (JsonElement elem : arr) {
                                    if (!elem.isJsonObject()) continue;
                                    String path = getJsonString(elem.getAsJsonObject(), "media_path");
                                    if (!TextUtils.isEmpty(path)) {
                                        deleteStorageObjectSync(bearerHeader, path);
                                    }
                                }
                            }
                        }

                        String delUrl = getNormalizedBaseUrl()
                                + "rest/v1/chat_messages?conversation_id=eq." + conversationId;
                        Request delReq = new Request.Builder()
                                .url(delUrl)
                                .delete()
                                .header("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                                .header("Authorization", bearerHeader)
                                .build();
                        try (okhttp3.Response delResp = rawHttpClient.newCall(delReq).execute()) {
                            if (!delResp.isSuccessful()) {
                                String err = delResp.body() != null ? delResp.body().string() : ("HTTP " + delResp.code());
                                postError(callback, extractMessage(err));
                                return;
                            }
                        }

                        Map<String, Object> convUpdate = new HashMap<>();
                        convUpdate.put("last_message_preview", "");
                        try {
                            apiService.updateConversation(
                                    SupabaseClient.SUPABASE_ANON_KEY,
                                    bearerHeader,
                                    "eq." + conversationId,
                                    convUpdate
                            ).execute();
                        } catch (Exception ignored) {
                        }

                        mainHandler.post(() -> callback.onSuccess(null));
                    } catch (Exception e) {
                        postError(callback, "Unable to clear chat: " + e.getLocalizedMessage());
                    }
                });
            }

            @Override
            public void onAuthError(@NonNull String message) {
                callback.onError(message);
            }
        });
    }

    public void deleteMessageForMe(@NonNull Context context,
                                   @NonNull String peerUserId,
                                   @NonNull ChatMessage message,
                                   @NonNull ResultCallback<Void> callback) {
        if (message.zimMessage != null) {
            ZegoChatClient.getInstance(context).deleteMessageForMe(peerUserId, message, callback);
            return;
        }
        HiddenChatAuthHelper.resolveAuth(context, new HiddenChatAuthHelper.TokenCallback() {
            @Override
            public void onTokenReady(@NonNull String userId, @NonNull String bearerHeader, @NonNull String rawJwt) {
                Map<String, Object> body = new HashMap<>();
                body.put("p_message_id", message.id);
                apiService.deleteMessageForMe(SupabaseClient.SUPABASE_ANON_KEY, bearerHeader, body)
                        .enqueue(new VoidCallback(callback));
            }

            @Override
            public void onAuthError(@NonNull String message) {
                callback.onError(message);
            }
        });
    }

    public void deleteMessageForEveryone(@NonNull Context context,
                                         @NonNull String conversationId,
                                         @NonNull String peerUserId,
                                         @NonNull ChatMessage message,
                                         @NonNull ResultCallback<Void> callback) {
        if (message.zimMessage != null) {
            ZegoChatClient.getInstance(context).deleteMessageForEveryone(conversationId, peerUserId, message, callback);
            return;
        }
        HiddenChatAuthHelper.resolveAuth(context, new HiddenChatAuthHelper.TokenCallback() {
            @Override
            public void onTokenReady(@NonNull String userId, @NonNull String bearerHeader, @NonNull String rawJwt) {
                Map<String, Object> body = new HashMap<>();
                body.put("p_message_id", message.id);
                apiService.deleteMessageForEveryone(SupabaseClient.SUPABASE_ANON_KEY, bearerHeader, body)
                        .enqueue(new VoidCallback(new ResultCallback<>() {
                            @Override
                            public void onSuccess(Void data) {
                                if (!TextUtils.isEmpty(message.mediaPath)) {
                                    deleteStorageObjectAsync(bearerHeader, message.mediaPath);
                                }
                                callback.onSuccess(data);
                            }

                            @Override
                            public void onError(@NonNull String errorMessage) {
                                if (isStorageDirectDeleteError(errorMessage)) {
                                    apiService.deleteMessageDirect(
                                            SupabaseClient.SUPABASE_ANON_KEY,
                                            bearerHeader,
                                            "eq." + message.id,
                                            "eq." + userId
                                    ).enqueue(new VoidCallback(new ResultCallback<>() {
                                        @Override
                                        public void onSuccess(Void data) {
                                            if (!TextUtils.isEmpty(message.mediaPath)) {
                                                deleteStorageObjectAsync(bearerHeader, message.mediaPath);
                                            }
                                            callback.onSuccess(data);
                                        }

                                        @Override
                                        public void onError(@NonNull String fallbackError) {
                                            callback.onError(fallbackError);
                                        }
                                    }));
                                } else {
                                    callback.onError(errorMessage);
                                }
                            }
                        }));
            }

            @Override
            public void onAuthError(@NonNull String message) {
                callback.onError(message);
            }
        });
    }

    private void deleteStorageObjectAsync(@NonNull String bearerHeader, @NonNull String mediaPath) {
        ioExecutor.execute(() -> {
            try {
                String deleteUrl = getNormalizedBaseUrl() + "storage/v1/object/" + BUCKET_CHAT_MEDIA + "/" + mediaPath;
                Request request = new Request.Builder()
                        .url(deleteUrl)
                        .delete()
                        .header("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                        .header("Authorization", bearerHeader)
                        .build();
                try (okhttp3.Response ignored = rawHttpClient.newCall(request).execute()) {
                    // Best-effort cleanup via Storage API
                }
            } catch (Exception ignored) {
            }
        });
    }

    public void setDisappearingTimer(@NonNull Context context,
                                     @NonNull String conversationId,
                                     int seconds,
                                     @NonNull ResultCallback<Void> callback) {
        HiddenChatAuthHelper.resolveAuth(context, new HiddenChatAuthHelper.TokenCallback() {
            @Override
            public void onTokenReady(@NonNull String userId, @NonNull String bearerHeader, @NonNull String rawJwt) {
                Map<String, Object> body = new HashMap<>();
                body.put("disappearing_seconds", Math.max(0, seconds));
                apiService.updateConversation(
                        SupabaseClient.SUPABASE_ANON_KEY,
                        bearerHeader,
                        "eq." + conversationId,
                        body
                ).enqueue(new VoidCallback(callback));
            }

            @Override
            public void onAuthError(@NonNull String message) {
                callback.onError(message);
            }
        });
    }

    public void updateConversationNotificationPrefs(@NonNull Context context,
                                                    @NonNull String conversationId,
                                                    boolean isMuted,
                                                    boolean hidePreview,
                                                    @NonNull ResultCallback<Void> callback) {
        HiddenChatAuthHelper.resolveAuth(context, new HiddenChatAuthHelper.TokenCallback() {
            @Override
            public void onTokenReady(@NonNull String userId, @NonNull String bearerHeader, @NonNull String rawJwt) {
                Map<String, String> filters = new HashMap<>();
                filters.put("conversation_id", "eq." + conversationId);
                filters.put("user_id", "eq." + userId);

                Map<String, Object> body = new HashMap<>();
                body.put("is_muted", isMuted);
                body.put("hide_preview", hidePreview);

                apiService.updateParticipantPrefs(SupabaseClient.SUPABASE_ANON_KEY, bearerHeader, filters, body)
                        .enqueue(new VoidCallback(callback));
            }

            @Override
            public void onAuthError(@NonNull String message) {
                callback.onError(message);
            }
        });
    }

    public void blockUser(@NonNull Context context,
                          @NonNull String targetUserId,
                          @NonNull ResultCallback<Void> callback) {
        HiddenChatAuthHelper.resolveAuth(context, new HiddenChatAuthHelper.TokenCallback() {
            @Override
            public void onTokenReady(@NonNull String userId, @NonNull String bearerHeader, @NonNull String rawJwt) {
                Map<String, Object> body = new HashMap<>();
                body.put("blocker_id", userId);
                body.put("blocked_id", targetUserId);
                apiService.blockUser(SupabaseClient.SUPABASE_ANON_KEY, bearerHeader, body)
                        .enqueue(new VoidCallback(callback));
            }

            @Override
            public void onAuthError(@NonNull String message) {
                callback.onError(message);
            }
        });
    }

    public void unblockUser(@NonNull Context context,
                            @NonNull String targetUserId,
                            @NonNull ResultCallback<Void> callback) {
        HiddenChatAuthHelper.resolveAuth(context, new HiddenChatAuthHelper.TokenCallback() {
            @Override
            public void onTokenReady(@NonNull String userId, @NonNull String bearerHeader, @NonNull String rawJwt) {
                apiService.unblockUser(
                        SupabaseClient.SUPABASE_ANON_KEY,
                        bearerHeader,
                        "eq." + userId,
                        "eq." + targetUserId
                ).enqueue(new VoidCallback(callback));
            }

            @Override
            public void onAuthError(@NonNull String message) {
                callback.onError(message);
            }
        });
    }

    public void listBlockedUsers(@NonNull Context context,
                                 @NonNull ResultCallback<List<BlockedUserItem>> callback) {
        HiddenChatAuthHelper.resolveAuth(context, new HiddenChatAuthHelper.TokenCallback() {
            @Override
            public void onTokenReady(@NonNull String userId, @NonNull String bearerHeader, @NonNull String rawJwt) {
                apiService.listBlockedUsers(SupabaseClient.SUPABASE_ANON_KEY, bearerHeader, new HashMap<>())
                        .enqueue(new Callback<>() {
                            @Override
                            public void onResponse(@NonNull Call<List<BlockedUserItem>> call, @NonNull Response<List<BlockedUserItem>> response) {
                                if (response.isSuccessful()) {
                                    callback.onSuccess(response.body() != null ? response.body() : Collections.emptyList());
                                } else {
                                    callback.onError(parseError(response));
                                }
                            }

                            @Override
                            public void onFailure(@NonNull Call<List<BlockedUserItem>> call, @NonNull Throwable t) {
                                callback.onError("Unable to load blocked users");
                            }
                        });
            }

            @Override
            public void onAuthError(@NonNull String message) {
                callback.onError(message);
            }
        });
    }

    public void reportUser(@NonNull Context context,
                           @NonNull String targetUserId,
                           @Nullable String conversationId,
                           @Nullable String messageId,
                           @NonNull String reason,
                           @NonNull String details,
                           @NonNull ResultCallback<Void> callback) {
        HiddenChatAuthHelper.resolveAuth(context, new HiddenChatAuthHelper.TokenCallback() {
            @Override
            public void onTokenReady(@NonNull String userId, @NonNull String bearerHeader, @NonNull String rawJwt) {
                Map<String, Object> body = new HashMap<>();
                body.put("reporter_id", userId);
                body.put("reported_user_id", targetUserId);
                if (!TextUtils.isEmpty(conversationId)) body.put("conversation_id", conversationId);
                if (!TextUtils.isEmpty(messageId)) body.put("message_id", messageId);
                body.put("reason", reason);
                body.put("details", details);

                apiService.reportUser(SupabaseClient.SUPABASE_ANON_KEY, bearerHeader, body)
                        .enqueue(new VoidCallback(callback));
            }

            @Override
            public void onAuthError(@NonNull String message) {
                callback.onError(message);
            }
        });
    }

    public void fetchSettings(@NonNull Context context, @NonNull ResultCallback<ChatSettings> callback) {
        HiddenChatAuthHelper.resolveAuth(context, new HiddenChatAuthHelper.TokenCallback() {
            @Override
            public void onTokenReady(@NonNull String userId, @NonNull String bearerHeader, @NonNull String rawJwt) {
                apiService.fetchChatSettings(
                        SupabaseClient.SUPABASE_ANON_KEY,
                        bearerHeader,
                        "eq." + userId,
                        "*"
                ).enqueue(new Callback<>() {
                    @Override
                    public void onResponse(@NonNull Call<List<ChatSettings>> call, @NonNull Response<List<ChatSettings>> response) {
                        if (response.isSuccessful() && response.body() != null && !response.body().isEmpty()) {
                            callback.onSuccess(response.body().get(0));
                        } else if (response.isSuccessful()) {
                            ChatSettings defaults = new ChatSettings();
                            defaults.userId = userId;
                            callback.onSuccess(defaults);
                        } else {
                            callback.onError(parseError(response));
                        }
                    }

                    @Override
                    public void onFailure(@NonNull Call<List<ChatSettings>> call, @NonNull Throwable t) {
                        callback.onError("Unable to load settings");
                    }
                });
            }

            @Override
            public void onAuthError(@NonNull String message) {
                callback.onError(message);
            }
        });
    }

    public void saveSettings(@NonNull Context context,
                             @NonNull ChatSettings settings,
                             @NonNull ResultCallback<ChatSettings> callback) {
        HiddenChatAuthHelper.resolveAuth(context, new HiddenChatAuthHelper.TokenCallback() {
            @Override
            public void onTokenReady(@NonNull String userId, @NonNull String bearerHeader, @NonNull String rawJwt) {
                Map<String, Object> body = new HashMap<>();
                body.put("user_id", userId);
                body.put("show_online_status", settings.showOnlineStatus);
                body.put("show_last_seen", settings.showLastSeen);
                body.put("read_receipts_enabled", settings.readReceiptsEnabled);
                body.put("hide_notification_preview", settings.hideNotificationPreview);
                body.put("allow_message_requests", settings.allowMessageRequests);
                body.put("default_disappearing_seconds", settings.defaultDisappearingSeconds);
                body.put("chat_theme_mode", settings.chatThemeMode);

                apiService.upsertChatSettings(
                        SupabaseClient.SUPABASE_ANON_KEY,
                        bearerHeader,
                        "resolution=merge-duplicates,return=representation",
                        body
                ).enqueue(new Callback<>() {
                    @Override
                    public void onResponse(@NonNull Call<List<ChatSettings>> call, @NonNull Response<List<ChatSettings>> response) {
                        if (response.isSuccessful() && response.body() != null && !response.body().isEmpty()) {
                            callback.onSuccess(response.body().get(0));
                        } else if (response.isSuccessful()) {
                            callback.onSuccess(settings);
                        } else {
                            callback.onError(parseError(response));
                        }
                    }

                    @Override
                    public void onFailure(@NonNull Call<List<ChatSettings>> call, @NonNull Throwable t) {
                        callback.onError("Unable to save settings");
                    }
                });
            }

            @Override
            public void onAuthError(@NonNull String message) {
                callback.onError(message);
            }
        });
    }

    public void listMessageRequests(@NonNull Context context,
                                    @NonNull ResultCallback<List<ChatMessageRequest>> callback) {
        HiddenChatAuthHelper.resolveAuth(context, new HiddenChatAuthHelper.TokenCallback() {
            @Override
            public void onTokenReady(@NonNull String userId, @NonNull String bearerHeader, @NonNull String rawJwt) {
                apiService.listMessageRequests(SupabaseClient.SUPABASE_ANON_KEY, bearerHeader, new HashMap<>())
                        .enqueue(new Callback<>() {
                            @Override
                            public void onResponse(@NonNull Call<List<ChatMessageRequest>> call, @NonNull Response<List<ChatMessageRequest>> response) {
                                if (response.isSuccessful()) {
                                    callback.onSuccess(response.body() != null ? response.body() : Collections.emptyList());
                                } else {
                                    callback.onError(parseError(response));
                                }
                            }

                            @Override
                            public void onFailure(@NonNull Call<List<ChatMessageRequest>> call, @NonNull Throwable t) {
                                callback.onError("Unable to load requests");
                            }
                        });
            }

            @Override
            public void onAuthError(@NonNull String message) {
                callback.onError(message);
            }
        });
    }

    @Nullable
    private com.amstudio.upmart.chat.models.ChatConversationRequestState fetchRequestStateDirectSync(
            @NonNull String bearerHeader,
            @NonNull String conversationId) {
        JsonObject row = fetchConversationRequestRowSync(bearerHeader, conversationId);
        if (row == null) return null;
        com.amstudio.upmart.chat.models.ChatConversationRequestState state =
                new com.amstudio.upmart.chat.models.ChatConversationRequestState();
        state.requestId = getJsonString(row, "id");
        state.senderId = getJsonString(row, "sender_id");
        state.recipientId = getJsonString(row, "recipient_id");
        state.status = getJsonString(row, "status");
        return state;
    }

    public void fetchConversationRequestState(@NonNull Context context,
                                              @NonNull String conversationId,
                                              @NonNull ResultCallback<com.amstudio.upmart.chat.models.ChatConversationRequestState> callback) {
        HiddenChatAuthHelper.resolveAuth(context, new HiddenChatAuthHelper.TokenCallback() {
            @Override
            public void onTokenReady(@NonNull String userId, @NonNull String bearerHeader, @NonNull String rawJwt) {
                Map<String, Object> body = new HashMap<>();
                body.put("p_conversation_id", conversationId);
                apiService.getConversationRequestState(SupabaseClient.SUPABASE_ANON_KEY, bearerHeader, body)
                        .enqueue(new Callback<>() {
                            @Override
                            public void onResponse(@NonNull Call<List<com.amstudio.upmart.chat.models.ChatConversationRequestState>> call,
                                                   @NonNull Response<List<com.amstudio.upmart.chat.models.ChatConversationRequestState>> response) {
                                if (response.isSuccessful() && response.body() != null && !response.body().isEmpty()) {
                                    callback.onSuccess(response.body().get(0));
                                    return;
                                }
                                ioExecutor.execute(() -> {
                                    com.amstudio.upmart.chat.models.ChatConversationRequestState fallback =
                                            fetchRequestStateDirectSync(bearerHeader, conversationId);
                                    mainHandler.post(() -> callback.onSuccess(fallback));
                                });
                            }

                            @Override
                            public void onFailure(@NonNull Call<List<com.amstudio.upmart.chat.models.ChatConversationRequestState>> call,
                                                  @NonNull Throwable t) {
                                ioExecutor.execute(() -> {
                                    com.amstudio.upmart.chat.models.ChatConversationRequestState fallback =
                                            fetchRequestStateDirectSync(bearerHeader, conversationId);
                                    if (fallback != null) {
                                        mainHandler.post(() -> callback.onSuccess(fallback));
                                    } else {
                                        mainHandler.post(() -> callback.onError("Unable to check request status"));
                                    }
                                });
                            }
                        });
            }

            @Override
            public void onAuthError(@NonNull String message) {
                callback.onError(message);
            }
        });
    }

    public void ensureMessageRequestsEnabled(@NonNull Context context) {
        fetchSettings(context, new ResultCallback<>() {
            @Override
            public void onSuccess(ChatSettings data) {
                if (data != null && !data.allowMessageRequests) {
                    data.allowMessageRequests = true;
                    saveSettings(context, data, new ResultCallback<>() {
                        @Override
                        public void onSuccess(ChatSettings saved) {}

                        @Override
                        public void onError(@NonNull String message) {}
                    });
                }
            }

            @Override
            public void onError(@NonNull String message) {}
        });
    }

    public void respondMessageRequest(@NonNull Context context,
                                      @NonNull String requestId,
                                      @NonNull String conversationId,
                                      @NonNull String peerUserId,
                                      @NonNull String action,
                                      @NonNull ResultCallback<Void> callback) {
        HiddenChatAuthHelper.resolveAuth(context, new HiddenChatAuthHelper.TokenCallback() {
            @Override
            public void onTokenReady(@NonNull String userId, @NonNull String bearerHeader, @NonNull String rawJwt) {
                if ("declined".equalsIgnoreCase(action)) {
                    ioExecutor.execute(() -> {
                        boolean updated = updateRequestStatusDirectSync(bearerHeader, requestId, "declined");
                        if (!updated) {
                            postError(callback, "Unable to delete message request");
                            return;
                        }
                        ZegoChatClient.getInstance(context).sendRequestStatusUpdate(conversationId, peerUserId, "declined");
                        mainHandler.post(() -> purgeAllConversationMessages(context, conversationId, peerUserId, callback));
                    });
                    return;
                }

                Map<String, Object> body = new HashMap<>();
                body.put("p_request_id", requestId);
                body.put("p_action", action);
                apiService.respondMessageRequest(SupabaseClient.SUPABASE_ANON_KEY, bearerHeader, body)
                        .enqueue(new VoidCallback(new ResultCallback<>() {
                            @Override
                            public void onSuccess(Void data) {
                                ZegoChatClient.getInstance(context).sendRequestStatusUpdate(conversationId, peerUserId, action);
                                callback.onSuccess(data);
                            }

                            @Override
                            public void onError(@NonNull String message) {
                                ioExecutor.execute(() -> {
                                    if (updateRequestStatusDirectSync(bearerHeader, requestId, action)) {
                                        ZegoChatClient.getInstance(context).sendRequestStatusUpdate(conversationId, peerUserId, action);
                                        mainHandler.post(() -> callback.onSuccess(null));
                                    } else {
                                        postError(callback, message);
                                    }
                                });
                            }
                        }));
            }

            @Override
            public void onAuthError(@NonNull String message) {
                callback.onError(message);
            }
        });
    }

    private boolean updateRequestStatusDirectSync(@NonNull String bearerHeader,
                                                  @NonNull String requestId,
                                                  @NonNull String status) {
        try {
            Map<String, Object> patch = new HashMap<>();
            patch.put("status", status);
            String url = getNormalizedBaseUrl() + "rest/v1/chat_message_requests?id=eq." + requestId;
            RequestBody rb = RequestBody.create(
                    new com.google.gson.Gson().toJson(patch),
                    MediaType.parse("application/json")
            );
            Request req = new Request.Builder()
                    .url(url)
                    .patch(rb)
                    .header("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                    .header("Authorization", bearerHeader)
                    .build();
            try (okhttp3.Response resp = rawHttpClient.newCall(req).execute()) {
                return resp.isSuccessful();
            }
        } catch (Exception e) {
            return false;
        }
    }

    public void updatePresence(@NonNull Context context, boolean isOnline) {
        HiddenChatAuthHelper.resolveAuth(context, new HiddenChatAuthHelper.TokenCallback() {
            @Override
            public void onTokenReady(@NonNull String userId, @NonNull String bearerHeader, @NonNull String rawJwt) {
                Map<String, Object> body = new HashMap<>();
                body.put("p_is_online", isOnline);
                apiService.updatePresence(SupabaseClient.SUPABASE_ANON_KEY, bearerHeader, body)
                        .enqueue(new EmptyCallback());
            }

            @Override
            public void onAuthError(@NonNull String message) {}
        });
    }

    @Nullable
    private byte[] compressImageToJpeg(@NonNull ContentResolver resolver, @NonNull Uri uri) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream is = resolver.openInputStream(uri)) {
                if (is == null) return null;
                BitmapFactory.decodeStream(is, null, bounds);
            }

            int maxDim = 1280;
            int sampleSize = 1;
            while ((bounds.outWidth / sampleSize) > maxDim || (bounds.outHeight / sampleSize) > maxDim) {
                sampleSize *= 2;
            }

            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sampleSize;
            Bitmap bitmap;
            try (InputStream is2 = resolver.openInputStream(uri)) {
                if (is2 == null) return null;
                bitmap = BitmapFactory.decodeStream(is2, null, opts);
            }
            if (bitmap == null) return null;

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out);
            bitmap.recycle();
            return out.toByteArray();
        } catch (Exception e) {
            return null;
        }
    }

    private void postError(@NonNull ResultCallback<?> callback, @NonNull String msg) {
        mainHandler.post(() -> callback.onError(msg));
    }

    private String parseError(Response<?> response) {
        try {
            if (response.errorBody() != null) {
                String raw = response.errorBody().string();
                return extractMessage(raw);
            }
        } catch (Exception ignored) {
        }
        return "Request failed (HTTP " + response.code() + ")";
    }

    private String extractMessage(@NonNull String raw) {
        String msg = "";
        try {
            JsonObject obj = JsonParser.parseString(raw).getAsJsonObject();
            if (obj.has("message") && !obj.get("message").isJsonNull()) {
                msg = obj.get("message").getAsString();
            } else if (obj.has("error_description") && !obj.get("error_description").isJsonNull()) {
                msg = obj.get("error_description").getAsString();
            } else if (obj.has("error") && !obj.get("error").isJsonNull()) {
                msg = obj.get("error").getAsString();
            }
        } catch (Exception ignored) {
        }
        if (TextUtils.isEmpty(msg)) {
            msg = TextUtils.isEmpty(raw) ? "Unexpected server error" : raw;
        }
        String lower = msg.toLowerCase();
        if (lower.contains("no suitable key") || lower.contains("wrong key type")) {
            return "Enable Firebase Auth in Supabase (Authentication → Providers → Firebase, Project ID: upmart-9b6e3) or sign in with Email/Password.";
        }
        if (lower.contains("could not find the table") || lower.contains("could not find the function") || raw.contains("PGRST205") || raw.contains("PGRST202")) {
            return "Hidden Space SQL setup is missing. Please run 20261216_hidden_chat.sql in Supabase SQL Editor.";
        }
        return msg;
    }

    private class VoidCallback implements Callback<ResponseBody> {
        private final ResultCallback<Void> callback;

        VoidCallback(ResultCallback<Void> callback) {
            this.callback = callback;
        }

        @Override
        public void onResponse(@NonNull Call<ResponseBody> call, @NonNull Response<ResponseBody> response) {
            if (response.isSuccessful()) {
                callback.onSuccess(null);
            } else {
                callback.onError(parseError(response));
            }
        }

        @Override
        public void onFailure(@NonNull Call<ResponseBody> call, @NonNull Throwable t) {
            callback.onError("Network error: " + t.getLocalizedMessage());
        }
    }

    private static class EmptyCallback implements Callback<ResponseBody> {
        @Override
        public void onResponse(@NonNull Call<ResponseBody> call, @NonNull Response<ResponseBody> response) {}

        @Override
        public void onFailure(@NonNull Call<ResponseBody> call, @NonNull Throwable t) {}
    }
}
