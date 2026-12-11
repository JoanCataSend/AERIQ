<?php
/*
 * Fichero: assistant.php
 * Autor: Codigo Norte
 * Descripción: Asistente conversacional para la web y Android. Ver doc/asistente.md.
 * Fecha: 2026-12-06
 * Copyright (c) 2026 Codigo Norte
 */
declare(strict_types=1);
require_once __DIR__.'/server/AeriqHttp.php';
require_once __DIR__.'/server/Asistente.php';
// ----------------------------------------------------------------
//
// # effects: lee la base de datos
// aeriq_assistant_access() --> None | Acceso
//
// Identidad de quien pregunta: token móvil, sesión web (con CSRF) o null si es un visitante.
//
// ----------------------------------------------------------------
function aeriq_assistant_access(): ?array {
    // Un token presente pero caducado es un 401, no una consulta pública: la app debe saber que perdió la sesión.
    if (isset($_SERVER['HTTP_X_AERIQ_TOKEN'])) return aeriq_ready(aeriq_mobile_user());
    if (empty($_COOKIE['AERIQSESSID'])) return null;
    try {$user=aeriq_web_user();}
    catch (AeriqError $e) {if ($e->category!=='unauthenticated') throw $e;$user=null;}
    // Sin esto, el resto de la web de esa persona esperaría a que la IA terminase de responder.
    session_write_close();
    return $user?aeriq_ready($user):null;
}
try {
    if (($_SERVER['REQUEST_METHOD']??'GET')!=='POST') throw new AeriqError('Método no permitido.','method_not_allowed');
    $body=aeriq_json_body();$access=aeriq_assistant_access();
    auth_rate('assistant','',20,300);
    set_time_limit(300);
    auth_responder(200,aeriq_assistant($access,$body));
} catch (Throwable $e) {
    $status=aeriq_http_status($e);
    if (!$e instanceof DomainError) error_log('AERIQ asistente: '.$e->getMessage());
    auth_responder($status,['error'=>$e instanceof DomainError?$e->getMessage():'El asistente ha tenido un problema. Vuelve a intentarlo.','retryable'=>$status>=500]+($e instanceof DomainError && $e->field!==null?['field'=>$e->field]:[]));
}
