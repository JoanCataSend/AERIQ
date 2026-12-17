package com.aeriq.app.ble;
/*
 * Fichero: IBeaconParser.java
 * Autor: Codigo Norte
 * Descripción: Interpreta los anuncios iBeacon del sensor según el contrato BLE del firmware.
 * Fecha: 2026-09-25
 * Copyright (c) 2026 Codigo Norte
 */
import java.nio.charset.StandardCharsets;

public final class IBeaconParser {
    public static final int APPLE_MANUFACTURER_ID = 0x004c, O3_ID = 14, TEMPERATURE_ID = 12;
    public static final String PROJECT_ID = "EPSG-GTI-PROY-3A";
    public static final int STATUS_ID = 15;
    public static final int BATTERY_ID = 16;
    /** Bit del valor de batería: el sensor no tiene medidor y estima el % por tiempo de uso (100 h). */
    public static final int BATTERY_ESTIMATED = 0x100;
    public static final String STATUS_UUID = "e3b44c20-3f02-4d76-9cb2-bdcb3105a001";
    // ----------------------------------------------------------------
    //
    // + data: [ N ], counter: N
    //     -->
    //         parseDiagnostic() --x
    //     <--
    // Z
    //
    // ----------------------------------------------------------------
    public static int parseDiagnostic(byte[] data, int counter) {
        if (data == null || data.length != 12 || data[0] != 1 || (data[1] & 255) != counter) return -1;
        return (data[10] & 255) << 8 | (data[11] & 255);
    }

    // ----------------------------------------------------------------
    //
    // -
    //         IBeaconParser() -->
    //
    // ----------------------------------------------------------------
    private IBeaconParser() {}

    // ----------------------------------------------------------------
    //
    // + data: [ N ]
    //     -->
    //         parse() --x
    //     <--
    // BeaconReading
    //
    // Interpreta los datos recibidos y devuelve su representación lógica.
    //
    // ----------------------------------------------------------------
    public static BeaconReading parse(byte[] data) {
        return parseType(data, false);
    }

    // ----------------------------------------------------------------
    //
    // + data: [ N ]
    //     -->
    //         parseStatus() --x
    //     <--
    // BeaconReading
    //
    // ----------------------------------------------------------------
    public static BeaconReading parseStatus(byte[] data) {
        return parseType(data, true);
    }

    // ----------------------------------------------------------------
    //
    // + data: [ N ]
    //     -->
    //         parseBattery() --x
    //     <--
    // BeaconReading
    //
    // ----------------------------------------------------------------
    public static BeaconReading parseBattery(byte[] data) {
        BeaconReading reading = parseType(data, BATTERY_ID);
        if (reading == null) return null;
        int percent = reading.value & 0xff, flags = reading.value & ~0xff;
        if (percent > 100 || (flags != 0 && flags != BATTERY_ESTIMATED)) return null;
        return new BeaconReading(reading.uuid, reading.typeId, reading.counter, percent, reading.txPower,
            flags == BATTERY_ESTIMATED);
    }

    // ----------------------------------------------------------------
    //
    // - data: [ N ], status_only: B
    //     -->
    //         parseType() --x
    //     <--
    // BeaconReading
    //
    // ----------------------------------------------------------------
    private static BeaconReading parseType(byte[] data, boolean statusOnly) {
        return statusOnly ? parseType(data, STATUS_ID) : parseType(data, -1);
    }

    // ----------------------------------------------------------------
    //
    // - data: [ N ], wanted: Z
    //     -->
    //         parseType() --x
    //     <--
    // BeaconReading
    //
    // ----------------------------------------------------------------
    private static BeaconReading parseType(byte[] data, int wanted) {
        if (data == null || data.length < 23 || data[0] != 2 || data[1] != 21) return null;
        String uuid = new String(data, 2, 16, StandardCharsets.ISO_8859_1);
        int type = data[18] & 255;
        if (!PROJECT_ID.equals(uuid) || (wanted < 0 ? (type != O3_ID && type != TEMPERATURE_ID)
            : type != wanted)) return null;
        int raw = (data[20] & 255) << 8 | (data[21] & 255);
        return new BeaconReading(uuid, type, data[19] & 255, type == TEMPERATURE_ID ? (short) raw : raw, data[22]);
    }
}
