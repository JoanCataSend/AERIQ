package com.aeriq.app.ui;
/*
 * Fichero: DesignScreens.java
 * Autor: Codigo Norte
 * Descripción: Pantallas Aprende y Cuenta, y piezas visuales compartidas del diseño de la app.
 * Fecha: 2026-09-25
 * Copyright (c) 2026 Codigo Norte
 */
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.UnderlineSpan;
import android.view.Gravity;
import android.view.View;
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

public final class DesignScreens {
    private static final Locale ES = new Locale("es", "ES");
    private static final int FIELD = 0xfff1f4f3, PANEL_SOFT = 0xffe6efec, CHIP = 0xffeef1f0;
    private final MainActivity activity;
    private final Views ui;
    // ----------------------------------------------------------------
    //
    // + activity: MainActivity, ui: Views
    //     -->
    //         DesignScreens() -->
    //
    // ----------------------------------------------------------------
    public DesignScreens(MainActivity activity, Views ui) {
        this.activity = activity;
        this.ui = ui;
    }

    // ================================================================
    // BLOQUE · Piezas visuales compartidas
    // Este bloque: paneles, textos, fichas, chips, pestañas y selectores con el estilo de la app.
    // ================================================================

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
        panel.setPadding(ui.dp(Math.max(20, padding)), ui.dp(20), ui.dp(Math.max(20, padding)), ui.dp(20));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = ui.dp(16);
        body.addView(panel, params);
        return panel;
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // - parent: Vista, value: Text, size: N, bold: B, color: Z, top: Z
    //     -->
    //         text() -->
    //     <--
    // Vista
    //
    // ----------------------------------------------------------------
    private TextView text(LinearLayout parent, String value, int size, boolean bold, int color, int top) {
        TextView view = ui.text(value, size, bold, color);
        view.setPadding(0, ui.dp(top), 0, 0);
        parent.addView(view, new LinearLayout.LayoutParams(-1, -2));
        return view;
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // - icon: Z, size: N, background: Z, tint: Z
    //     -->
    //         tile() -->
    //     <--
    // Vista
    //
    // ----------------------------------------------------------------
    private ImageView tile(int icon, int size, int background, int tint) {
        ImageView image = ui.image(icon, size, size);
        int pad = Math.round(size * .26f);
        image.setPadding(ui.dp(pad), ui.dp(pad), ui.dp(pad), ui.dp(pad));
        image.setBackground(ui.shape(background, size / 2, 0));
        image.setColorFilter(tint);
        return image;
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // -
    //         divider() -->
    //     <--
    // Vista
    //
    // ----------------------------------------------------------------
    private View divider() {
        View line = new View(activity);
        line.setBackgroundColor(LINE);
        return line;
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // - parent: Vista, top: Z, bottom: Z
    //     -->
    //         addDivider() -->
    //
    // ----------------------------------------------------------------
    private void addDivider(LinearLayout parent, int top, int bottom) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, ui.dp(1));
        params.setMargins(0, ui.dp(top), 0, ui.dp(bottom));
        parent.addView(divider(), params);
    }

    // ----------------------------------------------------------------
    //
    // - view: Vista, color: Z
    //     -->
    //         statusDot() <--
    //
    // ----------------------------------------------------------------
    /** Punto de estado dibujado (no un carácter): color 0 lo quita. */
    private void statusDot(TextView view, int color) {
        if (color == 0) { view.setCompoundDrawablesRelative(null, null, null, null); return; }
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(color);
        dot.setSize(ui.dp(8), ui.dp(8));
        dot.setBounds(0, 0, ui.dp(8), ui.dp(8));
        view.setCompoundDrawablesRelative(dot, null, null, null);
        view.setCompoundDrawablePadding(ui.dp(6));
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // - label: Text, background: Z, color: Z
    //     -->
    //         chip() -->
    //     <--
    // Vista
    //
    // ----------------------------------------------------------------
    private TextView chip(String label, int background, int color) {
        TextView chip = ui.text(label, 13, true, color);
        chip.setPadding(ui.dp(12), ui.dp(5), ui.dp(12), ui.dp(5));
        chip.setBackground(ui.shape(background, 16, 0));
        return chip;
    }

    // ----------------------------------------------------------------
    //
    // - value: Text
    //     -->
    //         underline() --x
    //     <--
    // Text
    //
    // ----------------------------------------------------------------
    private CharSequence underline(String value) {
        SpannableString text = new SpannableString(value);
        text.setSpan(new UnderlineSpan(), 0, value.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return text;
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // - body: Vista, labels: [ Text ], initial: Z, selected: IntConsumer
    //     -->
    //         tabs() -->
    //     <--
    // [ Vista ]
    //
    // ----------------------------------------------------------------
    private TextView[] tabs(LinearLayout body, String[] labels, int initial, java.util.function.IntConsumer selected) {
        LinearLayout strip = ui.row();
        strip.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
        strip.setBackground(ui.shape(SOFT, 28, 0));
        TextView[] items = new TextView[labels.length];
        for (int i = 0; i < labels.length; i++) {
            final int option = i;
            TextView item = ui.text(labels[i], 14, true, MUTED);
            item.setGravity(Gravity.CENTER);
            item.setMinHeight(ui.dp(48));
            item.setPadding(ui.dp(4), ui.dp(10), ui.dp(4), ui.dp(10));
            items[i] = item;
            strip.addView(item, new LinearLayout.LayoutParams(0, -2, 1));
            item.setOnClickListener(view -> {
                select(items, option);
                selected.accept(option);
            });
        }
        select(items, initial);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = ui.dp(16);
        body.addView(strip, params);
        return items;
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // - items: [ Vista ], active: Z
    //     -->
    //         select() -->
    //
    // ----------------------------------------------------------------
    private void select(TextView[] items, int active) {
        for (int i = 0; i < items.length; i++) {
            items[i].setSelected(i == active);
            items[i].setTextColor(i == active ? INK : MUTED);
            items[i].setBackground(i == active ? ui.shape(WHITE, 24, 0) : null);
            items[i].setElevation(i == active ? ui.dp(1) : 0);
        }
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // - parent: Vista, icon: Z, tint: Z, background: Z, title: Text, title_color: Z, subtitle: Text, trailing: Vista
    //     -->
    //         menuRow() -->
    //     <--
    // Vista
    //
    // ----------------------------------------------------------------
    private LinearLayout menuRow(LinearLayout parent, int icon, int tint, int background, String title, int titleColor,
                                 String subtitle, View trailing, Runnable click) {
        LinearLayout row = ui.row();
        row.setPadding(0, ui.dp(16), 0, ui.dp(16));
        row.addView(tile(icon, 40, background, tint), new LinearLayout.LayoutParams(ui.dp(40), ui.dp(40)));
        LinearLayout texts = ui.column();
        texts.setPadding(ui.dp(14), 0, ui.dp(8), 0);
        texts.addView(ui.text(title, 16, true, titleColor));
        if (subtitle != null) {
            TextView sub = ui.text(subtitle, 12, false, MUTED);
            sub.setPadding(0, ui.dp(2), 0, 0);
            texts.addView(sub);
        }
        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
        if (trailing != null) row.addView(trailing);
        if (click != null) {
            row.setOnClickListener(view -> click.run());
            row.setContentDescription(title);
        }
        parent.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return row;
    }

    // ----------------------------------------------------------------
    //
    // -
    //         chevron() <--
    //     <--
    // Vista
    //
    // ----------------------------------------------------------------
    private ImageView chevron() {
        ImageView image = ui.image(R.drawable.ic_chevron, 18, 18);
        image.setColorFilter(MUTED);
        image.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(18), ui.dp(18)));
        return image;
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // - body: Vista, title: Text, subtitle: Text
    //     -->
    //         darkPromo() -->
    //     <--
    // Vista
    //
    // ----------------------------------------------------------------
    private LinearLayout darkPromo(LinearLayout body, String title, String subtitle, Runnable click) {
        LinearLayout card = ui.row();
        card.setBackground(ui.shape(GREEN, 28, 0));
        card.setPadding(ui.dp(14), ui.dp(16), ui.dp(18), ui.dp(16));
        card.addView(tile(R.drawable.ic_scale, 40, 0xff36403c, WHITE), new LinearLayout.LayoutParams(ui.dp(40), ui.dp(40)));
        LinearLayout texts = ui.column();
        texts.setPadding(ui.dp(14), 0, ui.dp(8), 0);
        texts.addView(ui.text(title, 15, true, WHITE));
        TextView sub = ui.text(subtitle, 13, false, 0xffb7c2be);
        sub.setPadding(0, ui.dp(3), 0, 0);
        texts.addView(sub);
        card.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
        ImageView arrow = ui.image(R.drawable.ic_chevron, 18, 18);
        arrow.setColorFilter(WHITE);
        card.addView(arrow, new LinearLayout.LayoutParams(ui.dp(18), ui.dp(18)));
        card.setOnClickListener(view -> click.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = ui.dp(16);
        body.addView(card, params);
        return card;
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // - body: Vista, value: Text
    //     -->
    //         footer() -->
    //
    // ----------------------------------------------------------------
    private void footer(LinearLayout body, String value) {
        TextView note = ui.text(value, 12, false, MUTED);
        note.setGravity(Gravity.CENTER);
        note.setPadding(ui.dp(8), ui.dp(4), ui.dp(8), ui.dp(8));
        body.addView(note, new LinearLayout.LayoutParams(-1, -2));
    }

    // ================================================================
    // BLOQUE · Aprende
    // Este bloque: pantalla educativa sobre el ozono, el sensor y cómo medir.
    // ================================================================

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // + body: Vista
    //     -->
    //         learn() -->
    //
    // ----------------------------------------------------------------
    public void learn(LinearLayout body) {
        LinearLayout hero = panel(body, 20);
        LinearLayout heroHeading = ui.row();
        ImageView air = tile(R.drawable.ic_air, 44, SOFT, GREEN);
        LinearLayout.LayoutParams airParams = new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44));
        airParams.rightMargin = ui.dp(14);
        heroHeading.addView(air, airParams);
        TextView title = ui.text("Un aire limpio empieza por conocerlo.", 22, true, INK);
        heroHeading.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        hero.addView(heroHeading, new LinearLayout.LayoutParams(-1, -2));
        text(hero, "Qué contamina, cómo afecta a tu salud y qué dice la normativa.", 14, false, MUTED, 14);
        // HU33: el tutorial de la primera vez se puede volver a ver aquí.
        Button again = ui.action("Ver el tutorial de la app", WHITE, GREEN, 26, activity::showTutorial);
        again.setContentDescription("Volver a ver el tutorial de la app");
        ui.add(body, again);

        LinearLayout[] anchors = new LinearLayout[3];
        tabs(body, new String[]{"Ozono", "Salud", "Normativa"}, 0, index -> {
            LinearLayout target = anchors[index];
            if (target != null && body.getParent() instanceof ScrollView)
                ((ScrollView) body.getParent()).smoothScrollTo(0, target.getTop() - ui.dp(12));
        });

        anchors[0] = infoCard(body, R.drawable.ic_air, "¿Qué es el ozono troposférico?",
            "Es un gas que se forma cerca del suelo cuando la luz del sol reacciona con contaminantes del tráfico "
                + "y la industria. Sube en las horas centrales del día y en verano.", null);
        anchors[1] = infoCard(body, R.drawable.ic_heart, "Efectos en la salud", null, new String[]{
            "Irritación de ojos, nariz y garganta", "Tos y dificultad para respirar",
            "Puede empeorar el asma y otras enfermedades respiratorias"});
        infoCard(body, R.drawable.ic_shield, "Cómo protegerte", null, new String[]{
            "Consulta el mapa antes de hacer deporte al aire libre",
            "Evita el ejercicio intenso en las horas de más sol",
            "Cuando el nivel sea alto, elige zonas verdes y primeras o últimas horas"});
        anchors[2] = infoCard(body, R.drawable.ic_scale, "Normativa",
            "La Directiva europea 2008/50/CE fija umbrales de información y de alerta para el ozono. "
                + "Consulta los valores vigentes en las fuentes oficiales.", null);
        TextView law = ui.text("", 14, true, GREEN);
        law.setText(underline("Ver la normativa en la web"));
        law.setPadding(0, ui.dp(10), 0, 0);
        law.setOnClickListener(view -> activity.open("https://eur-lex.europa.eu/legal-content/ES/TXT/?uri=CELEX:32008L0050"));
        anchors[2].addView(law);

        LinearLayout others = panel(body, 18);
        text(others, "Otros contaminantes", 18, true, INK, 0);
        text(others, "Información educativa. El sensor AERIQ no mide todos estos gases. Revisión editorial: 6 de diciembre de 2026.", 13, false, MUTED, 8);
        String[][] rows = {
            {"Ozono (O₃)", "Lo mide tu sensor", "Gas oxidante que se forma con la luz del sol. Es el contaminante que mide el sensor."},
            {"Dióxido de nitrógeno (NO₂)", "Procede sobre todo del tráfico", "Lo emiten los motores de combustión. Irrita las vías respiratorias y ayuda a formar ozono."},
            {"Partículas (PM10 y PM2,5)", "Se pueden inhalar en profundidad", "Polvo y hollín microscópicos. Las PM2,5 llegan hasta los pulmones y la sangre."},
            {"Monóxido de carbono (CO)", "Combustión incompleta", "Gas sin olor que reduce el transporte de oxígeno en la sangre."}};
        for (int i = 0; i < rows.length; i++) {
            String[] row = rows[i];
            LinearLayout line = ui.row();
            line.setPadding(0, ui.dp(12), 0, ui.dp(12));
            LinearLayout texts = ui.column();
            texts.addView(ui.text(row[0], 15, true, INK));
            TextView sub = ui.text(row[1], 13, false, MUTED);
            sub.setPadding(0, ui.dp(2), 0, 0);
            texts.addView(sub);
            line.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
            line.addView(chevron());
            line.setOnClickListener(view -> new android.app.AlertDialog.Builder(activity)
                .setTitle(row[0]).setMessage(row[2]).setPositiveButton("Cerrar", null).show());
            others.addView(line, new LinearLayout.LayoutParams(-1, -2));
            if (i < rows.length - 1) addDivider(others, 0, 0);
        }
        footer(body, "AERIQ mide ozono (O₃). Sus mediciones son complementarias y no sustituyen a las estaciones "
            + "oficiales ni constituyen un diagnóstico de exposición personal.");
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // - body: Vista, icon: Z, title: Text, description: Text, bullets: [ Text ]
    //     -->
    //         infoCard() -->
    //     <--
    // Vista
    //
    // ----------------------------------------------------------------
    private LinearLayout infoCard(LinearLayout body, int icon, String title, String description, String[] bullets) {
        LinearLayout card = panel(body, 18);
        LinearLayout head = ui.row();
        head.addView(tile(icon, 38, PANEL_SOFT, GREEN), new LinearLayout.LayoutParams(ui.dp(38), ui.dp(38)));
        TextView heading = ui.text(title, 18, true, INK);
        ui.heading(heading);
        heading.setPadding(ui.dp(12), 0, 0, 0);
        head.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
        card.addView(head, new LinearLayout.LayoutParams(-1, -2));
        if (description != null) {
            TextView text = text(card, description, 14, false, MUTED, 12);
            text.setLineSpacing(ui.dp(3), 1);
        }
        if (bullets != null) for (String bullet : bullets) {
            LinearLayout line = ui.row();
            line.setGravity(Gravity.TOP);
            line.setPadding(0, ui.dp(10), 0, 0);
            View dot = new View(activity);
            GradientDrawable shape = new GradientDrawable();
            shape.setShape(GradientDrawable.OVAL);
            shape.setColor(GREEN);
            dot.setBackground(shape);
            LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(ui.dp(6), ui.dp(6));
            dotParams.topMargin = ui.dp(7);
            dotParams.rightMargin = ui.dp(12);
            line.addView(dot, dotParams);
            line.addView(ui.text(bullet, 14, false, INK), new LinearLayout.LayoutParams(0, -2, 1));
            card.addView(line, new LinearLayout.LayoutParams(-1, -2));
        }
        return card;
    }

    // ================================================================
    // BLOQUE · Historial
    // Este bloque: mediciones guardadas por día, con leyenda y estadísticas.
    // ================================================================

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // + body: Vista, history: [ StoredReading ], status: Text, sensor: OrbAssignment
    //     -->
    //         history() -->
    //
    // ----------------------------------------------------------------
    public void history(LinearLayout body, List<StoredReading> history, String status, OrbAssignment sensor) {
        double medium = sensor == null ? 60 : sensor.medium, high = sensor == null ? 100 : sensor.high;
        List<StoredReading> ozone = new ArrayList<>();
        for (StoredReading reading : history) {
            if (reading.type != 14) continue;
            if (sensor != null && reading.deviceId != sensor.id) continue;
            ozone.add(reading);
        }
        LinearLayout content = ui.column();
        int selectedPeriod = activity.screenState().map.getInt("historyPeriod", 0);
        tabs(body, new String[]{"Día", "Semana", "Mes", "Año"}, selectedPeriod,
            index -> { activity.screenState().map.putInt("historyPeriod", index); showHistory(content, ozone, index, medium, high, status); });
        body.addView(content, new LinearLayout.LayoutParams(-1, -2));
        showHistory(content, ozone, selectedPeriod, medium, high, status);
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // - content: Vista, all: [ StoredReading ], period: Z, medium: R, high: R, status: Text
    //     -->
    //         showHistory() -->
    //
    // ----------------------------------------------------------------
    private void showHistory(LinearLayout content, List<StoredReading> all, int period, double medium, double high, String status) {
        content.removeAllViews();
        long now = System.currentTimeMillis();
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(Quality.startOfToday());
        int slots;
        long[] starts;
        String[] labels;
        String header;
        String averageLabel;
        switch (period) {
            case 1: {
                slots = 7;
                calendar.add(Calendar.DAY_OF_YEAR, -6);
                starts = new long[slots + 1];
                String[] days = {"D", "L", "M", "X", "J", "V", "S"};
                labels = new String[slots];
                for (int i = 0; i <= slots; i++) {
                    starts[i] = calendar.getTimeInMillis();
                    if (i < slots) labels[i] = days[calendar.get(Calendar.DAY_OF_WEEK) - 1];
                    calendar.add(Calendar.DAY_OF_YEAR, 1);
                }
                header = "Últimos 7 días";
                averageLabel = "Media de la semana: ";
                break;
            }
            case 2: {
                slots = 30;
                calendar.add(Calendar.DAY_OF_YEAR, -29);
                starts = new long[slots + 1];
                List<String> marks = new ArrayList<>();
                for (int i = 0; i <= slots; i++) {
                    starts[i] = calendar.getTimeInMillis();
                    if (i < slots && i % 7 == 0 || i == slots - 1)
                        marks.add(new SimpleDateFormat("d/M", ES).format(new Date(starts[i])));
                    calendar.add(Calendar.DAY_OF_YEAR, 1);
                }
                labels = marks.toArray(new String[0]);
                header = "Últimos 30 días";
                averageLabel = "Media del mes: ";
                break;
            }
            case 3: {
                slots = 12;
                calendar.set(Calendar.DAY_OF_MONTH, 1);
                calendar.add(Calendar.MONTH, -11);
                starts = new long[slots + 1];
                String[] months = {"E", "F", "M", "A", "M", "J", "J", "A", "S", "O", "N", "D"};
                labels = new String[slots];
                for (int i = 0; i <= slots; i++) {
                    starts[i] = calendar.getTimeInMillis();
                    if (i < slots) labels[i] = months[calendar.get(Calendar.MONTH)];
                    calendar.add(Calendar.MONTH, 1);
                }
                header = "Últimos 12 meses";
                averageLabel = "Media del año: ";
                break;
            }
            default: {
                slots = 24;
                starts = new long[slots + 1];
                for (int i = 0; i <= slots; i++) {
                    starts[i] = calendar.getTimeInMillis();
                    calendar.add(Calendar.HOUR_OF_DAY, 1);
                }
                labels = new String[]{"00", "06", "12", "18", "24"};
                header = "Hoy, " + new SimpleDateFormat("d 'de' MMMM", ES).format(new Date(now));
                averageLabel = "Media del día: ";
            }
        }
        double[] sum = new double[slots];
        int[] count = new int[slots];
        List<StoredReading> rows = new ArrayList<>();
        StoredReading latest = null;
        long latestAt = 0;
        double total = 0, min = Double.MAX_VALUE, max = -Double.MAX_VALUE;
        for (StoredReading reading : all) {
            long time = Quality.utc(reading.date);
            if (time < starts[0] || time >= starts[slots]) continue;
            int slot = 0;
            while (slot < slots - 1 && time >= starts[slot + 1]) slot++;
            sum[slot] += reading.value;
            count[slot]++;
            rows.add(reading);
            total += reading.value;
            min = Math.min(min, reading.value);
            max = Math.max(max, reading.value);
            if (time >= latestAt) { latestAt = time; latest = reading; }
        }
        rows.sort(Comparator.comparing(reading -> reading.date));
        Double[] values = new Double[slots];
        boolean[] future = new boolean[slots];
        boolean[] levels = new boolean[3];
        for (int i = 0; i < slots; i++) {
            future[i] = starts[i] > now;
            if (count[i] > 0) {
                values[i] = sum[i] / count[i];
                levels[Quality.level(values[i], medium, high)] = true;
            }
        }
        String unit = latest == null ? "ppb" : latest.unit;

        LinearLayout card = panel(content, 20);
        text(card, header, 14, false, MUTED, 0);
        LinearLayout valueRow = ui.row();
        valueRow.setGravity(Gravity.BOTTOM);
        valueRow.setPadding(0, ui.dp(16), 0, 0);
        TextView label = ui.text("O₃", 22, true, INK);
        label.setPadding(0, 0, ui.dp(8), ui.dp(6));
        valueRow.addView(label);
        TextView value = ui.text(latest == null ? "—" : Quality.number(latest.value), 48, true, INK);
        value.setLetterSpacing(0);
        value.setIncludeFontPadding(false);
        valueRow.addView(value);
        TextView unitView = ui.text(unit, 13, false, MUTED);
        unitView.setPadding(ui.dp(4), 0, 0, ui.dp(6));
        valueRow.addView(unitView);
        card.addView(valueRow, new LinearLayout.LayoutParams(-1, -2));
        text(card, averageLabel + (rows.isEmpty() ? "—" : Quality.number(total / rows.size()) + " " + unit), 14, false, MUTED, 14);
        SensorWidgets.HistoryBars bars = new SensorWidgets.HistoryBars(activity);
        bars.set(values, future, labels, medium, high);
        LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(-1, ui.dp(170));
        barParams.topMargin = ui.dp(16);
        card.addView(bars, barParams);
        ui.link(card, "Consultar valores en una lista", () -> {
            java.util.List<String> valuesList = new ArrayList<>();
            for (StoredReading row : rows) valuesList.add(Quality.when(Quality.utc(row.date)) + " · " + Quality.number(row.value)
                + " " + row.unit + "\n" + row.device + " · " + row.campaign + " · " + row.zone);
            AccessibleData.show(activity, "Valores disponibles del periodo", valuesList);
        });
        text(card, "Muestra disponible: " + rows.size() + " observaciones. " + status
            + ". Las estadísticas describen esta muestra, no garantizan cobertura continua del periodo.", 13, false, MUTED, 10);
        LinearLayout legend = ui.row();
        legend.setPadding(0, ui.dp(12), 0, 0);
        if (!levels[0] && !levels[1] && !levels[2]) { levels[0] = true; levels[1] = true; }
        String[] names = {"Bajo", "Moderado", "Alto"};
        for (int i = 0; i < 3; i++) if (levels[i]) legend.addView(legendItem(names[i], Quality.color(i)));
        card.addView(legend, new LinearLayout.LayoutParams(-1, -2));
        if (rows.isEmpty()) text(card, all.isEmpty() ? status : "No hay mediciones en este periodo.", 13, false, MUTED, 10);

        LinearLayout first = ui.row(), second = ui.row();
        statTile(first, "Máximo", rows.isEmpty() ? "—" : Quality.number(max) + " " + unit, true);
        statTile(first, "Mínimo", rows.isEmpty() ? "—" : Quality.number(min) + " " + unit, false);
        statTile(second, "Media", rows.isEmpty() ? "—" : Quality.number(total / rows.size()) + " " + unit, true);
        statTile(second, "Mediciones", Integer.toString(rows.size()), false);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
        rowParams.bottomMargin = ui.dp(12);
        content.addView(first, rowParams);
        content.addView(second, new LinearLayout.LayoutParams(rowParams));

        // Sin exportación: en la web el operador consulta sus lecturas pero no las descarga; exporta el admin de campaña.
        darkPromo(content, "Compara tu zona con el resto de la red", "Media, mínimo y máximo de ozono de dos zonas",
            () -> activity.go(Screen.COMPARE));
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // - name: Text, color: Z
    //     -->
    //         legendItem() -->
    //     <--
    // Vista
    //
    // ----------------------------------------------------------------
    private View legendItem(String name, int color) {
        LinearLayout item = ui.row();
        item.setPadding(0, 0, ui.dp(16), 0);
        View dot = new View(activity);
        GradientDrawable shape = new GradientDrawable();
        shape.setShape(GradientDrawable.OVAL);
        shape.setColor(color);
        dot.setBackground(shape);
        item.addView(dot, new LinearLayout.LayoutParams(ui.dp(8), ui.dp(8)));
        TextView label = ui.text(name, 13, false, MUTED);
        label.setPadding(ui.dp(6), 0, 0, 0);
        item.addView(label);
        return item;
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // - row: Vista, label: Text, value: Text, gap: B
    //     -->
    //         statTile() -->
    //
    // ----------------------------------------------------------------
    private void statTile(LinearLayout row, String label, String value, boolean gap) {
        LinearLayout tile = ui.column();
        tile.setBackground(ui.shape(SOFT, 24, 0));
        tile.setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(14));
        tile.addView(ui.text(label, 13, false, MUTED));
        TextView number = ui.text(value, 19, true, INK);
        number.setPadding(0, ui.dp(4), 0, 0);
        tile.addView(number);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
        if (gap) params.rightMargin = ui.dp(10);
        row.addView(tile, params);
    }

    // ================================================================
    // BLOQUE · Detalles del sensor
    // Este bloque: hoja con el estado y los ajustes de medición en segundo plano.
    // ================================================================

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // +
    //         backgroundSheet() -->
    //
    // Aviso de que el ahorro de batería del móvil puede cortar la medición en segundo plano y.
    //
    // ----------------------------------------------------------------
    public void backgroundSheet() {
        AppSheet sheet = new AppSheet(activity, ui, "Medir con el móvil bloqueado",
            "El ahorro de batería puede cortar la medición");
        sheet.section("Qué pasa");
        text(sheet.content, "AERIQ puede medir en segundo plano mientras el servicio esté activo, con una notificación fija. Android puede interrumpirlo. Algunos móviles "
            + "(Xiaomi, Huawei, Samsung…) cierran las apps en segundo plano para ahorrar batería y la medición se cortaría.",
            14, false, MUTED, 4);
        sheet.section("Qué hacer");
        text(sheet.content, "Pulsa «Abrir ajustes» y permite que AERIQ funcione sin restricciones de batería. "
            + "Si tu móvil tiene su propio gestor de batería, busca AERIQ ahí y elige «Sin restricciones».",
            14, false, MUTED, 4);
        sheet.primary("Abrir ajustes", activity::openBackgroundSettings);
        sheet.secondary("Ahora no", null);
        sheet.show();
    }

    /**
     * Detalles del sensor para el operador: solo consulta. El nombre del sensor, su campaña y si se publica los
     * gestiona el admin de campaña en el panel web; el envío y la posición van siempre. Reconectar sí se ofrece.
     */
    // ----------------------------------------------------------------
    //
    // # effects: usa el Bluetooth, modifica la interfaz
    // + body: Vista, ble: AeriqBleController, sensor: OrbAssignment, location_allowed: B, background_allowed: B
    //     -->
    //         details() -->
    //
    // ----------------------------------------------------------------
    public void details(LinearLayout body, AeriqBleController ble, OrbAssignment sensor, boolean locationAllowed,
                        boolean backgroundAllowed) {
        LinearLayout state = panel(body, 18);
        LinearLayout head = ui.row();
        head.addView(ui.text("Estado del sensor", 18, true, INK), new LinearLayout.LayoutParams(0, -2, 1));
        TextView connected = chip("Conectado", PANEL_SOFT, GREEN);
        statusDot(connected, GREEN);
        head.addView(connected);
        state.addView(head, new LinearLayout.LayoutParams(-1, -2));
        TextView connection = infoRow(state, "Conexión", "Bluetooth LE", true);
        TextView signal = infoRow(state, "Señal", "—", true);
        TextView sync = infoRow(state, "Última lectura", "—", true);
        infoRow(state, "Sensor", "SPEC O₃", false);

        LinearLayout assignment = panel(body, 18);
        text(assignment, "Tu asignación", 18, true, INK, 0);
        infoRow(assignment, "sensor", sensor == null ? "Sin sensor asignado" : activity.sensorName(sensor), true);
        infoRow(assignment, "Campaña", sensor == null ? "—" : sensor.campaign, false);
        text(assignment, "El nombre del sensor, su campaña y si sale en el mapa público los gestiona el admin de tu campaña "
            + "desde el panel web.", 13, false, MUTED, 10);

        LinearLayout capture = panel(body, 18);
        text(capture, "Envío y ubicación", 18, true, INK, 0);
        text(capture, "Mientras mides, cada lectura del sensor se envía sola a tu campaña con su posición y hora, "
            + "mientras la captura y el servicio estén activos. Android puede interrumpirlos. Sin conexión se guarda en el móvil y se envía "
            + "al volver la cobertura. Sin ubicación la lectura se guarda, pero no puede salir en el mapa.", 14, false, MUTED, 8);
        infoRow(capture, "Permiso de ubicación", locationAllowed ? "Permitido" : "Falta", false);
        infoRow(capture, "Posición disponible", activity.locationStatus(), false);
        if (!locationAllowed) {
            LinearLayout allow = wideButton(R.drawable.aeriq_location, "Permitir ubicación", WHITE, GREEN, 0);
            allow.setOnClickListener(view -> activity.requestCaptureLocation());
            LinearLayout.LayoutParams allowParams = new LinearLayout.LayoutParams(-1, ui.dp(52));
            allowParams.topMargin = ui.dp(8);
            capture.addView(allow, allowParams);
        }
        infoRow(capture, "Segundo plano", backgroundAllowed ? "Sin restricciones" : "Limitado por ahorro de batería", false);
        if (!backgroundAllowed) {
            LinearLayout unrestricted = wideButton(R.drawable.ic_battery, "Permitir en segundo plano", INK, WHITE, 0xffd5dcd9);
            unrestricted.setOnClickListener(view -> activity.openBackgroundSettings());
            LinearLayout.LayoutParams unrestrictedParams = new LinearLayout.LayoutParams(-1, ui.dp(52));
            unrestrictedParams.topMargin = ui.dp(8);
            capture.addView(unrestricted, unrestrictedParams);
        }

        if (sensor != null && sensor.address != null && !sensor.address.isEmpty()) {
            LinearLayout find = wideButton(R.drawable.ic_volume, "Encontrar el sensor", WHITE, GREEN, 0);
            TextView findLabel = null;
            for (int i = 0; i < find.getChildCount(); i++)
                if (find.getChildAt(i) instanceof TextView) findLabel = (TextView) find.getChildAt(i);
            TextView label = findLabel;
            find.setContentDescription("Encontrar el sensor: lo hace pitar 6 segundos");
            find.setOnClickListener(view -> activity.beepSensor(sensor.address, label));
            LinearLayout.LayoutParams findParams = new LinearLayout.LayoutParams(-1, ui.dp(54));
            findParams.bottomMargin = ui.dp(12);
            body.addView(find, findParams);
        }
        LinearLayout reconnect = wideButton(R.drawable.ic_refresh, "Reconectar sensor", INK, WHITE, 0xffd5dcd9);
        reconnect.setOnClickListener(view -> activity.reconnectSensor());
        LinearLayout.LayoutParams reconnectParams = new LinearLayout.LayoutParams(-1, ui.dp(54));
        reconnectParams.bottomMargin = ui.dp(12);
        body.addView(reconnect, reconnectParams);
        footer(body, "Si no sabes dónde está el sensor, pulsa Encontrar el sensor y pitará 6 segundos. Si no aparece, acércalo al móvil, comprueba que el Bluetooth está activado y pulsa Reconectar.");

        activity.updateLive(() -> {
            long age = System.currentTimeMillis() - ble.lastAdvertisementAt;
            boolean live = sensor != null && ble.lastAdvertisementAt > 0 && age <= 15_000;
            connected.setText(live ? "Conectado" : sensor == null ? "Sin sensor" : "Sin conexión");
            connected.setTextColor(live ? GREEN : MUTED);
            statusDot(connected, sensor == null ? 0 : live ? GREEN : MUTED);
            connected.setBackground(ui.shape(live ? PANEL_SOFT : CHIP, 16, 0));
            connection.setText(ble.bluetoothEnabled() ? "Bluetooth LE" : "Bluetooth desactivado");
            Integer rssi = null;
            if (sensor != null) for (AeriqBleController.FoundDevice device : ble.devices())
                if (device.address.equalsIgnoreCase(sensor.address)) rssi = device.rssi;
            signal.setText(rssi == null || !live ? "—" : rssi >= -65 ? "Fuerte" : rssi >= -80 ? "Media" : "Débil");
            sync.setText(sensor == null || ble.lastAdvertisementAt <= 0 ? "—" : "Hace " + Quality.ago(age));
        });
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // - parent: Vista, label: Text, value: Text, line: B
    //     -->
    //         infoRow() -->
    //     <--
    // Vista
    //
    // ----------------------------------------------------------------
    private TextView infoRow(LinearLayout parent, String label, String value, boolean line) {
        LinearLayout row = ui.row();
        boolean stacked = activity.getResources().getConfiguration().fontScale >= 1.5f;
        if (stacked) row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, ui.dp(16), 0, ui.dp(16));
        row.addView(ui.text(label, 14, false, MUTED), new LinearLayout.LayoutParams(stacked ? -1 : 0, -2, stacked ? 0 : 1));
        TextView view = ui.text(value, 14, true, INK);
        row.addView(view);
        parent.addView(row, new LinearLayout.LayoutParams(-1, -2));
        if (line) parent.addView(divider(), new LinearLayout.LayoutParams(-1, ui.dp(1)));
        return view;
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // - icon: Z, label: Text, color: Z, background: Z, border: Z
    //     -->
    //         wideButton() -->
    //     <--
    // Vista
    //
    // ----------------------------------------------------------------
    private LinearLayout wideButton(int icon, String label, int color, int background, int border) {
        LinearLayout button = ui.row();
        button.setGravity(Gravity.CENTER);
        button.setBackground(ui.shape(background, 28, border));
        button.setMinimumHeight(ui.dp(54));
        ImageView image = ui.image(icon, 22, 22);
        image.setColorFilter(color);
        button.addView(image, new LinearLayout.LayoutParams(ui.dp(22), ui.dp(22)));
        TextView text = ui.text(label, 16, true, color);
        text.setPadding(ui.dp(10), 0, 0, 0);
        button.addView(text);
        button.setContentDescription(label);
        return button;
    }

    // ================================================================
    // BLOQUE · Comparar zonas
    // Este bloque: compara el ozono medido en dos zonas o periodos.
    // ================================================================

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz, usa otros hilos o temporizadores
    // + body: Vista, worker: ExecutorService
    //     -->
    //         compare() -->
    //
    // ----------------------------------------------------------------
    public void compare(LinearLayout body, ExecutorService worker) {
        // T73: media, mínimo y máximo del servidor (todas las lecturas del periodo, como en la web). El admin de
        // campaña ve también su campaña, publicada o no; los demás, las zonas publicadas de la red.
        ui.note(body, "Compara dos zonas con la misma unidad. Las cifras describen las lecturas disponibles, no exposición personal ni cobertura continua.");
        LinearLayout results = ui.column();
        android.os.Bundle state = activity.screenState().map;
        int[] period = {Math.max(0, Math.min(2, state.getInt("compare_period", 1)))};
        boolean[] simulated = {state.getBoolean("compare_simulated", false)};
        ZoneComparison[] cache = {null};
        String[] selected = {state.getString("compare_a", ""), state.getString("compare_b", "")};
        TextView status = ui.text("Consultando mediciones…", 14, false, MUTED);
        ui.add(body, status);
        LinearLayout selectors = ui.column();
        Spinner[] spinners = new Spinner[2];
        List<ZoneComparison.Zone> shown = new ArrayList<>();
        Runnable render = () -> {
            results.removeAllViews();
            if (cache[0] == null) return;
            ZoneComparison.Zone a = null, b = null;
            for (ZoneComparison.Zone zone : shown) { if (zone.id.equals(selected[0])) a = zone; if (zone.id.equals(selected[1])) b = zone; }
            if (shown.isEmpty()) {
                LinearLayout empty = panel(results, 18);
                text(empty, "Sin zonas que comparar", 19, true, INK, 0);
                text(empty, "No hay mediciones " + (simulated[0] ? "simuladas" : "reales") + " de ozono en este periodo. Prueba con un periodo más largo.", 14, false, MUTED, 8);
                return;
            }
            if (a == null || b == null) { ui.note(results, "Elige dos zonas para ver su comparación."); return; }
            if (a.id.equals(b.id)) { ui.note(results, "Selecciona dos zonas diferentes."); return; }
            if (!a.unit.equals(b.unit)) { ui.note(results, "Las unidades no son compatibles. Elige zonas con la misma unidad."); return; }
            renderCompare(results, cache[0], a, b, period[0]);
        };
        Runnable fillSelectors = () -> {
            shown.clear();
            if (cache[0] != null) shown.addAll(cache[0].of(simulated[0]));
            boolean hasA = false, hasB = false;
            for (ZoneComparison.Zone zone : shown) { hasA |= zone.id.equals(selected[0]); hasB |= zone.id.equals(selected[1]); }
            // Por defecto: tu campaña (si la hay) y la zona con más datos.
            if (!hasA) { selected[0] = ""; for (ZoneComparison.Zone zone : shown) if (zone.own) { selected[0] = zone.id; break; } if (selected[0].isEmpty() && !shown.isEmpty()) selected[0] = shown.get(0).id; }
            if (!hasB || selected[1].equals(selected[0])) { selected[1] = ""; for (ZoneComparison.Zone zone : shown) if (!zone.id.equals(selected[0])) { selected[1] = zone.id; break; } }
            List<String> options = new ArrayList<>(); options.add("Selecciona una zona");
            for (ZoneComparison.Zone zone : shown) options.add(zone.label + (zone.enough ? "" : " · pocos datos"));
            for (int i = 0; i < 2; i++) {
                int index = 0;
                for (int k = 0; k < shown.size(); k++) if (shown.get(k).id.equals(selected[i])) index = k + 1;
                spinners[i].setAdapter(new ArrayAdapter<String>(activity, android.R.layout.simple_spinner_dropdown_item, options));
                spinners[i].setSelection(index, false);
                spinners[i].setEnabled(!shown.isEmpty());
            }
            render.run();
        };
        Runnable[] load = {null};
        tabs(body, new String[]{"24 h", "7 días", "30 días"}, period[0], index -> {
            period[0] = index; state.putInt("compare_period", index); load[0].run();
        });
        tabs(body, new String[]{"Datos reales", "Simulados"}, simulated[0] ? 1 : 0, index -> {
            simulated[0] = index == 1; state.putBoolean("compare_simulated", simulated[0]); fillSelectors.run();
        });
        ui.add(body, selectors);
        for (int i = 0; i < 2; i++) {
            final int index = i;
            ui.label(selectors, i == 0 ? "Primera zona" : "Segunda zona", 14, true, INK);
            Spinner spinner = new Spinner(activity);
            spinner.setMinimumHeight(ui.dp(48));
            spinner.setContentDescription(i == 0 ? "Primera zona a comparar" : "Segunda zona a comparar");
            spinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
                // ----------------------------------------------------------------
                //
                // + parent: AdapterView
                //     -->
                //         onNothingSelected() --x
                //
                // ----------------------------------------------------------------
                public void onNothingSelected(android.widget.AdapterView<?> parent) {}
                // ----------------------------------------------------------------
                //
                // + parent: AdapterView, view: Vista, position: Z, id: N
                //     -->
                //         onItemSelected() <--
                //
                // ----------------------------------------------------------------
                public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                    String chosen = position == 0 || position > shown.size() ? "" : shown.get(position - 1).id;
                    if (chosen.equals(selected[index])) return; // la selección inicial no cuenta como cambio
                    selected[index] = chosen;
                    state.putString(index == 0 ? "compare_a" : "compare_b", selected[index]); render.run();
                }
            });
            spinners[i] = spinner;
            ui.add(selectors, spinner);
        }
        body.addView(results, new LinearLayout.LayoutParams(-1, -2));
        ui.outline(body, "Actualizar comparación", () -> load[0].run());
        boolean campaign = activity.canCompareCampaign();
        int[] ticket = {0};
        load[0] = () -> {
            int hours = ZoneComparison.PERIODS[period[0]], mine = ++ticket[0];
            status.setText("Consultando mediciones…");
            worker.execute(() -> {
                org.json.JSONObject own = null; boolean ownFailed = false;
                if (campaign) {
                    try { own = activity.campaignComparison(hours); } catch (Exception error) { ownFailed = true; }
                }
                try {
                    ZoneComparison result = ZoneComparison.fetch(activity.getApplicationContext(), hours, own, ownFailed);
                    activity.runOnUiThread(() -> {
                        if (!results.isAttachedToWindow() || mine != ticket[0]) return;
                        cache[0] = result;
                        status.setText((result.fromCache ? "Sin conexión · copia de " : "Actualizado ") + Quality.when(result.fetchedAt)
                            + (result.publicFailed ? " · sin la red pública" : result.ownFailed ? " · sin los datos de tu campaña" : "") + ".");
                        fillSelectors.run();
                    });
                } catch (Exception error) { activity.runOnUiThread(() -> {
                    if (results.isAttachedToWindow() && mine == ticket[0]) status.setText("No se pudo consultar la red. Usa Actualizar comparación para reintentar.");
                }); }
            });
        };
        load[0].run();
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // - results: Vista, data: ZoneComparison, a: Zone, b: Zone, period: Z
    //     -->
    //         renderCompare() -->
    //
    // Gráfica de la evolución de las dos zonas y, lado a lado, su media, mínimo y máximo.
    //
    // ----------------------------------------------------------------
    private void renderCompare(LinearLayout results, ZoneComparison data, ZoneComparison.Zone a, ZoneComparison.Zone b, int period) {
        results.removeAllViews();
        int[] colors = {Quality.MEDIUM, GREEN};
        LinearLayout chartCard = panel(results, 18);
        LinearLayout legend = ui.row();
        List<Double[]> series = new ArrayList<>();
        List<Integer> lineColors = new ArrayList<>();
        ZoneComparison.Zone[] pair = {a, b};
        for (int i = 0; i < 2; i++) {
            View dot = legendItem(pair[i].shortName(), colors[i]);
            ((TextView) ((LinearLayout) dot).getChildAt(1)).setTextColor(INK);
            ((TextView) ((LinearLayout) dot).getChildAt(1)).setTypeface(ui.font(true));
            legend.addView(dot);
            if (pair[i].enough) { series.add(pair[i].series); lineColors.add(colors[i]); }
        }
        chartCard.addView(legend, new LinearLayout.LayoutParams(-1, -2));
        String[] labels = new String[4];
        for (int i = 0; i < 4; i++) {
            long time = data.start + data.bucketMillis * (long) Math.round((data.buckets - 1) * i / 3.0);
            labels[i] = period == 0 ? new SimpleDateFormat("HH:mm", ES).format(new Date(time))
                : period == 1 ? capitalize(new SimpleDateFormat("EEE", ES).format(new Date(time)).replace(".", ""))
                : new SimpleDateFormat("d MMM", ES).format(new Date(time)).replace(".", "");
        }
        if (series.isEmpty()) {
            text(chartCard, "Aún no hay zonas con datos suficientes en este periodo.", 13, false, MUTED, 12);
        } else {
            SensorWidgets.CompareChart chart = new SensorWidgets.CompareChart(activity);
            chart.set(series, lineColors, labels);
            chart.setContentDescription("Evolución de la media de ozono de " + a.shortName() + " y " + b.shortName());
            LinearLayout.LayoutParams chartParams = new LinearLayout.LayoutParams(-1, ui.dp(180));
            chartParams.topMargin = ui.dp(16);
            chartCard.addView(chart, chartParams);
        }

        // Lado a lado: media, mínimo y máximo de cada zona.
        LinearLayout sideBySide = ui.row();
        sideBySide.setGravity(Gravity.TOP);
        for (int i = 0; i < 2; i++) {
            ZoneComparison.Zone zone = pair[i];
            LinearLayout card = ui.column();
            ui.surface(card, 24);
            card.setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(14));
            LinearLayout head = ui.row();
            View swatch = new View(activity);
            swatch.setBackground(ui.shape(colors[i], 6, 0));
            LinearLayout.LayoutParams swatchParams = new LinearLayout.LayoutParams(ui.dp(10), ui.dp(10));
            swatchParams.rightMargin = ui.dp(8); swatchParams.topMargin = ui.dp(5);
            head.setGravity(Gravity.TOP);
            head.addView(swatch, swatchParams);
            head.addView(ui.text(zone.label, 14, true, INK), new LinearLayout.LayoutParams(0, -2, 1));
            card.addView(head);
            String[][] values = {{"Media", ZoneComparison.format(zone.average)}, {"Mínimo", ZoneComparison.format(zone.min)}, {"Máximo", ZoneComparison.format(zone.max)}};
            for (String[] value : values) {
                LinearLayout line = ui.row();
                line.setPadding(0, ui.dp(10), 0, 0);
                line.addView(ui.text(value[0], 13, false, MUTED), new LinearLayout.LayoutParams(0, -2, 1));
                line.addView(ui.text(zone.enough ? value[1] + " " + zone.unit : "—", 16, true, zone.enough ? INK : 0xff9aa5a1));
                card.addView(line);
            }
            text(card, zone.count + (zone.count == 1 ? " lectura · " : " lecturas · ") + zone.points + (zone.points == 1 ? " punto" : " puntos"), 12, false, MUTED, 10);
            if (!zone.enough) {
                TextView few = chip("Sin datos suficientes", CHIP, MUTED);
                LinearLayout.LayoutParams fewParams = new LinearLayout.LayoutParams(-2, -2);
                fewParams.topMargin = ui.dp(8);
                card.addView(few, fewParams);
            }
            card.setContentDescription(zone.label + ". " + (zone.enough ? "Media " + ZoneComparison.format(zone.average) + ", mínimo "
                + ZoneComparison.format(zone.min) + ", máximo " + ZoneComparison.format(zone.max) + " " + zone.unit : "Sin datos suficientes") + ".");
            LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(0, -2, 1);
            if (i == 0) cardParams.rightMargin = ui.dp(6); else cardParams.leftMargin = ui.dp(6);
            sideBySide.addView(card, cardParams);
        }
        LinearLayout.LayoutParams sideParams = new LinearLayout.LayoutParams(-1, -2);
        sideParams.topMargin = ui.dp(12);
        results.addView(sideBySide, sideParams);
        String difference = ZoneComparison.difference(a, b);
        if (difference != null) text(results, difference, 15, true, INK, 14);
        footer(results, "Solo se comparan zonas con datos suficientes (al menos " + data.minimum + " lecturas en " + data.minimum + " puntos distintos).");
    }

    // ----------------------------------------------------------------
    //
    // - value: Text
    //     -->
    //         capitalize() --x
    //     <--
    // Text
    //
    // ----------------------------------------------------------------
    private static String capitalize(String value) {
        return value.isEmpty() ? value : value.substring(0, 1).toUpperCase(ES) + value.substring(1);
    }

    // ================================================================
    // BLOQUE · Cuenta
    // Este bloque: datos de la cuenta, acceso con huella, ajustes y cierre de sesión.
    // ================================================================

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // + body: Vista, user: User, sensor: OrbAssignment, sharing: B, prefs: AppPrefs
    //     -->
    //         account() -->
    //
    // ----------------------------------------------------------------
    public void account(LinearLayout body, AeriqAuthManager.User user, OrbAssignment sensor, boolean sharing, AppPrefs prefs) {
        LinearLayout profile = panel(body, 24);
        profile.setBackground(ui.shape(SOFT, 36, 0));
        profile.setElevation(0);
        LinearLayout identity = ui.column();
        identity.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView avatar = ui.text(initial(user.name) + initial(user.last), 22, true, GREEN);
        avatar.setGravity(Gravity.CENTER);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(0xffcfe5de);
        circle.setStroke(ui.dp(4), 0xffe6f1ed);
        avatar.setBackground(circle);
        identity.addView(avatar, new LinearLayout.LayoutParams(ui.dp(76), ui.dp(76)));
        LinearLayout details = ui.column();
        details.setGravity(Gravity.CENTER_HORIZONTAL);
        details.setPadding(0, ui.dp(14), 0, 0);
        TextView profileName = ui.text(user.fullName().isEmpty() ? user.email : user.fullName(), 24, true, INK);
        profileName.setGravity(Gravity.CENTER);
        ui.heading(profileName);
        details.addView(profileName);
        TextView email = ui.text(user.email, 13, false, MUTED);
        email.setPadding(0, ui.dp(2), 0, ui.dp(6));
        details.addView(email);
        // Función y ámbito, como en el panel web: «Operador · Campaña X», «Admin de campaña · Campaña X»…
        String scope = !user.campaign.isEmpty() ? user.campaign : user.organization;
        details.addView(chip(user.roleName + (scope.isEmpty() ? "" : " · " + scope), CHIP, MUTED),
            new LinearLayout.LayoutParams(-2, -2));
        identity.addView(details, new LinearLayout.LayoutParams(-1, -2));
        profile.addView(identity, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout data = panel(body, 16);
        menuRow(data, R.drawable.figma_nav_user, GREEN, PANEL_SOFT, "Datos personales", INK, null, chevron(),
            () -> activity.go(Screen.EDIT_PROFILE));
        if (user.collects()) {
            data.addView(divider(), new LinearLayout.LayoutParams(-1, ui.dp(1)));
            menuRow(data, R.drawable.figma_nav_chip, GREEN, PANEL_SOFT, "Mi sensor",
                INK, sensor == null ? "Sin sensor conectado" : activity.sensorName(sensor) + (activity.receivingSensor() ? " · Recibiendo" : " · Asignado a tu cuenta"), chevron(),
                () -> activity.go(Screen.SENSOR));
        } else if (user.manages()) {
            data.addView(divider(), new LinearLayout.LayoutParams(-1, ui.dp(1)));
            menuRow(data, R.drawable.ic_sliders, GREEN, PANEL_SOFT, "Panel", INK, "Asignar sensor, mensajería y panel web", chevron(),
                () -> activity.go(Screen.PANEL));
        }

        // Mensajería (avisos HU36): bandeja de mensajes con tu admin o tu equipo.
        if (activity.noticesAvailable()) {
            data.addView(divider(), new LinearLayout.LayoutParams(-1, ui.dp(1)));
            int unread = activity.noticesUnread();
            View trailing = chevron();
            if (unread > 0) trailing = chip(String.valueOf(unread), RED, WHITE);
            LinearLayout row = menuRow(data, R.drawable.ic_help, GREEN, PANEL_SOFT, "Mensajería", INK,
                unread > 0 ? (unread == 1 ? "1 mensaje nuevo" : unread + " mensajes nuevos") : "Mensajes con tu admin o tu equipo",
                trailing, () -> activity.go(Screen.NOTICES));
            row.setContentDescription("Mensajería" + (unread > 0 ? ", " + unread + (unread == 1 ? " nuevo" : " nuevos") : ""));
        }

        // T71: aviso al pasar por una zona con ozono alto mientras se mide. Se puede apagar aquí; sin permiso de
        // notificaciones no se muestra, pero la medición sigue igual.
        LinearLayout alertsPanel = panel(body, 16);
        Switch ozoneAlerts = ui.toggle(activity.prefs().ozoneAlerts());
        ozoneAlerts.setOnCheckedChangeListener((button, checked) -> {
            activity.prefs().setOzoneAlerts(checked);
            activity.message(checked ? "Te avisaremos al pasar por una zona con ozono alto." : "Avisos de ozono alto desactivados.", MainActivity.TONE_OK);
        });
        menuRow(alertsPanel, R.drawable.ic_air, GREEN, PANEL_SOFT, "Avisos de ozono alto", INK,
            "Mientras mides, según los umbrales de tu campaña", ozoneAlerts, null);

        LinearLayout security = panel(body, 16);
        menuRow(security, R.drawable.ic_lock, GREEN, PANEL_SOFT, "Cambiar contraseña", INK, null, chevron(),
            () -> activity.go(Screen.CHANGE_PASSWORD));
        security.addView(divider(), new LinearLayout.LayoutParams(-1, ui.dp(1)));
        boolean biometricIsEnabled = activity.biometricEnabled(user.id);
        Switch fingerprint = ui.toggle(biometricIsEnabled);
        boolean[] updatingFingerprintSwitch = {false};
        fingerprint.setOnCheckedChangeListener((button, checked) -> {
            if (updatingFingerprintSwitch[0]) return;
            if (!checked) {
                activity.disableBiometricAccess(user.id);
                activity.message("Acceso biométrico desactivado para esta cuenta.", MainActivity.TONE_OK);
                return;
            }
            button.setEnabled(false);
            activity.enableBiometricAccess(user.id, enabled -> {
                button.setEnabled(true);
                if (!enabled) {
                    updatingFingerprintSwitch[0] = true;
                    button.setChecked(false);
                    updatingFingerprintSwitch[0] = false;
                } else {
                    activity.message("Acceso biométrico vinculado a esta cuenta.", MainActivity.TONE_OK);
                }
            });
        });
        menuRow(security, R.drawable.ic_fingerprint, GREEN, PANEL_SOFT, "Acceso con huella o cara", INK, null, fingerprint, null);

        LinearLayout help = panel(body, 16);
        menuRow(help, R.drawable.ic_help, GREEN, PANEL_SOFT, "Ayuda y contacto", INK, null, chevron(),
            () -> activity.go(Screen.SERVICES));

        menuRow(help, R.drawable.ic_shield, GREEN, PANEL_SOFT, "Privacidad y datos", INK, null, chevron(), () -> activity.go(Screen.PRIVACY));

        LinearLayout logout = ui.row();
        logout.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(8));
        logout.setMinimumHeight(ui.dp(48));
        ImageView exitIcon = ui.image(R.drawable.ic_logout, 20, 20);
        exitIcon.setColorFilter(RED);
        LinearLayout.LayoutParams exitParams = new LinearLayout.LayoutParams(ui.dp(20), ui.dp(20));
        exitParams.rightMargin = ui.dp(12);
        logout.addView(exitIcon, exitParams);
        logout.addView(ui.text("Cerrar sesión", 14, true, RED));
        logout.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x18c8433d), null, ui.shape(WHITE, 24, 0)));
        logout.setFocusable(true);
        logout.setContentDescription("Cerrar sesión");
        logout.setOnClickListener(view -> activity.logout());
        ui.add(body, logout);
    }

    // ----------------------------------------------------------------
    //
    // - name: Text
    //     -->
    //         initial() <--
    //     <--
    // Text
    //
    // ----------------------------------------------------------------
    private String initial(String name) {
        return name == null || name.isEmpty() ? "" : name.substring(0, 1).toUpperCase(ES);
    }
}
