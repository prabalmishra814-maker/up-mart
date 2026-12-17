package com.amstudio.upmart.chat.security;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.text.TextUtils;
import android.util.Base64;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.security.KeyPair;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Manages the user's on-device ECDH P-256 identity keypair.
 * Private keys are encrypted at rest with an AndroidKeyStore AES-256-GCM master key
 * and never leave the device.
 */
public class HiddenChatE2EEKeyManager {

    private static final String PREF_NAME = "UPmartHiddenChatE2EEKeys";
    private static final String KEYSTORE_PROVIDER = "AndroidKeyStore";
    private static final String KEYSTORE_ALIAS_PREFIX = "upmart_hc_e2ee_wrap_";
    private static final String AES_GCM = "AES/GCM/NoPadding";
    private static final int GCM_TAG_BITS = 128;

    private final SharedPreferences prefs;

    public HiddenChatE2EEKeyManager(@NonNull Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    @NonNull
    public synchronized String getOrCreatePublicKeyBase64(@NonNull String userId) throws Exception {
        String existingPub = prefs.getString(pubPrefKey(userId), "");
        if (!TextUtils.isEmpty(existingPub) && tryDecodePrivateKey(userId) != null) {
            return existingPub;
        }
        return generateAndStoreKeyPair(userId);
    }

    @Nullable
    public synchronized PublicKey getMyPublicKey(@NonNull String userId) {
        try {
            String b64 = getOrCreatePublicKeyBase64(userId);
            return E2eeCryptoEngine.decodePublicKey(b64);
        } catch (Exception e) {
            return null;
        }
    }

    @Nullable
    public synchronized PrivateKey getMyPrivateKey(@NonNull String userId) {
        try {
            PrivateKey existing = tryDecodePrivateKey(userId);
            if (existing != null) {
                return existing;
            }
            generateAndStoreKeyPair(userId);
            return tryDecodePrivateKey(userId);
        } catch (Exception e) {
            return null;
        }
    }

    @Nullable
    private PrivateKey tryDecodePrivateKey(@NonNull String userId) {
        try {
            String wrappedB64 = prefs.getString(privPrefKey(userId), "");
            String ivB64 = prefs.getString(privIvPrefKey(userId), "");
            if (TextUtils.isEmpty(wrappedB64) || TextUtils.isEmpty(ivB64)) {
                return null;
            }
            SecretKey wrapKey = getOrCreateKeyStoreKey(userId);
            Cipher cipher = Cipher.getInstance(AES_GCM);
            byte[] iv = Base64.decode(ivB64, Base64.NO_WRAP);
            byte[] wrapped = Base64.decode(wrappedB64, Base64.NO_WRAP);
            cipher.init(Cipher.DECRYPT_MODE, wrapKey, new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] pkcs8 = cipher.doFinal(wrapped);
            try {
                return E2eeCryptoEngine.decodePrivateKey(pkcs8);
            } finally {
                Arrays.fill(pkcs8, (byte) 0);
            }
        } catch (Exception e) {
            return null;
        }
    }

    public synchronized void clearAllOnLogout() {
        try {
            KeyStore ks = KeyStore.getInstance(KEYSTORE_PROVIDER);
            ks.load(null);
            for (String key : prefs.getAll().keySet()) {
                if (key.startsWith("pub_")) {
                    String uid = key.substring(4);
                    String alias = aliasForUser(uid);
                    if (ks.containsAlias(alias)) {
                        ks.deleteEntry(alias);
                    }
                }
            }
        } catch (Exception ignored) {
        }
        prefs.edit().clear().apply();
    }

    private String generateAndStoreKeyPair(@NonNull String userId) throws Exception {
        KeyPair pair = E2eeCryptoEngine.generateEcKeyPair();
        String pubB64 = E2eeCryptoEngine.encodePublicKey(pair.getPublic());
        byte[] privBytes = pair.getPrivate().getEncoded();

        try {
            SecretKey wrapKey = getOrCreateKeyStoreKey(userId);
            Cipher cipher = Cipher.getInstance(AES_GCM);
            cipher.init(Cipher.ENCRYPT_MODE, wrapKey);
            byte[] iv = cipher.getIV();
            byte[] wrapped = cipher.doFinal(privBytes);

            prefs.edit()
                    .putString(pubPrefKey(userId), pubB64)
                    .putString(privPrefKey(userId), Base64.encodeToString(wrapped, Base64.NO_WRAP))
                    .putString(privIvPrefKey(userId), Base64.encodeToString(iv, Base64.NO_WRAP))
                    .apply();
            return pubB64;
        } finally {
            Arrays.fill(privBytes, (byte) 0);
        }
    }

    private SecretKey getOrCreateKeyStoreKey(@NonNull String userId) throws Exception {
        KeyStore ks = KeyStore.getInstance(KEYSTORE_PROVIDER);
        ks.load(null);
        String alias = aliasForUser(userId);
        if (ks.containsAlias(alias)) {
            KeyStore.Entry entry = ks.getEntry(alias, null);
            if (entry instanceof KeyStore.SecretKeyEntry) {
                return ((KeyStore.SecretKeyEntry) entry).getSecretKey();
            }
        }
        KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER);
        KeyGenParameterSpec spec = new KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT
        )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build();
        kg.init(spec);
        return kg.generateKey();
    }

    private static String aliasForUser(@NonNull String userId) {
        return KEYSTORE_ALIAS_PREFIX + userId.replaceAll("[^a-zA-Z0-9_]", "_");
    }

    private static String pubPrefKey(@NonNull String userId) {
        return "pub_" + userId;
    }

    private static String privPrefKey(@NonNull String userId) {
        return "priv_" + userId;
    }

    private static String privIvPrefKey(@NonNull String userId) {
        return "priv_iv_" + userId;
    }
}
