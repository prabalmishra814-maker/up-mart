package com.amstudio.upmart.chat.models;

import com.google.gson.annotations.SerializedName;
import java.util.List;

public class ChatMessage {
    @SerializedName("id")
    public String id;

    @SerializedName("conversation_id")
    public String conversationId;

    @SerializedName("sender_id")
    public String senderId;

    @SerializedName("message_type")
    public String messageType;

    // Populated only in RAM after local encryption/decryption; never sent to server in plaintext
    @SerializedName("content")
    public String content;

    @SerializedName("ciphertext_b64")
    public String ciphertextB64;

    @SerializedName("iv_b64")
    public String ivB64;

    @SerializedName("ephemeral_pub_b64")
    public String ephemeralPubB64;

    @SerializedName("wrapped_key_recipient")
    public String wrappedKeyRecipient;

    @SerializedName("wrapped_key_sender")
    public String wrappedKeySender;

    @SerializedName("media_path")
    public String mediaPath;

    @SerializedName("status")
    public String status;

    @SerializedName("delivered_at")
    public String deliveredAt;

    @SerializedName("read_at")
    public String readAt;

    @SerializedName("deleted_for")
    public List<String> deletedFor;

    @SerializedName("deleted_for_everyone")
    public boolean deletedForEveryone;

    @SerializedName("expires_at")
    public String expiresAt;

    @SerializedName("created_at")
    public String createdAt;

    // RAM-only decrypted image bytes & transient ZEGOCLOUD ZIM handle; never persisted
    public transient byte[] decryptedImageBytes;
    public transient boolean decryptionFailed;
    public transient Object zimMessage;
    public transient long zimTimestamp;
}
