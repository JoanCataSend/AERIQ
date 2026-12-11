package com.aeriq.app.data;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.Collections;
public class MeasurementReportTest {
 // ----------------------------------------------------------------
 //
 // +
 //         exportEscapesUserContentAndPreservesMetadata() <--
 //
 // ----------------------------------------------------------------
 @Test public void exportEscapesUserContentAndPreservesMetadata() {
  StoredReading row = new StoredReading(1, 42, "ppb", 14, "2026-12-06T10:00:00Z", "<script>", "=formula", "Gandia", null, null, false, 1);
  String html = MeasurementReport.html(Collections.singletonList(row), "Historial", "AERIQ", "Muestra parcial");
  assertTrue(html.contains("scope=\"col\"")); assertTrue(html.contains("Muestra parcial")); assertFalse(html.contains("<script>")); assertTrue(html.contains("&lt;script&gt;"));
  String csv = MeasurementCsv.format(Collections.singletonList(row), "AERIQ", "Muestra parcial");
  assertTrue(csv.contains(";organizacion;cobertura")); assertTrue(csv.contains("'=formula"));
 }
}
