package com.aeriq.app.data;
/*
 * Fichero: ActivitySummaryTest.java
 * Autor: Codigo Norte
 * Descripción: Pruebas del resumen de actividad en Android (T72/H11): lectura del JSON y formato igual que la web.
 * Fecha: 2026-12-15
 * Copyright (c) 2026 Codigo Norte
 */
import static org.junit.Assert.*;

import org.junit.Test;

public class ActivitySummaryTest {
    /** Elige el periodo del selector: 0 = 7 días, 1 = 30 días, 2 = total (fromJson usa org.json, que aquí no existe). */
    @Test public void picksPeriod() {
        ActivitySummary s = new ActivitySummary(new ActivitySummary.Period(12000, 2350, 410),
            new ActivitySummary.Period(45000, 9100, 1500), new ActivitySummary.Period(2700, 640, 12));
        assertEquals(410, s.at(0).count);
        assertEquals(9100, s.at(1).meters);
        assertEquals(2700, s.at(2).seconds);
        assertEquals(3, ActivitySummary.LABELS.length);
    }

    /** Mismos textos que AeriqDomain.durationText / distanceText en la web (ui-contract.test.js). */
    @Test public void formatsLikeTheWeb() {
        assertEquals("3 h 20 min", ActivitySummary.duration(12000));
        assertEquals("45 min", ActivitySummary.duration(2700));
        assertEquals("2 h", ActivitySummary.duration(7200));
        assertEquals("0 min", ActivitySummary.duration(0));
        assertEquals("640 m", ActivitySummary.distance(640));
        assertEquals("2,4 km", ActivitySummary.distance(2350));
        assertEquals("9,1 km", ActivitySummary.distance(9100));
        assertEquals("2 km", ActivitySummary.distance(2000));
        assertEquals("1.500", ActivitySummary.count(1500));
        assertEquals("12", ActivitySummary.count(12));
    }
}
