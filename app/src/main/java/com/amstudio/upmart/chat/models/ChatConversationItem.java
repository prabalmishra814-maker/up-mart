package com.amstudio.upmart.chat.models;

import com.google.gson.annotations.SerializedName;

public class ChatConversationItem {
    @SerializedName("conversation_id")
    public String conversationId;

    @SerializedName("peer_user_id")
    public String peerUserId;

    @SerializedName("peer_username")
    public String peerUsername;

    @SerializedName("peer_display_name")
    public String peerDisplayName;

    @SerializedName("peer_avatar_url")
    public String peerAvatarUrl;

    @SerializedName("peer_e2ee_public_key")
    public String peerE2eePublicKey;

    @SerializedName("peer_is_online")
    public boolean peerIsOnline;

    @SerializedName("peer_last_seen")
    public String peerLastSeen;

    @SerializedName("last_message_preview")
    public String lastMessagePreview;

    @SerializedName("last_message_type")
    public String lastMessageType;

    @SerializedName("last_message_at")
    public String lastMessageAt;

    @SerializedName("last_sender_id")
    public String lastSenderId;

    @SerializedName("unread_count")
    public int unreadCount;

    @SerializedName("is_muted")
    public boolean isMuted;

    @SerializedName("hide_preview")
    public boolean hidePreview;

    @SerializedName("disappearing_seconds")
    public int disappearingSeconds;

    @SerializedName("request_id")
    public String requestId;

    @SerializedName("request_sender_id")
    public String requestSenderId;

    @SerializedName("request_status")
    public String requestStatus;

    @SerializedName("is_blocked_by_me")
    public boolean isBlockedByMe;

    @SerializedName("has_blocked_me")
    public boolean hasBlockedMe;

    public String getPeerTitle() {
        if (peerDisplayName != null && !peerDisplayName.trim().isEmpty()) {
            return peerDisplayName.trim();
        }
        return peerUsername != null && !peerUsername.isEmpty() ? "@" + peerUsername : "User";
    }

    public String getPeerHandle() {
        return peerUsername != null && !peerUsername.isEmpty() ? "@" + peerUsername : "";
    }
}
