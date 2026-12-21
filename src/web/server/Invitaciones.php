<?php
/*
 * Fichero: Invitaciones.php
 * Autor: Codigo Norte
 * Descripción: Avisos por correo a quien gestiona una cuenta cuando su invitación caduca o cuando se activa (T77).
 * Fecha: 2026-12-21
 * Copyright (c) 2026 Codigo Norte
 */
declare(strict_types=1);
/**
 * Quién recibe el aviso (lo decide el servidor según el rol de la cuenta invitada):
 *   - operador (trabajador): los admins de campaña activos de su misma campaña;
 *   - admin de campaña (o cualquier otro rol): las cuentas activas de la organización con campanas.gestionar
 *     (el admin principal).
 *
 * Caducidad: la invitación dura AERIQ_INVITATION_HOURS horas (24 por defecto, entre 1 y 168). No hay tareas
 * programadas en el servidor, así que las invitaciones caducadas se buscan cada vez que alguien usa el panel web o
 * la app (portal.php y field.php), solo las que caducaron en los últimos 7 días (al actualizar una base antigua no
 * llegan de golpe avisos de invitaciones de hace meses). Cada caducidad se avisa una sola vez: la columna invitacion_avisada_en lo marca
 * y se vacía al reenviar la invitación. La activación se avisa en el momento en que la persona elige su contraseña
 * o entra por primera vez con Google.
 *
 * Un fallo de correo nunca impide activar la cuenta ni abrir el panel: se registra en el log y se sigue.
 */

// ----------------------------------------------------------------
//
// # effects: lee la base de datos
// user: Datos --> aeriq_invitation_managers() --> [ Datos ]
//
// ----------------------------------------------------------------
function aeriq_invitation_managers(array $user): array {
    $org=(int)($user['organizacion_id']??0);
    if (!$org) return [];
    if (($user['rol']??'')==='trabajador' && !empty($user['campana_id']))
        return AeriqRepository::rows(AeriqQueryCatalog::Q_AERIQ_INVITATION_MANAGERS_1,[$org,(int)$user['campana_id']]);
    return AeriqRepository::rows(AeriqQueryCatalog::Q_AERIQ_INVITATION_MANAGERS_2,[$org,(int)$user['id']]);
}

// ----------------------------------------------------------------
//
// # effects: envía correo
// user: Datos, subject: Text, title: Text, lines: [ Text ] --> aeriq_invitation_mail()
//
// ----------------------------------------------------------------
function aeriq_invitation_mail(array $user,string $subject,string $title,array $lines): void {
    $name=trim($user['nombre'].' '.$user['apellidos']);
    $role=($user['rol']??'')==='trabajador'?'Operador':'Admin de campaña';
    foreach (aeriq_invitation_managers($user) as $to) {
        try {
            $blocks=array_map(fn($l)=>['p',$l],$lines);
            $blocks[]=['facts',['Persona'=>$name,'Correo'=>$user['email'],'Función'=>$role,'Campaña'=>$user['campana']??'']];
            $blocks[]=['button','Abrir el equipo',aeriq_public_url('portal.html#workers')];
            $mail=aeriq_mail_compose($title,$blocks,$title);
            aeriq_mail((string)$to['email'],$subject,$mail['text'],null,$mail['html']);
        } catch (Throwable $e) {
            error_log('AERIQ aviso de invitación a '.$to['email'].': '.$e->getMessage());
        }
    }
}

// ----------------------------------------------------------------
//
// # effects: lee la base de datos
// id: N --> aeriq_invitation_user() --> Datos | None
//
// ----------------------------------------------------------------
function aeriq_invitation_user(int $id): ?array {
    return AeriqRepository::one(AeriqQueryCatalog::Q_AERIQ_INVITATION_USER,[$id]);
}

// ----------------------------------------------------------------
//
// # effects: envía correo
// user: Datos --> aeriq_notify_activation()
//
// Llamar con los datos de la cuenta leídos ANTES de activarla (debe_cambiar_clave=1): así solo se avisa la primera
// vez, no en cada cambio de contraseña.
//
// ----------------------------------------------------------------
function aeriq_notify_activation(?array $user): void {
    if (!$user || !(int)$user['debe_cambiar_clave']) return;
    $name=trim($user['nombre'].' '.$user['apellidos']);
    aeriq_invitation_mail($user,"AERIQ · $name ha activado su cuenta",'Cuenta activada',[
        "$name ha activado su cuenta de AERIQ. Ya puede entrar en la web y en la app con su correo.",
        ($user['rol']??'')==='trabajador'?'Si todavía no tiene sensor, puedes asignarle uno desde «Sensores».':'Ya puede gestionar su campaña: su equipo, sus sensores y sus informes.',
    ]);
}

// ----------------------------------------------------------------
//
// # effects: lee y escribe en la base de datos, envía correo
// aeriq_notify_expired_invitations() --> N
//
// Busca invitaciones caducadas que aún no se han avisado y avisa a quien gestiona cada cuenta. Devuelve cuántas ha
// avisado. Nunca lanza: si la base todavía no tiene la columna (falta 3-actualizar.sql) o falla el correo, sigue.
//
// ----------------------------------------------------------------
function aeriq_notify_expired_invitations(): int {
    $sent=0;
    try {
        foreach (AeriqRepository::rows(AeriqQueryCatalog::Q_AERIQ_INVITATION_EXPIRED) as $user) {
            // Se marca antes de enviar y solo sigue quien la marca: dos peticiones a la vez no avisan dos veces.
            if (AeriqRepository::execute(AeriqQueryCatalog::Q_AERIQ_INVITATION_MARK,[(int)$user['id']])->affected_rows!==1) continue;
            $name=trim($user['nombre'].' '.$user['apellidos']);
            aeriq_invitation_mail($user,"AERIQ · La invitación de $name ha caducado",'Invitación caducada',[
                "La invitación de $name ha caducado sin que activara su cuenta.",
                'Puedes reenviársela desde «Equipo» con «Reenviar invitación»: le llegará un correo nuevo con otro enlace.',
            ]);
            $sent++;
        }
    } catch (Throwable $e) {
        error_log('AERIQ invitaciones caducadas: '.$e->getMessage());
    }
    return $sent;
}
