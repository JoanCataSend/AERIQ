/*
 * Fichero: SensorFinder.java
 * Autor: Codigo Norte
 * Descripción: «Encontrar el sensor»: conexión GATT breve que le pide al sensor que pite.
 * Fecha: 2026-12-20
 * Copyright (c) 2026 Codigo Norte
 */
package com.aeriq.app.ble;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * El sensor normalmente solo anuncia (iBeacon). Para «Encontrar» la app se conecta un momento, escribe un byte
 * en la característica de orden (1 = pitar 6 s) y se desconecta. Contrato en src/firmware/NodoO3/Protocolo.h
 * (UUID_BUSCAR_SERVICIO / UUID_BUSCAR_ORDEN) y Pitido.h.
 */
public final class SensorFinder {
    public static final UUID SERVICE = UUID.fromString("e3b44c20-3f02-4d76-9cb2-bdcb3105b001");
    public static final UUID ORDER = UUID.fromString("e3b44c20-3f02-4d76-9cb2-bdcb3105b002");
    public static final byte BEEP = 1;
    /** Lo que dura el pitido en el sensor (PITIDO_BUSCAR_MS). */
    public static final long BEEP_MS = 6000;
    private static final long TIMEOUT_MS = 12_000;

    /** Resultado que se entrega en el hilo principal. */
    public enum Result { SOUNDING, NOT_SUPPORTED, UNREACHABLE, BLUETOOTH_OFF, BUSY }

    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private BluetoothGatt gatt;
    private Consumer<Result> callback;
    private boolean retried;
    private String address;

    public SensorFinder(Context context) { this.context = context.getApplicationContext(); }

    // ----------------------------------------------------------------
    //
    // # effects: usa el Bluetooth
    // + address: Text, done: Consumer<Result>
    //     -->
    //         beep() -->
    //
    // Conecta con el sensor y le pide que pite. Quien llama comprueba antes BLUETOOTH_CONNECT.
    //
    // ----------------------------------------------------------------
    public void beep(String address, Consumer<Result> done) {
        if (callback != null) { done.accept(Result.BUSY); return; }
        BluetoothManager manager = context.getSystemService(BluetoothManager.class);
        BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
        if (adapter == null || !adapter.isEnabled()) { done.accept(Result.BLUETOOTH_OFF); return; }
        if (!BluetoothAdapter.checkBluetoothAddress(address)) { done.accept(Result.UNREACHABLE); return; }
        callback = done;
        retried = false;
        this.address = address;
        main.postDelayed(timeout, TIMEOUT_MS);
        connect(adapter);
    }

    private final Runnable timeout = () -> finish(Result.UNREACHABLE);

    // ----------------------------------------------------------------
    //
    // # effects: usa el Bluetooth
    // - adapter: BluetoothAdapter
    //     -->
    //         connect() -->
    //
    // ----------------------------------------------------------------
    @SuppressWarnings("MissingPermission")
    private void connect(BluetoothAdapter adapter) {
        try {
            BluetoothDevice device = adapter.getRemoteDevice(address);
            gatt = Build.VERSION.SDK_INT >= 23
                ? device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
                : device.connectGatt(context, false, gattCallback);
            if (gatt == null) finish(Result.UNREACHABLE);
        } catch (SecurityException | IllegalArgumentException error) {
            finish(Result.UNREACHABLE);
        }
    }

    private final BluetoothGattCallback gattCallback = new BluetoothGattCallback() {
        @Override
        @SuppressWarnings("MissingPermission")
        public void onConnectionStateChange(BluetoothGatt g, int status, int newState) {
            main.post(() -> {
                if (g != gatt) return;
                try {
                    if (status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED) {
                        if (!g.discoverServices()) finish(Result.UNREACHABLE);
                    } else if (newState == BluetoothProfile.STATE_DISCONNECTED && callback != null) {
                        // El error 133 es habitual en el primer intento: se reintenta una vez.
                        if (!retried) {
                            retried = true;
                            g.close(); gatt = null;
                            BluetoothManager manager = context.getSystemService(BluetoothManager.class);
                            BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
                            if (adapter == null || !adapter.isEnabled()) finish(Result.BLUETOOTH_OFF);
                            else connect(adapter);
                        } else finish(Result.UNREACHABLE);
                    }
                } catch (SecurityException error) { finish(Result.UNREACHABLE); }
            });
        }

        @Override
        @SuppressWarnings({"MissingPermission", "deprecation"})
        public void onServicesDiscovered(BluetoothGatt g, int status) {
            main.post(() -> {
                if (g != gatt) return;
                BluetoothGattService service = status == BluetoothGatt.GATT_SUCCESS ? g.getService(SERVICE) : null;
                BluetoothGattCharacteristic order = service == null ? null : service.getCharacteristic(ORDER);
                if (order == null) { finish(Result.NOT_SUPPORTED); return; }
                byte[] value = {BEEP};
                boolean sent;
                try {
                    if (Build.VERSION.SDK_INT >= 33) {
                        sent = g.writeCharacteristic(order, value, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
                            == BluetoothGatt.GATT_SUCCESS;
                    } else {
                        order.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);
                        order.setValue(value);
                        sent = g.writeCharacteristic(order);
                    }
                } catch (SecurityException error) { sent = false; }
                if (!sent) finish(Result.UNREACHABLE);
            });
        }

        @Override
        public void onCharacteristicWrite(BluetoothGatt g, BluetoothGattCharacteristic characteristic, int status) {
            main.post(() -> {
                if (g != gatt) return;
                finish(status == BluetoothGatt.GATT_SUCCESS ? Result.SOUNDING : Result.UNREACHABLE);
            });
        }
    };

    // ----------------------------------------------------------------
    //
    // # effects: usa el Bluetooth
    // - result: Result
    //     -->
    //         finish() -->
    //
    // Cierra la conexión (el sensor vuelve a medir) y avisa una sola vez.
    //
    // ----------------------------------------------------------------
    @SuppressWarnings("MissingPermission")
    private void finish(Result result) {
        main.removeCallbacks(timeout);
        if (gatt != null) {
            try { gatt.disconnect(); gatt.close(); } catch (SecurityException ignored) { }
            gatt = null;
        }
        Consumer<Result> done = callback;
        callback = null;
        if (done != null) done.accept(result);
    }
}
