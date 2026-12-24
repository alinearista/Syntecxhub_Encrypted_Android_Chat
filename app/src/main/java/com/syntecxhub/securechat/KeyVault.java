package com.syntecxhub.securechat;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import java.security.KeyStore;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Opt-in local key wrapping. A key is never written to preferences in plaintext. */
final class KeyVault {
    private static final String ALIAS = "cipherroom-wrap-v1";
    private final SharedPreferences prefs;
    KeyVault(Context context) { prefs = context.getSharedPreferences("wrapped_keys", Context.MODE_PRIVATE); }

    private SecretKey wrappingKey(boolean create) throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (store.containsAlias(ALIAS)) return (SecretKey) store.getKey(ALIAS, null);
        if (!create) throw new IllegalStateException("Device key not found.");
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return generator.generateKey();
    }

    void save(String room, byte[] key) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, wrappingKey(true));
        cipher.updateAAD(room.getBytes(StandardCharsets.UTF_8));
        String stored = Base64.getEncoder().encodeToString(cipher.getIV()) + ":" +
                Base64.getEncoder().encodeToString(cipher.doFinal(key));
        if (!prefs.edit().putString(room, stored).commit()) throw new IllegalStateException("Key not saved.");
    }

    byte[] load(String room) throws Exception {
        String stored = prefs.getString(room, null);
        if (stored == null) throw new IllegalStateException("No remembered key for this room.");
        String[] parts = stored.split(":", -1);
        if (parts.length != 2) throw new IllegalStateException("Invalid saved key.");
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, wrappingKey(false),
                new GCMParameterSpec(128, Base64.getDecoder().decode(parts[0])));
        cipher.updateAAD(room.getBytes(StandardCharsets.UTF_8));
        byte[] key = cipher.doFinal(Base64.getDecoder().decode(parts[1]));
        if (key.length != 32) throw new IllegalStateException("Invalid saved key.");
        return key;
    }

    void forget(String room) { prefs.edit().remove(room).apply(); }
}
