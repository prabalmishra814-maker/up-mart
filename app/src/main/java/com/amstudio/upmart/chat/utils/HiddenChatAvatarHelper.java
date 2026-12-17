package com.amstudio.upmart.chat.utils;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.widget.ImageView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.bumptech.glide.Glide;
import java.util.Locale;

/**
 * Renders Telegram-style colorful circular initials avatars as fallbacks
 * when a user does not have a profile photo set.
 */
public final class HiddenChatAvatarHelper {

    private static final int[] PALETTE = new int[]{
            0xFFE17076,
            0xFF7BC862,
            0xFFE5A64E,
            0xFF65AADD,
            0xFFA695E7,
            0xFFEE7AAE,
            0xFF6EC9CB
    };

    private HiddenChatAvatarHelper() {}

    public static void bindAvatar(@NonNull Context context,
                                  @NonNull ImageView target,
                                  @Nullable String avatarUrl,
                                  @Nullable String displayName,
                                  @Nullable String username) {
        Drawable fallback = createInitialsDrawable(context, displayName, username);
        if (!TextUtils.isEmpty(avatarUrl)) {
            target.setPadding(0, 0, 0, 0);
            target.setBackground(null);
            Glide.with(context)
                    .load(avatarUrl)
                    .placeholder(fallback)
                    .error(fallback)
                    .circleCrop()
                    .into(target);
        } else {
            target.setPadding(0, 0, 0, 0);
            target.setBackground(null);
            target.setImageDrawable(fallback);
        }
    }

    @NonNull
    public static Drawable createInitialsDrawable(@NonNull Context context,
                                                  @Nullable String displayName,
                                                  @Nullable String username) {
        String label = !TextUtils.isEmpty(displayName) ? displayName.trim() : "";
        if (label.isEmpty() && !TextUtils.isEmpty(username)) {
            label = username.trim().replace("@", "");
        }
        String initials = extractInitials(label);
        String key = !TextUtils.isEmpty(username) ? username.toLowerCase(Locale.US) : label.toLowerCase(Locale.US);
        int bgColor = PALETTE[Math.abs(key.hashCode()) % PALETTE.length];

        float density = context.getResources().getDisplayMetrics().density;
        int sizePx = Math.max(96, Math.round(52 * density));
        Bitmap bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);

        Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        bgPaint.setColor(bgColor);
        float radius = sizePx / 2f;
        canvas.drawCircle(radius, radius, radius, bgPaint);

        Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        textPaint.setColor(Color.WHITE);
        textPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        textPaint.setTextSize(sizePx * 0.40f);
        textPaint.setTextAlign(Paint.Align.CENTER);

        Rect bounds = new Rect();
        textPaint.getTextBounds(initials, 0, initials.length(), bounds);
        float y = radius - bounds.exactCenterY();
        canvas.drawText(initials, radius, y, textPaint);

        return new BitmapDrawable(context.getResources(), bmp);
    }

    @NonNull
    private static String extractInitials(@NonNull String raw) {
        if (raw.isEmpty()) return "U";
        String[] parts = raw.split("[\\s_]+");
        if (parts.length >= 2 && !parts[0].isEmpty() && !parts[1].isEmpty()) {
            return ("" + Character.toUpperCase(parts[0].charAt(0))
                    + Character.toUpperCase(parts[1].charAt(0)));
        }
        String clean = raw.replaceAll("[^A-Za-z0-9]", "");
        if (clean.length() >= 2) {
            return clean.substring(0, 2).toUpperCase(Locale.US);
        }
        if (clean.length() == 1) {
            return clean.toUpperCase(Locale.US);
        }
        return raw.substring(0, 1).toUpperCase(Locale.US);
    }
}
