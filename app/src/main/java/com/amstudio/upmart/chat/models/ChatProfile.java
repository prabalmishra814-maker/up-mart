package com.amstudio.upmart.chat.models;

import com.google.gson.annotations.SerializedName;

public class ChatProfile {
    @SerializedName("user_id")
    public String userId;

    @SerializedName("username")
    public String username;

    @SerializedName("display_name")
    public String displayName;

    @SerializedName("avatar_url")
    public String avatarUrl;

    @SerializedName("bio")
    public String bio;

    @SerializedName("e2ee_public_key")
    public String e2eePublicKey;

    @SerializedName("is_online")
    public boolean isOnline;

    @SerializedName("last_seen")
    public String lastSeen;

    @SerializedName("is_blocked_by_me")
    public boolean isBlockedByMe;

    public String getSafeDisplayName() {
        if (displayName != null && !displayName.trim().isEmpty()) {
            return displayName.trim();
        }
        return username != null ? "@" + username : "UP Mart User";
    }

    public String getHandle() {
        return username != null && !username.isEmpty() ? "@" + username : "";
    }
}
