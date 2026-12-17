package com.amstudio.upmart.chat.models;

import com.google.gson.annotations.SerializedName;

public class ChatSettings {
    @SerializedName("user_id")
    public String userId;

    @SerializedName("show_online_status")
    public boolean showOnlineStatus = true;

    @SerializedName("show_last_seen")
    public boolean showLastSeen = true;

    @SerializedName("read_receipts_enabled")
    public boolean readReceiptsEnabled = true;

    @SerializedName("hide_notification_preview")
    public boolean hideNotificationPreview = true;

    @SerializedName("allow_message_requests")
    public boolean allowMessageRequests = true;

    @SerializedName("default_disappearing_seconds")
    public int defaultDisappearingSeconds = 0;

    @SerializedName("chat_theme_mode")
    public String chatThemeMode = "system";
}
