package com.aeriq.app.data;
/*
 * Fichero: ZoneComparison.java
 * Autor: Codigo Norte
 * Descripción: T73/H44. Zonas para «Comparar zonas»: media, mínimo, máximo y evolución calculados en el servidor.
 * Fecha: 2026-12-15
 * Copyright (c) 2026 Codigo Norte
 */
import android.content.Context;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Mismo origen y mismas reglas que la web (compare.js y server/Comparacion.php): zonas publicadas en la red
 * (public.php?action=compare) y, para el admin de campaña, las de su campaña (mobile-team.php?action=compare),
 * sin repetir su campaña. Reales y simulados vienen separados y la pantalla solo lista los de un origen.
 */
public final class ZoneComparison {
    public static final int[] PERIODS = {24, 168, 720};

    /** Una zona de una campaña con un origen (real o simulado). */
    public static final class Zone {
        public final String id, label, zone, unit;
        public final boolean own, simulated, enough;
        public final int count, points;
        public final double average, min, max;
        public final Double[] series;

        Zone(JSONObject z, boolean own) {
            this.own = own;
            zone = z.optString("zona");
            unit = z.optString("unidad", "ppb");
            simulated = z.optBoolean("simulado");
            id = (own ? "campana:" : "publico:") + z.optString("key");
            label = own ? "Tu campaña · " + z.optString("campana") + " (" + zone + ")"
                : "Red pública · " + zone + " · campaña " + z.optString("campaignId");
            count = z.optInt("mediciones"); points = z.optInt("puntos"); enough = z.optBoolean("suficiente");
            average = z.optDouble("media"); min = z.optDouble("minimo"); max = z.optDouble("maximo");
            JSONArray raw = z.optJSONArray("serie");
            series = new Double[raw == null ? 0 : raw.length()];
            for (int i = 0; i < series.length; i++) series[i] = raw.isNull(i) ? null : raw.optDouble(i);
        }

        /** Nombre corto para frases: «tu campaña (Gandia)» o «Valencia». */
        public String shortName() { return own ? "tu campaña (" + zone + ")" : zone; }
    }

    public final List<Zone> zones = new ArrayList<>();
    public int buckets, minimum = 3;
    public long start, bucketMillis, fetchedAt;
    public boolean fromCache, publicFailed, ownFailed;

    // ----------------------------------------------------------------
    //
    // # effects: accede a la red, escribe archivos
    // + context: Context, hours: Z, own: None | Datos, ownFailed: B
    //     -->
    //         fetch() --x
    //     <--
    // ZoneComparison | Exception
    //
    // own: respuesta de mobile-team.php?action=compare (null si la cuenta no la tiene o ha fallado).
    // Sin red, usa la última copia guardada de la parte pública.
    //
    // ----------------------------------------------------------------
    public static ZoneComparison fetch(Context context, int hours, JSONObject own, boolean ownFailed) throws Exception {
        String key = "compare-public-" + hours;
        JSONObject open = null; boolean cached = false; long at = System.currentTimeMillis();
        try {
            JsonHttp.Response response = JsonHttp.request(ApiRoutes.PUBLIC_MAP + "?action=compare&period=" + hours, null, null);
            if (!response.ok()) throw new IllegalStateException(response.message());
            open = response.json;
            LocalJsonCache.write(context, key, JsonHttp.object("data", open, "at", at));
        } catch (Exception error) {
            JSONObject cache = LocalJsonCache.read(context, key);
            if (cache != null) { open = cache.getJSONObject("data"); at = cache.getLong("at"); cached = true; }
            else if (own == null) throw error;
        }
        ZoneComparison result = new ZoneComparison();
        result.fetchedAt = at; result.fromCache = cached; result.publicFailed = open == null; result.ownFailed = ownFailed;
        JSONObject ref = own != null ? own : open;
        result.buckets = ref.optInt("buckets", 7);
        result.bucketMillis = ref.optLong("bucketSeconds", 86400) * 1000;
        result.minimum = ref.optInt("minimum", 3);
        result.start = utc(ref.optString("start"));
        Set<String> ownCampaigns = new HashSet<>();
        if (own != null) {
            JSONArray rows = own.optJSONArray("zones");
            for (int i = 0; rows != null && i < rows.length(); i++) {
                result.zones.add(new Zone(rows.getJSONObject(i), true));
                ownCampaigns.add(rows.getJSONObject(i).optString("campaignId"));
            }
        }
        if (open != null) {
            JSONArray rows = open.optJSONArray("zones");
            for (int i = 0; rows != null && i < rows.length(); i++)
                if (!ownCampaigns.contains(rows.getJSONObject(i).optString("campaignId"))) result.zones.add(new Zone(rows.getJSONObject(i), false));
        }
        return result;
    }

    /** Zonas de un origen: nunca se mezclan reales y simulados. */
    public List<Zone> of(boolean simulated) {
        List<Zone> out = new ArrayList<>();
        for (Zone zone : zones) if (zone.simulated == simulated) out.add(zone);
        return out;
    }

    /** Diferencia de medias en una frase neutra, o null si alguna zona no tiene datos suficientes. */
    public static String difference(Zone a, Zone b) {
        if (!a.enough || !b.enough) return null;
        double diff = a.average - b.average;
        if (Math.abs(diff) < 0.05) return "Las dos zonas tienen la misma media en este periodo.";
        Zone high = diff > 0 ? a : b, low = diff > 0 ? b : a;
        return "La media de " + high.shortName() + " es " + format(Math.abs(diff)) + " " + a.unit + " más alta que la de " + low.shortName() + ".";
    }

    /** 61,3 · 38 · 104: una cifra decimal como mucho, con coma. */
    public static String format(double value) {
        String text = String.format(Locale.ROOT, "%.1f", Math.round(value * 10) / 10.0).replace('.', ',');
        return text.endsWith(",0") ? text.substring(0, text.length() - 2) : text;
    }

    private static long utc(String date) {
        try {
            SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT);
            format.setTimeZone(TimeZone.getTimeZone("UTC"));
            return format.parse(date).getTime();
        } catch (Exception invalid) { return System.currentTimeMillis(); }
    }
}
