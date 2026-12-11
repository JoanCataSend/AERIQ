package com.aeriq.app.ble;
/*
 * Fichero: ScreenOffBatchTest.java
 * Autor: Codigo Norte
 * Descripción: Lecturas por lotes con la pantalla apagada: hora real de cada anuncio y duplicados.
 * Fecha: 2026-12-05
 * Copyright (c) 2026 Codigo Norte
 */
import static org.junit.Assert.*;

import java.util.HashMap;
import java.util.Map;
import org.junit.Test;

public class ScreenOffBatchTest {
    private static final long NOW_MS = 1_796_000_000_000L;
    private static final long NOW_NS = 20_000_000_000_000L; // reloj desde el arranque del móvil (~5,5 h)

    // ----------------------------------------------------------------
    //
    // +
    //         loteEntregadoMinutosDespuesConservaLaHoraDeRecepcion() <--
    //
    // ----------------------------------------------------------------
    @Test public void loteEntregadoMinutosDespuesConservaLaHoraDeRecepcion() {
        long recibido = NOW_NS - 180_000_000_000L; // llegó al chip hace 3 min
        assertEquals(NOW_MS - 180_000, AeriqBleController.receivedAt(recibido, NOW_NS, NOW_MS));
    }

    // ----------------------------------------------------------------
    //
    // +
    //         marcaDeTiempoImposibleUsaLaHoraActual() <--
    //
    // ----------------------------------------------------------------
    @Test public void marcaDeTiempoImposibleUsaLaHoraActual() {
        assertEquals(NOW_MS, AeriqBleController.receivedAt(NOW_NS + 5_000_000L, NOW_NS, NOW_MS)); // en el futuro
        assertEquals(NOW_MS, AeriqBleController.receivedAt(NOW_NS - 7_200_000_000_000L, NOW_NS, NOW_MS)); // hace dos horas
    }

    // ----------------------------------------------------------------
    //
    // +
    //         copiasDelMismoAnuncioSeAceptanUnaVez() <--
    //
    // ----------------------------------------------------------------
    @Test public void copiasDelMismoAnuncioSeAceptanUnaVez() {
        Map<String, Long> seen = new HashMap<>();
        assertFalse(AeriqBleController.duplicate(seen, "AA/14/7", NOW_MS));
        assertTrue(AeriqBleController.duplicate(seen, "AA/14/7", NOW_MS + 400));
        // El lote trae la misma lectura que ya había llegado por el escaneo normal.
        assertTrue(AeriqBleController.duplicate(seen, "AA/14/7", NOW_MS - 2_000));
        assertFalse(AeriqBleController.duplicate(seen, "AA/14/8", NOW_MS + 1_600));
    }

    // ----------------------------------------------------------------
    //
    // +
    //         lecturasAntiguasDeUnLoteNoSeDescartanPorQueHayaLlegadoOtraMasNueva() <--
    //
    // ----------------------------------------------------------------
    @Test public void lecturasAntiguasDeUnLoteNoSeDescartanPorQueHayaLlegadoOtraMasNueva() {
        Map<String, Long> seen = new HashMap<>();
        assertFalse(AeriqBleController.duplicate(seen, "AA/14/50", NOW_MS));
        assertFalse(AeriqBleController.duplicate(seen, "AA/14/48", NOW_MS - 3_200));
        assertFalse(AeriqBleController.duplicate(seen, "AA/14/49", NOW_MS - 1_600));
    }

    // ----------------------------------------------------------------
    //
    // +
    //         contadorQueDaLaVueltaEsUnaLecturaNueva() <--
    //
    // ----------------------------------------------------------------
    @Test public void contadorQueDaLaVueltaEsUnaLecturaNueva() {
        Map<String, Long> seen = new HashMap<>();
        assertFalse(AeriqBleController.duplicate(seen, "AA/14/7", NOW_MS));
        // 256 ciclos de ~1,6 s después el contador vuelve a valer 7.
        assertFalse(AeriqBleController.duplicate(seen, "AA/14/7", NOW_MS + 410_000));
    }
}
