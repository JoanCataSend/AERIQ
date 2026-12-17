package com.aeriq.app;
/*
 * Fichero: MeasurementService.java
 * Autor: Codigo Norte
 * Descripción: Servicio en primer plano que mantiene viva la medición con el móvil bloqueado o la app
 *              en segundo plano: escaneo BLE, GPS y cola de envío siguen funcionando.
 * Fecha: 2026-12-05
 * Copyright (c) 2026 Codigo Norte
 */
import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

/**
 * El servicio no mide por sí mismo: la captura (BLE, GPS, cola de lecturas) vive en MainActivity. Lo que hace es
 * que Android trate la app como «en uso» mientras se mide: no la congela al bloquear el móvil, le deja usar la
 * ubicación y la red en segundo plano y muestra la notificación fija que exige el sistema.
 *
 * Solo funciona mientras se mide. Para al pulsar «Parar de medir», al dejar de enviar en la app, al cerrar sesión
 * o al quitar la app de recientes (stopWithTask en el manifiesto).
 */
public final class MeasurementService extends Service {
    static final String ACTION_START = "com.aeriq.app.MEDIR";
    static final String ACTION_STOP = "com.aeriq.app.PARAR";
    static final String EXTRA_SENSOR = "sensor";
    private static final String CHANNEL = "medicion";
    private static final int NOTIFICATION_ID = 41;
    private static final long WAKE_LOCK_MS = 60 * 60_000L;

    /** La actividad lo rellena para enterarse de «Parar de medir» desde la notificación. */

    private static boolean running;

    private final Handler main = new Handler(Looper.getMainLooper());
    private PowerManager.WakeLock wakeLock;
    // Con la pantalla apagada el procesador duerme y los reintentos de envío (cada 30 s) no llegarían a
    // ejecutarse. Se renueva cada media hora mientras el servicio vive y se suelta al parar.
    private final Runnable renewWakeLock = new Runnable() {
        // ----------------------------------------------------------------
        //
        // # effects: usa otros hilos o temporizadores
        // +
        //         run() <--
        //
        // ----------------------------------------------------------------
        @Override public void run() {
            if (wakeLock != null) wakeLock.acquire(WAKE_LOCK_MS);
            main.postDelayed(this, WAKE_LOCK_MS / 2);
        }
    };

    // ----------------------------------------------------------------
    //
    // # effects: muestra notificaciones
    // + context: Contexto, sensor: Text
    //     -->
    //         start() --x
    //     <--
    // B
    //
    // Arranca o actualiza el servicio. Solo se puede llamar con la app delante: Android no deja.
    //
    // ----------------------------------------------------------------
    static boolean start(Context context, String sensor) {
        Intent intent = new Intent(context, MeasurementService.class).setAction(ACTION_START)
            .putExtra(EXTRA_SENSOR, sensor == null ? "" : sensor);
        try {
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent);
            else context.startService(intent);
            return true;
        } catch (IllegalStateException | SecurityException notAllowed) {
            CaptureRuntime.get(context).serviceRejected();
            return false;
        }
    }

    // ----------------------------------------------------------------
    //
    // + context: Contexto
    //     -->
    //         stop() --x
    //
    // Detiene el servicio si estaba en marcha.
    //
    // ----------------------------------------------------------------
    static void stop(Context context) {
        context.stopService(new Intent(context, MeasurementService.class));
    }

    // ----------------------------------------------------------------
    //
    // +
    //         isRunning() --x
    //     <--
    // B
    //
    // Indica si el servicio está activo.
    //
    // ----------------------------------------------------------------
    static boolean isRunning() { return running; }

    // ----------------------------------------------------------------
    //
    // # effects: muestra notificaciones
    // + intent: Intencion, flags: Z, id: N
    //     -->
    //         onStartCommand() -->
    //     <--
    // Z
    //
    // Muestra la notificación fija o atiende «Parar de medir».
    //
    // ----------------------------------------------------------------
    @Override public int onStartCommand(Intent intent, int flags, int id) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            CaptureRuntime.get(this).stop();
            stopSelf();
            return START_NOT_STICKY;
        }
        CaptureRuntime runtime = CaptureRuntime.get(this);
        if (!runtime.enabled && !runtime.recover()) { stopSelf(); return START_NOT_STICKY; }
        String sensor = runtime.selected() == null ? "" : runtime.selected().name;
        try {
            Notification notification = notification(sensor);
            if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION_ID, notification, types());
            else startForeground(NOTIFICATION_ID, notification);
        } catch (RuntimeException notAllowed) {
            // Android 12+ lo rechaza si la app ya no está delante; Android 14+ si falta un permiso del tipo.
            runtime.serviceRejected();
            stopSelf();
            return START_NOT_STICKY;
        }
        running = true;
        runtime.serviceStarted();
        if (wakeLock == null) {
            PowerManager power = getSystemService(PowerManager.class);
            if (power != null) {
                wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AERIQ:medicion");
                wakeLock.setReferenceCounted(false);
                renewWakeLock.run();
            }
        }
        return START_STICKY;
    }

    // ----------------------------------------------------------------
    //
    // -
    //         types() <--
    //     <--
    // Z
    //
    // ----------------------------------------------------------------
    /**
     * Tipos del servicio según los permisos concedidos: Android 14+ cierra la app si se declara un tipo sin su
     * permiso. Sin ubicación la medición sigue (la lectura se guarda sin posición, como con la app abierta).
     */
    @android.annotation.TargetApi(29) // solo se llama desde Android 10 (Q)
    private int types() {
        int types = 0;
        boolean bluetooth = Build.VERSION.SDK_INT >= 31
            ? granted(Manifest.permission.BLUETOOTH_SCAN)
            : granted(Manifest.permission.ACCESS_FINE_LOCATION);
        if (bluetooth) types |= ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE;
        if (granted(Manifest.permission.ACCESS_FINE_LOCATION) || granted(Manifest.permission.ACCESS_COARSE_LOCATION))
            types |= ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION;
        return types == 0 ? ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE : types;
    }

    // ----------------------------------------------------------------
    //
    // - permission: Text
    //     -->
    //         granted() <--
    //     <--
    // B
    //
    // ----------------------------------------------------------------
    private boolean granted(String permission) {
        return checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz, muestra notificaciones
    // - sensor: Text
    //     -->
    //         notification() -->
    //     <--
    // Notification
    //
    // Notificación fija: tocarla abre la app; el botón para la medición.
    //
    // ----------------------------------------------------------------
    private Notification notification(String sensor) {
        int immutable = PendingIntent.FLAG_IMMUTABLE;
        PendingIntent open = PendingIntent.getActivity(this, 0,
            new Intent(this, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP),
            immutable | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop = PendingIntent.getService(this, 1,
            new Intent(this, MeasurementService.class).setAction(ACTION_STOP),
            immutable | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder builder;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null && manager.getNotificationChannel(CHANNEL) == null) {
                NotificationChannel channel = new NotificationChannel(CHANNEL, "Medición en curso", NotificationManager.IMPORTANCE_LOW);
                channel.setDescription("Aviso fijo mientras la app mide con el sensor en segundo plano");
                channel.setShowBadge(false);
                manager.createNotificationChannel(channel);
            }
            builder = new Notification.Builder(this, CHANNEL);
        } else {
            builder = new Notification.Builder(this).setPriority(Notification.PRIORITY_LOW);
        }
        String title = sensor == null || sensor.isEmpty() ? "AERIQ · Midiendo" : "AERIQ · Midiendo con " + sensor;
        builder.setSmallIcon(R.drawable.ic_pulse)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setPublicVersion((Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this)).setSmallIcon(R.drawable.ic_pulse)
                .setContentTitle("AERIQ · Medición en curso").build())
            .setContentTitle(title)
            .setContentText("Las lecturas se guardan en el móvil y se envían cuando hay conexión.")
            .setContentIntent(open)
            .setOngoing(true)
            .setShowWhen(false)
            .setColor(0xff0e6b5e)
            .addAction(new Notification.Action.Builder(null, "Parar de medir", stop).build());
        if (Build.VERSION.SDK_INT >= 31) builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        return builder.build();
    }

    // ----------------------------------------------------------------
    //
    // +
    //         onDestroy() -->
    //
    // Suelta el bloqueo de suspensión y quita la notificación.
    //
    // ----------------------------------------------------------------
    @Override public void onDestroy() {
        running = false;
        CaptureRuntime.get(this).serviceDestroyed();
        main.removeCallbacks(renewWakeLock);
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        wakeLock = null;
        super.onDestroy();
    }

    // ----------------------------------------------------------------
    //
    // + intent: Intencion
    //     -->
    //         onBind() --x
    //     <--
    // IBinder
    //
    // No admite enlace: se controla con start() y stop().
    //
    // ----------------------------------------------------------------
    @Override public IBinder onBind(Intent intent) { return null; }
}
