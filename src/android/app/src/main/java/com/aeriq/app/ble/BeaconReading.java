package com.aeriq.app.ble;
/*
 * Fichero: BeaconReading.java
 * Autor: Codigo Norte
 * Descripción: Lectura decodificada de un anuncio del sensor (tipo, contador, valor y dispositivo).
 * Fecha: 2026-09-25
 * Copyright (c) 2026 Codigo Norte
 */
public final class BeaconReading {
    public final String uuid;
    public final int typeId, counter, value, txPower;
    /** Solo batería: el % lo estima el sensor por tiempo de uso (no lleva medidor MAX17048). */
    public final boolean estimated;

    // ----------------------------------------------------------------
    //
    // + uuid: Text, type_id: N, counter: N, value: Z, tx_power: Z
    //     -->
    //         BeaconReading() -->
    //
    // ----------------------------------------------------------------
    BeaconReading(String uuid, int typeId, int counter, int value, int txPower) {
        this(uuid, typeId, counter, value, txPower, false);
    }

    // ----------------------------------------------------------------
    //
    // + uuid: Text, type_id: N, counter: N, value: Z, tx_power: Z, estimated: B
    //     -->
    //         BeaconReading() -->
    //
    // ----------------------------------------------------------------
    BeaconReading(String uuid, int typeId, int counter, int value, int txPower, boolean estimated) {
        this.estimated = estimated;
        this.uuid = uuid;
        this.typeId = typeId;
        this.counter = counter;
        this.value = value;
        this.txPower = txPower;
    }

    // ----------------------------------------------------------------
    //
    // +
    //         unit() --x
    //     <--
    // Text
    //
    // ----------------------------------------------------------------
    public String unit() { return typeId == IBeaconParser.O3_ID ? "ppb" : "°C"; }
    // ----------------------------------------------------------------
    //
    // +
    //         label() --x
    //     <--
    // Text
    //
    // ----------------------------------------------------------------
    public String label() { return typeId == IBeaconParser.O3_ID ? "Ozono" : "Temperatura"; }
}
