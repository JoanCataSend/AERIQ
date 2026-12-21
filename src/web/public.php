<?php
/*
 * Fichero: public.php
 * Autor: Codigo Norte
 * Descripción: Endpoint anónimo: mapa público y formularios de solicitud.
 * Fecha: 2026-09-25
 * Copyright (c) 2026 Codigo Norte
 */
declare(strict_types=1);
require_once __DIR__.'/server/AeriqHttp.php';
try {
    $method=$_SERVER['REQUEST_METHOD']??'GET';$action=$_GET['action']??'map';
    if ($method==='GET' && $action==='map') auth_responder(200,aeriq_public_map($_GET));
    // T75: estaciones oficiales cercanas (Red Valenciana de Vigilancia, GVA), aparte de las lecturas de AERIQ. Sin cuenta.
    if ($method==='GET' && $action==='stations') {require_once __DIR__.'/server/Estaciones.php';auth_rate('stations','',120,3600);auth_responder(200,aeriq_stations($_GET));}
    // T73: comparación de zonas con los datos publicados (sin cuenta).
    if ($method==='GET' && $action==='compare') {require_once __DIR__.'/server/Comparacion.php';auth_responder(200,aeriq_compare(null,$_GET));}
    if ($method==='GET' && $action==='services') auth_responder(200,aeriq_consultar_servicios());
    if ($method==='POST' && $action==='request') {
        aeriq_https();auth_rate('service-request','',8,3600);auth_responder(201,aeriq_enviar_solicitud(aeriq_json_body()));
    }
    // Chat del solicitante desde el enlace de sus correos (sin cuenta): ver su solicitud y escribir.
    if ($method==='GET' && $action==='request-thread') auth_responder(200,aeriq_request_thread($_GET));
    if ($method==='POST' && $action==='request-message') {
        aeriq_https();$d=aeriq_json_body();auth_rate('request-message',(string)($d['n']??''),10,3600);auth_responder(200,aeriq_request_client_message($d));
    }
    throw new AeriqError('Operación no disponible.','method_not_allowed');
} catch (Throwable $e) { aeriq_failure($e); }
