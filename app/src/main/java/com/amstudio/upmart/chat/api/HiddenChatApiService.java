package com.amstudio.upmart.chat.api;

import com.amstudio.upmart.chat.models.BlockedUserItem;
import com.amstudio.upmart.chat.models.ChatConversationItem;
import com.amstudio.upmart.chat.models.ChatMessage;
import com.amstudio.upmart.chat.models.ChatMessageRequest;
import com.amstudio.upmart.chat.models.ChatProfile;
import com.amstudio.upmart.chat.models.ChatSettings;
import java.util.List;
import java.util.Map;
import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.DELETE;
import retrofit2.http.GET;
import retrofit2.http.Header;
import retrofit2.http.PATCH;
import retrofit2.http.POST;
import retrofit2.http.Query;
import retrofit2.http.QueryMap;

public interface HiddenChatApiService {

    @GET("/rest/v1/user_profiles")
    Call<List<ChatProfile>> fetchUserProfile(
            @Header("apikey") String apiKey,
            @Header("Authorization") String authHeader,
            @Query("user_id") String userIdFilter,
            @Query("select") String select
    );

    @POST("/rest/v1/rpc/chat_is_username_available")
    Call<Boolean> isUsernameAvailable(
            @Header("apikey") String apiKey,
            @Header("Authorization") String authHeader,
            @Body Map<String, Object> body
    );

    @POST("/rest/v1/rpc/chat_upsert_profile")
    Call<ChatProfile> upsertProfile(
            @Header("apikey") String apiKey,
            @Header("Authorization") String authHeader,
            @Body Map<String, Object> body
    );

    @POST("/rest/v1/rpc/chat_publish_e2ee_key")
    Call<ResponseBody> publishE2eeKey(
            @Header("apikey") String apiKey,
            @Header("Authorization") String authHeader,
            @Body Map<String, Object> body
    );

    @POST("/rest/v1/rpc/chat_search_users")
    Call<List<ChatProfile>> searchUsers(
            @Header("apikey") String apiKey,
            @Header("Authorization") String authHeader,
            @Body Map<String, Object> body
    );

    @POST("/rest/v1/rpc/chat_get_or_create_direct_conversation")
    Call<String> getOrCreateDirectConversation(
            @Header("apikey") String apiKey,
            @Header("Authorization") String authHeader,
            @Body Map<String, Object> body
    );

    @POST("/rest/v1/rpc/chat_list_conversations")
    Call<List<ChatConversationItem>> listConversations(
            @Header("apikey") String apiKey,
            @Header("Authorization") String authHeader,
            @Body Map<String, Object> body
    );

    @GET("/rest/v1/chat_messages")
    Call<List<ChatMessage>> fetchMessages(
            @Header("apikey") String apiKey,
            @Header("Authorization") String authHeader,
            @Query("conversation_id") String conversationIdFilter,
            @Query("select") String select,
            @Query("order") String order,
            @Query("limit") int limit
    );

    @POST("/rest/v1/rpc/chat_send_e2ee_message")
    Call<ChatMessage> sendE2eeMessage(
            @Header("apikey") String apiKey,
            @Header("Authorization") String authHeader,
            @Body Map<String, Object> body
    );

    @POST("/rest/v1/chat_messages")
    Call<List<ChatMessage>> insertMessageDirect(
            @Header("apikey") String apiKey,
            @Header("Authorization") String authHeader,
            @Header("Prefer") String prefer,
            @Body Map<String, Object> body
    );

    @DELETE("/rest/v1/chat_messages")
    Call<ResponseBody> deleteMessageDirect(
            @Header("apikey") String apiKey,
            @Header("Authorization") String authHeader,
            @Query("id") String idFilter,
            @Query("sender_id") String senderIdFilter
    );

    @POST("/rest/v1/rpc/chat_mark_conversation_delivered")
    Call<ResponseBody> markDelivered(
            @Header("apikey") String apiKey,
            @Header("Authorization") String authHeader,
            @Body Map<String, Object> body
    );

    @POST("/rest/v1/rpc/chat_mark_conversation_read")
    Call<ResponseBody> markRead(
            @Header("apikey") String apiKey,
            @Header("Authorization") String authHeader,
            @Body Map<String, Object> body
    );

    @POST("/rest/v1/rpc/chat_purge_message")
    Call<ResponseBody> purgeMessage(
            @Header("apikey") String apiKey,
            @Header("Authorization") String authHeader,
            @Body Map<String, Object> body
    );

    @POST("/rest/v1/rpc/chat_purge_conversation_messages")
    Call<ResponseBody> purgeConversationMessages(
            @Header("apikey") String apiKey,
            @Header("Authorization") String authHeader,
            @Body Map<String, Object> body
    );

    @POST("/rest/v1/rpc/chat_delete_message_for_me")
    Call<ResponseBody> deleteMessageForMe(
            @Header("apikey") String apiKey,
            @Header("Authorization") String authHeader,
            @Body Map<String, Object> body
    );

    @POST("/rest/v1/rpc/chat_delete_message_for_everyone")
    Call<ResponseBody> deleteMessageForEveryone(
            @Header("apikey") String apiKey,
            @Header("Authorization") String authHeader,
            @Body Map<String, Object> body
    );

    @PATCH("/rest/v1/chat_conversations")
    Call<ResponseBody> updateConversation(
            @Header("apikey") String apiKey,
            @Header("Authorization") String authHeader,
            @Query("id") String idFilter,
            @Body Map<String, Object> body
    );

    @PATCH("/rest/v1/chat_participants")
    Call<ResponseBody> updateParticipantPrefs(
            @Header("apikey") String apiKey,
            @Header("Authorization") String authHeader,
            @QueryMap Map<String, String> filters,
            @Body Map<String, Object> body
    );

    @POST("/rest/v1/chat_blocks")
    Call<ResponseBody> blockUser(
            @Header("apikey") String apiKey,
            @Header("Authorization") String authHeader,
            @Body Map<String, Object> body
    );

    @DELETE("/rest/v1/chat_blocks")
    Call<ResponseBody> unblockUser(
            @Header("apikey") String apiKey,
            @Header("Authorization") String authHeader,
            @Query("blocker_id") String blockerFilter,
            @Query("blocked_id") String blockedFilter
    );

    @POST("/rest/v1/rpc/chat_list_blocked_users")
    Call<List<BlockedUserItem>> listBlockedUsers(
            @Header("apikey") String apiKey,
            @Header("Authorization") String authHeader,
            @Body Map<String, Object> body
    );

    @POST("/rest/v1/chat_reports")
    Call<ResponseBody> reportUser(
            @Header("apikey") String apiKey,
            @Header("Authorization") String authHeader,
            @Body Map<String, Object> body
    );

    @GET("/rest/v1/user_chat_settings")
    Call<List<ChatSettings>> fetchChatSettings(
            @Header("apikey") String apiKey,
            @Header("Authorization") String authHeader,
            @Query("user_id") String userIdFilter,
            @Query("select") String select
    );

    @POST("/rest/v1/user_chat_settings")
    Call<List<ChatSettings>> upsertChatSettings(
            @Header("apikey") String apiKey,
            @Header("Authorization") String authHeader,
            @Header("Prefer") String prefer,
            @Body Map<String, Object> body
    );

    @POST("/rest/v1/rpc/chat_list_message_requests")
    Call<List<ChatMessageRequest>> listMessageRequests(
            @Header("apikey") String apiKey,
            @Header("Authorization") String authHeader,
            @Body Map<String, Object> body
    );

    @POST("/rest/v1/rpc/chat_get_conversation_request_state")
    Call<List<com.amstudio.upmart.chat.models.ChatConversationRequestState>> getConversationRequestState(
            @Header("apikey") String apiKey,
            @Header("Authorization") String authHeader,
            @Body Map<String, Object> body
    );

    @POST("/rest/v1/rpc/chat_respond_message_request")
    Call<ResponseBody> respondMessageRequest(
            @Header("apikey") String apiKey,
            @Header("Authorization") String authHeader,
            @Body Map<String, Object> body
    );

    @POST("/rest/v1/rpc/chat_update_presence")
    Call<ResponseBody> updatePresence(
            @Header("apikey") String apiKey,
            @Header("Authorization") String authHeader,
            @Body Map<String, Object> body
    );
}
