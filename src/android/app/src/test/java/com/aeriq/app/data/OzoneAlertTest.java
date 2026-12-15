package com.aeriq.app.data;
/*
 * Fichero: OzoneAlertTest.java
 * Autor: Codigo Norte
 * Descripción: Pruebas del aviso de ozono alto (T71/H09).
 * Fecha: 2026-12-15
 * Copyright (c) 2026 Codigo Norte
 */
import static org.junit.Assert.*;

import org.junit.Test;

public class OzoneAlertTest {
    /** Avisa al llegar al umbral alto, con valor, unidad y nivel en el texto. */
    @Test public void alertsWhenReachingHigh() {
        OzoneAlert alert = new OzoneAlert(60, 100, false);
        assertNull(alert.onReading(40));
        assertNull("moderado no avisa", alert.onReading(85));
        OzoneAlert.Alert shown = alert.onReading(112);
        assertNotNull(shown);
        assertEquals("Ozono alto: 112 ppb", shown.title());
        assertEquals("Has pasado por una zona con ozono alto (umbral de tu campaña: 100 ppb). Lectura de Sensor 1.", shown.text("Sensor 1"));
        assertEquals("el umbral cuenta como alto", "alto", new OzoneAlert(60, 100, false).level(100));
    }

    /** No se repite mientras sigue alto ni con el ruido alrededor del umbral; sí tras bajar de verdad y volver a subir. */
    @Test public void doesNotRepeatUntilLevelDropsAndRisesAgain() {
        OzoneAlert alert = new OzoneAlert(60, 100, false);
        assertNotNull(alert.onReading(105));
        assertNull(alert.onReading(120));
        assertNull("ruido justo por debajo del umbral", alert.onReading(97));
        assertNull(alert.onReading(103));
        assertFalse(alert.armed());
        assertNull("baja de verdad (< 90 % del umbral)", alert.onReading(80));
        assertTrue(alert.armed());
        assertNotNull("vuelve a subir: avisa otra vez", alert.onReading(101));
    }

    /** Un sensor simulado nunca avisa como si fuera una medición real. */
    @Test public void simulatedNeverAlerts() {
        OzoneAlert alert = new OzoneAlert(60, 100, true);
        assertNull(alert.onReading(150));
        assertNull(alert.onReading(40));
        assertNull(alert.onReading(150));
    }

    /** Umbrales de la campaña (no fijos) y valores no válidos. */
    @Test public void usesCampaignThresholds() {
        OzoneAlert beach = new OzoneAlert(55, 90, false);
        assertNotNull(beach.onReading(90));
        OzoneAlert.Alert decimal = new OzoneAlert(55, 90.5, false).onReading(95.5);
        assertEquals("Ozono alto: 95,5 ppb", decimal.title());
        assertNull(new OzoneAlert(60, 100, false).onReading(Double.NaN));
        assertNull("sin umbral no se avisa", new OzoneAlert(0, 0, false).onReading(500));
    }
}
