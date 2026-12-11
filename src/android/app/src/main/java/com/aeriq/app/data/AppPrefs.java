package com.aeriq.app.data;
/*
 * Fichero: AppPrefs.java
 * Autor: Codigo Norte
 * Descripción: Preferencias locales de la app (tutorial visto, compartir con la red, ajustes).
 * Fecha: 2026-09-25
 * Copyright (c) 2026 Codigo Norte
 */
import android.content.Context;
import android.content.SharedPreferences;
import java.util.Locale;

public final class AppPrefs {
    private final SharedPreferences prefs;
    // ----------------------------------------------------------------
    //
    // # effects: lee o escribe las preferencias guardadas
    // + context: Contexto
    //     -->
    //         AppPrefs() -->
    //
    // ----------------------------------------------------------------
    public AppPrefs(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences("aeriq_ajustes", Context.MODE_PRIVATE);
    }

    // ----------------------------------------------------------------
    //
    // + address: Text
    //     -->
    //         alias() <--
    //     <--
    // Text
    //
    // ----------------------------------------------------------------
    public String alias(String address) {
        if (address == null || address.isEmpty()) return null;
        String value = prefs.getString("alias_" + address.toUpperCase(Locale.ROOT), null);
        return value == null || value.trim().isEmpty() ? null : value;
    }

    // ----------------------------------------------------------------
    //
    // # effects: lee o escribe las preferencias guardadas
    // + address: Text, name: Text
    //     -->
    //         setAlias() -->
    //
    // ----------------------------------------------------------------
    public void setAlias(String address, String name) {
        if (address == null || address.isEmpty()) return;
        prefs.edit().putString("alias_" + address.toUpperCase(Locale.ROOT), name == null ? "" : name.trim()).apply();
    }

    // ----------------------------------------------------------------
    //
    // # effects: lee o escribe las preferencias guardadas
    // + user_id: N
    //     -->
    //         consumeLegacyFingerprint() -->
    //     <--
    // B
    //
    // ----------------------------------------------------------------
    public boolean consumeLegacyFingerprint(long userId) {
        if (userId <= 0) return false;
        String key = "huella_usuario_" + userId;
        boolean enabled = prefs.getBoolean(key, false);
        if (prefs.contains(key)) prefs.edit().remove(key).apply();
        return enabled;
    }

    // ----------------------------------------------------------------
    //
    // +
    //         ozoneAlerts() <--
    //     <--
    // B
    //
    // ----------------------------------------------------------------
    public boolean ozoneAlerts() { return prefs.getBoolean("avisos", true); }
    // ----------------------------------------------------------------
    //
    // # effects: lee o escribe las preferencias guardadas
    // + enabled: B
    //     -->
    //         setOzoneAlerts() -->
    //
    // ----------------------------------------------------------------
    public void setOzoneAlerts(boolean enabled) { prefs.edit().putBoolean("avisos", enabled).apply(); }

    /**
     * Tutorial de la primera vez (HU33): true cuando ya se ha terminado o saltado. Vive en los datos de la app,
     * así que solo vuelve a salir si se borran los datos o se reinstala.
     */
    // ----------------------------------------------------------------
    //
    // +
    //         tutorialSeen() <--
    //     <--
    // B
    //
    // ----------------------------------------------------------------
    public boolean tutorialSeen() { return prefs.getBoolean("tour_foco_visto", false); }
    // ----------------------------------------------------------------
    //
    // # effects: lee o escribe las preferencias guardadas
    // +
    //         setTutorialSeen() -->
    //
    // ----------------------------------------------------------------
    public void setTutorialSeen() { prefs.edit().putBoolean("tour_foco_visto", true).apply(); }

    // ----------------------------------------------------------------
    //
    // +
    //         saveRoute() <--
    //     <--
    // B
    //
    // ----------------------------------------------------------------
    public boolean saveRoute() { return prefs.getBoolean("recorrido", true); }
    // ----------------------------------------------------------------
    //
    // # effects: lee o escribe las preferencias guardadas
    // + enabled: B
    //     -->
    //         setSaveRoute() -->
    //
    // ----------------------------------------------------------------
    public void setSaveRoute(boolean enabled) { prefs.edit().putBoolean("recorrido", enabled).apply(); }
}
