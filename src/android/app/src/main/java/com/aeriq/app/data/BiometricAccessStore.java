package com.aeriq.app.data;
/*
 * Fichero: BiometricAccessStore.java
 * Autor: Codigo Norte
 * Descripción: Acceso con huella: guarda en el almacén de claves la credencial que desbloquea la sesión.
 * Fecha: 2026-09-25
 * Copyright (c) 2026 Codigo Norte
 */
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.MessageDigest;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import org.json.JSONObject;

public final class BiometricAccessStore {
    private static final String KEY_PREFIX = "aeriq_biometric_user_";
    private static final String RECORD_PREFIX = "biometric_access_user_";
    private static final String STORE_NAME = "aeriq_biometric_access";
    private static final String LAST_USER = "biometric_last_user";
    private static final String EMAIL_PREFIX = "biometric_email_user_";
    private static final String PROOF_PREFIX = "AERIQ_BIOMETRIC_ACCESS_V2:";
    private final SharedPreferences prefs;
    public static final class Credential {
        public final String email;
        public final String token;
        // ----------------------------------------------------------------
        //
        // + email: Text, token: Text
        //     -->
        //         Credential() -->
        //
        // ----------------------------------------------------------------
        Credential(String email, String token) { this.email = email; this.token = token; }
    }

    // ----------------------------------------------------------------
    //
    // # effects: lee o escribe las preferencias guardadas
    // + context: Contexto
    //     -->
    //         BiometricAccessStore() -->
    //
    // ----------------------------------------------------------------
    public BiometricAccessStore(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(STORE_NAME, Context.MODE_PRIVATE);
        // Erase legacy password records; never silently reuse the former credential.
        for (String key : prefs.getAll().keySet()) if (key.startsWith(RECORD_PREFIX)) {
            try { long id = Long.parseLong(key.substring(RECORD_PREFIX.length())); if (prefs.getInt("version_" + id, 0) != 2) disable(id); }
            catch (NumberFormatException ignored) { prefs.edit().remove(key).apply(); }
        }
    }

    // ----------------------------------------------------------------
    //
    // - user_id: N
    //     -->
    //         alias() --x
    //     <--
    // Text
    //
    // ----------------------------------------------------------------
    private static String alias(long userId) { return KEY_PREFIX + userId; }
    // ----------------------------------------------------------------
    //
    // - user_id: N
    //     -->
    //         recordKey() --x
    //     <--
    // Text
    //
    // ----------------------------------------------------------------
    private static String recordKey(long userId) { return RECORD_PREFIX + userId; }

    // ----------------------------------------------------------------
    //
    // + user_id: N
    //     -->
    //         hasEnrollment() <--
    //     <--
    // B
    //
    // ----------------------------------------------------------------
    public synchronized boolean hasEnrollment(long userId) {
        return userId > 0 && prefs.getInt("version_" + userId, 0) == 2 && prefs.contains(recordKey(userId));
    }

    // ----------------------------------------------------------------
    //
    // +
    //         enrolledUserId() <--
    //     <--
    // N
    //
    // ----------------------------------------------------------------
    public synchronized long enrolledUserId() {
        long last = prefs.getLong(LAST_USER, 0L);
        if (hasEnrollment(last)) return last;
        for (String key : prefs.getAll().keySet()) {
            if (!key.startsWith(RECORD_PREFIX)) continue;
            try {
                long id = Long.parseLong(key.substring(RECORD_PREFIX.length()));
                if (hasEnrollment(id)) return id;
            } catch (NumberFormatException ignored) { }
        }
        return 0L;
    }

    // ----------------------------------------------------------------
    //
    // +
    //         enrolledEmail() <--
    //     <--
    // Text
    //
    // ----------------------------------------------------------------
    public synchronized String enrolledEmail() {
        long userId = enrolledUserId();
        return userId > 0 ? prefs.getString(EMAIL_PREFIX + userId, "") : "";
    }

    // ----------------------------------------------------------------
    //
    // # effects: lee o escribe las preferencias guardadas
    // + user_id: N
    //     -->
    //         beginEnrollment() -->
    //     <--
    // Cipher | Exception
    //
    // ----------------------------------------------------------------
    public synchronized Cipher beginEnrollment(long userId) throws Exception {
        requireUser(userId);
        deleteKey(userId);
        prefs.edit().remove(recordKey(userId)).apply();

        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        KeyGenParameterSpec.Builder spec = new KeyGenParameterSpec.Builder(alias(userId),
            KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            spec.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG);
        } else {
            spec.setUserAuthenticationValidityDurationSeconds(-1);
        }
        generator.init(spec.build());
        generator.generateKey();

        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, getKey(userId));
        return cipher;
    }

    // ----------------------------------------------------------------
    //
    // # effects: lee o escribe las preferencias guardadas
    // + user_id: N, authorized_cipher: Cipher, email: Text, token: Text
    //     -->
    //         finishEnrollment() -->
    //     <--
    // 0 | Exception | IllegalArgumentException | IllegalStateException
    //
    // ----------------------------------------------------------------
    public synchronized void finishEnrollment(long userId, Cipher authorizedCipher, String email, String token) throws Exception {
        requireUser(userId);
        if (authorizedCipher == null || authorizedCipher.getIV() == null || email == null || email.trim().isEmpty()
            || token == null || token.isEmpty()) {
            throw new IllegalArgumentException("Falta la operación biométrica autorizada");
        }
        JSONObject payload = new JSONObject();
        payload.put("proof", PROOF_PREFIX + userId);
        payload.put("email", email.trim());
        payload.put("token", token);
        byte[] ciphertext = authorizedCipher.doFinal(payload.toString().getBytes(StandardCharsets.UTF_8));
        String value = encode(authorizedCipher.getIV()) + ":" + encode(ciphertext);
        if (!prefs.edit().putString(recordKey(userId), value).putLong(LAST_USER, userId)
            .putString(EMAIL_PREFIX + userId, email.trim()).putInt("version_" + userId, 2).putString("hash_" + userId, hash(token)).commit()) {
            throw new IllegalStateException("No se pudo guardar el acceso biométrico");
        }
    }

    // ----------------------------------------------------------------
    //
    // + user_id: N
    //     -->
    //         beginUnlock() <--
    //     <--
    // Cipher | Exception | IllegalStateException | IllegalStateException
    //
    // ----------------------------------------------------------------
    public synchronized Cipher beginUnlock(long userId) throws Exception {
        requireUser(userId);
        String value = prefs.getString(recordKey(userId), null);
        if (value == null) throw new IllegalStateException("No hay acceso biométrico activado para esta cuenta");
        String[] parts = value.split(":", 2);
        if (parts.length != 2) throw new IllegalStateException("El registro biométrico no es válido");

        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, getKey(userId), new GCMParameterSpec(128, decode(parts[0])));
        return cipher;
    }

    // ----------------------------------------------------------------
    //
    // + user_id: N, authorized_cipher: Cipher
    //     -->
    //         finishUnlock() -->
    //     <--
    // Credential | Exception
    //
    // ----------------------------------------------------------------
    public synchronized Credential finishUnlock(long userId, Cipher authorizedCipher) throws Exception {
        requireUser(userId);
        String value = prefs.getString(recordKey(userId), null);
        if (value == null) return null;
        String[] parts = value.split(":", 2);
        if (parts.length != 2 || authorizedCipher == null) return null;
        JSONObject payload = new JSONObject(new String(authorizedCipher.doFinal(decode(parts[1])), StandardCharsets.UTF_8));
        byte[] expected = proof(userId);
        byte[] actual = payload.optString("proof").getBytes(StandardCharsets.UTF_8);
        if (!MessageDigest.isEqual(expected, actual)) return null;
        String email = payload.optString("email");
        String token = payload.optString("token");
        return email.isEmpty() || token.isEmpty() ? null : new Credential(email, token);
    }

    // ----------------------------------------------------------------
    //
    // # effects: lee o escribe las preferencias guardadas
    // + user_id: N
    //     -->
    //         disable() -->
    //
    // ----------------------------------------------------------------
    public synchronized void disable(long userId) {
        if (userId <= 0) return;
        SharedPreferences.Editor editor = prefs.edit().remove(recordKey(userId)).remove(EMAIL_PREFIX + userId);
        if (prefs.getLong(LAST_USER, 0L) == userId) editor.remove(LAST_USER);
        editor.apply();
        deleteKey(userId);
    }

    // ----------------------------------------------------------------
    //
    // # effects: lee o escribe las preferencias guardadas
    // + user_id: N, token: Text
    //     -->
    //         rememberRevocation() -->
    //     <--
    // 0 | IllegalStateException
    //
    // ----------------------------------------------------------------
    public synchronized void rememberRevocation(long userId, String token) {
        try { prefs.edit().putString("hash_" + userId, hash(token)).commit(); }
        catch (Exception e) { throw new IllegalStateException("No se pudo preparar la revocación", e); }
    }
    // ----------------------------------------------------------------
    //
    // + user_id: N
    //     -->
    //         pendingRevocation() <--
    //     <--
    // Text
    //
    // ----------------------------------------------------------------
    public synchronized String pendingRevocation(long userId) { return prefs.getString("hash_" + userId, ""); }
    // ----------------------------------------------------------------
    //
    // # effects: lee o escribe las preferencias guardadas
    // + user_id: N
    //     -->
    //         revoked() -->
    //
    // ----------------------------------------------------------------
    public synchronized void revoked(long userId) { prefs.edit().remove("hash_" + userId).apply(); }
    // ----------------------------------------------------------------
    //
    // + token: Text
    //     -->
    //         hash() --x
    //     <--
    // Text | Exception
    //
    // ----------------------------------------------------------------
    public static String hash(String token) throws Exception {
        byte[] bytes = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
        StringBuilder out = new StringBuilder(); for (byte b : bytes) out.append(String.format(java.util.Locale.ROOT, "%02x", b & 255));
        return out.toString();
    }

    // ----------------------------------------------------------------
    //
    // # effects: lee o escribe las preferencias guardadas
    // - user_id: N
    //     -->
    //         getKey() -->
    //     <--
    // SecretKey | Exception | IllegalStateException
    //
    // ----------------------------------------------------------------
    private SecretKey getKey(long userId) throws Exception {
        KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
        keyStore.load(null);
        if (!keyStore.containsAlias(alias(userId))) {
            throw new IllegalStateException("La clave biométrica de esta cuenta ya no está disponible");
        }
        return (SecretKey) keyStore.getKey(alias(userId), null);
    }

    // ----------------------------------------------------------------
    //
    // # effects: lee o escribe las preferencias guardadas
    // - user_id: N
    //     -->
    //         deleteKey() -->
    //
    // ----------------------------------------------------------------
    private void deleteKey(long userId) {
        try {
            KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
            keyStore.load(null);
            if (keyStore.containsAlias(alias(userId))) keyStore.deleteEntry(alias(userId));
        } catch (Exception ignored) {
            // The preference record is also removed, so a stale key cannot unlock an account.
        }
    }

    // ----------------------------------------------------------------
    //
    // - user_id: N
    //     -->
    //         proof() --x
    //     <--
    // [ N ]
    //
    // ----------------------------------------------------------------
    private static byte[] proof(long userId) {
        return (PROOF_PREFIX + userId).getBytes(StandardCharsets.UTF_8);
    }

    // ----------------------------------------------------------------
    //
    // - value: [ N ]
    //     -->
    //         encode() --x
    //     <--
    // Text
    //
    // ----------------------------------------------------------------
    private static String encode(byte[] value) { return Base64.encodeToString(value, Base64.NO_WRAP); }
    // ----------------------------------------------------------------
    //
    // - value: Text
    //     -->
    //         decode() --x
    //     <--
    // [ N ]
    //
    // ----------------------------------------------------------------
    private static byte[] decode(String value) { return Base64.decode(value, Base64.NO_WRAP); }

    // ----------------------------------------------------------------
    //
    // - user_id: N
    //     -->
    //         requireUser() --x
    //     <--
    // 0 | IllegalArgumentException
    //
    // ----------------------------------------------------------------
    private static void requireUser(long userId) {
        if (userId <= 0) throw new IllegalArgumentException("La cuenta no tiene un ID válido");
    }
}
