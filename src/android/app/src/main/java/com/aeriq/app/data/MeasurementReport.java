package com.aeriq.app.data;
import java.util.List;
/** Semantic export alternative to the visual Canvas PDF. No credentials enter this document. */
public final class MeasurementReport {
    // ----------------------------------------------------------------
    //
    // -
    //         MeasurementReport() -->
    //
    // ----------------------------------------------------------------
    private MeasurementReport() {}
    // ----------------------------------------------------------------
    //
    // + text: Text
    //     -->
    //         escape() --x
    //     <--
    // Text
    //
    // ----------------------------------------------------------------
    public static String escape(String text) { return text == null ? "" : text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;"); }
    // ----------------------------------------------------------------
    //
    // + rows: [ StoredReading ], title: Text, organization: Text, coverage: Text
    //     -->
    //         html() --x
    //     <--
    // Text
    //
    // ----------------------------------------------------------------
    public static String html(List<StoredReading> rows, String title, String organization, String coverage) {
        StringBuilder out = new StringBuilder("<!doctype html><html lang=\"es\"><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width\"><title>AERIQ · Informe</title><style>body{font-family:sans-serif;line-height:1.6;margin:2rem;color:#17201d}table{border-collapse:collapse}th,td{border:1px solid #63746d;padding:.5rem;text-align:left}caption{font-weight:bold}</style><main><h1>AERIQ · " );
        out.append(escape(title)).append("</h1><p>Organización: ").append(escape(organization)).append("</p><p>Cobertura: ").append(escape(coverage))
            .append("</p><p>").append(rows.size()).append(" observaciones. Fechas en UTC. Las medias de muestras no representan exposición personal ni cobertura continua.</p><table><caption>Observaciones disponibles</caption><thead><tr>");
        for (String name : new String[]{"Fecha UTC","Valor","Unidad","Sensor","Campaña","Zona","Origen"}) out.append("<th scope=\"col\">").append(name).append("</th>");
        out.append("</tr></thead><tbody>");
        for (StoredReading row : rows) {
            out.append("<tr>");
            for (String value : new String[]{row.date,String.valueOf(row.value),row.unit,row.device,row.campaign,row.zone,row.simulated ? "Simulado" : "Sensor real"}) out.append("<td>").append(escape(value)).append("</td>");
            out.append("</tr>");
        }
        return out.append("</tbody></table><p>Mediciones complementarias: no sustituyen a las estaciones oficiales.</p></main></html>").toString();
    }
}
