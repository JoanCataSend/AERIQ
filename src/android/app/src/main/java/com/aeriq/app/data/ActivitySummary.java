package com.aeriq.app.data;
/*
 * Fichero: ActivitySummary.java
 * Autor: Codigo Norte
 * Descripción: T72/H11. Resumen de actividad del portador tal como lo calcula el servidor (server/Actividad.php).
 * Fecha: 2026-12-15
 * Copyright (c) 2026 Codigo Norte
 */
import java.util.Locale;
import org.json.JSONObject;

/**
 * Horas midiendo, km recorridos y mediciones de los últimos 7 días, 30 días y en total. Solo cuenta lo que ya ha
 * llegado al servidor (lecturas de ozono válidas y reales); la app no lo recalcula para que coincida con la web.
 * Solo datos: sin puntos, medallas ni felicitaciones.
 */
public final class ActivitySummary {
    /** Un periodo del resumen. */
    public static final class Period {
        public final long seconds, meters, count;
        Period(long seconds, long meters, long count) { this.seconds = seconds; this.meters = meters; this.count = count; }
    }

    public static final String[] LABELS = {"7 días", "30 días", "Total"};
    public final Period week, month, total;

    ActivitySummary(Period week, Period month, Period total) { this.week = week; this.month = month; this.total = total; }

    // ----------------------------------------------------------------
    //
    // + summary: Datos
    //     -->
    //         fromJson() --x
    //     <--
    // ActivitySummary
    //
    // ----------------------------------------------------------------
    public static ActivitySummary fromJson(JSONObject summary) {
        return new ActivitySummary(period(summary, "semana"), period(summary, "mes"), period(summary, "total"));
    }

    private static Period period(JSONObject summary, String key) {
        JSONObject p = summary == null ? null : summary.optJSONObject(key);
        if (p == null) return new Period(0, 0, 0);
        return new Period(Math.max(0, p.optLong("segundos")), Math.max(0, p.optLong("metros")), Math.max(0, p.optLong("mediciones")));
    }

    /** Periodo por índice de LABELS: 0 = 7 días, 1 = 30 días, 2 = total. */
    public Period at(int index) { return index == 0 ? week : index == 1 ? month : total; }

    /** «3 h 20 min», «45 min»: el mismo formato que AeriqDomain.durationText en la web. */
    public static String duration(long seconds) {
        long minutes = Math.round(Math.max(0, seconds) / 60.0), hours = minutes / 60, rest = minutes % 60;
        if (hours == 0) return rest + " min";
        return rest == 0 ? hours + " h" : hours + " h " + rest + " min";
    }

    /** «640 m», «2,4 km», «2 km»: el mismo formato que AeriqDomain.distanceText en la web. */
    public static String distance(long meters) {
        if (meters < 1000) return meters + " m";
        String km = String.format(Locale.ROOT, "%.1f", meters / 1000.0).replace('.', ',');
        return (km.endsWith(",0") ? km.substring(0, km.length() - 2) : km) + " km";
    }

    /** «1.500»: miles con punto, como toLocaleString('es-ES') en la web. */
    public static String count(long value) {
        return String.format(Locale.forLanguageTag("es-ES"), "%,d", value);
    }
}
