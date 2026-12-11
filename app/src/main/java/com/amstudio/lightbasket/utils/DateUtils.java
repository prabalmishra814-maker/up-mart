package com.amstudio.lightbasket.utils;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

public class DateUtils {

    /**
     * Converts a database timestamp ISO string (e.g., "2026-10-07T16:12:00Z" or "2026-10-07T16:12:00.123456+00:00")
     * to a formatted string in IST (Asia/Kolkata) timezone.
     * Output format: "07 Oct 2026, 09:42 PM"
     *
     * @param rawDate Raw timestamp string from Supabase database
     * @return Formatted date and time string in IST
     */
    public static String formatOrderDateTime(String rawDate) {
        if (rawDate == null || rawDate.trim().isEmpty() || rawDate.equalsIgnoreCase("null")) {
            return "Time unavailable";
        }

        String trimmed = rawDate.trim();

        // Check if string contains time component ('T' or ':' or space with time)
        boolean hasTimeComponent = trimmed.contains("T") || trimmed.contains(":") || (trimmed.contains(" ") && trimmed.length() > 10);

        if (!hasTimeComponent) {
            // Might be date-only string like "2026-10-07"
            try {
                SimpleDateFormat dateOnlyFormat = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
                Date date = dateOnlyFormat.parse(trimmed);
                if (date != null) {
                    SimpleDateFormat outFormat = new SimpleDateFormat("dd MMM yyyy", Locale.US);
                    return outFormat.format(date);
                }
            } catch (Exception ignored) {
                return trimmed;
            }
        }

        // Clean up fractional seconds with >3 digits to 3 digits (e.g., .123456 -> .123)
        String normalized = trimmed.replaceAll("(\\.\\d{3})\\d+", "$1");

        // Common ISO and SQL timestamp patterns from Supabase
        String[] parsePatterns = new String[] {
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss.SSS",
            "yyyy-MM-dd'T'HH:mm:ss",
            "yyyy-MM-dd HH:mm:ss.SSS",
            "yyyy-MM-dd HH:mm:ss"
        };

        Date parsedDate = null;

        for (String pattern : parsePatterns) {
            try {
                SimpleDateFormat sdf = new SimpleDateFormat(pattern, Locale.US);
                if (pattern.endsWith("'Z'") || !pattern.contains("X")) {
                    sdf.setTimeZone(TimeZone.getTimeZone("UTC"));
                }
                parsedDate = sdf.parse(normalized);
                if (parsedDate != null) {
                    break;
                }
            } catch (Exception ignored) {
            }
        }

        if (parsedDate != null) {
            SimpleDateFormat outputFormat = new SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US);
            outputFormat.setTimeZone(TimeZone.getTimeZone("Asia/Kolkata"));
            return outputFormat.format(parsedDate);
        }

        // Fallback: if parsing failed but has 'T', extract date part
        if (trimmed.contains("T")) {
            String[] parts = trimmed.split("T");
            if (parts.length > 0) {
                return parts[0];
            }
        }

        return trimmed;
    }
}
