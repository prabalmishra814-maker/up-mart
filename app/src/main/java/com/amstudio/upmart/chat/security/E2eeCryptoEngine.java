package com.amstudio.upmart.chat.security;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import okio.ByteString;

/**
 * Genuine End-to-End Encryption engine using:
 *   - Ephemeral ECDH (secp256r1 / P-256)
 *   - RFC 5869 HKDF-SHA256
 *   - AES-256-GCM authenticated encryption with conversation & sender AAD binding
 */
public final class E2eeCryptoEngine {

    private static final String EC_CURVE = "secp256r1";
    private static final String AES_GCM = "AES/GCM/NoPadding";
    private static final int GCM_IV_LEN = 12;
    private static final int GCM_TAG_BITS = 128;
    private static final int AES_KEY_LEN = 32;
    private static final byte[] HKDF_INFO = "upmart-hidden-chat-e2ee-v1".getBytes(StandardCharsets.UTF_8);
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private E2eeCryptoEngine() {}

    public static final class EncryptedPayload {
        public final byte[] ciphertextBytes;
        public final String ciphertextB64;
        public final String ivB64;
        public final String ephemeralPubB64;
        public final String wrappedKeyRecipient;
        public final String wrappedKeySender;

        EncryptedPayload(byte[] ciphertextBytes,
                         String ciphertextB64,
                         String ivB64,
                         String ephemeralPubB64,
                         String wrappedKeyRecipient,
                         String wrappedKeySender) {
            this.ciphertextBytes = ciphertextBytes;
            this.ciphertextB64 = ciphertextB64;
            this.ivB64 = ivB64;
            this.ephemeralPubB64 = ephemeralPubB64;
            this.wrappedKeyRecipient = wrappedKeyRecipient;
            this.wrappedKeySender = wrappedKeySender;
        }
    }

    public static KeyPair generateEcKeyPair() throws Exception {
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("EC");
        kpg.initialize(new ECGenParameterSpec(EC_CURVE), SECURE_RANDOM);
        return kpg.generateKeyPair();
    }

    public static String encodePublicKey(@NonNull PublicKey publicKey) {
        return toB64(publicKey.getEncoded());
    }

    public static PublicKey decodePublicKey(@NonNull String base64) throws Exception {
        byte[] bytes = fromB64(base64);
        KeyFactory kf = KeyFactory.getInstance("EC");
        return kf.generatePublic(new X509EncodedKeySpec(bytes));
    }

    public static PrivateKey decodePrivateKey(@NonNull byte[] pkcs8Bytes) throws Exception {
        KeyFactory kf = KeyFactory.getInstance("EC");
        return kf.generatePrivate(new PKCS8EncodedKeySpec(pkcs8Bytes));
    }

    public static EncryptedPayload encryptBytes(@NonNull byte[] plaintext,
                                                boolean includeCiphertextB64,
                                                @NonNull String conversationId,
                                                @NonNull String senderId,
                                                @NonNull String recipientId,
                                                @NonNull PublicKey recipientPub,
                                                @Nullable PublicKey senderPub) throws Exception {
        byte[] msgKey = new byte[AES_KEY_LEN];
        byte[] msgIv = new byte[GCM_IV_LEN];
        SECURE_RANDOM.nextBytes(msgKey);
        SECURE_RANDOM.nextBytes(msgIv);

        KeyPair ephPair = generateEcKeyPair();
        byte[] ephPubBytes = ephPair.getPublic().getEncoded();

        try {
            byte[] contentAad = (conversationId + ":" + senderId).getBytes(StandardCharsets.UTF_8);
            Cipher cipher = Cipher.getInstance(AES_GCM);
            SecretKey aesKey = new SecretKeySpec(msgKey, "AES");
            cipher.init(Cipher.ENCRYPT_MODE, aesKey, new GCMParameterSpec(GCM_TAG_BITS, msgIv));
            cipher.updateAAD(contentAad);
            byte[] ciphertext = cipher.doFinal(plaintext);

            String wrappedRecipient = wrapKeyForTarget(
                    ephPair.getPrivate(), ephPubBytes, recipientPub, msgKey,
                    conversationId + ":" + senderId + ":" + recipientId
            );
            String wrappedSender = senderPub != null
                    ? wrapKeyForTarget(
                    ephPair.getPrivate(), ephPubBytes, senderPub, msgKey,
                    conversationId + ":" + senderId + ":" + senderId)
                    : "";

            return new EncryptedPayload(
                    ciphertext,
                    includeCiphertextB64 ? toB64(ciphertext) : "",
                    toB64(msgIv),
                    toB64(ephPubBytes),
                    wrappedRecipient,
                    wrappedSender
            );
        } finally {
            Arrays.fill(msgKey, (byte) 0);
        }
    }

    public static String encryptText(@NonNull String plaintext,
                                     @NonNull String conversationId,
                                     @NonNull String senderId,
                                     @NonNull String recipientId,
                                     @NonNull PublicKey recipientPub,
                                     @Nullable PublicKey senderPub,
                                     @NonNull EncryptedPayload[] outEnvelope) throws Exception {
        byte[] raw = plaintext.getBytes(StandardCharsets.UTF_8);
        try {
            EncryptedPayload payload = encryptBytes(
                    raw, true, conversationId, senderId, recipientId, recipientPub, senderPub
            );
            outEnvelope[0] = payload;
            return payload.ciphertextB64;
        } finally {
            Arrays.fill(raw, (byte) 0);
        }
    }

    public static byte[] decryptBytes(@NonNull byte[] ciphertext,
                                      @NonNull String ivB64,
                                      @NonNull String ephemeralPubB64,
                                      @NonNull String wrappedKeyB64,
                                      @NonNull String conversationId,
                                      @NonNull String senderId,
                                      @NonNull String targetUserId,
                                      @NonNull PrivateKey myPrivateKey) throws Exception {
        byte[] ephPubBytes = fromB64(ephemeralPubB64);
        PublicKey ephPub = KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(ephPubBytes));

        byte[] wrapKey = deriveWrapKey(myPrivateKey, ephPub, ephPubBytes);
        byte[] msgKey = null;
        try {
            byte[] packedWrap = fromB64(wrappedKeyB64);
            if (packedWrap.length <= GCM_IV_LEN) {
                throw new IllegalArgumentException("Invalid wrapped key payload");
            }
            byte[] wrapIv = Arrays.copyOfRange(packedWrap, 0, GCM_IV_LEN);
            byte[] wrappedCipher = Arrays.copyOfRange(packedWrap, GCM_IV_LEN, packedWrap.length);

            Cipher unwrapCipher = Cipher.getInstance(AES_GCM);
            unwrapCipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(wrapKey, "AES"), new GCMParameterSpec(GCM_TAG_BITS, wrapIv));
            unwrapCipher.updateAAD((conversationId + ":" + senderId + ":" + targetUserId).getBytes(StandardCharsets.UTF_8));
            msgKey = unwrapCipher.doFinal(wrappedCipher);

            byte[] msgIv = fromB64(ivB64);
            Cipher msgCipher = Cipher.getInstance(AES_GCM);
            msgCipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(msgKey, "AES"), new GCMParameterSpec(GCM_TAG_BITS, msgIv));
            msgCipher.updateAAD((conversationId + ":" + senderId).getBytes(StandardCharsets.UTF_8));
            return msgCipher.doFinal(ciphertext);
        } finally {
            Arrays.fill(wrapKey, (byte) 0);
            if (msgKey != null) Arrays.fill(msgKey, (byte) 0);
        }
    }

    public static String decryptText(@NonNull String ciphertextB64,
                                     @NonNull String ivB64,
                                     @NonNull String ephemeralPubB64,
                                     @NonNull String wrappedKeyB64,
                                     @NonNull String conversationId,
                                     @NonNull String senderId,
                                     @NonNull String targetUserId,
                                     @NonNull PrivateKey myPrivateKey) throws Exception {
        byte[] cipherBytes = fromB64(ciphertextB64);
        byte[] plainBytes = decryptBytes(
                cipherBytes, ivB64, ephemeralPubB64, wrappedKeyB64,
                conversationId, senderId, targetUserId, myPrivateKey
        );
        try {
            return new String(plainBytes, StandardCharsets.UTF_8);
        } finally {
            Arrays.fill(plainBytes, (byte) 0);
        }
    }

    private static String wrapKeyForTarget(@NonNull PrivateKey ephPriv,
                                           @NonNull byte[] ephPubBytes,
                                           @NonNull PublicKey targetPub,
                                           @NonNull byte[] msgKey,
                                           @NonNull String aad) throws Exception {
        byte[] wrapKey = deriveWrapKey(ephPriv, targetPub, ephPubBytes);
        byte[] wrapIv = new byte[GCM_IV_LEN];
        SECURE_RANDOM.nextBytes(wrapIv);
        try {
            Cipher cipher = Cipher.getInstance(AES_GCM);
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(wrapKey, "AES"), new GCMParameterSpec(GCM_TAG_BITS, wrapIv));
            cipher.updateAAD(aad.getBytes(StandardCharsets.UTF_8));
            byte[] wrapped = cipher.doFinal(msgKey);
            byte[] packed = new byte[GCM_IV_LEN + wrapped.length];
            System.arraycopy(wrapIv, 0, packed, 0, GCM_IV_LEN);
            System.arraycopy(wrapped, 0, packed, GCM_IV_LEN, wrapped.length);
            return toB64(packed);
        } finally {
            Arrays.fill(wrapKey, (byte) 0);
        }
    }

    private static String toB64(@NonNull byte[] bytes) {
        return ByteString.of(bytes).base64();
    }

    private static byte[] fromB64(@NonNull String b64) {
        ByteString decoded = ByteString.decodeBase64(b64.trim());
        if (decoded == null) {
            throw new IllegalArgumentException("Invalid base64 payload");
        }
        return decoded.toByteArray();
    }

    private static byte[] deriveWrapKey(@NonNull PrivateKey privKey,
                                        @NonNull PublicKey pubKey,
                                        @NonNull byte[] salt) throws Exception {
        KeyAgreement ka = KeyAgreement.getInstance("ECDH");
        ka.init(privKey);
        ka.doPhase(pubKey, true);
        byte[] sharedSecret = ka.generateSecret();
        try {
            return hkdfSha256(sharedSecret, salt, HKDF_INFO, AES_KEY_LEN);
        } finally {
            Arrays.fill(sharedSecret, (byte) 0);
        }
    }

    private static byte[] hkdfSha256(@NonNull byte[] ikm,
                                     @NonNull byte[] salt,
                                     @NonNull byte[] info,
                                     int length) throws Exception {
        Mac hmac = Mac.getInstance("HmacSHA256");
        hmac.init(new SecretKeySpec(salt.length > 0 ? salt : new byte[32], "HmacSHA256"));
        byte[] prk = hmac.doFinal(ikm);

        byte[] okm = new byte[length];
        byte[] t = new byte[0];
        int offset = 0;
        byte counter = 1;
        while (offset < length) {
            hmac.init(new SecretKeySpec(prk, "HmacSHA256"));
            hmac.update(t);
            hmac.update(info);
            hmac.update(counter);
            t = hmac.doFinal();
            int copyLen = Math.min(t.length, length - offset);
            System.arraycopy(t, 0, okm, offset, copyLen);
            offset += copyLen;
            counter++;
        }
        Arrays.fill(prk, (byte) 0);
        Arrays.fill(t, (byte) 0);
        return okm;
    }
}
