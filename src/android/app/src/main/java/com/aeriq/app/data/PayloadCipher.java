package com.aeriq.app.data;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Local payload protection; keys stay in Android Keystore and backups are disabled. */
public final class PayloadCipher {
    private static final String ALIAS = "aeriq_local_payload_v2";
    private static SecretKey cached;
    // ----------------------------------------------------------------
    //
    // # effects: lee o escribe las preferencias guardadas
    // -
    //         key() --x
    //     <--
    // SecretKey | Exception
    //
    // ----------------------------------------------------------------
    private static synchronized SecretKey key() throws Exception {
        if (cached != null) return cached;
        KeyStore store = KeyStore.getInstance("AndroidKeyStore"); store.load(null);
        if (!store.containsAlias(ALIAS)) {
            KeyGenerator generator = KeyGenerator.getInstance("AES", "AndroidKeyStore");
            generator.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
            generator.generateKey();
        }
        return cached = (SecretKey) store.getKey(ALIAS, null);
    }
    // ----------------------------------------------------------------
    //
    // + value: Text
    //     -->
    //         seal() --x
    //     <--
    // Text | IllegalStateException
    //
    // ----------------------------------------------------------------
    public static String seal(String value) {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.ENCRYPT_MODE, key());
            return "v2:" + Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP) + ":"
                + Base64.encodeToString(cipher.doFinal(value.getBytes(StandardCharsets.UTF_8)), Base64.NO_WRAP);
        } catch (Exception error) { throw new IllegalStateException("No se pudo proteger el almacenamiento local", error); }
    }
    // ----------------------------------------------------------------
    //
    // + value: Text
    //     -->
    //         open() --x
    //     <--
    // Text | IllegalStateException
    //
    // ----------------------------------------------------------------
    public static String open(String value) {
        if (!value.startsWith("v2:")) return value; // legacy payload, migrated on next write
        try {
            String[] parts = value.split(":", 3);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, Base64.decode(parts[1], Base64.NO_WRAP)));
            return new String(cipher.doFinal(Base64.decode(parts[2], Base64.NO_WRAP)), StandardCharsets.UTF_8);
        } catch (Exception error) { throw new IllegalStateException("No se pudo recuperar el dato local protegido. Se conserva para revisión.", error); }
    }
}
