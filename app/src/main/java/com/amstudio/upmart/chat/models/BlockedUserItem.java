package com.amstudio.upmart.chat.models;

import com.google.gson.annotations.SerializedName;

public class BlockedUserItem {
    @SerializedName("blocked_id")
    public String blockedId;

    @SerializedName("username")
    public String username;

    @SerializedName("display_name")
    public String displayName;

    @SerializedName("avatar_url")
    public String avatarUrl;

    @SerializedName("created_at")
    public String createdAt;
}
