package com.techtide.stay.common;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Small helpers for random tokens, hashing and HMACs. */
public final class Tokens {
    private static final SecureRandom RANDOM = new SecureRandom();

    /** Utility class, not instantiable. */
    private Tokens() {}

    /**
     * @param prefix text placed before the random part, e.g. {@code pk_live_}
     * @return the prefix followed by 192 bits of URL-safe randomness
     */
    public static String random(String prefix) {
        byte[] b = new byte[24];
        RANDOM.nextBytes(b);
        return prefix + Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    /**
     * @param value text to hash
     * @return lowercase hex SHA-256 of the value
     */
    public static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * @param algorithm JCA name, e.g. {@code HmacSHA256}
     * @param secret    signing secret
     * @param data      exact bytes that were signed
     * @return lowercase hex HMAC of the data
     */
    public static String hmacHex(String algorithm, String secret, byte[] data) {
        try {
            Mac mac = Mac.getInstance(algorithm);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), algorithm));
            return HexFormat.of().formatHex(mac.doFinal(data));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Compares two strings in constant time, to avoid leaking secrets through timing.
     *
     * @param a first value, may be null
     * @param b second value, may be null
     * @return true only if both are non-null and equal
     */
    public static boolean safeEquals(String a, String b) {
        return a != null && b != null
                && MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }
}
