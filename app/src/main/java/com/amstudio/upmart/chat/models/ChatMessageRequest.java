package com.amstudio.upmart.chat.models;

import com.google.gson.annotations.SerializedName;

public class ChatMessageRequest {
    @SerializedName("request_id")
    public String requestId;

    @SerializedName("conversation_id")
    public String conversationId;

    @SerializedName("sender_id")
    public String senderId;

    @SerializedName("sender_username")
    public String senderUsername;

    @SerializedName("sender_display_name")
    public String senderDisplayName;

    @SerializedName("sender_avatar_url")
    public String senderAvatarUrl;

    @SerializedName("sender_e2ee_public_key")
    public String senderE2eePublicKey;

    @SerializedName("last_message_preview")
    public String lastMessagePreview;

    @SerializedName("created_at")
    public String createdAt;
}
