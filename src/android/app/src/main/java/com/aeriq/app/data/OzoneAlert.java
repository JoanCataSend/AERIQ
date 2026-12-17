package com.aeriq.app.data;
/*
 * Fichero: OzoneAlert.java
 * Autor: Codigo Norte
 * Descripción: T71/H09. Decide cuándo avisar al portador de que ha pasado por una zona con ozono alto.
 * Fecha: 2026-12-15
 * Copyright (c) 2026 Codigo Norte
 */
import java.util.Locale;

/**
 * Lógica pura (sin Android) del aviso de ozono alto, para poder probarla en la JVM.
 *
 * - Los umbrales son los de la campaña del sensor (tabla umbrales/campana_umbrales, con los valores por defecto de
 *   magnitudes), tal como los devuelve el servidor en la asignación (OrbAssignment.medium/high).
 * - Avisa la primera vez que una lectura válida de ozono llega al umbral alto.
 * - No vuelve a avisar hasta que el nivel baja y vuelve a subir. Para que el ruido alrededor del umbral no
 *   dispare avisos seguidos, «bajar» es quedar por debajo del 90 % del umbral alto (histéresis del 10 %).
 * - Un sensor simulado nunca avisa: sus datos no son una medición real.
 */
public final class OzoneAlert {
    /** Fracción del umbral alto por debajo de la cual el aviso se vuelve a armar. */
    public static final double REARM = 0.9;

    /** Aviso a mostrar: valor, unidad, nivel y umbral que se ha superado. */
    public static final class Alert {
        public final double value, high;
        public final String unit, level;
        Alert(double value, double high, String unit, String level) {
            this.value = value; this.high = high; this.unit = unit; this.level = level;
        }
        /** Título de la notificación: «Ozono alto: 112 ppb». */
        public String title() { return "Ozono " + level + ": " + number(value) + " " + unit; }
        /** Texto de la notificación, con el umbral de la campaña y el sensor. */
        public String text(String sensor) {
            return "Has pasado por una zona con ozono " + level + " (umbral de tu campaña: " + number(high) + " " + unit + ")."
                + (sensor == null || sensor.isEmpty() ? "" : " Lectura de " + sensor + ".");
        }
    }

    private final double medium, high;
    private final boolean simulated;
    private boolean armed = true;

    // ----------------------------------------------------------------
    //
    // + medium: R, high: R, simulated: B
    //     -->
    //         OzoneAlert() -->
    //
    // ----------------------------------------------------------------
    public OzoneAlert(double medium, double high, boolean simulated) {
        this.medium = medium;
        this.high = high;
        this.simulated = simulated;
    }

    // ----------------------------------------------------------------
    //
    // + value: R
    //     -->
    //         onReading() --x
    //     <--
    // None | Alert
    //
    // Recibe una lectura válida de ozono (ppb) y devuelve el aviso si toca mostrarlo, o null.
    //
    // ----------------------------------------------------------------
    public Alert onReading(double value) {
        if (simulated || Double.isNaN(value) || !(high > 0)) return null;
        if (value < high * REARM) { armed = true; return null; }
        if (value < high || !armed) return null;
        armed = false;
        return new Alert(value, high, "ppb", level(value));
    }

    /** Nivel con los umbrales de la campaña: bajo, moderado o alto (como Quality.level en la interfaz). */
    public String level(double value) { return value >= high ? "alto" : value >= medium ? "moderado" : "bajo"; }

    /** true si el próximo valor alto avisará (para las pruebas y el estado de la interfaz). */
    public boolean armed() { return armed; }

    private static String number(double value) {
        return value == Math.rint(value) ? String.valueOf((long) value) : String.format(Locale.ROOT, "%.1f", value).replace('.', ',');
    }
}
