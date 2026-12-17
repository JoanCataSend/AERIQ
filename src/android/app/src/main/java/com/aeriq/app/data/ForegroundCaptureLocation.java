package com.aeriq.app.data;
/*
 * Fichero: ForegroundCaptureLocation.java
 * Autor: Codigo Norte
 * Descripción: Posiciones GPS recientes para dar coordenadas a cada lectura, también con la pantalla apagada.
 * Fecha: 2026-09-25
 * Copyright (c) 2026 Codigo Norte
 */
import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Looper;

public final class ForegroundCaptureLocation {
    private final Context context;
    private final LocationManager manager;
    private Location last;
    // Posiciones de los últimos minutos: con la pantalla apagada las lecturas llegan en lotes, a veces minutos
    // después, y cada una debe llevar la posición del momento en que se midió, no la de cuando llegó el lote.
    private final java.util.ArrayDeque<Location> recent = new java.util.ArrayDeque<>();
    static final long HISTORY_MS = 15 * 60_000L, MATCH_MS = 60_000L;
    private final LocationListener listener = new LocationListener() {
        // ----------------------------------------------------------------
        //
        // + location: Location
        //     -->
        //         onLocationChanged() -->
        //
        // ----------------------------------------------------------------
        @Override public void onLocationChanged(Location location) {
            if (better(location, last)) last = location;
            remember(location);
        }
        // ----------------------------------------------------------------
        //
        // + provider: Text
        //     -->
        //         onProviderEnabled() --x
        //
        // ----------------------------------------------------------------
        @Override public void onProviderEnabled(String provider) {}
        // ----------------------------------------------------------------
        //
        // + provider: Text
        //     -->
        //         onProviderDisabled() --x
        //
        // ----------------------------------------------------------------
        @Override public void onProviderDisabled(String provider) {}
        // ----------------------------------------------------------------
        //
        // + provider: Text, status: Z, extras: Datos
        //     -->
        //         onStatusChanged() --x
        //
        // ----------------------------------------------------------------
        @Override public void onStatusChanged(String provider, int status, Bundle extras) {}
    };

    // ----------------------------------------------------------------
    //
    // # effects: usa el GPS
    // + context: Contexto
    //     -->
    //         ForegroundCaptureLocation() -->
    //
    // ----------------------------------------------------------------
    public ForegroundCaptureLocation(Context context) {
        this.context = context;
        manager = context.getSystemService(LocationManager.class);
    }

    // ----------------------------------------------------------------
    //
    // -
    //         fine() <--
    //     <--
    // B
    //
    // ----------------------------------------------------------------
    private boolean fine() {
        return context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    // ----------------------------------------------------------------
    //
    // +
    //         allowed() <--
    //     <--
    // B
    //
    // ----------------------------------------------------------------
    public boolean allowed() {
        return fine() || context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    @SuppressLint("MissingPermission")
    // ----------------------------------------------------------------
    //
    // # effects: usa el GPS
    // +
    //         start() -->
    //
    // ----------------------------------------------------------------
    public void start() {
        stop();
        if (manager == null || !allowed()) return;
        for (String provider : new String[]{LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER}) {
            if (LocationManager.GPS_PROVIDER.equals(provider) && !fine()) continue;
            try {
                if (!manager.isProviderEnabled(provider)) continue;
                Location cached = manager.getLastKnownLocation(provider);
                if (cached != null && better(cached, last)) last = cached;
                if (cached != null) remember(cached);
                // Distancia mínima 0: con el móvil quieto también llegan posiciones nuevas. Con 3 m, una
                // persona parada dejaba de recibirlas y, pasado un minuto, las lecturas se enviaban sin GPS.
                // Cada 1 s: el sensor anuncia ozono cada ~1,5 s y cada lectura debe llevar su propia posición.
                manager.requestLocationUpdates(provider, 1000, 0, listener, Looper.getMainLooper());
            } catch (IllegalArgumentException | SecurityException ignored) {}
        }
    }

    /**
     * Red y GPS llegan mezclados: una posición de red (decenas o cientos de metros) no sustituye a una
     * de GPS más precisa y reciente. Pasados 10 s sin nada mejor, gana la más nueva.
     */
    // ----------------------------------------------------------------
    //
    // + candidate: Location, current: Location
    //     -->
    //         better() --x
    //     <--
    // B
    //
    // ----------------------------------------------------------------
    static boolean better(Location candidate, Location current) {
        if (current == null) return true;
        long newer = candidate.getTime() - current.getTime();
        if (newer > 10_000) return true;
        if (newer < -10_000) return false;
        float a = candidate.hasAccuracy() ? candidate.getAccuracy() : Float.MAX_VALUE;
        float b = current.hasAccuracy() ? current.getAccuracy() : Float.MAX_VALUE;
        return newer >= 0 ? a <= b + 5 : a < b;
    }

    // ----------------------------------------------------------------
    //
    // +
    //         current() <--
    //     <--
    // Location
    //
    // ----------------------------------------------------------------
    public Location current() {
        if (!allowed() || last == null || !last.hasAccuracy()) return null;
        long age = System.currentTimeMillis() - last.getTime();
        return age >= 0 && age <= 60_000 ? last : null;
    }

    // ----------------------------------------------------------------
    //
    // - location: Location
    //     -->
    //         remember() <--
    //
    // Guarda la posición en el historial y descarta las de hace más de 15 min.
    //
    // ----------------------------------------------------------------
    private void remember(Location location) {
        if (location == null || !location.hasAccuracy()) return;
        recent.addLast(location);
        long newest = location.getTime();
        while (!recent.isEmpty() && newest - recent.peekFirst().getTime() > HISTORY_MS) recent.removeFirst();
        while (recent.size() > 2000) recent.removeFirst();
    }

    // ----------------------------------------------------------------
    //
    // + millis: N
    //     -->
    //         at() <--
    //     <--
    // Location
    //
    // Posición del momento indicado (UTC, ms): la del historial más cercana en el tiempo, dentro de.
    //
    // ----------------------------------------------------------------
    public Location at(long millis) {
        if (!allowed()) return null;
        return closest(recent, millis);
    }

    // ----------------------------------------------------------------
    //
    // + candidates: [ Location ], millis: N
    //     -->
    //         closest() --x
    //     <--
    // Location
    //
    // Elige la posición con menor precisión (m) + 2 m por cada segundo de diferencia.
    //
    // ----------------------------------------------------------------
    static Location closest(Iterable<Location> candidates, long millis) {
        Location best = null;
        double bestScore = Double.MAX_VALUE;
        for (Location candidate : candidates) {
            long gap = Math.abs(candidate.getTime() - millis);
            if (gap > MATCH_MS || !candidate.hasAccuracy()) continue;
            double score = candidate.getAccuracy() + 2.0 * gap / 1000.0;
            if (score < bestScore) { bestScore = score; best = candidate; }
        }
        return best;
    }

    // ----------------------------------------------------------------
    //
    // +
    //         stop() -->
    //
    // ----------------------------------------------------------------
    public void stop() {
        if (manager != null) {
            try { manager.removeUpdates(listener); }
            catch (SecurityException ignored) { /* El permiso pudo revocarse durante la captura. */ }
        }
        last = null;
        recent.clear();
    }
}
