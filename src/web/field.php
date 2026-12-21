<?php
/*
 * Fichero: field.php
 * Autor: Codigo Norte
 * Descripción: Endpoint de campo para Android: asignación, historial, ingesta idempotente de lecturas y compartir con la red.
 * Fecha: 2026-09-25
 * Copyright (c) 2026 Codigo Norte
 */
declare(strict_types=1);
require_once __DIR__.'/server/AeriqHttp.php';
try {
    $a=aeriq_ready(aeriq_mobile_user(),'mediciones.registrar');$method=$_SERVER['REQUEST_METHOD']??'GET';
    if ($method==='GET' && ($_GET['action']??'')==='history') {
        if (($_GET['paged']??'')!=='1') auth_responder(200,['readings'=>aeriq_worker_history($a)]);
        $cursor=max(0,(int)($_GET['before']??0));
        $tail=AeriqQueryCatalog::Q_AERIQ_WORKER_HISTORY_2;
        $tail=substr($tail,0,(int)strpos($tail,' ORDER BY'));
        $params=[aeriq_org($a),(int)$a['usuario_id']];
        if ($cursor>0) {$tail.=' AND m.id<?';$params[]=$cursor;}
        $rows=aeriq_rows(AeriqQueryCatalog::Q_AERIQ_WORKER_HISTORY_1.AeriqQueryCatalog::UMBRALES_LECTURA.$tail.' ORDER BY m.id DESC LIMIT 1001',$params);
        $more=count($rows)>1000;if ($more) array_pop($rows);
        auth_responder(200,['readings'=>$rows,'hasMore'=>$more,'nextBefore'=>$rows?(int)end($rows)['id']:0]);
    }
    // T72: resumen de actividad del portador para la app (mismo cálculo que «Mi campaña» en la web).
    if ($method==='GET' && ($_GET['action']??'')==='summary') {require_once __DIR__.'/server/Actividad.php';auth_responder(200,aeriq_activity($a));}
    // T77: la app pide sus asignaciones a menudo; se aprovecha para avisar de invitaciones caducadas.
    if ($method==='GET') {aeriq_notify_expired_invitations();auth_responder(200,['assignments'=>aeriq_assignments($a)]);}
    // T56: la batería ya no se registra; una app antigua recibe 410 en vez de colarse como medición.
    if ($method==='POST' && ($_GET['action']??'')==='battery') auth_responder(410,['error'=>'La batería del sensor ya no se registra.']);
    if ($method==='POST' && ($_GET['action']??'')==='share') {require_once __DIR__.'/server/SensorLink.php';auth_responder(200,aeriq_share($a,aeriq_json_body()));}
    if ($method==='POST') auth_responder(200,aeriq_ingest($a,aeriq_json_body()));
    throw new AeriqError('Método no permitido.','method_not_allowed');
} catch (Throwable $e) { aeriq_failure($e); }
