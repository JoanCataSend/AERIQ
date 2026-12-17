package com.aeriq.app.data;
/*
 * Fichero: CampaignTeam.java
 * Autor: Codigo Norte
 * Descripción: Cliente de mobile-team.php: operadores y sensores de la campaña para su administrador.
 * Fecha: 2026-09-25
 * Copyright (c) 2026 Codigo Norte
 */
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class CampaignTeam {
    public static final class Operator {
        public final long id;
        public final String name, sensor;
        public final boolean active, pending;
        // ----------------------------------------------------------------
        //
        // + data: Datos
        //     -->
        //         Operator() -->
        //     <--
        // 0 | JSONException
        //
        // ----------------------------------------------------------------
        Operator(JSONObject data) throws JSONException {
            id = data.getLong("id");
            name = data.optString("nombre");
            sensor = data.isNull("sensor") ? "" : data.optString("sensor");
            active = data.optBoolean("activo");
            pending = data.optBoolean("pendiente");
        }
    }

    public static final class Device {
        public final long id;
        public final Long workerId;
        public final String name, address, worker, lastReading;
        public final boolean active, simulated;

        // ----------------------------------------------------------------
        //
        // + data: Datos
        //     -->
        //         Device() -->
        //     <--
        // 0 | JSONException
        //
        // ----------------------------------------------------------------
        Device(JSONObject data) throws JSONException {
            id = data.getLong("id");
            name = data.optString("nombre");
            address = data.isNull("direccion_ble") ? "" : data.optString("direccion_ble");
            workerId = data.isNull("trabajador_id") ? null : data.getLong("trabajador_id");
            worker = data.isNull("trabajador") ? "" : data.optString("trabajador");
            active = data.optBoolean("activo");
            simulated = data.optBoolean("simulado");
            lastReading = data.isNull("ultima_medicion") ? "" : data.optString("ultima_medicion");
        }
    }

    public final String campaign;
    public final List<Operator> operators;
    public final List<Device> devices;

    // ----------------------------------------------------------------
    //
    // + data: Datos
    //     -->
    //         CampaignTeam() -->
    //     <--
    // 0 | JSONException
    //
    // ----------------------------------------------------------------
    CampaignTeam(JSONObject data) throws JSONException {
        JSONObject c = data.optJSONObject("campaign");
        campaign = c == null ? "" : c.optString("nombre");
        List<Operator> people = new ArrayList<>();
        JSONArray list = data.getJSONArray("operators");
        for (int i = 0; i < list.length(); i++) people.add(new Operator(list.getJSONObject(i)));
        operators = Collections.unmodifiableList(people);
        List<Device> orbs = new ArrayList<>();
        list = data.getJSONArray("devices");
        for (int i = 0; i < list.length(); i++) orbs.add(new Device(list.getJSONObject(i)));
        devices = Collections.unmodifiableList(orbs);
    }

    // ----------------------------------------------------------------
    //
    // +
    //         empty() --x
    //     <--
    // CampaignTeam | IllegalStateException
    //
    // ----------------------------------------------------------------
    public static CampaignTeam empty() {
        try { return new CampaignTeam(new JSONObject("{\"operators\":[],\"devices\":[]}")); }
        catch (JSONException impossible) { throw new IllegalStateException(impossible); }
    }

    // ----------------------------------------------------------------
    //
    // + address: Text
    //     -->
    //         byAddress() <--
    //     <--
    // Device
    //
    // ----------------------------------------------------------------
    public Device byAddress(String address) {
        for (Device device : devices) if (device.address.equalsIgnoreCase(address)) return device;
        return null;
    }

    // ----------------------------------------------------------------
    //
    // + device: Device
    //     -->
    //         holder() <--
    //     <--
    // Operator
    //
    // ----------------------------------------------------------------
    public Operator holder(Device device) {
        if (device == null || device.workerId == null) return null;
        for (Operator operator : operators) if (operator.id == device.workerId) return operator;
        return null;
    }
}
