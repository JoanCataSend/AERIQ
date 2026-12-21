<?php
/*
 * Fichero: AeriqCore.php
 * Autor: Codigo Norte
 * Descripción: Casos de uso del dominio: permisos, campañas, equipo, sensores, ingesta, informes, mapa y solicitudes.
 * Fecha: 2026-09-25
 * Copyright (c) 2026 Codigo Norte
 */
declare(strict_types=1);
require_once __DIR__.'/AeriqMail.php';
require_once __DIR__.'/Avisos.php';
require_once __DIR__.'/Invitaciones.php';
require_once __DIR__.'/RequestInbox.php';
require_once __DIR__.'/../business_logic/DomainError.php';
require_once __DIR__.'/../communication/MailTransport.php';
require_once __DIR__.'/../database/SqlGateway.php';
require_once __DIR__.'/../database/AeriqRepository.php';

// ================================================================
// BLOQUE · Acceso y permisos
// Este bloque: construye el acceso de la cuenta (organización, rol y permisos) leyéndolo siempre de la
// base de datos, nunca del JSON del cliente, y decide qué acciones del portal puede hacer.
// ================================================================
// ----------------------------------------------------------------
//
// # effects: lee la base de datos
// id: N --> aeriq_access() --> Acceso | Error{ msg: Text }
//
// ----------------------------------------------------------------
function aeriq_access(int $id): array {
    $a=AeriqRepository::one(AeriqQueryCatalog::Q_AERIQ_ACCESS_1,[$id]);
    if (!$a) throw new AeriqError('Cuenta no disponible.','unauthenticated');
    $a['permisos']=array_column(AeriqRepository::rows(AeriqQueryCatalog::Q_AERIQ_ACCESS_2,[(int)$a['rol_id']]),'codigo');
    // Un rol de organización sin organización no concede permisos (antes era un CHECK sobre el ENUM).
    if ((int)$a['requiere_organizacion'] && !$a['organizacion_id']) $a['permisos']=[];
    // Un admin de campaña sin campaña no concede permisos: si no, vería toda la organización.
    if ($a['rol']==='admin_campana' && !$a['campana_id']) $a['permisos']=[];
    return $a;
}
// ----------------------------------------------------------------
//
// access: Acceso, permission: Text --> aeriq_can() --> B
//
// ----------------------------------------------------------------
function aeriq_can(array $access, string $permission): bool { return in_array($permission,$access['permisos']??[],true); }

// ----------------------------------------------------------------
//
// u: Usuario, permission: None | Text --> aeriq_ready() --> Acceso | Error{ msg: Text }
//
// ----------------------------------------------------------------
function aeriq_ready(array $u, ?string $permission = null): array {
    auth_login_allowed($u); $a=aeriq_access((int)$u['id']);
    if ((int)$a['cambiar_clave']) throw new AeriqError('Activa tu cuenta sustituyendo la contraseña temporal.','activation_required');
    if (!(int)$a['activo']) throw new AeriqError('La cuenta está desactivada.','forbidden');
    if ($permission!==null && !aeriq_can($a,$permission)) throw new AeriqError('Tu función no permite esta operación.','forbidden');
    return $a;
}
// ----------------------------------------------------------------
//
// user: Usuario, action: Text, method: Text, filters: FiltrosPanel
//     -->
//         aeriq_portal_access()
//     <--
// Acceso | Error{ msg: Text }
//
// Aplica la política de permisos del portal según la operación solicitada.
//
// ----------------------------------------------------------------
function aeriq_portal_access(array $user,string $action,string $method,array $filters=[]): array {
    if ($action==='map' && $method==='GET') return aeriq_ready($user,'mapa.organizacion');
    if (($action==='requests' && $method==='GET') || ($action==='request-pending' && $method==='GET') || (in_array($action,['request-status','request-reopen','request-reply','request-seen','request-inbox'],true) && $method==='POST')) return aeriq_ready($user,'solicitudes.gestionar');
    if ($action==='my-campaign' && $method==='GET') return aeriq_ready($user,'mediciones.registrar');

    $access=aeriq_ready($user);
    if (str_starts_with($action,'notice')) return $access;

    if ($action==='campaign' && $method==='POST') return aeriq_ready($user,'campanas.gestionar');
    if (in_array($action,['device','device-delete','campaign-settings','campaign-extend'],true) && $method==='POST') return aeriq_ready($user,'equipo.gestionar');
    // T81: importar operadores (lista de Excel o CSV) solo lo hace el admin de campaña, para su campaña.
    if ($action==='worker-import' && $method==='POST') return aeriq_ready($user,'equipo.gestionar');
    if ($action==='readings' && $method==='GET') {
        $access=aeriq_ready($user,'informes.ver');
        if (!empty($filters['export'])) aeriq_ready($user,'datos.exportar');
        return $access;
    }
    if ($action==='worker' && $method==='POST') {
        if (!aeriq_can($access,'campanas.gestionar') && !aeriq_can($access,'equipo.gestionar')) throw new AeriqError('Tu función no permite crear cuentas.','forbidden');
        return $access;
    }
    if (in_array($action,['dashboard','worker-edit','worker-status','worker-invite','worker-delete'],true)) {
        if (!aeriq_can($access,'informes.ver') && !aeriq_can($access,'campanas.gestionar')) throw new AeriqError('Tu función no permite esta operación.','forbidden');
        return $access;
    }
    if (!aeriq_can($access,'informes.ver') && !aeriq_can($access,'campanas.gestionar')) throw new AeriqError('Tu función no permite esta operación.','forbidden');
    return $access;
}

// ================================================================
// BLOQUE · Validación de entradas
// Este bloque: convierte y acota los valores que llegan del cliente; si un valor no es válido se lanza
// AeriqError y la petición no sigue.
// ================================================================
// ----------------------------------------------------------------
//
// v: Datos, min: Z, max: Z --> aeriq_int() --> Z | Error{ msg: Text }
//
// ----------------------------------------------------------------
function aeriq_int(mixed $v, int $min=1, int $max=PHP_INT_MAX): int {
    if (filter_var($v,FILTER_VALIDATE_INT)===false || (int)$v<$min || (int)$v>$max) throw new AeriqError('Número entero fuera de rango.');
    return (int)$v;
}
// ----------------------------------------------------------------
//
// v: Datos, max: Z, optional: B --> aeriq_text() --> Text | Error{ msg: Text }
//
// ----------------------------------------------------------------
function aeriq_text(mixed $v, int $max=200, bool $optional=false): string {
    if (!is_string($v)) throw new AeriqError('Texto no válido.');
    $v=trim($v); if ((!$optional && $v==='') || strlen($v)>$max) throw new AeriqError('Revisa los campos de texto.'); return $v;
}
// ----------------------------------------------------------------
//
// v: Datos, min: R, max: R --> aeriq_number() --> R | Error{ msg: Text }
//
// ----------------------------------------------------------------
function aeriq_number(mixed $v,float $min,float $max): float {
    if (!is_numeric($v) || !is_finite((float)$v) || (float)$v<$min || (float)$v>$max) throw new AeriqError('Valor numérico fuera de rango.'); return (float)$v;
}
// ----------------------------------------------------------------
//
// v: Datos --> aeriq_bool() --> Z | Error{ msg: Text }
//
// ----------------------------------------------------------------
function aeriq_bool(mixed $v): int { if (!in_array($v,[true,false,0,1,'0','1'],true)) throw new AeriqError('Valor booleano no válido.'); return (int)(bool)$v; }

// ================================================================
// BLOQUE · Pertenencia a la organización
// Este bloque: comprueba que la campaña, el sensor o la fila pedida son de la organización de la
// cuenta antes de leerlos o cambiarlos.
// ================================================================
// ----------------------------------------------------------------
//
// a: Acceso --> aeriq_org() --> Z | Error{ msg: Text }
//
// ----------------------------------------------------------------
function aeriq_org(array $a): int { if (!$a['organizacion_id']) throw new AeriqError('La cuenta no pertenece a una organización.','forbidden'); return (int)$a['organizacion_id']; }
// ----------------------------------------------------------------
//
// # effects: lee la base de datos
// table: Text, id: N, org: Z --> aeriq_own() --> Datos | Error{ msg: Text }
//
// ----------------------------------------------------------------
function aeriq_own(string $table,int $id,int $org): array {
    if (!in_array($table,['dispositivos','campanas'],true)) throw new LogicException('Tabla no permitida');
    $r=AeriqRepository::ownedResource($table,$id,$org);
    if (!$r) throw new AeriqError('El recurso no está disponible en tu organización.','not_found'); return $r;
}
// ----------------------------------------------------------------
//
// a: Acceso --> aeriq_campaign() --> None | Z
//
// ----------------------------------------------------------------
function aeriq_campaign(array $a): ?int { return $a['campana_id']===null?null:(int)$a['campana_id']; }
// ----------------------------------------------------------------
//
// # effects: lee la base de datos
// campaign: Z, except: Z --> aeriq_campaign_admin() --> None | Text
//
// ----------------------------------------------------------------
function aeriq_campaign_admin(int $campaign,int $except=0): ?string {
    $r=AeriqRepository::one(AeriqQueryCatalog::Q_AERIQ_CAMPAIGN_ADMIN_1,[$campaign,$except]);
    return $r?$r['n']:null;
}

// ================================================================
// BLOQUE · Equipo de la campaña
// Este bloque: alta, edición, bajas e invitaciones de los operadores. El rol de la cuenta nueva lo
// decide el servidor según quién la crea.
// ================================================================
// ----------------------------------------------------------------
//
// # effects: lee la base de datos
// id: N --> aeriq_password_changed()
//
// ----------------------------------------------------------------
function aeriq_password_changed(int $id): void {
    // T77: si la cuenta estaba pendiente de activar, se avisa por correo a quien la gestiona (solo esa primera vez).
    $before=aeriq_invitation_user($id);
    AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_PASSWORD_CHANGED_1,[$id]);
    aeriq_notify_activation($before);
}

// ----------------------------------------------------------------
//
// v: Datos --> aeriq_phone() --> Text | Error{ msg: Text }
//
// Teléfono opcional de una cuenta: vacío o 9 cifras que empiezan por 6, 7, 8 o 9 (como en el formulario público).
//
// ----------------------------------------------------------------
function aeriq_phone(mixed $v): string {
    $phone=is_string($v)?trim($v):'';
    if ($phone!=='' && !preg_match('/^[6789][0-9]{8}$/D',$phone)) throw new AeriqError('El teléfono debe tener 9 cifras y empezar por 6, 7, 8 o 9.','invalid_input','phone');
    return $phone;
}
// ----------------------------------------------------------------
//
// # effects: lee la base de datos, envía correo
// a: Acceso, d: Datos --> aeriq_worker() --> Datos | Error{ msg: Text }
//
// ----------------------------------------------------------------
function aeriq_worker(array $a,array $d): array {
    $org=aeriq_org($a);$email=auth_email($d['email']??'');$name=auth_string($d['name']??'',90);$last=auth_string($d['last']??'',120);$phone=aeriq_phone($d['phone']??'');
    // El admin principal crea el admin de una campaña; el admin de campaña crea operadores de la suya.
    // El rol y la campaña los decide el servidor, nunca el formulario.
    if (aeriq_can($a,'campanas.gestionar')) {
        if (empty($d['campaign'])) throw new AeriqError('Elige la campaña que va a gestionar.','invalid_input','campaign');
        $campaign=aeriq_int($d['campaign']);aeriq_own('campanas',$campaign,$org);$code='admin_campana';
        if ($who=aeriq_campaign_admin($campaign)) throw new AeriqError("Esta campaña ya tiene admin: $who. Desactívalo antes de asignar otro.",'conflict','campaign');
    } else {
        $campaign=aeriq_campaign($a);$code='trabajador';
        if (!$campaign) throw new AeriqError('Tu cuenta no tiene campaña asignada.','forbidden');
    }
    $role=AeriqRepository::one(AeriqQueryCatalog::Q_AERIQ_WORKER_1,[$code]);
    if (!$role) throw new AeriqError('Función no permitida.');
    aeriq_mailer_ready();AeriqRepository::begin();
    try {
        if (auth_find($email)) throw new AeriqError('Ese correo ya tiene una cuenta. No se cambiará su organización.','conflict');
        AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_WORKER_2,[$org,(int)$role['id'],$campaign,$name,$last,$email,$phone,'!']);$id=(int)AeriqRepository::lastInsertId();
        aeriq_invite($id,$email);
        // T80: la confirmación dice a quién se ha creado y a qué correo ha ido la invitación.
        AeriqRepository::commit();return ['ok'=>true,'id'=>$id,'message'=>"Cuenta de $name $last creada. Le hemos enviado la invitación a $email; se activará cuando elija su contraseña."];
    } catch (Throwable $e) {AeriqRepository::rollback();throw $e;}
}

// ----------------------------------------------------------------
//
// # effects: lee la base de datos, envía correo
// id: N, email: Text --> aeriq_invite()
//
// ----------------------------------------------------------------
function aeriq_invite(int $id,string $email): void {
    $hours=max(1,min(168,(int)(getenv('AERIQ_INVITATION_HOURS')?:24)));
    $temporary=bin2hex(random_bytes(16));
    AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_INVITE_1,[password_hash($temporary,PASSWORD_DEFAULT),$hours,$id]);
    // T32: el botón abre directamente la página de elegir contraseña con el correo y la clave temporal ya puestos.
    // Van tras «#»: el navegador no los envía al servidor ni aparecen en sus registros.
    $link=aeriq_public_url('cambiar-clave.html').'#'.http_build_query(['email'=>$email,'temporal'=>$temporary],'','&',PHP_QUERY_RFC3986);
    $mail=aeriq_mail_compose('Te damos la bienvenida a AERIQ',[
        ['p',"Tu organización te ha creado una cuenta en AERIQ con el correo $email."],
        ['p','Pulsa el botón para elegir tu contraseña. Después podrás entrar en la web y en la app de AERIQ con tu correo y esa contraseña.'],
        ['button','Establecer mi contraseña',$link],
        ['facts',['Correo'=>$email,'Contraseña temporal'=>$temporary,'Caduca en'=>$hours.' horas']],
        ['note','Si prefieres hacerlo a mano, inicia sesión con la contraseña temporal y te pedirá cambiarla. También puedes entrar con Google usando este mismo correo. Si el acceso caduca, recupéralo desde «¿Has olvidado tu contraseña?».'],
    ],'Elige tu contraseña para empezar a usar AERIQ');
    aeriq_mail($email,'AERIQ · Invitación de tu organización',$mail['text'],null,$mail['html']);
    // T77: una invitación nueva puede volver a avisar si caduca. Aparte, para no romper el alta si la base aún no
    // tiene la columna (falta 3-actualizar.sql).
    try { AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_INVITATION_RESET,[$id]); } catch (Throwable $e) { error_log('AERIQ invitacion_avisada_en: '.$e->getMessage()); }
}
// ----------------------------------------------------------------
//
// # effects: lee y escribe en la base de datos, envía correo
// a: Acceso, d: Datos --> aeriq_worker_import() --> Datos | Error{ msg: Text }
//
// T81: alta de varios operadores de una vez (lista leída de un Excel o CSV en el navegador, hasta 50 por petición). Cada fila pasa por
// aeriq_worker(), igual que el alta a mano: mismas comprobaciones y su invitación por correo. Una fila con error no
// para a las demás; se devuelve qué filas fallaron y por qué.
//
// ----------------------------------------------------------------
function aeriq_worker_import(array $a,array $d): array {
    if (aeriq_can($a,'campanas.gestionar')) throw new AeriqError('La importación es para los operadores de una campaña: la hace su admin de campaña.','forbidden');
    $rows=$d['rows']??null;
    if (!is_array($rows) || !$rows) throw new AeriqError('La lista está vacía.','invalid_input','rows');
    // Una petición admite como mucho 16 KB: la web envía la lista en tandas de 50 (hasta 200 por archivo).
    if (count($rows)>50) throw new AeriqError('Como máximo 50 personas por envío.','invalid_input','rows');
    // Cada alta envía un correo: con listas largas hace falta más tiempo que el de una petición normal.
    if (function_exists('set_time_limit')) @set_time_limit(300);
    $created=[];$errors=[];
    foreach (array_values($rows) as $i=>$row) {
        $row=$row instanceof stdClass?get_object_vars($row):(is_array($row)?$row:[]);
        try {
            // auth_email()/auth_string() responden y terminan la petición: aquí se comprueba antes cada fila para que
            // una mal escrita no corte la importación entera.
            $len=fn($k)=>is_string($row[$k]??null)?mb_strlen(trim($row[$k]),'UTF-8'):0;
            if (!$len('name') || $len('name')>90) throw new AeriqError('Falta el nombre o es demasiado largo.','invalid_input','name');
            if (!$len('last') || $len('last')>120) throw new AeriqError('Faltan los apellidos o son demasiado largos.','invalid_input','last');
            $mail=is_string($row['email']??null)?strtolower(trim($row['email'])):'';
            if (strlen($mail)>254 || !filter_var($mail,FILTER_VALIDATE_EMAIL)) throw new AeriqError('Correo electrónico no válido.','invalid_input','email');
            $r=aeriq_worker($a,['name'=>$row['name']??'','last'=>$row['last']??'','email'=>$row['email']??'','phone'=>$row['phone']??'']);
            $created[]=['row'=>$i,'id'=>$r['id'],'email'=>(string)($row['email']??'')];
        } catch (AeriqError $e) {
            $errors[]=['row'=>$i,'email'=>(string)($row['email']??''),'error'=>$e->getMessage()];
        } catch (Throwable $e) {
            // Un fallo inesperado (p. ej. el correo) no deja a medias al resto de la lista.
            error_log('AERIQ importar operador: '.$e->getMessage());
            $errors[]=['row'=>$i,'email'=>(string)($row['email']??''),'error'=>'No se ha podido crear ni enviar la invitación. Inténtalo de nuevo con esta persona.'];
        }
    }
    $n=count($created);
    $msg=$n===1?'1 operador creado; le hemos enviado su invitación.':"$n operadores creados; les hemos enviado su invitación.";
    if ($errors) $msg.=' '.count($errors).(count($errors)===1?' fila no se ha creado.':' filas no se han creado.');
    return ['ok'=>true,'created'=>$created,'errors'=>$errors,'message'=>$msg];
}
// ----------------------------------------------------------------
//
// # effects: lee y escribe en la base de datos
// a: Acceso, d: Datos --> aeriq_campaign_extend() --> Datos | Error{ msg: Text }
//
// T79: el admin de campaña amplía la fecha de fin de SU campaña. Solo hacia delante (nunca la acorta), como mucho
// un año más, y la nueva fecha no puede ser pasada. El inicio, el nombre y la zona siguen siendo del admin principal.
//
// ----------------------------------------------------------------
function aeriq_campaign_extend(array $a,array $d): array {
    $id=aeriq_campaign($a);$org=aeriq_org($a);
    if (!$id) throw new AeriqError('Tu cuenta no tiene campaña asignada.','forbidden');
    $c=AeriqRepository::one(AeriqQueryCatalog::Q_AERIQ_CAMPAIGN_EXTEND_1,[$id,$org]);
    if (!$c) throw new AeriqError('Campaña no encontrada.','not_found');
    $end=aeriq_text($d['end']??'',10);$v=DateTimeImmutable::createFromFormat('!Y-m-d',$end,new DateTimeZone('UTC'));
    if (!$v || $v->format('Y-m-d')!==$end) throw new AeriqError('Elige una fecha de fin válida.','invalid_input','end');
    if ($end<=(string)$c['fin']) throw new AeriqError('La nueva fecha de fin debe ser posterior a la actual ('.$c['fin'].').','invalid_input','end');
    if ($end<gmdate('Y-m-d')) throw new AeriqError('La nueva fecha de fin no puede estar en el pasado.','invalid_input','end');
    $limit=(new DateTimeImmutable((string)$c['fin'],new DateTimeZone('UTC')))->modify('+1 year')->format('Y-m-d');
    if ($end>$limit) throw new AeriqError('Como mucho se puede ampliar un año de una vez (hasta el '.$limit.').','invalid_input','end');
    AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_CAMPAIGN_EXTEND_2,[$end,$id,$org]);
    $shown=$v->format('d/m/Y');
    return ['ok'=>true,'id'=>$id,'end'=>$end,'message'=>"Campaña ampliada: ahora termina el $shown."];
}
// ----------------------------------------------------------------
//
// # effects: lee la base de datos
// a: Acceso, id: N --> aeriq_managed() --> Datos | Error{ msg: Text }
//
// ----------------------------------------------------------------
function aeriq_managed(array $a,int $id): array {
    $org=aeriq_org($a);
    if (aeriq_can($a,'campanas.gestionar')) $u=AeriqRepository::one(AeriqQueryCatalog::Q_AERIQ_MANAGED_1,[$id,$org]);
    elseif (aeriq_can($a,'equipo.gestionar') && aeriq_campaign($a)) $u=AeriqRepository::one(AeriqQueryCatalog::Q_AERIQ_MANAGED_2,[$id,$org,aeriq_campaign($a)]);
    else throw new AeriqError('Tu función no permite gestionar cuentas.','forbidden');
    if (!$u) throw new AeriqError('Esa cuenta no está entre las que gestionas.','not_found');
    return $u;
}
// ----------------------------------------------------------------
//
// # effects: lee la base de datos
// a: Acceso, d: Datos --> aeriq_worker_edit() --> Datos | Error{ msg: Text }
//
// ----------------------------------------------------------------
function aeriq_worker_edit(array $a,array $d): array {
    $u=aeriq_managed($a,aeriq_int($d['id']??null));
    $phone=aeriq_phone($d['phone']??'');
    AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_WORKER_EDIT_1,[auth_string($d['name']??'',90),auth_string($d['last']??'',120),$phone,(int)$u['id']]);
    return ['ok'=>true,'message'=>'Datos guardados.'];
}
// ----------------------------------------------------------------
//
// # effects: lee la base de datos
// a: Acceso, d: Datos --> aeriq_worker_status() --> Datos | Error{ msg: Text }
//
// ----------------------------------------------------------------
function aeriq_worker_status(array $a,array $d): array {
    $u=aeriq_managed($a,aeriq_int($d['id']??null));$id=(int)$u['id'];$active=aeriq_bool($d['active']??false);
    if ($active) {
        if (!$u['verificado_en']) throw new AeriqError('Esta cuenta aún no se ha activado: reenvía la invitación.','conflict');
        // Solo al reactivar a un admin de campaña (lo hace el admin principal): una campaña, un admin.
        if (aeriq_can($a,'campanas.gestionar') && $u['campana_id'] && ($who=aeriq_campaign_admin((int)$u['campana_id'],$id))) throw new AeriqError("Su campaña ya tiene otro admin: $who. Desactívalo antes.",'conflict');
        AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_WORKER_STATUS_1,[$id]);return ['ok'=>true,'message'=>'Cuenta reactivada.'];
    }
    AeriqRepository::begin();
    try {
        AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_WORKER_STATUS_2,[$id]);
        AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_WORKER_STATUS_3,[$id]);
        AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_WORKER_STATUS_4,[$id]);
        AeriqRepository::commit();
    } catch (Throwable $e) {AeriqRepository::rollback();throw $e;}
    return ['ok'=>true,'message'=>'Cuenta desactivada. Su AERIQ queda libre para asignarlo a otra persona.'];
}
// ----------------------------------------------------------------
//
// # effects: escribe en la base de datos
// a: Acceso, d: Datos --> aeriq_worker_delete() --> Datos | Error{ msg: Text }
//
// Una invitación sin usar o una cuenta sin historial se borra del todo. Si ya tuvo un sensor o avisos,
// se anonimiza y se desactiva: sus lecturas conservan su asignación histórica, su sensor sigue en la
// campaña (sin operador) y su correo queda libre.
//
// ----------------------------------------------------------------
function aeriq_worker_delete(array $a,array $d): array {
    $u=aeriq_managed($a,aeriq_int($d['id']??null));$id=(int)$u['id'];
    AeriqRepository::begin();
    try {
        $history=(int)AeriqRepository::one(AeriqQueryCatalog::Q_AERIQ_WORKER_DELETE_1,[$id,$id,$id,$id])['historial'];
        if ($history===0) AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_WORKER_DELETE_2,[$id]);
        else {
            AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_WORKER_STATUS_4,[$id]);
            AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_WORKER_STATUS_3,[$id]);
            AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_WORKER_DELETE_4,[$id]);
            AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_WORKER_DELETE_5,[$id]);
            AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_WORKER_DELETE_3,[$id]);
        }
        AeriqRepository::commit();
    } catch (Throwable $e) {AeriqRepository::rollback();throw $e;}
    $who=trim($u['nombre'].' '.$u['apellidos']);
    if ($history===0) return ['ok'=>true,'message'=>$u['verificado_en']?"Cuenta de $who eliminada.":"Invitación de $who cancelada."];
    return ['ok'=>true,'message'=>"Cuenta de $who eliminada. Sus lecturas se conservan sin sus datos personales y su sensor queda sin operador."];
}
// ----------------------------------------------------------------
//
// # effects: lee la base de datos, envía correo
// a: Acceso, d: Datos --> aeriq_worker_invite() --> Datos | Error{ msg: Text }
//
// ----------------------------------------------------------------
function aeriq_worker_invite(array $a,array $d): array {
    $u=aeriq_managed($a,aeriq_int($d['id']??null));
    if ($u['verificado_en']) throw new AeriqError('Esta cuenta ya está activa: si olvidó la contraseña, puede recuperarla desde el inicio de sesión.','conflict');
    aeriq_mailer_ready();AeriqRepository::begin();
    try {aeriq_invite((int)$u['id'],$u['email']);AeriqRepository::commit();} catch (Throwable $e) {AeriqRepository::rollback();throw $e;}
    return ['ok'=>true,'message'=>'Invitación reenviada a '.$u['email'].'.'];
}

// ================================================================
// BLOQUE · Campañas y zonas
// Este bloque: crear y configurar campañas (fechas, zona, publicar en el mapa) y la campaña propia del
// admin de campaña.
// ================================================================
// ----------------------------------------------------------------
//
// # effects: escribe en la base de datos
// a: Acceso, d: Datos --> aeriq_campaign_save() --> Datos | Error{ msg: Text }
//
// ----------------------------------------------------------------
function aeriq_campaign_save(array $a,array $d): array {
    $org=aeriq_org($a);$id=isset($d['id'])&&$d['id']!==''?aeriq_int($d['id']):null;
    if ($id) aeriq_own('campanas',$id,$org);
    $start=aeriq_text($d['start']??'',10);$end=aeriq_text($d['end']??'',10);
    foreach ([$start,$end] as $date) { $v=DateTimeImmutable::createFromFormat('!Y-m-d',$date);if (!$v || $v->format('Y-m-d')!==$date) throw new AeriqError('Fecha no válida.'); }
    if ($end<$start) throw new AeriqError('La fecha final debe ser posterior al inicio.');
    $name=aeriq_text($d['name']??'',160);$zoneName=aeriq_text($d['zone']??'');
    AeriqRepository::begin();
    try {
        $zone=aeriq_zone($org,$zoneName);
        if ($id) AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_CAMPAIGN_SAVE_1,[$name,$zone,$start,$end,$id,$org]);
        // Nueva: privada, distancia por defecto y umbrales de referencia hasta que su admin los ajuste.
        else { AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_CAMPAIGN_SAVE_2,[$name,$zone,$start,$end,$org]);$new=(int)AeriqRepository::lastInsertId(); }
        AeriqRepository::commit();
    } catch (Throwable $e) {AeriqRepository::rollback();throw $e;}
    return $id?['ok'=>true,'id'=>$id,'message'=>'Cambios de la campaña guardados.']:['ok'=>true,'id'=>$new,'message'=>'Campaña creada. Ahora asígnale un admin en «Admins de campaña».'];
}
// ----------------------------------------------------------------
//
// # effects: lee la base de datos
// a: Acceso --> aeriq_my_campaign() --> Datos | Error{ msg: Text }
//
// ----------------------------------------------------------------
function aeriq_my_campaign(array $a): array {
    $org=aeriq_org($a);$id=aeriq_campaign($a);$uid=(int)$a['usuario_id'];
    if (!$id) throw new AeriqError('Todavía no perteneces a ninguna campaña: tu admin de campaña te añadirá.','not_found');
    return AeriqRepository::myCampaign($id,$org,$uid);
}
// ----------------------------------------------------------------
//
// # effects: lee la base de datos
// a: Acceso, d: Datos --> aeriq_campaign_settings() --> Datos | Error{ msg: Text }
//
// ----------------------------------------------------------------
function aeriq_campaign_settings(array $a,array $d): array {
    $id=aeriq_campaign($a);if (!$id) throw new AeriqError('Tu cuenta no tiene campaña asignada.','forbidden');
    // T80: cada valor fuera de rango tiene su propio mensaje, para que la persona sepa qué corregir.
    foreach (['medium'=>'moderado','high'=>'alto'] as $k=>$label) {
        $v=$d[$k]??null;
        if (!is_numeric($v) || (float)$v<0 || (float)$v>500) throw new AeriqError("El umbral $label debe estar entre 0 y 500 ppb.",'invalid_input',$k);
    }
    $mid=(float)$d['medium'];$high=(float)$d['high'];
    if ($high<=$mid) throw new AeriqError('El umbral alto debe superar al moderado.','invalid_input','high');
    // T61: el radio admite hasta 100 m.
    $r=$d['radius']??30;
    if (!is_numeric($r) || (int)$r!=(float)$r || (int)$r<20 || (int)$r>100) throw new AeriqError('La distancia de interpolación debe estar entre 20 y 100 m.','invalid_input','radius');
    $radius=(int)$r;$public=aeriq_bool($d['public']??false);
    AeriqRepository::begin();
    try {
        AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_CAMPAIGN_SETTINGS_1,[$public,$radius,$id,aeriq_org($a)]);
        AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_CAMPAIGN_SETTINGS_2,[$id,$mid,$high]);
        AeriqRepository::commit();
    } catch (Throwable $e) {AeriqRepository::rollback();throw $e;}
    return ['ok'=>true,'id'=>$id,'message'=>'Ajustes de la campaña guardados.'];
}
// ----------------------------------------------------------------
//
// # effects: lee la base de datos
// org: Z, name: Text --> aeriq_zone() --> Z
//
// ----------------------------------------------------------------
function aeriq_zone(int $org,string $name): int {
    AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_ZONE_1,[$org,$name]);
    return (int)AeriqRepository::one(AeriqQueryCatalog::Q_AERIQ_ZONE_2,[$org,$name])['id'];
}

// ================================================================
// BLOQUE · Flota de sensores y asignaciones
// Este bloque: registrar sensores y asignarlos a un operador; cambiar de operador cierra la asignación
// anterior.
// ================================================================
// ----------------------------------------------------------------
//
// # effects: lee la base de datos
// a: Acceso, d: Datos --> aeriq_device_save() --> Datos | Error{ msg: Text }
//
// ----------------------------------------------------------------
function aeriq_device_save(array $a,array $d): array {
    $org=aeriq_org($a);$id=isset($d['id'])?aeriq_int($d['id']):null;$scope=aeriq_campaign($a);
    if (!$scope) throw new AeriqError('Solo el admin de una campaña registra AERIQ.','forbidden');
    if ($id && !AeriqRepository::deviceBelongsToCampaign($id,$org,$scope)) throw new AeriqError('El AERIQ no pertenece a tu campaña.','not_found');
    $mac=strtoupper(aeriq_text($d['address']??'',17));if (!preg_match('/^([0-9A-F]{2}:){5}[0-9A-F]{2}$/D',$mac)) throw new AeriqError('Dirección BLE no válida.');
    // La campaña es siempre la del admin; el AERIQ se asigna a un operador de esa campaña.
    if (empty($d['worker'])) throw new AeriqError('Asigna el AERIQ a un operador de tu campaña.','invalid_input','worker');
    $worker=aeriq_int($d['worker']);$campaign=$scope;
    if (!AeriqRepository::workerEligibleForCampaign($worker,$org,$scope)) throw new AeriqError('Ese operador no es de tu campaña.','forbidden');
    $active=aeriq_bool($d['active']??true);
    if (!$id && !$active) throw new AeriqError('Un AERIQ nuevo se registra activo.');$simulated=aeriq_bool($d['simulated']??false);$name=aeriq_text($d['name']??'',160);
    AeriqRepository::begin();
    try {
        if ($id) {
            $previous=AeriqRepository::one(AeriqQueryCatalog::Q_AERIQ_DEVICE_SAVE_5,[$id,$org]);
            if (!$previous) throw new AeriqError('Dispositivo no disponible en tu organización.','not_found');
            AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_DEVICE_SAVE_6,[$name,$mac,$active,$simulated,$id]);
        } else {AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_DEVICE_SAVE_7,[$org,$name,$mac,$active,$simulated]);$id=(int)AeriqRepository::lastInsertId();}
        $old=AeriqRepository::one(AeriqQueryCatalog::Q_AERIQ_DEVICE_SAVE_8,[$id]);
        $same=$old && $active && $worker && (int)$old['trabajador_id']===$worker && (int)$old['campana_id']===$campaign;
        if (!$same) {
            AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_DEVICE_SAVE_9,[$id]);
            if ($active && $worker) {
                // Un AERIQ por operador: si ya llevaba otro, ese queda libre.
                AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_DEVICE_SAVE_10,[$worker]);
                AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_DEVICE_SAVE_11,[$org,$id,$worker,$campaign]);
            }
        }
        AeriqRepository::commit();return ['ok'=>true,'id'=>$id];
    } catch (Throwable $e) {AeriqRepository::rollback();throw $e;}
}
// ----------------------------------------------------------------
//
// # effects: escribe en la base de datos
// a: Acceso, d: Datos --> aeriq_device_delete() --> Datos | Error{ msg: Text }
//
// Un sensor sin mediciones reales se borra con sus asignaciones y lecturas simuladas. Si tiene mediciones
// reales, no se pierden: el sensor se da de baja y se cierra su asignación.
//
// ----------------------------------------------------------------
function aeriq_device_delete(array $a,array $d): array {
    $org=aeriq_org($a);$id=aeriq_int($d['id']??null);$scope=aeriq_campaign($a);
    if (!$scope) throw new AeriqError('Solo el admin de una campaña gestiona sus AERIQ.','forbidden');
    if (!AeriqRepository::deviceBelongsToCampaign($id,$org,$scope)) throw new AeriqError('El AERIQ no pertenece a tu campaña.','not_found');
    AeriqRepository::begin();
    try {
        if (!AeriqRepository::one(AeriqQueryCatalog::Q_AERIQ_DEVICE_SAVE_5,[$id,$org])) throw new AeriqError('Dispositivo no disponible en tu organización.','not_found');
        $real=(int)AeriqRepository::one(AeriqQueryCatalog::Q_AERIQ_DEVICE_DELETE_1,[$id])['reales'];
        if ($real>0) {
            AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_DEVICE_DELETE_6,[$id]);
            AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_DEVICE_SAVE_9,[$id]);
        } else {
            AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_DEVICE_DELETE_2,[$id]);
            AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_DEVICE_DELETE_3,[$id]);
            AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_DEVICE_DELETE_4,[$id]);
            AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_DEVICE_DELETE_5,[$id,$org]);
        }
        AeriqRepository::commit();
    } catch (Throwable $e) {AeriqRepository::rollback();throw $e;}
    if ($real>0) return ['ok'=>true,'deleted'=>false,'message'=>($real===1?'Tiene 1 medición real':'Tiene '.$real.' mediciones reales').': para no perderlas se ha dado de baja en vez de borrarse.'];
    return ['ok'=>true,'deleted'=>true,'message'=>'Sensor eliminado.'];
}

// ----------------------------------------------------------------
//
// # effects: escribe en la base de datos
// a: Acceso --> aeriq_assignments() --> Datos
//
// ----------------------------------------------------------------
function aeriq_assignments(array $a): array {
    // Rangos de ozono y temperatura (HU35): la app los comprueba antes de enviar; el servidor vuelve a hacerlo.
    return AeriqRepository::assignments(aeriq_org($a),(int)$a['usuario_id']);
}

// ================================================================
// BLOQUE · Ingesta de lecturas desde Android
// Este bloque: única vía de escritura de mediciones: idempotente por eventId, valida rango y unidad de
// cada magnitud y guarda las descartadas con su motivo.
// ================================================================
// ----------------------------------------------------------------
//
// v: Datos --> aeriq_capture_time() --> Text | Error{ msg: Text }
//
// ----------------------------------------------------------------
function aeriq_capture_time(mixed $v): string {
    $text=aeriq_text($v,30);if (!preg_match('/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.\d{3})?Z$/D',$text)) throw new AeriqError('Fecha de captura UTC no válida.');
    $time=new DateTimeImmutable($text);
    if ($time->format(str_contains($text,'.')?'Y-m-d\TH:i:s.v\Z':'Y-m-d\TH:i:s\Z')!==$text) throw new AeriqError('Fecha de captura inexistente.');
    if ($time->getTimestamp()>time()+300 || $time->getTimestamp()<time()-86400*30) throw new AeriqError('Fecha de captura fuera de rango.');
    return $time->setTimezone(new DateTimeZone('UTC'))->format('Y-m-d H:i:s.v');
}
// ----------------------------------------------------------------
//
// # effects: lee la base de datos
// a: Acceso, d: Datos --> aeriq_ingest() --> Datos | Error{ msg: Text }
//
// ----------------------------------------------------------------
function aeriq_ingest(array $a,array $d): array {
    $device=aeriq_int($d['deviceId']??null);$campaign=aeriq_int($d['campaignId']??null);$event=aeriq_text($d['eventId']??'',36);
    if (!preg_match('/^[a-f0-9]{8}-(?:[a-f0-9]{4}-){3}[a-f0-9]{12}$/Di',$event)) throw new AeriqError('Identificador de lectura no válido.');
    $type=aeriq_int($d['type']??null);
    // La magnitud debe existir y ser una de las que mide el modelo de ese AERIQ.
    $magnitude=AeriqRepository::one(AeriqQueryCatalog::Q_AERIQ_INGEST_1,[$type,$device]);
    if (!$magnitude) throw new AeriqError('Magnitud no admitida.');
    if (isset($d['unit']) && $d['unit']!==$magnitude['unidad']) throw new AeriqError('La unidad no corresponde a esta magnitud.');
    // Solo se rechaza lo que no puede venir del anuncio BLE (uint16/int16). Fuera del rango de la magnitud
    // la lectura se guarda como no válida (HU35): queda constancia, pero no entra en mapas ni informes.
    $value=aeriq_number($d['value']??null,-32768,65535);
    $captured=aeriq_capture_time($d['capturedAt']??'');$count=aeriq_int($d['counter']??null,0,255);$rssi=aeriq_int($d['rssi']??null,-127,20);
    $lat=$lon=$accuracy=null;
    if (isset($d['latitude']) || isset($d['longitude']) || isset($d['accuracy'])) {
        $lat=aeriq_number($d['latitude']??null,-90,90);$lon=aeriq_number($d['longitude']??null,-180,180);$accuracy=aeriq_number($d['accuracy']??null,0,10000);
    }
    AeriqRepository::begin();
    try {
        $sensor=AeriqRepository::one(AeriqQueryCatalog::Q_AERIQ_INGEST_2,[$device,aeriq_org($a),(int)$a['usuario_id']]);
        if (!$sensor || !(int)$sensor['activo'] || !(int)$sensor['campana_activa']) throw new AeriqError('AERIQ o campaña no asignados o inactivos.','forbidden');
        if ((int)$sensor['campana_id']!==$campaign || (isset($d['assignmentId']) && (int)$d['assignmentId']!==(int)$sensor['asignacion_id'])) throw new AeriqError('La asignación ha cambiado. Actualiza tus asignaciones.','conflict');
        if (strtoupper((string)($d['address']??''))!==$sensor['direccion_ble']) throw new AeriqError('El anuncio no corresponde al AERIQ asignado.','forbidden');
        $date=substr($captured,0,10);if ($date<$sensor['inicio'] || $date>$sensor['fin'] || $captured<$sensor['iniciada_en']) throw new AeriqError('Lectura fuera de las fechas de la asignación/campaña.');
        $old=AeriqRepository::one(AeriqQueryCatalog::Q_AERIQ_INGEST_3,[$event]);
        if ($old) {
            if ((int)$old['dispositivo_id']!==$device || (int)$old['trabajador_id']!==(int)$a['usuario_id'] || (int)$old['campana_id']!==$campaign || (int)$old['magnitud_id']!==$type || (float)$old['valor']!==$value || $old['capturada_en']!==$captured || ($old['latitud']===null?null:(float)$old['latitud'])!==$lat || ($old['longitud']===null?null:(float)$old['longitud'])!==$lon || ($old['precision_m']===null?null:(float)$old['precision_m'])!==$accuracy || (int)$old['contador']!==$count || (int)$old['rssi']!==$rssi) throw new AeriqError('La clave de lectura ya identifica otros datos.','conflict');
            AeriqRepository::commit();return ['ok'=>true,'duplicate'=>true,'id'=>(int)$old['id'],'eventId'=>$event,'valid'=>(bool)(int)$old['valida'],'reason'=>$old['motivo_descarte']];
        }
        $reason=aeriq_discard_reason($magnitude,(int)$sensor['asignacion_id'],$type,$value,$captured);
        AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_INGEST_4,[$event,(int)$sensor['asignacion_id'],$type,$value,$captured,$lat,$lon,$accuracy,$count,$rssi,(int)$sensor['simulado'],$reason===null?1:0,$reason]);
        $id=(int)AeriqRepository::lastInsertId();AeriqRepository::commit();return ['ok'=>true,'duplicate'=>false,'id'=>$id,'eventId'=>$event,'valid'=>$reason===null,'reason'=>$reason];
    } catch (Throwable $e) {AeriqRepository::rollback();throw $e;}
}

/**
 * Motivo para descartar una lectura (HU35), o null si es válida.
 * - 'fuera_de_rango': fuera de [valor_minimo, valor_maximo] de su magnitud.
 * - 'anomala': se aleja más de salto_maximo de la media de las 5 lecturas anteriores de la misma asignación y
 *   magnitud (de los 10 minutos previos, al menos 3). La media incluye las anómalas pero no las fuera de rango:
 *   un pico suelto se descarta, pero si el nivel cambia de verdad, la media lo alcanza en dos o tres lecturas.
 * Los límites están en la tabla magnitudes: se ajustan sin tocar código.
 */
// ----------------------------------------------------------------
//
// # effects: lee la base de datos
// magnitude: Datos, assignment: Z, type: Z, value: R, captured: Text --> aeriq_discard_reason() --> None | Text
//
// ----------------------------------------------------------------
function aeriq_discard_reason(array $magnitude,int $assignment,int $type,float $value,string $captured): ?string {
    if ($value<(float)$magnitude['valor_minimo'] || $value>(float)$magnitude['valor_maximo']) return 'fuera_de_rango';
    if ($magnitude['salto_maximo']===null) return null;
    $since=(new DateTimeImmutable($captured,new DateTimeZone('UTC')))->modify('-10 minutes')->format('Y-m-d H:i:s.v');
    $previous=AeriqRepository::rows(AeriqQueryCatalog::Q_AERIQ_DISCARD_REASON_1,[$assignment,$type,$captured,$since]);
    if (count($previous)<3) return null;
    $mean=array_sum(array_map(fn($r)=>(float)$r['valor'],$previous))/count($previous);
    return abs($value-$mean)>(float)$magnitude['salto_maximo']?'anomala':null;
}

// ================================================================
// BLOQUE · Panel, lecturas e informes
// Este bloque: datos del panel de la organización y de los informes, siempre filtrados por la
// organización y los permisos del acceso.
// ================================================================
// ----------------------------------------------------------------
//
// # effects: lee la base de datos
// a: Acceso --> aeriq_worker_history() --> [ Fila ]
//
// ----------------------------------------------------------------
function aeriq_worker_history(array $a): array {
    return AeriqRepository::workerHistory(aeriq_org($a),(int)$a['usuario_id']);
}

// ----------------------------------------------------------------
//
// # effects: lee la base de datos
// a: Acceso --> aeriq_dashboard() --> Datos
//
// ----------------------------------------------------------------
function aeriq_dashboard(array $a): array {
    $org=aeriq_org($a);$scope=aeriq_campaign($a);
    return AeriqRepository::dashboard($org,$scope);
}
// ----------------------------------------------------------------
//
// access: Acceso, action: Text, filters: FiltrosPanel --> aeriq_consultar_panel() --> Datos | Error{ msg: Text }
//
// Resuelve las consultas de solo lectura del panel mediante las reglas de dominio.
//
// ----------------------------------------------------------------
function aeriq_consultar_panel(array $access,string $action,array $filters=[]): array {
    return match ($action) {
        'resumen' => aeriq_dashboard($access),
        'lecturas' => !empty($filters['export'])
            ? ['readings'=>aeriq_readings($access,$filters)]
            : ['readings'=>aeriq_readings($access,$filters),'discarded'=>aeriq_discarded($access,$filters)],
        'solicitudes' => aeriq_requests(),
        default => throw new AeriqError('Consulta de panel no disponible.','not_found'),
    };
}

// ----------------------------------------------------------------
//
// # effects: lee la base de datos
// a: Acceso, filters: FiltrosPanel --> aeriq_readings() --> [ Fila ] | Error{ msg: Text }
//
// ----------------------------------------------------------------
function aeriq_readings(array $a,array $filters): array {
    [$where,$params]=aeriq_readings_filter($a,$filters);
    $rows=AeriqRepository::reportRows($where,$params);
    if (count($rows)>10000) throw new AeriqError('Demasiados registros. Reduce el intervalo o selecciona campaña/dispositivo; no se exportarán datos incompletos.','too_large');
    return $rows;
}
// ----------------------------------------------------------------
//
// # effects: lee la base de datos
// a: Acceso, filters: FiltrosPanel --> aeriq_discarded() --> Datos
//
// ----------------------------------------------------------------
function aeriq_discarded(array $a,array $filters): array {
    [$where,$params]=aeriq_readings_filter($a,$filters);
    return AeriqRepository::reportRows($where,$params,true);
}
// ----------------------------------------------------------------
//
// # effects: lee la base de datos
// aeriq_health() --> B
//
// Comprueba que la conexión al esquema AERIQ responde.
//
// ----------------------------------------------------------------
function aeriq_health(): bool {
    AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_HEALTH_1);
    return true;
}
// ----------------------------------------------------------------
//
// # effects: lee la base de datos
// aeriq_magnitudes() --> Datos
//
// Devuelve el catálogo de magnitudes en orden estable.
//
// ----------------------------------------------------------------
function aeriq_magnitudes(): array {
    return AeriqRepository::rows(AeriqQueryCatalog::Q_AERIQ_MAGNITUDES_1);
}
// ----------------------------------------------------------------
//
// # effects: lee la base de datos
// access: Acceso --> aeriq_devices() --> [ Fila ]
//
// Lista los dispositivos de la organización autorizada.
//
// ----------------------------------------------------------------
function aeriq_devices(array $access): array {
    return AeriqRepository::rows(AeriqQueryCatalog::Q_AERIQ_DEVICES_1,[aeriq_org($access)]);
}
// ----------------------------------------------------------------
//
// # effects: escribe en la base de datos
// a: Acceso, filters: FiltrosPanel --> aeriq_readings_filter() --> [ Fila ] | Error{ msg: Text }
//
// ----------------------------------------------------------------
function aeriq_readings_filter(array $a,array $filters): array {
    $type=$filters['type']??14;
    if ($type!=='all') {
        $type=aeriq_int($type);
        if (!in_array($type,[12,14],true)) throw new AeriqError('Magnitud no admitida.');
    }
    if (!empty($filters['from']) && !empty($filters['to']) && $filters['from']>$filters['to']) throw new AeriqError('El intervalo de fechas está invertido.');
    $criteria=['organizationId'=>aeriq_org($a),'campaignScope'=>aeriq_campaign($a),'type'=>$type,
        'campaign'=>!empty($filters['campaign'])?aeriq_int($filters['campaign']):null,
        'device'=>!empty($filters['device'])?aeriq_int($filters['device']):null,
        'devices'=>[],'zone'=>!empty($filters['zone'])?aeriq_text($filters['zone']):null,'from'=>null,'to'=>null];
    if (!empty($filters['devices'])) {
        $criteria['devices']=array_values(array_unique(array_map(fn($v)=>aeriq_int($v),explode(',',(string)$filters['devices']))));
        if (count($criteria['devices'])>100) throw new AeriqError('Selecciona como máximo 100 dispositivos.');
    }
    foreach (['from','to'] as $key) {
        if (!empty($filters[$key])) {
            $date=aeriq_text($filters[$key],10);$v=DateTimeImmutable::createFromFormat('!Y-m-d',$date);
            if (!$v || $v->format('Y-m-d')!==$date) throw new AeriqError('Filtro de fecha no válido.');
            $criteria[$key]=$date;
        }
    }
    return AeriqRepository::readingFilters($criteria);
}

// ================================================================
// BLOQUE · Mapa de ozono
// Este bloque: mediciones del mapa: público (solo campañas publicadas) o de la organización, con una
// lectura por celda de 2,5 m.
// ================================================================
// ----------------------------------------------------------------
//
// access: None | Acceso, scope: Text, source: Text, hours: N
//     -->
//         aeriq_consultar_mapa()
//     <--
// ResultadoMapa | Error{ msg: Text }
//
// Consulta el mapa público o el mapa autorizado de una organización.
//
// ----------------------------------------------------------------
function aeriq_consultar_mapa(?array $access,string $scope,string $source,int $hours,string $magnitude='ozono'): array {
    if (!in_array($scope,['publico','organizacion','propio'],true)) throw new AeriqError('Ámbito del mapa no válido.');
    if (!in_array($source,['real','simulated','simulada'],true)) throw new AeriqError('Procedencia del mapa no válida.');
    if (!in_array($hours,[0,24,168],true)) throw new AeriqError('Periodo del mapa no válido.');
    $query=['mode'=>$source==='simulada'?'simulated':$source,'hours'=>$hours,'magnitude'=>$magnitude];
    if ($scope==='publico') return aeriq_map_data(null,$query);
    if ($access===null) throw new AeriqError('Inicia sesión para consultar este mapa.','unauthenticated');
    return aeriq_map_data($access,$query);
}
// ----------------------------------------------------------------
//
// value: Datos --> aeriq_map_hours() --> N | Error{ msg: Text }
//
// Valida y convierte los periodos admitidos por el mapa público.
//
// ----------------------------------------------------------------
function aeriq_map_hours(mixed $value): int {
    $hours=aeriq_int($value,0,168);
    if (!in_array($hours,[0,24,168],true)) throw new AeriqError('Periodo del mapa no válido.');
    return $hours;
}
// ----------------------------------------------------------------
//
// query: Consulta --> aeriq_public_map() --> ResultadoMapa
//
// ----------------------------------------------------------------
function aeriq_public_map(array $query): array {
    return aeriq_consultar_mapa(null,'publico',(string)($query['mode']??'real'),aeriq_map_hours($query['hours']??24),aeriq_map_magnitude($query['magnitude']??'ozono'));
}
// ----------------------------------------------------------------
//
// value: Datos --> aeriq_map_magnitude() --> Text | Error{ msg: Text }
//
// T69: el mapa muestra ozono (por defecto) o la temperatura del sensor.
//
// ----------------------------------------------------------------
function aeriq_map_magnitude(mixed $value): string {
    $magnitude=is_string($value)?$value:'';
    if (!isset(AERIQ_MAPA_MAGNITUDES[$magnitude])) throw new AeriqError('Magnitud del mapa no válida: elige ozono o temperatura.');
    return $magnitude;
}
// Magnitudes del mapa y su id en la tabla magnitudes.
const AERIQ_MAPA_MAGNITUDES=['ozono'=>14,'temperatura'=>12];
// ----------------------------------------------------------------
//
// # effects: lee la base de datos
// access: None | Acceso, query: Consulta --> aeriq_map_data() --> ResultadoMapa | Error{ msg: Text }
//
// ----------------------------------------------------------------
function aeriq_map_data(?array $access,array $query): array {
    $mode=$query['mode']??'real';if (!in_array($mode,['real','simulated'],true)) throw new AeriqError('Selecciona datos reales o simulados.');
    $hours=aeriq_int($query['hours']??24,0,168);if(!in_array($hours,[0,24,168],true))throw new AeriqError('Periodo no válido.');
    $magnitude=aeriq_map_magnitude($query['magnitude']??'ozono');$temperature=$magnitude==='temperatura';
    $authorization=[];
    if ($access) {
        $authorization=['organizationId'=>aeriq_org($access),'campaignId'=>aeriq_campaign($access)];
        if (!aeriq_can($access,'informes.ver')) $authorization['workerId']=(int)$access['usuario_id'];
    }
    // Solo el mapa de la organización identifica el AERIQ (para dibujar su ruta); el público no lo expone.
    $rows=AeriqRepository::mapMeasurements($mode,$hours,$authorization,(bool)$access,AERIQ_MAPA_MAX+1,AERIQ_MAPA_MAGNITUDES[$magnitude]);
    $truncated=count($rows)>AERIQ_MAPA_MAX;$rows=array_slice($rows,0,AERIQ_MAPA_MAX);
    foreach ($rows as &$r) {unset($r['celda_orden']);foreach (['valor','latitud','longitud','umbral_medio','umbral_alto'] as $k)$r[$k]=(float)$r[$k];$r['simulado']=(bool)$r['simulado'];$r['radio_m']=(int)$r['radio_m'];if($access)$r['dispositivo_id']=(int)$r['dispositivo_id'];
        // T69: la temperatura no tiene umbrales de calidad del aire; se envía sin ellos para no darle nivel de ozono.
        if ($temperature) {$r['umbral_medio']=null;$r['umbral_alto']=null;}
        $r['magnitud']=$magnitude;}
    unset($r);return ['measurements'=>$rows,'truncated'=>$truncated,'mode'=>$mode,'hours'=>$hours,'magnitude'=>$magnitude];
}
const AERIQ_MAPA_MAX=10000;
const AERIQ_PROVINCIAS=['A Coruña','Álava','Albacete','Alicante','Almería','Asturias','Ávila','Badajoz','Barcelona','Bizkaia','Burgos','Cáceres','Cádiz','Cantabria','Castellón','Ceuta','Ciudad Real','Córdoba','Cuenca','Gipuzkoa','Girona','Granada','Guadalajara','Huelva','Huesca','Illes Balears','Jaén','La Rioja','Las Palmas','León','Lleida','Lugo','Madrid','Málaga','Melilla','Murcia','Navarra','Ourense','Palencia','Pontevedra','Salamanca','Santa Cruz de Tenerife','Segovia','Sevilla','Soria','Tarragona','Teruel','Toledo','Valencia','Valladolid','Zamora','Zaragoza'];
const AERIQ_COMMERCIAL_EMAIL_DEFAULT='codigonorte.aeriq@gmail.com';
// Lo que se le dice al solicitante en la respuesta y en el correo de acuse: el precio no se fija al enviar.
const AERIQ_PRESUPUESTO_AVISO='Código Norte revisará las necesidades del estudio (zona, duración y lo que nos cuentas) y después te enviará el presupuesto definitivo. Enviar la solicitud no te compromete a nada.';
const AERIQ_DURACIONES=['1 semana','1 mes','Más de 1 mes','No lo sé'];

// ================================================================
// BLOQUE · Solicitudes de presupuesto (formulario público)
// Este bloque: valida y guarda las solicitudes que llegan desde la web sin cuenta y avisa por correo.
// ================================================================
// ----------------------------------------------------------------
//
// d: Datos, key: Text, max: Z, message: Text, optional: B --> aeriq_field_text() --> Text | Error{ msg: Text }
//
// ----------------------------------------------------------------
function aeriq_field_text(array $d,string $key,int $max,string $message,bool $optional=false): string {
    $v=$d[$key]??'';
    if (!is_string($v)) throw new AeriqError($message,'invalid_input',$key);
    $v=trim($v);$length=function_exists('mb_strlen')?mb_strlen($v,'UTF-8'):strlen($v);
    if ((!$optional && $v==='') || $length>$max) throw new AeriqError($message,'invalid_input',$key);
    return $v;
}
// ----------------------------------------------------------------
//
// # effects: escribe en la base de datos, envía correo, escribe en el registro de errores
// d: Datos --> aeriq_request() --> Datos | Error{ msg: Text }
//
// ----------------------------------------------------------------
function aeriq_request(array $d): array {
    // Campo trampa: una persona no lo ve; si llega relleno es un bot. Se responde igual para no darle pistas.
    if (is_string($d['website']??null) && trim($d['website'])!=='') return ['ok'=>true,'id'=>0,'message'=>'Solicitud registrada.'];
    $service=AeriqRepository::one(AeriqQueryCatalog::Q_AERIQ_REQUEST_1,[is_string($d['interest']??null)?$d['interest']:'']);
    if (!$service) throw new AeriqError('Elige qué te interesa.','invalid_input','interest');
    $org=AeriqRepository::one(AeriqQueryCatalog::Q_AERIQ_REQUEST_2,[is_string($d['orgType']??null)?$d['orgType']:'']);
    if (!$org) throw new AeriqError('Elige el tipo de organización.','invalid_input','orgType');
    $entity=aeriq_field_text($d,'entity',180,'Escribe el nombre de la organización.');
    $contact=aeriq_field_text($d,'contact',160,'Escribe el nombre de la persona de contacto.');
    $email=strtolower(aeriq_field_text($d,'email',254,'Escribe un correo electrónico válido.'));
    if (!filter_var($email,FILTER_VALIDATE_EMAIL)) throw new AeriqError('Escribe un correo electrónico válido.','invalid_input','email');
    $phone=aeriq_field_text($d,'phone',9,'El teléfono debe tener 9 cifras y empezar por 6, 7, 8 o 9.',true);
    if ($phone!=='' && !preg_match('/^[6789][0-9]{8}$/',$phone)) throw new AeriqError('El teléfono debe tener 9 cifras y empezar por 6, 7, 8 o 9.','invalid_input','phone');
    $municipality=aeriq_field_text($d,'municipality',120,'Escribe el municipio.');
    $province=is_string($d['province']??null)?$d['province']:'';
    if (!in_array($province,AERIQ_PROVINCIAS,true)) throw new AeriqError('Elige una provincia.','invalid_input','province');
    // T78: la zona y los objetivos solo son obligatorios en los estudios (servicios que miden superficie); en un kit
    // el formulario ya no los pide, pero si llegan se guardan igual.
    $study=(bool)(int)$service['mide_superficie'];
    $zone=aeriq_field_text($d,'zone',200,'Describe la zona o las instalaciones que quieres medir.',!$study);
    $codes=$d['objectives']??[];
    if (!is_array($codes) || count($codes)>20) throw new AeriqError('Marca al menos un objetivo de la medición.','invalid_input','objectives');
    $codes=array_values(array_unique(array_filter($codes,'is_string')));
    $objectives=$codes?AeriqRepository::objectivesByCode($codes):[];
    if (count($objectives)!==count($codes) || ($study && !$codes)) throw new AeriqError('Marca al menos un objetivo de la medición.','invalid_input','objectives');
    // Resultados o informes que espera recibir: opcional (ninguno, uno o varios), siempre del catálogo.
    $wanted=$d['results']??[];
    if (!is_array($wanted) || count($wanted)>20) throw new AeriqError('Elige los resultados de la lista.','invalid_input','results');
    $wanted=array_values(array_unique(array_filter($wanted,'is_string')));
    $results=AeriqRepository::resultsByCode($wanted);
    if (count($results)!==count($wanted)) throw new AeriqError('Elige los resultados de la lista.','invalid_input','results');
    $needs=aeriq_field_text($d,'needs',6000,'Cuéntanos qué necesitas (máximo 6000 caracteres).');
    if (($d['consent']??false)!==true) throw new AeriqError('Debes autorizar el tratamiento de los datos para gestionar la solicitud.','invalid_input','consent');
    // Superficie, duración e inicio solo se piden en los servicios que se presupuestan por zona (estudios).
    $surface=null;$duration='';$start=null;
    if ((int)$service['mide_superficie']) {
        $raw=$d['surface']??null;
        if ($raw!==null && $raw!=='') {
            if (!is_numeric($raw) || !is_finite((float)$raw) || (float)$raw<=0 || (float)$raw>1e12) throw new AeriqError('La superficie debe ser un número mayor que 0. Si no la sabes, déjala vacía.','invalid_input','surface');
            $surface=(float)$raw;
        }
        $duration=is_string($d['duration']??null)?$d['duration']:'';
        if (!in_array($duration,AERIQ_DURACIONES,true)) throw new AeriqError('Elige la duración del estudio.','invalid_input','duration');
        $month=$d['startMonth']??null;
        if ($month!==null && $month!=='') {
            $m=is_string($month)?DateTimeImmutable::createFromFormat('!Y-m',$month,new DateTimeZone('UTC')):false;
            if (!$m || $m->format('Y-m')!==$month || $month<gmdate('Y-m')) throw new AeriqError('Elige un mes de inicio a partir del actual.','invalid_input','startMonth');
            $start=$m->format('Y-m-d');
        }
    }
    AeriqRepository::begin();
    try {
        // Toda solicitud nace en el primer estado del catálogo y queda registrada en el historial.
        AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_REQUEST_7,[(int)$service['id'],(int)$org['id'],$entity,$contact,$email,$phone,$municipality,$province,$zone,$surface,$duration,$start,$needs]);$id=(int)AeriqRepository::lastInsertId();
        foreach ($objectives as $o) AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_REQUEST_8,[$id,(int)$o['id']]);
        foreach ($results as $r) AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_REQUEST_10,[$id,(int)$r['id']]);
        AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_REQUEST_9,[$id]);
        AeriqRepository::commit();
    } catch (Throwable $e) {AeriqRepository::rollback();throw $e;}
    $service=$service['nombre'];
    // El registro es la fuente de verdad: un fallo del aviso no invalida la solicitud.
    // AERIQ_COMMERCIAL_EMAIL (variable de entorno) sustituye al buzón por defecto de Código Norte.
    $notify=getenv('AERIQ_COMMERCIAL_EMAIL')?:AERIQ_COMMERCIAL_EMAIL_DEFAULT;
    if (filter_var($notify,FILTER_VALIDATE_EMAIL)) {
        // Mismo estilo que el resto de correos de AERIQ (cabecera verde, ficha y botón al panel).
        $info=['Número de solicitud'=>'#'.$id,'Servicio'=>$service,'Tipo de organización'=>$org['nombre'],'Organización'=>$entity,
            'Contacto'=>$contact,'Correo'=>$email,'Teléfono'=>$phone!==''?$phone:'—','Lugar'=>$municipality.' ('.$province.')','Zona'=>$zone,
            'Objetivos'=>implode(', ',array_column($objectives,'nombre')),'Resultados solicitados'=>$results?implode(', ',array_column($results,'nombre')):'—'];
        if ($surface!==null) $info['Superficie']=rtrim(rtrim(number_format($surface,2,',','.'),'0'),',').' m²';
        if ($duration!=='') $info['Duración']=$duration;
        if ($start!==null) $info['Inicio deseado']=substr($start,0,7);
        $info['Lo que necesita']=$needs;
        $mail=aeriq_mail_compose('Nueva solicitud de presupuesto',[
            ['p',$entity.' ha enviado una solicitud desde el formulario de AERIQ.'],
            ['facts',$info],
            ['button','Abrir en el panel',aeriq_public_url('portal.html#requests')],
            ['note','Puedes contestar desde el panel (queda guardado en la ficha) o respondiendo a este correo, que irá directamente a '.$contact.'.'],
        ],'Solicitud #'.$id.' · '.$entity);
        try { aeriq_mail($notify,'AERIQ · Nueva solicitud #'.$id.' · '.$entity,$mail['text'],$email,$mail['html']); }
        catch (Throwable $e) { error_log('AERIQ: solicitud registrada; aviso comercial no entregado.'); }
    }
    // T36: acuse al solicitante con el número y el resumen de lo que ha pedido. Si falla, la solicitud sigue guardada.
    $facts=['Número de solicitud'=>'#'.$id,'Servicio'=>$service,'Organización'=>$entity.' ('.$org['nombre'].')','Contacto'=>$contact,
        'Teléfono'=>$phone,'Lugar'=>$municipality.' ('.$province.')','Zona'=>$zone,'Objetivos'=>implode(', ',array_column($objectives,'nombre'))];
    if ($results) $facts['Resultados solicitados']=implode(', ',array_column($results,'nombre'));
    if ($surface!==null) $facts['Superficie']=rtrim(rtrim(number_format($surface,2,',','.'),'0'),',').' m²';
    if ($duration!=='') $facts['Duración']=$duration;
    if ($start!==null) $facts['Inicio deseado']=substr($start,0,7);
    $facts['Lo que necesitas']=mb_strlen($needs)>600?mb_substr($needs,0,600).'…':$needs;
    $sent=true;
    try {
        $mail=aeriq_mail_compose('Hemos recibido tu solicitud',[
            ['p',"Hola, $contact:"],
            ['p','Gracias por contactar con Código Norte. Tu solicitud ha llegado correctamente y la revisaremos en los próximos días laborables. Te escribiremos a este correo cada vez que cambie de estado.'],
            ['facts',$facts],
            ['p',AERIQ_PRESUPUESTO_AVISO],
            ['button','Ver mi solicitud',aeriq_request_link($id)],
            ['note','Guarda el número de solicitud. Si quieres añadir algo, responde a este correo: lo verá el equipo en la conversación de tu solicitud.'],
        ],'Solicitud #'.$id.' recibida');
        aeriq_mail($email,'AERIQ · Hemos recibido tu solicitud #'.$id,$mail['text'],(getenv('AERIQ_COMMERCIAL_EMAIL')?:AERIQ_COMMERCIAL_EMAIL_DEFAULT),$mail['html']);
    } catch (Throwable $e) { $sent=false;error_log('AERIQ: solicitud registrada; confirmación al solicitante no entregada.'); }
    return ['ok'=>true,'id'=>$id,'mailed'=>$sent,'message'=>'Solicitud registrada. '.($sent?'Te hemos enviado un correo de confirmación. ':'').AERIQ_PRESUPUESTO_AVISO];
}
// ----------------------------------------------------------------
//
// data: Datos --> aeriq_enviar_solicitud() --> Datos
//
// Valida y registra una solicitud pública con sus objetivos e historial.
//
// ----------------------------------------------------------------
function aeriq_enviar_solicitud(array $data): array { return aeriq_request($data); }

// ----------------------------------------------------------------
//
// # effects: lee la base de datos
// aeriq_request_catalogs() --> [ Fila ]
//
// ----------------------------------------------------------------
function aeriq_request_catalogs(): array {
    $services=AeriqRepository::rows(AeriqQueryCatalog::Q_AERIQ_REQUEST_CATALOGS_1);
    foreach ($services as &$r) $r['mide_superficie']=(bool)(int)$r['mide_superficie'];
    unset($r);
    return ['services'=>$services,
        'orgTypes'=>AeriqRepository::rows(AeriqQueryCatalog::Q_AERIQ_REQUEST_CATALOGS_2),
        'objectives'=>AeriqRepository::rows(AeriqQueryCatalog::Q_AERIQ_REQUEST_CATALOGS_3),
        'results'=>AeriqRepository::rows(AeriqQueryCatalog::Q_AERIQ_REQUEST_CATALOGS_4),
        'provinces'=>AERIQ_PROVINCIAS,'durations'=>AERIQ_DURACIONES];
}
// ----------------------------------------------------------------
//
// aeriq_consultar_servicios() --> Datos
//
// Presenta los catálogos activos usados por el formulario público.
//
// ----------------------------------------------------------------
function aeriq_consultar_servicios(): array { return aeriq_request_catalogs(); }

// ================================================================
// BLOQUE · Gestión de solicitudes en el panel
// Este bloque: lista, estados y respuestas del admin principal a las solicitudes recibidas.
// ================================================================
// ----------------------------------------------------------------
//
// # effects: lee la base de datos, escribe en el registro de errores
// aeriq_requests() --> [ Fila ]
//
// ----------------------------------------------------------------
function aeriq_requests(): array {
    // Antes de enseñar la bandeja, se recogen las respuestas que los solicitantes han mandado por correo.
    try { $inbox=aeriq_request_inbox_sync(); } catch (Throwable $e) { $inbox=['ok'=>false,'error'=>$e->getMessage()]; }
    $rows=AeriqRepository::rows(AeriqQueryCatalog::Q_AERIQ_REQUESTS_1);
    $history=[];$objectives=[];$results=[];$replies=[];
    if ($rows) {
        $ids=array_map(fn($r)=>(int)$r['id'],$rows);
        $wasFinal=[];
        foreach (AeriqRepository::requestHistory($ids) as $h) {
            $sid=(int)$h['solicitud_id'];
            // Una entrada que sale de un estado final es una reapertura (T38): se marca para enseñarla así.
            $history[$sid][]=['estado'=>$h['estado'],'estado_nombre'=>$h['estado_nombre'],'cambiado_en'=>$h['cambiado_en'],'usuario'=>$h['usuario'],
                'reapertura'=>!empty($wasFinal[$sid]) && !(int)$h['final']];
            $wasFinal[$sid]=(bool)(int)$h['final'];
        }
        foreach (AeriqRepository::requestObjectives($ids) as $o) $objectives[(int)$o['solicitud_id']][]=$o['nombre'];
        foreach (AeriqRepository::requestResults($ids) as $o) $results[(int)$o['solicitud_id']][]=$o['nombre'];
        // Si la base aún no tiene solicitud_respuestas (falta importar 3-actualizar.sql), la bandeja sigue funcionando.
        try { $replyRows=AeriqRepository::requestReplies($ids); } catch (Throwable $e) { $replyRows=[];error_log('AERIQ: falta solicitud_respuestas; importa src/database/3-actualizar.sql.'); }
        foreach ($replyRows as $o) $replies[(int)$o['solicitud_id']][]=['mensaje'=>$o['mensaje'],'de_solicitante'=>(bool)(int)($o['de_solicitante']??0),'por_correo'=>(bool)(int)($o['por_correo']??0),'enviada_en'=>$o['enviada_en'],'correo_enviado'=>(bool)(int)$o['correo_enviado'],'usuario'=>$o['usuario']];
    }
    foreach ($rows as &$r) { unset($r['servicio_id'],$r['tipo_organizacion_id'],$r['estado_id']); $r['objetivos']=$objectives[(int)$r['id']]??[]; $r['resultados']=$results[(int)$r['id']]??[]; $r['historial']=$history[(int)$r['id']]??[]; $r['respuestas']=$replies[(int)$r['id']]??[];
        // Mensajes del solicitante que el admin aún no ha visto (los posteriores a la última vez que abrió el chat).
        $seen=$r['visto_admin_en']??null;$r['sin_leer']=count(array_filter($r['respuestas'],fn($m)=>$m['de_solicitante'] && ($seen===null || $m['enviada_en']>$seen)));
        unset($r['clave_chat']); }
    unset($r);
    return ['requests'=>$rows,'states'=>AeriqRepository::rows(AeriqQueryCatalog::Q_AERIQ_REQUESTS_2),'buzon'=>aeriq_inbox_public($inbox)];
}
/**
 * Cambia el estado de una solicitud (T38): solo hacia delante en el orden del catálogo. Volver atrás no se
 * permite; una solicitud cerrada se recupera con aeriq_request_reopen(). Cada cambio queda en el historial con
 * quién y cuándo, y se avisa por correo al solicitante (T37). Un fallo del correo no deshace el cambio.
 */
// ----------------------------------------------------------------
//
// # effects: lee la base de datos
// a: Acceso, d: Datos --> aeriq_request_status() --> Datos | Error{ msg: Text }
//
// ----------------------------------------------------------------
function aeriq_request_status(array $a,array $d): array {
    $state=AeriqRepository::one(AeriqQueryCatalog::Q_AERIQ_REQUEST_STATUS_1,[is_string($d['status']??null)?$d['status']:'']);
    if (!$state) throw new AeriqError('Estado no válido.');
    $id=aeriq_int($d['id']??null);
    AeriqRepository::begin();
    try {
        $current=AeriqRepository::one(AeriqQueryCatalog::Q_AERIQ_REQUEST_STATUS_2,[$id]);
        if (!$current) throw new AeriqError('Solicitud no encontrada.','not_found');
        if ((int)$current['estado_id']===(int)$state['id']) {AeriqRepository::commit();return ['ok'=>true,'changed'=>false,'message'=>'La solicitud ya estaba en «'.$state['nombre'].'».'];}
        if ((int)$current['final']) throw new AeriqError('La solicitud está cerrada. Usa «Reabrir» para volver a trabajar en ella.','conflict');
        if ((int)$state['orden']<(int)$current['orden']) throw new AeriqError('Una solicitud solo puede avanzar de estado: no puede volver de «'.$current['nombre'].'» a «'.$state['nombre'].'».','conflict');
        AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_REQUEST_STATUS_3,[(int)$state['id'],$id]);
        AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_REQUEST_STATUS_4,[$id,(int)$state['id'],(int)$a['usuario_id']]);
        AeriqRepository::commit();
    } catch (Throwable $e) {AeriqRepository::rollback();throw $e;}
    return aeriq_request_notify($id,(int)$state['final']?'cerrada':'avance');
}
// ----------------------------------------------------------------
//
// # effects: lee la base de datos
// a: Acceso, d: Datos --> aeriq_request_reopen() --> Datos | Error{ msg: Text }
//
// ----------------------------------------------------------------
function aeriq_request_reopen(array $a,array $d): array {
    $id=aeriq_int($d['id']??null);
    $target=AeriqRepository::one(AeriqQueryCatalog::Q_AERIQ_REQUEST_REOPEN_1)
        ?:AeriqRepository::one(AeriqQueryCatalog::Q_AERIQ_REQUEST_REOPEN_2);
    if (!$target) throw new AeriqError('No hay un estado al que reabrir.','internal');
    AeriqRepository::begin();
    try {
        $current=AeriqRepository::one(AeriqQueryCatalog::Q_AERIQ_REQUEST_REOPEN_3,[$id]);
        if (!$current) throw new AeriqError('Solicitud no encontrada.','not_found');
        if (!(int)$current['final']) throw new AeriqError('Solo se puede reabrir una solicitud cerrada.','conflict');
        AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_REQUEST_REOPEN_4,[(int)$target['id'],$id]);
        AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_REQUEST_REOPEN_5,[$id,(int)$target['id'],(int)$a['usuario_id']]);
        AeriqRepository::commit();
    } catch (Throwable $e) {AeriqRepository::rollback();throw $e;}
    return aeriq_request_notify($id,'reabierta');
}
// ----------------------------------------------------------------
//
// # effects: lee la base de datos, envía correo, escribe en el registro de errores
// a: Acceso, d: Datos --> aeriq_request_reply() --> Datos | Error{ msg: Text }
//
// El admin principal contesta al solicitante desde el panel. La respuesta se guarda (queda en la
// ficha).
//
// ----------------------------------------------------------------
function aeriq_request_reply(array $a,array $d): array {
    $id=aeriq_int($d['id']??null);
    $message=trim(is_string($d['message']??null)?str_replace("\r\n","\n",$d['message']):'');
    if ($message==='' || mb_strlen($message)>6000) throw new AeriqError('Escribe la respuesta (máximo 6000 caracteres).','invalid_input','message');
    $answered=AeriqRepository::one(AeriqQueryCatalog::Q_AERIQ_REQUEST_STATUS_1,['respondida']);
    AeriqRepository::begin();
    try {
        $current=AeriqRepository::one(AeriqQueryCatalog::Q_AERIQ_REQUEST_STATUS_2,[$id]);
        if (!$current) throw new AeriqError('Solicitud no encontrada.','not_found');
        if ((int)$current['final']) throw new AeriqError('La solicitud está cerrada. Reábrela para responder.','conflict');
        try { AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_REQUEST_REPLY_1,[$id,(int)$a['usuario_id'],$message]); }
        catch (Throwable $e) { if (str_contains($e->getMessage(),'solicitud_respuestas')) throw new AeriqError('Falta actualizar la base de datos: importa src/database/3-actualizar.sql en phpMyAdmin.','unavailable'); throw $e; }
        $reply=(int)AeriqRepository::lastInsertId();
        // Contestar es responder: pendiente o en revisión avanzan a «Respondida» (nunca se retrocede).
        if ($answered && (int)$answered['orden']>(int)$current['orden']) {
            AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_REQUEST_STATUS_3,[(int)$answered['id'],$id]);
            AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_REQUEST_STATUS_4,[$id,(int)$answered['id'],(int)$a['usuario_id']]);
        }
        AeriqRepository::commit();
    } catch (Throwable $e) {AeriqRepository::rollback();throw $e;}
    $r=AeriqRepository::one(AeriqQueryCatalog::Q_AERIQ_REQUEST_NOTIFY_1,[$id]);
    $sent=true;
    try {
        // Sin saludo automático: el mensaje lo escribe entero quien responde.
        $mail=aeriq_mail_compose('Respuesta a tu solicitud',[['p',$message],
            ['facts',['Número de solicitud'=>'#'.$id,'Servicio'=>$r['servicio'],'Organización'=>$r['entidad'],'Estado actual'=>$r['estado']]],
            ['note','Para contestarnos, responde a este correo: tu respuesta se añade a la conversación de la solicitud.'],
            ['button','Ver la conversación',aeriq_request_link($id)]],'Código Norte ha respondido a tu solicitud #'.$id);
        aeriq_mail($r['email'],'AERIQ · Respuesta a tu solicitud #'.$id,$mail['text'],(getenv('AERIQ_COMMERCIAL_EMAIL')?:AERIQ_COMMERCIAL_EMAIL_DEFAULT),$mail['html']);
        AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_REQUEST_REPLY_2,[$reply]);
    } catch (Throwable $e) { $sent=false;error_log('AERIQ: respuesta guardada; correo al solicitante no entregado.'); }
    return ['ok'=>true,'mailed'=>$sent,'estado'=>$r['codigo'],'estado_nombre'=>$r['estado'],
        'message'=>$sent?'Respuesta enviada a '.$r['email'].'.':'La respuesta se ha guardado, pero no se pudo enviar el correo. Avisa al solicitante por otra vía.'];
}

// ================================================================
// BLOQUE · Buzón y chat del solicitante
// Este bloque: mensajes nuevos, enlace privado de seguimiento y chat entre el solicitante y Código
// Norte.
// ================================================================
// ----------------------------------------------------------------
//
// # effects: lee la base de datos, escribe en el registro de errores
// aeriq_request_pending() --> Datos
//
// ----------------------------------------------------------------
/** Número de solicitudes pendientes (sin mirar): el contador rojo del menú «Solicitudes». */
function aeriq_request_pending(): array {
    // Pendientes + con mensajes nuevos del solicitante. Si la base aún no tiene el chat (3-actualizar.sql), solo pendientes.
    try { aeriq_request_inbox_sync(); } catch (Throwable $e) { error_log('AERIQ: no se pudo leer el buzón ('.$e->getMessage().').'); }
    try { $n=AeriqRepository::one(AeriqQueryCatalog::Q_AERIQ_REQUEST_ATTENTION); }
    catch (Throwable $e) { $n=AeriqRepository::one(AeriqQueryCatalog::Q_AERIQ_REQUEST_PENDING); }
    return ['pending'=>(int)($n['n']??0)];
}
// ----------------------------------------------------------------
//
// s: Datos --> aeriq_inbox_public() --> Datos
//
// ----------------------------------------------------------------
/** Estado del buzón para el panel, sin datos internos. */
function aeriq_inbox_public(array $s): array {
    return ['ok'=>!empty($s['ok']),'error'=>$s['error']??null,'revisado_en'=>$s['revisado_en']??null,'cuenta'=>$s['cuenta']??null,
        'revisados'=>(int)($s['revisados']??0),'nuevos'=>(int)($s['nuevos']??0),'ignorados'=>$s['ignorados']??[]];
}
// ----------------------------------------------------------------
//
// aeriq_request_inbox_now() --> Datos
//
// ----------------------------------------------------------------
/** «Revisar el correo ahora»: lee el buzón sin esperar al minuto y dice qué ha encontrado. */
function aeriq_request_inbox_now(): array {
    try { $s=aeriq_request_inbox_sync(true); } catch (Throwable $e) { $s=['ok'=>false,'error'=>$e->getMessage()]; }
    return aeriq_inbox_public($s);
}
// ----------------------------------------------------------------
//
// # effects: lee la base de datos
// d: Datos --> aeriq_request_seen() --> Datos
//
// ----------------------------------------------------------------
/** El admin principal ha abierto el chat de la solicitud: sus mensajes nuevos dejan de contar. */
function aeriq_request_seen(array $d): array {
    try { AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_REQUEST_SEEN,[aeriq_int($d['id']??null)]); } catch (Throwable $e) {}
    return ['ok'=>true];
}
// ----------------------------------------------------------------
//
// # effects: lee la base de datos
// id: N --> aeriq_request_key() --> Text
//
// ----------------------------------------------------------------
/** Clave del enlace privado de una solicitud (se crea la primera vez que hace falta). */
function aeriq_request_key(int $id): string {
    $k=AeriqRepository::one(AeriqQueryCatalog::Q_AERIQ_REQUEST_KEY_GET,[$id])['clave_chat']??null;
    if (!$k) { AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_REQUEST_KEY_SET,[bin2hex(random_bytes(24)),$id]);$k=AeriqRepository::one(AeriqQueryCatalog::Q_AERIQ_REQUEST_KEY_GET,[$id])['clave_chat']; }
    return (string)$k;
}
// ----------------------------------------------------------------
//
// id: N --> aeriq_request_link() --> Text
//
// ----------------------------------------------------------------
/** Enlace que recibe el solicitante en sus correos: su solicitud y el chat, sin cuenta. Si la base no tiene el chat, la portada. */
function aeriq_request_link(int $id): string {
    try { return aeriq_public_url('solicitud.html?n='.$id.'&k='.aeriq_request_key($id)); }
    catch (Throwable $e) { return aeriq_public_url(); }
}
// ----------------------------------------------------------------
//
// # effects: lee la base de datos
// d: Datos --> aeriq_request_public_get() --> Datos | Error{ msg: Text }
//
// ----------------------------------------------------------------
/** Lee la solicitud del enlace privado; una clave que no coincide se trata igual que una solicitud inexistente. */
function aeriq_request_public_get(array $d): array {
    $id=aeriq_int($d['n']??null);$key=is_string($d['k']??null)?$d['k']:'';
    $r=$id?AeriqRepository::one(AeriqQueryCatalog::Q_AERIQ_REQUEST_PUBLIC,[$id]):null;
    if (!$r || !$r['clave_chat'] || !hash_equals((string)$r['clave_chat'],$key)) throw new AeriqError('Este enlace no es válido o ha caducado. Escríbenos a '.AERIQ_COMMERCIAL_EMAIL_DEFAULT.'.','not_found');
    return $r;
}
// ----------------------------------------------------------------
//
// # effects: lee la base de datos
// d: Datos --> aeriq_request_thread() --> Datos
//
// El solicitante ve su solicitud (estado, pasos y chat) desde el enlace de sus correos.
//
// ----------------------------------------------------------------
function aeriq_request_thread(array $d): array {
    $r=aeriq_request_public_get($d);$id=(int)$r['id'];
    return ['id'=>$id,'entidad'=>$r['entidad'],'contacto'=>$r['contacto'],'servicio'=>$r['servicio'],'estado'=>$r['estado'],'estado_nombre'=>$r['estado_nombre'],
        'cerrada'=>(bool)(int)$r['final'],'recibida_en'=>$r['recibida_en'],'necesidades'=>$r['necesidades'],
        'mensajes'=>array_map(fn($m)=>['mensaje'=>$m['mensaje'],'de_solicitante'=>(bool)(int)$m['de_solicitante'],'enviada_en'=>$m['enviada_en']],AeriqRepository::rows(AeriqQueryCatalog::Q_AERIQ_REQUEST_PUBLIC_MSGS,[$id])),
        'historial'=>AeriqRepository::rows(AeriqQueryCatalog::Q_AERIQ_REQUEST_PUBLIC_HISTORY,[$id]),
        'estados'=>AeriqRepository::rows(AeriqQueryCatalog::Q_AERIQ_REQUESTS_2)];
}
// ----------------------------------------------------------------
//
// # effects: lee la base de datos, envía correo, escribe en el registro de errores
// d: Datos --> aeriq_request_client_message() --> Datos | Error{ msg: Text }
//
// El solicitante escribe en el chat de su solicitud. Se guarda, sale en la bandeja del admin
// principal.
//
// ----------------------------------------------------------------
function aeriq_request_client_message(array $d): array {
    $r=aeriq_request_public_get($d);$id=(int)$r['id'];
    if ((int)$r['final']) throw new AeriqError('Esta solicitud está cerrada. Si quieres retomarla, escríbenos a '.AERIQ_COMMERCIAL_EMAIL_DEFAULT.'.','conflict');
    $message=trim(is_string($d['message']??null)?str_replace("\r\n","\n",$d['message']):'');
    if ($message==='' || mb_strlen($message)>6000) throw new AeriqError('Escribe tu mensaje (máximo 6000 caracteres).','invalid_input','message');
    AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_REQUEST_CLIENT_MSG,[$id,$message]);
    $notify=getenv('AERIQ_COMMERCIAL_EMAIL')?:AERIQ_COMMERCIAL_EMAIL_DEFAULT;
    try {
        $mail=aeriq_mail_compose('Nuevo mensaje en la solicitud #'.$id,[['p',$r['contacto'].' ('.$r['entidad'].') ha escrito:'],['p',$message],
            ['button','Contestar en el panel',aeriq_public_url('portal.html#requests')]],$r['contacto'].' ha escrito en la solicitud #'.$id);
        aeriq_mail($notify,'AERIQ · Nuevo mensaje en la solicitud #'.$id.' · '.$r['entidad'],$mail['text'],$r['email'],$mail['html']);
    } catch (Throwable $e) { error_log('AERIQ: mensaje del solicitante guardado; aviso a Código Norte no entregado.'); }
    return aeriq_request_thread($d);
}
// ----------------------------------------------------------------
//
// # effects: lee la base de datos, envía correo, escribe en el registro de errores
// id: N, kind: Text --> aeriq_request_notify() --> Datos
//
// ----------------------------------------------------------------
function aeriq_request_notify(int $id,string $kind): array {
    $r=AeriqRepository::one(AeriqQueryCatalog::Q_AERIQ_REQUEST_NOTIFY_1,[$id]);
    $explain=['pendiente'=>'Tu solicitud está registrada y pendiente de revisión.',
        'en_revision'=>'Estamos estudiando tu solicitud: qué solución encaja, cuántos AERIQ hacen falta y la disponibilidad.',
        'respondida'=>'Te hemos enviado nuestra propuesta. Si tienes dudas, responde a este correo y te ayudamos.'];
    [$title,$subject,$intro,$detail]=match ($kind) {
        'cerrada'=>['Tu solicitud se ha cerrado','AERIQ · Solicitud #'.$id.': Cerrada','Hemos cerrado tu solicitud #'.$id.'.',
            'Gracias por confiar en Código Norte. Si quieres retomarla o tienes cualquier duda, responde a este correo y la reabriremos.'],
        'reabierta'=>['Hemos reabierto tu solicitud','AERIQ · Solicitud #'.$id.': Reabierta','Hemos vuelto a abrir tu solicitud #'.$id.' y está otra vez en revisión.',
            'Te escribiremos en cuanto haya novedades.'],
        default=>['Tu solicitud avanza','AERIQ · Solicitud #'.$id.': '.$r['estado'],'Tu solicitud #'.$id.' ha pasado a «'.$r['estado'].'».',
            $explain[$r['codigo']]??'Te avisaremos en cada cambio.'],
    };
    $sent=true;
    try {
        $mail=aeriq_mail_compose($title,[['p','Hola, '.$r['contacto'].':'],['p',$intro],
            ['facts',['Número de solicitud'=>'#'.$id,'Servicio'=>$r['servicio'],'Organización'=>$r['entidad'],'Estado actual'=>$r['estado']]],
            ['p',$detail],['button','Ver la conversación',aeriq_request_link($id)]],$intro);
        aeriq_mail($r['email'],$subject,$mail['text'],(getenv('AERIQ_COMMERCIAL_EMAIL')?:AERIQ_COMMERCIAL_EMAIL_DEFAULT),$mail['html']);
    } catch (Throwable $e) { $sent=false;error_log('AERIQ: estado de la solicitud guardado; correo al solicitante no entregado.'); }
    return ['ok'=>true,'changed'=>true,'estado'=>$r['codigo'],'estado_nombre'=>$r['estado'],'mailed'=>$sent,
        'message'=>'Guardado: ahora está en «'.$r['estado'].'».'.($sent?' Se ha avisado por correo a '.$r['email'].'.':' No se pudo enviar el correo al solicitante; avísale tú.')];
}
