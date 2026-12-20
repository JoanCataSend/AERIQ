package com.aeriq.app;
/*
 * Fichero: MainActivity.java
 * Autor: Codigo Norte
 * Descripción: Actividad principal: navegación entre pestañas, permisos, sesión y coordinación de la medición.
 * Fecha: 2026-09-25
 * Copyright (c) 2026 Codigo Norte
 */
import android.Manifest;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.content.Intent;
import android.net.Uri;
import android.os.*;

import android.view.Gravity;
import android.view.View;
import android.widget.*;
import com.aeriq.app.ble.*;
import com.aeriq.app.data.*;
import com.aeriq.app.ui.*;
import javax.crypto.Cipher;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

public final class MainActivity extends androidx.fragment.app.FragmentActivity {
    public enum Screen {
        LOGIN, FORGOT, RESET, MAP, LEARN, SENSOR, LINK, HISTORY,
        CONFIG, COMPARE, SERVICES, ACCOUNT, EDIT_PROFILE, CHANGE_PASSWORD, PANEL, ASSIGN, NOTICES, NOTICE, NOTICE_NEW, PRIVACY, ASSISTANT
    }
    private static final EnumSet<Screen> SENSOR_SCREENS = EnumSet.of(Screen.SENSOR, Screen.LINK, Screen.HISTORY, Screen.CONFIG);
    private static final EnumSet<Screen> NOTICE_SCREENS = EnumSet.of(Screen.NOTICES, Screen.NOTICE, Screen.NOTICE_NEW);
    private static final EnumSet<Screen> PUBLIC = EnumSet.of(
        Screen.LOGIN, Screen.FORGOT, Screen.RESET, Screen.MAP, Screen.LEARN, Screen.COMPARE, Screen.PRIVACY, Screen.ASSISTANT);
    private static final int BLE_PERMISSION = 1, ENABLE_BLUETOOTH = 2, GPS_CAPTURE = 3, GPS_MAP = 4, EXPORT = 5, EXPORT_PDF = 6, NOTIFICATIONS = 7, EXPORT_HTML = 8;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService maps = Executors.newSingleThreadExecutor();
    private Screen current = Screen.LOGIN;
    private Views ui;
    private ScreenState screenState;
    private CaptureRuntime capture;
    private String renderedKey = "";
    private boolean rail;
    private boolean renderedBusy;
    private AeriqAuthManager auth;
    private AppPrefs prefs;
    private BiometricAccessStore biometricAccess;
    private AeriqFieldClient field;
    private AeriqBleController ble;
    private SensorFinder finder; // «Encontrar el sensor»: conexión breve para que pite.
    private ForegroundCaptureLocation location;
    private PublicMapScreen mapScreen;
    private LinearLayout root, body, header, navigation;
    private FrameLayout appFrame, stage; // contenedor a pantalla completa (mapa)
    private ScrollView scroll;
    private View navigationFade;
    private int systemBottom, keyboardBottom;
    private boolean sharing, started, restoring = true;
    // Medición en segundo plano: cada permiso o aviso se pide una vez por apertura de la app.
    private boolean notificationsAsked, backgroundAdvised, locationAsking, explainingCapture, discardApproved;
    private long lastSyncAt;
    private List<OrbAssignment> assignments = Collections.emptyList();
    private List<StoredReading> history = Collections.emptyList();
    private String assignmentStatus = "Esperando cuenta autorizada";
    private String historyStatus = "Consulta el historial de tu campaña";
    // T72: resumen de actividad (horas, km, mediciones) y el periodo elegido (0 = 7 días, 1 = 30 días, 2 = total).
    private ActivitySummary activitySummary;
    private int activityPeriod;
    private String serverStatus = "Envío desactivado";
    private List<StoredReading> exportRows;
    private String exportTitle = "", exportOrganization = "", exportCoverage = "";
    private Runnable updateLive;
    private final Runnable tick = new Runnable() {
        // ----------------------------------------------------------------
        //
        // # effects: usa otros hilos o temporizadores
        // +
        //         run() -->
        //
        // ----------------------------------------------------------------
        @Override public void run() {
            // Con la app en segundo plano (midiendo) solo se reintentan los envíos: la pantalla no se toca.
            if (started && screenState.map.containsKey("auth_result_screen")) {
                String target = screenState.map.getString("auth_result_screen"); screenState.map.remove("auth_result_screen");
                go(Screen.valueOf(target));
            }
            sharing = capture.enabled;
            serverStatus = capture.status;
            if (started && NOTICE_SCREENS.contains(current) && renderedBusy != operationBusy()) render();
            if (started && updateLive != null) updateLive.run();
            long now = android.os.SystemClock.elapsedRealtime();
            if (workerAccount() && now - lastSyncAt >= 30000) {
                lastSyncAt = now;
                field.flushPending(status -> capture.status = status);
                if (started && (current == Screen.SENSOR || current == Screen.HISTORY)) refreshHistory();
            }
            main.postDelayed(this, 1000);
        }
    };

    // ================================================================
    // BLOQUE · Ciclo de vida y navegación
    // Este bloque: arranque, guardado del estado y cambio entre pestañas.
    // ================================================================
    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // + state: Datos
    //     -->
    //         onCreate() -->
    //
    // ----------------------------------------------------------------
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::navigateBack);
        }
        getWindow().setStatusBarColor(Views.BACKGROUND);
        getWindow().setNavigationBarColor(Views.BACKGROUND);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
            | (Build.VERSION.SDK_INT >= 26 ? View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0));
        ui = new Views(this);
        screenState = new androidx.lifecycle.ViewModelProvider(this).get(ScreenState.class);
        screenState.restore(state);
        capture = CaptureRuntime.get(this);
        auth = capture.auth;
        prefs = new AppPrefs(this);
        biometricAccess = new BiometricAccessStore(this);
        field = capture.field;
        location = capture.location;
        ble = capture.ble;
        sharing = capture.enabled;
        assignments = capture.assignments();
        // «Parar de medir» desde la notificación fija.
        capture.attach(() -> {
            OrbAssignment sensor = selected();
            setSharing(sensor != null && !sensor.simulated);
            if (current == Screen.SENSOR || current == Screen.LINK) render();
        });
        if (state != null) {
            noticeId = state.getLong("notice_id", 0);
            // Una pantalla guardada que ya no existe (por ejemplo, la antigua Premium) vuelve al inicio de sesión.
            try { current = Screen.valueOf(state.getString("screen", Screen.LOGIN.name())); }
            catch (IllegalArgumentException removed) { current = Screen.LOGIN; }
        }
        setContentView(R.layout.activity_main);
        root = findViewById(R.id.shell);
        appFrame = findViewById(R.id.app_frame);
        navigationFade = new View(this);
        navigationFade.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        navigationFade.setBackground(new android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{0x00f5f8f6, 0xe6f5f8f6, Views.BACKGROUND}));
        FrameLayout.LayoutParams fadeParams = new FrameLayout.LayoutParams(-1, ui.dp(120), Gravity.BOTTOM);
        appFrame.addView(navigationFade, appFrame.getChildCount() - 1, fadeParams);
        header = findViewById(R.id.header);
        navigation = findViewById(R.id.navigation);
        scroll = findViewById(R.id.scroll);
        body = findViewById(R.id.content);
        stage = new FrameLayout(this);
        stage.setVisibility(View.GONE);
        root.addView(stage, root.indexOfChild(scroll) + 1, new LinearLayout.LayoutParams(-1, 0, 1));
        appFrame.setOnApplyWindowInsetsListener((view, insets) -> {
            systemBottom = insets.getStableInsetBottom();
            keyboardBottom = insets.getSystemWindowInsetBottom() > systemBottom + ui.dp(100)
                ? insets.getSystemWindowInsetBottom() : 0;
            root.setTag(new int[]{insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(), insets.getSystemWindowInsetRight()});
            applyShellPadding();
            FrameLayout.LayoutParams navParams = (FrameLayout.LayoutParams) navigation.getLayoutParams();
            navParams.setMargins(ui.dp(16) + insets.getSystemWindowInsetLeft(), 0,
                ui.dp(16) + insets.getSystemWindowInsetRight(), rail ? 0 : systemBottom + ui.dp(12));
            navigation.setLayoutParams(navParams);
            updateContentInsets();
            return insets.consumeSystemWindowInsets();
        });
        navigation.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) -> {
            if (b - t != ob - ot) updateContentInsets();
        });
        scroll.setClipToPadding(false);
        ui.add(body, new ProgressBar(this));
        // HU34/HU33: la animación sale en cada arranque nuevo (no al recrear la actividad); después, el tutorial si nunca se vio.
        if (state == null) showIntro();
        if (capture.enabled && auth.user != null) {
            restoring = false; go(current.ordinal() <= Screen.RESET.ordinal() ? Screen.MAP : current);
            refreshWorker(); return;
        }
        long biometricUserId = auth.savedUserId();
        boolean legacyBiometric = prefs.consumeLegacyFingerprint(biometricUserId);
        if (legacyBiometric && !biometricAccess.hasEnrollment(biometricUserId) && auth.sessionToken() != null) {
            auth.clearLocalSession();
            restoring = false;
            current = Screen.LOGIN;
            render();
            message("Por seguridad, vuelve a entrar con tu correo y activa de nuevo el acceso biométrico.", TONE_WARN);
            return;
        }
        if (biometricAccess.hasEnrollment(biometricUserId) && auth.sessionToken() != null) {
            try {
                biometricAccess.beginUnlock(biometricUserId);
            } catch (Exception invalidKey) {
                biometricAccess.disable(biometricUserId);
                auth.clearLocalSession();
                restoring = false;
                current = Screen.LOGIN;
                render();
                message("La biometría registrada cambió o ya no está disponible. Entra con tu correo y actívala de nuevo.", TONE_WARN);
                return;
            }
            // Con "Acceso con huella" la sesión guardada solo se abre tras verificar la huella.
            restoring = false;
            current = Screen.LOGIN;
            render();
            return;
        }
        auth.restore(result -> {
            restoring = false;
            if (!result.message.isEmpty() && !result.success) message(result.message, TONE_ERROR);
            if (auth.user != null && current.ordinal() <= Screen.RESET.ordinal()) current = Screen.MAP;
            go(current);
            refreshWorker();
        });
    }

    // ----------------------------------------------------------------
    //
    // + state: Datos
    //     -->
    //         onSaveInstanceState() <--
    //
    // ----------------------------------------------------------------
    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("screen", current.name());
        state.putLong("notice_id", noticeId);
        if (mapScreen != null) mapScreen.saveState();
        screenState.save(state);
    }

    // ----------------------------------------------------------------
    //
    // # effects: usa el Bluetooth, modifica la interfaz
    // + destination: Screen
    //     -->
    //         go() -->
    //
    // ----------------------------------------------------------------
    public void go(Screen destination) {
        if (!discardApproved && destination != current && current == Screen.EDIT_PROFILE && screenState.dirty(draftKey())) {
            final Screen target = destination;
            new android.app.AlertDialog.Builder(this).setTitle("Cambios sin guardar")
                .setMessage("Puedes seguir editando o descartar los cambios de tu perfil.")
                .setNegativeButton("Seguir editando", null)
                .setPositiveButton("Descartar", (dialog, which) -> { screenState.clear(draftKey()); discardApproved = true; go(target); discardApproved = false; }).show();
            return;
        }
        if (auth.user != null && auth.user.mustChangePassword) destination = Screen.CHANGE_PASSWORD;
        else if (auth.user == null && !PUBLIC.contains(destination)) {
            destination = Screen.LOGIN;
            message("Inicia sesión con la cuenta de tu organización para usar tu sensor.", TONE_WARN);
        } else if (auth.user != null && !auth.user.collects() && SENSOR_SCREENS.contains(destination)) {
            // Los administradores no miden: su pestaña es Panel (gestión en la web).
            destination = auth.user.manages() ? Screen.PANEL : Screen.ACCOUNT;
        } else if (destination == Screen.PANEL && (auth.user == null || !auth.user.manages())) {
            destination = auth.user == null ? Screen.LOGIN : Screen.SENSOR;
        } else if (destination == Screen.ASSIGN && (auth.user == null
            || !auth.user.can(AeriqAuthManager.User.PERMISSION_TEAM))) {
            // Asignar sensor es del admin de campaña, como «Registrar sensor» en el panel web.
            destination = auth.user == null ? Screen.LOGIN : Screen.PANEL;
        } else if (NOTICE_SCREENS.contains(destination) && !noticesAvailable()) {
            destination = Screen.ACCOUNT;
        } else if (destination == Screen.NOTICE && noticeId == 0) {
            destination = Screen.NOTICES;
        }
        if (destination == Screen.NOTICES && current != Screen.NOTICES) refreshNotices();
        // Al salir de Asignar sensor se deja de buscar por Bluetooth: el admin no recibe lecturas.
        if (current == Screen.ASSIGN && destination != Screen.ASSIGN && ble.scanning) ble.stopScan();
        if (destination == Screen.ASSIGN && current != Screen.ASSIGN) refreshTeam();
        if (current != destination || body.getChildCount() == 0 || mapScreen == null) {
            boolean enteringLink = destination == Screen.LINK && current != Screen.LINK;
            current = destination;
            render();
            // Al abrir "Vincular sensor" se empieza a buscar directamente, como en el diseño.
            if (enteringLink && !ble.scanning) toggleScan();
        }
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // -
    //         render() -->
    //     <--
    // 0 | IllegalStateException
    //
    // Construye o actualiza la interfaz con los datos actuales.
    //
    // ----------------------------------------------------------------
    private void render() {
        if (restoring || isDestroyed()) return;
        if (mapScreen != null) {
            mapScreen.close();
            mapScreen = null;
        }
        updateLive = null;
        screenState.assistant.listen(null);
        header.removeAllViews();
        navigation.removeAllViews();
        if (renderedKey != null && scroll.getVisibility() == View.VISIBLE) screenState.map.putInt("scroll:" + renderedKey, scroll.getScrollY());
        body.removeAllViews();
        stage.removeAllViews();
        stage.setVisibility(View.GONE);
        scroll.setVisibility(View.VISIBLE);
        scroll.scrollTo(0, 0);
        boolean form = current.ordinal() <= Screen.RESET.ordinal()
            || current == Screen.EDIT_PROFILE || current == Screen.CHANGE_PASSWORD;
        // El chat no lleva barra: solo se vuelve al mapa.
        navigation.setVisibility(form || current == Screen.ASSISTANT ? View.GONE : View.VISIBLE);
        updateContentInsets();
        header.setVisibility(form ? View.GONE : View.VISIBLE);
        if (form) {
            new AuthScreens(this, ui, auth).show(current, body);
            bindScreenState();
            return;
        }
        if (current != Screen.ASSISTANT) showNavigation();
        WorkScreens work = new WorkScreens(this, ui);
        DesignScreens design = new DesignScreens(this, ui);
        switch (current) {
            case MAP:
                title("Mapa de ozono", null, "Lista", "Ver mediciones del mapa en una lista accesible",
                    () -> { if (mapScreen != null) mapScreen.showMeasurementsList(); });
                scroll.setVisibility(View.GONE);
                stage.setVisibility(View.VISIBLE);
                mapScreen = new PublicMapScreen(this, ui, stage, maps);
                mapScreen.setNavigationClearance(navigationClearance());
                if (started) mapScreen.resume();
                break;
            case ASSISTANT:
                title("Asistente", Screen.MAP);
                scroll.setVisibility(View.GONE);
                stage.setVisibility(View.VISIBLE);
                screenState.assistant.claim(auth.user == null ? 0 : auth.user.id);
                new AssistantScreen(this, ui, stage, screenState.assistant, () -> auth.user == null ? null : auth.sessionToken());
                break;
            case LEARN:
                title("Aprende", null);
                design.learn(body);
                break;
            case SENSOR:
                title("Mi sensor", null);
                work.sensor(body, ble, assignments, assignmentStatus, serverStatus, sharing, history);
                break;
            case LINK:
                title("Vincular sensor", Screen.SENSOR);
                work.link(body, ble, assignments);
                break;
            case HISTORY:
                title("Historial", Screen.SENSOR);
                design.history(body, history, historyStatus, selected());
                break;
            case CONFIG:
                title("Detalles del sensor", Screen.SENSOR);
                design.details(body, ble, selected(), location.allowed(), backgroundAllowed());
                break;
            case COMPARE:
                title("Comparar zonas", Screen.MAP);
                design.compare(body, maps);
                break;
            case SERVICES:
                title("Ayuda y contacto", Screen.ACCOUNT);
                work.services(body);
                break;
            case PANEL:
                title("Panel", null);
                work.panel(body, auth.user);
                break;
            case ASSIGN:
                title("Asignar sensor", Screen.PANEL);
                work.assign(body, ble, team, teamStatus);
                break;
            case NOTICES:
                title("Mensajería", Screen.ACCOUNT);
                noticeScreens().inbox(body, noticeInbox, noticeStatus);
                break;
            case NOTICE:
                title("Mensaje", Screen.NOTICES);
                noticeScreens().conversation(body, noticeConversation, noticeStatus);
                break;
            case NOTICE_NEW:
                title("Nuevo mensaje", Screen.NOTICES);
                noticeScreens().compose(body, noticeInbox);
                break;
            case PRIVACY:
                title("Privacidad y datos", signedIn() ? Screen.ACCOUNT : Screen.LOGIN);
                PrivacyScreen.show(this, ui, body);
                break;
            case ACCOUNT:
                title("Cuenta", null);
                design.account(body, auth.user, selected(), sharing, prefs);
                break;
            default:
                throw new IllegalStateException(current.name());
        }
        bindScreenState();
    }

    // ================================================================
    // BLOQUE · Estado de pantalla y márgenes
    // Este bloque: borradores de formularios, pantallas ocupadas y márgenes con la barra de navegación.
    // ================================================================
    // ----------------------------------------------------------------
    //
    // +
    //         screenState() <--
    //     <--
    // ScreenState
    //
    // ----------------------------------------------------------------
    public ScreenState screenState() { return screenState; }
    // ----------------------------------------------------------------
    //
    // -
    //         draftKey() <--
    //     <--
    // Text
    //
    // ----------------------------------------------------------------
    private String draftKey() { return (auth.user == null ? 0 : auth.user.id) + ":" + current.name()
        + (current == Screen.NOTICE ? ":" + noticeId : ""); }
    // ----------------------------------------------------------------
    //
    // -
    //         bindScreenState() -->
    //
    // ----------------------------------------------------------------
    private void bindScreenState() {
        renderedKey = draftKey();
        renderedBusy = operationBusy();
        screenState.bind(renderedKey, body);
        setSendingButtons(operationBusy());
        int savedScroll = screenState.map.getInt("scroll:" + renderedKey, 0);
        scroll.post(() -> scroll.scrollTo(0, savedScroll));
        String status = screenState.messages.get(renderedKey);
        if (status != null && !status.isEmpty()) ui.note(body, status);
    }
    // ----------------------------------------------------------------
    //
    // + action: Text, next: Screen, result: Result
    //     -->
    //         authFeedback() <--
    //
    // ----------------------------------------------------------------
    public void authFeedback(String action, Screen next, AeriqAuthManager.Result result) {
        Screen destination = result.success && next != null ? next : current;
        String key = (auth.user == null ? 0 : auth.user.id) + ":" + destination.name();
        screenState.messages.put(key, result.message);
        if (result.success && "change-password".equals(action)) screenState.messages.put(key, result.message + " Si usabas huella o cara, actívala de nuevo desde Cuenta.");
        if (isDestroyed()) { screenState.map.putString("auth_result_screen", destination.name()); return; }
        if (result.success && next != null) go(next);
    }
    // ----------------------------------------------------------------
    //
    // + key: Text, form: Vista
    //     -->
    //         bindDraft() <--
    //
    // ----------------------------------------------------------------
    public void bindDraft(String key, View form) { screenState.bind((auth.user == null ? 0 : auth.user.id) + ":" + key, form); }
    // ----------------------------------------------------------------
    //
    // +
    //         clearCurrentDraft() -->
    //
    // ----------------------------------------------------------------
    public void clearCurrentDraft() { screenState.clear(renderedKey == null ? draftKey() : renderedKey); }
    // ----------------------------------------------------------------
    //
    // +
    //         operationBusy() <--
    //     <--
    // B
    //
    // ----------------------------------------------------------------
    public boolean operationBusy() { return screenState.sending.contains(draftKey()); }

    // ----------------------------------------------------------------
    //
    // -
    //         applyShellPadding() <--
    //
    // ----------------------------------------------------------------
    /** Espacio seguro para desplazar el contenido por encima de la barra flotante. */
    private void applyShellPadding() {
        int[] inset = root.getTag() instanceof int[] ? (int[]) root.getTag() : new int[]{0,0,0};
        boolean side = rail && navigation.getVisibility() == View.VISIBLE;
        root.setPadding(inset[0] + (side ? ui.dp(144) : 0), inset[1], inset[2], 0);
        android.widget.FrameLayout.LayoutParams contentParams = (android.widget.FrameLayout.LayoutParams) body.getLayoutParams();
        int available = getResources().getDisplayMetrics().widthPixels - root.getPaddingLeft() - root.getPaddingRight();
        contentParams.width = Math.min(available, ui.dp(760));
        contentParams.gravity = Gravity.CENTER_HORIZONTAL;
        body.setLayoutParams(contentParams);
    }

    // ----------------------------------------------------------------
    //
    // -
    //         navigationClearance() <--
    //     <--
    // Z
    //
    // ----------------------------------------------------------------
    private int navigationClearance() {
        return rail ? systemBottom + ui.dp(16)
            : systemBottom + Math.max(navigation.getHeight(), ui.dp(66)) + ui.dp(24);
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // -
    //         updateContentInsets() -->
    //
    // ----------------------------------------------------------------
    private void updateContentInsets() {
        boolean form = navigation.getVisibility() == View.GONE;
        applyShellPadding();
        int bottom = keyboardBottom > 0 ? keyboardBottom
            : form ? systemBottom : navigationClearance();
        scroll.setPadding(0, 0, 0, bottom);
        stage.setPadding(0, 0, 0, current == Screen.ASSISTANT ? bottom : 0);
        if (keyboardBottom > 0) scroll.post(() -> {
            View focus = scroll.findFocus();
            if (focus != null && focus != scroll) focus.requestRectangleOnScreen(
                new android.graphics.Rect(0, 0, focus.getWidth(), focus.getHeight()), true);
        });
        navigationFade.setVisibility(form || rail || current == Screen.MAP || keyboardBottom > 0 ? View.GONE : View.VISIBLE);
        FrameLayout.LayoutParams fadeParams = (FrameLayout.LayoutParams) navigationFade.getLayoutParams();
        int fadeHeight = navigationClearance() + ui.dp(12);
        if (fadeParams.height != fadeHeight) {
            fadeParams.height = fadeHeight;
            navigationFade.setLayoutParams(fadeParams);
        }
        if (mapScreen != null) mapScreen.setNavigationClearance(navigationClearance());
    }

    // ----------------------------------------------------------------
    //
    // + title: Text, back: Screen
    //     -->
    //         title() <--
    //
    // ----------------------------------------------------------------
    public void title(String title, Screen back) { title(title, back, 0, null); }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // + title: Text, back: Screen, right_icon: Z
    //     -->
    //         title() -->
    //
    // ----------------------------------------------------------------
    public void title(String title, Screen back, int rightIcon, Runnable rightAction) {
        titleStart(title, back);
        if (rightIcon != 0) {
            ImageView right = ui.image(rightIcon, 28, 28);
            right.setPadding(ui.dp(10), ui.dp(10), ui.dp(10), ui.dp(10));
            right.setColorFilter(Views.INK);
            right.setOnClickListener(view -> rightAction.run());
            header.addView(right, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        } else {
            View right = new View(this);
            header.addView(right, new LinearLayout.LayoutParams(ui.dp(12), ui.dp(48)));
        }
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // + title: Text, back: Screen, right_text: Text, description: Text
    //     -->
    //         title() -->
    //
    // ----------------------------------------------------------------
    /** Cabecera con una acción de texto a la derecha (sin fondo), como «Lista» en el mapa. */
    public void title(String title, Screen back, String rightText, String description, Runnable rightAction) {
        titleStart(title, back);
        TextView right = ui.text(rightText, 16, true, Views.GREEN);
        right.setGravity(Gravity.CENTER);
        right.setMinWidth(ui.dp(48));
        right.setMinHeight(ui.dp(48));
        right.setPadding(ui.dp(12), 0, ui.dp(12), 0);
        right.setContentDescription(description);
        android.util.TypedValue ripple = new android.util.TypedValue();
        if (getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, ripple, true))
            right.setBackgroundResource(ripple.resourceId);
        right.setClickable(true);
        right.setFocusable(true);
        right.setOnClickListener(view -> rightAction.run());
        header.addView(right, new LinearLayout.LayoutParams(-2, ui.dp(48)));
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // - title: Text, back: Screen
    //     -->
    //         titleStart() -->
    //
    // ----------------------------------------------------------------
    private void titleStart(String title, Screen back) {
        ImageView left = ui.image(back == null ? R.drawable.aeriq_mark : R.drawable.ic_back, 28, 28);
        left.setPadding(ui.dp(10), ui.dp(10), ui.dp(10), ui.dp(10));
        left.setBackground(ui.shape(Views.WHITE, 18, 0));
        if (back != null) {
            left.setContentDescription("Atrás");
            left.setOnClickListener(view -> go(back));
        }
        LinearLayout.LayoutParams leftParams = new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48));
        leftParams.setMargins(0, ui.dp(10), ui.dp(14), ui.dp(10));
        header.addView(left, leftParams);
        TextView label = ui.text(title, 20, true, Views.INK);
        ui.heading(label);
        label.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        ui.weighted(header, label);
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // -
    //         showNavigation() -->
    //
    // ----------------------------------------------------------------
    private void showNavigation() {
        navigation.setBackground(ui.shape(Views.WHITE, 40, Views.LINE));
        navigation.setElevation(ui.dp(5));
        FrameLayout.LayoutParams navigationParams = (FrameLayout.LayoutParams) navigation.getLayoutParams();
        navigationParams.gravity = Gravity.BOTTOM;
        int[] safe = root.getTag() instanceof int[] ? (int[]) root.getTag() : new int[]{0,0,0};
        navigationParams.setMargins(ui.dp(16) + safe[0], 0,
            ui.dp(16) + safe[2], systemBottom + ui.dp(12));
        navigation.setLayoutParams(navigationParams);
        navigation.setPadding(ui.dp(6), ui.dp(3), ui.dp(6), ui.dp(3));
        // Orden: Aprende · Mapa · Mi sensor · Panel · Cuenta. Mi sensor y Panel dependen de los permisos:
        // quien mide ve «Mi sensor»; quien gestiona, «Panel». Sin cuenta (T55): Aprende, el mapa público y Cuenta.
        // La app sigue arrancando en el mapa aunque no sea la primera pestaña.
        java.util.List<Screen> destinations = new ArrayList<>();
        java.util.List<String> titles = new ArrayList<>();
        java.util.List<Integer> symbols = new ArrayList<>();
        destinations.add(Screen.LEARN); titles.add("Aprende"); symbols.add(R.drawable.figma_nav_book);
        destinations.add(Screen.MAP); titles.add("Mapa"); symbols.add(R.drawable.figma_nav_map);
        if (auth.user != null && auth.user.collects()) {
            destinations.add(Screen.SENSOR); titles.add("Mi sensor"); symbols.add(R.drawable.figma_nav_chip);
        }
        if (auth.user != null && auth.user.manages()) {
            destinations.add(Screen.PANEL); titles.add("Panel"); symbols.add(R.drawable.ic_sliders);
        }
        destinations.add(Screen.ACCOUNT); titles.add("Cuenta"); symbols.add(R.drawable.figma_nav_user);
        Screen[] routes = destinations.toArray(new Screen[0]);
        String[] labels = titles.toArray(new String[0]);
        int[] icons = new int[symbols.size()];
        for (int i = 0; i < icons.length; i++) icons[i] = symbols.get(i);
        rail = getResources().getConfiguration().screenWidthDp >= 600
            && getResources().getConfiguration().screenHeightDp >= 480;
        boolean largeNavigation = !rail && getResources().getConfiguration().fontScale >= 1.5f && routes.length > 3;
        navigation.setOrientation(rail || largeNavigation ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        LinearLayout[] navigationRows = largeNavigation ? new LinearLayout[]{ui.row(), ui.row()} : null;
        if (largeNavigation) for (LinearLayout row : navigationRows) navigation.addView(row, new LinearLayout.LayoutParams(-1, -2));
        navigationParams.width = rail ? ui.dp(112) : -1;
        navigationParams.height = -2;
        navigationParams.gravity = rail ? Gravity.START | Gravity.CENTER_VERTICAL : Gravity.BOTTOM;
        navigationParams.bottomMargin = rail ? 0 : systemBottom + ui.dp(12);
        navigation.setLayoutParams(navigationParams);
        applyShellPadding();
        Screen active = current;
        if (EnumSet.of(Screen.LINK, Screen.CONFIG, Screen.HISTORY).contains(current)) active = Screen.SENSOR;
        if (current == Screen.COMPARE) active = Screen.MAP;
        if (current == Screen.SERVICES || current == Screen.PRIVACY || NOTICE_SCREENS.contains(current)) active = Screen.ACCOUNT;
        if (current == Screen.ASSIGN) active = Screen.PANEL;
        for (int index = 0; index < routes.length; index++) {
            Screen route = routes[index];
            boolean selected = active == route;
            LinearLayout tab = ui.column();
            tab.setGravity(Gravity.CENTER);
            tab.setMinimumHeight(ui.dp(60));
            tab.setSelected(selected);
            tab.setFocusable(true);
            tab.setPadding(0, ui.dp(6), 0, ui.dp(6));
            ImageView icon = ui.image(icons[index], 56, 30);
            icon.setPadding(ui.dp(17), ui.dp(4), ui.dp(17), ui.dp(4));
            icon.setColorFilter(selected ? Views.GREEN : Views.MUTED);
            if (selected) tab.setBackground(ui.shape(Views.SOFT, 32, 0));
            tab.addView(icon, new LinearLayout.LayoutParams(ui.dp(56), ui.dp(30)));
            // La etiqueta ocupa todo el ancho de la pestaña: hay que centrar su texto
            // para que quede justo debajo del icono (si no, se pega a la izquierda).
            TextView label = ui.text(labels[index], 12, selected, selected ? Views.GREEN : Views.MUTED);
            label.setGravity(Gravity.CENTER);
            label.setSingleLine(false);
            label.setPadding(ui.dp(3), 0, ui.dp(3), 0);
            if (Build.VERSION.SDK_INT >= 29) label.setBreakStrategy(android.graphics.text.LineBreaker.BREAK_STRATEGY_HIGH_QUALITY);
            tab.addView(label, new LinearLayout.LayoutParams(-1, -2));
            tab.setContentDescription(labels[index]);
            tab.setTag("tour:tab:" + route.name()); // para el tour con foco (HU33)
            // Avisos nuevos (HU36): punto rojo sobre «Cuenta», donde está la bandeja.
            if (route == Screen.ACCOUNT && noticeInbox.unread > 0) {
                FrameLayout holder = new FrameLayout(this);
                tab.removeView(icon);
                holder.addView(icon, new FrameLayout.LayoutParams(ui.dp(56), ui.dp(30)));
                View dot = new View(this);
                dot.setBackground(ui.shape(Views.RED, 5, Views.WHITE));
                FrameLayout.LayoutParams dotParams = new FrameLayout.LayoutParams(ui.dp(10), ui.dp(10), Gravity.TOP | Gravity.END);
                dotParams.setMargins(0, ui.dp(1), ui.dp(12), 0);
                holder.addView(dot, dotParams);
                tab.addView(holder, 0, new LinearLayout.LayoutParams(ui.dp(56), ui.dp(30)));
                tab.setContentDescription(labels[index] + ", " + noticeInbox.unread
                    + (noticeInbox.unread == 1 ? " mensaje nuevo" : " mensajes nuevos"));
            }
            tab.setOnClickListener(view -> go(route));
            tab.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            for (int i = 0; i < tab.getChildCount(); i++) tab.getChildAt(i).setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            if (largeNavigation) navigationRows[index < 3 ? 0 : 1].addView(tab, new LinearLayout.LayoutParams(0, -2, 1));
            else if (rail) navigation.addView(tab, new LinearLayout.LayoutParams(-1, -2));
            else navigation.addView(tab, new LinearLayout.LayoutParams(0, -1, 1));
        }
    }

    // ================================================================
    // BLOQUE · Sesión y datos del operador
    // Este bloque: inicio y cierre de sesión, cuenta del operador, asignaciones e historial.
    // ================================================================
    // ----------------------------------------------------------------
    //
    // # effects: usa otros hilos o temporizadores
    // + action: Text, fields: [ Datos ]
    //     -->
    //         submit() <--
    //     <--
    // Result
    //
    // ----------------------------------------------------------------
    public void submit(String action, Consumer<AeriqAuthManager.Result> done, Object... fields) {
        auth.submit(action, result -> {
            boolean biometricNeedsReenrollment = result.success && auth.user != null
                && Arrays.asList("login", "google", "social-login").contains(action)
                && prefs.consumeLegacyFingerprint(auth.user.id)
                && !biometricAccess.hasEnrollment(auth.user.id);
            boolean biometricPasswordChanged = result.success && "change-password".equals(action)
                && auth.user != null && biometricAccess.hasEnrollment(auth.user.id);
            if (biometricPasswordChanged) biometricAccess.disable(auth.user.id);
            if (result.success && auth.user != null && !biometricAccess.hasEnrollment(auth.user.id)) {
                long owner = auth.user.id; String hash = biometricAccess.pendingRevocation(owner);
                if (!hash.isEmpty()) auth.revokeBiometric(hash, ok -> { if (ok) biometricAccess.revoked(owner); });
            }
            if (result.success && auth.user != null && !auth.user.mustChangePassword
                && Arrays.asList("login", "reset-password", "change-password", "social-login", "google").contains(action)) {
                refreshWorker();
            }
            if (auth.user == null && !PUBLIC.contains(current)) {
                clearWorker();
                go(Screen.LOGIN);
                message(result.message, TONE_WARN);
                return;
            }
            done.accept(result);
            if (biometricNeedsReenrollment) {
                message("Por seguridad, activa de nuevo el acceso biométrico desde Cuenta.", TONE_WARN);
            }
            if (biometricPasswordChanged) {
                message("La contraseña cambió. Vuelve a activar el acceso con huella o cara desde Cuenta.", TONE_WARN);
            }
        }, fields);
    }

    // ----------------------------------------------------------------
    //
    // +
    //         logout() <--
    //
    // ----------------------------------------------------------------
    public void logout() {
        if (auth.busy) {
            message("Espera a que termine la operación.", TONE_WARN);
            return;
        }
        screenState.clearAll();
        auth.logout();
        com.google.firebase.auth.FirebaseAuth.getInstance().signOut();
        clearWorker();
        go(Screen.LOGIN);
        message("Has cerrado sesión.", TONE_OK);
    }

    // ----------------------------------------------------------------
    //
    // # effects: usa el Bluetooth
    // -
    //         clearWorker() -->
    //
    // ----------------------------------------------------------------
    private void clearWorker() {
        setSharing(false);
        ble.preferredAddress = null;
        team = CampaignTeam.empty();
        noticeInbox = Notices.Inbox.empty();
        noticeConversation = null;
        noticeId = 0;
        ble.stopScan();
        ble.unlink();
        history = Collections.emptyList();
        assignments = Collections.emptyList();
        capture.assignments(assignments);
    }

    // ----------------------------------------------------------------
    //
    // -
    //         workerAccount() <--
    //     <--
    // B
    //
    // ----------------------------------------------------------------
    private boolean workerAccount() {
        return auth.user != null && auth.user.can(AeriqAuthManager.User.PERMISSION_COLLECT) && !auth.user.mustChangePassword;
    }

    // ----------------------------------------------------------------
    //
    // -
    //         refreshWorker() <--
    //
    // ----------------------------------------------------------------
    private void refreshWorker() {
        refreshNotices();
        refreshAssignments();
        refreshHistory();
        refreshActivity();
    }

    // T72: el resumen lo calcula el servidor con lo que ya ha llegado; se consulta al abrir la pantalla de trabajo.
    public void refreshActivity() {
        if (!workerAccount()) return;
        field.summary((summary, error) -> {
            if (summary != null) activitySummary = summary;
            if (current == Screen.SENSOR) render();
        });
    }

    public ActivitySummary activitySummary() { return activitySummary; }
    public int activityPeriod() { return activityPeriod; }
    public void setActivityPeriod(int period) { activityPeriod = Math.max(0, Math.min(2, period)); }

    // ----------------------------------------------------------------
    //
    // # effects: usa el Bluetooth
    // +
    //         refreshAssignments() -->
    //
    // ----------------------------------------------------------------
    public void refreshAssignments() {
        if (!workerAccount()) {
            assignmentStatus = "Accede con una cuenta de trabajador o administrador";
            return;
        }
        assignmentStatus = "Consultando asignaciones…";
        field.assignments((rows, error) -> {
            if (error == null) {
                assignments = rows;
                capture.assignments(rows);
                assignmentStatus = rows.size() + " asignaciones activas";
                OrbAssignment only = onlyRealAssignment();
                ble.preferredAddress = only == null ? null : only.address;
                if (only != null && selected() == null && started && ble.hasScanPermissions() && ble.bluetoothEnabled()) ble.startScan();
                if (selected() == null) {
                    ble.unlink();
                    setSharing(false);
                }
            } else assignmentStatus = "No se pudo actualizar: " + error;
            if (current == Screen.SENSOR || current == Screen.LINK || current == Screen.ACCOUNT) render();
        });
    }

    // ----------------------------------------------------------------
    //
    // +
    //         refreshHistory() -->
    //
    // ----------------------------------------------------------------
    public void refreshHistory() {
        if (!workerAccount()) return;
        historyStatus = "Consultando historial…";
        field.history((rows, error) -> {
            if (error == null || !rows.isEmpty()) history = rows;
            historyStatus = error == null ? rows.size() + " lecturas disponibles" + (field.historyTruncated ? " · muestra parcial" : " · consulta completada") : error;
            if (current == Screen.HISTORY || current == Screen.SENSOR) render();
        });
    }

    // ----------------------------------------------------------------
    //
    // -
    //         selected() <--
    //     <--
    // OrbAssignment
    //
    // ----------------------------------------------------------------
    private OrbAssignment selected() { return assigned(ble.selectedAddress); }

    // ---------------------------------------------------------------- Avisos (HU36)
    private NoticeScreens noticeScreens;
    private Notices.Inbox noticeInbox = Notices.Inbox.empty();
    private Notices.Conversation noticeConversation;
    private String noticeStatus = "";
    private long noticeId;

    // ================================================================
    // BLOQUE · Avisos
    // Este bloque: lista, conversación, creación y respuesta de avisos entre personas.
    // ================================================================
    // ----------------------------------------------------------------
    //
    // -
    //         noticeScreens() -->
    //     <--
    // NoticeScreens
    //
    // ----------------------------------------------------------------
    private NoticeScreens noticeScreens() {
        if (noticeScreens == null) noticeScreens = new NoticeScreens(this, ui);
        return noticeScreens;
    }

    // ----------------------------------------------------------------
    //
    // +
    //         noticesAvailable() <--
    //     <--
    // B
    //
    // ----------------------------------------------------------------
    public boolean noticesAvailable() {
        return auth.user != null && !auth.user.mustChangePassword && !auth.user.organization.isEmpty();
    }

    // ----------------------------------------------------------------
    //
    // +
    //         noticesUnread() <--
    //     <--
    // Z
    //
    // ----------------------------------------------------------------
    public int noticesUnread() { return noticeInbox.unread; }

    // ----------------------------------------------------------------
    //
    // +
    //         renderCurrent() <--
    //
    // ----------------------------------------------------------------
    public void renderCurrent() { render(); }

    // ----------------------------------------------------------------
    //
    // +
    //         refreshNotices() -->
    //
    // ----------------------------------------------------------------
    public void refreshNotices() {
        if (!noticesAvailable()) return;
        if (current == Screen.NOTICES && noticeInbox.notices.isEmpty()) noticeStatus = "Consultando tu mensajería…";
        field.notices((inbox, error) -> {
            int before = noticeInbox.unread;
            boolean hadContacts = !noticeInbox.contacts.isEmpty();
            if (error == null) noticeInbox = inbox;
            noticeStatus = error == null ? "" : "No se pudo consultar: " + error;
            // Se repinta solo donde no se borra nada escrito; en el resto, el punto se actualiza en la siguiente visita.
            if (current == Screen.NOTICES || current == Screen.ACCOUNT || (current == Screen.NOTICE_NEW && !hadContacts)) render();
            else if (before != noticeInbox.unread && EnumSet.of(Screen.SENSOR, Screen.LEARN, Screen.PANEL, Screen.NOTICE).contains(current)) render();
        });
    }

    // ----------------------------------------------------------------
    //
    // + id: N
    //     -->
    //         openNotice() -->
    //
    // ----------------------------------------------------------------
    public void openNotice(long id) {
        noticeId = id;
        noticeConversation = null;
        noticeStatus = "";
        go(Screen.NOTICE);
        field.notice(id, (notice, error) -> {
            if (noticeId != id) return;
            noticeConversation = notice;
            noticeStatus = error == null ? "" : "No se pudo abrir: " + error;
            if (current == Screen.NOTICE) render();
            if (error == null) refreshNotices(); // abrirlo lo marca como visto: baja el contador
        });
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // - sending: B
    //     -->
    //         setSendingButtons() --x
    //
    // ----------------------------------------------------------------
    private void setSendingButtons(boolean sending) {
        ScreenState.visit(body, view -> {
            if (view instanceof Button && String.valueOf(((Button) view).getText()).startsWith("Enviar")) view.setEnabled(!sending);
        });
    }
    // ----------------------------------------------------------------
    //
    // - key: Text, error: Text
    //     -->
    //         finishNoticeOperation() -->
    //
    // ----------------------------------------------------------------
    private void finishNoticeOperation(String key, String error) {
        screenState.sending.remove(key);
        if (error == null) { screenState.clear(key); screenState.requestConfirmed(key); }
        else screenState.messages.put(key, "No enviado. " + error + " Tu borrador se conserva.");
        if (!isDestroyed()) { setSendingButtons(false); if (error != null) render(); }
    }

    // ----------------------------------------------------------------
    //
    // + to: Z, subject: Text, text: Text
    //     -->
    //         createNotice() -->
    //
    // ----------------------------------------------------------------
    public void createNotice(long to, String subject, String text) {
        final String operation = draftKey();
        if (!screenState.sending.add(operation)) return;
        setSendingButtons(true);
        message("Enviando el mensaje…", TONE_INFO);
        field.createNotice(to, subject, text, screenState.requestId(operation, to + "\n" + subject + "\n" + text), (result, error) -> {
            finishNoticeOperation(operation, error);
            if (isDestroyed()) return;
            if (error != null) { message(error, TONE_ERROR); return; }
            message(result, TONE_OK);
            go(Screen.NOTICES);
            refreshNotices();
        });
    }

    // ----------------------------------------------------------------
    //
    // + id: N, text: Text
    //     -->
    //         replyNotice() -->
    //
    // ----------------------------------------------------------------
    public void replyNotice(long id, String text) {
        final String operation = draftKey();
        if (!screenState.sending.add(operation)) return;
        setSendingButtons(true);
        message("Enviando la respuesta…", TONE_INFO);
        field.replyNotice(id, text, screenState.requestId(operation, id + "\n" + text), (result, error) -> {
            finishNoticeOperation(operation, error);
            if (isDestroyed()) return;
            if (error != null) { message(error, TONE_ERROR); return; }
            message(result, TONE_OK);
            openNotice(id);
        });
    }

    // ----------------------------------------------------------------
    //
    // +
    //         currentNoticeId() <--
    //     <--
    // N
    //
    // ----------------------------------------------------------------
    public long currentNoticeId() { return noticeId; }
    // ----------------------------------------------------------------
    //
    // + id: N
    //     -->
    //         closeNotice() <--
    //
    // ----------------------------------------------------------------
    public void closeNotice(long id) {
        field.closeNotice(id, (result, error) -> {
            if (error != null) { message(error, TONE_ERROR); return; }
            message(result, TONE_OK);
            openNotice(id);
        });
    }

    // ---------------------------------------------------------------- Asignar sensor (admin de campaña)
    private CampaignTeam team = CampaignTeam.empty();
    private String teamStatus = "Consultando tu campaña…";

    // ================================================================
    // BLOQUE · Equipo y asignación del sensor
    // Este bloque: panel del admin de campaña: operadores y asignación del sensor.
    // ================================================================
    // ----------------------------------------------------------------
    //
    // +
    //         refreshTeam() -->
    //
    // ----------------------------------------------------------------
    public void refreshTeam() {
        teamStatus = "Consultando tu campaña…";
        field.team((rows, error) -> {
            if (error == null) team = rows;
            teamStatus = error == null ? (rows.campaign.isEmpty() ? "" : "Campaña: " + rows.campaign) : "No se pudo consultar: " + error;
            if (current == Screen.ASSIGN) render();
        });
    }

    // ----------------------------------------------------------------
    //
    // + existing: Device, address: Text, name: Text, operator: Operator
    //     -->
    //         assignOrb() <--
    //
    // ----------------------------------------------------------------
    public void assignOrb(CampaignTeam.Device existing, String address, String name, CampaignTeam.Operator operator) {
        assignOrb(existing, address, name, operator, error -> { if (error != null) message("No asignado: " + error, TONE_ERROR); });
    }
    // ----------------------------------------------------------------
    //
    // + existing: Device, address: Text, name: Text, operator: Operator
    //     -->
    //         assignOrb() <--
    //     <--
    // Text
    //
    // ----------------------------------------------------------------
    public void assignOrb(CampaignTeam.Device existing, String address, String name, CampaignTeam.Operator operator, Consumer<String> completion) {
        field.assignOrb(existing == null ? null : existing.id, name, address, operator.id,
            existing != null && existing.simulated, error -> {
                completion.accept(error);
                if (error == null && !isDestroyed()) { message(name + " asignado a " + operator.name, TONE_OK); refreshTeam(); }
            });
    }

    // ----------------------------------------------------------------
    //
    // -
    //         onlyRealAssignment() <--
    //     <--
    // OrbAssignment
    //
    // ----------------------------------------------------------------
    private OrbAssignment onlyRealAssignment() {
        OrbAssignment only = null;
        for (OrbAssignment sensor : assignments) {
            if (sensor.simulated || sensor.address.isEmpty()) continue;
            if (only != null) return null;
            only = sensor;
        }
        return only;
    }

    // ----------------------------------------------------------------
    //
    // - address: Text
    //     -->
    //         assigned() <--
    //     <--
    // OrbAssignment
    //
    // ----------------------------------------------------------------
    private OrbAssignment assigned(String address) {
        for (OrbAssignment assignment : assignments) {
            if (!assignment.address.isEmpty() && assignment.address.equalsIgnoreCase(address)) return assignment;
        }
        return null;
    }

    // ================================================================
    // BLOQUE · Lecturas BLE y medición en segundo plano
    // Este bloque: recibe las lecturas del sensor, las guarda y mantiene el servicio de medición con la
    // pantalla apagada.
    // ================================================================
    // ----------------------------------------------------------------
    //
    // - reading: LiveMeasurement
    //     -->
    //         receive() -->
    //
    // ----------------------------------------------------------------
    private void receive(LiveMeasurement reading) {
        OrbAssignment assignment = assigned(reading.address);
        // También con la app en segundo plano: mientras se mide, MeasurementService la mantiene viva.
        if (!sharing || assignment == null) return;
        // HU35: se comprueba el rango antes de enviar. Se envía igualmente: el servidor la guarda como no válida.
        if (!assignment.inRange(reading.reading.typeId, reading.reading.value)) {
            serverStatus = "Lectura descartada: " + reading.reading.value + " " + reading.reading.unit()
                + " está fuera del rango admitido (" + assignment.range(reading.reading.typeId) + ")";
            field.upload(reading, assignment, location.at(reading.receivedAtMillis), status -> serverStatus = status);
            return;
        }
        serverStatus = "Enviando " + reading.reading.label() + "…";
        // La posición va siempre: sin ella la lectura no puede salir en el mapa de la campaña.
        field.upload(reading, assignment, location.at(reading.receivedAtMillis), status -> serverStatus = status);
    }

    /**
     * Envío a la campaña: las lecturas del sensor seleccionado se envían solas a su campaña. Publicarlas en el mapa
     * público lo decide el administrador de la campaña desde el panel web, no la app.
     */
    // ----------------------------------------------------------------
    //
    // # effects: lee o escribe las preferencias guardadas, modifica la interfaz
    // + enabled: B
    //     -->
    //         setSharing() -->
    //
    // ----------------------------------------------------------------
    public void setSharing(boolean enabled) {
        String infoKey = "capture_explained_" + (auth.user == null ? 0 : auth.user.id);
        android.content.SharedPreferences info = getSharedPreferences("aeriq_capture_info", MODE_PRIVATE);
        if (enabled && selected() != null && !info.getBoolean(infoKey, false)) {
            if (explainingCapture) return;
            explainingCapture = true;
            new android.app.AlertDialog.Builder(this).setTitle("Antes de iniciar la medición")
                .setMessage("Las lecturas del sensor y, si das permiso, su ubicación y hora se enviarán a tu campaña. "
                    + "Tu administrador decide si se publican en el mapa. Puedes parar desde Mi sensor o desde la notificación.")
                .setNeutralButton("Privacidad", (dialog, which) -> go(Screen.PRIVACY))
                .setNegativeButton("Ahora no", (dialog, which) -> { capture.stop(); sharing = false; })
                .setPositiveButton("Iniciar medición", (dialog, which) -> { info.edit().putBoolean(infoKey, true).apply(); setSharing(true); render(); })
                .setOnDismissListener(dialog -> explainingCapture = false).show();
            return;
        }
        sharing = enabled && selected() != null;
        capture.setEnabled(sharing);
        sharing = capture.enabled;
        serverStatus = sharing ? "Envío activado: esperando lecturas de campaña" : "Envío desactivado";
        if (!sharing) location.stop();
        else if (location.allowed()) {
            if (started) location.start();
        } else {
            locationAsking = true;
            requestPermissions(locationPermissions(), GPS_CAPTURE);
        }
        syncMeasurementService();
    }

    // ----------------------------------------------------------------
    //
    // -
    //         measuring() <--
    //     <--
    // B
    //
    // Indica si se está midiendo con un sensor real (lo que mantiene la app en segundo plano).
    //
    // ----------------------------------------------------------------
    private boolean measuring() { return sharing && selected() != null; }

    // ----------------------------------------------------------------
    //
    // -
    //         syncMeasurementService() <--
    //
    // Arranca el servicio en primer plano mientras se mide y lo para al dejar de medir. Solo se.
    //
    // ----------------------------------------------------------------
    private void syncMeasurementService() {
        if (!measuring()) {
            MeasurementService.stop(this);
            return;
        }
        if (!started) return;
        if (!MeasurementService.start(this, sensorName(selected()))) {
            message("Android no ha permitido activar la captura en segundo plano. Mantén la app abierta y revisa sus permisos.", TONE_WARN);
            return;
        }
        // Los permisos se piden de uno en uno: primero la ubicación (setSharing), después las notificaciones.
        if (locationAsking) return;
        if (Build.VERSION.SDK_INT >= 33 && !notificationsAsked
            && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            notificationsAsked = true;
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, NOTIFICATIONS);
            return;
        }
        if (!backgroundAdvised && !backgroundAllowed()) {
            backgroundAdvised = true;
            new DesignScreens(this, ui).backgroundSheet();
        }
    }

    // ----------------------------------------------------------------
    //
    // +
    //         backgroundAllowed() <--
    //     <--
    // B
    //
    // Indica si Android deja la app sin restricciones de batería (no la duerme en segundo plano).
    //
    // ----------------------------------------------------------------
    public boolean backgroundAllowed() {
        android.os.PowerManager power = getSystemService(android.os.PowerManager.class);
        return power == null || power.isIgnoringBatteryOptimizations(getPackageName());
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // +
    //         openBackgroundSettings() -->
    //
    // ----------------------------------------------------------------
    // Pide a Android quitar las restricciones de batería a AERIQ; si el móvil no ofrece ese.
    @android.annotation.SuppressLint("BatteryLife")
    public void openBackgroundSettings() {
        if (backgroundAllowed()) {
            message("AERIQ ya puede funcionar en segundo plano sin restricciones.", TONE_OK);
            return;
        }
        Intent[] options = {
            new Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName())),
            new Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
            new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null))
        };
        for (Intent option : options) {
            try {
                startActivity(option);
                return;
            } catch (android.content.ActivityNotFoundException | SecurityException unavailable) { /* siguiente opción */ }
        }
        message("Quita las restricciones de batería a AERIQ desde los ajustes de Android.", TONE_WARN);
    }

    // ----------------------------------------------------------------
    //
    // + address: Text
    //     -->
    //         selectOrb() <--
    //
    // ----------------------------------------------------------------
    public void selectOrb(String address) {
        if (assigned(address) == null) {
            message("Tu admin todavía no te ha asignado este sensor.", TONE_WARN);
            return;
        }
        if (!address.equalsIgnoreCase(ble.selectedAddress)) setSharing(false);
        ble.select(address);
        setSharing(!assigned(address).simulated);
        go(Screen.SENSOR);
    }

    // ----------------------------------------------------------------
    //
    // +
    //         unlink() <--
    //
    // ----------------------------------------------------------------
    public void unlink() {
        ble.unlink();
        setSharing(false);
        render();
    }

    // ----------------------------------------------------------------
    //
    // # effects: lee o escribe las preferencias guardadas, usa el Bluetooth, modifica la interfaz
    // +
    //         toggleScan() -->
    //
    // ----------------------------------------------------------------
    public void toggleScan() {
        if (ble.scanning) {
            ble.stopScan();
            return;
        }
        if (!ble.hasScanPermissions()) {
            android.content.SharedPreferences permissionPrefs = getSharedPreferences("aeriq_permissions", MODE_PRIVATE);
            boolean explain = false; for (String permission : ble.requiredScanPermissions()) explain |= shouldShowRequestPermissionRationale(permission);
            if (permissionPrefs.getBoolean("bleAsked", false) && !explain) {
                new android.app.AlertDialog.Builder(this).setTitle("Permiso de Bluetooth desactivado")
                    .setMessage("Para buscar el sensor, activa los permisos de dispositivos cercanos en Ajustes. Puedes seguir usando el mapa sin ellos.")
                    .setNegativeButton("Ahora no", null).setPositiveButton("Abrir ajustes", (d,w) -> startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null)))).show();
            } else { permissionPrefs.edit().putBoolean("bleAsked", true).apply(); requestPermissions(ble.requiredScanPermissions(), BLE_PERMISSION); }
        }
        else scanWithBluetooth();
    }

    // ----------------------------------------------------------------
    //
    // # effects: usa el Bluetooth, modifica la interfaz
    // -
    //         scanWithBluetooth() -->
    //
    // ----------------------------------------------------------------
    private void scanWithBluetooth() {
        if (ble.bluetoothEnabled()) ble.startScan();
        else {
            try {
                startActivityForResult(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), ENABLE_BLUETOOTH);
            } catch (SecurityException | android.content.ActivityNotFoundException error) {
                message("Activa Bluetooth desde los ajustes de Android.", TONE_WARN);
            }
        }
    }

    // ----------------------------------------------------------------
    //
    // +
    //         serverStatus() <--
    //     <--
    // Text
    //
    // ----------------------------------------------------------------
    public String serverStatus() { return (capture.enabled ? MeasurementService.isRunning() ? "Captura activa en segundo plano. " : "Captura con la app abierta; segundo plano no confirmado. " : "Captura detenida. ") + capture.status; }
    // ----------------------------------------------------------------
    //
    // +
    //         receivingSensor() <--
    //     <--
    // B
    //
    // ----------------------------------------------------------------
    public boolean receivingSensor() { return ble.lastAdvertisementAt > 0 && System.currentTimeMillis() - ble.lastAdvertisementAt <= 15_000; }
    // ----------------------------------------------------------------
    //
    // +
    //         captureActive() <--
    //     <--
    // B
    //
    // ----------------------------------------------------------------
    public boolean captureActive() { return capture.enabled; }
    // ----------------------------------------------------------------
    //
    // +
    //         retryUploads() -->
    //
    // ----------------------------------------------------------------
    public void retryUploads() {
        serverStatus = "Reintentando lecturas pendientes…";
        capture.retry();
    }
    // ----------------------------------------------------------------
    //
    // +
    //         updateLive() -->
    //
    // ----------------------------------------------------------------
    public void updateLive(Runnable action) { updateLive = action; action.run(); }

    // ================================================================
    // BLOQUE · Ubicación y permisos
    // Este bloque: permisos de ubicación y Bluetooth y posición para cada lectura.
    // ================================================================
    // ----------------------------------------------------------------
    //
    // +
    //         locateMap() <--
    //
    // ----------------------------------------------------------------
    public void locateMap() { requestPermissions(locationPermissions(), GPS_MAP); }

    // ----------------------------------------------------------------
    //
    // +
    //         locationAllowed() <--
    //     <--
    // B
    //
    // ----------------------------------------------------------------
    public boolean locationAllowed() { return location.allowed(); }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // +
    //         toggleLocationPermission() -->
    //
    // ----------------------------------------------------------------
    public void toggleLocationPermission() {
        if (!location.allowed()) {
            requestPermissions(locationPermissions(), GPS_CAPTURE);
            return;
        }
        try {
            startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", getPackageName(), null)));
            message("Desactiva la ubicación en Permisos.", TONE_WARN);
        } catch (android.content.ActivityNotFoundException error) {
            message("Puedes retirar el permiso desde los ajustes de Android.", TONE_WARN);
        }
    }

    // ----------------------------------------------------------------
    //
    // -
    //         locationPermissions() --x
    //     <--
    // [ Text ]
    //
    // ----------------------------------------------------------------
    private String[] locationPermissions() {
        return new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION};
    }

    // ----------------------------------------------------------------
    //
    // # effects: usa el Bluetooth
    // + request: Z, permissions: [ Text ], results: [ Z ]
    //     -->
    //         onRequestPermissionsResult() -->
    //
    // ----------------------------------------------------------------
    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request == BLE_PERMISSION) {
            if (ble.hasScanPermissions()) scanWithBluetooth();
            else message("No se han concedido los permisos Bluetooth", TONE_ERROR);
        } else if (request == GPS_CAPTURE) {
            locationAsking = false;
            if (sharing && started) location.start();
            // Con la ubicación ya decidida, el servicio se actualiza (tipo ubicación) y se piden las notificaciones.
            syncMeasurementService();
            if (current == Screen.CONFIG) render();
        } else if (request == NOTIFICATIONS) {
            syncMeasurementService(); // sigue con el aviso de batería si hace falta
        }
        else if (request == GPS_MAP && mapScreen != null) mapScreen.locate();
    }

    // ----------------------------------------------------------------
    //
    // + sensor: OrbAssignment
    //     -->
    //         sensorName() --x
    //     <--
    // Text
    //
    // ----------------------------------------------------------------
    public String sensorName(OrbAssignment sensor) { return sensor == null ? "" : sensor.name; }

    // ----------------------------------------------------------------
    //
    // +
    //         requestCaptureLocation() <--
    //
    // ----------------------------------------------------------------
    public void requestCaptureLocation() {
        if (location.allowed()) { message("La ubicación ya está permitida.", TONE_OK); return; }
        requestPermissions(locationPermissions(), GPS_CAPTURE);
    }

    // ----------------------------------------------------------------
    //
    // +
    //         prefs() <--
    //     <--
    // AppPrefs
    //
    // ----------------------------------------------------------------
    public AppPrefs prefs() { return prefs; }

    // ----------------------------------------------------------------
    //
    // # effects: usa el Bluetooth
    // +
    //         reconnectSensor() -->
    //
    // ----------------------------------------------------------------
    public void reconnectSensor() {
        ble.stopScan();
        toggleScan();
        message("Buscando de nuevo tu sensor…", TONE_INFO);
    }

    // ----------------------------------------------------------------
    //
    // # effects: usa el Bluetooth, modifica la interfaz
    // + address: Text, label: TextView | null
    //     -->
    //         beepSensor() -->
    //
    // «Encontrar»: pide al sensor que pite 6 s. label (opcional) muestra el progreso.
    //
    // ----------------------------------------------------------------
    public void beepSensor(String address, TextView label) {
        if (address == null || address.isEmpty()) return;
        if (!ble.hasScanPermissions()) {
            message("Para encontrar el sensor, permite los dispositivos cercanos.", TONE_WARN);
            toggleScan();
            return;
        }
        if (finder == null) finder = new SensorFinder(this);
        CharSequence original = label == null ? null : label.getText();
        if (label != null) { label.setText("Conectando…"); label.setEnabled(false); }
        finder.beep(address, result -> {
            if (isFinishing() || isDestroyed()) return;
            Runnable restore = () -> { if (label != null) { label.setText(original); label.setEnabled(true); } };
            switch (result) {
                case SOUNDING:
                    message("El sensor está pitando: síguelo por el sonido.", TONE_OK);
                    if (label != null) { label.setText("Sonando…"); label.postDelayed(restore, SensorFinder.BEEP_MS); }
                    return;
                case NOT_SUPPORTED:
                    message("Este sensor no puede pitar: necesita el firmware nuevo.", TONE_WARN); break;
                case BLUETOOTH_OFF:
                    message("Activa el Bluetooth para encontrar el sensor.", TONE_WARN); break;
                case BUSY:
                    message("Ya se está conectando con un sensor. Espera un momento.", TONE_INFO); break;
                default:
                    message("No se pudo conectar con el sensor. Acércalo al móvil y vuelve a probar.", TONE_WARN);
            }
            restore.run();
        });
    }

    // ================================================================
    // BLOQUE · Acceso con huella
    // Este bloque: activar, usar y revocar el acceso con huella.
    // ================================================================
    // ----------------------------------------------------------------
    //
    // +
    //         biometricAvailable() --x
    //     <--
    // B
    //
    // ----------------------------------------------------------------
    public boolean biometricAvailable() {
        return androidx.biometric.BiometricManager.from(this).canAuthenticate(
            androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG)
            == androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS;
    }

    // ----------------------------------------------------------------
    //
    // + user_id: N
    //     -->
    //         biometricEnabled() <--
    //     <--
    // B
    //
    // ----------------------------------------------------------------
    public boolean biometricEnabled(long userId) {
        if (!biometricAccess.hasEnrollment(userId)) return false;
        try {
            biometricAccess.beginUnlock(userId);
            return true;
        } catch (Exception invalidKey) {
            biometricAccess.disable(userId);
            return false;
        }
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // + user_id: N
    //     -->
    //         enableBiometricAccess() -->
    //     <--
    // B
    //
    // ----------------------------------------------------------------
    public void enableBiometricAccess(long userId, Consumer<Boolean> done) {
        if (auth.user == null || auth.user.id != userId || auth.sessionToken() == null) {
            message("Inicia sesión en esta cuenta antes de activar la biometría.", TONE_WARN);
            done.accept(false);
            return;
        }
        if (!biometricAvailable()) {
            message("Configura una huella o biometría fuerte en el móvil antes de activarla.", TONE_WARN);
            done.accept(false);
            return;
        }

        EditText passwordInput = new EditText(this);
        passwordInput.setSingleLine(true); passwordInput.setSaveEnabled(false);
        passwordInput.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        passwordInput.setHint("Contraseña de AERIQ");
        passwordInput.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
        android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(this)
            .setTitle("Confirma tu contraseña")
            .setMessage("La contraseña solo verifica tu identidad. Guardaremos una autorización revocable de 30 días protegida por tu biometría.")
            .setView(passwordInput).setNegativeButton("Cancelar", (d,w) -> { passwordInput.setText(""); done.accept(false); })
            .setPositiveButton("Continuar", null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String password = passwordInput.getText().toString();
            if (password.isEmpty()) { passwordInput.setError("Escribe tu contraseña"); return; }
            Button button = dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE); button.setEnabled(false);
            auth.issueBiometric(password, token -> {
                button.setEnabled(true);
                if (token.isEmpty() || token.startsWith("ERROR:")) { passwordInput.setError(token.replace("ERROR:", "")); return; }
                passwordInput.setText(""); dialog.dismiss();
                biometricAccess.rememberRevocation(userId, token);
                enrollBiometricCredential(userId, token, done);
            });
        }));
        dialog.show();
    }

    // ----------------------------------------------------------------
    //
    // # effects: usa otros hilos o temporizadores
    // - user_id: N, credential_token: Text
    //     -->
    //         enrollBiometricCredential() -->
    //     <--
    // B
    //
    // ----------------------------------------------------------------
    private void enrollBiometricCredential(long userId, String credentialToken, Consumer<Boolean> done) {
        final Cipher cipher;
        try {
            cipher = biometricAccess.beginEnrollment(userId);
        } catch (Exception error) {
            revokeIssuedBiometric(userId, credentialToken);
            message("No se pudo preparar la clave biométrica en este móvil.", TONE_ERROR);
            done.accept(false);
            return;
        }
        androidx.biometric.BiometricPrompt prompt = new androidx.biometric.BiometricPrompt(this,
            androidx.core.content.ContextCompat.getMainExecutor(this),
            new androidx.biometric.BiometricPrompt.AuthenticationCallback() {
                // ----------------------------------------------------------------
                //
                // + result: AuthenticationResult
                //     -->
                //         onAuthenticationSucceeded() <--
                //
                // ----------------------------------------------------------------
                @Override public void onAuthenticationSucceeded(androidx.biometric.BiometricPrompt.AuthenticationResult result) {
                    try {
                        androidx.biometric.BiometricPrompt.CryptoObject crypto = result.getCryptoObject();
                        biometricAccess.finishEnrollment(userId, crypto == null ? null : crypto.getCipher(),
                            auth.user.email, credentialToken);
                        done.accept(true);
                    } catch (Exception error) {
                        revokeIssuedBiometric(userId, credentialToken);
                        message("No se pudo vincular la biometría a esta cuenta.", TONE_ERROR);
                        done.accept(false);
                    }
                }

                // ----------------------------------------------------------------
                //
                // + code: Z, error: Text
                //     -->
                //         onAuthenticationError() <--
                //
                // ----------------------------------------------------------------
                @Override public void onAuthenticationError(int code, CharSequence error) {
                    revokeIssuedBiometric(userId, credentialToken);
                    if (code != androidx.biometric.BiometricPrompt.ERROR_USER_CANCELED
                        && code != androidx.biometric.BiometricPrompt.ERROR_CANCELED
                        && code != androidx.biometric.BiometricPrompt.ERROR_NEGATIVE_BUTTON) {
                        message(error.toString(), TONE_ERROR);
                    }
                    done.accept(false);
                }
            });
        androidx.biometric.BiometricPrompt.PromptInfo promptInfo = new androidx.biometric.BiometricPrompt.PromptInfo.Builder()
            .setTitle("Activar acceso biométrico")
            .setSubtitle("Vincula una clave segura a " + auth.user.email)
            .setNegativeButtonText("Cancelar")
            .setAllowedAuthenticators(androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .build();
        prompt.authenticate(promptInfo, new androidx.biometric.BiometricPrompt.CryptoObject(cipher));
    }

    // ----------------------------------------------------------------
    //
    // + user_id: N
    //     -->
    //         disableBiometricAccess() <--
    //
    // ----------------------------------------------------------------
    public void disableBiometricAccess(long userId) {
        String hash = biometricAccess.pendingRevocation(userId);
        biometricAccess.disable(userId);
        if (!hash.isEmpty()) auth.revokeBiometric(hash, ok -> {
            if (ok) biometricAccess.revoked(userId);
            else message("Desactivado en este móvil. La revocación del servidor se reintentará al iniciar sesión; caduca en 30 días.", TONE_WARN);
        });
    }
    // ----------------------------------------------------------------
    //
    // - user_id: N, token: Text
    //     -->
    //         revokeIssuedBiometric() <--
    //
    // ----------------------------------------------------------------
    private void revokeIssuedBiometric(long userId, String token) {
        biometricAccess.disable(userId);
        try { auth.revokeBiometric(BiometricAccessStore.hash(token), ok -> { if (ok) biometricAccess.revoked(userId); }); }
        catch (Exception ignored) { }
    }

    // ----------------------------------------------------------------
    //
    // # effects: usa otros hilos o temporizadores
    // +
    //         loginWithFingerprint() -->
    //
    // ----------------------------------------------------------------
    public void loginWithFingerprint() {
        long expectedUserId = biometricAccess.enrolledUserId();
        if (!biometricAccess.hasEnrollment(expectedUserId)) {
            message("Entra con la cuenta que quieras vincular y activa «Acceso con huella o cara» en Cuenta.", TONE_WARN);
            return;
        }
        if (!biometricAvailable()) {
            message("Este móvil no permite entrar con huella o cara. Usa tu correo.", TONE_WARN);
            return;
        }
        final Cipher cipher;
        try {
            cipher = biometricAccess.beginUnlock(expectedUserId);
        } catch (Exception invalidKey) {
            biometricAccess.disable(expectedUserId);
            render();
            message("La huella de esta cuenta ya no está vinculada. Entra con tu correo y actívala de nuevo.", TONE_WARN);
            return;
        }
        androidx.biometric.BiometricPrompt prompt = new androidx.biometric.BiometricPrompt(this,
            androidx.core.content.ContextCompat.getMainExecutor(this),
            new androidx.biometric.BiometricPrompt.AuthenticationCallback() {
                // ----------------------------------------------------------------
                //
                // + result: AuthenticationResult
                //     -->
                //         onAuthenticationSucceeded() <--
                //
                // ----------------------------------------------------------------
                @Override public void onAuthenticationSucceeded(androidx.biometric.BiometricPrompt.AuthenticationResult result) {
                    completeBiometricLogin(expectedUserId, result.getCryptoObject());
                }
                // ----------------------------------------------------------------
                //
                // + code: Z, error: Text
                //     -->
                //         onAuthenticationError() <--
                //
                // ----------------------------------------------------------------
                @Override public void onAuthenticationError(int code, CharSequence error) {
                    if (code != androidx.biometric.BiometricPrompt.ERROR_USER_CANCELED
                        && code != androidx.biometric.BiometricPrompt.ERROR_CANCELED
                        && code != androidx.biometric.BiometricPrompt.ERROR_NEGATIVE_BUTTON) message(error.toString(), TONE_ERROR);
                }
            });
        androidx.biometric.BiometricPrompt.PromptInfo promptInfo = new androidx.biometric.BiometricPrompt.PromptInfo.Builder()
            .setTitle("Entrar en AERIQ")
            .setSubtitle("Usa tu huella o tu cara para entrar en " + biometricAccess.enrolledEmail())
            .setNegativeButtonText("Usar correo")
            .setAllowedAuthenticators(androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .build();
        prompt.authenticate(promptInfo, new androidx.biometric.BiometricPrompt.CryptoObject(cipher));
    }

    // ----------------------------------------------------------------
    //
    // - expected_user_id: N, crypto: CryptoObject
    //     -->
    //         completeBiometricLogin() -->
    //
    // ----------------------------------------------------------------
    private void completeBiometricLogin(long expectedUserId, androidx.biometric.BiometricPrompt.CryptoObject crypto) {
        final BiometricAccessStore.Credential credential;
        try {
            credential = crypto == null ? null : biometricAccess.finishUnlock(expectedUserId, crypto.getCipher());
        } catch (Exception error) {
            biometricAccess.disable(expectedUserId);
            message("No se pudieron recuperar las credenciales. Entra con tu correo y vuelve a activar la huella.", TONE_ERROR);
            return;
        }
        if (credential == null) {
            biometricAccess.disable(expectedUserId);
            message("No se pudieron recuperar las credenciales. Entra con tu correo y vuelve a activar la huella.", TONE_ERROR);
            return;
        }
        auth.unlockBiometric(credential.token, expectedUserId, loggedIn -> {
            if (!loggedIn.success) {
                String detail = loggedIn.message == null ? "" : loggedIn.message;
                String normalized = detail.toLowerCase(Locale.ROOT);
                if (normalized.contains("contraseña incorrectos") || normalized.contains("no está activada")) {
                    biometricAccess.disable(expectedUserId);
                    message("La autorización biométrica ya no es válida. Entra con correo y vuelve a activar la huella.", TONE_ERROR);
                } else {
                    message(detail.isEmpty()
                        ? "No se pudo iniciar sesión con la huella. Entra con tu correo y contraseña."
                        : detail, TONE_ERROR);
                }
                return;
            }
            if (auth.user == null || auth.user.id != expectedUserId) {
                biometricAccess.disable(expectedUserId);
                auth.clearLocalSession();
                message("La cuenta vinculada no coincide. Entra con tu correo y contraseña.", TONE_ERROR);
                return;
            }
            go(Screen.MAP);
            refreshWorker();
        });
    }

    // ================================================================
    // BLOQUE · Exportar
    // Este bloque: pDF y CSV de las mediciones.
    // ================================================================
    // Exportar CSV/PDF no se ofrece en la app (en la web el operador no descarga datos). Se conserva por si se habilita.
    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // + rows: [ StoredReading ], title: Text
    //     -->
    //         exportPdf() -->
    //
    // ----------------------------------------------------------------
    public void exportPdf(List<StoredReading> rows, String title) {
        new android.app.AlertDialog.Builder(this).setTitle("Formato del informe")
            .setItems(new String[]{"HTML accesible (tabla y encabezados)", "PDF visual"}, (dialog, index) -> {
                if (index == 1) exportVisualPdf(rows, title);
                else {
                    exportRows = new ArrayList<>(rows); exportTitle = title; prepareExportMetadata();
                    startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("text/html").addCategory(Intent.CATEGORY_OPENABLE)
                        .putExtra(Intent.EXTRA_TITLE, "AERIQ-informe.html"), EXPORT_HTML);
                }
            }).setNegativeButton("Cancelar", null).show();
    }
    // ----------------------------------------------------------------
    //
    // -
    //         prepareExportMetadata() <--
    //
    // ----------------------------------------------------------------
    private void prepareExportMetadata() {
        exportOrganization = auth.user == null ? "Consulta pública" : auth.user.organization;
        exportCoverage = historyStatus + ". Muestra disponible; no implica cobertura continua.";
    }
    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // - rows: [ StoredReading ], title: Text
    //     -->
    //         exportVisualPdf() -->
    //
    // ----------------------------------------------------------------
    private void exportVisualPdf(List<StoredReading> rows, String title) {
        exportRows = new ArrayList<>(rows);
        exportTitle = title; prepareExportMetadata();
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/pdf")
            .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE, "AERIQ-historial.pdf");
        startActivityForResult(intent, EXPORT_PDF);
    }

    // ----------------------------------------------------------------
    //
    // # effects: usa otros hilos o temporizadores
    // - uri: Text, rows: [ StoredReading ], title: Text
    //     -->
    //         writePdf() <--
    //     <--
    // 0 | java
    //
    // ----------------------------------------------------------------
    private void writePdf(Uri uri, List<StoredReading> rows, String title) {
        maps.execute(() -> {
            android.graphics.pdf.PdfDocument document = new android.graphics.pdf.PdfDocument();

            try (java.io.OutputStream output = getContentResolver().openOutputStream(uri)) {
                if (output == null) throw new java.io.IOException("Destino no disponible");
                android.graphics.Paint bold = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                bold.setTypeface(ui.font(true));
                android.graphics.Paint normal = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                normal.setTypeface(ui.font(false));
                normal.setTextSize(9);
                normal.setColor(0xff17201d);
                java.text.SimpleDateFormat local = new java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault());
                double total = 0, min = Double.MAX_VALUE, max = -Double.MAX_VALUE;
                for (StoredReading reading : rows) {
                    total += reading.value; min = Math.min(min, reading.value); max = Math.max(max, reading.value);
                }
                int pageNumber = 1, index = 0;
                while (index < rows.size() || pageNumber == 1) {
                    android.graphics.pdf.PdfDocument.Page page = document.startPage(
                        new android.graphics.pdf.PdfDocument.PageInfo.Builder(595, 842, pageNumber).create());
                    android.graphics.Canvas canvas = page.getCanvas();
                    float y = 50;
                    if (pageNumber == 1) {
                        bold.setTextSize(18); bold.setColor(0xff0e6b5e);
                        canvas.drawText("AERIQ · Historial de ozono", 40, y, bold); y += 20;
                        normal.setTextSize(10);
                        canvas.drawText(clip(title + " · " + rows.size() + " mediciones · " + exportOrganization, 95), 40, y, normal); y += 16;
                        canvas.drawText(clip(exportCoverage, 95), 40, y, normal); y += 16;
                        if (!rows.isEmpty()) {
                            String unit = rows.get(0).unit;
                            canvas.drawText(String.format(Locale.getDefault(), "Media %.1f %s · Mínimo %.1f · Máximo %.1f",
                                total / rows.size(), unit, min, max), 40, y, normal);
                        }
                        y += 26;
                    }
                    bold.setTextSize(9); bold.setColor(0xff17201d);
                    canvas.drawText("Fecha (hora local)", 40, y, bold);
                    canvas.drawText("Valor", 160, y, bold);
                    canvas.drawText("sensor", 220, y, bold);
                    canvas.drawText("Zona", 390, y, bold);
                    y += 14;
                    normal.setTypeface(ui.font(false));
                normal.setTextSize(9);
                    while (index < rows.size() && y < 805) {
                        StoredReading reading = rows.get(index++);
                        long time = com.aeriq.app.ui.Quality.utc(reading.date);
                        canvas.drawText(time > 0 ? local.format(new Date(time)) : reading.date, 40, y, normal);
                        canvas.drawText(com.aeriq.app.ui.Quality.number(reading.value) + " " + reading.unit, 160, y, normal);
                        canvas.drawText(clip(reading.device, 30), 220, y, normal);
                        canvas.drawText(clip(reading.zone, 32), 390, y, normal);
                        y += 13;
                    }
                    normal.setTextSize(8);
                    canvas.drawText("Página " + pageNumber + " · Mediciones complementarias, no sustituyen a las estaciones oficiales.", 40, 825, normal);
                    document.finishPage(page);
                    pageNumber++;
                    if (rows.isEmpty()) break;
                }
                document.writeTo(output);
                runOnUiThread(() -> message("PDF guardado.", TONE_OK));
            } catch (Exception error) {
                runOnUiThread(() -> message("No se pudo exportar: " + error.getMessage()));
            } finally {
                document.close();
            }
        });
    }

    // ----------------------------------------------------------------
    //
    // - value: Text, length: Z
    //     -->
    //         clip() --x
    //     <--
    // Text
    //
    // ----------------------------------------------------------------
    private static String clip(String value, int length) {
        return value == null ? "" : value.length() <= length ? value : value.substring(0, length - 1) + "…";
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // + rows: [ StoredReading ]
    //     -->
    //         export() -->
    //
    // ----------------------------------------------------------------
    public void export(List<StoredReading> rows) {
        prepareExportMetadata();
        exportRows = new ArrayList<>(rows);
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("text/csv")
            .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE, "AERIQ-historial.csv");
        startActivityForResult(intent, EXPORT);
    }

    // ----------------------------------------------------------------
    //
    // # effects: usa el Bluetooth, usa otros hilos o temporizadores, escribe archivos
    // + request: Z, result: Z, data: Intencion
    //     -->
    //         onActivityResult() -->
    //     <--
    // 0 | java | java
    //
    // ----------------------------------------------------------------
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == ENABLE_BLUETOOTH && ble.bluetoothEnabled()) ble.startScan();
        if (request == EXPORT_HTML && result == RESULT_OK && data != null && exportRows != null) {
            String html = MeasurementReport.html(exportRows, exportTitle, exportOrganization, exportCoverage); exportRows = null;
            Uri uri = data.getData(); maps.execute(() -> {
                try (java.io.OutputStream out = getContentResolver().openOutputStream(uri)) {
                    if (out == null) throw new java.io.IOException("Destino no disponible");
                    out.write(html.getBytes(java.nio.charset.StandardCharsets.UTF_8)); runOnUiThread(() -> message("Informe accesible guardado.", TONE_OK));
                } catch (Exception e) { runOnUiThread(() -> message("No se pudo guardar el informe.", TONE_ERROR)); }
            }); return;
        }
        if (request == EXPORT_PDF && result == RESULT_OK && data != null && exportRows != null) {
            List<StoredReading> rows = exportRows;
            exportRows = null;
            writePdf(data.getData(), rows, exportTitle);
            return;
        }
        if (request == EXPORT && result == RESULT_OK && data != null && exportRows != null) {
            Uri uri = data.getData();
            String csv = MeasurementCsv.format(exportRows, exportOrganization, exportCoverage);
            exportRows = null;
            maps.execute(() -> {

                try (java.io.OutputStream output = getContentResolver().openOutputStream(uri)) {
                    if (output == null) throw new java.io.IOException("Destino no disponible");
                    output.write(csv.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    runOnUiThread(() -> message("CSV guardado.", TONE_OK));
                } catch (Exception error) {
                    runOnUiThread(() -> message("No se pudo exportar: " + error.getMessage()));
                }
            });
        }
    }

    // ================================================================
    // BLOQUE · Utilidades de interfaz
    // Este bloque: soporte, lecturas pendientes y mensajes al usuario.
    // ================================================================
    // ----------------------------------------------------------------
    //
    // +
    //         locationStatus() <--
    //     <--
    // Text
    //
    // ----------------------------------------------------------------
    public String locationStatus() {
        if (!location.allowed()) return "Sin permiso";
        android.location.Location point = location.current();
        return point == null ? "Sin posición reciente: revisa GPS y señal" : "Precisión ±" + Math.round(point.getAccuracy()) + " m · " + Quality.ago(System.currentTimeMillis() - point.getTime());
    }
    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // +
    //         contactSupport() -->
    //
    // ----------------------------------------------------------------
    public void contactSupport() {
        Intent email = new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:codigonorte.aeriq@gmail.com"));
        email.putExtra(Intent.EXTRA_SUBJECT, "Consulta sobre AERIQ");
        try { startActivity(email); }
        catch (android.content.ActivityNotFoundException error) {
            new android.app.AlertDialog.Builder(this).setTitle("Contactar con AERIQ")
                .setMessage("Escribe a codigonorte.aeriq@gmail.com desde tu correo. No incluyas contraseñas ni códigos de acceso.")
                .setPositiveButton("Copiar correo", (dialog, which) -> {
                    ((android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(
                        android.content.ClipData.newPlainText("Correo de AERIQ", "codigonorte.aeriq@gmail.com"));
                }).setNegativeButton("Cerrar", null).show();
        }
    }
    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // +
    //         showPendingReadings() -->
    //
    // ----------------------------------------------------------------
    public void showPendingReadings() {
        field.pendingSummary((text) -> new android.app.AlertDialog.Builder(this).setTitle("Lecturas de esta cuenta")
            .setMessage(text + "\nSe conservan hasta confirmarse o hasta que decidas eliminarlas. No se envían con otra cuenta.")
            .setPositiveButton("Reintentar", (dialog, which) -> retryUploads()).setNegativeButton("Cerrar", null).show());
    }
    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // +
    //         confirmClearPending() -->
    //
    // ----------------------------------------------------------------
    public void confirmClearPending() {
        field.pendingSummary(text -> new android.app.AlertDialog.Builder(this).setTitle("Eliminar pendientes de este móvil")
            .setMessage(text + "\nEsta acción elimina la cola local de tu cuenta y no puede deshacerse. No borra lecturas ya guardadas en el servidor. "
                + "Detendremos la captura antes de eliminarla.")
            .setNegativeButton("Conservar", null).setPositiveButton("Eliminar pendientes", (dialog, which) -> {
                setSharing(false); MeasurementService.stop(this);
                field.clearPending(() -> message("Cola local de esta cuenta eliminada.", TONE_OK));
            }).show());
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // + url: Text
    //     -->
    //         open() -->
    //
    // ----------------------------------------------------------------
    public void open(String url) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
        catch (android.content.ActivityNotFoundException error) { message("No hay navegador disponible.", TONE_ERROR); }
    }

    // ----------------------------------------------------------------
    //
    // +
    //         signedIn() <--
    //     <--
    // B
    //
    // ----------------------------------------------------------------
    public boolean signedIn() { return auth.user != null; }

    /** T73: el admin de campaña (informes.ver) compara también los datos de su campaña. */
    public boolean canCompareCampaign() {
        return auth.user != null && !auth.user.mustChangePassword && auth.user.can(AeriqAuthManager.User.PERMISSION_REPORTS);
    }

    /** T73: comparación de la campaña propia (mobile-team.php?action=compare). Se llama desde un hilo de trabajo. */
    public org.json.JSONObject campaignComparison(int hours) throws Exception { return field.campaignComparison(hours); }

    public static final int TONE_INFO = 0, TONE_OK = 1, TONE_WARN = 2, TONE_ERROR = 3;
    private TextView notice;
    private final Runnable hideNotice = () -> { if (notice != null) notice.animate().alpha(0).setDuration(200).withEndAction(() -> notice.setVisibility(View.GONE)).start(); };
    // ----------------------------------------------------------------
    //
    // + text: Text
    //     -->
    //         message() <--
    //
    // ----------------------------------------------------------------
    public void message(String text) { message(text, TONE_INFO); }

    /**
     * Aviso abajo de la pantalla con el color de su tono (sustituye al Toast gris, que no admite colores).
     * Los errores se quedan más tiempo. Se anuncia también al lector de pantalla.
     */
    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz, usa otros hilos o temporizadores
    // + text: Text, tone: Z
    //     -->
    //         message() -->
    //
    // ----------------------------------------------------------------
    public void message(String text, int tone) {
        if (text == null || text.trim().isEmpty()) return;
        FrameLayout content = findViewById(android.R.id.content);
        if (notice == null) {
            notice = new TextView(this);
            notice.setTextColor(0xffffffff);
            notice.setTextSize(15);
            notice.setPadding(ui.dp(18), ui.dp(14), ui.dp(18), ui.dp(14));
            notice.setElevation(ui.dp(8));
            notice.setVisibility(View.GONE);
            notice.setOnClickListener(view -> hideNotice.run());
            FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
            params.setMargins(ui.dp(16), 0, ui.dp(16), ui.dp(96));
            content.addView(notice, params);
        }
        int color = tone == TONE_OK ? 0xff0e6b5e : tone == TONE_WARN ? 0xffa85a00 : tone == TONE_ERROR ? 0xffb3261e : 0xff1c2522;
        notice.setBackground(ui.shape(color, 16, 0));
        notice.setText(text);
        notice.setContentDescription((tone == TONE_ERROR ? "Error: " : tone == TONE_WARN ? "Aviso: " : "") + text);
        notice.removeCallbacks(hideNotice);
        notice.animate().cancel();
        notice.bringToFront();
        notice.setAlpha(0);
        notice.setVisibility(View.VISIBLE);
        notice.animate().alpha(1).setDuration(180).start();
        notice.announceForAccessibility(notice.getContentDescription());
        notice.postDelayed(hideNotice, tone == TONE_ERROR ? 6000 : 3800);
    }

    // ================================================================
    // BLOQUE · Ciclo de vida y tutorial
    // Este bloque: inicio, parada y destrucción de la actividad, botón atrás y tutorial de la primera vez.
    // ================================================================
    // ----------------------------------------------------------------
    //
    // # effects: usa el Bluetooth
    // +
    //         onStart() -->
    //
    // ----------------------------------------------------------------
    @Override protected void onStart() {
        super.onStart();
        sharing = capture.enabled;
        capture.attach(() -> {
            setSharing(selected() != null && !selected().simulated);
            if (current == Screen.SENSOR || current == Screen.LINK) render();
        });
        started = true;
        if ((ble.selectedAddress != null || ble.preferredAddress != null) && ble.hasScanPermissions() && ble.bluetoothEnabled()) ble.startScan();
        if (sharing) location.start();
        // Al volver a la app se arranca (o se actualiza) el servicio si se está midiendo.
        syncMeasurementService();
        if (mapScreen != null) mapScreen.resume();
        if (!restoring) refreshNotices(); // al volver a la app se actualizan los avisos nuevos
        main.removeCallbacks(tick); // si se estaba midiendo en segundo plano, el tick ya iba: no duplicarlo
        main.post(tick);
    }

    // ----------------------------------------------------------------
    //
    // # effects: usa el Bluetooth
    // +
    //         onStop() -->
    //
    // ----------------------------------------------------------------
    @Override protected void onStop() {
        capture.detach();
        started = false;
        // Midiendo, la captura sigue con el móvil bloqueado o en otra app: BLE, GPS y reintentos de envío
        // continúan y MeasurementService mantiene viva la app. Sin medir, se para todo como antes.
        if (!measuring() || !MeasurementService.isRunning()) {
            main.removeCallbacks(tick);
            ble.stopScan();
            location.stop();
        }
        main.removeCallbacks(tick);
        if (mapScreen != null) mapScreen.pause();
        super.onStop();
    }

    // ----------------------------------------------------------------
    //
    // # effects: usa el Bluetooth
    // +
    //         onDestroy() -->
    //
    // ----------------------------------------------------------------
    @Override protected void onDestroy() {
        // La captura vive en esta actividad: sin ella el servicio no tiene nada que mantener.
        capture.detach();
        main.removeCallbacks(tick);
        if (!capture.enabled) { ble.stopScan(); location.stop(); }
        if (mapScreen != null) mapScreen.close();
        screenState.assistant.listen(null);

        maps.shutdownNow();
        super.onDestroy();
    }

    // ----------------------------------------------------------------
    //
    // +
    //         onBackPressed() <--
    //
    // ----------------------------------------------------------------
    @android.annotation.SuppressLint("GestureBackNavigation")
    @Override public void onBackPressed() {
        navigateBack();
    }

    private SplashView splash;
    private SpotlightTour tutorial;

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // -
    //         showIntro() -->
    //
    // ----------------------------------------------------------------
    private void showIntro() {
        FrameLayout content = findViewById(android.R.id.content);
        splash = new SplashView(this);
        content.addView(splash, new FrameLayout.LayoutParams(-1, -1));
        splash.start(() -> {
            content.removeView(splash);
            splash = null;
            if (!prefs.tutorialSeen()) showTutorial();
        });
    }

    /**
     * Tutorial de la app (HU33): tour con foco sobre la app real. Se hace en el mapa, que existe con y sin cuenta.
     * Al terminarlo o saltarlo queda marcado como visto y no vuelve a salir solo (se puede repetir desde Aprende o
     * desde Cuenta → Ayuda y contacto).
     */
    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz, usa otros hilos o temporizadores
    // +
    //         showTutorial() -->
    //
    // ----------------------------------------------------------------
    public void showTutorial() {
        if (tutorial != null || splash != null) return;
        if (restoring) { main.postDelayed(this::showTutorial, 150); return; } // aún se está abriendo la sesión
        if (auth.user != null && auth.user.mustChangePassword) return;       // primero, la contraseña nueva
        if (current != Screen.MAP) go(Screen.MAP);
        FrameLayout content = findViewById(android.R.id.content);
        appFrame.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        tutorial = new SpotlightTour(this, ui, tourSteps(), tag -> getWindow().getDecorView().findViewWithTag(tag), () -> {
            prefs.setTutorialSeen();
            content.removeView(tutorial);
            tutorial = null;
            appFrame.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        });
        content.addView(tutorial, new FrameLayout.LayoutParams(-1, -1));
        tutorial.start();
    }

    // ----------------------------------------------------------------
    //
    // # effects: usa el Bluetooth
    // -
    //         tourSteps() -->
    //     <--
    // [ Step ]
    //
    // ----------------------------------------------------------------
    private List<SpotlightTour.Step> tourSteps() {
        boolean signedIn = auth.user != null;
        List<SpotlightTour.Step> steps = new ArrayList<>();
        steps.add(new SpotlightTour.Step("tour:search", "Busca cualquier sitio",
            "Escribe una ciudad o una dirección para ver cómo está el ozono en esa zona."));
        steps.add(new SpotlightTour.Step("tour:legend", "Qué significan los colores",
            "El color difuminado de cada zona es el ozono estimado: verde bajo, naranja moderado y rojo alto. En gris hay "
                + "pocas mediciones para dar un nivel, y sin color no hay datos (no significa aire limpio)."));
        steps.add(new SpotlightTour.Step("tour:layers", "Capas del mapa",
            "Elige el periodo (últimas 24 h, 7 días o todo) y qué ver. «Zonas con mediciones» marca dónde hay datos aunque "
                + "estés lejos; los puntos de medición se activan aquí."));
        steps.add(new SpotlightTour.Step("tour:locate", "Tu ubicación",
            "Centra el mapa donde estás. La app te pedirá permiso de ubicación solo cuando toques este botón."));
        steps.add(new SpotlightTour.Step("tour:tab:" + Screen.LEARN.name(), "Aprende",
            "Qué es el ozono, cómo afecta a la salud y qué dice la normativa. Desde aquí puedes repetir este tutorial."));
        steps.add(new SpotlightTour.Step("tour:tab:" + Screen.SENSOR.name(), "Tu sensor",
            "Si mides con un sensor, enciéndelo y acércalo al móvil: la app lo busca por Bluetooth (y te pide ese permiso "
                + "entonces). Con un solo sensor asignado lo elige sola; con varios, lo tocas en «Vincular». Aquí ves el ozono "
                + "en directo." + (signedIn ? "" : " Los sensor los asigna tu organización.")));
        steps.add(new SpotlightTour.Step("tour:tab:" + Screen.PANEL.name(), "Tu panel",
            "Lo que gestionas desde la web y, si eres admin de campaña, «Asignar un sensor con el móvil»."));
        steps.add(new SpotlightTour.Step("tour:tab:" + Screen.ACCOUNT.name(), signedIn ? "Tu cuenta" : "Entra con tu cuenta",
            signedIn ? "Tus datos, la mensajería con tu admin o tu equipo, el acceso con huella o cara y la ayuda."
                : "Las cuentas las da tu organización con los kits de AERIQ. Si te la han dado, entra aquí con tu correo. "
                + "Sin cuenta puedes usar el mapa y Aprende."));
        return steps;
    }

    // ----------------------------------------------------------------
    //
    // -
    //         navigateBack() <--
    //
    // ----------------------------------------------------------------
    private void navigateBack() {
        if (splash != null) return; // la animación dura menos de 2 s y termina sola
        if (tutorial != null) { tutorial.back(); return; }
        switch (current) {
            case FORGOT: go(Screen.LOGIN); break;
            case RESET: go(Screen.FORGOT); break;
            case CONFIG: case HISTORY: case LINK: go(Screen.SENSOR); break;
            case ASSIGN: go(Screen.PANEL); break;
            case PRIVACY: if (!signedIn()) { go(Screen.LOGIN); break; }
            case EDIT_PROFILE: case CHANGE_PASSWORD: case SERVICES: case NOTICES: go(Screen.ACCOUNT); break;
            case NOTICE: case NOTICE_NEW: go(Screen.NOTICES); break;
            case MAP: case LOGIN: finish(); break;
            default: go(Screen.MAP);
        }
    }
}
