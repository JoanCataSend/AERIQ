/*
 * Fichero: PublicReadings.java
 * Autor: Codigo Norte
 * Descripción: Mediciones del mapa público e interpolación IDW local (mismas reglas que aeriq-domain.js).
 * Fecha: 2026-09-25
 * Copyright (c) 2026 Codigo Norte
 */
package com.aeriq.app.data;

import org.json.*;
import org.osmdroid.util.GeoPoint;
import java.util.*;

public final class PublicReadings {
    public static final class Reading {
        public final String id, campaign, zone, unit, date;
        public final double latitude, longitude, value, medium, high;
        public final boolean simulated;
        public final int radius;

        /**

         * Reading(String id, String campaign, String zone, double latitude, double longitude,
                       double value, String unit, String date, boolean simulated, int radius,
                       double medium, double high) → Implementa la operación Reading del módulo.

         */
        // ----------------------------------------------------------------
        //
        // + id: Text, campaign: Text, zone: Text, latitude: R, longitude: R, value: R, unit: Text, date: Text, simulated: B, radius: Z, medium: R, high: R
        //     -->
        //         Reading() -->
        //
        // ----------------------------------------------------------------
        public Reading(String id, String campaign, String zone, double latitude, double longitude,
                       double value, String unit, String date, boolean simulated, int radius,
                       double medium, double high) {
            this.id = id;
            this.campaign = campaign;
            this.zone = zone;
            this.latitude = latitude;
            this.longitude = longitude;
            this.value = value;
            this.unit = unit;
            this.date = date;
            this.simulated = simulated;
            this.radius = radius;
            this.medium = medium;
            this.high = high;
        }

        // ----------------------------------------------------------------
        //
        // +
        //         position() --x
        //     <--
        // GeoPoint
        //
        // ----------------------------------------------------------------
        public GeoPoint position() { return new GeoPoint(latitude, longitude); }
        // ----------------------------------------------------------------
        //
        // + level: R
        //     -->
        //         color() <--
        //     <--
        // Z
        //
        // ----------------------------------------------------------------
        public int color(double level) {
            if (temperature()) return 0xff000000 | temperatureColor(level);
            return level >= high ? 0xffe35b5d : level >= medium ? 0xffa96308 : 0xff219c72;
        }
        /** T69: lectura de temperatura del sensor (°C), sin umbrales de calidad del aire. */
        public boolean temperature() { return "°C".equals(unit); }
    }

    public static final class Result {
        public final List<Reading> rows;
        public final boolean truncated;
        public long fetchedAt = System.currentTimeMillis();
        public boolean fromCache;

        // ----------------------------------------------------------------
        //
        // + rows: [ Reading ], truncated: B
        //     -->
        //         Result() -->
        //
        // ----------------------------------------------------------------
        Result(List<Reading> rows, boolean truncated) {
            this.rows = rows;
            this.truncated = truncated;
        }
    }

    // ================================================================
    // BLOQUE · Carga de mediciones
    // Este bloque: pide el mapa público al servidor y guarda una copia para usarla sin conexión.
    // ================================================================
    // ----------------------------------------------------------------
    //
    // + simulated: B
    //     -->
    //         fetch() --x
    //     <--
    // Result | Exception
    //
    // ----------------------------------------------------------------
    public static Result fetch(boolean simulated) throws Exception { return fetch(simulated, 24, false); }

    /**
     * hours: 24 (último día), 168 (última semana) o 0 (histórico, las 10.000 más recientes). Sin este parámetro el
     * servidor devuelve solo las últimas 24 h, y una comparación de 7 o 30 días quedaba vacía.
     */
    // ----------------------------------------------------------------
    //
    // # effects: accede a la red
    // + simulated: B, hours: Z
    //     -->
    //         fetch() --x
    //     <--
    // Result | Exception | IllegalArgumentException | IllegalStateException
    //
    // ----------------------------------------------------------------
    public static Result fetch(boolean simulated, int hours) throws Exception { return fetch(simulated, hours, false); }

    /** T69: temperature = true pide la temperatura del sensor (magnitude=temperatura) en vez del ozono. */
    public static Result fetch(boolean simulated, int hours, boolean temperature) throws Exception {
        if (hours != 0 && hours != 24 && hours != 168) throw new IllegalArgumentException("Periodo no admitido: " + hours);
        JsonHttp.Response response = JsonHttp.request(ApiRoutes.PUBLIC_MAP + "?action=map&mode="
            + (simulated ? "simulated" : "real") + "&hours=" + hours + (temperature ? "&magnitude=temperatura" : ""), null, null);
        if (!response.ok()) throw new IllegalStateException(response.message());
        JSONArray array = response.json.getJSONArray("measurements");
        List<Reading> rows = new ArrayList<>();
        for (int index = 0; index < array.length(); index++) {
            JSONObject row = array.getJSONObject(index);
            rows.add(new Reading(row.getString("id"), row.getString("campaignId"), row.getString("zona"),
                row.getDouble("latitud"), row.getDouble("longitud"), row.getDouble("valor"),
                row.getString("unidad"), row.getString("capturada_en"), row.getBoolean("simulado"),
                row.getInt("radio_m"), threshold(row, "umbral_medio"), threshold(row, "umbral_alto")));
        }
        return new Result(rows, response.json.optBoolean("truncated"));
    }

    /** Umbral de una fila; la temperatura llega sin umbrales (null) y se guarda como NaN. */
    private static double threshold(JSONObject row, String key) {
        return row.isNull(key) ? Double.NaN : row.optDouble(key, Double.NaN);
    }

    // ----------------------------------------------------------------
    //
    // # effects: escribe archivos
    // + context: Contexto, simulated: B, hours: Z
    //     -->
    //         fetchCached() --x
    //     <--
    // Result | Exception
    //
    // ----------------------------------------------------------------
    public static Result fetchCached(android.content.Context context, boolean simulated, int hours) throws Exception {
        return fetchCached(context, simulated, hours, false);
    }

    public static Result fetchCached(android.content.Context context, boolean simulated, int hours, boolean temperature) throws Exception {
        String key = "public-" + simulated + "-" + hours + (temperature ? "-temperatura" : "");
        try {
            Result result = fetch(simulated, hours, temperature);
            org.json.JSONArray rows = new org.json.JSONArray();
            for (Reading r : result.rows) rows.put(JsonHttp.object("id", r.id, "campaignId", r.campaign, "zona", r.zone,
                "latitud", r.latitude, "longitud", r.longitude, "valor", r.value, "unidad", r.unit, "capturada_en", r.date,
                "simulado", r.simulated, "radio_m", r.radius,
                "umbral_medio", Double.isNaN(r.medium) ? JSONObject.NULL : r.medium, "umbral_alto", Double.isNaN(r.high) ? JSONObject.NULL : r.high));
            LocalJsonCache.write(context, key, JsonHttp.object("rows", rows, "truncated", result.truncated, "at", result.fetchedAt));
            return result;
        } catch (Exception error) {
            org.json.JSONObject cache = LocalJsonCache.read(context, key);
            if (cache == null) throw error;
            java.util.List<Reading> rows = new java.util.ArrayList<>();
            org.json.JSONArray values = cache.getJSONArray("rows");
            for (int i = 0; i < values.length(); i++) {
                org.json.JSONObject v = values.getJSONObject(i);
                rows.add(new Reading(v.getString("id"), v.getString("campaignId"), v.getString("zona"), v.getDouble("latitud"),
                    v.getDouble("longitud"), v.getDouble("valor"), v.getString("unidad"), v.getString("capturada_en"),
                    v.getBoolean("simulado"), v.getInt("radio_m"), threshold(v, "umbral_medio"), threshold(v, "umbral_alto")));
            }
            Result result = new Result(rows, cache.optBoolean("truncated"));
            result.fetchedAt = cache.getLong("at"); result.fromCache = true; return result;
        }
    }

    // ------------------------------------------------------------------ interpolación
    // IDW local acotada (T25/HU28). Mismos parámetros y pasos que aeriq-domain.js; ver doc/interpolacion.md.

    /** Rango admitido del radio (m); fuera de él no se estima. Cada campaña guarda el suyo en radio_m. */
    public static final int RADIUS_MIN = 20, RADIUS_MAX = 100, RADIUS_DEFAULT = 30; // T61: hasta 100 m
    /** Posiciones de soporte distintas exigidas dentro del radio. */
    public static final int MIN_POSITIONS = 3;
    /** Lecturas más juntas (m) cuentan como una sola posición: deriva del GPS. */
    public static final double MIN_SEPARATION = 5;
    /** Exponente del peso 1/d^p (3: manda la medición más cercana, T46) y suelo de distancia (m) para no dividir entre cero. */
    public static final double POWER = 3, MIN_DISTANCE = 1;
    /**
     * Zona propia (T46): alrededor de cada posición, hasta esta fracción de la distancia a su vecina más cercana y
     * como mucho OWN_MAX metros, la zona toma el valor medido en ese punto.
     */
    public static final double OWN_FRACTION = 0.5, OWN_MAX = 15;
    /** Lado (m) de la rejilla de validación de las pruebas. */
    public static final double CELL = 10;
    /** Puntos que {@link #raster} evalúa como máximo por pintado; si se alcanza, se avisa. */
    public static final int MAX_EVALUATIONS = 250_000;
    /** Estado de cada punto de {@link #raster}: sin datos, datos insuficientes y nivel bajo, moderado o alto. */
    public static final byte ZONE_NONE = 0, ZONE_INSUFFICIENT = 1, ZONE_LOW = 2, ZONE_MEDIUM = 3, ZONE_HIGH = 4;
    public static final double METERS_PER_DEGREE = 111320;

    public enum Reason {
        /** Hay valor estimado. */ NONE,
        /** Radio fuera de 20–100 m. */ RADIUS,
        /** Ninguna posición dentro del radio: sin datos. */ FAR,
        /** Menos de MIN_POSITIONS posiciones. */ INSUFFICIENT,
        /** Campañas, unidades u orígenes distintos. */ MIXED
    }

    public static final class Estimate {
        /** Valor interpolado, o null si el punto queda sin datos. */
        public final Double value;
        /** Posiciones de soporte dentro del radio. */
        public final int positions;
        /** Distancia (m) a la posición más cercana; infinito si no hay ninguna. */
        public final double nearest;
        public final Reason reason;
        /** Suma de pesos IDW de las posiciones dentro del radio (para combinar campañas que se solapan, T47). */
        public final double weight;
        /** true si el punto cae en la zona propia de la posición más cercana y el valor es el medido (T46). */
        public final boolean own;
        // ----------------------------------------------------------------
        //
        // + value: R, positions: Z, nearest: R, reason: Reason
        //     -->
        //         Estimate() -->
        //
        // ----------------------------------------------------------------
        Estimate(Double value, int positions, double nearest, Reason reason) { this(value, positions, nearest, reason, 0, false); }

        // ----------------------------------------------------------------
        //
        // + value: R, positions: Z, nearest: R, reason: Reason, weight: R, own: B
        //     -->
        //         Estimate() -->
        //
        // ----------------------------------------------------------------
        Estimate(Double value, int positions, double nearest, Reason reason, double weight, boolean own) {
            this.value = value;
            this.positions = positions;
            this.nearest = nearest;
            this.reason = reason;
            this.weight = weight;
            this.own = own;
        }
    }

    // ================================================================
    // BLOQUE · Interpolación IDW local
    // Este bloque: mismas reglas que aeriq-domain.js: soporte por campaña y unidad, radios propios y
    // estimación acotada.
    // ================================================================
    // ----------------------------------------------------------------
    //
    // + reading: Reading
    //     -->
    //         groupKey() --x
    //     <--
    // Text
    //
    // ----------------------------------------------------------------
    public static String groupKey(Reading reading) {
        return reading.campaign + "|" + reading.unit + "|" + (reading.simulated ? 1 : 0);
    }

    // ----------------------------------------------------------------
    //
    // + lat1: R, lon1: R, lat2: R, lon2: R
    //     -->
    //         distance() --x
    //     <--
    // R
    //
    // ----------------------------------------------------------------
    public static double distance(double lat1, double lon1, double lat2, double lon2) {
        double rad = Math.PI / 180, dlat = (lat1 - lat2) * rad, dlon = (lon1 - lon2) * rad;
        double h = Math.pow(Math.sin(dlat / 2), 2)
            + Math.cos(lat1 * rad) * Math.cos(lat2 * rad) * Math.pow(Math.sin(dlon / 2), 2);
        return 6371000 * 2 * Math.asin(Math.min(1, Math.sqrt(h)));
    }

    // ----------------------------------------------------------------
    //
    // + rows: [ Reading ]
    //     -->
    //         support() --x
    //     <--
    // [ Reading ]
    //
    // ----------------------------------------------------------------
    public static List<Reading> support(List<Reading> rows) { return support(rows, MIN_SEPARATION); }

    /**
     * Posiciones de soporte: una lectura (la más reciente) por cada posición separada al menos
     * {@code separation} metros de las demás de su grupo.
     */
    // ----------------------------------------------------------------
    //
    // + rows: [ Reading ], separation: R
    //     -->
    //         support() --x
    //     <--
    // [ Reading ]
    //
    // ----------------------------------------------------------------
    public static List<Reading> support(List<Reading> rows, double separation) {
        List<Reading> sorted = new ArrayList<>(), out = new ArrayList<>();
        for (Reading reading : rows) {
            if (isFinite(reading.latitude) && isFinite(reading.longitude) && isFinite(reading.value)) sorted.add(reading);
        }
        if (sorted.isEmpty()) return out;
        // Orden propio (fecha descendente y desempates fijos): el resultado no depende del orden de entrada.
        Collections.sort(sorted, (a, b) -> {
            int order = (b.date == null ? "" : b.date).compareTo(a.date == null ? "" : a.date);
            if (order == 0) order = Double.compare(a.latitude, b.latitude);
            if (order == 0) order = Double.compare(a.longitude, b.longitude);
            return order != 0 ? order : Double.compare(a.value, b.value);
        });
        // Rejilla de «separation» para comparar solo con vecinas; ±2 celdas cubre el estrechamiento en longitud.
        double latStep = separation / METERS_PER_DEGREE;
        double lonStep = latStep / Math.max(0.01, Math.cos(sorted.get(0).latitude * Math.PI / 180));
        Map<String, List<Reading>> cells = new HashMap<>();
        for (Reading reading : sorted) {
            long x = (long) Math.floor(reading.latitude / latStep), y = (long) Math.floor(reading.longitude / lonStep);
            String key = groupKey(reading);
            boolean repeated = false;
            for (int i = -2; i <= 2 && !repeated; i++) for (int j = -2; j <= 2 && !repeated; j++) {
                List<Reading> cell = cells.get(key + "|" + (x + i) + "|" + (y + j));
                if (cell == null) continue;
                for (Reading other : cell) {
                    if (distance(reading.latitude, reading.longitude, other.latitude, other.longitude) < separation) {
                        repeated = true;
                        break;
                    }
                }
            }
            if (repeated) continue;
            cells.computeIfAbsent(key + "|" + x + "|" + y, k -> new ArrayList<>()).add(reading);
            out.add(reading);
        }
        return out;
    }

    /**
     * Zona propia de cada posición de soporte (T46): la mitad de la distancia a su vecina más cercana del mismo grupo,
     * como mucho {@link #OWN_MAX} metros. Mismo cálculo que ownRadii() de aeriq-domain.js.
     */
    // ----------------------------------------------------------------
    //
    // + samples: [ Reading ]
    //     -->
    //         ownRadii() --x
    //     <--
    // Map[ Reading, R ]
    //
    // ----------------------------------------------------------------
    public static Map<Reading, Double> ownRadii(List<Reading> samples) {
        Map<Reading, Double> out = new java.util.IdentityHashMap<>();
        if (samples.isEmpty()) return out;
        double reach = OWN_MAX / OWN_FRACTION, latStep = reach / METERS_PER_DEGREE;
        double lonStep = latStep / Math.max(0.01, Math.cos(samples.get(0).latitude * Math.PI / 180));
        Map<String, List<Reading>> cells = new HashMap<>();
        for (Reading r : samples) {
            cells.computeIfAbsent((long) Math.floor(r.latitude / latStep) + ":" + (long) Math.floor(r.longitude / lonStep), k -> new ArrayList<>()).add(r);
        }
        for (Reading r : samples) {
            long x = (long) Math.floor(r.latitude / latStep), y = (long) Math.floor(r.longitude / lonStep);
            double nn = Double.POSITIVE_INFINITY;
            for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) {
                List<Reading> cell = cells.get((x + a) + ":" + (y + b));
                if (cell == null) continue;
                for (Reading other : cell) {
                    if (other == r || !groupKey(other).equals(groupKey(r))) continue;
                    nn = Math.min(nn, distance(r.latitude, r.longitude, other.latitude, other.longitude));
                }
            }
            out.put(r, Math.min(OWN_MAX, nn * OWN_FRACTION));
        }
        return out;
    }

    // ----------------------------------------------------------------
    //
    // + latitude: R, longitude: R, samples: [ Reading ], radius: Z
    //     -->
    //         estimate() --x
    //     <--
    // Estimate
    //
    // ----------------------------------------------------------------
    public static Estimate estimate(double latitude, double longitude, List<Reading> samples, int radius) {
        return estimate(latitude, longitude, samples, radius, ownRadii(samples));
    }

    // ----------------------------------------------------------------
    //
    // + latitude: R, longitude: R, samples: [ Reading ], radius: Z, own: Map[ Reading, R ]
    //     -->
    //         estimate() --x
    //     <--
    // Estimate
    //
    // ----------------------------------------------------------------
    static Estimate estimate(double latitude, double longitude, List<Reading> samples, int radius, Map<Reading, Double> own) {
        if (radius < RADIUS_MIN || radius > RADIUS_MAX) return new Estimate(null, 0, Double.POSITIVE_INFINITY, Reason.RADIUS);
        Reading first = null, closest = null;
        boolean mixed = false;
        double sum = 0, weights = 0, nearest = Double.POSITIVE_INFINITY;
        int count = 0;
        for (Reading reading : samples) {
            double distance = distance(latitude, longitude, reading.latitude, reading.longitude);
            if (distance < nearest) { nearest = distance; closest = reading; }
            if (distance > radius) continue;
            if (first == null) first = reading;
            else if (!groupKey(reading).equals(groupKey(first))) mixed = true;
            double weight = 1 / Math.pow(Math.max(MIN_DISTANCE, distance), POWER);
            sum += reading.value * weight;
            weights += weight;
            count++;
        }
        if (count == 0) return new Estimate(null, 0, nearest, Reason.FAR, 0, false);
        if (mixed) return new Estimate(null, count, nearest, Reason.MIXED, weights, false);
        if (count < MIN_POSITIONS) return new Estimate(null, count, nearest, Reason.INSUFFICIENT, weights, false);
        // Dentro de la zona propia de la posición más cercana manda su valor medido (T46).
        Double ownRadius = own.get(closest);
        if (ownRadius != null && nearest <= ownRadius) return new Estimate(closest.value, count, nearest, Reason.NONE, weights, true);
        return new Estimate(sum / weights, count, nearest, Reason.NONE, weights, false);
    }

    // ----------------------------------------------------------------
    //
    // + latitude: R, longitude: R, rows: [ Reading ], radius: Z
    //     -->
    //         interpolate() --x
    //     <--
    // R
    //
    // ----------------------------------------------------------------
    public static Double interpolate(double latitude, double longitude, List<Reading> rows, int radius) {
        return estimate(latitude, longitude, support(rows), radius).value;
    }

    /** Resultado de {@link #raster}: un estado ZONE_* por punto, fila a fila. */
    public static final class Raster {
        public final int rows, columns, evaluated;
        public final byte[] states;
        /** T60: valor estimado de cada punto (NaN sin valor) y grupo cuyos umbrales mandan (-1 sin valor). */
        public final float[] values;
        public final int[] owners;
        public final boolean clipped;
        // ----------------------------------------------------------------
        //
        // + rows: Z, columns: Z, states: [ N ], values: [ R ], owners: [ Z ], evaluated: Z, clipped: B
        //     -->
        //         Raster() -->
        //
        // ----------------------------------------------------------------
        Raster(int rows, int columns, byte[] states, float[] values, int[] owners, int evaluated, boolean clipped) {
            this.rows = rows;
            this.columns = columns;
            this.states = states;
            this.values = values;
            this.owners = owners;
            this.evaluated = evaluated;
            this.clipped = clipped;
        }
    }

    // ----------------------------------------------------------------
    //
    // + values: [ R ], min: R, max: R
    //     -->
    //         span() --x
    //     <--
    // [ Z ]
    //
    // ----------------------------------------------------------------
    static int[] span(double[] values, double min, double max) {
        int n = values.length;
        boolean ascending = n < 2 || values[0] <= values[n - 1];
        int lo = 0, hi = n;
        while (lo < hi) { int m = (lo + hi) >>> 1; if (at(values, ascending, m) < min) lo = m + 1; else hi = m; }
        int a = lo;
        hi = n;
        while (lo < hi) { int m = (lo + hi) >>> 1; if (at(values, ascending, m) <= max) lo = m + 1; else hi = m; }
        int b = lo - 1;
        return ascending ? new int[]{a, b} : new int[]{n - 1 - b, n - 1 - a};
    }

    // ----------------------------------------------------------------
    //
    // - values: [ R ], ascending: B, index: N
    //     -->
    //         at() --x
    //     <--
    // R
    //
    // ----------------------------------------------------------------
    private static double at(double[] values, boolean ascending, int index) {
        return ascending ? values[index] : values[values.length - 1 - index];
    }

    // ================================================================
    // BLOQUE · Rejilla, cobertura y suavizado
    // Este bloque: convierte las estimaciones en celdas para dibujar y suaviza sus bordes.
    // ================================================================
    /**
     * Rejilla para pintar las zonas sin celdas cuadradas: evalúa {@link #estimate} en cada punto de una rejilla
     * fina (la pantalla, cada pocos píxeles), así el borde de cada zona sigue el radio y sale redondo.
     * Mismo cálculo que raster() de aeriq-domain.js. groups: posiciones de soporte por grupo; radii: radio de
     * cada grupo; lats/lons: latitud de cada fila y longitud de cada columna (ordenadas). Solo se evalúan los
     * puntos cercanos a alguna posición. Si varios grupos alcanzan un punto, sus estimaciones se combinan (T47) y un
     * valor estimado gana a «datos insuficientes».
     */
    // ----------------------------------------------------------------
    //
    // + groups: [ [ Reading ] ], radii: [ Z ], lats: [ R ], lons: [ R ], max_evaluations: Z
    //     -->
    //         raster() --x
    //     <--
    // Raster
    //
    // ----------------------------------------------------------------
    public static Raster raster(List<List<Reading>> groups, int[] radii, double[] lats, double[] lons, int maxEvaluations) {
        int rows = lats.length, columns = lons.length, evaluated = 0, cells = rows * columns;
        byte[] states = new byte[cells];
        int[] seen = new int[cells];
        // Campañas que se solapan (T47): la zona común se interpola con todas (media de cada estimación ponderada por
        // su peso IDW) y el nivel se juzga con los umbrales de la que más pesa. En la zona propia de una posición
        // manda su valor medido, el de la más cercana si hay varias. Mismo cálculo que raster() de aeriq-domain.js.
        double[] sumV = new double[cells], sumW = new double[cells], topW = new double[cells], exactV = new double[cells], exactD = new double[cells];
        int[] owner = new int[cells], exactG = new int[cells];
        boolean[] insufficient = new boolean[cells];
        java.util.Arrays.fill(owner, -1);
        java.util.Arrays.fill(exactG, -1);
        java.util.Arrays.fill(exactD, Double.POSITIVE_INFINITY);
        boolean clipped = false;
        double bucketLat = RADIUS_MAX * 1.1 / METERS_PER_DEGREE;
        scan:
        for (int g = 0; g < groups.size(); g++) {
            List<Reading> group = groups.get(g);
            int radius = radii[g], pass = g + 1;
            if (group.isEmpty() || radius < RADIUS_MIN || radius > RADIUS_MAX) continue;
            Reading first = group.get(0);
            Map<Reading, Double> own = ownRadii(group);
            // Cubos de ~radio máximo para comparar cada punto solo con las posiciones vecinas.
            double bucketLon = bucketLat / Math.max(0.01, Math.cos(first.latitude * Math.PI / 180));
            Map<String, List<Reading>> buckets = new HashMap<>();
            for (Reading reading : group) {
                buckets.computeIfAbsent((long) Math.floor(reading.latitude / bucketLat) + ":"
                    + (long) Math.floor(reading.longitude / bucketLon), key -> new ArrayList<>()).add(reading);
            }
            double dLat = radius / METERS_PER_DEGREE;
            for (Reading sample : group) {
                double dLon = dLat / Math.max(0.01, Math.cos(sample.latitude * Math.PI / 180));
                int[] r = span(lats, sample.latitude - dLat, sample.latitude + dLat);
                int[] c = span(lons, sample.longitude - dLon, sample.longitude + dLon);
                for (int i = r[0]; i <= r[1]; i++) for (int j = c[0]; j <= c[1]; j++) {
                    int k = i * columns + j;
                    if (seen[k] == pass) continue;
                    seen[k] = pass;
                    // El tope de rendimiento se avisa: una zona recortada no debe confundirse con una zona sin datos.
                    if (evaluated >= maxEvaluations) { clipped = true; break scan; }
                    evaluated++;
                    long x = (long) Math.floor(lats[i] / bucketLat), y = (long) Math.floor(lons[j] / bucketLon);
                    List<Reading> near = new ArrayList<>();
                    for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) {
                        List<Reading> bucket = buckets.get((x + dx) + ":" + (y + dy));
                        if (bucket != null) near.addAll(bucket);
                    }
                    Estimate estimate = estimate(lats[i], lons[j], near, radius, own);
                    if (estimate.value != null) {
                        if (estimate.own) {
                            if (estimate.nearest < exactD[k]) { exactD[k] = estimate.nearest; exactV[k] = estimate.value; exactG[k] = g; }
                        } else {
                            sumV[k] += estimate.value * estimate.weight;
                            sumW[k] += estimate.weight;
                            if (estimate.weight > topW[k]) { topW[k] = estimate.weight; owner[k] = g; }
                        }
                    } else if (estimate.reason == Reason.INSUFFICIENT) insufficient[k] = true;
                }
            }
        }
        float[] values = new float[cells];
        int[] owners = new int[cells];
        java.util.Arrays.fill(values, Float.NaN);
        java.util.Arrays.fill(owners, -1);
        for (int k = 0; k < cells; k++) {
            double value;
            int g;
            if (exactG[k] >= 0) { value = exactV[k]; g = exactG[k]; }
            else if (sumW[k] > 0) { value = sumV[k] / sumW[k]; g = owner[k]; }
            else { if (insufficient[k]) states[k] = ZONE_INSUFFICIENT; continue; }
            Reading thresholds = groups.get(g).get(0);
            states[k] = value >= thresholds.high ? ZONE_HIGH : value >= thresholds.medium ? ZONE_MEDIUM : ZONE_LOW;
            values[k] = (float) value;
            owners[k] = g;
        }
        return new Raster(rows, columns, states, values, owners, evaluated, clipped);
    }

    /**
     * Texto de la consulta de un punto del mapa: título y detalle. Con valor indica que es interpolado;
     * sin él, por qué no se asigna nivel. El mismo criterio que public-map.js.
     */
    // ----------------------------------------------------------------
    //
    // + estimate: Estimate, radius: Z, unit: Text, medium: R, high: R, simulated: B
    //     -->
    //         describe() --x
    //     <--
    // [ Text ]
    //
    // ----------------------------------------------------------------
    public static String[] describe(Estimate estimate, int radius, String unit, double medium, double high, boolean simulated) {
        String positions = estimate.positions + (estimate.positions == 1 ? " posición" : " posiciones") + " en " + radius + " m";
        if (estimate.value != null) {
            double v = estimate.value;
            String level = v >= high ? "alto" : v >= medium ? "moderado" : "bajo";
            // Con un decimal si al redondear cruzaría un umbral: 59,6 no se enseña como «60 · bajo».
            long rounded = Math.round(v);
            String roundedLevel = rounded >= high ? "alto" : rounded >= medium ? "moderado" : "bajo";
            String shown = roundedLevel.equals(level) ? String.valueOf(rounded)
                : String.format(java.util.Locale.ROOT, "%.1f", v).replace('.', ',');
            return new String[]{"Estimación: " + shown + " " + unit + " · " + level,
                positions + " · la más cercana a " + Math.round(estimate.nearest) + " m. "
                    + (estimate.own ? "Junto a esa medición se muestra su valor medido" : "Valor interpolado, no medido")
                    + (simulated ? " · datos simulados." : ".")};
        }
        if (estimate.reason == Reason.INSUFFICIENT) {
            return new String[]{"Datos insuficientes", positions + "; hacen falta " + MIN_POSITIONS + ". No se asigna nivel de ozono."};
        }
        return new String[]{"Sin datos", (Double.isInfinite(estimate.nearest) ? "No hay mediciones publicadas."
            : "La medición más cercana está a " + Math.round(estimate.nearest) + " m (radio de " + radius + " m).")
            + " Sin datos no significa aire limpio."};
    }

    /** T53: un lugar con mediciones, para marcar dónde hay datos aunque la vista esté lejos. */
    public static final class Place {
        public final double latitude, longitude, south, north, west, east;
        public final int count;
        public final String name;

        // ----------------------------------------------------------------
        //
        // + latitude: R, longitude: R, south: R, north: R, west: R, east: R, count: N, name: Text
        //     -->
        //         Place() -->
        //
        // ----------------------------------------------------------------
        Place(double latitude, double longitude, double south, double north, double west, double east, int count, String name) {
            this.latitude = latitude;
            this.longitude = longitude;
            this.south = south;
            this.north = north;
            this.west = west;
            this.east = east;
            this.count = count;
            this.name = name;
        }
    }

    /**
     * Zonas con mediciones (T53), igual que AeriqDomain.coverage en la web: agrupa las mediciones en lugares
     * separados por más de join metros. Cada lugar lleva su centro (media de las posiciones), sus límites, el
     * número de mediciones y el nombre de zona más repetido. De más a menos mediciones.
     */
    // ----------------------------------------------------------------
    //
    // + rows: [ Reading ], join: R
    //     -->
    //         coverage() --x
    //     <--
    // [ Place ]
    //
    // Agrupa las mediciones por cercanía y devuelve un resumen de cada lugar con datos.
    //
    // ----------------------------------------------------------------
    public static List<Place> coverage(List<Reading> rows, double join) {
        final class Acc {
            double lat, lon, sumLat, sumLon, south, north, west, east;
            int count;
            final Map<String, Integer> names = new HashMap<>();
        }
        List<Acc> places = new ArrayList<>();
        for (Reading reading : rows) {
            if (!isFinite(reading.latitude) || !isFinite(reading.longitude)) continue;
            Acc place = null;
            for (Acc candidate : places) {
                if (distance(candidate.lat, candidate.lon, reading.latitude, reading.longitude) <= join) { place = candidate; break; }
            }
            if (place == null) {
                place = new Acc();
                place.south = place.north = reading.latitude;
                place.west = place.east = reading.longitude;
                places.add(place);
            }
            place.count++;
            place.sumLat += reading.latitude;
            place.sumLon += reading.longitude;
            place.lat = place.sumLat / place.count;
            place.lon = place.sumLon / place.count;
            place.south = Math.min(place.south, reading.latitude);
            place.north = Math.max(place.north, reading.latitude);
            place.west = Math.min(place.west, reading.longitude);
            place.east = Math.max(place.east, reading.longitude);
            String name = reading.zone == null ? "" : reading.zone.trim();
            if (!name.isEmpty()) place.names.merge(name, 1, Integer::sum);
        }
        List<Place> out = new ArrayList<>();
        for (Acc place : places) {
            String name = "Zona con mediciones";
            int best = 0;
            for (Map.Entry<String, Integer> entry : place.names.entrySet()) {
                if (entry.getValue() > best || (entry.getValue() == best && entry.getKey().compareTo(name) < 0)) {
                    best = entry.getValue();
                    name = entry.getKey();
                }
            }
            out.add(new Place(place.lat, place.lon, place.south, place.north, place.west, place.east, place.count, name));
        }
        out.sort((a, b) -> b.count - a.count);
        return out;
    }

    /**
     * Difumina la imagen de las zonas (T54) para que no tengan bordes duros: dos pasadas de media móvil en horizontal
     * y en vertical (casi una gaussiana) sobre los colores premultiplicados, así el borde se desvanece hacia
     * transparente sin oscurecerse. Fuera de la imagen cuenta como transparente. Devuelve una imagen nueva.
     */
    // ---------------------------------------------------------------- degradado (T60)

    /** Colores de la rampa del mapa, los mismos que COLORES de aeriq-domain.js (RGB, sin alfa). */
    public static final int RAMP_LOW = 0x219c72, RAMP_YELLOW = 0xf2c94c, RAMP_MEDIUM = 0xeea22d, RAMP_HIGH = 0xe35b5d;
    /** T69: escala fija de la temperatura del sensor (°C), la misma que RAMPA_TEMPERATURA de aeriq-domain.js. */
    public static final double[] TEMPERATURE_AT = {0, 10, 20, 30, 40};
    public static final int[] TEMPERATURE_COLORS = {0x2c5cbe, 0x3ea0c8, 0xf0c846, 0xee8c2d, 0xc8323c};

    // ----------------------------------------------------------------
    //
    // + celsius: R
    //     -->
    //         temperatureColor() --x
    //     <--
    // Z
    //
    // ----------------------------------------------------------------
    public static int temperatureColor(double celsius) { return stops(celsius, TEMPERATURE_AT, TEMPERATURE_COLORS); }

    // ----------------------------------------------------------------
    //
    // + estimate: Estimate, radius: Z, simulated: B
    //     -->
    //         describeTemperature() --x
    //     <--
    // [ Text ]
    //
    // T69: igual que describe(), pero la temperatura es la del sensor, no la del aire, y no tiene niveles.
    //
    // ----------------------------------------------------------------
    public static String[] describeTemperature(Estimate estimate, int radius, boolean simulated) {
        String positions = estimate.positions + (estimate.positions == 1 ? " posición" : " posiciones") + " en " + radius + " m";
        if (estimate.value != null) return new String[]{"Temperatura del sensor: " + celsius(estimate.value) + " °C",
            positions + " · la más cercana a " + Math.round(estimate.nearest) + " m. "
                + (estimate.own ? "Junto a esa medición se muestra su valor medido" : "Valor interpolado, no medido")
                + ". Es la temperatura del sensor, no la del aire" + (simulated ? " · datos simulados." : ".")};
        if (estimate.reason == Reason.INSUFFICIENT) return new String[]{"Datos insuficientes", positions + "; hacen falta " + MIN_POSITIONS + ". No se estima la temperatura."};
        return describe(estimate, radius, "°C", 0, 0, simulated);
    }

    /** Temperatura con un decimal y coma («21,5»). */
    public static String celsius(double value) { return String.format(java.util.Locale.ROOT, "%.1f", value).replace('.', ','); }

    // ----------------------------------------------------------------
    //
    // + value: R, medium: R, high: R
    //     -->
    //         rampColor() --x
    //     <--
    // Z
    //
    // Color RGB de un valor sobre la rampa continua de la campaña. Igual que AeriqDomain.rampa/colorRampa:
    // verde hasta el 60 % del umbral moderado, amarillo en el moderado, ámbar a medio camino del alto y rojo
    // desde el alto; entre paradas el color cambia poco a poco.
    //
    // ----------------------------------------------------------------
    public static int rampColor(double value, double medium, double high) {
        if (!isFinite(medium) || !isFinite(high) || !(high > medium)) return RAMP_LOW;
        return stops(value, new double[]{medium * .6, medium, (medium + high) / 2, high}, new int[]{RAMP_LOW, RAMP_YELLOW, RAMP_MEDIUM, RAMP_HIGH});
    }

    // ----------------------------------------------------------------
    //
    // + values: [ R ], columns: Z, rows: Z, sigma: R
    //     -->
    //         smoothField() --x
    //     <--
    // [ R ]
    //
    // Suaviza el campo de valores de la rejilla solo para pintar (igual que AeriqDomain.suavizarCampo):
    // desenfoque gaussiano que promedia solo las celdas con valor. Las celdas sin valor (NaN) siguen sin valor.
    // Quita los puntos que deja la interpolación alrededor de cada medición. No cambia la consulta de un punto.
    // Con extend, también da valor a las celdas vacías con celdas con valor cerca (para desvanecer los bordes).
    //
    // ----------------------------------------------------------------
    public static float[] smoothField(float[] values, int columns, int rows, double sigma) { return smoothField(values, columns, rows, sigma, false); }

    /** smoothField con la opción de extender el valor a las celdas vacías cercanas (como suavizarCampo de la web). */
    public static float[] smoothField(float[] values, int columns, int rows, double sigma, boolean extend) {
        int n = columns * rows;
        float[] out = new float[n];
        if (!(sigma > 0)) { System.arraycopy(values, 0, out, 0, n); return out; }
        int r = (int) Math.ceil(sigma * 3);
        double[] kernel = new double[2 * r + 1];
        for (int i = -r; i <= r; i++) kernel[i + r] = Math.exp(-(i * i) / (2 * sigma * sigma));
        double[] v = new double[n], w = new double[n];
        for (int k = 0; k < n; k++) if (!Float.isNaN(values[k])) { v[k] = values[k]; w[k] = 1; }
        double[][] h = blur(v, w, columns, rows, kernel, r, true), f = blur(h[0], h[1], columns, rows, kernel, r, false);
        for (int k = 0; k < n; k++) out[k] = (extend || w[k] > 0) && f[1][k] > 1e-6 ? (float) (f[0][k] / f[1][k]) : Float.NaN;
        return out;
    }

    /** Una pasada del desenfoque (filas o columnas) sobre valor·peso y peso. */
    private static double[][] blur(double[] v, double[] w, int columns, int rows, double[] kernel, int r, boolean horizontal) {
        double[] dv = new double[v.length], dw = new double[v.length];
        for (int y = 0; y < rows; y++) for (int x = 0; x < columns; x++) {
            double a = 0, b = 0;
            for (int i = -r; i <= r; i++) {
                int xx = horizontal ? x + i : x, yy = horizontal ? y : y + i;
                if (xx < 0 || yy < 0 || xx >= columns || yy >= rows) continue;
                int k = yy * columns + xx;
                if (w[k] == 0) continue;
                a += v[k] * kernel[i + r];
                b += w[k] * kernel[i + r];
            }
            dv[y * columns + x] = a;
            dw[y * columns + x] = b;
        }
        return new double[][]{dv, dw};
    }

    /** Interpolación lineal de color entre las dos paradas que rodean value (como colorRampa de la web). */
    private static int stops(double value, double[] at, int[] colors) {
        if (!(value > at[0])) return colors[0];
        for (int i = 1; i < at.length; i++) {
            if (value > at[i]) continue;
            double t = at[i] > at[i - 1] ? (value - at[i - 1]) / (at[i] - at[i - 1]) : 1;
            int a = colors[i - 1], b = colors[i], out = 0;
            for (int shift = 16; shift >= 0; shift -= 8) {
                int ca = (a >> shift) & 255, cb = (b >> shift) & 255;
                out |= (int) Math.round(ca + (cb - ca) * t) << shift;
            }
            return out;
        }
        return colors[colors.length - 1];
    }

    // ----------------------------------------------------------------
    //
    // - value: R
    //     -->
    //         isFinite() --x
    //     <--
    // B
    //
    // ----------------------------------------------------------------
    private static boolean isFinite(double value) { return !Double.isNaN(value) && !Double.isInfinite(value); }
}
