package com.aeriq.app.data;
/*
 * Fichero: ZoneComparisonTest.java
 * Autor: Codigo Norte
 * Descripción: Pruebas de los textos de «Comparar zonas» en Android (T73/H44), iguales a los de la web.
 * Fecha: 2026-12-15
 * Copyright (c) 2026 Codigo Norte
 */
import static org.junit.Assert.*;

import org.junit.Test;

public class ZoneComparisonTest {
    /** Cifras con una decimal como mucho y coma decimal, como toLocaleString('es-ES') en compare.js. */
    @Test public void formatsLikeTheWeb() {
        assertEquals("61,3", ZoneComparison.format(61.26));
        assertEquals("38", ZoneComparison.format(38));
        assertEquals("104", ZoneComparison.format(104.04));
        assertEquals("9,2", ZoneComparison.format(9.2));
    }

    /** Los periodos coinciden con los que admite server/Comparacion.php. */
    @Test public void periodsMatchTheServer() {
        assertArrayEquals(new int[]{24, 168, 720}, ZoneComparison.PERIODS);
    }
}
