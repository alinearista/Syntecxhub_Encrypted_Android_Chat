package com.syntecxhub.securechat;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/** Versioned message encryption. No Android imports so crypto tests run on a regular JDK. */
public final class Crypto {
    public static final int ITERATIONS = 600_000;
    private static final SecureRandom RANDOM = new SecureRandom();
    private Crypto() {}

    public static String randomRoom() {
        byte[] bytes = new byte[24];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public static byte[] deriveKey(char[] passphrase, String room) throws GeneralSecurityException {
        if (passphrase.length < 12 || !room.matches("[A-Za-z0-9_-]{16,64}"))
            throw new IllegalArgumentException("Use a valid room code and a long shared passphrase.");
        byte[] salt = MessageDigest.getInstance("SHA-256").digest(
            ("cipherroom:v1:room:" + room).getBytes(StandardCharsets.UTF_8));
        PBEKeySpec spec = new PBEKeySpec(passphrase, salt, ITERATIONS, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } finally { spec.clearPassword(); }
    }

    public static final class Box {
        public final String nonce, ciphertext;
        public Box(String nonce, String ciphertext) { this.nonce = nonce; this.ciphertext = ciphertext; }
    }

    private static byte[] aad(String room, String id) {
        return ("cipherroom:v1:" + room + ":" + id).getBytes(StandardCharsets.UTF_8);
    }

    public static Box encrypt(byte[] key, String room, String id, String plaintext)
            throws GeneralSecurityException {
        byte[] nonce = new byte[12];
        RANDOM.nextBytes(nonce);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
        cipher.updateAAD(aad(room, id));
        byte[] bytes = plaintext.getBytes(StandardCharsets.UTF_8);
        try {
            return new Box(Base64.getEncoder().encodeToString(nonce),
                Base64.getEncoder().encodeToString(cipher.doFinal(bytes)));
        } finally { Arrays.fill(bytes, (byte) 0); }
    }

    public static String decrypt(byte[] key, String room, String id, Box box)
            throws GeneralSecurityException {
        byte[] nonce = Base64.getDecoder().decode(box.nonce);
        if (nonce.length != 12) throw new GeneralSecurityException("Invalid nonce length");
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
        cipher.updateAAD(aad(room, id));
        byte[] decoded = cipher.doFinal(Base64.getDecoder().decode(box.ciphertext));
        try { return new String(decoded, StandardCharsets.UTF_8); }
        finally { Arrays.fill(decoded, (byte) 0); }
    }
}
