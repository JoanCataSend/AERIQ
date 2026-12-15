package com.aeriq.app.data;
/*
 * Fichero: OfficialStations.java
 * Autor: Codigo Norte
 * Descripción: T75/HU45. Estaciones oficiales cercanas al mapa (OpenAQ, por medio de public.php?action=stations).
 * Fecha: 2026-12-15
 * Copyright (c) 2026 Codigo Norte
 */
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Capa aparte de las lecturas de AERIQ: no se interpola, no entra en la lista ni en la comparación. Las unidades
 * vienen tal cual de la estación (el ozono oficial suele estar en µg/m³, no en ppb). La clave de OpenAQ está en el
 * servidor; la app nunca la ve.
 */
public final class OfficialStations {
    public static final int RADIUS_METERS = 25_000;

    /** Una estación con sus últimas lecturas. */
    public static final class Station {
        public final String name, owner, updatedAt, attribution;
        public final double latitude, longitude;
        public final List<String> readings = new ArrayList<>();

        Station(JSONObject s) {
            name = s.optString("name");
            owner = s.isNull("owner") ? "" : s.optString("owner");
            updatedAt = s.optString("updatedAt");
            latitude = s.optDouble("latitude"); longitude = s.optDouble("longitude");
            JSONArray values = s.optJSONArray("readings");
            for (int i = 0; values != null && i < values.length(); i++) {
                JSONObject r = values.optJSONObject(i);
                if (r != null) readings.add(r.optString("label") + " · " + number(r.optDouble("value")) + " " + r.optString("units"));
            }
            List<String> names = new ArrayList<>();
            JSONArray sources = s.optJSONArray("attribution");
            for (int i = 0; sources != null && i < sources.length(); i++) {
                String n = sources.optJSONObject(i) == null ? "" : sources.optJSONObject(i).optString("name");
                if (!n.isEmpty()) names.add(n);
            }
            attribution = "OpenAQ" + (names.isEmpty() ? "" : " · " + String.join(", ", names));
        }
    }

    public final boolean available;
    public final String reason;
    public final List<Station> stations = new ArrayList<>();

    private OfficialStations(boolean available, String reason) { this.available = available; this.reason = reason; }

    // ----------------------------------------------------------------
    //
    // # effects: accede a la red
    // + latitude: R, longitude: R
    //     -->
    //         fetch() --x
    //     <--
    // OfficialStations | Exception
    //
    // ----------------------------------------------------------------
    public static OfficialStations fetch(double latitude, double longitude) throws Exception {
        String url = ApiRoutes.PUBLIC_MAP + "?action=stations&lat=" + String.format(Locale.ROOT, "%.3f", latitude)
            + "&lon=" + String.format(Locale.ROOT, "%.3f", longitude);
        JsonHttp.Response response = JsonHttp.request(url, null, null);
        if (!response.ok()) throw new IllegalStateException(response.message());
        JSONObject data = response.json;
        OfficialStations result = new OfficialStations(data.optBoolean("available"), data.optString("reason", ""));
        JSONArray rows = data.optJSONArray("stations");
        for (int i = 0; rows != null && i < rows.length(); i++) {
            JSONObject s = rows.optJSONObject(i);
            if (s != null && !s.isNull("latitude") && !s.isNull("longitude")) result.stations.add(new Station(s));
        }
        return result;
    }

    /** 62,4 · 18: una cifra decimal como mucho, con coma. */
    public static String number(double value) {
        String text = String.format(Locale.ROOT, "%.1f", Math.round(value * 10) / 10.0).replace('.', ',');
        return text.endsWith(",0") ? text.substring(0, text.length() - 2) : text;
    }
}
