package com.aeriq.app;
/*
 * Fichero: OzoneAlertNotifier.java
 * Autor: Codigo Norte
 * Descripción: T71/H09. Muestra en Android el aviso de ozono alto que decide data/OzoneAlert.
 * Fecha: 2026-12-15
 * Copyright (c) 2026 Codigo Norte
 */
import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import com.aeriq.app.data.AppPrefs;
import com.aeriq.app.data.OzoneAlert;

/**
 * Publica el aviso en su propio canal («Avisos de ozono», importancia alta), separado de la notificación fija de
 * la medición. Funciona en segundo plano porque lo llama CaptureRuntime desde el servicio de medición.
 * Si el usuario lo ha desactivado en Cuenta o no ha dado permiso de notificaciones, no hace nada: la medición
 * sigue igual y las lecturas se guardan y se envían como siempre.
 */
final class OzoneAlertNotifier {
    static final String CHANNEL = "avisos_ozono";
    private static final int NOTIFICATION_ID = 7102;
    private final Context context;

    OzoneAlertNotifier(Context context) { this.context = context.getApplicationContext(); }

    // ----------------------------------------------------------------
    //
    // # effects: muestra una notificación
    // alert: Alert, sensor: Text
    //     -->
    //         show() --x
    //     <--
    // B
    //
    // Devuelve false si no se ha mostrado (avisos desactivados o sin permiso).
    //
    // ----------------------------------------------------------------
    boolean show(OzoneAlert.Alert alert, String sensor) {
        if (!new AppPrefs(context).ozoneAlerts()) return false;
        if (Build.VERSION.SDK_INT >= 33
            && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false;
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null || !manager.areNotificationsEnabled()) return false;
        Notification.Builder builder;
        if (Build.VERSION.SDK_INT >= 26) {
            if (manager.getNotificationChannel(CHANNEL) == null) {
                NotificationChannel channel = new NotificationChannel(CHANNEL, "Avisos de ozono", NotificationManager.IMPORTANCE_HIGH);
                channel.setDescription("Aviso al pasar por una zona con ozono alto según los umbrales de tu campaña");
                manager.createNotificationChannel(channel);
            }
            builder = new Notification.Builder(context, CHANNEL);
        } else {
            builder = new Notification.Builder(context).setPriority(Notification.PRIORITY_HIGH)
                .setDefaults(Notification.DEFAULT_SOUND | Notification.DEFAULT_VIBRATE);
        }
        PendingIntent open = PendingIntent.getActivity(context, 2,
            new Intent(context, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        String text = alert.text(sensor);
        builder.setSmallIcon(R.drawable.ic_pulse)
            .setContentTitle(alert.title())
            .setContentText(text)
            .setStyle(new Notification.BigTextStyle().bigText(text))
            .setCategory(Notification.CATEGORY_STATUS)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setColor(0xffe35b5d);
        try {
            manager.notify(NOTIFICATION_ID, builder.build());
            return true;
        } catch (SecurityException denied) {
            return false;
        }
    }
}
