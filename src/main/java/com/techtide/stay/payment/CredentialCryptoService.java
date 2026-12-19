package com.techtide.stay.payment;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** AES-256-GCM encryption for per-hotel payment secrets. Stored format: base64(12-byte IV || ciphertext+tag). */
@Service
public class CredentialCryptoService {
    private static final int IV_BYTES = 12;
    private final SecretKey key;
    private final SecureRandom random = new SecureRandom();

    /** @param masterKeyBase64 base64 of exactly 32 random bytes ({@code openssl rand -base64 32}) */
    public CredentialCryptoService(@Value("${app.encryption-master-key}") String masterKeyBase64) {
        byte[] raw = Base64.getDecoder().decode(masterKeyBase64);
        if (raw.length != 32) {
            throw new IllegalStateException("ENCRYPTION_MASTER_KEY must be base64 of exactly 32 bytes");
        }
        this.key = new SecretKeySpec(raw, "AES");
    }

    /**
     * Encrypts a secret with a fresh random IV.
     *
     * @param plaintext the raw secret
     * @return text safe to store in the database
     */
    public String encrypt(String plaintext) {
        try {
            byte[] iv = new byte[IV_BYTES];
            random.nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, iv));
            byte[] ct = c.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(ByteBuffer.allocate(iv.length + ct.length).put(iv).put(ct).array());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Encryption failed", e);
        }
    }

    /**
     * Decrypts and authenticates a stored secret.
     *
     * @param stored value previously returned by {@link #encrypt(String)}
     * @return the raw secret
     */
    public String decrypt(String stored) {
        try {
            byte[] all = Base64.getDecoder().decode(stored);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, all, 0, IV_BYTES));
            return new String(c.doFinal(all, IV_BYTES, all.length - IV_BYTES), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Decryption failed: wrong master key or corrupted value", e);
        }
    }
}
