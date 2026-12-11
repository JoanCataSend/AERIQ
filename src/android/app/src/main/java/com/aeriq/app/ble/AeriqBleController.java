package com.aeriq.app.ble;
/*
 * Fichero: AeriqBleController.java
 * Autor: Codigo Norte
 * Descripción: Escaneo BLE del sensor: filtra sus anuncios, descarta repetidos y entrega lecturas.
 * Fecha: 2026-09-25
 * Copyright (c) 2026 Codigo Norte
 */
import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.*;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelUuid;
import android.os.PowerManager;
import android.os.SystemClock;
import java.util.*;
import java.util.function.Consumer;

@SuppressLint("MissingPermission")
public final class AeriqBleController {
    public static final class FoundDevice {
        public final String address, name;
        public final int rssi;
        public final int diagnostic;
        public final long lastSeen;

        // ----------------------------------------------------------------
        //
        // + address: Text, name: Text, rssi: Z, last_seen: Z, diagnostic: Z
        //     -->
        //         FoundDevice() -->
        //
        // ----------------------------------------------------------------
        FoundDevice(String address, String name, int rssi, long lastSeen, int diagnostic) {
            this.address = address;
            this.name = name;
            this.rssi = rssi;
            this.lastSeen = lastSeen;
            this.diagnostic = diagnostic;
        }
    }

    public String status = "Pulsa Buscar para detectar el sensor";
    public boolean scanning;
    public String selectedAddress;
    public long lastAdvertisementAt;
    public int sensorDiagnostic = -1;
    public int batteryPercent = -1;
    /** El % llega estimado por el sensor (tiempo de uso), no medido. */
    public boolean batteryEstimated;
    public long batteryAt;
    public java.util.function.BiConsumer<String, Integer> onBattery;
    public LiveMeasurement lastO3, lastTemperature;
    public String preferredAddress;
    public Runnable onAutoSelect;
    private final Context context;
    private final Consumer<LiveMeasurement> onReading;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<String, FoundDevice> devices = new HashMap<>();
    // Lecturas ya aceptadas: dirección/tipo/contador -> hora de recepción. Con los lotes de pantalla apagada
    // llegan muchas copias del mismo anuncio y, al cambiar de modo, pueden solaparse con las del escaneo normal.
    private final Map<String, Long> seen = new HashMap<>();
    /** Ventana para considerar repetido un contador: cambia cada ~1,6 s y da la vuelta (0-255) en ~7 min. */
    static final long DUPLICATE_WINDOW_MS = 90_000;
    /**
     * Con la pantalla apagada algunos móviles (Xiaomi/MIUI, OnePlus…) suspenden todo escaneo normal aunque lleve
     * filtro. Lo que sí mantienen es el escaneo por lotes: el chip guarda los anuncios y los entrega cada cierto
     * tiempo (puede ser cada varios minutos), cada uno con su hora real de recepción.
     */
    static final long SCREEN_OFF_REPORT_DELAY_MS = 5_000;
    private BluetoothLeScanner scanner;
    private ScanCallback callback;
    private boolean batched, batchUnsupported;
    private ScanCallback draining; // escaneo por lotes que se está vaciando tras encender la pantalla
    private BroadcastReceiver screen;
    // ----------------------------------------------------------------
    //
    // + context: Contexto
    //     -->
    //         AeriqBleController() -->
    //     <--
    // LiveMeasurement
    //
    // ----------------------------------------------------------------
    public AeriqBleController(Context context, Consumer<LiveMeasurement> onReading) {
        this.context = context;
        this.onReading = onReading;
    }

    // ----------------------------------------------------------------
    //
    // +
    //         devices() <--
    //     <--
    // [ FoundDevice ]
    //
    // ----------------------------------------------------------------
    public List<FoundDevice> devices() {
        List<FoundDevice> result = new ArrayList<>(devices.values());
        result.sort(Comparator.comparingLong((FoundDevice device) -> device.lastSeen).reversed());
        return result;
    }

    // ----------------------------------------------------------------
    //
    // +
    //         requiredScanPermissions() --x
    //     <--
    // [ Text ]
    //
    // ----------------------------------------------------------------
    public String[] requiredScanPermissions() {
        return Build.VERSION.SDK_INT >= 31
            ? new String[]{Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT}
            : new String[]{Manifest.permission.ACCESS_FINE_LOCATION};
    }

    // ----------------------------------------------------------------
    //
    // +
    //         hasScanPermissions() <--
    //     <--
    // B
    //
    // ----------------------------------------------------------------
    public boolean hasScanPermissions() {
        for (String permission : requiredScanPermissions()) {
            if (context.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) return false;
        }
        return true;
    }

    // ----------------------------------------------------------------
    //
    // # effects: usa el Bluetooth
    // -
    //         adapter() -->
    //     <--
    // BluetoothAdapter
    //
    // ----------------------------------------------------------------
    private BluetoothAdapter adapter() {
        BluetoothManager manager = context.getSystemService(BluetoothManager.class);
        return manager == null ? null : manager.getAdapter();
    }

    // ----------------------------------------------------------------
    //
    // # effects: usa el Bluetooth
    // +
    //         bluetoothEnabled() -->
    //     <--
    // B
    //
    // ----------------------------------------------------------------
    public boolean bluetoothEnabled() {
        try {
            BluetoothAdapter adapter = adapter();
            return adapter != null && adapter.isEnabled();
        } catch (SecurityException error) {
            return false;
        }
    }

    // ----------------------------------------------------------------
    //
    // # effects: usa el Bluetooth
    // +
    //         startScan() -->
    //
    // ----------------------------------------------------------------
    public void startScan() {
        if (scanning) return;
        if (!hasScanPermissions() || !bluetoothEnabled()) {
            status = "Activa Bluetooth y concede los permisos";
            return;
        }
        watchScreen();
        begin(!screenOn());
    }

    // ----------------------------------------------------------------
    //
    // -
    //         screenOn() <--
    //     <--
    // B
    //
    // Indica si la pantalla está encendida.
    //
    // ----------------------------------------------------------------
    private boolean screenOn() {
        PowerManager power = context.getSystemService(PowerManager.class);
        return power == null || power.isInteractive();
    }

    // ----------------------------------------------------------------
    //
    // -
    //         watchScreen() -->
    //
    // Al apagar o encender la pantalla rehace el escaneo en el modo adecuado (por lotes o normal).
    //
    // ----------------------------------------------------------------
    private void watchScreen() {
        if (screen != null) return;
        screen = new BroadcastReceiver() {
            // ----------------------------------------------------------------
            //
            // + c: Contexto, intent: Intencion
            //     -->
            //         onReceive() <--
            //
            // ----------------------------------------------------------------
            @Override public void onReceive(Context c, Intent intent) {
                if (!scanning) return;
                boolean off = Intent.ACTION_SCREEN_OFF.equals(intent.getAction());
                if (off == batched) return;
                end();
                begin(off);
            }
        };
        IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        context.registerReceiver(screen, filter);
    }

    // ----------------------------------------------------------------
    //
    // # effects: usa el Bluetooth
    // - screen_off: B
    //     -->
    //         begin() -->
    //
    // Inicia el escaneo filtrado: normal con la pantalla encendida y por lotes con ella apagada.
    //
    // ----------------------------------------------------------------
    private void begin(boolean screenOff) {
        try {
            BluetoothAdapter adapter = adapter();
            scanner = adapter == null ? null : adapter.getBluetoothLeScanner();
            if (scanner == null) {
                status = "Escáner BLE no disponible";
                return;
            }
            boolean useBatch = screenOff && !batchUnsupported && adapter.isOffloadedScanBatchingSupported();
            ScanCallback scan = new ScanCallback() {
                // ----------------------------------------------------------------
                //
                // + callback_type: Z, result: ScanResult
                //     -->
                //         onScanResult() <--
                //
                // ----------------------------------------------------------------
                @Override public void onScanResult(int callbackType, ScanResult result) {
                    handle(this, result);
                }

                // ----------------------------------------------------------------
                //
                // + results: [ ScanResult ]
                //     -->
                //         onBatchScanResults() <--
                //
                // Anuncios guardados por el chip con la pantalla apagada, en orden de recepción.
                //
                // ----------------------------------------------------------------
                @Override public void onBatchScanResults(List<ScanResult> results) {
                    for (ScanResult result : results) handle(this, result);
                }

                // ----------------------------------------------------------------
                //
                // + code: Z
                //     -->
                //         onScanFailed() -->
                //
                // ----------------------------------------------------------------
                @Override public void onScanFailed(int code) {
                    main.post(() -> {
                        if (callback != this) return;
                        callback = null;
                        if (useBatch) { // el chip no admite lotes: se sigue con el escaneo normal
                            batchUnsupported = true;
                            begin(false);
                            return;
                        }
                        scanning = false;
                        status = "Error al buscar sensores BLE: " + code;
                    });
                }
            };
            ScanFilter filter = new ScanFilter.Builder()
                .setManufacturerData(IBeaconParser.APPLE_MANUFACTURER_ID, new byte[]{2, 21}).build();
            // Escucha continua también en lotes: en bajo consumo (5 % del tiempo) se perdía más de la mitad de
            // las lecturas (comprobado: ~16/min frente a ~37/min con la pantalla encendida).
            ScanSettings.Builder settings = new ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY);
            if (useBatch) settings.setReportDelay(SCREEN_OFF_REPORT_DELAY_MS);
            scanner.startScan(Collections.singletonList(filter), settings.build(), scan);
            callback = scan;
            batched = useBatch;
            scanning = true;
            status = "Buscando sensores por BLE…";
        } catch (SecurityException | IllegalStateException error) {
            status = "No se puede iniciar el escaneo: " + error.getMessage();
        }
    }

    // ----------------------------------------------------------------
    //
    // - result: ScanResult
    //     -->
    //         handle() -->
    //
    // Interpreta un anuncio (suelto o de un lote) con la hora a la que lo recibió el móvil.
    //
    // ----------------------------------------------------------------
    private void handle(ScanCallback owner, ScanResult result) {
        ScanRecord record = result.getScanRecord();
        if (record == null || result.getDevice() == null) return;
        byte[] data = record.getManufacturerSpecificData(IBeaconParser.APPLE_MANUFACTURER_ID);
        BeaconReading measurement = IBeaconParser.parse(data);
        BeaconReading status = measurement != null ? null : IBeaconParser.parseStatus(data);
        BeaconReading reading = measurement != null ? measurement
            : status != null ? status : IBeaconParser.parseBattery(data);
        if (reading == null) return;
        String address = result.getDevice().getAddress();
        long received = receivedAt(result.getTimestampNanos(), SystemClock.elapsedRealtimeNanos(), System.currentTimeMillis());
        main.post(() -> {
            if (callback == owner || draining == owner) accept(record, address, result.getRssi(), reading, received);
        });
    }

    // ----------------------------------------------------------------
    //
    // + timestamp_nanos: Z, now_nanos: Z, now_millis: Z
    //     -->
    //         receivedAt() --x
    //     <--
    // Z
    //
    // Hora real (UTC, ms) a la que llegó el anuncio. En los lotes puede ser minutos antes de entregarse.
    //
    // ----------------------------------------------------------------
    static long receivedAt(long timestampNanos, long nowNanos, long nowMillis) {
        long age = (nowNanos - timestampNanos) / 1_000_000L;
        return age > 0 && age < 60 * 60_000L ? nowMillis - age : nowMillis;
    }

    // ----------------------------------------------------------------
    //
    // + seen: Map[ Text, Z ], key: Text, received: Z
    //     -->
    //         duplicate() --x
    //     <--
    // B
    //
    // Indica si esa lectura (dirección/tipo/contador) ya se aceptó hace poco y la registra si no.
    //
    // ----------------------------------------------------------------
    static boolean duplicate(Map<String, Long> seen, String key, long received) {
        Long previous = seen.get(key);
        if (previous != null && Math.abs(received - previous) < DUPLICATE_WINDOW_MS) return true;
        if (seen.size() > 2000) seen.values().removeIf(at -> Math.abs(received - at) > DUPLICATE_WINDOW_MS);
        seen.put(key, received);
        return false;
    }

    // ----------------------------------------------------------------
    //
    // - record: ScanRecord, address: Text, rssi: Z, reading: BeaconReading, received: Z
    //     -->
    //         accept() -->
    //
    // ----------------------------------------------------------------
    private void accept(ScanRecord record, String address, int rssi, BeaconReading reading, long received) {
        String name = record.getDeviceName();
        int diagnostic = reading.typeId == IBeaconParser.STATUS_ID ? reading.value
            : IBeaconParser.parseDiagnostic(record.getServiceData(ParcelUuid.fromString(IBeaconParser.STATUS_UUID)), reading.counter);
        devices.put(address, new FoundDevice(address, name == null ? "sensor" : name, rssi, received, diagnostic));
        if (selectedAddress == null && address.equalsIgnoreCase(preferredAddress)) {
            select(address);
            if (onAutoSelect != null) onAutoSelect.run();
        }
        if (selectedAddress == null) {
            status = reading.typeId == IBeaconParser.STATUS_ID
                ? "sensor detectado, con error de lectura (estado 0x" + Integer.toHexString(reading.value) + "). Selecciónalo para diagnosticar."
                : "sensor detectado. Selecciónalo para recibir mediciones.";
        }
        if (!address.equalsIgnoreCase(selectedAddress)) return;
        lastAdvertisementAt = Math.max(lastAdvertisementAt, received);
        sensorDiagnostic = diagnostic;
        if (reading.typeId == IBeaconParser.BATTERY_ID) {
            // La batería es estado del sensor: se muestra y se envía aparte, nunca como medición.
            batteryPercent = reading.value;
            batteryEstimated = reading.estimated;
            batteryAt = received;
            if (onBattery != null) onBattery.accept(address, reading.value);
            return;
        }
        if (reading.typeId == IBeaconParser.STATUS_ID) {
            lastO3 = null;
            lastTemperature = null;
            seen.clear();
            status = "sensor detectado, pero sin medición válida. Estado 0x"
                + Integer.toHexString(reading.value) + ". Revisa el monitor serie y el cableado.";
            return; // Nunca enviar banderas de diagnóstico a la API como temperatura/O3.
        }
        if (duplicate(seen, address + "/" + reading.typeId + "/" + reading.counter, received)) return;
        LiveMeasurement live = new LiveMeasurement(address, reading, rssi, received);
        // Un lote trae lecturas antiguas: lo que se muestra es siempre la más reciente.
        if (reading.typeId == IBeaconParser.O3_ID) { if (lastO3 == null || received >= lastO3.receivedAtMillis) lastO3 = live; }
        else if (lastTemperature == null || received >= lastTemperature.receivedAtMillis) lastTemperature = live;
        status = "Recibiendo mediciones del sensor seleccionado";
        onReading.accept(live);
    }

    // ----------------------------------------------------------------
    //
    // +
    //         stopScan() -->
    //
    // ----------------------------------------------------------------
    public void stopScan() {
        end();
        if (screen != null) {
            try { context.unregisterReceiver(screen); } catch (IllegalArgumentException ignored) {}
            screen = null;
        }
        scanning = false;
        status = "Escaneo detenido";
    }

    // ----------------------------------------------------------------
    //
    // # effects: usa el Bluetooth, usa otros hilos o temporizadores
    // -
    //         end() -->
    //
    // Detiene el escaneo en curso (al parar o al cambiar de modo). Un lote pendiente se entrega antes.
    //
    // ----------------------------------------------------------------
    private void end() {
        ScanCallback old = callback;
        BluetoothLeScanner oldScanner = scanner;
        callback = null;
        if (old != null && oldScanner != null) {
            if (batched) {
                // Se pide el lote pendiente y se deja unos segundos para que llegue antes de parar.
                draining = old;
                try { oldScanner.flushPendingScanResults(old); } catch (SecurityException | IllegalStateException ignored) {}
                main.postDelayed(() -> {
                    try { oldScanner.stopScan(old); } catch (SecurityException | IllegalStateException ignored) {}
                    if (draining == old) draining = null;
                }, 3000);
            } else {
                try { oldScanner.stopScan(old); } catch (SecurityException | IllegalStateException ignored) {}
            }
        }
        batched = false;
    }

    // ----------------------------------------------------------------
    //
    // + address: Text
    //     -->
    //         select() -->
    //
    // ----------------------------------------------------------------
    public void select(String address) {
        if (!devices.containsKey(address)) return;
        if (address.equalsIgnoreCase(selectedAddress)) return;
        unlink();
        selectedAddress = address;
        status = "sensor seleccionado. Esperando nueva medición…";
    }

    // ----------------------------------------------------------------
    //
    // +
    //         unlink() -->
    //
    // ----------------------------------------------------------------
    public void unlink() {
        selectedAddress = null;
        lastAdvertisementAt = 0;
        sensorDiagnostic = -1;
        batteryPercent = -1;
        batteryEstimated = false;
        batteryAt = 0;
        lastO3 = null;
        lastTemperature = null;
        seen.clear();
        status = "sensor desvinculado de esta sesión";
    }
}
