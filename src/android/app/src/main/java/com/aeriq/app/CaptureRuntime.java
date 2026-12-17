package com.aeriq.app;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import com.aeriq.app.ble.*;
import com.aeriq.app.data.*;
import java.util.*;

/** Application-scoped capture owner. Only a foreground listener may reference the currently started Activity. */
public final class CaptureRuntime {
    private static CaptureRuntime instance;
    // ----------------------------------------------------------------
    //
    // + context: Contexto
    //     -->
    //         get() --x
    //     <--
    // CaptureRuntime
    //
    // ----------------------------------------------------------------
    public static synchronized CaptureRuntime get(Context context) {
        if (instance == null) instance = new CaptureRuntime(context.getApplicationContext());
        return instance;
    }
    public final AeriqAuthManager auth;
    public final AeriqFieldClient field;
    public final AeriqBleController ble;
    public final ForegroundCaptureLocation location;
    private final Context context;
    private final android.content.SharedPreferences prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private List<OrbAssignment> assignments = Collections.emptyList();
    private Runnable autoSelection;
    // T71: aviso de ozono alto. Su estado (armado o no) es por asignación: al cambiar de sensor empieza de cero.
    private final OzoneAlertNotifier alerts;
    private OzoneAlert ozoneAlert;
    private long ozoneAlertAssignment = -1;
    public boolean enabled;
    public String status = "Envío desactivado";
    // ----------------------------------------------------------------
    //
    // # effects: lee o escribe las preferencias guardadas
    // - context: Contexto
    //     -->
    //         CaptureRuntime() -->
    //
    // ----------------------------------------------------------------
    private CaptureRuntime(Context context) {
        this.context = context;
        prefs = context.getSharedPreferences("aeriq_capture", Context.MODE_PRIVATE);
        auth = new AeriqAuthManager(context);
        field = new AeriqFieldClient(context, auth::sessionToken,
            () -> auth.user != null ? auth.user.id : auth.savedUserId());
        location = new ForegroundCaptureLocation(context);
        alerts = new OzoneAlertNotifier(context);
        ble = new AeriqBleController(context, this::receive);
        ble.onAutoSelect = () -> {
            if (autoSelection != null) autoSelection.run();
            else if (enabled && selected() != null && !selected().simulated) setEnabled(true);
        };
    }
    // ----------------------------------------------------------------
    //
    // +
    //         attach() -->
    //
    // ----------------------------------------------------------------
    public void attach(Runnable selection) { autoSelection = selection; }
    // ----------------------------------------------------------------
    //
    // +
    //         detach() -->
    //
    // ----------------------------------------------------------------
    public void detach() { autoSelection = null; }
    // ----------------------------------------------------------------
    //
    // +
    //         assignments() <--
    //     <--
    // [ OrbAssignment ]
    //
    // ----------------------------------------------------------------
    public List<OrbAssignment> assignments() { return new ArrayList<>(assignments); }
    // ----------------------------------------------------------------
    //
    // + values: [ OrbAssignment ]
    //     -->
    //         assignments() -->
    //
    // ----------------------------------------------------------------
    public void assignments(List<OrbAssignment> values) { assignments = new ArrayList<>(values); }
    // ----------------------------------------------------------------
    //
    // +
    //         selected() <--
    //     <--
    // OrbAssignment
    //
    // ----------------------------------------------------------------
    public OrbAssignment selected() {
        for (OrbAssignment value : assignments) if (value.address.equalsIgnoreCase(ble.selectedAddress)) return value;
        return null;
    }
    // ----------------------------------------------------------------
    //
    // # effects: lee o escribe las preferencias guardadas
    // + value: B
    //     -->
    //         setEnabled() -->
    //
    // ----------------------------------------------------------------
    public void setEnabled(boolean value) {
        enabled = value && selected() != null && !selected().simulated && auth.sessionToken() != null;
        if (enabled) {
            status = "Esperando lecturas · guardado local activado";
            if (location.allowed()) location.start();
            prefs.edit().putBoolean("active", true).putLong("owner", auth.savedUserId())
                .putString("assignment", PayloadCipher.seal(selected().toJson().toString())).apply();
        } else {
            status = "Medición detenida; las lecturas pendientes se conservan";
            location.stop(); prefs.edit().putBoolean("active", false).apply();
        }
    }
    // ----------------------------------------------------------------
    //
    // +
    //         recover() -->
    //     <--
    // B
    //
    // ----------------------------------------------------------------
    public boolean recover() {
        if (enabled) return true;
        if (!prefs.getBoolean("active", false) || auth.sessionToken() == null
            || prefs.getLong("owner", 0) != auth.savedUserId()) return false;
        try {
            OrbAssignment value = OrbAssignment.fromJson(new org.json.JSONObject(PayloadCipher.open(prefs.getString("assignment", "{}"))));
            if (!ble.hasScanPermissions() || !ble.bluetoothEnabled()) return false;
            assignments = Collections.singletonList(value);
            ble.select(value.address);
            setEnabled(true);
            status = "Recuperando sensor; pendientes protegidos en el móvil";
            return enabled;
        } catch (Exception error) { status = "No se pudo recuperar la medición. Abre Mi sensor."; return false; }
    }
    // ----------------------------------------------------------------
    //
    // # effects: usa el Bluetooth
    // +
    //         stop() -->
    //
    // ----------------------------------------------------------------
    public void stop() {
        setEnabled(false); ble.stopScan(); main.removeCallbacks(sync);
    }
    // ----------------------------------------------------------------
    //
    // - reading: LiveMeasurement
    //     -->
    //         receive() -->
    //
    // ----------------------------------------------------------------
    private void receive(LiveMeasurement reading) {
        OrbAssignment assignment = selected();
        if (!enabled || assignment == null || !assignment.address.equalsIgnoreCase(reading.address)) return;
        checkOzone(reading, assignment);
        field.upload(reading, assignment, location.at(reading.receivedAtMillis), text -> status = text);
    }
    /**
     * T71: cada lectura válida de ozono del sensor real pasa por OzoneAlert con los umbrales de su campaña.
     * Las lecturas fuera de rango (HU35) y los sensores simulados no avisan. Si no hay permiso de notificaciones
     * o el aviso está desactivado, no se muestra nada y la medición sigue igual.
     */
    private void checkOzone(LiveMeasurement reading, OrbAssignment assignment) {
        if (reading.reading.typeId != IBeaconParser.O3_ID || !assignment.inRange(IBeaconParser.O3_ID, reading.reading.value)) return;
        if (ozoneAlert == null || ozoneAlertAssignment != assignment.assignmentId) {
            ozoneAlert = new OzoneAlert(assignment.medium, assignment.high, assignment.simulated);
            ozoneAlertAssignment = assignment.assignmentId;
        }
        OzoneAlert.Alert alert = ozoneAlert.onReading(reading.reading.value);
        if (alert != null) alerts.show(alert, assignment.name);
    }
    // ----------------------------------------------------------------
    //
    // +
    //         retry() -->
    //
    // ----------------------------------------------------------------
    public void retry() { field.retryPending(text -> status = text); }
    private final Runnable sync = new Runnable() {
        // ----------------------------------------------------------------
        //
        // # effects: usa el Bluetooth, usa otros hilos o temporizadores
        // +
        //         run() -->
        //
        // ----------------------------------------------------------------
        public void run() {
            if (!enabled) return;
            if (!ble.hasScanPermissions() || !ble.bluetoothEnabled()) {
                status = "Captura interrumpida: revisa Bluetooth y sus permisos";
                ble.stopScan();
            } else if (!ble.scanning) ble.startScan();
            field.flushPending(text -> {
                status = text;
                if (text.contains("HTTP 401")) {
                    stop(); status = "Sesión caducada. Entra para continuar; los pendientes se conservan.";
                    MeasurementService.stop(context);
                }
            });
            main.postDelayed(this, 15_000);
        }
    };
    // ----------------------------------------------------------------
    //
    // +
    //         serviceStarted() <--
    //
    // ----------------------------------------------------------------
    public void serviceStarted() { main.removeCallbacks(sync); if (enabled) sync.run(); }
    // ----------------------------------------------------------------
    //
    // +
    //         serviceRejected() -->
    //
    // ----------------------------------------------------------------
    public void serviceRejected() { status = "Segundo plano no disponible. Mantén la app abierta y revisa permisos."; }
    // ----------------------------------------------------------------
    //
    // # effects: usa el Bluetooth
    // +
    //         serviceDestroyed() -->
    //
    // ----------------------------------------------------------------
    public void serviceDestroyed() {
        main.removeCallbacks(sync);
        if (enabled) {
            enabled = false; ble.stopScan(); location.stop();
            status = "Captura interrumpida por Android. Abre Mi sensor para continuar.";
        }
    }
}
