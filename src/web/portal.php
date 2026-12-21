<?php
/*
 * Fichero: portal.php
 * Autor: Codigo Norte
 * Descripción: Endpoint del panel de la organización: resumen, informes, flota y solicitudes (sesión + rol + CSRF).
 * Fecha: 2026-09-25
 * Copyright (c) 2026 Codigo Norte
 */
declare(strict_types=1);
require_once __DIR__.'/server/AeriqHttp.php';
try {
    $u=aeriq_web_user();$action=(string)($_GET['action']??'dashboard');$method=$_SERVER['REQUEST_METHOD']??'GET';
    // T77: al abrir el panel se avisa por correo de las invitaciones que han caducado (no hay tareas programadas).
    if ($action==='dashboard') aeriq_notify_expired_invitations();
    if ($action==='map' && $method==='GET') auth_responder(200,aeriq_consultar_mapa(aeriq_portal_access($u,$action,$method,$_GET),'organizacion',(string)($_GET['mode']??'real'),aeriq_map_hours($_GET['hours']??24),aeriq_map_magnitude($_GET['magnitude']??'ozono')));
    if ($action==='requests' && $method==='GET') {
        $access=aeriq_portal_access($u,$action,$method);auth_responder(200,aeriq_consultar_panel($access,'solicitudes'));
    }
    if ($action==='request-status' && $method==='POST') {
        $c=aeriq_portal_access($u,$action,$method);auth_responder(200,aeriq_request_status($c,aeriq_json_body()));
    }
    if ($action==='request-reply' && $method==='POST') {
        $c=aeriq_portal_access($u,$action,$method);auth_responder(200,aeriq_request_reply($c,aeriq_json_body()));
    }
    if ($action==='request-pending' && $method==='GET') {aeriq_portal_access($u,$action,$method);auth_responder(200,aeriq_request_pending());}
    if ($action==='request-inbox' && $method==='POST') {aeriq_portal_access($u,$action,$method);auth_rate('request-inbox',(string)$u['id'],20,3600);auth_responder(200,aeriq_request_inbox_now());}
    if ($action==='request-seen' && $method==='POST') {aeriq_portal_access($u,$action,$method);auth_responder(200,aeriq_request_seen(aeriq_json_body()));}
    if ($action==='request-reopen' && $method==='POST') {
        $c=aeriq_portal_access($u,$action,$method);auth_responder(200,aeriq_request_reopen($c,aeriq_json_body()));
    }
    // El operador consulta su campaña (solo lectura); el resto del panel exige informes.
    // T73: comparación de zonas con los datos de la campaña del admin (informes.ver).
    if ($action==='compare' && $method==='GET') {require_once __DIR__.'/server/Comparacion.php';auth_responder(200,aeriq_compare(aeriq_ready($u,'informes.ver'),$_GET));}
    // T72: «Mi campaña» lleva también el resumen de actividad del portador (horas, km y mediciones).
    if ($action==='my-campaign' && $method==='GET') {
        require_once __DIR__.'/server/Actividad.php';$c=aeriq_portal_access($u,$action,$method);
        auth_responder(200,aeriq_my_campaign($c)+['activity'=>aeriq_activity($c)]);
    }
    $a=aeriq_portal_access($u,$action,$method,$_GET);
    // HU36: avisos entre personas. Para todas las cuentas de la organización (también operadores).
    if (str_starts_with($action,'notice')) auth_responder(200,aeriq_notice_route($a,$method,$action));
    if ($method==='GET' && $action==='dashboard') auth_responder(200,aeriq_consultar_panel($a,'resumen'));
    if ($method==='GET' && $action==='readings') {
        // El servicio compone lecturas y descartadas; el CSV omite siempre las descartadas.
        auth_responder(200,aeriq_consultar_panel($a,'lecturas',$_GET));
    }
    if ($method==='POST') {
        $d=aeriq_json_body();
        if ($action==='worker') {
            auth_responder(201,aeriq_worker($a,$d));
        }
        if ($action==='campaign') auth_responder(200,aeriq_campaign_save($a,$d));
        if ($action==='device') auth_responder(200,aeriq_device_save($a,$d));
        if ($action==='device-delete') auth_responder(200,aeriq_device_delete($a,$d));
        // Gestión de cuentas: el admin principal, sus admins de campaña; el admin de campaña, sus operadores.
        if ($action==='worker-edit') auth_responder(200,aeriq_worker_edit($a,$d));
        if ($action==='worker-status') auth_responder(200,aeriq_worker_status($a,$d));
        if ($action==='worker-invite') auth_responder(200,aeriq_worker_invite($a,$d));
        if ($action==='worker-delete') auth_responder(200,aeriq_worker_delete($a,$d));
        if ($action==='campaign-settings') auth_responder(200,aeriq_campaign_settings($a,$d));
        if ($action==='campaign-extend') auth_responder(200,aeriq_campaign_extend($a,$d));
        if ($action==='worker-import') {auth_rate('worker-import',(string)$u['id'],40,3600);auth_responder(200,aeriq_worker_import($a,$d));}
    }
    throw new AeriqError('Operación o método no disponible.','method_not_allowed');
} catch (Throwable $e) { aeriq_failure($e); }
