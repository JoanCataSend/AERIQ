package com.aeriq.app.data;
/*
 * Fichero: MeasurementCsv.java
 * Autor: Codigo Norte
 * Descripción: Genera el CSV de las mediciones guardadas.
 * Fecha: 2026-09-25
 * Copyright (c) 2026 Codigo Norte
 */
import java.util.List;

public final class MeasurementCsv {

    // ----------------------------------------------------------------
    //
    // -
    //         MeasurementCsv() -->
    //
    // ----------------------------------------------------------------
    private MeasurementCsv() {}

    // ----------------------------------------------------------------
    //
    // + rows: [ StoredReading ]
    //     -->
    //         format() --x
    //     <--
    // Text
    //
    // ----------------------------------------------------------------
    public static String format(List<StoredReading> rows) {
        return format(rows, null, null);
    }
    // ----------------------------------------------------------------
    //
    // + rows: [ StoredReading ], organization: Text, coverage: Text
    //     -->
    //         format() --x
    //     <--
    // Text
    //
    // ----------------------------------------------------------------
    public static String format(List<StoredReading> rows, String organization, String coverage) {
        boolean metadata = organization != null;
        StringBuilder csv = new StringBuilder("\uFEFFfecha_utc;valor;unidad;dispositivo;campana;zona;latitud;longitud;simulado\r\n");
        if (metadata) { csv.setLength(csv.length()-2); csv.append(";organizacion;cobertura\r\n"); }
        for (StoredReading row : rows) {
            Object[] values = {row.date, row.value, row.unit, row.device, row.campaign, row.zone,
                row.latitude, row.longitude, row.simulated};
            if (metadata) { Object[] extended = java.util.Arrays.copyOf(values, values.length+2); extended[values.length] = organization; extended[values.length+1] = coverage; values = extended; }
            for (int i = 0; i < values.length; i++) {
                if (i > 0) csv.append(';');
                Object value = values[i];
                String raw = value == null ? "" : value.toString();
                String trimmed = raw.trim();
                if (value instanceof String && !trimmed.isEmpty() && "=+-@".indexOf(trimmed.charAt(0)) >= 0) raw = "'" + raw;
                csv.append('"').append(raw.replace("\"", "\"\"")).append('"');
            }
            csv.append("\r\n");
        }
        return csv.toString();
    }
}
