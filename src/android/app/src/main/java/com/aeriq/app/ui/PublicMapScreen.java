package com.aeriq.app.ui;
/*
 * Fichero: PublicMapScreen.java
 * Autor: Codigo Norte
 * Descripción: Pantalla del mapa: capas de ozono interpoladas, búsqueda de lugares y ficha inferior.
 * Fecha: 2026-09-25
 * Copyright (c) 2026 Codigo Norte
 */
import android.graphics.Color;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Drawable;
import android.location.Location;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import com.aeriq.app.MainActivity;
import com.aeriq.app.MainActivity.Screen;
import com.aeriq.app.R;
import com.aeriq.app.data.ForegroundCaptureLocation;
import com.aeriq.app.data.PlaceSearch;
import com.aeriq.app.data.PublicReadings;
import com.aeriq.app.data.PublicReadings.Estimate;
import com.aeriq.app.data.PublicReadings.Reading;
import com.aeriq.app.data.PublicReadings.Reason;
import org.osmdroid.config.Configuration;
import org.osmdroid.events.MapEventsReceiver;
import org.osmdroid.tileprovider.tilesource.TileSourceFactory;
import org.osmdroid.util.BoundingBox;
import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.MapView;
import org.osmdroid.views.overlay.MapEventsOverlay;
import org.osmdroid.views.overlay.Marker;
import org.osmdroid.views.overlay.Overlay;
import org.osmdroid.api.IGeoPoint;
import org.osmdroid.events.DelayedMapListener;
import org.osmdroid.events.MapListener;
import org.osmdroid.events.ScrollEvent;
import org.osmdroid.events.ZoomEvent;
import org.osmdroid.views.Projection;
import java.util.*;
import java.util.concurrent.ExecutorService;

import static com.aeriq.app.ui.Views.*;

/** Mapa de ozono: mapa real (OpenStreetMap), búsqueda mundial y ficha de la zona elegida. */
public final class PublicMapScreen {
    private static final GeoPoint CAMPUS = new GeoPoint(38.99665, -0.16601);
    private static final double NEAR_ZONE_METERS = 3000;
    private static final int RADIUS_STEP = 5;
    /** Separación (dp) entre los puntos evaluados para pintar las zonas. */
    private static final int ZONE_STEP_DP = 4;
    /** Celdas de margen fuera de la vista: más que el desvanecido del borde, para que una zona que sigue fuera de la
     *  pantalla no se desvanezca en el borde de la pantalla. */
    private static final int ZONE_MARGIN = 20;
    /** Opacidad de las zonas coloreadas (la misma que en la web: 150 de 255). */
    private static final int ZONE_ALPHA = 0x96 << 24;
    /** T53: distancia (m) a partir de la cual dos mediciones se cuentan como lugares distintos. */
    private static final double PLACE_JOIN_METERS = 1000;
    private final ZoneOverlay zoneOverlay = new ZoneOverlay();
    private final MainActivity activity;
    private final Views ui;
    private final ExecutorService worker;
    private final ForegroundCaptureLocation location;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final MapView map;
    private final EditText query;
    private final LinearLayout suggestions;
    private final LinearLayout warning;
    private final TextView warningText;
    private final Switch markers, zones, dark, campaignRadius, coverage, stationsToggle;
    // T75: estaciones oficiales (Red Valenciana de Vigilancia, GVA) en una capa aparte, activa al abrir el mapa; se
    // vuelven a pedir al mover el centro más de 10 km.
    private List<com.aeriq.app.data.OfficialStations.Station> stations = Collections.emptyList();
    private GeoPoint stationsCenter;
    private int stationsRequest;
    private final TextView coverageHint;
    private final SeekBar radiusSeek;
    private final TextView radiusValue, radiusLabel, legend;
    // Ficha inferior
    private final View zoneDot;
    private final TextView zoneTitle, zoneSubtitle, zoneValue, zoneUnit, zoneChip, zoneUpdated;
    private List<Reading> readings = Collections.emptyList();
    // Interpolación (T25): posiciones de soporte por campaña, unidad y origen; el cálculo está en PublicReadings.
    private List<List<Reading>> groups = Collections.emptyList();
    private int radiusOverride;
    private int hours = 24;
    /** T69: false = mapa de ozono (el de siempre); true = temperatura del sensor, con su escala en °C. */
    private boolean temperature;
    private TextView dataStatus;
    private PublicReadings.Result dataResult;
    private boolean restoredViewport;
    private View historyAction, historyGap;
    private GeoPoint queried;
    private int request, searchRequest;
    private boolean closed, suppressSuggestions;
    private Marker locationMarker;
    private GeoPoint here;
    private String placeLabel = "";
    private int placeRequest, warningLevel;
    private boolean autoLocated, loaded;
    private Runnable pendingSearch;

    // ================================================================
    // BLOQUE · Construcción de la pantalla
    // Este bloque: mapa, controles, ficha inferior y buscador.
    // ================================================================
    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // + activity: MainActivity, ui: Views, stage: Vista, worker: ExecutorService
    //     -->
    //         PublicMapScreen() -->
    //
    // ----------------------------------------------------------------
    public PublicMapScreen(MainActivity activity, Views ui, FrameLayout stage, ExecutorService worker) {
        this.activity = activity;
        this.ui = ui;
        this.worker = worker;
        hours = activity.screenState().map.getInt("hours", 24);
        temperature = activity.screenState().map.getBoolean("temperature", false);
        restoredViewport = activity.screenState().map.containsKey("center_lat");
        autoLocated = restoredViewport;
        location = new ForegroundCaptureLocation(activity);
        Configuration.getInstance().setUserAgentValue("AERIQ-Android/1.0 (" + activity.getPackageName() + ")");

        // ---------- Mapa real a pantalla completa con controles flotantes ----------
        FrameLayout frame = stage;
        frame.setBackgroundColor(SOFT);
        map = new MapView(activity);
        map.setTileSource(TileSourceFactory.MAPNIK);
        // Atenúa el estilo Mapnik para acercarlo al Positron claro de la web sin apagar las capas de datos.
        map.getOverlayManager().getTilesOverlay().setColorFilter(lightMapFilter());
        map.setMultiTouchControls(true);
        map.getZoomController().setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER);
        map.setTilesScaledToDpi(true);
        map.getController().setZoom(15.0);
        map.getController().setCenter(restoredViewport ? new GeoPoint(activity.screenState().map.getDouble("center_lat"), activity.screenState().map.getDouble("center_lon")) : CAMPUS);
        if (restoredViewport) map.getController().setZoom(activity.screenState().map.getDouble("zoom", 15));
        map.setOnTouchListener((view, event) -> {
            int action = event.getActionMasked();
            view.getParent().requestDisallowInterceptTouchEvent(action != android.view.MotionEvent.ACTION_UP
                && action != android.view.MotionEvent.ACTION_CANCEL);
            if (action == android.view.MotionEvent.ACTION_DOWN) hideSuggestions();
            return false;
        });
        frame.addView(map, new FrameLayout.LayoutParams(-1, -1));
        // Las zonas dependen de la vista: se recalculan al terminar de mover o ampliar el mapa, y en el primer dibujado.
        map.addMapListener(new DelayedMapListener(new MapListener() {
            // ----------------------------------------------------------------
            //
            // + event: ScrollEvent
            //     -->
            //         onScroll() <--
            //     <--
            // B
            //
            // ----------------------------------------------------------------
            @Override public boolean onScroll(ScrollEvent event) { draw(); loadStations(false); return false; }
            // ----------------------------------------------------------------
            //
            // + event: ZoomEvent
            //     -->
            //         onZoom() <--
            //     <--
            // B
            //
            // ----------------------------------------------------------------
            @Override public boolean onZoom(ZoomEvent event) { draw(); return false; }
        }, 150));
        map.addOnFirstLayoutListener((view, left, top, right, bottom) -> draw());

        // Buscador (cualquier ciudad, pueblo o dirección del mundo)
        LinearLayout searchBar = ui.row();
        searchBar.setBackground(ui.shape(WHITE, 30, 0));
        searchBar.setElevation(ui.dp(4));
        searchBar.setPadding(ui.dp(16), 0, ui.dp(16), 0);
        ImageView searchIcon = ui.image(R.drawable.ic_search, 22, 22);
        searchIcon.setColorFilter(MUTED);
        searchBar.addView(searchIcon, new LinearLayout.LayoutParams(ui.dp(22), ui.dp(22)));
        query = new EditText(activity);
        query.setSingleLine(true);
        query.setContentDescription("Buscar ciudad o dirección");
        query.setText(activity.screenState().map.getString("query", ""));
        query.setBackground(null);
        query.setHint("Buscar ciudad o dirección…");
        query.setHintTextColor(MUTED);
        query.setTextColor(INK);
        query.setTextSize(16);
        query.setPadding(ui.dp(12), 0, ui.dp(4), 0);
        query.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        query.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        query.setMinimumHeight(ui.dp(56));
        searchBar.addView(query, new LinearLayout.LayoutParams(0, -2, 1));
        // «Lista» está en la cabecera (MainActivity, caso MAP), que llama a showMeasurementsList().
        searchBar.setTag("tour:search"); // elementos que ilumina el tour (HU33)
        LinearLayout topOverlay = ui.column();
        topOverlay.addView(searchBar, new LinearLayout.LayoutParams(-1, -2));
        // Estado de los datos: una línea de texto sin caja para tapar lo mínimo del mapa.
        // Un halo blanco la hace legible sobre cualquier tesela; la zona táctil sigue siendo de 48 dp.
        dataStatus = ui.text("Consultando mediciones…", 13, false, MUTED);
        dataStatus.setPadding(ui.dp(12), 0, ui.dp(12), 0);
        dataStatus.setMinHeight(ui.dp(48));
        dataStatus.setGravity(Gravity.CENTER);
        dataStatus.setMaxLines(2);
        dataStatus.setShadowLayer(ui.dp(4), 0, 0, WHITE);
        dataStatus.setOnClickListener(view -> load());
        dataStatus.setContentDescription(null);
        androidx.core.view.ViewCompat.replaceAccessibilityAction(dataStatus,
            androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_CLICK,
            "Actualizar los datos", null);
        topOverlay.addView(dataStatus, new LinearLayout.LayoutParams(-1, -2));
        frame.addView(topOverlay, frameParams(-1, -2, Gravity.TOP, 12, 12, 12, 0));

        // Aviso según el ozono de la zona seleccionada (solo moderado o alto)
        warning = ui.row();
        warning.setBackground(ui.shape(0xfffdf3df, 18, 0xfff1d49b));
        warning.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
        ImageView alert = ui.image(R.drawable.ic_alert, 20, 20);
        alert.setColorFilter(Quality.MEDIUM_TEXT);
        warning.addView(alert, new LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)));
        warningText = ui.text("", 14, false, 0xff4a3a1c);
        warningText.setPadding(ui.dp(12), 0, 0, 0);
        warning.addView(warningText, new LinearLayout.LayoutParams(0, -2, 1));
        warning.setVisibility(View.GONE);
        topOverlay.addView(warning, new LinearLayout.LayoutParams(-1, -2));

        // Sugerencias del buscador (encima del aviso)
        suggestions = ui.column();
        suggestions.setBackground(ui.shape(WHITE, 18, LINE));
        suggestions.setElevation(ui.dp(6));
        suggestions.setVisibility(View.GONE);
        frame.addView(suggestions, frameParams(-1, -2, Gravity.TOP, 12, 74, 12, 0));

        // Controles: mi ubicación, capas, actualizar. Una sola tarjeta con separadores, como en el diseño.
        LinearLayout controls = ui.column();
        controls.setBackground(ui.shape(WHITE, 18, 0));
        controls.setElevation(ui.dp(4));
        View locateButton = control(R.drawable.ic_target, "Mostrar mi ubicación", () -> {
            if (location.allowed()) locate();
            else activity.locateMap();
        });
        locateButton.setTag("tour:locate");
        controls.addView(locateButton);
        // T55: sin cuenta solo se ve el mapa con las mediciones reales; las capas son para quien tiene cuenta.
        // El aviso de vista vacía sigue llevando a las zonas con mediciones.
        if (activity.signedIn()) {
            View layersButton = control(R.drawable.ic_layers, "Capas del mapa", this::showLayers);
            layersButton.setTag("tour:layers");
            controls.addView(controlDivider());
            controls.addView(layersButton);
        }
        controls.addView(controlDivider());
        controls.addView(control(R.drawable.ic_refresh, "Actualizar mediciones", this::load));

        // Leyenda: una línea dentro del panel inferior (no flota sobre el mapa).
        legend = ui.text("", 14, false, INK);
        legend.setText(legendText(false));
        legend.setGravity(Gravity.CENTER_VERTICAL);
        legend.setPadding(0, ui.dp(2), 0, ui.dp(12));
        legend.setTag("tour:legend");

        // Fila flotante encima del panel: asistente a la izquierda y controles a la derecha.
        // Va dentro del mismo grupo que el panel para subir y bajar con él.
        LinearLayout floating = ui.row();
        floating.setGravity(Gravity.BOTTOM);
        floating.setPadding(ui.dp(12), 0, ui.dp(12), ui.dp(12));
        LinearLayout assistant = ui.row();
        assistant.setGravity(Gravity.CENTER);
        assistant.setBackground(ui.shape(GREEN, 24, 0));
        assistant.setElevation(ui.dp(3));
        assistant.setMinimumHeight(ui.dp(48));
        assistant.setPadding(ui.dp(16), ui.dp(8), ui.dp(18), ui.dp(8));
        ImageView chat = ui.image(R.drawable.ic_chat, 20, 20);
        chat.setColorFilter(WHITE);
        assistant.addView(chat, new LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)));
        TextView assistantLabel = ui.text("Pregunta al asistente", 15, true, WHITE);
        assistantLabel.setPadding(ui.dp(10), 0, 0, 0);
        assistant.addView(assistantLabel);
        assistant.setOnClickListener(view -> activity.go(Screen.ASSISTANT));
        LinearLayout assistantBox = ui.column();
        assistantBox.setGravity(Gravity.BOTTOM);
        assistantBox.setPadding(0, 0, ui.dp(8), 0);
        assistantBox.addView(assistant, new LinearLayout.LayoutParams(-2, -2));
        floating.addView(assistantBox, new LinearLayout.LayoutParams(0, -2, 1));
        floating.addView(controls);

        // ---------- Capas ----------
        // Los controles se crean una vez (conservan su estado) y se muestran en una hoja de la app.
        zones = ui.toggle(true);
        // T54: los puntos no salen al abrir el mapa; se activan en Capas.
        markers = ui.toggle(false);
        coverage = ui.toggle(false);
        dark = ui.toggle(false);
        campaignRadius = ui.toggle(true);
        stationsToggle = ui.toggle(true);
        stationsToggle.setOnCheckedChangeListener((button, checked) -> {
            if (checked) loadStations(true);
            else { stationsRequest++; stations = Collections.emptyList(); stationsCenter = null; draw(); }
        });
        dark.setOnCheckedChangeListener((button, checked) -> {
            map.getOverlayManager().getTilesOverlay().setColorFilter(checked
                ? darkMapFilter() : lightMapFilter());
            map.invalidate();
        });
        zones.setOnCheckedChangeListener((button, checked) -> draw());
        markers.setOnCheckedChangeListener((button, checked) -> draw());
        // Al activar «Zonas con mediciones» sin ninguna en la vista, el mapa se aleja hasta verlas todas.
        coverage.setOnCheckedChangeListener((button, checked) -> {
            draw();
            if (checked && !readings.isEmpty() && !anyInView()) showAllPlaces();
        });
        // Radio de interpolación: por defecto el de cada campaña; el control lo sustituye solo en esta vista.
        radiusValue = ui.text("", 17, true, GREEN);
        radiusLabel = ui.text("", 12, false, MUTED);
        radiusSeek = new SeekBar(activity);
        radiusSeek.setMax((PublicReadings.RADIUS_MAX - PublicReadings.RADIUS_MIN) / RADIUS_STEP);
        radiusSeek.setProgress((PublicReadings.RADIUS_DEFAULT - PublicReadings.RADIUS_MIN) / RADIUS_STEP);
        radiusSeek.setContentDescription("Radio de interpolación, de 20 a 100 metros");
        radiusSeek.setMinimumHeight(ui.dp(48));
        radiusSeek.setProgressTintList(android.content.res.ColorStateList.valueOf(GREEN));
        radiusSeek.setThumbTintList(android.content.res.ColorStateList.valueOf(GREEN));
        radiusSeek.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0xffcfd8d4));
        radiusSeek.setPadding(ui.dp(4), ui.dp(12), ui.dp(4), ui.dp(12));
        campaignRadius.setOnCheckedChangeListener((button, checked) -> {
            radiusOverride = checked ? 0 : PublicReadings.RADIUS_MIN + radiusSeek.getProgress() * RADIUS_STEP;
            refreshRadius();
        });
        radiusSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            // ----------------------------------------------------------------
            //
            // # effects: modifica la interfaz
            // + bar: SeekBar, progress: Z, from_user: B
            //     -->
            //         onProgressChanged() -->
            //
            // ----------------------------------------------------------------
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (!fromUser) return;
                // Al desmarcar el interruptor, su propio aviso aplica el radio elegido.
                if (campaignRadius.isChecked()) { campaignRadius.setChecked(false); return; }
                radiusOverride = PublicReadings.RADIUS_MIN + progress * RADIUS_STEP;
                refreshRadius();
            }
            // ----------------------------------------------------------------
            //
            // + bar: SeekBar
            //     -->
            //         onStartTrackingTouch() --x
            //
            // ----------------------------------------------------------------
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            // ----------------------------------------------------------------
            //
            // + bar: SeekBar
            //     -->
            //         onStopTrackingTouch() --x
            //
            // ----------------------------------------------------------------
            @Override public void onStopTrackingTouch(SeekBar bar) { }
        });
        showRadius();

        // ---------- Ficha de la zona ----------
        // Panel inferior arrastrable: plegado solo enseña la rayita y la zona; desplegado, todo.
        LinearLayout sheet = ui.column();
        GradientDrawable sheetBackground = new GradientDrawable();
        sheetBackground.setColor(WHITE);
        float corner = ui.dp(36);
        sheetBackground.setCornerRadii(new float[]{corner, corner, corner, corner, 0, 0, 0, 0});
        sheet.setBackground(sheetBackground);
        sheet.setElevation(ui.dp(10));
        sheet.setPadding(ui.dp(18), ui.dp(10), ui.dp(18), ui.dp(18));
        grip = ui.column();
        View handle = new View(activity);
        handle.setBackground(ui.shape(0xffd5dcd9, 3, 0));
        LinearLayout.LayoutParams handleParams = new LinearLayout.LayoutParams(ui.dp(44), ui.dp(5));
        handleParams.gravity = Gravity.CENTER_HORIZONTAL;
        handleParams.bottomMargin = ui.dp(14);
        grip.addView(handle, handleParams);
        grip.setContentDescription("Arrastra hacia arriba para ver la zona");
        grip.addView(legend, new LinearLayout.LayoutParams(-1, -2));
        View legendLine = new View(activity);
        legendLine.setBackgroundColor(LINE);
        LinearLayout.LayoutParams legendLineParams = new LinearLayout.LayoutParams(-1, ui.dp(1));
        legendLineParams.bottomMargin = ui.dp(12);
        grip.addView(legendLine, legendLineParams);

        LinearLayout top = ui.row();
        zoneDot = new View(activity);
        LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(ui.dp(16), ui.dp(16));
        dotParams.rightMargin = ui.dp(14);
        top.addView(zoneDot, dotParams);
        LinearLayout names = ui.column();
        zoneTitle = ui.text("Cargando mediciones…", 20, true, INK);
        zoneSubtitle = ui.text("Mediciones publicadas por cada campaña", 14, false, MUTED);
        names.addView(zoneTitle);
        names.addView(zoneSubtitle);
        top.addView(names, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout valueBox = ui.row();
        valueBox.setGravity(Gravity.BOTTOM);
        zoneValue = ui.text("—", 34, true, INK);
        zoneValue.setLetterSpacing(0);
        zoneValue.setIncludeFontPadding(false);
        zoneUnit = ui.text("", 13, false, MUTED);
        zoneUnit.setPadding(ui.dp(4), 0, 0, ui.dp(4));
        valueBox.addView(zoneValue);
        valueBox.addView(zoneUnit);
        top.addView(valueBox);
        if (activity.getResources().getConfiguration().fontScale >= 1.5f) {
            top.removeAllViews(); top.setOrientation(LinearLayout.VERTICAL);
            LinearLayout labelRow = ui.row();
            labelRow.addView(zoneDot, dotParams);
            names.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
            labelRow.addView(names);
            top.addView(labelRow, new LinearLayout.LayoutParams(-1, -2));
            top.addView(valueBox, new LinearLayout.LayoutParams(-1, -2));
        }
        top.setPadding(0, 0, 0, ui.dp(8));
        grip.addView(top, new LinearLayout.LayoutParams(-1, -2));
        sheet.addView(grip, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout meta = ui.row();
        meta.setPadding(0, ui.dp(8), 0, ui.dp(16));
        zoneChip = ui.text("Calidad: —", 14, true, MUTED);
        zoneChip.setPadding(ui.dp(14), ui.dp(7), ui.dp(14), ui.dp(7));
        zoneChip.setBackground(ui.shape(0xffeff3f1, 18, 0));
        meta.addView(zoneChip);
        zoneUpdated = ui.text("", 13, false, MUTED);
        zoneUpdated.setGravity(Gravity.END);
        meta.addView(zoneUpdated, new LinearLayout.LayoutParams(0, -2, 1));
        sheet.addView(meta, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout actions = ui.row();
        LinearLayout history = ui.row();
        history.setGravity(Gravity.CENTER);
        history.setBackground(ui.shape(WHITE, 28, LINE));
        ImageView chart = ui.image(R.drawable.ic_chart, 20, 20);
        chart.setColorFilter(INK);
        history.addView(chart, new LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)));
        TextView historyLabel = ui.text("Ver historial", 15, true, INK);
        historyLabel.setPadding(ui.dp(10), 0, 0, 0);
        history.addView(historyLabel);
        history.setOnClickListener(view -> activity.go(Screen.HISTORY));
        history.setMinimumHeight(ui.dp(54)); history.setPadding(ui.dp(8), ui.dp(12), ui.dp(8), ui.dp(12));
        actions.addView(history, new LinearLayout.LayoutParams(0, -2, 1));
        View gap = new View(activity);
        actions.addView(gap, new LinearLayout.LayoutParams(ui.dp(10), 1));
        historyAction = history;
        historyGap = gap;
        LinearLayout compare = ui.row();
        compare.setGravity(Gravity.CENTER);
        compare.setBackground(ui.shape(GREEN, 28, 0));
        ImageView scale = ui.image(R.drawable.ic_scale, 20, 20);
        scale.setColorFilter(WHITE);
        compare.addView(scale, new LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)));
        TextView compareLabel = ui.text("Comparar zonas", 15, true, WHITE);
        compareLabel.setPadding(ui.dp(10), 0, 0, 0);
        compare.addView(compareLabel);
        compare.setOnClickListener(view -> activity.go(Screen.COMPARE));
        compare.setMinimumHeight(ui.dp(54)); compare.setPadding(ui.dp(8), ui.dp(12), ui.dp(8), ui.dp(12));
        actions.addView(compare, new LinearLayout.LayoutParams(0, -2, 1));
        if (activity.getResources().getConfiguration().fontScale >= 1.5f) {
            meta.setOrientation(LinearLayout.VERTICAL); zoneUpdated.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
            actions.setOrientation(LinearLayout.VERTICAL); history.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
            gap.setLayoutParams(new LinearLayout.LayoutParams(1, ui.dp(8))); compare.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        }
        sheet.addView(actions, new LinearLayout.LayoutParams(-1, -2));

        TextView disclaimer = ui.text("Mediciones complementarias: no sustituyen a las estaciones oficiales de vigilancia. "
            + "Mapa © OpenStreetMap contributors.", 12, false, MUTED);
        disclaimer.setPadding(0, ui.dp(14), 0, 0);
        sheet.addView(disclaimer);

        // T53: aviso cuando la vista no tiene mediciones (o el periodo no tiene ninguna), con la acción para verlas.
        coverageHint = ui.text("", 14, true, WHITE);
        coverageHint.setGravity(Gravity.CENTER);
        // Fondo oscuro al 80 % para que deje entrever el mapa; el texto blanco sigue bien contrastado.
        coverageHint.setBackground(ui.shape((0xcc << 24) | (DARK & 0x00ffffff), 22, 0));
        coverageHint.setElevation(ui.dp(4));
        coverageHint.setPadding(ui.dp(18), ui.dp(11), ui.dp(18), ui.dp(11));
        coverageHint.setMinHeight(ui.dp(44));
        coverageHint.setVisibility(View.GONE);
        LinearLayout.LayoutParams hintParams = new LinearLayout.LayoutParams(-2, -2);
        hintParams.gravity = Gravity.CENTER_HORIZONTAL;
        hintParams.bottomMargin = ui.dp(10);

        bottom = ui.column();
        bottom.addView(coverageHint, hintParams);
        bottom.addView(floating, new LinearLayout.LayoutParams(-1, -2));
        android.widget.ScrollView sheetScroll = new android.widget.ScrollView(activity);
        sheetScroll.setFillViewport(false); sheetScroll.addView(sheet);
        bottom.addView(sheetScroll, new LinearLayout.LayoutParams(-1, -2));
        frame.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
            int available = Math.max(ui.dp(140), b - t - ui.dp(160));
            int height = Math.min(sheet.getMeasuredHeight(), available);
            if (height > 0 && sheetScroll.getLayoutParams().height != height) {
                sheetScroll.getLayoutParams().height = height; sheetScroll.requestLayout();
            }
        });
        bottomViewport = new FrameLayout(activity);
        bottomViewport.setOutlineProvider(new android.view.ViewOutlineProvider() {
            // ----------------------------------------------------------------
            //
            // + view: Vista, outline: Outline
            //     -->
            //         getOutline() <--
            //
            // ----------------------------------------------------------------
            @Override public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), ui.dp(28));
            }
        });
        bottomViewport.setClipToOutline(true);
        bottomViewport.addView(bottom, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        frame.addView(bottomViewport, new FrameLayout.LayoutParams(-1, -1));
        sheet.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) -> {
            // Plegado solo enseña la rayita y la leyenda; los datos de la zona se ven al desplegarlo.
            int visible = grip.getTop() + legend.getBottom();
            int offset = Math.max(0, sheetScroll.getHeight() - visible);
            if (offset == hiddenOffset) return;
            hiddenOffset = offset;
            bottom.setTranslationY(expanded ? 0 : hiddenOffset);
        });
        grip.setFocusable(true);
        grip.setOnClickListener(view -> setExpanded(!expanded));
        androidx.core.view.ViewCompat.replaceAccessibilityAction(grip,
            androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_EXPAND,
            "Mostrar detalle de la zona", (view, args) -> { setExpanded(true); return true; });
        androidx.core.view.ViewCompat.replaceAccessibilityAction(grip,
            androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_COLLAPSE,
            "Ocultar detalle de la zona", (view, args) -> { setExpanded(false); return true; });
        grip.setOnTouchListener(this::dragSheet);

        // ---------- Búsqueda ----------
        query.addTextChangedListener(new TextWatcher() {
            // ----------------------------------------------------------------
            //
            // + s: Text, start: Z, count: N, after: Z
            //     -->
            //         beforeTextChanged() --x
            //
            // ----------------------------------------------------------------
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            // ----------------------------------------------------------------
            //
            // + s: Text, start: Z, before: Z, count: N
            //     -->
            //         onTextChanged() --x
            //
            // ----------------------------------------------------------------
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            // ----------------------------------------------------------------
            //
            // # effects: usa otros hilos o temporizadores
            // + text: Editable
            //     -->
            //         afterTextChanged() -->
            //
            // ----------------------------------------------------------------
            @Override public void afterTextChanged(Editable text) {
                if (suppressSuggestions) return;
                if (pendingSearch != null) main.removeCallbacks(pendingSearch);
                String term = text.toString().trim();
                if (term.length() < 2) { hideSuggestions(); return; }
                pendingSearch = () -> suggest(term, false);
                main.postDelayed(pendingSearch, 450);
            }
        });
        query.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            if (pendingSearch != null) main.removeCallbacks(pendingSearch);
            suggest(query.getText().toString(), true);
            return true;
        });

        android.os.Bundle saved = activity.screenState().map;
        zones.setChecked(saved.getBoolean("zones", true)); markers.setChecked(saved.getBoolean("markers", false));
        coverage.setChecked(saved.getBoolean("coverage", false)); dark.setChecked(saved.getBoolean("dark", false));
        radiusSeek.setProgress(saved.getInt("radiusProgress", radiusSeek.getProgress()));
        campaignRadius.setChecked(saved.getBoolean("campaignRadius", true));
        stationsToggle.setChecked(saved.getBoolean("stations", true));
        showZone(null, null, null);
        load();
        // Activas por defecto: setChecked(true) no avisa si ya estaba marcada, así que se piden aquí.
        loadStations(true);
    }

    // ================================================================
    // BLOQUE · Ficha inferior y controles
    // Este bloque: arrastre de la ficha, controles del mapa, leyenda y radio de interpolación.
    // ================================================================
    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // +
    //         showMeasurementsList() -->
    //
    // ----------------------------------------------------------------
    public void showMeasurementsList() {
        List<String> rows = new ArrayList<>();
        if (dataResult != null) rows.add((dataResult.fromCache ? "Copia sin conexión de " : "Consulta de ") + Quality.when(dataResult.fetchedAt)
            + (dataResult.truncated ? ". Muestra parcial." : "."));
        for (Reading r : readings) rows.add(r.zone + " · " + (r.temperature() ? PublicReadings.celsius(r.value) + " °C · temperatura del sensor"
            : Quality.number(r.value) + " " + r.unit + " · " + Quality.label(Quality.level(r.value, r.medium, r.high))) + "\n" + Quality.when(Quality.utc(r.date))
            + " · Campaña " + r.campaign + (r.simulated ? " · Simulada" : " · Real"));
        AccessibleData.show(activity, "Mediciones publicadas", rows);
    }

    private FrameLayout bottomViewport;

    // ----------------------------------------------------------------
    //
    // + clearance: Z
    //     -->
    //         setNavigationClearance() -->
    //
    // ----------------------------------------------------------------
    public void setNavigationClearance(int clearance) {
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) bottomViewport.getLayoutParams();
        if (params.bottomMargin == clearance) return;
        params.setMargins(ui.dp(12), 0, ui.dp(12), clearance);
        bottomViewport.setLayoutParams(params);
    }

    private LinearLayout grip, bottom;
    private int hiddenOffset;
    private boolean expanded, dragging;
    private float downY, startTranslation;
    private long downTime;

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // - view: Vista, event: Evento
    //     -->
    //         dragSheet() -->
    //     <--
    // B
    //
    // ----------------------------------------------------------------
    private boolean dragSheet(View view, android.view.MotionEvent event) {
        switch (event.getActionMasked()) {
            case android.view.MotionEvent.ACTION_DOWN:
                downY = event.getRawY();
                downTime = event.getEventTime();
                startTranslation = bottom.getTranslationY();
                dragging = false;
                bottom.animate().cancel();
                hideSuggestions();
                return true;
            case android.view.MotionEvent.ACTION_MOVE: {
                float delta = event.getRawY() - downY;
                if (!dragging && Math.abs(delta) > ui.dp(6)) dragging = true;
                if (dragging) bottom.setTranslationY(Math.max(0, Math.min(hiddenOffset, startTranslation + delta)));
                return true;
            }
            case android.view.MotionEvent.ACTION_UP:
            case android.view.MotionEvent.ACTION_CANCEL: {
                if (!dragging) { view.performClick(); return true; }
                float delta = event.getRawY() - downY;
                long time = Math.max(1, event.getEventTime() - downTime);
                float speed = delta / time; // px/ms; negativo = hacia arriba
                boolean open = speed < -0.5f || (speed <= 0.5f && bottom.getTranslationY() < hiddenOffset / 2f);
                setExpanded(open);
                return true;
            }
            default:
                return false;
        }
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // - open: B
    //     -->
    //         setExpanded() -->
    //
    // ----------------------------------------------------------------
    private void setExpanded(boolean open) {
        expanded = open;
        bottom.animate().translationY(open ? 0 : hiddenOffset).setDuration(Motion.duration(activity, 220))
            .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
    }

    // ----------------------------------------------------------------
    //
    // - width: Z, height: Z, gravity: Z, left: Z, top: Z, right: Z, bottom: Z
    //     -->
    //         frameParams() <--
    //     <--
    // LayoutParams
    //
    // ----------------------------------------------------------------
    private FrameLayout.LayoutParams frameParams(int width, int height, int gravity, int left, int top, int right, int bottom) {
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(width, height, gravity);
        params.setMargins(ui.dp(left), ui.dp(top), ui.dp(right), ui.dp(bottom));
        return params;
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // - icon: Z, description: Text
    //     -->
    //         control() -->
    //     <--
    // Vista
    //
    // ----------------------------------------------------------------
    private View control(int icon, String description, Runnable click) {
        ImageView button = ui.image(icon, 52, 52);
        button.setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(14));
        button.setColorFilter(INK);
        android.util.TypedValue ripple = new android.util.TypedValue();
        if (activity.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, ripple, true))
            button.setBackgroundResource(ripple.resourceId);
        button.setContentDescription(description);
        button.setOnClickListener(view -> click.run());
        button.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(52), ui.dp(52)));
        return button;
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // -
    //         controlDivider() -->
    //     <--
    // Vista
    //
    // ----------------------------------------------------------------
    /** Separador fino entre los botones de la tarjeta de controles. */
    private View controlDivider() {
        View line = new View(activity);
        line.setBackgroundColor(LINE);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, ui.dp(1));
        params.setMargins(ui.dp(10), 0, ui.dp(10), 0);
        line.setLayoutParams(params);
        return line;
    }

    // ----------------------------------------------------------------
    //
    // - clipped: B
    //     -->
    //         legendText() --x
    //     <--
    // Text
    //
    // ----------------------------------------------------------------
    private CharSequence legendText(boolean clipped) {
        SpannableStringBuilder text = new SpannableStringBuilder();
        if (temperature) {
            // T69: escala fija de 0 a 40 °C; es la temperatura del módulo del sensor, no la del aire.
            text.append("Temperatura del sensor:");
            text.setSpan(new StyleSpan(Typeface.BOLD), 0, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            text.append("  0 °C ");
            for (int i = 0; i < 20; i++) {
                int start = text.length();
                text.append("█");
                text.setSpan(new ForegroundColorSpan(0xff000000 | PublicReadings.temperatureColor(40.0 * (i + .5) / 20)),
                    start, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            text.append(" 40 °C\nMedida en el sensor, no la del aire.");
            boolean simulated = false;
            for (Reading r : readings) if (r.simulated) { simulated = true; break; }
            if (simulated) text.append(" Datos simulados.");
            if (clipped) text.append("\nZonas incompletas: hay demasiadas mediciones para pintarlas todas.");
            return text;
        }
        text.append("Leyenda:");
        text.setSpan(new StyleSpan(Typeface.BOLD), 0, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        // Solo se pintan las zonas con nivel; donde hay pocos datos o ninguno el mapa queda sin color
        // (lo explican la ficha de la zona y el tour).
        String[] labels = {"Bajo", "Moderado", "Alto"};
        int[] colors = {Quality.LOW, Quality.MEDIUM, Quality.HIGH};
        for (int i = 0; i < labels.length; i++) {
            text.append("  ");
            int start = text.length();
            text.append("●");
            text.setSpan(new ForegroundColorSpan(colors[i]), start, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            text.append(" ").append(labels[i].replace(' ', ' '));
        }
        // T60: debajo, la misma rampa que pinta el mapa, con los umbrales de la campaña marcados.
        Reading first = null;
        for (List<Reading> g : groups) if (!g.isEmpty()) { first = g.get(0); break; }
        if (first != null && first.high > first.medium) {
            double top = first.high * 1.5;
            text.append("\n");
            for (int i = 0; i < 24; i++) {
                int start = text.length();
                text.append("█");
                text.setSpan(new ForegroundColorSpan(0xff000000 | PublicReadings.rampColor(top * (i + .5) / 24, first.medium, first.high)),
                    start, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            String unit = first.unit == null || first.unit.isEmpty() ? "ppb" : first.unit;
            boolean mixed = false;
            for (List<Reading> g : groups) if (!g.isEmpty() && (g.get(0).medium != first.medium || g.get(0).high != first.high)) mixed = true;
            text.append("\n").append(mixed ? "Cada campaña usa sus umbrales; la escala muestra " + number(first.medium) + " y " + number(first.high) + " " + unit + "."
                : "Moderado desde " + number(first.medium) + " " + unit + " · alto desde " + number(first.high) + " " + unit + ".");
        }
        // El tope de rendimiento se avisa: una zona recortada no debe confundirse con una zona sin datos.
        if (clipped) text.append("\nZonas incompletas: hay demasiadas mediciones para pintarlas todas.");
        return text;
    }

    // ---------------------------------------------------------------- interpolación

    // ----------------------------------------------------------------
    //
    // - group: [ Reading ]
    //     -->
    //         radiusOf() <--
    //     <--
    // Z
    //
    // ----------------------------------------------------------------
    /** Umbral para la leyenda: sin decimales si es entero («60»), con uno si no («55,5»). */
    private static String number(double value) {
        return value == Math.rint(value) ? String.valueOf((long) value) : String.format(java.util.Locale.forLanguageTag("es-ES"), "%.1f", value);
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // - value: R, label: Text
    //     -->
    //         temperatureChip() -->
    //
    // T69: ficha de zona con temperatura: punto con el color de la escala en °C y sin nivel de calidad.
    //
    // ----------------------------------------------------------------
    private void temperatureChip(double value, String label) {
        zoneDot.setBackground(dot(0xff000000 | PublicReadings.temperatureColor(value)));
        zoneValue.setText(PublicReadings.celsius(value));
        zoneUnit.setText("°C");
        zoneChip.setText(label + " · temperatura del sensor");
        zoneChip.setTextColor(MUTED);
        zoneChip.setBackground(ui.shape(0xffeff3f1, 18, 0));
    }

    private int radiusOf(List<Reading> group) { return radiusOverride != 0 ? radiusOverride : group.get(0).radius; }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // -
    //         showRadius() -->
    //
    // ----------------------------------------------------------------
    private void showRadius() {
        androidx.core.view.ViewCompat.setStateDescription(radiusSeek, campaignRadius.isChecked() ? "Radio definido por cada campaña" : (PublicReadings.RADIUS_MIN + radiusSeek.getProgress() * RADIUS_STEP) + " metros. Solo cambia esta vista.");
        if (radiusOverride != 0) {
            radiusValue.setText(radiusOverride + " m");
            radiusLabel.setText("Radio de prueba: solo cambia esta vista y no se guarda.");
            return;
        }
        int min = Integer.MAX_VALUE, max = 0;
        for (List<Reading> group : groups) {
            if (group.isEmpty()) continue;
            min = Math.min(min, group.get(0).radius);
            max = Math.max(max, group.get(0).radius);
        }
        if (max == 0) min = max = PublicReadings.RADIUS_DEFAULT;
        radiusValue.setText(min == max ? min + " m" : min + "–" + max + " m");
        radiusLabel.setText("El que ha fijado cada campaña. Mueve la barra para probar otro (20–100 m).");
    }

    // ----------------------------------------------------------------
    //
    // -
    //         refreshRadius() <--
    //
    // ----------------------------------------------------------------
    private void refreshRadius() {
        showRadius();
        draw();
        if (queried != null) query(queried);
    }

    // ================================================================
    // BLOQUE · Capas y carga de datos
    // Este bloque: consulta de un punto, selector de capas y carga de las mediciones.
    // ================================================================
    /**
     * Tocar el mapa explica ese punto en la ficha inferior: valor estimado, datos insuficientes o sin datos.
     * Con varias campañas gana la que estima; a igualdad, la de medición más cercana.
     */
    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // - point: GeoPoint
    //     -->
    //         query() -->
    //
    // ----------------------------------------------------------------
    private void query(GeoPoint point) {
        Estimate best = null;
        List<Reading> bestGroup = null;
        int bestRank = -1;
        for (List<Reading> group : groups) {
            if (group.isEmpty()) continue;
            Estimate estimate = PublicReadings.estimate(point.getLatitude(), point.getLongitude(), group, radiusOf(group));
            int rank = estimate.value != null ? 2 : estimate.reason == Reason.INSUFFICIENT ? 1 : 0;
            if (rank > bestRank || (rank == bestRank && estimate.nearest < best.nearest)) {
                best = estimate;
                bestGroup = group;
                bestRank = rank;
            }
        }
        int radius = bestGroup == null ? PublicReadings.RADIUS_DEFAULT : radiusOf(bestGroup);
        if (best == null) {
            best = PublicReadings.estimate(point.getLatitude(), point.getLongitude(), Collections.<Reading>emptyList(), radius);
        }
        Reading sample = bestGroup == null ? null : bestGroup.get(0);
        String[] text = temperature ? PublicReadings.describeTemperature(best, radius, sample != null && sample.simulated)
            : PublicReadings.describe(best, radius, sample == null ? "" : sample.unit,
            sample == null ? 0 : sample.medium, sample == null ? 0 : sample.high, sample != null && sample.simulated);
        queried = point;
        placeRequest++;
        warningLevel = 0;
        zoneTitle.setText(text[0]);
        zoneSubtitle.setText(text[1]);
        zoneUpdated.setText("");
        warning.setVisibility(View.GONE);
        if (best.value != null && sample != null && sample.temperature()) {
            temperatureChip(best.value, "Estimación");
        } else if (best.value != null && sample != null) {
            int level = Quality.level(best.value, sample.medium, sample.high);
            zoneDot.setBackground(dot(Quality.color(level)));
            zoneValue.setText(Quality.number(best.value));
            zoneUnit.setText(sample.unit);
            zoneChip.setText("Estimación: " + Quality.label(level));
            zoneChip.setTextColor(Quality.text(level));
            zoneChip.setBackground(ui.shape(Quality.soft(level), 18, 0));
        } else {
            zoneDot.setBackground(dot(Quality.NONE));
            zoneValue.setText("—");
            zoneUnit.setText("");
            zoneChip.setText("Calidad: —");
            zoneChip.setTextColor(MUTED);
            zoneChip.setBackground(ui.shape(0xffeff3f1, 18, 0));
        }
        setExpanded(true);
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // -
    //         showLayers() -->
    //
    // ----------------------------------------------------------------
    private void showLayers() {
        AppSheet sheet = new AppSheet(activity, ui, "Capas del mapa", "Qué mediciones ver y cómo pintarlas");
        // T69: el mismo mapa con la temperatura del sensor; el de ozono no cambia.
        sheet.section("Mapa de");
        ui.segments(sheet.content, new String[]{"Ozono", "Temperatura"}, temperature ? 1 : 0, index -> {
            if (temperature != (index == 1)) { temperature = index == 1; load(); saveState(); }
        });
        sheet.section("Periodo");
        int[] periodHours = {24, 168, 0};
        int selected = 0;
        for (int i = 0; i < periodHours.length; i++) if (periodHours[i] == hours) selected = i;
        ui.segments(sheet.content, new String[]{"Últimas 24 h", "7 días", "Todo"}, selected, index -> {
            if (hours != periodHours[index]) { hours = periodHours[index]; load(); }
        });
        sheet.section("Mostrar en el mapa");
        LinearLayout show = sheet.group();
        sheet.toggle(show, "Zonas con mediciones", "Marca los lugares con datos del periodo. Toca uno para ir", coverage);
        sheet.toggle(show, "Zonas estimadas", "Color en degradado según el valor estimado (interpolación)", zones);
        sheet.toggle(show, "Puntos de medición", "Cada lectura publicada", markers);
        sheet.toggle(show, "Estaciones oficiales", "Redes oficiales a menos de 25 km, con su último dato. Fuente: Red Valenciana de Vigilancia (GVA). No se mezclan con AERIQ", stationsToggle);
        sheet.toggle(show, "Mapa oscuro", null, dark);
        sheet.section("Radio de interpolación");
        LinearLayout radius = sheet.group();
        LinearLayout head = ui.row();
        head.setPadding(0, ui.dp(12), 0, 0);
        head.addView(ui.text("Radio", 15, true, INK), new LinearLayout.LayoutParams(0, -2, 1));
        detach(radiusValue);
        head.addView(radiusValue);
        radius.addView(head, new LinearLayout.LayoutParams(-1, -2));
        detach(radiusSeek);
        radius.addView(radiusSeek, new LinearLayout.LayoutParams(-1, -2));
        detach(radiusLabel);
        radiusLabel.setPadding(0, 0, 0, ui.dp(12));
        radius.addView(radiusLabel);
        sheet.toggle(radius, "Usar el radio de cada campaña", null, campaignRadius);
        sheet.secondary("Restablecer capas y radio", () -> {
            zones.setChecked(true); markers.setChecked(false); coverage.setChecked(false); dark.setChecked(false);
            campaignRadius.setChecked(true); radiusSeek.setProgress((PublicReadings.RADIUS_DEFAULT - PublicReadings.RADIUS_MIN) / RADIUS_STEP);
            hours = 24; temperature = false; load(); saveState();
        });
        sheet.primary("Listo", null);
        sheet.show();
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // - view: Vista
    //     -->
    //         detach() --x
    //
    // ----------------------------------------------------------------
    private static void detach(View view) {
        if (view.getParent() != null) ((android.view.ViewGroup) view.getParent()).removeView(view);
    }

    // ---------------------------------------------------------------- datos

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz, usa otros hilos o temporizadores
    // -
    //         load() -->
    //
    // Carga los datos requeridos por el componente.
    //
    // ----------------------------------------------------------------
    private void load() {
        dataStatus.setText("Actualizando…");
        int generation = ++request;
        worker.execute(() -> {
            try {
                PublicReadings.Result result = PublicReadings.fetchCached(activity.getApplicationContext(), false, hours, temperature);
                activity.runOnUiThread(() -> {
                    if (closed || generation != request) return;
                    readings = result.rows;
                    dataResult = result;
                    dataStatus.setText((result.fromCache ? "Sin conexión · copia de " : "Actualizado ") + Quality.when(result.fetchedAt)
                        + (result.truncated ? " · muestra parcial" : "") + " · Tocar para actualizar");
                    loaded = true;
                    GeoPoint pending = queried;
                    Map<String, List<Reading>> byKey = new LinkedHashMap<>();
                    for (Reading reading : readings) {
                        byKey.computeIfAbsent(PublicReadings.groupKey(reading), key -> new ArrayList<>()).add(reading);
                    }
                    List<List<Reading>> support = new ArrayList<>();
                    for (List<Reading> group : byKey.values()) support.add(PublicReadings.support(group));
                    groups = support;
                    showRadius();

                    // ================================================================
                    // BLOQUE · Dibujo del mapa
                    // Este bloque: marcadores, lugares, cobertura y estilo claro u oscuro del mapa base.
                    // ================================================================
                    draw();
                    if (here != null) showZone(nearestZone(here), null, here);
                    else if (!readings.isEmpty()) {
                        Reading latest = readings.get(0);
                        for (Reading reading : readings) if (reading.date.compareTo(latest.date) > 0) latest = reading;
                        if (locationMarker == null && !restoredViewport) map.getController().setCenter(latest.position());
                        showZone(latest.zone, null, latest.position());
                    } else showZone(null, null, null);
                    // La consulta de un punto se mantiene tras recargar los datos.
                    if (pending != null) query(pending);
                });
            } catch (Exception error) {
                activity.runOnUiThread(() -> {
                    if (closed || generation != request) return;
                    dataStatus.setText("No se pudo actualizar · " + (dataResult == null ? "Sin copia local" : "Datos anteriores")
                        + " · Tocar para reintentar");
                    zoneTitle.setText("Sin conexión");
                    zoneSubtitle.setText("No se pudieron cargar las mediciones: " + error.getMessage());
                });
            }
        });
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // -
    //         draw() -->
    //
    // ----------------------------------------------------------------
    private void draw() {
        updateHistoryAction();
        map.getOverlays().clear();
        // Debajo de todo: recoge los toques que no caen en un marcador y consulta ese punto.
        map.getOverlays().add(new MapEventsOverlay(new MapEventsReceiver() {
            // ----------------------------------------------------------------
            //
            // + point: GeoPoint
            //     -->
            //         singleTapConfirmedHelper() <--
            //     <--
            // B
            //
            // ----------------------------------------------------------------
            @Override public boolean singleTapConfirmedHelper(GeoPoint point) {
                query(point);
                return true;
            }
            // ----------------------------------------------------------------
            //
            // + point: GeoPoint
            //     -->
            //         longPressHelper() --x
            //     <--
            // B
            //
            // ----------------------------------------------------------------
            @Override public boolean longPressHelper(GeoPoint point) { return false; }
        }));
        if (zones.isChecked()) map.getOverlays().add(zoneOverlay);

        // ================================================================
        // BLOQUE · Zonas interpoladas
        // Este bloque: calcula y suaviza las celdas de ozono estimado (el cálculo está en PublicReadings).
        // ================================================================
        refreshZones();
        // Las muestras cercanas se agrupan para que una chincheta no tape las demás.
        if (markers.isChecked()) drawSampleMarkers();
        if (coverage.isChecked()) for (PublicReadings.Place place : PublicReadings.coverage(readings, PLACE_JOIN_METERS)) {
            Marker marker = new Marker(map);
            marker.setPosition(new GeoPoint(place.latitude, place.longitude));
            marker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER);
            marker.setIcon(new android.graphics.drawable.BitmapDrawable(activity.getResources(), placeBadge(place.count)));
            marker.setTitle(place.name + " · " + place.count + (place.count == 1 ? " medición" : " mediciones"));
            marker.setOnMarkerClickListener((selected, view) -> {
                goTo(place);
                return true;
            });
            map.getOverlays().add(marker);
        }
        if (stationsToggle.isChecked()) drawStations();
        if (locationMarker != null) map.getOverlays().add(locationMarker);
        updateCoverageHint();
        map.invalidate();
    }

    // ----------------------------------------------------------------
    //
    // # effects: accede a la red, usa otros hilos o temporizadores
    // - force: B
    //     -->
    //         loadStations() -->
    //
    // T75: pide las estaciones oficiales del centro del mapa si la capa está activa y el centro se ha movido.
    //
    // ----------------------------------------------------------------
    private void loadStations(boolean force) {
        if (closed || !stationsToggle.isChecked()) return;
        IGeoPoint center = map.getMapCenter();
        GeoPoint here = new GeoPoint(center.getLatitude(), center.getLongitude());
        if (!force && stationsCenter != null && stationsCenter.distanceToAsDouble(here) < 10_000) return;
        stationsCenter = here;
        int mine = ++stationsRequest;
        worker.execute(() -> {
            com.aeriq.app.data.OfficialStations result = null;
            try { result = com.aeriq.app.data.OfficialStations.fetch(here.getLatitude(), here.getLongitude()); } catch (Exception ignored) {}
            com.aeriq.app.data.OfficialStations found = result;
            main.post(() -> {
                if (closed || mine != stationsRequest || !stationsToggle.isChecked()) return;
                if (found == null) {
                    stationsCenter = null;
                    activity.message("No se han podido consultar las estaciones oficiales. Vuelve a intentarlo más tarde.", MainActivity.TONE_WARN);
                    return;
                }
                stations = found.stations;
                if (!found.available) activity.message("Estaciones oficiales no disponibles: " + found.reason, MainActivity.TONE_WARN);
                else if (found.stations.isEmpty()) activity.message("No hay estaciones oficiales con datos recientes a menos de 25 km (solo hay datos de la Comunitat Valenciana).", MainActivity.TONE_INFO);
                draw();
            });
        });
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    //         drawStations() -->
    //
    // Rombo oscuro, distinto de los puntos y zonas de AERIQ, con su medición principal al lado («O₃ 62»). Al tocarlo,
    // sus gases con unidades y la fuente.
    //
    // ----------------------------------------------------------------
    private void drawStations() {
        for (com.aeriq.app.data.OfficialStations.Station station : stations) {
            Marker marker = new Marker(map);
            marker.setPosition(new GeoPoint(station.latitude, station.longitude));
            Bitmap badge = stationBadge(station.mainValue);
            // El punto de la estación es el centro del rombo, a la izquierda de la etiqueta.
            marker.setAnchor(ui.dp(12) / (float) badge.getWidth(), Marker.ANCHOR_CENTER);
            marker.setIcon(new android.graphics.drawable.BitmapDrawable(activity.getResources(), badge));
            marker.setTitle("Estación oficial " + station.name + (station.mainValue.isEmpty() ? "" : " · " + station.mainValue));
            marker.setOnMarkerClickListener((selected, view) -> {
                List<String> rows = new ArrayList<>(station.readings);
                if (!station.owner.isEmpty()) rows.add("Responsable: " + station.owner);
                rows.add("Último dato: " + Quality.when(Quality.utc(station.updatedAt)) + ". Los datos recientes pueden ser provisionales.");
                rows.add("Fuente: " + station.attribution + ". No se mezcla con las mediciones de AERIQ.");
                AccessibleData.show(activity, "Estación oficial · " + station.name, rows);
                return true;
            });
            map.getOverlays().add(marker);
        }
    }

    /** Iconos ya dibujados, por texto: draw() se llama en cada desplazamiento del mapa. */
    private final java.util.Map<String, Bitmap> stationBadges = new java.util.HashMap<>();
    /** Rombo de 24 dp con borde blanco (como el icono de la web) y, a su derecha, la medición en una pastilla oscura. */
    private Bitmap stationBadge(String label) {
        Bitmap cached = stationBadges.get(label);
        if (cached != null) return cached;
        int size = ui.dp(24);
        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        text.setColor(Color.WHITE); text.setTextSize(ui.dp(12)); text.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        float textWidth = label.isEmpty() ? 0 : text.measureText(label);
        int pillLeft = size + ui.dp(2), pillWidth = label.isEmpty() ? 0 : Math.round(textWidth) + ui.dp(14);
        Bitmap bitmap = Bitmap.createBitmap(size + (pillWidth == 0 ? 0 : ui.dp(2) + pillWidth + ui.dp(2)), size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        if (pillWidth > 0) {
            android.graphics.RectF pill = new android.graphics.RectF(pillLeft, ui.dp(2), pillLeft + pillWidth, size - ui.dp(2));
            float round = pill.height() / 2f;
            paint.setColor(Color.WHITE); canvas.drawRoundRect(pill, round, round, paint);
            pill.inset(ui.dp(1.5f), ui.dp(1.5f));
            paint.setColor(0xff28343a); canvas.drawRoundRect(pill, round, round, paint);
            Paint.FontMetrics m = text.getFontMetrics();
            canvas.drawText(label, pillLeft + ui.dp(7), size / 2f - (m.ascent + m.descent) / 2f, text);
        }
        android.graphics.Path diamond = new android.graphics.Path();
        float c = size / 2f, r = size / 2f - ui.dp(1);
        diamond.moveTo(c, c - r); diamond.lineTo(c + r, c); diamond.lineTo(c, c + r); diamond.lineTo(c - r, c); diamond.close();
        paint.setColor(Color.WHITE); canvas.drawPath(diamond, paint);
        android.graphics.Path inner = new android.graphics.Path();
        float k = r - ui.dp(3);
        inner.moveTo(c, c - k); inner.lineTo(c + k, c); inner.lineTo(c, c + k); inner.lineTo(c - k, c); inner.close();
        paint.setColor(0xff28343a); canvas.drawPath(inner, paint);
        stationBadges.put(label, bitmap);
        return bitmap;
    }

    // ----------------------------------------------------------------
    //
    // - count: N
    //     -->
    //         placeBadge() -->
    //     <--
    // Imagen
    //
    // ----------------------------------------------------------------
    /** Marca de un lugar con mediciones: círculo verde de marca con el número de mediciones (1,2k a partir de mil). */
    private Bitmap placeBadge(int count) {
        String label = count > 999 ? Math.round(count / 100.0) / 10.0 + "k" : String.valueOf(count);
        label = label.replace('.', ',');
        int size = ui.dp(count > 99 ? 40 : 34), halo = ui.dp(5), full = size + 2 * halo;
        Bitmap bitmap = Bitmap.createBitmap(full, full, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(0x330e6b5e);
        canvas.drawCircle(full / 2f, full / 2f, full / 2f, paint);
        paint.setColor(GREEN);
        canvas.drawCircle(full / 2f, full / 2f, size / 2f, paint);
        paint.setColor(Color.WHITE);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(ui.font(true));
        paint.setTextSize(ui.dp(label.length() > 3 ? 11 : 13));
        canvas.drawText(label, full / 2f, full / 2f - (paint.descent() + paint.ascent()) / 2f, paint);
        return bitmap;
    }

    // ----------------------------------------------------------------
    //
    // - place: Place
    //     -->
    //         goTo() <--
    //
    // ----------------------------------------------------------------
    /** Acerca el mapa hasta las mediciones de un lugar. */
    private void goTo(PublicReadings.Place place) {
        double pad = 0.0015;
        map.zoomToBoundingBox(new BoundingBox(place.north + pad, place.east + pad, place.south - pad, place.west - pad),
            true, ui.dp(48), 17.0, 600L);
        showZone(place.name, null, new GeoPoint(place.latitude, place.longitude));
    }

    // ----------------------------------------------------------------
    //
    // -
    //         showAllPlaces() <--
    //
    // ----------------------------------------------------------------
    /** Aleja el mapa hasta ver todos los lugares con mediciones. */
    private void showAllPlaces() {
        if (readings.isEmpty()) return;
        double north = -90, south = 90, east = -180, west = 180;
        for (Reading reading : readings) {
            north = Math.max(north, reading.latitude);
            south = Math.min(south, reading.latitude);
            east = Math.max(east, reading.longitude);
            west = Math.min(west, reading.longitude);
        }
        double pad = 0.002;
        map.zoomToBoundingBox(new BoundingBox(north + pad, east + pad, south - pad, west - pad), true, ui.dp(64), 16.0, 600L);
    }

    // ----------------------------------------------------------------
    //
    // -
    //         anyInView() -->
    //     <--
    // B
    //
    // ----------------------------------------------------------------
    /** True si alguna medición cae dentro de la vista actual del mapa. */
    private boolean anyInView() {
        if (map.getWidth() == 0 || map.getHeight() == 0) return true;
        BoundingBox box = map.getBoundingBox();
        for (Reading reading : readings) if (box.contains(reading.latitude, reading.longitude)) return true;
        return false;
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // -
    //         updateCoverageHint() -->
    //
    // ----------------------------------------------------------------
    /**
     * Aviso de vista vacía (T53): sin mediciones en el periodo, ofrece ver todo el periodo; con mediciones fuera de
     * la vista, ofrece activar «Zonas con mediciones». Así nadie piensa que el mapa no funciona.
     */
    private void updateCoverageHint() {
        if (coverageHint == null) return;
        if (!loaded) { coverageHint.setVisibility(View.GONE); return; }
        if (readings.isEmpty() && hours != 0) {
            coverageHint.setText("Sin mediciones en este periodo · Ver todo");
            coverageHint.setContentDescription("No hay mediciones en este periodo. Ver todo el periodo");
            coverageHint.setOnClickListener(view -> { hours = 0; load(); });
            coverageHint.setVisibility(View.VISIBLE);
        } else if (!readings.isEmpty() && !anyInView()) {
            coverageHint.setText("Sin mediciones aquí · Ver zonas con mediciones");
            coverageHint.setContentDescription("No hay mediciones en esta vista. Ver zonas con mediciones");
            coverageHint.setOnClickListener(view -> {
                if (coverage.isChecked()) showAllPlaces();
                else coverage.setChecked(true);
            });
            coverageHint.setVisibility(View.VISIBLE);
        } else coverageHint.setVisibility(View.GONE);
    }

    // ----------------------------------------------------------------
    //
    // -
    //         drawSampleMarkers() <--
    //
    // ----------------------------------------------------------------
    /** Agrupa las muestras que se pisan en pantalla; al tocar un grupo, acerca el mapa para separarlas. */
    private void drawSampleMarkers() {
        Projection projection = map.getProjection();
        int spacing = ui.dp(22);
        HashMap<Long, ArrayList<SampleCluster>> buckets = new HashMap<>();
        ArrayList<SampleCluster> clusters = new ArrayList<>();
        Point screen = new Point();
        for (List<Reading> group : groups) for (Reading reading : group) {
            projection.toPixels(reading.position(), screen);
            int x = screen.x, y = screen.y, bx = Math.floorDiv(x, spacing), by = Math.floorDiv(y, spacing);
            SampleCluster found = null;
            for (int dx = -1; dx <= 1 && found == null; dx++) for (int dy = -1; dy <= 1 && found == null; dy++) {
                ArrayList<SampleCluster> candidates = buckets.get(clusterBucket(bx + dx, by + dy));
                if (candidates == null) continue;
                for (SampleCluster candidate : candidates) {
                    int ddx = x - candidate.anchorX, ddy = y - candidate.anchorY;
                    if (ddx * ddx + ddy * ddy < spacing * spacing) { found = candidate; break; }
                }
            }
            if (found == null) {
                found = new SampleCluster(x, y);
                clusters.add(found);
                long key = clusterBucket(bx, by);
                if (!buckets.containsKey(key)) buckets.put(key, new ArrayList<>());
                buckets.get(key).add(found);
            }
            found.add(reading, x, y);
        }
        for (SampleCluster cluster : clusters) {
            IGeoPoint projected = projection.fromPixels((int) Math.round(cluster.centerX()), (int) Math.round(cluster.centerY()));
            GeoPoint displayPoint = new GeoPoint(projected.getLatitude(), projected.getLongitude());
            Marker marker = new Marker(map);
            marker.setPosition(displayPoint);
            marker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER);
            if (cluster.readings.size() > 1) {
                marker.setIcon(new SampleCountDrawable(cluster.readings.size(), ui.dp(34), ui.font(true)));
                marker.setTitle(cluster.readings.size() + " muestras cercanas. Toca para acercar el mapa.");
                marker.setOnMarkerClickListener((selected, view) -> {
                    double zoom = map.getZoomLevelDouble();
                    if (zoom < 19.5) {
                        map.getController().animateTo(displayPoint);
                        map.getController().setZoom(Math.min(20.0, zoom + 2.0));
                    } else {
                        Reading reading = cluster.readings.get(0);
                        showZone(reading.zone, null, reading.position());
                        setExpanded(true);
                    }
                    return true;
                });
            } else {
                Reading reading = cluster.readings.get(0);
                GradientDrawable icon = new GradientDrawable();
                icon.setShape(GradientDrawable.OVAL);
                icon.setColor(reading.color(reading.value));
                icon.setStroke(ui.dp(3), Color.WHITE);
                icon.setSize(ui.dp(18), ui.dp(18));
                marker.setIcon(icon);
                marker.setOnMarkerClickListener((selected, view) -> {
                    showZone(reading.zone, null, reading.position());
                    setExpanded(true);
                    return true;
                });
            }
            map.getOverlays().add(marker);
        }
    }

    // ----------------------------------------------------------------
    //
    // - x: Z, y: Z
    //     -->
    //         clusterBucket() --x
    //     <--
    // Z
    //
    // ----------------------------------------------------------------
    private static long clusterBucket(int x, int y) { return ((long) x << 32) ^ (y & 0xffffffffL); }

    // ----------------------------------------------------------------
    //
    // -
    //         lightMapFilter() --x
    //     <--
    // ColorMatrixColorFilter
    //
    // ----------------------------------------------------------------
    /** Convierte las teselas base a grises claros sin alterar las capas de datos del mapa. */
    private static ColorMatrixColorFilter lightMapFilter() {
        return new ColorMatrixColorFilter(new float[]{
            .096f,.322f,.032f,0,125, .096f,.322f,.032f,0,125,
            .096f,.322f,.032f,0,125, 0,0,0,1,0
        });
    }

    // ----------------------------------------------------------------
    //
    // -
    //         darkMapFilter() --x
    //     <--
    // ColorMatrixColorFilter
    //
    // ----------------------------------------------------------------
    /** Aplica el tema oscuro solo a las teselas base. */
    private static ColorMatrixColorFilter darkMapFilter() {
        return new ColorMatrixColorFilter(new float[]{
            -.65f,0,0,0,175, 0,-.65f,0,0,185, 0,0,-.65f,0,183, 0,0,0,1,0
        });
    }

    private static final class SampleCluster {
        final int anchorX, anchorY;
        final ArrayList<Reading> readings = new ArrayList<>();
        double sumX, sumY;
        // ----------------------------------------------------------------
        //
        // + x: Z, y: Z
        //     -->
        //         SampleCluster() -->
        //
        // ----------------------------------------------------------------
        SampleCluster(int x, int y) { anchorX = x; anchorY = y; }
        // ----------------------------------------------------------------
        //
        // + reading: Reading, x: Z, y: Z
        //     -->
        //         add() -->
        //
        // ----------------------------------------------------------------
        void add(Reading reading, int x, int y) { readings.add(reading); sumX += x; sumY += y; }
        // ----------------------------------------------------------------
        //
        // +
        //         centerX() <--
        //     <--
        // R
        //
        // ----------------------------------------------------------------
        double centerX() { return sumX / readings.size(); }
        // ----------------------------------------------------------------
        //
        // +
        //         centerY() <--
        //     <--
        // R
        //
        // ----------------------------------------------------------------
        double centerY() { return sumY / readings.size(); }
    }

    private static final class SampleCountDrawable extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int size;
        private final String count;
        // ----------------------------------------------------------------
        //
        // + count: N, size: N, font: Typeface
        //     -->
        //         SampleCountDrawable() -->
        //
        // ----------------------------------------------------------------
        SampleCountDrawable(int count, int size, Typeface font) { paint.setTypeface(font); this.count = count > 99 ? "99+" : String.valueOf(count); this.size = size; }
        // ----------------------------------------------------------------
        //
        // + canvas: Lienzo
        //     -->
        //         draw() -->
        //
        // ----------------------------------------------------------------
        @Override public void draw(Canvas canvas) {
            Rect bounds = getBounds();
            float cx = bounds.exactCenterX(), cy = bounds.exactCenterY(), radius = Math.min(bounds.width(), bounds.height()) * .48f;
            paint.setColor(0xff208e69); paint.setStyle(Paint.Style.FILL); canvas.drawCircle(cx, cy, radius, paint);
            paint.setColor(Color.WHITE); paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(Math.max(2, size * .09f)); canvas.drawCircle(cx, cy, radius, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setTextAlign(Paint.Align.CENTER); paint.setTextSize(size * (count.length() > 2 ? .31f : .38f));
            canvas.drawText(count, cx, cy - (paint.ascent() + paint.descent()) / 2, paint);
        }
        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(android.graphics.ColorFilter filter) { paint.setColorFilter(filter); }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        @Override public int getIntrinsicWidth() { return size; }
        @Override public int getIntrinsicHeight() { return size; }
    }

    /**
     * Pinta las celdas alrededor de las mediciones. Color: tres o más posiciones dentro del radio.
     * Gris discontinuo: hay mediciones cerca pero no bastan. Sin pintar: sin datos.
     * Devuelve true si el tope de rendimiento dejó celdas sin pintar.
     */
    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // -
    //         refreshZones() -->
    //
    // ----------------------------------------------------------------
    private void refreshZones() {
        // Los avisos del mapa llegan después del constructor; la comprobación cubre un aviso temprano.
        if (closed || zones == null || legend == null) return;
        boolean clipped = false;
        zoneOverlay.clear();
        int width = map.getWidth(), height = map.getHeight();
        if (zones.isChecked() && !groups.isEmpty() && width > 0 && height > 0) {
            // Rejilla de pantalla: un punto cada ZONE_STEP_DP. En Web Mercator la latitud solo depende de la
            // fila y la longitud de la columna, así que basta con convertir una fila y una columna.
            Projection projection = map.getProjection();
            // La rejilla cubre la vista y ZONE_MARGIN celdas más por cada lado.
            int step = Math.max(2, ui.dp(ZONE_STEP_DP)), margin = ZONE_MARGIN * step;
            int columns = (width + 2 * margin + step - 1) / step, rows = (height + 2 * margin + step - 1) / step;
            double[] lats = new double[rows], lons = new double[columns];
            for (int i = 0; i < rows; i++) lats[i] = projection.fromPixels(0, i * step + step / 2 - margin).getLatitude();
            for (int j = 0; j < columns; j++) lons[j] = projection.fromPixels(j * step + step / 2 - margin, 0).getLongitude();
            int[] radii = new int[groups.size()];
            for (int g = 0; g < radii.length; g++) radii[g] = groups.get(g).isEmpty() ? 0 : radiusOf(groups.get(g));
            PublicReadings.Raster grid = PublicReadings.raster(groups, radii, lats, lons, PublicReadings.MAX_EVALUATIONS);
            clipped = grid.clipped;
            if (grid.evaluated > 0) {
                int[] pixels = new int[grid.states.length];
                // Degradado continuo, igual que la web: el campo de valores se suaviza (σ ≈ un tercio del radio menor)
                // y cada punto toma el color de su valor sobre la rampa de su campaña.
                int minRadius = Integer.MAX_VALUE;
                for (int radius : radii) if (radius > 0) minRadius = Math.min(minRadius, radius);
                IGeoPoint top = projection.fromPixels(0, 0), below = projection.fromPixels(0, 100);
                double metersPerCell = PublicReadings.distance(top.getLatitude(), top.getLongitude(), below.getLatitude(), below.getLongitude()) / 100 * step;
                double sigma = Math.min(12, Math.max(.8, (minRadius == Integer.MAX_VALUE ? PublicReadings.RADIUS_DEFAULT : minRadius) / 3.0 / metersPerCell));
                float[] smooth = PublicReadings.smoothField(grid.values, columns, rows, sigma);
                // Sin el gris de «datos insuficientes» y con el borde desvanecido hasta transparente, igual que la web:
                // el alfa sale de la máscara de color suavizada y el color del borde, del valor de dentro extendido.
                double edge = Math.min(6, Math.max(1.5, (minRadius == Integer.MAX_VALUE ? PublicReadings.RADIUS_DEFAULT : minRadius) / 4.0 / metersPerCell));
                float[] inside = new float[pixels.length];
                int[] owned = new int[groups.size()];
                for (int k = 0; k < pixels.length; k++) if (grid.owners[k] >= 0) { inside[k] = 1; owned[grid.owners[k]]++; }
                int main = 0;
                for (int g = 1; g < owned.length; g++) if (owned[g] > owned[main]) main = g;
                float[] fade = PublicReadings.smoothField(inside, columns, rows, edge), reach = PublicReadings.smoothField(smooth, columns, rows, edge, true);
                int alpha = ZONE_ALPHA >>> 24;
                for (int k = 0; k < pixels.length; k++) {
                    double t = Math.min(1, Math.max(0, fade[k]));
                    int a = (int) Math.round(alpha * t * t * (3 - 2 * t)), owner = grid.owners[k];
                    float value = owner >= 0 ? (Float.isNaN(smooth[k]) ? grid.values[k] : smooth[k]) : reach[k];
                    if (a == 0 || Float.isNaN(value)) { pixels[k] = 0; continue; }
                    Reading thresholds = groups.get(owner >= 0 ? owner : main).get(0);
                    pixels[k] = (a << 24) | (thresholds.temperature() ? PublicReadings.temperatureColor(value)
                        : PublicReadings.rampColor(value, thresholds.medium, thresholds.high));
                }
                IGeoPoint northWest = projection.fromPixels(-margin, -margin),
                    southEast = projection.fromPixels(columns * step - margin, rows * step - margin);
                zoneOverlay.set(Bitmap.createBitmap(pixels, columns, rows, Bitmap.Config.ARGB_8888),
                    new BoundingBox(northWest.getLatitude(), southEast.getLongitude(), southEast.getLatitude(), northWest.getLongitude()));
            }
        }
        legend.setText(legendText(clipped));
        updateCoverageHint();
        map.invalidate();
    }

    /**
     * Zonas estimadas como imagen: la rejilla de pantalla se amplía con filtrado, así el borde sigue el radio
     * de cada medición (redondo) en vez de formar cuadrados. Mientras se arrastra o se hace zoom, la imagen se
     * mueve con el mapa; al parar se vuelve a calcular. No consume toques: llegan a la consulta de punto.
     */
    private static final class ZoneOverlay extends Overlay {
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        private final Rect target = new Rect();
        private final Point corner = new Point(), opposite = new Point();
        private Bitmap bitmap;
        private BoundingBox box;

        // ----------------------------------------------------------------
        //
        // + image: Imagen, bounds: BoundingBox
        //     -->
        //         set() -->
        //
        // ----------------------------------------------------------------
        void set(Bitmap image, BoundingBox bounds) {
            clear();
            bitmap = image;
            box = bounds;
        }

        // ----------------------------------------------------------------
        //
        // +
        //         clear() -->
        //
        // ----------------------------------------------------------------
        void clear() {
            if (bitmap != null) bitmap.recycle();
            bitmap = null;
            box = null;
        }

        // ----------------------------------------------------------------
        //
        // + canvas: Lienzo, projection: Projection
        //     -->
        //         draw() -->
        //
        // ----------------------------------------------------------------
        @Override public void draw(Canvas canvas, Projection projection) {
            if (bitmap == null || box == null) return;
            projection.toPixels(new GeoPoint(box.getLatNorth(), box.getLonWest()), corner);
            projection.toPixels(new GeoPoint(box.getLatSouth(), box.getLonEast()), opposite);
            target.set(corner.x, corner.y, opposite.x, opposite.y);
            canvas.drawBitmap(bitmap, null, target, paint);
        }
    }

    /**
     * Rellena la ficha inferior. El título es el lugar (la ciudad de where, o el que se ha buscado), no el nombre
     * interno de la zona de la campaña. Con zona: media de las lecturas de la última hora medida en esa zona.
     * Sin zona: indica que allí aún no hay mediciones publicadas.
     */
    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // - zone: Text, place_name: Text, where: GeoPoint
    //     -->
    //         showZone() -->
    //
    // ----------------------------------------------------------------
    private void showZone(String zone, String placeName, GeoPoint where) {
        queried = null;
        List<Reading> rows = new ArrayList<>();
        if (zone != null) for (Reading reading : readings) if (reading.zone.equals(zone)) rows.add(reading);
        if (rows.isEmpty()) {
            warningLevel = 0;
            boolean somewhere = placeName != null || where != null;

            // ================================================================
            // BLOQUE · Lugares y búsqueda
            // Este bloque: lugar elegido, sugerencias del buscador y zona más cercana.
            // ================================================================
            setPlace(placeName, where, readings.isEmpty() ? "Sin mediciones publicadas" : "Elige una zona");
            zoneDot.setBackground(dot(Quality.NONE));
            zoneSubtitle.setText(somewhere ? "Aún no hay mediciones publicadas cerca" : "Mediciones publicadas por cada campaña");
            zoneValue.setText("—");
            zoneUnit.setText("");
            zoneChip.setText("Calidad: —");
            zoneChip.setTextColor(MUTED);
            zoneChip.setBackground(ui.shape(0xffeff3f1, 18, 0));
            zoneUpdated.setText("");
            return;
        }
        long latest = 0;
        Reading newest = rows.get(0);
        for (Reading reading : rows) {
            long time = Quality.utc(reading.date);
            if (time > latest) { latest = time; newest = reading; }
        }
        double sum = 0;
        int count = 0;
        Set<String> points = new HashSet<>();
        for (Reading reading : rows) {
            if (latest - Quality.utc(reading.date) > 3600_000L) continue;
            sum += reading.value;
            count++;
            points.add(reading.latitude + "/" + reading.longitude);
        }
        Reading sample = rows.get(0);
        double value = count == 0 ? sample.value : sum / count;
        if (sample.temperature()) {
            // T69: la temperatura no da avisos de calidad del aire.
            warningLevel = 0;
            setPlace(placeName, where != null ? where : newest.position(), zone);
            zoneSubtitle.setText(count + (count == 1 ? " medición" : " mediciones") + (points.size() > 1 ? " en " + points.size() + " puntos" : ""));
            temperatureChip(value, "Media de la última hora");
            zoneUpdated.setText("Actualizado " + Quality.when(latest));
            return;
        }
        int level = Quality.level(value, sample.medium, sample.high);
        warningLevel = level;
        // Si no se sabe la ciudad, se usa el nombre de la zona como último recurso.
        setPlace(placeName, where != null ? where : newest.position(), zone);
        zoneDot.setBackground(dot(Quality.color(level)));
        zoneSubtitle.setText(count + (count == 1 ? " medición" : " mediciones")
            + (points.size() > 1 ? " en " + points.size() + " puntos" : ""));
        zoneValue.setText(Quality.number(value));
        zoneUnit.setText(sample.unit);
        zoneChip.setText("Calidad: " + Quality.label(level));
        zoneChip.setTextColor(Quality.text(level));
        zoneChip.setBackground(ui.shape(Quality.soft(level), 18, 0));
        zoneUpdated.setText("Actualizado " + Quality.when(latest));
    }

    /**
     * Pone el título de la ficha: el nombre conocido o la ciudad de where (sin calle). La ciudad se busca en
     * segundo plano; si llega tarde (ya se ha elegido otra cosa) se descarta. Si no se encuentra, fallback.
     */
    // ----------------------------------------------------------------
    //
    // # effects: usa otros hilos o temporizadores
    // - known: Text, where: GeoPoint, fallback: Text
    //     -->
    //         setPlace() <--
    //
    // ----------------------------------------------------------------
    private void setPlace(String known, GeoPoint where, String fallback) {
        int generation = ++placeRequest;
        String cached = known != null ? known : where == null ? fallback
            : PlaceSearch.cachedCity(where.getLatitude(), where.getLongitude());
        if (cached != null) { showPlace(cached); return; }
        showPlace("Buscando la ciudad…");
        worker.execute(() -> {
            String city = PlaceSearch.city(activity, where.getLatitude(), where.getLongitude());
            activity.runOnUiThread(() -> {
                if (closed || generation != placeRequest) return;
                showPlace(city != null ? city : fallback);
            });
        });
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // - name: Text
    //     -->
    //         showPlace() -->
    //
    // ----------------------------------------------------------------
    private void showPlace(String name) {
        placeLabel = name;
        zoneTitle.setText(name);
        if (warningLevel == 0 || dataResult == null || dataResult.fromCache) { warning.setVisibility(View.GONE); return; }
        SpannableStringBuilder text = new SpannableStringBuilder("Aviso: ");
        text.setSpan(new StyleSpan(Typeface.BOLD), 0, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.setSpan(new ForegroundColorSpan(Quality.MEDIUM_TEXT), 0, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.append(warningLevel == 2
            ? "ozono alto en " + placeLabel + ". Evita la actividad física al aire libre."
            : "ozono moderado en " + placeLabel + ". Evita el ejercicio intenso en horas de sol.");
        warningText.setText(text);
        warning.setVisibility(View.VISIBLE);
    }

    // ----------------------------------------------------------------
    //
    // - color: Z
    //     -->
    //         dot() --x
    //     <--
    // GradientDrawable
    //
    // ----------------------------------------------------------------
    private GradientDrawable dot(int color) {
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(color);
        return dot;
    }

    // ---------------------------------------------------------------- búsqueda

    // ----------------------------------------------------------------
    //
    // # effects: usa otros hilos o temporizadores
    // - term: Text, go_to_first: B
    //     -->
    //         suggest() <--
    //
    // ----------------------------------------------------------------
    private void suggest(String term, boolean goToFirst) {
        String clean = term.trim();
        if (clean.isEmpty()) return;
        int generation = ++searchRequest;
        worker.execute(() -> {
            List<PlaceSearch.Place> places;
            String error = null;
            try {
                places = PlaceSearch.search(activity, clean, 6);
            } catch (Exception failure) {
                places = Collections.emptyList();
                error = failure.getMessage();
            }
            List<PlaceSearch.Place> found = places;
            String problem = error;
            activity.runOnUiThread(() -> {
                if (closed || generation != searchRequest) return;
                if (goToFirst) {
                    if (found.isEmpty()) {
                        activity.message(problem != null ? "No se pudo buscar: " + problem : "No se ha encontrado \"" + clean + "\"", (problem != null ? MainActivity.TONE_ERROR : MainActivity.TONE_WARN));
                        return;
                    }
                    choose(found.get(0));
                    return;
                }
                showSuggestions(found);
            });
        });
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // - places: [ Place ]
    //     -->
    //         showSuggestions() -->
    //
    // ----------------------------------------------------------------
    private void showSuggestions(List<PlaceSearch.Place> places) {
        suggestions.removeAllViews();
        if (places.isEmpty() || !query.hasFocus()) { hideSuggestions(); return; }
        for (int i = 0; i < places.size(); i++) {
            PlaceSearch.Place place = places.get(i);
            LinearLayout item = ui.row();
            item.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
            ImageView pin = ui.image(R.drawable.aeriq_location, 20, 20);
            pin.setColorFilter(GREEN);
            item.addView(pin, new LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)));
            LinearLayout texts = ui.column();
            texts.setPadding(ui.dp(12), 0, 0, 0);
            texts.addView(ui.text(place.name, 15, true, INK));
            if (!place.detail.isEmpty()) texts.addView(ui.text(place.detail, 12, false, MUTED));
            item.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
            item.setOnClickListener(view -> choose(place));
            suggestions.addView(item, new LinearLayout.LayoutParams(-1, -2));
            if (i < places.size() - 1) {
                View divider = new View(activity);
                divider.setBackgroundColor(LINE);
                suggestions.addView(divider, new LinearLayout.LayoutParams(-1, 1));
            }
        }
        suggestions.setVisibility(View.VISIBLE);
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // -
    //         hideSuggestions() -->
    //
    // ----------------------------------------------------------------
    private void hideSuggestions() {
        suggestions.setVisibility(View.GONE);
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // - place: Place
    //     -->
    //         choose() -->
    //
    // ----------------------------------------------------------------
    private void choose(PlaceSearch.Place place) {
        hideSuggestions();
        suppressSuggestions = true;
        query.setText(place.name);
        query.setSelection(query.length());
        suppressSuggestions = false;
        query.clearFocus();
        InputMethodManager keyboard = activity.getSystemService(InputMethodManager.class);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(query.getWindowToken(), 0);
        GeoPoint target = new GeoPoint(place.latitude, place.longitude);
        if (place.box != null && Math.abs(place.box[0] - place.box[2]) > 1e-4) {
            BoundingBox box = new BoundingBox(place.box[0], place.box[1], place.box[2], place.box[3]);
            map.post(() -> map.zoomToBoundingBox(box, true, ui.dp(40)));
        } else {
            map.getController().setZoom(place.zoom());
            map.getController().animateTo(target);
        }
        showZone(nearestZone(target), place.name, target);
    }

    // ----------------------------------------------------------------
    //
    // - point: GeoPoint
    //     -->
    //         nearestZone() <--
    //     <--
    // Text
    //
    // ----------------------------------------------------------------
    private String nearestZone(GeoPoint point) {
        String best = null;
        double distance = NEAR_ZONE_METERS;
        for (Reading reading : readings) {
            double meters = point.distanceToAsDouble(reading.position());
            if (meters < distance) { distance = meters; best = reading.zone; }
        }
        return best;
    }

    // ---------------------------------------------------------------- ubicación

    // ================================================================
    // BLOQUE · Ubicación y ciclo de vida
    // Este bloque: posición del usuario, pausa, guardado del estado y cierre.
    // ================================================================
    // ----------------------------------------------------------------
    //
    // +
    //         locate() <--
    //
    // ----------------------------------------------------------------
    public void locate() { locate(false); }

    // ----------------------------------------------------------------
    //
    // # effects: usa otros hilos o temporizadores
    // - quiet: B
    //     -->
    //         locate() -->
    //
    // ----------------------------------------------------------------
    private void locate(boolean quiet) {
        if (!location.allowed()) {
            if (!quiet) activity.message("No se ha concedido permiso de ubicación.", MainActivity.TONE_WARN);
            return;
        }
        Location point = location.current();
        if (point == null) {
            if (quiet) return;
            location.start();
            activity.message("Buscando tu ubicación…", MainActivity.TONE_INFO);
            main.postDelayed(() -> { if (!closed && location.current() != null) locate(); }, 2500);
            return;
        }
        GeoPoint position = new GeoPoint(point.getLatitude(), point.getLongitude());
        locationMarker = new Marker(map);
        locationMarker.setPosition(position);
        locationMarker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER);
        GradientDrawable me = new GradientDrawable();
        me.setShape(GradientDrawable.OVAL);
        me.setColor(0xff2f80ed);
        me.setStroke(ui.dp(4), Color.WHITE);
        me.setSize(ui.dp(22), ui.dp(22));
        locationMarker.setIcon(me);
        locationMarker.setTitle("Mi ubicación");
        map.getController().setZoom(16.0);
        map.getController().animateTo(position);
        here = position;
        showZone(nearestZone(position), null, position);
        draw();
    }

    // ----------------------------------------------------------------
    //
    // +
    //         resume() <--
    //
    // ----------------------------------------------------------------
    public void resume() {
        map.onResume();
        updateHistoryAction();
        // Con el permiso ya concedido, al abrir el mapa se busca tu posición (sin volver a pedir permiso).
        if (location.allowed()) {
            location.start();
            if (!autoLocated) awaitPosition(10);
        }
    }

    // ----------------------------------------------------------------
    //
    // # effects: usa otros hilos o temporizadores
    // - tries: Z
    //     -->
    //         awaitPosition() <--
    //
    // ----------------------------------------------------------------
    private void awaitPosition(int tries) {
        if (closed || autoLocated) return;
        if (location.current() != null) { autoLocated = true; locate(true); return; }
        if (tries > 0) main.postDelayed(() -> awaitPosition(tries - 1), 1500);
    }

    // ----------------------------------------------------------------
    //
    // # effects: modifica la interfaz
    // -
    //         updateHistoryAction() -->
    //
    // ----------------------------------------------------------------
    private void updateHistoryAction() {
        if (historyAction == null) return;
        int visibility = activity.signedIn() ? View.VISIBLE : View.GONE;
        historyAction.setVisibility(visibility);
        historyGap.setVisibility(visibility);
    }
    // ----------------------------------------------------------------
    //
    // +
    //         pause() <--
    //
    // ----------------------------------------------------------------
    public void pause() { location.stop(); map.onPause(); }
    // ----------------------------------------------------------------
    //
    // +
    //         saveState() <--
    //
    // Finaliza la operación y libera los recursos asociados. (efecto: libera los recursos).
    //
    // ----------------------------------------------------------------
    public void saveState() {
        android.os.Bundle state = activity.screenState().map;
        state.putInt("hours", hours); state.putBoolean("temperature", temperature); state.putString("query", query.getText().toString());
        state.putDouble("center_lat", map.getMapCenter().getLatitude()); state.putDouble("center_lon", map.getMapCenter().getLongitude());
        state.putDouble("zoom", map.getZoomLevelDouble());
        state.putBoolean("zones", zones.isChecked()); state.putBoolean("markers", markers.isChecked());
        state.putBoolean("coverage", coverage.isChecked()); state.putBoolean("dark", dark.isChecked());
        state.putBoolean("campaignRadius", campaignRadius.isChecked()); state.putInt("radiusProgress", radiusSeek.getProgress());
        state.putBoolean("stations", stationsToggle.isChecked());

    }
    // ----------------------------------------------------------------
    //
    // +
    //         close() -->
    //
    // ----------------------------------------------------------------
    public void close() {
        saveState();
        closed = true;
        if (pendingSearch != null) main.removeCallbacks(pendingSearch);
        pause();
        map.onDetach();
        zoneOverlay.clear();
    }
}
