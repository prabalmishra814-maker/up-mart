package com.amstudio.upmart.chat.utils;

import androidx.annotation.Nullable;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

public class HiddenChatTimeUtils {

    private static final String[] ISO_PATTERNS = new String[]{
            "yyyy-MM-dd'T'HH:mm:ss.SSSSSSXXX",
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss.SSSSSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'"
    };

    @Nullable
    public static Date parseIso(@Nullable String iso) {
        if (iso == null || iso.trim().isEmpty()) return null;
        String clean = iso.trim();
        // Normalize "+00:00" or fractional digits for Android API 24 compatibility
        if (clean.endsWith("+00:00")) {
            clean = clean.substring(0, clean.length() - 6) + "Z";
        }
        int dotIdx = clean.indexOf('.');
        if (dotIdx > 0) {
            int zIdx = clean.indexOf('Z', dotIdx);
            int plusIdx = clean.indexOf('+', dotIdx);
            int endFrac = zIdx > 0 ? zIdx : (plusIdx > 0 ? plusIdx : clean.length());
            if (endFrac - dotIdx > 4) {
                clean = clean.substring(0, dotIdx + 4) + clean.substring(endFrac);
            }
        }
        for (String pattern : ISO_PATTERNS) {
            try {
                SimpleDateFormat sdf = new SimpleDateFormat(pattern, Locale.US);
                sdf.setTimeZone(TimeZone.getTimeZone("UTC"));
                return sdf.parse(clean);
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    public static String toIsoUtc(long epochMs) {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US);
        sdf.setTimeZone(TimeZone.getTimeZone("UTC"));
        return sdf.format(new Date(epochMs));
    }

    public static String formatMessageTime(@Nullable String iso) {
        Date date = parseIso(iso);
        if (date == null) return "";
        SimpleDateFormat out = new SimpleDateFormat("h:mm a", Locale.getDefault());
        return out.format(date);
    }

    public static String formatChatListTime(@Nullable String iso) {
        Date date = parseIso(iso);
        if (date == null) return "";

        Calendar now = Calendar.getInstance();
        Calendar msg = Calendar.getInstance();
        msg.setTime(date);

        if (now.get(Calendar.YEAR) == msg.get(Calendar.YEAR)
                && now.get(Calendar.DAY_OF_YEAR) == msg.get(Calendar.DAY_OF_YEAR)) {
            return new SimpleDateFormat("h:mm a", Locale.getDefault()).format(date);
        }

        now.add(Calendar.DAY_OF_YEAR, -1);
        if (now.get(Calendar.YEAR) == msg.get(Calendar.YEAR)
                && now.get(Calendar.DAY_OF_YEAR) == msg.get(Calendar.DAY_OF_YEAR)) {
            return "Yesterday";
        }

        return new SimpleDateFormat("d MMM", Locale.getDefault()).format(date);
    }

    public static String formatLastSeen(@Nullable String iso) {
        Date date = parseIso(iso);
        if (date == null) return "last seen recently";

        long diffMs = System.currentTimeMillis() - date.getTime();
        if (diffMs < 60_000L) return "last seen just now";
        if (diffMs < 3600_000L) {
            long mins = diffMs / 60_000L;
            return "last seen " + mins + "m ago";
        }
        if (diffMs < 86_400_000L) {
            return "last seen today at " + new SimpleDateFormat("h:mm a", Locale.getDefault()).format(date);
        }
        return "last seen " + new SimpleDateFormat("d MMM, h:mm a", Locale.getDefault()).format(date);
    }

    public static String formatDisappearingLabel(int seconds) {
        if (seconds <= 0) return "After Seen";
        if (seconds == 3600) return "1 hour";
        if (seconds == 86400) return "24 hours";
        if (seconds == 604800) return "7 days";
        if (seconds < 3600) return (seconds / 60) + " min";
        return (seconds / 3600) + " hr";
    }
}
