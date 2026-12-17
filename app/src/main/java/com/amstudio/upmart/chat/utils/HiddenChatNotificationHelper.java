package com.amstudio.upmart.chat.utils;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import com.amstudio.upmart.R;
import com.amstudio.upmart.chat.security.HiddenChatLockManager;

/**
 * Privacy-first local notification helper for Hidden Chat.
 * Hides message text from notification previews by default.
 */
public class HiddenChatNotificationHelper {

    private static final String CHANNEL_ID = "upmart_private_messages";

    public static void showPrivacyAwareNotification(@NonNull Context context,
                                                    @NonNull String senderHandle,
                                                    @NonNull String messageContent,
                                                    boolean chatMuted,
                                                    boolean chatHidePreview,
                                                    int notificationId) {
        if (chatMuted) return;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                return;
            }
        }

        ensureChannel(context);

        boolean globalHidePreview = new HiddenChatLockManager(context).isHideNotificationPreview();
        boolean hideContent = globalHidePreview || chatHidePreview;

        String title = hideContent ? "UP Mart Messages" : senderHandle;
        String body = hideContent ? "You have a new private message" : messageContent;

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_lock_chat)
                .setContentTitle(title)
                .setContentText(body)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setAutoCancel(true);

        NotificationManagerCompat.from(context).notify(notificationId, builder.build());
    }

    private static void ensureChannel(@NonNull Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager manager = context.getSystemService(NotificationManager.class);
            if (manager == null) return;
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                NotificationChannel channel = new NotificationChannel(
                        CHANNEL_ID,
                        "Private Messages",
                        NotificationManager.IMPORTANCE_DEFAULT
                );
                channel.setLockscreenVisibility(android.app.Notification.VISIBILITY_PRIVATE);
                manager.createNotificationChannel(channel);
            }
        }
    }
}
