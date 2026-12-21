/*
 * Fichero: aeriq-client.js
 * Autor: Codigo Norte
 * Descripción: Cliente de la API para la web: operaciones de dominio (consultar_mapa, consultar_panel, enviar_solicitud).
 * Fecha: 2026-09-25
 * Copyright (c) 2026 Codigo Norte
 */

'use strict';
// ----------------------------------------------------------------
//
// # effects: accede a la red, modifica la página (DOM), navega a otra página
// (: Datos --> Aeriq() --> Text | Error{ msg: Text }
//
// ----------------------------------------------------------------
const Aeriq = (() => {
  // ----------------------------------------------------------------
  //
  // # effects: accede a la red, modifica la página (DOM), navega a otra página
  // endpoint: Datos, payload: Datos, filters: Opciones --> request() --> Datos | Error{ msg: Text }
  //
  // Envía una petición HTTP con los datos y filtros indicados, valida la respuesta JSON y propaga los
  // errores del servicio.
  //
  // ----------------------------------------------------------------
  async function request(endpoint, action, payload, filters = {}) {
    const params = new URLSearchParams({action, ...filters});
    const headers = {Accept:'application/json'};
    if (payload !== undefined && endpoint === 'portal.php') {
      headers['X-CSRF-Token'] = (await AeriqAuth.session()).csrf;
    }
    if (payload !== undefined) headers['Content-Type'] = 'application/json';
    const response = await fetch(`${endpoint}?${params}`, {
      method: payload === undefined ? 'GET' : 'POST', headers,
      credentials:'same-origin', cache:'no-store',
      ...(payload === undefined ? {} : {body:JSON.stringify(payload)})
    });
    let data;
    try { data = await response.json(); } catch { throw new Error('El servidor no devolvió JSON.'); }
    if (!response.ok) {
      if (response.status === 428) location.href = 'cambiar-clave.html';
      // `field` indica qué campo del formulario hay que revisar (errores 422 de public.php).
      throw Object.assign(new Error(data.error || `HTTP ${response.status}`), {status:response.status, field:data.field});
    }
    return data;
  }
  // ----------------------------------------------------------------
  //
  // # effects: accede a la red
  // filters: Opciones --> consultar_panel() --> Datos | Error{ msg: Text }
  //
  // Consulta el resumen, las lecturas o las solicitudes del portal con los filtros indicados.
  //
  // ----------------------------------------------------------------
  function consultar_panel(action, filters={}) {
    const routes={resumen:'dashboard',lecturas:'readings',solicitudes:'requests'};
    if(!routes[action])throw new Error('Consulta de panel no disponible.');
    const query={...filters};
    if(action==='lecturas'&&Object.prototype.hasOwnProperty.call(query,'type')) {
      const magnitudes={ozono:14,temperatura:12,todas:'all'};
      if(Object.prototype.hasOwnProperty.call(magnitudes,query.type))query.type=magnitudes[query.type];
    }
    if(typeof query.export==='boolean') { if(query.export)query.export=1; else delete query.export; }
    return request('portal.php',routes[action],undefined,query);
  }
  // ----------------------------------------------------------------
  //
  // # effects: accede a la red
  // scope: Datos, source: Text, hours: N, magnitude: Text --> consultar_mapa() --> Datos
  //
  // Elige la ruta pública o autenticada y solicita el mapa para el ámbito, la procedencia y el periodo
  // indicados.
  //
  // ----------------------------------------------------------------
  function consultar_mapa(scope, source='real', hours=24, magnitude='ozono') {
    const endpoint=scope==='publico'?'public.php':'portal.php';
    const mode=source==='simulada'?'simulated':source;
    // T69: «ozono» (por defecto, el mapa de siempre) o «temperatura» del sensor.
    return request(endpoint,'map',undefined,magnitude==='ozono'?{mode,hours}:{mode,hours,magnitude});
  }
  // ----------------------------------------------------------------
  //
  // # effects: accede a la red
  // payload: Datos --> enviar_solicitud() --> Datos
  //
  // Envía los datos de una solicitud comercial al servicio público y devuelve su confirmación.
  //
  // ----------------------------------------------------------------
  function enviar_solicitud(payload) { return request('public.php','request',payload); }
  // ----------------------------------------------------------------
  //
  // # effects: accede a la red
  // scope: Text, period: N --> comparar_zonas() --> Datos | Error{ msg: Text }
  //
  // T73: media, mínimo, máximo y serie de cada zona. «publico»: campañas publicadas; «campana»: la propia
  // (informes.ver). period en horas: 24, 168 o 720.
  //
  // ----------------------------------------------------------------
  function comparar_zonas(scope, period=168) {
    return request(scope==='publico'?'public.php':'portal.php','compare',undefined,{period});
  }
  // ----------------------------------------------------------------
  //
  // # effects: accede a la red
  // lat: R, lon: R --> estaciones_oficiales() --> Datos | Error{ msg: Text }
  //
  // T75: estaciones oficiales cercanas al centro del mapa (Red Valenciana de Vigilancia de la GVA, por medio del servidor).
  //
  // ----------------------------------------------------------------
  function estaciones_oficiales(lat, lon) {
    return request('public.php','stations',undefined,{lat:lat.toFixed(3),lon:lon.toFixed(3)});
  }
  // ----------------------------------------------------------------
  //
  // # effects: accede a la red
  // consultar_servicios() --> Datos
  //
  // Obtiene los servicios y catálogos disponibles para el formulario público.
  //
  // ----------------------------------------------------------------
  function consultar_servicios() { return request('public.php','services'); }
  // ----------------------------------------------------------------
  //
  // # effects: accede a la red
  // n: N, k: Text --> consultar_conversacion() --> Datos
  //
  // ----------------------------------------------------------------
  // Chat del solicitante desde el enlace de sus correos (solicitud.html), sin cuenta.
  function consultar_conversacion(n,k) { return request('public.php','request-thread',undefined,{n,k}); }
  // ----------------------------------------------------------------
  //
  // # effects: accede a la red
  // n: N, k: Text, message: Text --> escribir_en_solicitud() --> Datos
  //
  // ----------------------------------------------------------------
  function escribir_en_solicitud(n,k,message) { return request('public.php','request-message',{n,k,message}); }
  /* Compatibilidad con vistas antiguas: traduce los selectores de interfaz al contrato lógico del mapa. */
  // ----------------------------------------------------------------
  //
  // mode: Text, source: Text, hours: N --> map() --> Text
  //
  // Adapta los selectores antiguos de la interfaz al contrato de consulta del mapa.
  //
  // ----------------------------------------------------------------
  function map(mode,source='all',hours=24) {
    const mine=source==='mine';
    return consultar_mapa(mine?'organizacion':'publico',mode==='simulated'?'simulada':'real',hours);
  }
  return {
    consultar_panel,
    consultar_mapa,
    enviar_solicitud,
    comparar_zonas,
    estaciones_oficiales,
    consultar_servicios,
    consultar_conversacion,
    escribir_en_solicitud,
    portal:(action,payload,filters)=>request('portal.php',action,payload,filters),
    map,
    submit:enviar_solicitud,
    services:consultar_servicios
  };
})();
