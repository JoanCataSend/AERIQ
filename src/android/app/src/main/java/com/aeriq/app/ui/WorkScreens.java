package com.aeriq.app.ui;
/*
 * Fichero: WorkScreens.java
 * Autor: Codigo Norte
 * Descripción: Pantallas de trabajo: Mi sensor, Tu día, historial y Panel del administrador de campaña.
 * Fecha: 2026-09-25
 * Copyright (c) 2026 Codigo Norte
 */
import android.widget.*;
import com.aeriq.app.MainActivity;
import com.aeriq.app.MainActivity.Screen;
import com.aeriq.app.R;
import com.aeriq.app.ble.AeriqBleController;
import com.aeriq.app.data.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.ExecutorService;

import static com.aeriq.app.ui.Views.*;

public final class WorkScreens {
    private final MainActivity activity;
    private final Views ui;

    // ----------------------------------------------------------------
    //
    // + activity: MainActivity, ui: Views
    //     -->
    //         WorkScreens() -->
    //
    // ----------------------------------------------------------------
    public WorkScreens(MainActivity activity, Views ui) {
        this.activity = activity;
        this.ui = ui;
    }

    // ================================================================
    // BLOQUE · Mi sensor y Tu día
    // Este bloque: pantalla del operador: lectura en directo, distancia del día y lecturas
    // recientes.
    // ================================================================

    // ----------------------------------------------------------------
    //
    // # effects: usa el Bluetooth, modifica la interfaz
    // + body: Vista, ble: AeriqBleController, assignments: [ OrbAssignment ], assignment_status: Text, server_status: Text, sending: B, history: [ StoredReading ]
    //     -->
    //         sensor() -->
    //
    // ----------------------------------------------------------------
    public void sensor(LinearLayout body, AeriqBleController ble, List<OrbAssignment> assignments,
                       String assignmentStatus, String serverStatus, boolean sending, List<StoredReading> history) {
        OrbAssignment found = null;
        for (OrbAssignment sensor : assignments) if (sensor.address.equalsIgnoreCase(ble.selectedAddress)) found = sensor;
        final OrbAssignment selected = found;
        double medium = selected == null ? 60 : selected.medium, high = selected == null ? 100 : selected.high;

        // ---- Tarjeta del sensor: foto, nombre, recepción y Bluetooth
        LinearLayout device = panel(body, 16);
        LinearLayout deviceRow = ui.row();
        ImageView photo = ui.photo(R.drawable.pbio_sensor_thumb, 16);
        deviceRow.addView(photo, new LinearLayout.LayoutParams(ui.dp(66), ui.dp(66)));
        LinearLayout identity = ui.column();
        identity.setPadding(ui.dp(16), 0, ui.dp(8), 0);
        TextView name = ui.text(selected == null ? "Sin sensor vinculado" : activity.sensorName(selected), 19, true, INK);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        identity.addView(name);
        LinearLayout receptionRow = ui.row();
        receptionRow.setPadding(0, ui.dp(4), 0, 0);
        android.view.View receptionDot = new android.view.View(activity);
        receptionRow.addView(receptionDot, new LinearLayout.LayoutParams(ui.dp(9), ui.dp(9)));
        TextView reception = ui.text("", 14, true, GREEN);
        reception.setPadding(ui.dp(7), 0, 0, 0);
        receptionRow.addView(reception, new LinearLayout.LayoutParams(0, -2, 1));
        identity.addView(receptionRow);
        deviceRow.addView(identity, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout status = ui.column();
        status.setGravity(android.view.Gravity.END | android.view.Gravity.CENTER_VERTICAL);
        ImageView bluetooth = ui.image(R.drawable.ic_bluetooth, 36, 36);
        bluetooth.setPadding(ui.dp(9), ui.dp(9), ui.dp(9), ui.dp(9));
        LinearLayout.LayoutParams bluetoothParams = new LinearLayout.LayoutParams(ui.dp(36), ui.dp(36));
        bluetoothParams.gravity = android.view.Gravity.END;
        bluetoothParams.bottomMargin = ui.dp(6);
        status.addView(bluetooth, bluetoothParams);
        deviceRow.addView(status);
        if (activity.getResources().getConfiguration().fontScale >= 1.5f) {
            deviceRow.removeAllViews(); deviceRow.setOrientation(LinearLayout.VERTICAL);
            LinearLayout hardware = ui.row(); hardware.addView(photo, new LinearLayout.LayoutParams(ui.dp(66), ui.dp(66)));
            hardware.addView(status, new LinearLayout.LayoutParams(0, -2, 1));
            deviceRow.addView(hardware, new LinearLayout.LayoutParams(-1, -2));
            identity.setPadding(0, ui.dp(12), 0, 0); name.setSingleLine(false); name.setEllipsize(null);
            deviceRow.addView(identity, new LinearLayout.LayoutParams(-1, -2));
        }
        device.addView(deviceRow, new LinearLayout.LayoutParams(-1, -2));
        device.setOnClickListener(view -> activity.go(Screen.LINK));

        // ---- O₃ ahora + gráfica del día
        List<SensorWidgets.Point> today = new ArrayList<>();
        long midnight = Quality.startOfToday();
        List<StoredReading> mine = new ArrayList<>();
        if (selected != null) for (StoredReading reading : history) {
            if (reading.type != 14 || reading.deviceId != selected.id || reading.simulated != selected.simulated) continue;
            long time = Quality.utc(reading.date);
            if (time < midnight) continue;
            today.add(new SensorWidgets.Point(time, reading.value));
            mine.add(reading);
        }
        today.sort(Comparator.comparingLong(point -> point.time));
        String unit = "ppb";

        LinearLayout now = panel(body, 20);
        LinearLayout nowTop = ui.row();
        nowTop.setGravity(android.view.Gravity.TOP);
        LinearLayout nowLeft = ui.column();
        TextView readingLabel = ui.text("O₃ ahora", 15, true, INK);
        nowLeft.addView(readingLabel);
        LinearLayout valueRow = ui.row();
        valueRow.setGravity(android.view.Gravity.BOTTOM);
        valueRow.setPadding(0, ui.dp(6), 0, 0);
        TextView ozone = ui.text("—", 48, true, INK);
        ozone.setLetterSpacing(0);
        ozone.setIncludeFontPadding(false);
        valueRow.addView(ozone);
        TextView ozoneUnit = ui.text(unit, 15, false, MUTED);
        ozoneUnit.setPadding(ui.dp(4), 0, 0, ui.dp(6));
        valueRow.addView(ozoneUnit);
        nowLeft.addView(valueRow);
        boolean largeType = activity.getResources().getConfiguration().fontScale >= 1.5f;
        if (largeType) nowTop.setOrientation(LinearLayout.VERTICAL);
        nowTop.addView(nowLeft, new LinearLayout.LayoutParams(largeType ? -1 : 0, -2, largeType ? 0 : 1));
        TextView chip = ui.text("Calidad: —", 14, true, MUTED);
        chip.setPadding(ui.dp(14), ui.dp(7), ui.dp(14), ui.dp(7));
        nowTop.addView(chip);
        now.addView(nowTop, new LinearLayout.LayoutParams(-1, -2));
        SensorWidgets.DayAreaChart chart = new SensorWidgets.DayAreaChart(activity);
        LinearLayout.LayoutParams chartParams = new LinearLayout.LayoutParams(-1, ui.dp(120));
        chartParams.topMargin = ui.dp(18);
        now.addView(chart, chartParams);
        LinearLayout axis = ui.row();
        axis.setPadding(0, ui.dp(10), 0, 0);
        TextView axisStart = ui.text("00:00", 13, false, MUTED);
        TextView axisMiddle = ui.text("", 13, false, MUTED);
        axisMiddle.setGravity(android.view.Gravity.CENTER);
        TextView axisEnd = ui.text("", 13, false, MUTED);
        axisEnd.setGravity(android.view.Gravity.END);
        axis.addView(axisStart, new LinearLayout.LayoutParams(0, -2, 1));
        axis.addView(axisMiddle, new LinearLayout.LayoutParams(0, -2, 1));
        axis.addView(axisEnd, new LinearLayout.LayoutParams(0, -2, 1));
        now.addView(axis, new LinearLayout.LayoutParams(-1, -2));
        TextView lastMeasure = ui.text("Última medición: —", 14, false, MUTED);
        lastMeasure.setPadding(0, ui.dp(18), 0, ui.dp(16));
        now.addView(lastMeasure);
        now.addView(arrowButton("Ver historial", () -> activity.go(Screen.HISTORY)), new LinearLayout.LayoutParams(-1, ui.dp(54)));

        // ---- Tu día
        LinearLayout day = panel(body, 20);
        TextView dayTitle = ui.text("Tu día", 20, true, INK);
        dayTitle.setPadding(0, 0, 0, ui.dp(14));
        day.addView(dayTitle);
        LinearLayout tiles = ui.row();
        TextView distance = tile(tiles, "Trayecto estimado");
        tiles.addView(new android.view.View(activity), new LinearLayout.LayoutParams(ui.dp(12), 1));
        TextView breathed = tile(tiles, "Media de O₃ de las lecturas");
        day.addView(tiles, new LinearLayout.LayoutParams(-1, -2));
        TextView stripTitle = ui.text("Calidad de las lecturas disponibles de hoy", 14, false, MUTED);
        stripTitle.setPadding(0, ui.dp(18), 0, ui.dp(10));
        day.addView(stripTitle);
        SensorWidgets.QualityStrip strip = new SensorWidgets.QualityStrip(activity);
        day.addView(strip, new LinearLayout.LayoutParams(-1, ui.dp(24)));
        LinearLayout stripAxis = ui.row();
        stripAxis.setPadding(0, ui.dp(8), 0, 0);
        stripAxis.addView(ui.text("00:00", 13, false, MUTED), new LinearLayout.LayoutParams(0, -2, 1));
        TextView nowLabel = ui.text("Ahora", 13, false, MUTED);
        stripAxis.addView(nowLabel);
        day.addView(stripAxis, new LinearLayout.LayoutParams(-1, -2));
        distance.setText(distanceToday(mine));

        // ---- T72: tu actividad. Solo datos del servidor (lecturas de ozono válidas y reales), sin puntos ni medallas.
        LinearLayout summaryPanel = panel(body, 20);
        TextView summaryTitle = ui.text("Tu actividad", 20, true, INK);
        summaryTitle.setPadding(0, 0, 0, ui.dp(4));
        summaryPanel.addView(summaryTitle);
        TextView summaryNote = ui.text("Mediciones de ozono válidas que ya han llegado al servidor.", 13, false, MUTED);
        summaryNote.setPadding(0, 0, 0, ui.dp(12));
        summaryPanel.addView(summaryNote);
        ActivitySummary summary = activity.activitySummary();
        LinearLayout summaryTiles = ui.row();
        TextView hours = tile(summaryTiles, "Tiempo");
        summaryTiles.addView(new android.view.View(activity), new LinearLayout.LayoutParams(ui.dp(8), 1));
        TextView km = tile(summaryTiles, "Distancia");
        summaryTiles.addView(new android.view.View(activity), new LinearLayout.LayoutParams(ui.dp(8), 1));
        TextView count = tile(summaryTiles, "Mediciones");
        for (TextView value : new TextView[]{hours, km, count}) value.setTextSize(18); // tres en fila: «12 h 30 min» cabe
        Runnable showSummary = () -> {
            if (summary == null) { hours.setText("—"); km.setText("—"); count.setText("—"); return; }
            ActivitySummary.Period period = summary.at(activity.activityPeriod());
            hours.setText(ActivitySummary.duration(period.seconds));
            km.setText(ActivitySummary.distance(period.meters));
            count.setText(ActivitySummary.count(period.count));
        };
        ui.segments(summaryPanel, ActivitySummary.LABELS, activity.activityPeriod(), option -> {
            activity.setActivityPeriod(option);
            showSummary.run();
        });
        android.view.View gap = new android.view.View(activity);
        summaryPanel.addView(gap, new LinearLayout.LayoutParams(1, ui.dp(12)));
        summaryPanel.addView(summaryTiles, new LinearLayout.LayoutParams(-1, -2));
        if (summary == null) {
            TextView pending = ui.text("Se mostrará cuando haya conexión con el servidor.", 13, false, MUTED);
            pending.setPadding(0, ui.dp(10), 0, 0);
            summaryPanel.addView(pending);
        }
        showSummary.run();

        // ---- Estado y configuración
        LinearLayout shortcuts = ui.row();
        shortcuts.addView(shortcut(R.drawable.ic_pulse, "Estado del sensor", true,
            () -> sensorStatus(ble, selected)), new LinearLayout.LayoutParams(0, -2, 1));
        shortcuts.addView(new android.view.View(activity), new LinearLayout.LayoutParams(ui.dp(12), 1));
        shortcuts.addView(shortcut(R.drawable.ic_sliders, "Detalles del sensor", false,
            () -> activity.go(Screen.CONFIG)), new LinearLayout.LayoutParams(0, -2, 1));
        ui.add(body, shortcuts);

        // ---- Envío a la campaña: automático, sin interruptor. Publicarlo lo decide el admin de campaña en la web.
        LinearLayout share = ui.row();
        share.setBackground(ui.shape(0xffe6efec, 22, 0));
        share.setPadding(ui.dp(18), ui.dp(16), ui.dp(16), ui.dp(16));
        ImageView users = ui.image(R.drawable.ic_users, 26, 26);
        users.setColorFilter(GREEN);
        share.addView(users, new LinearLayout.LayoutParams(ui.dp(26), ui.dp(26)));
        LinearLayout shareTexts = ui.column();
        shareTexts.setPadding(ui.dp(14), 0, 0, 0);
        shareTexts.addView(ui.text(selected == null ? "Envío a tu campaña" : sending ? "Enviando a tu campaña" : "Envío en pausa",
            17, true, INK));
        shareTexts.addView(ui.text(selected == null
            ? "Cuando tengas un sensor asignado, cada lectura se enviará sola con su posición y hora."
            : "Cada lectura se envía sola con su posición y hora. El admin de tu campaña decide si sale en el mapa público.",
            13, false, MUTED));
        TextView syncStatus = ui.text(activity.serverStatus(), 13, false, MUTED);
        syncStatus.setPadding(0, ui.dp(8), 0, 0);
        shareTexts.addView(syncStatus);
        android.widget.Button toggleCapture = ui.action(activity.captureActive() ? "Detener medición" : "Iniciar medición", WHITE, GREEN, () -> {
            activity.setSharing(!activity.captureActive()); activity.renderCurrent();
        });
        toggleCapture.setEnabled(selected != null);
        ui.add(body, toggleCapture);
        ui.link(body, "Revisar pendientes y reintentar", activity::showPendingReadings);
        share.addView(shareTexts, new LinearLayout.LayoutParams(0, -2, 1));
        ui.add(body, share);
        if (selected == null) {
            ui.button(body, "Vincular un sensor", () -> activity.go(Screen.LINK));
            ui.note(body, assignmentStatus);
        }

        // ---- Actualización en directo (cada segundo)
        activity.updateLive(() -> {
            long nowMs = System.currentTimeMillis();
            boolean on = ble.bluetoothEnabled();
            bluetooth.setBackground(ui.shape(on ? 0xffe3edfb : 0xffeef1f0, 18, 0));
            bluetooth.setColorFilter(on ? 0xff2f80ed : 0xffa9b3af);
            bluetooth.setContentDescription(on ? "Bluetooth activado" : "Bluetooth desactivado");
            int dotColor;
            String text;
            long age = nowMs - ble.lastAdvertisementAt;
            if (selected == null) { dotColor = Quality.NONE; text = "Toca para vincular tu sensor"; }
            else if (!on) { dotColor = Quality.NONE; text = "Bluetooth desactivado"; }
            else if (ble.lastAdvertisementAt <= 0) { dotColor = Quality.MEDIUM; text = ble.scanning ? "Esperando mediciones…" : "Recepción en pausa"; }
            else if (age <= 15_000) { dotColor = Quality.LOW; text = "Recibiendo mediciones · hace " + Quality.ago(age); }
            else { dotColor = Quality.MEDIUM; text = "Sin mediciones · hace " + Quality.ago(age); }
            reception.setText(text);
            reception.setTextColor(dotColor == Quality.LOW ? GREEN : MUTED);
            android.graphics.drawable.GradientDrawable dot = new android.graphics.drawable.GradientDrawable();
            dot.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            dot.setColor(dotColor);
            receptionDot.setBackground(dot);

            List<SensorWidgets.Point> points = new ArrayList<>(today);
            Double current = null;
            boolean discarded = false;
            long lastAt = today.isEmpty() ? 0 : today.get(today.size() - 1).time;
            if (selected != null && ble.lastO3 != null) {
                current = (double) ble.lastO3.reading.value;
                // HU35: fuera de rango se enseña como descartada y no entra en la gráfica ni en «Tu día».
                discarded = !selected.inRange(ble.lastO3.reading.typeId, current) || (ble.sensorDiagnostic >= 0 && ((ble.sensorDiagnostic & 1) == 0 || (ble.sensorDiagnostic & 128) != 0));
                if (!discarded && ble.lastO3.receivedAtMillis > lastAt) {
                    points.add(new SensorWidgets.Point(ble.lastO3.receivedAtMillis, current));
                    lastAt = ble.lastO3.receivedAtMillis;
                }
            } else if (!today.isEmpty()) current = today.get(today.size() - 1).value;
            boolean fresh = selected != null && ble.lastO3 != null && nowMs - ble.lastO3.receivedAtMillis <= 15_000;
            readingLabel.setText(fresh ? "O₃ ahora" : "Última lectura de O₃");
            syncStatus.setText(activity.serverStatus());
            toggleCapture.setText(activity.captureActive() ? "Detener medición" : "Iniciar medición");
            ozone.setText(current == null || discarded ? "—" : Quality.number(current));
            if (discarded) {
                chip.setText("Lectura no utilizable: revisa el estado del sensor y su rango (" + selected.range(14) + ")");
                chip.setTextColor(Quality.MEDIUM_TEXT);
                chip.setBackground(ui.shape(Quality.MEDIUM_SOFT, 18, 0));
            } else if (current == null) {
                chip.setText("Calidad: —");
                chip.setTextColor(MUTED);
                chip.setBackground(ui.shape(0xffeff3f1, 18, 0));
            } else {
                int level = Quality.level(current, medium, high);
                chip.setText("Calidad: " + Quality.label(level));
                chip.setTextColor(Quality.text(level));
                chip.setBackground(ui.shape(Quality.soft(level), 18, 0));
            }
            chart.setPoints(points);
            long span = nowMs - midnight;
            java.text.SimpleDateFormat hour = new java.text.SimpleDateFormat("HH:00", Locale.getDefault());
            axisMiddle.setText(hour.format(new Date(midnight + span / 2)));
            axisEnd.setText(hour.format(new Date(nowMs)));
            lastMeasure.setText("Última medición: " + (lastAt > 0 ? Quality.when(lastAt) : "—"));
            strip.setPoints(points, medium, high);
            if (points.isEmpty()) breathed.setText("—");
            else {
                double total = 0;
                for (SensorWidgets.Point point : points) total += point.value;
                breathed.setText(Quality.number(total / points.size()) + " " + unit);
            }
        });
    }

    // ----------------------------------------------------------------
    //
    // - readings: [ StoredReading ]
    //     -->
    //         distanceToday() --x
    //     <--
    // Text
    //
    // ----------------------------------------------------------------
    private String distanceToday(List<StoredReading> readings) {
        List<StoredReading> located = new ArrayList<>();
        for (StoredReading reading : readings) if (reading.latitude != null && reading.longitude != null && reading.accuracy != null && reading.accuracy <= 30) located.add(reading);
        located.sort(Comparator.comparing(reading -> reading.date));
        double meters = 0;
        float[] result = new float[1];
        for (int i = 1; i < located.size(); i++) {
            StoredReading a = located.get(i - 1), b = located.get(i);
            android.location.Location.distanceBetween(a.latitude, a.longitude, b.latitude, b.longitude, result);
            long interval = Quality.utc(b.date) - Quality.utc(a.date);
            if (a.deviceId == b.deviceId && a.assignmentId == b.assignmentId && interval > 0 && interval <= 120_000 && result[0] >= Math.max(5, (a.accuracy + b.accuracy) / 2) && result[0] / (interval / 1000.0) <= 8) meters += result[0]; // descarta ruido y saltos de GPS
        }
        if (located.size() < 2) return "—";
        return meters < 1000 ? Math.round(meters) + " m"
            : String.format(Locale.getDefault(), "%.1f km", meters / 1000);
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // - body: Vista, padding: Z
    //     -->
    //         panel() -->
    //     <--
    // Vista
    //
    // ----------------------------------------------------------------
    private LinearLayout panel(LinearLayout body, int padding) {
        LinearLayout panel = ui.column();
        ui.surface(panel, 30);
        panel.setElevation(ui.dp(1));
        panel.setPadding(ui.dp(Math.max(20, padding)), ui.dp(20), ui.dp(Math.max(20, padding)), ui.dp(20));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = ui.dp(16);
        body.addView(panel, params);
        return panel;
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // - row: Vista, label: Text
    //     -->
    //         tile() -->
    //     <--
    // Vista
    //
    // ----------------------------------------------------------------
    private TextView tile(LinearLayout row, String label) {
        LinearLayout tile = ui.column();
        tile.setBackground(ui.shape(SOFT, 24, 0));
        tile.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14));
        tile.addView(ui.text(label, 14, false, MUTED));
        TextView value = ui.text("—", 22, true, INK);
        value.setPadding(0, ui.dp(4), 0, 0);
        tile.addView(value);
        row.addView(tile, new LinearLayout.LayoutParams(0, -2, 1));
        return value;
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // - icon: Z, label: Text, soft: B
    //     -->
    //         shortcut() -->
    //     <--
    // Vista
    //
    // ----------------------------------------------------------------
    private LinearLayout shortcut(int icon, String label, boolean soft, Runnable click) {
        LinearLayout card = ui.column();
        ui.surface(card, 30);
        card.setElevation(ui.dp(1));
        card.setPadding(ui.dp(18), ui.dp(18), ui.dp(14), ui.dp(16));
        card.setMinimumHeight(ui.dp(132));
        ImageView picture = ui.image(icon, 46, 46);
        picture.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
        picture.setColorFilter(soft ? GREEN : MUTED);
        picture.setBackground(ui.shape(soft ? SOFT : 0xffeff3f1, 24, 0));
        card.addView(picture, new LinearLayout.LayoutParams(ui.dp(46), ui.dp(46)));
        android.view.View space = new android.view.View(activity);
        card.addView(space, new LinearLayout.LayoutParams(1, 0, 1));
        card.addView(ui.text(label, 16, true, INK));
        card.setContentDescription(label);
        card.setOnClickListener(view -> click.run());
        return card;
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // - label: Text
    //     -->
    //         arrowButton() -->
    //     <--
    // Vista
    //
    // ----------------------------------------------------------------
    private LinearLayout arrowButton(String label, Runnable click) {
        LinearLayout button = ui.row();
        button.setGravity(android.view.Gravity.CENTER);
        button.setBackground(ui.shape(WHITE, 28, LINE));
        button.addView(ui.text(label, 16, true, INK));
        ImageView arrow = ui.image(R.drawable.ic_arrow_right, 20, 20);
        arrow.setColorFilter(INK);
        LinearLayout.LayoutParams arrowParams = new LinearLayout.LayoutParams(ui.dp(20), ui.dp(20));
        arrowParams.leftMargin = ui.dp(10);
        button.addView(arrow, arrowParams);
        button.setContentDescription(label);
        button.setOnClickListener(view -> click.run());
        return button;
    }

    // ----------------------------------------------------------------
    //
    // # effects: usa el Bluetooth, modifica la interfaz
    // - ble: AeriqBleController, selected: OrbAssignment
    //     -->
    //         sensorStatus() -->
    //
    // ----------------------------------------------------------------
    private void sensorStatus(AeriqBleController ble, OrbAssignment selected) {
        int flags = ble.sensorDiagnostic;
        // 0 = sin datos, 1 = correcto, 2 = a revisar, 3 = fallo.
        int severity = flags < 0 ? 0 : (flags & 128) != 0 || (flags & 8) != 0 || (flags & 1) == 0 ? 3
            : (flags & 2) != 0 || (flags & 32) != 0 ? 2 : 1;
        String diagnostic = flags < 0 ? "Aún no ha llegado ningún diagnóstico del sensor."
            : (flags & 128) != 0 ? "Señal fuera de rango (VGAS y VREF difieren más de 60 mV): revisa el cableado del sensor."
            : (flags & 8) != 0 ? "VREF no está cerca de la mitad de la alimentación: revisa el cable de VREF y el buffer."
            : (flags & 1) == 0 ? "Lectura inválida. Comprueba alimentación y cableado."
            : (flags & 2) != 0 ? "El cálculo de O₃ es negativo y se limita a 0. Revisa cero, VREF y estabilización."
            : (flags & 32) != 0 ? "Temperatura fuera del rango de compensación."
            : "Cálculo válido. La calibración física debe verificarse.";
        int[] tones = {MUTED, Quality.LOW, Quality.MEDIUM, Quality.HIGH};
        int[] softs = {0xffeff3f1, Quality.soft(0), Quality.soft(1), Quality.soft(2)};
        String[] headlines = {"Sin datos del sensor", "Funciona correctamente", "Revisa el sensor", "El sensor tiene un fallo"};

        AppSheet sheet = new AppSheet(activity, ui, "Estado del sensor",
            selected == null ? "Ningún sensor seleccionado" : activity.sensorName(selected) + " · " + selected.campaign);

        LinearLayout summary = ui.row();
        summary.setBackground(ui.shape(softs[severity], 20, 0));
        summary.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14));
        android.view.View dot = new android.view.View(activity);
        android.graphics.drawable.GradientDrawable circle = new android.graphics.drawable.GradientDrawable();
        circle.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        circle.setColor(severity == 0 ? Quality.NONE : tones[severity]);
        dot.setBackground(circle);
        summary.addView(dot, new LinearLayout.LayoutParams(ui.dp(12), ui.dp(12)));
        TextView headline = ui.text(headlines[severity], 16, true, severity == 0 ? INK : Quality.text(severity - 1));
        headline.setPadding(ui.dp(12), 0, 0, 0);
        summary.addView(headline, new LinearLayout.LayoutParams(0, -2, 1));
        sheet.content.addView(summary, new LinearLayout.LayoutParams(-1, -2));

        sheet.section("Detalle");
        LinearLayout details = sheet.group();
        TextView bluetoothState = sheet.info(details, R.drawable.ic_bluetooth, "Bluetooth", ble.status, GREEN);
        TextView diagnosisState = sheet.info(details, R.drawable.ic_pulse, "Diagnóstico", diagnostic, severity == 0 ? MUTED : tones[severity]);
        TextView temperatureState = sheet.info(details, R.drawable.aeriq_temperature, "Temperatura del módulo",
            ble.lastTemperature == null ? "—" : ble.lastTemperature.reading.value + " °C", GREEN);
        TextView serverState = sheet.info(details, R.drawable.ic_globe, "Envío al servidor", activity.serverStatus(), GREEN);
        sheet.live(() -> {
            boolean recent = ble.lastAdvertisementAt > 0 && System.currentTimeMillis() - ble.lastAdvertisementAt <= 15_000;
            bluetoothState.setText(ble.status);
            serverState.setText(activity.serverStatus());
            temperatureState.setText(ble.lastTemperature == null ? "Sin observación disponible" : ble.lastTemperature.reading.value + " °C · " + Quality.when(ble.lastTemperature.receivedAtMillis));
            int bits = ble.sensorDiagnostic;
            diagnosisState.setText(!recent ? "No hay señal reciente. Acerca el sensor y revisa Bluetooth."
                : bits < 0 ? "El sensor no ha enviado diagnóstico."
                : (bits & 128) != 0 ? "Lectura fuera de rango: no usar para interpretar el aire."
                : (bits & 8) != 0 ? "Calibración o conexión del sensor pendiente de revisión."
                : (bits & 1) == 0 ? "La lectura no es válida. Revisa el sensor."
                : (bits & 2) != 0 || (bits & 32) != 0 ? "Sensor en estabilización o con advertencia."
                : "Lectura válida y señal reciente.");
            int code = ble.sensorDiagnostic;
            int level = code < 0 || !recent ? 0 : (code & 128) != 0 || (code & 8) != 0 || (code & 1) == 0 ? 3 : (code & 2) != 0 || (code & 32) != 0 ? 2 : 1;
            headline.setText(headlines[level]); headline.setTextColor(level == 0 ? INK : Quality.text(level - 1));
            summary.setBackground(ui.shape(softs[level], 20, 0));
        });

        sheet.secondary("Reintentar envíos", activity::retryUploads);
        sheet.primary("Cerrar", null);
        sheet.show();
    }

    // ================================================================
    // BLOQUE · Vincular sensor y panel del admin de campaña
    // Este bloque: búsqueda del sensor cercano, permisos, operadores y asignación del sensor.
    // ================================================================

    // ----------------------------------------------------------------
    //
    // # effects: accede a la red, usa el Bluetooth, modifica la interfaz
    // + body: Vista, ble: AeriqBleController, assignments: [ OrbAssignment ]
    //     -->
    //         link() -->
    //
    // ----------------------------------------------------------------
    public void link(LinearLayout body, AeriqBleController ble, List<OrbAssignment> assignments) {
        ImageView hero = ui.photo(R.drawable.pbio_sensor_hero, 26);
        LinearLayout.LayoutParams heroParams = new LinearLayout.LayoutParams(-1, ui.dp(176));
        heroParams.bottomMargin = ui.dp(18);
        body.addView(hero, heroParams);
        TextView title = ui.text("Conecta tu sensor", 30, true, INK);
        ui.heading(title);
        body.addView(title);
        TextView subtitle = ui.text("Enciende el sensor y acércalo al móvil. AERIQ lo encontrará por Bluetooth.", 16, false, MUTED);
        subtitle.setPadding(0, ui.dp(6), 0, ui.dp(18));
        subtitle.setLineSpacing(ui.dp(3), 1);
        body.addView(subtitle);

        LinearLayout setup = panel(body, 18);
        Switch bluetooth = permissionRow(setup, R.drawable.ic_bluetooth, "Bluetooth", "Necesario para leer el sensor");
        bluetooth.setContentDescription("Buscar sensores por Bluetooth");
        bluetooth.setOnClickListener(view -> activity.toggleScan());
        android.view.View divider = new android.view.View(activity);
        divider.setBackgroundColor(LINE);
        LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(-1, ui.dp(1));
        dividerParams.setMargins(0, ui.dp(16), 0, ui.dp(16));
        setup.addView(divider, dividerParams);
        Switch place = permissionRow(setup, R.drawable.aeriq_location, "Ubicación", "Para situar cada medición en el mapa");
        place.setContentDescription("Permiso de ubicación");
        place.setOnClickListener(view -> activity.toggleLocationPermission());

        LinearLayout nearby = ui.row();
        nearby.setPadding(0, ui.dp(10), 0, ui.dp(12));
        nearby.addView(ui.text("Sensores cercanos", 19, true, INK), new LinearLayout.LayoutParams(0, -2, 1));
        ProgressBar spinner = new ProgressBar(activity);
        spinner.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(GREEN));
        nearby.addView(spinner, new LinearLayout.LayoutParams(ui.dp(18), ui.dp(18)));
        TextView searching = ui.text("Buscando…", 15, false, MUTED);
        searching.setPadding(ui.dp(8), 0, 0, 0);
        nearby.addView(searching);
        body.addView(nearby, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout devices = ui.column();
        body.addView(devices, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout shop = ui.row();
        shop.setBackground(ui.shape(0xffe6efec, 22, 0));
        shop.setPadding(ui.dp(18), ui.dp(18), ui.dp(18), ui.dp(18));
        ImageView bag = ui.image(R.drawable.ic_bag, 28, 28);
        bag.setColorFilter(GREEN);
        shop.addView(bag, new LinearLayout.LayoutParams(ui.dp(28), ui.dp(28)));
        LinearLayout shopTexts = ui.column();
        shopTexts.setPadding(ui.dp(16), 0, ui.dp(12), 0);
        shopTexts.addView(ui.text("¿Tu organización aún no tiene sensor?", 17, true, INK));
        TextView shopText = ui.text("Los sensores se venden en kits para ayuntamientos y empresas, con una cuenta de la app para cada persona del equipo. "
            + "Solicita información en la web.", 14, false, MUTED);
        shopText.setPadding(0, ui.dp(4), 0, 0);
        shopTexts.addView(shopText);
        shop.addView(shopTexts, new LinearLayout.LayoutParams(0, -2, 1));
        ImageView external = ui.image(R.drawable.ic_external, 24, 24);
        external.setColorFilter(GREEN);
        shop.addView(external, new LinearLayout.LayoutParams(ui.dp(24), ui.dp(24)));
        shop.setOnClickListener(view -> activity.open(ApiRoutes.BASE + "solicitar.html"));
        LinearLayout.LayoutParams shopParams = new LinearLayout.LayoutParams(-1, -2);
        shopParams.topMargin = ui.dp(4);
        body.addView(shop, shopParams);

        final String[] previous = {null};
        activity.updateLive(() -> {
            bluetooth.setChecked(ble.scanning);
            place.setChecked(activity.locationAllowed());
            spinner.setVisibility(ble.scanning ? android.view.View.VISIBLE : android.view.View.GONE);
            searching.setText(!ble.hasScanPermissions() ? "Falta permiso Bluetooth" : !ble.bluetoothEnabled() ? "Bluetooth apagado" : ble.scanning ? "Buscando…" : "Búsqueda detenida");
            Map<String, AeriqBleController.FoundDevice> visible = new LinkedHashMap<>();
            for (AeriqBleController.FoundDevice device : ble.devices()) {
                if (System.currentTimeMillis() - device.lastSeen > 15_000) continue;
                visible.put(device.address, device);
            }
            List<AeriqBleController.FoundDevice> sorted = new ArrayList<>(visible.values());
            sorted.sort((a, b) -> Integer.compare(b.rssi, a.rssi));
            StringBuilder signature = new StringBuilder();
            signature.append(ble.selectedAddress).append(ble.scanning);
            for (OrbAssignment assignment : assignments) signature.append(assignment.address).append(assignment.name);
            for (AeriqBleController.FoundDevice device : sorted)
                signature.append(device.address).append(signal(device.rssi)).append(device.diagnostic);
            if (signature.toString().equals(previous[0])) return;
            previous[0] = signature.toString();
            devices.removeAllViews();
            if (sorted.isEmpty()) {
                TextView empty = ui.text(ble.scanning
                    ? "Buscando tu sensor… Déjalo encendido cerca del móvil."
                    : "Activa Bluetooth para ver los sensores cercanos.", 14, false, MUTED);
                empty.setPadding(0, ui.dp(4), 0, ui.dp(18));
                devices.addView(empty);
                return;
            }
            String highlighted = null;
            for (AeriqBleController.FoundDevice device : sorted)
                if (device.address.equalsIgnoreCase(ble.selectedAddress)) highlighted = device.address;
            if (highlighted == null) highlighted = sorted.get(0).address;
            for (AeriqBleController.FoundDevice device : sorted) {
                OrbAssignment match = null;
                for (OrbAssignment assignment : assignments)
                    if (assignment.address.equalsIgnoreCase(device.address)) match = assignment;
                deviceCard(devices, ble, device, match, device.address.equals(highlighted));
            }
        });
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // - parent: Vista, icon: Z, title: Text, description: Text
    //     -->
    //         permissionRow() -->
    //     <--
    // Switch
    //
    // ----------------------------------------------------------------
    private Switch permissionRow(LinearLayout parent, int icon, String title, String description) {
        LinearLayout row = ui.row();
        ImageView picture = ui.image(icon, 52, 52);
        picture.setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(14));
        picture.setColorFilter(GREEN);
        picture.setBackground(ui.shape(0xffe6efec, 16, 0));
        row.addView(picture, new LinearLayout.LayoutParams(ui.dp(52), ui.dp(52)));
        LinearLayout texts = ui.column();
        texts.setPadding(ui.dp(16), 0, ui.dp(10), 0);
        texts.addView(ui.text(title, 17, true, INK));
        TextView detail = ui.text(description, 14, false, MUTED);
        detail.setPadding(0, ui.dp(2), 0, 0);
        texts.addView(detail);
        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
        Switch toggle = ui.toggle(false);
        row.addView(toggle);
        parent.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return toggle;
    }

    // ----------------------------------------------------------------
    //
    // - rssi: Z
    //     -->
    //         signal() --x
    //     <--
    // Text
    //
    // ----------------------------------------------------------------
    private String signal(int rssi) {
        return rssi >= -65 ? "Señal fuerte" : rssi >= -80 ? "Señal media" : "Señal débil";
    }

    // ----------------------------------------------------------------
    //
    // # effects: usa el Bluetooth, modifica la interfaz
    // - address: Text
    //     -->
    //         beepLink() -->
    //     <--
    // TextView
    //
    // Enlace «Encontrar» de la tarjeta: hace pitar ese sensor 6 s.
    //
    // ----------------------------------------------------------------
    private TextView beepLink(String address) {
        TextView beep = ui.text("Encontrar", 14, true, GREEN);
        android.graphics.drawable.Drawable icon = activity.getDrawable(R.drawable.ic_volume);
        if (icon != null) {
            icon = icon.mutate();
            icon.setTint(GREEN);
            icon.setBounds(0, 0, ui.dp(18), ui.dp(18));
            beep.setCompoundDrawables(icon, null, null, null);
            beep.setCompoundDrawablePadding(ui.dp(6));
        }
        beep.setGravity(android.view.Gravity.CENTER_VERTICAL);
        beep.setMinHeight(ui.dp(40));
        beep.setContentDescription("Encontrar: hace pitar este sensor");
        beep.setOnClickListener(view -> activity.beepSensor(address, beep));
        return beep;
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // - parent: Vista, ble: AeriqBleController, device: FoundDevice, assigned: OrbAssignment, highlighted: B
    //     -->
    //         deviceCard() -->
    //
    // ----------------------------------------------------------------
    private void deviceCard(LinearLayout parent, AeriqBleController ble, AeriqBleController.FoundDevice device,
                            OrbAssignment assigned, boolean highlighted) {
        boolean selected = device.address.equalsIgnoreCase(ble.selectedAddress);
        LinearLayout card = ui.row();
        card.setBackground(highlighted ? ui.shape(0xffe6efec, 22, 0) : ui.shape(WHITE, 22, LINE));
        if (highlighted) ((android.graphics.drawable.GradientDrawable) card.getBackground()).setStroke(ui.dp(2), GREEN);
        card.setPadding(ui.dp(14), ui.dp(14), ui.dp(16), ui.dp(14));
        ImageView photo = ui.photo(R.drawable.pbio_sensor_thumb, 14);
        card.addView(photo, new LinearLayout.LayoutParams(ui.dp(56), ui.dp(56)));
        LinearLayout texts = ui.column();
        texts.setPadding(ui.dp(16), 0, ui.dp(8), 0);
        TextView name = ui.text(assigned == null ? "PBIO O₃" : activity.sensorName(assigned), 17, true, INK);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        texts.addView(name);
        String id = assigned != null ? String.format(Locale.ROOT, "ID #%03d", assigned.id)
            : "ID " + device.address.substring(Math.max(0, device.address.length() - 5));
        texts.addView(ui.text(id + " · " + signal(device.rssi), 14, false, MUTED));
        if (device.diagnostic >= 0 && (device.diagnostic & 1) == 0)
            texts.addView(ui.text("Revisa la lectura (estado 0x" + Integer.toHexString(device.diagnostic) + ")", 12, true, RED));
        texts.addView(beepLink(device.address));
        card.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
        Runnable action = () -> {
            if (selected) { activity.go(Screen.SENSOR); return; }
            if (assigned != null) { activity.selectOrb(device.address); return; }
            // La app no se asigna sensor: lo hace el administrador de campaña desde el panel web (sensor-link.php responde 403).
            new android.app.AlertDialog.Builder(activity).setTitle("Este sensor no está asignado a tu cuenta")
                .setMessage("Los sensores los asigna el administrador de tu campaña desde el panel web de AERIQ. "
                    + "Pídeselo indicando este identificador: " + device.address + ". Cuando lo asigne, aparecerá aquí.")
                .setNegativeButton("Cerrar", null)
                .setPositiveButton("Actualizar", (dialog, which) -> activity.refreshAssignments()).show();
        };
        if (highlighted) {
            TextView button = ui.text(selected ? "Vinculado" : "Vincular", 16, true, WHITE);
            button.setGravity(android.view.Gravity.CENTER);
            button.setPadding(ui.dp(22), 0, ui.dp(22), 0);
            button.setBackground(ui.shape(GREEN, 28, 0));
            button.setOnClickListener(view -> action.run());
            card.addView(button, new LinearLayout.LayoutParams(-2, ui.dp(48)));
        } else {
            ImageView chevron = ui.image(R.drawable.ic_chevron, 20, 20);
            chevron.setColorFilter(MUTED);
            card.addView(chevron, new LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)));
        }
        card.setOnClickListener(view -> action.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = ui.dp(12);
        parent.addView(card, params);
    }

    /**
     * Pestaña Panel para quien gestiona y no mide (admin de campaña o admin principal). Lo que muestra sale de
     * los permisos del servidor, como el panel web: la gestión se hace allí, la app solo la explica y la abre.
     */
    // ----------------------------------------------------------------
    //
    // # effects: accede a la red, usa el Bluetooth, modifica la interfaz
    // + body: Vista, user: User
    //     -->
    //         panel() -->
    //
    // ----------------------------------------------------------------
    public void panel(LinearLayout body, AeriqAuthManager.User user) {
        if (user == null) return;
        LinearLayout who = panel(body, 18);
        who.addView(ui.text(user.roleName, 22, true, INK));
        String scope = !user.campaign.isEmpty() ? "Campaña: " + user.campaign
            : !user.organization.isEmpty() ? user.organization : "";
        if (!scope.isEmpty()) {
            TextView place = ui.text(scope, 14, false, MUTED);
            place.setPadding(0, ui.dp(4), 0, 0);
            who.addView(place);
        }
        TextView intro = ui.text("Desde la app puedes asignar sensor con el móvil y responder mensajes. Las campañas, los operadores "
            + "y los informes se gestionan en el panel web, con el mismo correo y contraseña.", 14, false, MUTED);
        intro.setPadding(0, ui.dp(12), 0, 0);
        intro.setLineSpacing(ui.dp(2), 1);
        who.addView(intro);

        if (user.can(AeriqAuthManager.User.PERMISSION_TEAM)) {
            Button assign = ui.button(body, "Asignar un sensor con el móvil", () -> activity.go(Screen.ASSIGN));
            assign.setContentDescription("Buscar sensor por Bluetooth y asignarlos a operadores");
            ui.outline(body, "Abrir el panel web", () -> activity.open(ApiRoutes.BASE + "portal.html"));
        } else {
            Button open = ui.button(body, "Abrir el panel web", () -> activity.open(ApiRoutes.BASE + "portal.html"));
            open.setContentDescription("Abrir el panel web de AERIQ en el navegador");
        }
        ui.outline(body, "Mensajería de tu equipo", () -> activity.go(Screen.NOTICES));

        List<String> tasks = new ArrayList<>();
        if (user.can(AeriqAuthManager.User.PERMISSION_CAMPAIGNS)) {
            tasks.add("Crear campañas y nombrar a su admin");
            tasks.add("Seguir el estado de cada campaña y sus sensor");
            tasks.add("Atender las solicitudes de kits y estudios");
        }
        if (user.can(AeriqAuthManager.User.PERMISSION_TEAM)) {
            tasks.add("Crear operadores y reenviar o desactivar sus cuentas");
            tasks.add("Registrar los sensor y asignar uno a cada operador (también desde aquí, con el móvil)");
            tasks.add("Ajustar umbrales y radio, y decidir si la campaña sale en el mapa público");
            tasks.add("Consultar informes y exportar CSV");
        }
        if (!tasks.isEmpty()) {
            LinearLayout list = panel(body, 18);
            list.addView(ui.text("En el panel web puedes", 17, true, INK));
            for (String task : tasks) {
                LinearLayout row = ui.row();
                row.setGravity(android.view.Gravity.TOP);
                row.setPadding(0, ui.dp(10), 0, 0);
                ImageView tick = ui.image(R.drawable.ic_tick, 20, 20);
                tick.setColorFilter(GREEN);
                row.addView(tick, new LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)));
                TextView label = ui.text(task, 15, false, INK);
                label.setPadding(ui.dp(12), 0, 0, 0);
                row.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
                list.addView(row, new LinearLayout.LayoutParams(-1, -2));
            }
        }
        ui.note(body, "Entra en la web con este mismo correo y contraseña.");
    }

    /**
     * Asignar sensor (admin de campaña): busca los sensor cercanos por Bluetooth para no teclear la MAC, y registra o
     * reasigna el elegido a un operador de su campaña. El operador lo recibe solo al abrir su app.
     */
    // ----------------------------------------------------------------
    //
    // # effects: usa el Bluetooth, modifica la interfaz
    // + body: Vista, ble: AeriqBleController, team: CampaignTeam, status: Text
    //     -->
    //         assign() -->
    //
    // ----------------------------------------------------------------
    public void assign(LinearLayout body, AeriqBleController ble, CampaignTeam team, String status) {
        LinearLayout intro = panel(body, 18);
        intro.addView(ui.text("Asigna un sensor a un operador", 19, true, INK));
        TextView how = ui.text("Enciende el sensor y acércalo al móvil. Toca el que quieras y elige el operador: le aparecerá "
            + "en su app sin que tenga que hacer nada.", 14, false, MUTED);
        how.setPadding(0, ui.dp(8), 0, 0);
        how.setLineSpacing(ui.dp(2), 1);
        intro.addView(how);
        if (!status.isEmpty()) {
            TextView state = ui.text(status, 13, true, GREEN);
            state.setPadding(0, ui.dp(10), 0, 0);
            intro.addView(state);
        }

        LinearLayout people = panel(body, 18);
        people.addView(ui.text("Operadores de tu campaña", 17, true, INK));
        if (team.operators.isEmpty()) {
            TextView none = ui.text("Aún no hay operadores. Créalos en el panel web: Equipo → Añadir operador.", 14, false, MUTED);
            none.setPadding(0, ui.dp(8), 0, 0);
            people.addView(none);
        }
        for (CampaignTeam.Operator operator : team.operators) {
            LinearLayout row = ui.column();
            row.setPadding(0, ui.dp(10), 0, 0);
            row.addView(ui.text(operator.name, 15, true, INK));
            row.addView(ui.text((operator.sensor.isEmpty() ? "Sin sensor" : "Lleva " + operator.sensor)
                + (operator.pending ? " · invitación pendiente" : !operator.active ? " · cuenta desactivada" : ""), 13, false, MUTED));
            people.addView(row);
        }

        LinearLayout near = panel(body, 18);
        LinearLayout head = ui.row();
        head.addView(ui.text("Sensores cercanos", 17, true, INK), new LinearLayout.LayoutParams(0, -2, 1));
        TextView scan = ui.text("", 14, true, GREEN);
        scan.setGravity(android.view.Gravity.CENTER);
        scan.setMinHeight(ui.dp(48));
        scan.setPadding(ui.dp(12), 0, 0, 0);
        scan.setOnClickListener(view -> activity.toggleScan());
        head.addView(scan);
        near.addView(head, new LinearLayout.LayoutParams(-1, -2));
        TextView scanState = ui.text("", 13, false, MUTED);
        near.addView(scanState);
        LinearLayout list = ui.column();
        near.addView(list, new LinearLayout.LayoutParams(-1, -2));
        String[] shown = {null};
        activity.updateLive(() -> {
            scan.setText(ble.scanning ? "Detener" : "Buscar");
            scan.setContentDescription(ble.scanning ? "Detener la búsqueda de sensor" : "Buscar sensor cercanos por Bluetooth");
            List<AeriqBleController.FoundDevice> found = ble.devices();
            scanState.setText(ble.scanning ? (found.isEmpty() ? "Buscando sensor encendidos cerca…" : found.size() + " sensor detectados")
                : found.isEmpty() ? "Pulsa Buscar para encontrar los sensor encendidos." : "Búsqueda detenida.");
            // Solo se rehace la lista si cambian los sensor o su señal, para no parpadear cada segundo.
            StringBuilder key = new StringBuilder();
            for (AeriqBleController.FoundDevice device : found) key.append(device.address).append(signal(device.rssi));
            if (key.toString().equals(shown[0])) return;
            shown[0] = key.toString();
            list.removeAllViews();
            for (AeriqBleController.FoundDevice device : found) list.addView(nearbyOrb(device, team));
        });
        // Al entrar se empieza a buscar, como en Vincular.
        if (!ble.scanning) activity.toggleScan();
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // - device: FoundDevice, team: CampaignTeam
    //     -->
    //         nearbyOrb() -->
    //     <--
    // Vista
    //
    // ----------------------------------------------------------------
    private android.view.View nearbyOrb(AeriqBleController.FoundDevice device, CampaignTeam team) {
        CampaignTeam.Device registered = team.byAddress(device.address);
        CampaignTeam.Operator holder = team.holder(registered);
        LinearLayout card = ui.row();
        card.setPadding(0, ui.dp(12), 0, ui.dp(12));
        card.setMinimumHeight(ui.dp(56));
        LinearLayout texts = ui.column();
        texts.addView(ui.text(registered != null ? registered.name : "Sensor sin registrar", 15, true, INK));
        texts.addView(ui.text(device.address + " · " + signal(device.rssi), 13, false, MUTED));
        texts.addView(ui.text(holder != null ? "Lo lleva " + holder.name
            : registered != null ? "Registrado, sin operador" : "Se registrará en tu campaña al asignarlo", 13, false,
            holder != null ? MUTED : GREEN));
        texts.addView(beepLink(device.address));
        card.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
        TextView action = ui.text(holder != null ? "Cambiar" : "Asignar", 15, true, GREEN);
        action.setPadding(ui.dp(12), 0, 0, 0);
        card.addView(action);
        card.setContentDescription((registered != null ? registered.name : "sensor sin registrar") + ", " + device.address
            + ". Toca para asignarlo a un operador.");
        card.setOnClickListener(view -> chooseOperator(device.address, registered, team));
        return card;
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // - address: Text, registered: Device, team: CampaignTeam
    //     -->
    //         chooseOperator() -->
    //
    // ----------------------------------------------------------------
    private void chooseOperator(String address, CampaignTeam.Device registered, CampaignTeam team) {
        List<CampaignTeam.Operator> candidates = new ArrayList<>();
        for (CampaignTeam.Operator person : team.operators) if (person.active || person.pending) candidates.add(person);
        if (candidates.isEmpty()) { activity.message("No hay operadores en tu campaña. Crea uno desde la gestión web.", MainActivity.TONE_WARN); return; }
        LinearLayout form = ui.column(); form.setPadding(ui.dp(20), ui.dp(8), ui.dp(20), 0);
        EditText name = ui.field(form, "Nombre del sensor", registered == null ? "Sensor " + address.substring(Math.max(0,address.length()-5)) : registered.name,
            android.text.InputType.TYPE_CLASS_TEXT);
        name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(160)});
        EditText search = ui.field(form, "Buscar operador", "", android.text.InputType.TYPE_CLASS_TEXT);
        TextView summary = ui.text("Selecciona un operador. " + (registered != null && !registered.worker.isEmpty() ? "Ahora lo lleva " + registered.worker + "." : "Sensor sin operador."), 14, false, MUTED);
        ui.add(form, summary);
        RadioGroup people = new RadioGroup(activity); people.setTag("assignment-operator");
        form.addView(people, new LinearLayout.LayoutParams(-1, -2));
        CampaignTeam.Operator[] chosen = {null};
        Runnable filter = () -> {
            people.removeAllViews();
            String term = search.getText().toString().trim().toLowerCase(Locale.ROOT);
            for (CampaignTeam.Operator person : candidates) if (person.name.toLowerCase(Locale.ROOT).contains(term)) {
                RadioButton option = new RadioButton(activity); option.setId(android.view.View.generateViewId()); option.setTag(String.valueOf(person.id));
                option.setText(person.name + (person.sensor.isEmpty() ? " · sin sensor" : " · lleva " + person.sensor));
                option.setMinHeight(ui.dp(48)); option.setTextColor(INK);
                option.setOnCheckedChangeListener((button, checked) -> { if (checked) {
                    chosen[0] = person;
                    summary.setText("Asignar a " + person.name + (person.sensor.isEmpty() ? "." : ". Su sensor actual, " + person.sensor + ", quedará libre.")
                        + (registered != null && !registered.worker.isEmpty() ? " Este sensor dejará de estar asignado a " + registered.worker + "." : ""));
                }});
                people.addView(option);
                if (chosen[0] != null && chosen[0].id == person.id) option.setChecked(true);
            }
        };
        filter.run();
        search.addTextChangedListener(new android.text.TextWatcher() {
            // ----------------------------------------------------------------
            //
            // + t: Text, start: Z, count: N, after: Z
            //     -->
            //         beforeTextChanged() --x
            //
            // ----------------------------------------------------------------
            public void beforeTextChanged(CharSequence t, int start, int count, int after) {}
            // ----------------------------------------------------------------
            //
            // + t: Text, start: Z, before: Z, count: N
            //     -->
            //         onTextChanged() --x
            //
            // ----------------------------------------------------------------
            public void onTextChanged(CharSequence t, int start, int before, int count) { filter.run(); }
            // ----------------------------------------------------------------
            //
            // + t: Editable
            //     -->
            //         afterTextChanged() --x
            //
            // ----------------------------------------------------------------
            public void afterTextChanged(android.text.Editable t) {}
        });
        activity.bindDraft("assign:" + address, form);
        ScrollView scroll = new ScrollView(activity); scroll.addView(form);
        android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(activity).setTitle("Asignar sensor · " + team.campaign)
            .setView(scroll).setNegativeButton("Cancelar", null).setPositiveButton("Asignar", null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String value = name.getText().toString().trim();
            if (value.isEmpty()) { name.setError("Escribe un nombre para el sensor"); name.requestFocus(); return; }
            if (chosen[0] == null) { summary.setText("Elige un operador antes de asignar."); summary.announceForAccessibility(summary.getText()); return; }
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setEnabled(false);
            summary.setText("Asignando…");
            activity.assignOrb(registered, address, value, chosen[0], error -> {
                if (!dialog.isShowing()) return;
                dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                if (error == null) dialog.dismiss();
                else { summary.setText("No asignado: " + error + ". Revisa la selección o vuelve a intentarlo."); summary.announceForAccessibility(summary.getText()); }
            });
        }));
        dialog.show();
    }

    // ----------------------------------------------------------------
    //
    // + body: Vista
    //     -->
    //         services() <--
    //
    // ----------------------------------------------------------------
    public void services(LinearLayout body) {
        // Ayuda primero: lo que se busca al tocar «Ayuda y contacto».
        LinearLayout help = section(body, "¿Cómo funciona la app?", "Vuelve a ver la introducción: el mapa, tu cuenta, el sensor y los permisos.");
        ui.button(help, "Ver el tutorial de la app", activity::showTutorial);
        if (activity.noticesAvailable()) {
            LinearLayout contact = section(body, "¿Algo no funciona?", "Escribe un mensaje a tu admin o a tu equipo: lo verán en la web y en la app, y podréis seguir la conversación.");
            ui.button(contact, "Escribir un mensaje", () -> activity.go(Screen.NOTICES));
        } else {
            LinearLayout contact = section(body, "¿Tienes una pregunta?", "Escríbenos desde la web de AERIQ y el equipo de Código Norte te responde.");
            ui.button(contact, "Escribir a Código Norte", activity::contactSupport);
            ui.link(contact, "Privacidad y datos", () -> activity.go(Screen.PRIVACY));
        }
        // Después, la oferta para organizaciones (T52): se venden kits, no la app. La app es gratuita y el mapa no pide
        // cuenta; cada kit trae los sensor y las cuentas para el equipo. Los estudios son un servicio complementario.
        ui.label(body, "Kits para tu organización", 17, true, INK);
        ui.note(body, "La app es gratuita y el mapa no necesita cuenta. Cada kit trae los sensor y las cuentas de la app para tu equipo: "
            + "con ellas se mide, se gestiona el equipo y se consultan los informes.");
        service(body, "Kits para administraciones", "Sensores y cuentas para campañas municipales en parques, calles y zonas de interés.", "administracion");
        service(body, "Kits para empresas", "Un sensor y una cuenta para cada operario, con los datos privados de tu organización.", "empresa");
        ui.label(body, "Servicio complementario", 17, true, INK);
        service(body, "Estudios ambientales por encargo", "Para un estudio puntual: Código Norte pone los sensores, hace la campaña y entrega un informe. Sin comprar el kit.", "estudio");
        ui.note(body, "Los presupuestos se preparan al revisar las necesidades.");
    }

    // ----------------------------------------------------------------
    //
    // # effects: accede a la red
    // - body: Vista, title: Text, description: Text, kind: Text
    //     -->
    //         service() <--
    //
    // ----------------------------------------------------------------
    private void service(LinearLayout body, String title, String description, String kind) {
        LinearLayout card = section(body, title, description);
        ui.button(card, "Solicitar información", () -> activity.open(ApiRoutes.BASE + "solicitar.html?service=" + kind));
    }

    // ----------------------------------------------------------------
    //
    // - body: Vista, title: Text, description: Text
    //     -->
    //         section() <--
    //     <--
    // Vista
    //
    // ----------------------------------------------------------------
    private LinearLayout section(LinearLayout body, String title, String description) {
        LinearLayout card = ui.card(body);
        ui.label(card, title, 19, true, INK);
        ui.note(card, description);
        return card;
    }

}
