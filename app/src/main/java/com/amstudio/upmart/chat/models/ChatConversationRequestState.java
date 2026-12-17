package com.amstudio.upmart.chat.models;

import com.google.gson.annotations.SerializedName;

public class ChatConversationRequestState {
    @SerializedName("request_id")
    public String requestId;

    @SerializedName("sender_id")
    public String senderId;

    @SerializedName("recipient_id")
    public String recipientId;

    @SerializedName("status")
    public String status;
}
