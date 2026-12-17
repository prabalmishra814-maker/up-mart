package com.amstudio.upmart;

import com.amstudio.upmart.chat.models.BlockedUserItem;
import com.amstudio.upmart.chat.models.ChatConversationItem;
import com.amstudio.upmart.chat.models.ChatMessage;
import com.amstudio.upmart.chat.models.ChatMessageRequest;
import com.amstudio.upmart.chat.models.ChatProfile;
import com.amstudio.upmart.chat.security.E2eeCryptoEngine;
import com.amstudio.upmart.chat.utils.HiddenChatTimeUtils;
import java.lang.reflect.Field;
import java.security.KeyPair;
import java.util.Date;
import java.util.regex.Pattern;
import javax.crypto.AEADBadTagException;
import org.junit.Test;

import static org.junit.Assert.*;

public class HiddenChatUnitTest {

    private static final Pattern USERNAME_PATTERN = Pattern.compile("^[a-z0-9_]{3,24}$");

    @Test
    public void chatModelsNeverExposePhoneOrEmailFields() {
        Class<?>[] modelClasses = new Class<?>[]{
                ChatProfile.class,
                ChatConversationItem.class,
                ChatMessage.class,
                ChatMessageRequest.class,
                BlockedUserItem.class
        };
        for (Class<?> cls : modelClasses) {
            for (Field field : cls.getDeclaredFields()) {
                String name = field.getName().toLowerCase();
                assertFalse("Phone field found in " + cls.getSimpleName(), name.contains("phone"));
                assertFalse("Mobile field found in " + cls.getSimpleName(), name.contains("mobile"));
                assertFalse("Number field found in " + cls.getSimpleName(), name.contains("number"));
                assertFalse("Email field found in " + cls.getSimpleName(), name.contains("email"));
            }
        }
    }

    @Test
    public void usernameValidationAcceptsAndRejectsProperly() {
        assertTrue(USERNAME_PATTERN.matcher("prabal_99").matches());
        assertTrue(USERNAME_PATTERN.matcher("abc").matches());
        assertFalse(USERNAME_PATTERN.matcher("ab").matches());
        assertFalse(USERNAME_PATTERN.matcher("+919876543210").matches());
        assertFalse(USERNAME_PATTERN.matcher("user name").matches());
        assertFalse(USERNAME_PATTERN.matcher("user@name").matches());
    }

    @Test
    public void isoTimestampParsingAndLabelsWork() {
        Date parsed = HiddenChatTimeUtils.parseIso("2026-12-16T10:15:30.123456+00:00");
        assertNotNull(parsed);
        assertEquals("After Seen", HiddenChatTimeUtils.formatDisappearingLabel(0));
        assertEquals("1 hour", HiddenChatTimeUtils.formatDisappearingLabel(3600));
        assertEquals("24 hours", HiddenChatTimeUtils.formatDisappearingLabel(86400));
        assertEquals("7 days", HiddenChatTimeUtils.formatDisappearingLabel(604800));
    }

    @Test
    public void e2eeTextAndBinaryRoundTripOnlyDecryptableByParticipants() throws Exception {
        KeyPair userA = E2eeCryptoEngine.generateEcKeyPair();
        KeyPair userB = E2eeCryptoEngine.generateEcKeyPair();
        KeyPair attackerC = E2eeCryptoEngine.generateEcKeyPair();

        String convId = "11111111-2222-3333-4444-555555555555";
        String secretText = "Private message from A to B";

        E2eeCryptoEngine.EncryptedPayload[] out = new E2eeCryptoEngine.EncryptedPayload[1];
        String cipherB64 = E2eeCryptoEngine.encryptText(
                secretText, convId, "userA", "userB", userB.getPublic(), userA.getPublic(), out
        );
        assertNotEquals(secretText, cipherB64);

        // Recipient B decrypts
        String decryptedByB = E2eeCryptoEngine.decryptText(
                cipherB64, out[0].ivB64, out[0].ephemeralPubB64, out[0].wrappedKeyRecipient,
                convId, "userA", "userB", userB.getPrivate()
        );
        assertEquals(secretText, decryptedByB);

        // Sender A can also unwrap sender copy
        String decryptedByA = E2eeCryptoEngine.decryptText(
                cipherB64, out[0].ivB64, out[0].ephemeralPubB64, out[0].wrappedKeySender,
                convId, "userA", "userA", userA.getPrivate()
        );
        assertEquals(secretText, decryptedByA);

        // Attacker C cannot decrypt
        try {
            E2eeCryptoEngine.decryptText(
                    cipherB64, out[0].ivB64, out[0].ephemeralPubB64, out[0].wrappedKeyRecipient,
                    convId, "userA", "userB", attackerC.getPrivate()
            );
            fail("Third party must not be able to decrypt E2EE message");
        } catch (AEADBadTagException expected) {
            // Expected GCM auth failure
        }

        // Cross-conversation replay fails AAD check
        try {
            E2eeCryptoEngine.decryptText(
                    cipherB64, out[0].ivB64, out[0].ephemeralPubB64, out[0].wrappedKeyRecipient,
                    "99999999-2222-3333-4444-555555555555", "userA", "userB", userB.getPrivate()
            );
            fail("Mismatched conversation AAD must fail decryption");
        } catch (AEADBadTagException expected) {
            // Expected GCM auth failure
        }

        // Binary image bytes E2EE round-trip
        byte[] rawImage = new byte[]{1, 2, 3, 4, 5, 42, 99, 120};
        E2eeCryptoEngine.EncryptedPayload imgEnc = E2eeCryptoEngine.encryptBytes(
                rawImage, false, convId, "userA", "userB", userB.getPublic(), userA.getPublic()
        );
        byte[] decryptedImage = E2eeCryptoEngine.decryptBytes(
                imgEnc.ciphertextBytes, imgEnc.ivB64, imgEnc.ephemeralPubB64, imgEnc.wrappedKeyRecipient,
                convId, "userA", "userB", userB.getPrivate()
        );
        assertArrayEquals(rawImage, decryptedImage);
    }

    @Test
    public void zegoUserIdMappingRespects32ByteLimitAndIsDeterministic() {
        String uuid = "123e4567-e89b-12d3-a456-426614174000";
        String mappedUuid = com.amstudio.upmart.chat.api.ZegoChatClient.toZegoUserId(uuid);
        assertEquals("123e4567e89b12d3a456426614174000", mappedUuid);
        assertEquals(32, mappedUuid.length());

        String firebaseUid = "AbCdEf1234567890GhIjKlMnOpQr";
        assertEquals(firebaseUid, com.amstudio.upmart.chat.api.ZegoChatClient.toZegoUserId(firebaseUid));

        String longId = "very_long_custom_identity_string_exceeding_32_bytes_limit";
        String mappedLong = com.amstudio.upmart.chat.api.ZegoChatClient.toZegoUserId(longId);
        assertTrue(mappedLong.length() <= 32);
        assertEquals(mappedLong, com.amstudio.upmart.chat.api.ZegoChatClient.toZegoUserId(longId));
    }
}
