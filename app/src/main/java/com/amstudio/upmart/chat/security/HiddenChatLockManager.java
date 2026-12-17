package com.amstudio.upmart.chat.security;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;
import android.util.Base64;
import androidx.annotation.NonNull;
import java.security.MessageDigest;
import java.security.SecureRandom;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * Manages optional local PIN & biometric lock, chat theme preference,
 * notification preview privacy, and clean session wipe for Hidden Chat.
 */
public class HiddenChatLockManager {

    public static final String AUTO_DELETE_OFF = "off";
    public static final String AUTO_DELETE_AFTER_SEEN = "after_seen";
    public static final String AUTO_DELETE_24_HOURS = "24h";

    private static final String PREF_NAME = "UPmartHiddenChatPrefs";
    private static final String KEY_PIN_HASH = "pin_hash";
    private static final String KEY_PIN_SALT = "pin_salt";
    private static final String KEY_PIN_LENGTH = "pin_length";
    private static final String KEY_BIOMETRIC_ENABLED = "biometric_enabled";
    private static final String KEY_HIDE_NOTIF_PREVIEW = "hide_notif_preview";
    private static final String KEY_THEME_MODE = "chat_theme_mode";
    private static final String KEY_AUTO_DELETE_MODE = "auto_delete_mode";

    // In-memory active Hidden Space session flag (never persists across app restarts
    // and is cleared whenever returning to shopping / Profile or locking manually).
    private static volatile boolean sessionUnlocked = false;

    private final SharedPreferences prefs;

    public HiddenChatLockManager(@NonNull Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public boolean isPinEnabled() {
        return !TextUtils.isEmpty(prefs.getString(KEY_PIN_HASH, ""))
                && !TextUtils.isEmpty(prefs.getString(KEY_PIN_SALT, ""));
    }

    public boolean isBiometricEnabled() {
        return prefs.getBoolean(KEY_BIOMETRIC_ENABLED, false);
    }

    public boolean isLockRequired() {
        if (!isPinEnabled() && !isBiometricEnabled()) return false;
        return !sessionUnlocked;
    }

    public void markUnlocked() {
        sessionUnlocked = true;
    }

    public void lockNow() {
        sessionUnlocked = false;
    }

    public void setPin(@NonNull String pin) {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        String saltB64 = Base64.encodeToString(salt, Base64.NO_WRAP);
        String hashB64 = hashPin(pin, salt);
        prefs.edit()
                .putString(KEY_PIN_SALT, saltB64)
                .putString(KEY_PIN_HASH, hashB64)
                .putInt(KEY_PIN_LENGTH, pin.length())
                .apply();
        sessionUnlocked = true;
    }

    public int getPinLength() {
        return prefs.getInt(KEY_PIN_LENGTH, 4);
    }

    public boolean verifyPin(@NonNull String candidatePin) {
        String saltB64 = prefs.getString(KEY_PIN_SALT, "");
        String expectedHash = prefs.getString(KEY_PIN_HASH, "");
        if (TextUtils.isEmpty(saltB64) || TextUtils.isEmpty(expectedHash)) return false;

        byte[] salt = Base64.decode(saltB64, Base64.NO_WRAP);
        String actualHash = hashPin(candidatePin, salt);
        boolean matches = MessageDigest.isEqual(actualHash.getBytes(), expectedHash.getBytes());
        if (matches) {
            markUnlocked();
        }
        return matches;
    }

    public void clearPin() {
        prefs.edit()
                .remove(KEY_PIN_HASH)
                .remove(KEY_PIN_SALT)
                .remove(KEY_PIN_LENGTH)
                .putBoolean(KEY_BIOMETRIC_ENABLED, false)
                .apply();
        sessionUnlocked = false;
    }

    public void setBiometricEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_BIOMETRIC_ENABLED, enabled).apply();
    }

    public boolean isHideNotificationPreview() {
        return prefs.getBoolean(KEY_HIDE_NOTIF_PREVIEW, true);
    }

    public void setHideNotificationPreview(boolean hide) {
        prefs.edit().putBoolean(KEY_HIDE_NOTIF_PREVIEW, hide).apply();
    }

    @NonNull
    public String getChatThemeMode() {
        return prefs.getString(KEY_THEME_MODE, "system");
    }

    public void setChatThemeMode(@NonNull String mode) {
        prefs.edit().putString(KEY_THEME_MODE, mode).apply();
    }

    @NonNull
    public String getAutoDeleteMode() {
        return prefs.getString(KEY_AUTO_DELETE_MODE, AUTO_DELETE_OFF);
    }

    public void setAutoDeleteMode(@NonNull String mode) {
        prefs.edit().putString(KEY_AUTO_DELETE_MODE, mode).apply();
    }

    @NonNull
    public String getAutoDeleteLabel() {
        String mode = getAutoDeleteMode();
        if (AUTO_DELETE_AFTER_SEEN.equals(mode)) return "After Seen";
        if (AUTO_DELETE_24_HOURS.equals(mode)) return "After 24 Hours";
        return "Off";
    }

    @NonNull
    public String getCachedUsername(@NonNull String userId) {
        return prefs.getString("cached_username_" + userId, "");
    }

    public void setCachedUsername(@NonNull String userId, @NonNull String username) {
        prefs.edit().putString("cached_username_" + userId, username).apply();
    }

    public void clearAllOnLogout() {
        sessionUnlocked = false;
        prefs.edit().clear().apply();
    }

    private String hashPin(@NonNull String pin, @NonNull byte[] salt) {
        try {
            PBEKeySpec spec = new PBEKeySpec(pin.toCharArray(), salt, 12000, 256);
            SecretKeyFactory factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            byte[] encoded = factory.generateSecret(spec).getEncoded();
            return Base64.encodeToString(encoded, Base64.NO_WRAP);
        } catch (Exception e) {
            try {
                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                digest.update(salt);
                byte[] hashed = digest.digest(pin.getBytes());
                return Base64.encodeToString(hashed, Base64.NO_WRAP);
            } catch (Exception ex) {
                return "";
            }
        }
    }
}
