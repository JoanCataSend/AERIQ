<?php
/*
 * Fichero: auth.php
 * Autor: Codigo Norte
 * Descripción: Endpoint de cuentas web: sesión, inicio de sesión, Google, perfil y recuperación (cookie + CSRF).
 * Fecha: 2026-09-25
 * Copyright (c) 2026 Codigo Norte
 */
declare(strict_types=1);
header('Content-Type: application/json; charset=utf-8');
header('Cache-Control: no-store');
header('X-Content-Type-Options: nosniff');
header('Referrer-Policy: no-referrer');
if ((!isset($_SERVER['HTTPS']) || $_SERVER['HTTPS'] !== 'on') && (($_SERVER['HTTP_X_FORWARDED_PROTO'] ?? '') !== 'https') && ($_SERVER['REMOTE_ADDR']??'')!=='127.0.0.1') {
    http_response_code(403);echo json_encode(['error'=>'Se requiere HTTPS']);exit;
}
ini_set('session.use_strict_mode','1');
ini_set('session.use_only_cookies','1');
session_name('AERIQSESSID');
session_set_cookie_params(['lifetime'=>0,'path'=>'/','secure'=>true,'httponly'=>true,'samesite'=>'Lax']);
session_start();
$_SESSION['csrf'] ??= bin2hex(random_bytes(24));
require_once __DIR__.'/server/AuthCore.php';
require_once __DIR__.'/server/FirebaseAuth.php';
require_once __DIR__.'/server/AeriqCore.php';
require_once __DIR__.'/communication/HttpErrorMapper.php';
try {
    $action=(string)($_GET['action']??'session');
    $method=$_SERVER['REQUEST_METHOD']??'GET';
    if ($method==='GET' && $action==='session') auth_responder(200,['ok'=>true,'csrf'=>$_SESSION['csrf'],'user'=>($u=auth_current())?auth_public($u):null]);
    if ($method==='GET' && $action==='firebase-config') auth_responder(200,['ok'=>true,'configured'=>firebase_web_configured(),'config'=>firebase_public_config()]);
    if ($method!=='POST') auth_responder(405,['error'=>'Método no permitido']);
    if (!hash_equals($_SESSION['csrf'],(string)($_SERVER['HTTP_X_CSRF_TOKEN']??''))) auth_responder(403,['error'=>'Sesión caducada. Recarga la página.']);
    $d=auth_body();
    if ($action==='profile') aeriq_ready(auth_require_user());
    if ($action==='google') {
        $idToken=is_string($d['idToken']??null)?trim($d['idToken']):'';
        if ($idToken==='') auth_responder(422,['error'=>'Falta el token de Google.']);
        auth_rate('google',(string)($_SERVER['REMOTE_ADDR']??'unknown'),20);
        $claims=firebase_verify_id_token($idToken);
        $replayKey=firebase_replay_claim($idToken,(int)($claims['exp']??time()+3600));
        try {
            $result=firebase_link_account($claims);
            $u=$result['user'];
            auth_login_session((int)$u['id']);
            auth_responder(200,['ok'=>true,'linked'=>(bool)$result['linked'],'user'=>auth_public($u)]);
        } catch (Throwable $e) {
            firebase_replay_release($replayKey);
            throw $e;
        }
    }
    if ($action==='login') {
        $email=auth_email($d['email']??'');auth_rate('login',$email,12);
        $password=(string)($d['password']??'');$u=auth_find($email);
        if (!$u || !password_verify($password,$u['password_hash'])) auth_responder(401,['error'=>'Correo o contraseña incorrectos']);
        auth_login_allowed($u);
        if (!$u['verificado_en'] && !$u['debe_cambiar_clave']) auth_responder(403,['error'=>'La cuenta no está activada. Contacta con un administrador.']);
        auth_login_session((int)$u['id']);auth_responder(200,['ok'=>true,'user'=>auth_public($u)]);
    }
    if ($action==='logout') {
        $_SESSION=[];session_regenerate_id(true);auth_responder(200,['ok'=>true]);
    }
    if ($action==='profile') {
        $u=auth_require_user();$name=auth_string($d['name']??'',90);$last=auth_string($d['last']??'',120);
        $phone=trim((string)($d['phone']??''));if (mb_strlen($phone)>40) auth_responder(422,['error'=>'Teléfono demasiado largo']);
        $id=(int)$u['id'];$s=conexionBD()->prepare('UPDATE usuarios SET nombre=?,apellidos=?,telefono=? WHERE id=?');$s->bind_param('sssi',$name,$last,$phone,$id);$s->execute();
        auth_responder(200,['ok'=>true,'user'=>auth_public(auth_current())]);
    }
    if ($action==='change-password') {
        $u=auth_require_user();auth_rate('password-change',(string)$u['id'],6);
        $db=conexionBD();$s=$db->prepare('SELECT password_hash FROM usuarios WHERE id=?');$id=(int)$u['id'];$s->bind_param('i',$id);$s->execute();$row=$s->get_result()->fetch_assoc();
        if (!$row || !password_verify((string)($d['current']??''),$row['password_hash'])) auth_responder(422,['error'=>'Contraseña actual incorrecta']);
        $pass=auth_password($d['password']??'');
        if (password_verify($pass,$row['password_hash'])) auth_responder(422,['error'=>'La contraseña nueva debe ser diferente.']);
        $hash=password_hash($pass,PASSWORD_DEFAULT);
        $db->begin_transaction();
        try {
            $s=$db->prepare('UPDATE usuarios SET password_hash=? WHERE id=?');$s->bind_param('si',$hash,$id);$s->execute();aeriq_password_changed($id);
            aeriq_sql('DELETE FROM sesiones_moviles WHERE usuario_id=?',[$id]);$db->commit();
        } catch (Throwable $e) { $db->rollback();throw $e; }
        auth_login_session($id);auth_responder(200,['ok'=>true,'user'=>auth_public(auth_current())]);
    }
    if ($action==='forgot') {
        $email=auth_email($d['email']??'');auth_rate('forgot',$email,4,3600);
        aeriq_mailer_ready();$u=auth_find($email);
        if (!$u) auth_responder(404,['error'=>'No hay ninguna cuenta de AERIQ con ese correo. Revísalo o pide el acceso a tu organización.','field'=>'email']);
        if (!$u['verificado_en'] && !$u['debe_cambiar_clave']) auth_responder(404,['error'=>'No hay ninguna cuenta de AERIQ con ese correo. Revísalo o pide el acceso a tu organización.','field'=>'email']);
        if (!$u['activo'] && !$u['debe_cambiar_clave']) auth_responder(403,['error'=>'Esta cuenta está desactivada. Contacta con tu organización.','field'=>'email']);
        auth_generate_code((int)$u['id'],'recuperar',$email);
        auth_responder(200,['ok'=>true,'message'=>'Te hemos enviado un correo con un enlace y un código para elegir una contraseña nueva. Caducan en 10 minutos.']);
    }
    if ($action==='check-reset') {
        // Al abrir el enlace del correo: ¿sigue sirviendo? No gasta el código.
        $email=auth_email($d['email']??'');auth_rate('reset-check',$email,12);$code=trim((string)($d['code']??''));
        $u=auth_find($email);
        $state=$u?auth_check_code((int)$u['id'],'recuperar',$code):'caducado';
        auth_responder(200,['ok'=>true,'valid'=>$state==='valido','state'=>$state,
            'message'=>$state==='valido'?'Enlace válido.':($state==='caducado'
                ?'Este enlace ha caducado o ya se ha usado. Pide uno nuevo: llega al momento y sirve 10 minutos.'
                :'El enlace no es correcto. Pide uno nuevo desde esta página.')]);
    }
    if ($action==='reset-password') {
        $email=auth_email($d['email']??'');auth_rate('reset',$email,12);$code=trim((string)($d['code']??''));$pass=auth_password($d['password']??'');
        $u=auth_find($email);if (!$u || (!$u['verificado_en'] && !$u['debe_cambiar_clave']) || (!$u['activo'] && !$u['debe_cambiar_clave'])) auth_responder(422,['error'=>'Código incorrecto o caducado']);
        auth_verify_code((int)$u['id'],'recuperar',$code);
        $hash=password_hash($pass,PASSWORD_DEFAULT);$id=(int)$u['id'];
        $db=conexionBD();$db->begin_transaction();
        try {
            aeriq_sql('UPDATE usuarios SET password_hash=? WHERE id=?',[$hash,$id]);
            aeriq_password_changed($id);aeriq_sql('DELETE FROM sesiones_moviles WHERE usuario_id=?',[$id]);$db->commit();
        } catch (Throwable $e) { $db->rollback();throw $e; }
        auth_login_session($id);auth_responder(200,['ok'=>true,'user'=>auth_public($u)]);
    }
    auth_responder(404,['error'=>'Acción no disponible']);
} catch (AeriqError $e) {
    auth_responder(aeriq_http_status($e),['error'=>$e->getMessage()]+($e->field!==null?['field'=>$e->field]:[]));
} catch (mysqli_sql_exception $e) {
    error_log('AERIQ base de datos: '.$e->getMessage());
    auth_responder($e->getCode()===1062?409:500,['error'=>$e->getCode()===1062?'La cuenta ya existe o hay un conflicto de datos':'Error de base de datos. Comprueba la migración y la configuración.']);
} catch (Throwable $e) {
    error_log('AERIQ auth error: '.$e->getMessage());
    auth_responder(500,['error'=>'Error interno de autenticación']);
}
