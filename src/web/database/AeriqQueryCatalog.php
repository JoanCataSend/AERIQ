<?php
/*
 * Fichero: AeriqQueryCatalog.php
 * Autor: Codigo Norte
 * Descripción: Catálogo de consultas SQL del dominio, separadas de la lógica.
 * Fecha: 2026-09-25
 * Copyright (c) 2026 Codigo Norte
 */
declare(strict_types=1);

/** SQL de los casos de uso AERIQ, agrupado por operación. */
final class AeriqQueryCatalog {
    public const PUEDE_MEDIR = "EXISTS (SELECT 1 FROM rol_permisos rp JOIN permisos p ON p.id=rp.permiso_id WHERE rp.rol_id=u.rol_id AND p.codigo='mediciones.registrar')";
    public const UMBRALES_O3 = 'COALESCE(cu.umbral_medio,mo.umbral_medio_defecto) AS umbral_medio,COALESCE(cu.umbral_alto,mo.umbral_alto_defecto) AS umbral_alto';
    public const JOIN_UMBRALES_O3 = 'LEFT JOIN campana_umbrales cu ON cu.campana_id=c.id AND cu.magnitud_id=14 JOIN magnitudes mo ON mo.id=14';
    public const UMBRALES_LECTURA = 'COALESCE(cu.umbral_medio,t.umbral_medio_defecto) AS umbral_medio,COALESCE(cu.umbral_alto,t.umbral_alto_defecto) AS umbral_alto';
    public const CAMPANA_ORB = '(SELECT h.campana_id FROM asignaciones h WHERE h.dispositivo_id=d.id ORDER BY h.iniciada_en DESC,h.id DESC LIMIT 1)';
    public const ESTADO_CAMPANA = "CASE WHEN UTC_DATE()<c.inicio THEN 'programada' WHEN UTC_DATE()>c.fin THEN 'finalizada' ELSE 'activa' END AS estado";
    public const CAMPANA_RESUMEN = "(SELECT TRIM(CONCAT(u.nombre,' ',u.apellidos)) FROM usuarios u JOIN roles r ON r.id=u.rol_id WHERE u.campana_id=c.id AND r.codigo='admin_campana' AND (u.activo=1 OR u.debe_cambiar_clave=1) ORDER BY u.id LIMIT 1) AS admin_nombre,(SELECT COUNT(*) FROM usuarios u JOIN roles r ON r.id=u.rol_id WHERE u.campana_id=c.id AND r.codigo='trabajador' AND (u.activo=1 OR u.debe_cambiar_clave=1)) AS operadores,(SELECT COUNT(*) FROM asignaciones x WHERE x.campana_id=c.id AND x.finalizada_en IS NULL) AS orbs_en_uso";
    public const REPORT_ORG_FILTER = 'c.organizacion_id=?';
    public const REPORT_MAGNITUDE_FILTER = 'l.magnitud_id IN (12,14)';
    public const REPORT_CAMPAIGN_FILTER = 'a.campana_id=?';
    public const REPORT_TYPE_FILTER = 'l.magnitud_id=?';
    public const REPORT_DEVICE_FILTER = 'a.dispositivo_id=?';
    public const REPORT_ZONE_FILTER = 'z.nombre=?';
    public const REPORT_DEVICE_IN_FILTER = 'a.dispositivo_id IN (%s)';
    public const REPORT_DATE_FILTER = 'l.capturada_en %s ?';
    public const MAP_VALID_FILTER = 'l.valida=1';
    public const MAP_OZONE_FILTER = 'l.magnitud_id=14';
    // T69: el mapa elige magnitud (14 ozono, 12 temperatura del sensor).
    public const MAP_MAGNITUDE_FILTER = 'l.magnitud_id=?';
    public const MAP_LATITUDE_FILTER = 'l.latitud IS NOT NULL';
    public const MAP_LONGITUDE_FILTER = 'l.longitud IS NOT NULL';
    public const MAP_SOURCE_FILTER = 'l.simulado=?';
    public const MAP_ORG_FILTER = 'a.organizacion_id=?';
    public const MAP_CAMPAIGN_FILTER = 'a.campana_id=?';
    public const MAP_WORKER_FILTER = 'a.trabajador_id=?';
    public const MAP_PUBLISHED_FILTER = 'c.publicar=1';
    public const MAP_HOURS_FILTER = 'l.capturada_en>=DATE_SUB(UTC_TIMESTAMP(),INTERVAL %d HOUR)';
    public const MAP_PRIVATE_FIELDS = ',a.dispositivo_id,d.nombre AS dispositivo';
    public const MAP_PRIVATE_JOIN = ' JOIN dispositivos d ON d.id=a.dispositivo_id';
    public const OWNED_RESOURCE = 'SELECT * FROM %s WHERE id=? AND organizacion_id=?';
    public const REQUEST_HISTORY = 'SELECT h.solicitud_id,e.codigo AS estado,e.nombre AS estado_nombre,e.final,h.cambiado_en,CONCAT(u.nombre,\' \',u.apellidos) AS usuario FROM solicitudes_historial h JOIN estados_solicitud e ON e.id=h.estado_id LEFT JOIN usuarios u ON u.id=h.usuario_id WHERE h.solicitud_id IN (%s) ORDER BY h.cambiado_en,h.id';
    public const REQUEST_REPLIES = 'SELECT r.solicitud_id,r.mensaje,r.de_solicitante,(r.id_correo IS NOT NULL) AS por_correo,r.enviada_en,r.correo_enviado,CONCAT(u.nombre,\' \',u.apellidos) AS usuario FROM solicitud_respuestas r LEFT JOIN usuarios u ON u.id=r.usuario_id WHERE r.solicitud_id IN (%s) ORDER BY r.enviada_en,r.id';
    public const Q_AERIQ_REQUEST_REPLY_1 = 'INSERT INTO solicitud_respuestas(solicitud_id,usuario_id,mensaje,de_solicitante,enviada_en) VALUES(?,?,?,0,UTC_TIMESTAMP())';
    public const Q_AERIQ_REQUEST_CLIENT_MSG = 'INSERT INTO solicitud_respuestas(solicitud_id,usuario_id,mensaje,de_solicitante,enviada_en) VALUES(?,NULL,?,1,UTC_TIMESTAMP())';
    public const Q_AERIQ_REQUEST_KEY_GET = 'SELECT clave_chat FROM solicitudes WHERE id=?';
    public const Q_AERIQ_REQUEST_KEY_SET = 'UPDATE solicitudes SET clave_chat=? WHERE id=? AND clave_chat IS NULL';
    public const Q_AERIQ_REQUEST_SEEN = 'UPDATE solicitudes SET visto_admin_en=UTC_TIMESTAMP() WHERE id=?';
    public const Q_AERIQ_REQUEST_PUBLIC = 'SELECT s.id,s.entidad,s.contacto,s.email,s.clave_chat,s.necesidades,s.recibida_en,sv.nombre AS servicio,e.codigo AS estado,e.nombre AS estado_nombre,e.final FROM solicitudes s JOIN servicios sv ON sv.id=s.servicio_id JOIN estados_solicitud e ON e.id=s.estado_id WHERE s.id=?';
    public const Q_AERIQ_REQUEST_PUBLIC_MSGS = 'SELECT mensaje,de_solicitante,enviada_en FROM solicitud_respuestas WHERE solicitud_id=? ORDER BY enviada_en,id';
    public const Q_AERIQ_REQUEST_PUBLIC_HISTORY = 'SELECT e.nombre AS estado_nombre,h.cambiado_en FROM solicitudes_historial h JOIN estados_solicitud e ON e.id=h.estado_id WHERE h.solicitud_id=? ORDER BY h.cambiado_en,h.id';
    public const Q_AERIQ_REQUEST_ATTENTION = 'SELECT COUNT(*) AS n FROM solicitudes s JOIN estados_solicitud e ON e.id=s.estado_id WHERE e.codigo=\'pendiente\' OR EXISTS (SELECT 1 FROM solicitud_respuestas r WHERE r.solicitud_id=s.id AND r.de_solicitante=1 AND (s.visto_admin_en IS NULL OR r.enviada_en>s.visto_admin_en))';
    public const Q_AERIQ_REQUEST_REPLY_2 = 'UPDATE solicitud_respuestas SET correo_enviado=1 WHERE id=?';
    public const Q_AERIQ_REQUEST_PENDING = 'SELECT COUNT(*) AS n FROM solicitudes s JOIN estados_solicitud e ON e.id=s.estado_id WHERE e.codigo=\'pendiente\'';
    public const REQUEST_OBJECTIVES = 'SELECT so.solicitud_id,o.nombre FROM solicitud_objetivos so JOIN objetivos_medicion o ON o.id=so.objetivo_id WHERE so.solicitud_id IN (%s) ORDER BY o.orden,o.id';
    public const REQUEST_RESULTS = 'SELECT sr.solicitud_id,r.nombre FROM solicitud_resultados sr JOIN resultados_solicitud r ON r.id=sr.resultado_id WHERE sr.solicitud_id IN (%s) ORDER BY r.orden,r.id';
    public const RESULTS_BY_CODE = 'SELECT id,nombre FROM resultados_solicitud WHERE activo=1 AND codigo IN (%s)';
    public const Q_AERIQ_ACCESS_1 = 'SELECT u.id AS usuario_id,u.organizacion_id,u.campana_id,cp.nombre AS campana,o.nombre AS organizacion,u.rol_id,r.codigo AS rol,r.nombre AS rol_nombre,r.requiere_organizacion,u.debe_cambiar_clave AS cambiar_clave,u.activo,u.invitacion_expira_en FROM usuarios u JOIN roles r ON r.id=u.rol_id LEFT JOIN organizaciones o ON o.id=u.organizacion_id LEFT JOIN campanas cp ON cp.id=u.campana_id WHERE u.id=?';
    public const Q_AERIQ_ACCESS_2 = 'SELECT p.codigo FROM rol_permisos rp JOIN permisos p ON p.id=rp.permiso_id WHERE rp.rol_id=? ORDER BY p.codigo';
    public const Q_AERIQ_CAMPAIGN_ADMIN_1 = "SELECT TRIM(CONCAT(u.nombre,' ',u.apellidos)) AS n FROM usuarios u JOIN roles r ON r.id=u.rol_id WHERE u.campana_id=? AND u.id<>? AND r.codigo='admin_campana' AND (u.activo=1 OR u.debe_cambiar_clave=1) LIMIT 1";
    public const Q_AERIQ_PASSWORD_CHANGED_1 = 'UPDATE usuarios SET debe_cambiar_clave=0,activo=1,verificado_en=COALESCE(verificado_en,UTC_TIMESTAMP()),invitacion_expira_en=NULL WHERE id=?';
    public const Q_AERIQ_WORKER_1 = 'SELECT id FROM roles WHERE codigo=?';
    public const Q_AERIQ_WORKER_2 = 'INSERT INTO usuarios(organizacion_id,rol_id,campana_id,nombre,apellidos,email,telefono,password_hash,activo,debe_cambiar_clave) VALUES(?,?,?,?,?,?,?,?,0,1)';
    public const Q_AERIQ_INVITE_1 = 'UPDATE usuarios SET password_hash=?,activo=0,debe_cambiar_clave=1,invitacion_expira_en=DATE_ADD(UTC_TIMESTAMP(),INTERVAL ? HOUR) WHERE id=?';
    public const Q_AERIQ_MANAGED_1 = "SELECT u.* FROM usuarios u JOIN roles r ON r.id=u.rol_id WHERE u.id=? AND u.organizacion_id=? AND r.codigo='admin_campana'";
    public const Q_AERIQ_MANAGED_2 = "SELECT u.* FROM usuarios u JOIN roles r ON r.id=u.rol_id WHERE u.id=? AND u.organizacion_id=? AND u.campana_id=? AND r.codigo='trabajador'";
    public const Q_AERIQ_WORKER_EDIT_1 = 'UPDATE usuarios SET nombre=?,apellidos=?,telefono=? WHERE id=?';
    public const Q_AERIQ_WORKER_STATUS_1 = 'UPDATE usuarios SET activo=1 WHERE id=?';
    public const Q_AERIQ_WORKER_STATUS_2 = 'UPDATE usuarios SET activo=0,debe_cambiar_clave=0,invitacion_expira_en=NULL WHERE id=?';
    public const Q_AERIQ_WORKER_STATUS_3 = 'DELETE FROM sesiones_moviles WHERE usuario_id=?';
    public const Q_AERIQ_WORKER_STATUS_4 = 'UPDATE asignaciones SET finalizada_en=UTC_TIMESTAMP(3) WHERE trabajador_id=? AND finalizada_en IS NULL';
    // Borrar una cuenta: si ya tiene asignaciones o avisos, se anonimiza para que sus lecturas y mensajes sigan siendo válidos.
    public const Q_AERIQ_WORKER_DELETE_1 = 'SELECT (SELECT COUNT(*) FROM asignaciones WHERE trabajador_id=?)+(SELECT COUNT(*) FROM avisos WHERE creado_por=? OR destinatario_id=?)+(SELECT COUNT(*) FROM aviso_mensajes WHERE autor_id=?) AS historial';
    public const Q_AERIQ_WORKER_DELETE_2 = 'DELETE FROM usuarios WHERE id=?';
    public const Q_AERIQ_WORKER_DELETE_3 = "UPDATE usuarios SET rol_id=(SELECT id FROM roles WHERE codigo='visitante'),campana_id=NULL,nombre='Cuenta',apellidos='eliminada',email=CONCAT('eliminada-',id,'@cuentas.aeriq.invalid'),telefono='',password_hash='!',activo=0,debe_cambiar_clave=0,invitacion_expira_en=NULL WHERE id=?";
    public const Q_AERIQ_WORKER_DELETE_4 = 'DELETE FROM identidades_externas WHERE usuario_id=?';
    public const Q_AERIQ_WORKER_DELETE_5 = 'DELETE FROM codigos_email WHERE usuario_id=?';
    public const Q_AERIQ_CAMPAIGN_SAVE_1 = 'UPDATE campanas SET nombre=?,zona_id=?,inicio=?,fin=?,activa=1 WHERE id=? AND organizacion_id=?';
    public const Q_AERIQ_CAMPAIGN_SAVE_2 = 'INSERT INTO campanas(nombre,zona_id,inicio,fin,activa,publicar,radio_m,organizacion_id) VALUES(?,?,?,?,1,0,30,?)';
    public const Q_AERIQ_MY_CAMPAIGN_1 = 'SELECT c.id,c.nombre,z.nombre AS zona,c.inicio,c.fin,c.activa,c.publicar,c.radio_m,';
    public const Q_AERIQ_MY_CAMPAIGN_2 = ',';
    public const Q_AERIQ_MY_CAMPAIGN_3 = ' FROM campanas c JOIN zonas z ON z.id=c.zona_id ';
    public const Q_AERIQ_MY_CAMPAIGN_4 = ' WHERE c.id=? AND c.organizacion_id=?';
    public const Q_AERIQ_MY_CAMPAIGN_5 = "SELECT u.nombre,u.apellidos,u.email FROM usuarios u JOIN roles r ON r.id=u.rol_id WHERE u.campana_id=? AND r.codigo='admin_campana' AND u.activo=1 ORDER BY u.nombre";
    public const Q_AERIQ_MY_CAMPAIGN_6 = 'SELECT d.id,d.nombre,d.simulado,a.iniciada_en';
    public const Q_AERIQ_MY_CAMPAIGN_7 = ' FROM asignaciones a JOIN dispositivos d ON d.id=a.dispositivo_id WHERE a.trabajador_id=? AND a.finalizada_en IS NULL LIMIT 1';
    public const Q_AERIQ_MY_CAMPAIGN_8 = 'SELECT m.capturada_en,t.nombre AS magnitud,m.valor,t.unidad FROM mediciones m JOIN asignaciones a ON a.id=m.asignacion_id JOIN magnitudes t ON t.id=m.magnitud_id WHERE a.trabajador_id=? AND a.campana_id=? AND m.valida=1 ORDER BY m.capturada_en DESC LIMIT 20';
    // T79: el admin de campaña amplía la fecha de fin de su campaña.
    public const Q_AERIQ_CAMPAIGN_EXTEND_1 = 'SELECT inicio,fin FROM campanas WHERE id=? AND organizacion_id=?';
    public const Q_AERIQ_CAMPAIGN_EXTEND_2 = 'UPDATE campanas SET fin=? WHERE id=? AND organizacion_id=?';
    // T77: avisos por correo de invitaciones caducadas y cuentas activadas (server/Invitaciones.php).
    public const Q_AERIQ_INVITATION_SELECT = "SELECT u.id,u.organizacion_id,u.campana_id,u.nombre,u.apellidos,u.email,u.debe_cambiar_clave,r.codigo AS rol,c.nombre AS campana FROM usuarios u JOIN roles r ON r.id=u.rol_id LEFT JOIN campanas c ON c.id=u.campana_id";
    public const Q_AERIQ_INVITATION_USER = self::Q_AERIQ_INVITATION_SELECT.' WHERE u.id=?';
    public const Q_AERIQ_INVITATION_EXPIRED = self::Q_AERIQ_INVITATION_SELECT.' WHERE u.debe_cambiar_clave=1 AND u.invitacion_expira_en<UTC_TIMESTAMP() AND u.invitacion_expira_en>DATE_SUB(UTC_TIMESTAMP(),INTERVAL 7 DAY) AND u.invitacion_avisada_en IS NULL ORDER BY u.id LIMIT 20';
    public const Q_AERIQ_INVITATION_MARK = 'UPDATE usuarios SET invitacion_avisada_en=UTC_TIMESTAMP() WHERE id=? AND invitacion_avisada_en IS NULL';
    public const Q_AERIQ_INVITATION_RESET = 'UPDATE usuarios SET invitacion_avisada_en=NULL WHERE id=?';
    public const Q_AERIQ_INVITATION_MANAGERS_1 = "SELECT u.email FROM usuarios u JOIN roles r ON r.id=u.rol_id WHERE u.organizacion_id=? AND u.campana_id=? AND r.codigo='admin_campana' AND u.activo=1";
    public const Q_AERIQ_INVITATION_MANAGERS_2 = "SELECT DISTINCT u.email FROM usuarios u JOIN rol_permisos rp ON rp.rol_id=u.rol_id JOIN permisos p ON p.id=rp.permiso_id WHERE u.organizacion_id=? AND p.codigo='campanas.gestionar' AND u.activo=1 AND u.id<>?";
    public const Q_AERIQ_CAMPAIGN_SETTINGS_1 = 'UPDATE campanas SET publicar=?,radio_m=? WHERE id=? AND organizacion_id=?';
    public const Q_AERIQ_CAMPAIGN_SETTINGS_2 = 'INSERT INTO campana_umbrales(campana_id,magnitud_id,umbral_medio,umbral_alto) VALUES(?,14,?,?) ON DUPLICATE KEY UPDATE umbral_medio=VALUES(umbral_medio),umbral_alto=VALUES(umbral_alto)';
    public const Q_AERIQ_ZONE_1 = 'INSERT IGNORE INTO zonas(organizacion_id,nombre) VALUES(?,?)';
    public const Q_AERIQ_ZONE_2 = 'SELECT id FROM zonas WHERE organizacion_id=? AND nombre=?';
    public const Q_AERIQ_DEVICE_SAVE_1 = 'SELECT d.id FROM dispositivos d WHERE d.id=? AND d.organizacion_id=? AND ';
    public const Q_AERIQ_DEVICE_SAVE_2 = '=?';
    public const Q_AERIQ_DEVICE_SAVE_3 = 'SELECT u.id FROM usuarios u WHERE u.id=? AND u.organizacion_id=? AND u.campana_id=? AND ';
    public const Q_AERIQ_DEVICE_SAVE_4 = ' AND (u.activo=1 OR u.debe_cambiar_clave=1)';
    public const Q_AERIQ_DEVICE_SAVE_5 = 'SELECT id FROM dispositivos WHERE id=? AND organizacion_id=? FOR UPDATE';
    public const Q_AERIQ_DEVICE_SAVE_6 = 'UPDATE dispositivos SET nombre=?,direccion_ble=?,activo=?,simulado=? WHERE id=?';
    public const Q_AERIQ_DEVICE_SAVE_7 = 'INSERT INTO dispositivos(organizacion_id,nombre,direccion_ble,activo,simulado) VALUES(?,?,?,?,?)';
    public const Q_AERIQ_DEVICE_SAVE_8 = 'SELECT * FROM asignaciones WHERE dispositivo_id=? AND finalizada_en IS NULL FOR UPDATE';
    public const Q_AERIQ_DEVICE_SAVE_9 = 'UPDATE asignaciones SET finalizada_en=UTC_TIMESTAMP(3) WHERE dispositivo_id=? AND finalizada_en IS NULL';
    public const Q_AERIQ_DEVICE_SAVE_10 = 'UPDATE asignaciones SET finalizada_en=UTC_TIMESTAMP(3) WHERE trabajador_id=? AND finalizada_en IS NULL';
    public const Q_AERIQ_DEVICE_SAVE_11 = 'INSERT INTO asignaciones(organizacion_id,dispositivo_id,trabajador_id,campana_id) VALUES(?,?,?,?)';
    // Borrar un sensor: con mediciones reales solo se da de baja; sin ellas se borra con sus lecturas simuladas.
    public const Q_AERIQ_DEVICE_DELETE_1 = 'SELECT COALESCE(SUM(m.simulado=0),0) AS reales,COUNT(m.id) AS total FROM asignaciones a LEFT JOIN mediciones m ON m.asignacion_id=a.id WHERE a.dispositivo_id=?';
    public const Q_AERIQ_DEVICE_DELETE_2 = 'DELETE m FROM mediciones m JOIN asignaciones a ON a.id=m.asignacion_id WHERE a.dispositivo_id=?';
    public const Q_AERIQ_DEVICE_DELETE_3 = 'DELETE FROM asignaciones WHERE dispositivo_id=?';
    public const Q_AERIQ_DEVICE_DELETE_4 = 'DELETE FROM lecturas_bateria WHERE dispositivo_id=?';
    public const Q_AERIQ_DEVICE_DELETE_5 = 'DELETE FROM dispositivos WHERE id=? AND organizacion_id=?';
    public const Q_AERIQ_DEVICE_DELETE_6 = 'UPDATE dispositivos SET activo=0 WHERE id=?';
    public const Q_AERIQ_ASSIGNMENTS_1 = 'SELECT d.id,d.nombre,d.direccion_ble,a.id AS asignacion_id,a.campana_id,c.nombre AS campana,z.nombre AS zona,c.publicar,';
    public const Q_AERIQ_ASSIGNMENTS_2 = ',mo.valor_minimo AS o3_minimo,mo.valor_maximo AS o3_maximo,(SELECT valor_minimo FROM magnitudes WHERE id=12) AS temperatura_minima,(SELECT valor_maximo FROM magnitudes WHERE id=12) AS temperatura_maxima,d.simulado';
    public const Q_AERIQ_ASSIGNMENTS_3 = ' FROM asignaciones a JOIN dispositivos d ON d.id=a.dispositivo_id JOIN campanas c ON c.id=a.campana_id JOIN zonas z ON z.id=c.zona_id ';
    public const Q_AERIQ_ASSIGNMENTS_4 = ' WHERE a.organizacion_id=? AND a.trabajador_id=? AND a.finalizada_en IS NULL AND d.activo=1 AND c.activa=1 AND UTC_DATE() BETWEEN c.inicio AND c.fin';
    public const Q_AERIQ_INGEST_1 = 'SELECT t.* FROM magnitudes t JOIN modelo_magnitudes mm ON mm.magnitud_id=t.id JOIN dispositivos d ON d.modelo_id=mm.modelo_id WHERE t.id=? AND d.id=?';
    public const Q_AERIQ_INGEST_2 = 'SELECT d.*,a.id AS asignacion_id,a.trabajador_id,a.campana_id,a.iniciada_en,c.inicio,c.fin,c.activa AS campana_activa FROM dispositivos d JOIN asignaciones a ON a.dispositivo_id=d.id AND a.finalizada_en IS NULL JOIN campanas c ON c.id=a.campana_id WHERE d.id=? AND d.organizacion_id=? AND a.trabajador_id=? FOR UPDATE';
    public const Q_AERIQ_INGEST_3 = 'SELECT m.*,a.trabajador_id,a.dispositivo_id,a.campana_id FROM mediciones m JOIN asignaciones a ON a.id=m.asignacion_id WHERE m.evento=?';
    public const Q_AERIQ_INGEST_4 = 'INSERT INTO mediciones(evento,asignacion_id,magnitud_id,valor,capturada_en,latitud,longitud,precision_m,contador,rssi,simulado,valida,motivo_descarte) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?)';
    public const Q_AERIQ_DISCARD_REASON_1 = "SELECT valor FROM mediciones WHERE asignacion_id=? AND magnitud_id=? AND capturada_en<? AND capturada_en>=? AND (motivo_descarte IS NULL OR motivo_descarte<>'fuera_de_rango') ORDER BY capturada_en DESC,id DESC LIMIT 5";
    public const Q_AERIQ_WORKER_HISTORY_1 = 'SELECT m.id,m.precision_m,a.id AS asignacion_id,a.dispositivo_id,a.campana_id,m.valor,t.unidad,m.magnitud_id AS tipo,m.capturada_en,m.latitud,m.longitud,m.simulado,d.nombre AS dispositivo,c.nombre AS campana,z.nombre AS zona,';
    public const Q_AERIQ_WORKER_HISTORY_2 = ' FROM mediciones m JOIN asignaciones a ON a.id=m.asignacion_id JOIN dispositivos d ON d.id=a.dispositivo_id JOIN campanas c ON c.id=a.campana_id JOIN zonas z ON z.id=c.zona_id JOIN magnitudes t ON t.id=m.magnitud_id LEFT JOIN campana_umbrales cu ON cu.campana_id=c.id AND cu.magnitud_id=m.magnitud_id WHERE a.organizacion_id=? AND a.trabajador_id=? AND m.valida=1 ORDER BY m.capturada_en DESC,m.id DESC LIMIT 1000';
    public const Q_AERIQ_DASHBOARD_1 = 'SELECT umbral_medio_defecto AS umbral_medio,umbral_alto_defecto AS umbral_alto FROM magnitudes WHERE id=14';
    public const Q_AERIQ_DASHBOARD_2 = 'SELECT u.id,u.nombre,u.apellidos,u.email,u.telefono,u.campana_id,(SELECT nombre FROM campanas WHERE id=u.campana_id) AS campana,(u.verificado_en IS NOT NULL) AS verificado,(SELECT d.nombre FROM asignaciones x JOIN dispositivos d ON d.id=x.dispositivo_id WHERE x.trabajador_id=u.id AND x.finalizada_en IS NULL LIMIT 1) AS sensor,r.codigo AS rol,r.nombre AS rol_nombre,';
    public const Q_AERIQ_DASHBOARD_3 = ' AS puede_medir,u.activo,u.debe_cambiar_clave AS cambiar_clave,u.invitacion_expira_en FROM usuarios u JOIN roles r ON r.id=u.rol_id WHERE u.organizacion_id=?';
    public const Q_AERIQ_DASHBOARD_4 = 'u.campana_id';
    public const Q_AERIQ_DASHBOARD_5 = ' ORDER BY u.nombre';
    public const Q_AERIQ_DASHBOARD_6 = 'SELECT c.*,z.nombre AS zona,';
    public const Q_AERIQ_DASHBOARD_7 = ',';
    public const Q_AERIQ_DASHBOARD_8 = ',';
    public const Q_AERIQ_DASHBOARD_9 = ' FROM campanas c JOIN zonas z ON z.id=c.zona_id ';
    public const Q_AERIQ_DASHBOARD_10 = ' WHERE c.organizacion_id=?';
    public const Q_AERIQ_DASHBOARD_11 = 'c.id';
    public const Q_AERIQ_DASHBOARD_12 = ' ORDER BY c.inicio DESC';
    public const Q_AERIQ_DASHBOARD_13 = 'SELECT id,nombre FROM zonas WHERE organizacion_id=?';
    public const Q_AERIQ_DASHBOARD_14 = ' AND id=(SELECT zona_id FROM campanas WHERE id=';
    public const Q_AERIQ_DASHBOARD_15 = ')';
    public const Q_AERIQ_DASHBOARD_16 = '';
    public const Q_AERIQ_DASHBOARD_17 = ' ORDER BY nombre';
    public const Q_AERIQ_DASHBOARD_18 = 'SELECT codigo,nombre,descripcion FROM roles WHERE codigo=?';
    public const Q_AERIQ_DASHBOARD_19 = 'SELECT d.*,md.nombre AS modelo';
    public const Q_AERIQ_DASHBOARD_20 = ',a.trabajador_id,a.campana_id,TRIM(CONCAT(u.nombre,\' \',u.apellidos)) AS trabajador,c.nombre AS campana,(SELECT MAX(m.capturada_en) FROM mediciones m JOIN asignaciones h ON h.id=m.asignacion_id WHERE h.dispositivo_id=d.id) AS ultima_medicion,(SELECT MAX(m.recibida_en) FROM mediciones m JOIN asignaciones h ON h.id=m.asignacion_id WHERE h.dispositivo_id=d.id) AS ultima_recepcion FROM dispositivos d JOIN modelos_dispositivo md ON md.id=d.modelo_id LEFT JOIN asignaciones a ON a.dispositivo_id=d.id AND a.finalizada_en IS NULL LEFT JOIN usuarios u ON u.id=a.trabajador_id LEFT JOIN campanas c ON c.id=a.campana_id WHERE d.organizacion_id=?';
    public const Q_AERIQ_DASHBOARD_21 = ' ORDER BY d.nombre';
    public const Q_AERIQ_READINGS_1 = 'SELECT l.id,l.evento,a.dispositivo_id,a.campana_id,l.magnitud_id AS tipo,l.valor,t.unidad,l.capturada_en,l.latitud,l.longitud,l.simulado,d.nombre AS dispositivo,c.nombre AS campana,z.nombre AS zona,';
    public const Q_AERIQ_READINGS_2 = ' FROM mediciones l JOIN asignaciones a ON a.id=l.asignacion_id JOIN magnitudes t ON t.id=l.magnitud_id JOIN campanas c ON c.id=a.campana_id JOIN zonas z ON z.id=c.zona_id JOIN dispositivos d ON d.id=a.dispositivo_id LEFT JOIN campana_umbrales cu ON cu.campana_id=c.id AND cu.magnitud_id=l.magnitud_id WHERE ';
    public const Q_AERIQ_READINGS_3 = ' AND ';
    public const Q_AERIQ_READINGS_4 = ' ORDER BY l.capturada_en,l.id LIMIT 10001';
    public const Q_AERIQ_DISCARDED_1 = 'SELECT l.id,l.magnitud_id AS tipo,l.valor,t.unidad,t.valor_minimo,t.valor_maximo,t.salto_maximo,l.capturada_en,l.simulado,l.motivo_descarte,d.nombre AS dispositivo,c.nombre AS campana FROM mediciones l JOIN asignaciones a ON a.id=l.asignacion_id JOIN magnitudes t ON t.id=l.magnitud_id JOIN campanas c ON c.id=a.campana_id JOIN zonas z ON z.id=c.zona_id JOIN dispositivos d ON d.id=a.dispositivo_id WHERE ';
    public const Q_AERIQ_DISCARDED_2 = ' AND ';
    public const Q_AERIQ_DISCARDED_3 = ' ORDER BY l.capturada_en DESC,l.id DESC LIMIT 500';
    public const REPORT_VALID_FILTER = 'l.valida=1';
    public const REPORT_INVALID_FILTER = 'l.valida=0';
    public const Q_AERIQ_HEALTH_1 = 'SELECT id FROM organizaciones LIMIT 1';
    public const Q_AERIQ_MAGNITUDES_1 = 'SELECT id AS tipoMedidaId,nombre,unidad FROM magnitudes ORDER BY id';
    public const Q_AERIQ_DEVICES_1 = 'SELECT id AS dispositivoId,nombre FROM dispositivos WHERE organizacion_id=?';
    // Asistente: ozono válido agrupado por campaña y punto (4 decimales, unos 10 m), para no mover miles de lecturas.
    public const ASSISTANT_SELECT = "SELECT z.nombre AS zona,c.publicar,t.unidad,ROUND(l.latitud,4) AS lat,ROUND(l.longitud,4) AS lon,COUNT(*) AS n,AVG(l.valor) AS media,MIN(l.valor) AS minimo,MAX(l.valor) AS maximo,MAX(l.capturada_en) AS ultima,SUBSTRING_INDEX(GROUP_CONCAT(l.valor ORDER BY l.capturada_en DESC,l.id DESC),',',1) AS ultimo_valor,";
    public const ASSISTANT_PUBLIC = '(c.publicar=1 AND l.latitud IS NOT NULL AND l.longitud IS NOT NULL)';
    public const ASSISTANT_FROM = 'l.capturada_en>=?';
    public const ASSISTANT_TO = 'l.capturada_en<?';
    public const ASSISTANT_NEAR = 'l.latitud BETWEEN ? AND ? AND l.longitud BETWEEN ? AND ?';
    public const ASSISTANT_GROUP = ' GROUP BY c.id,z.nombre,c.publicar,t.unidad,lat,lon,umbral_medio,umbral_alto ORDER BY ultima DESC LIMIT 3000';
    public const Q_AERIQ_MAP_DATA_1 = 'SELECT l.id,l.valor,t.unidad,l.capturada_en,l.latitud,l.longitud,l.simulado,z.nombre AS zona,c.id AS campaignId,c.radio_m,';
    public const Q_AERIQ_MAP_DATA_2 = ' FROM mediciones l JOIN asignaciones a ON a.id=l.asignacion_id JOIN magnitudes t ON t.id=l.magnitud_id JOIN campanas c ON c.id=a.campana_id JOIN zonas z ON z.id=c.zona_id ';
    public const Q_AERIQ_MAP_DATA_3 = ' WHERE ';
    public const Q_AERIQ_MAP_DATA_4 = ' AND ';
    // Solo la lectura más reciente de cada celda de unos 2,5 m por campaña: el mapa ya descarta las repetidas a menos de 5 m
    // (AeriqDomain.support), y así un sensor quieto durante horas no llena el cupo y deja fuera los recorridos.
    public const MAP_CELL_RANK = ',ROW_NUMBER() OVER (PARTITION BY c.id,FLOOR(l.latitud*40000),FLOOR(l.longitud*40000) ORDER BY l.capturada_en DESC,l.id DESC) AS celda_orden';
    public const MAP_CELL_OPEN = 'SELECT * FROM (';
    public const MAP_CELL_CLOSE = ') l WHERE l.celda_orden=1 ORDER BY l.capturada_en DESC,l.id DESC LIMIT ';
    public const Q_AERIQ_REQUEST_1 = 'SELECT id,codigo,nombre,mide_superficie FROM servicios WHERE codigo=? AND activo=1';
    public const Q_AERIQ_REQUEST_2 = 'SELECT id,nombre FROM tipos_organizacion WHERE codigo=? AND activo=1';
    public const Q_AERIQ_REQUEST_3 = 'SELECT id,nombre FROM objetivos_medicion WHERE activo=1 AND codigo IN (';
    public const Q_AERIQ_REQUEST_4 = ',';
    public const Q_AERIQ_REQUEST_5 = '?';
    public const Q_AERIQ_REQUEST_6 = ')';
    public const Q_AERIQ_REQUEST_7 = 'INSERT INTO solicitudes(servicio_id,tipo_organizacion_id,estado_id,entidad,contacto,email,telefono,municipio,provincia,zona,superficie,duracion,inicio_deseado,necesidades) VALUES(?,?,(SELECT id FROM estados_solicitud ORDER BY orden LIMIT 1),?,?,?,?,?,?,?,?,?,?,?)';
    public const Q_AERIQ_REQUEST_8 = 'INSERT INTO solicitud_objetivos(solicitud_id,objetivo_id) VALUES(?,?)';
    public const Q_AERIQ_REQUEST_9 = 'INSERT INTO solicitudes_historial(solicitud_id,estado_id,usuario_id) SELECT id,estado_id,NULL FROM solicitudes WHERE id=?';
    public const Q_AERIQ_REQUEST_CATALOGS_1 = 'SELECT codigo,nombre,descripcion,mide_superficie FROM servicios WHERE activo=1 ORDER BY orden,id';
    public const Q_AERIQ_REQUEST_CATALOGS_2 = 'SELECT codigo,nombre FROM tipos_organizacion WHERE activo=1 ORDER BY orden,id';
    public const Q_AERIQ_REQUEST_CATALOGS_3 = 'SELECT codigo,nombre FROM objetivos_medicion WHERE activo=1 ORDER BY orden,id';
    public const Q_AERIQ_REQUEST_CATALOGS_4 = 'SELECT codigo,nombre FROM resultados_solicitud WHERE activo=1 ORDER BY orden,id';
    public const Q_AERIQ_REQUEST_10 = 'INSERT INTO solicitud_resultados(solicitud_id,resultado_id) VALUES(?,?)';
    public const Q_AERIQ_REQUESTS_1 = 'SELECT s.*,sv.codigo AS servicio,sv.nombre AS servicio_nombre,t.codigo AS tipo_organizacion,t.nombre AS tipo_organizacion_nombre,e.codigo AS estado,e.nombre AS estado_nombre FROM solicitudes s JOIN servicios sv ON sv.id=s.servicio_id LEFT JOIN tipos_organizacion t ON t.id=s.tipo_organizacion_id JOIN estados_solicitud e ON e.id=s.estado_id ORDER BY s.recibida_en DESC,s.id DESC LIMIT 1000';
    public const Q_AERIQ_REQUESTS_2 = 'SELECT codigo,nombre,final FROM estados_solicitud ORDER BY orden';
    public const Q_AERIQ_REQUEST_STATUS_1 = 'SELECT id,codigo,nombre,orden,final FROM estados_solicitud WHERE codigo=?';
    public const Q_AERIQ_REQUEST_STATUS_2 = 'SELECT s.estado_id,e.orden,e.final,e.nombre FROM solicitudes s JOIN estados_solicitud e ON e.id=s.estado_id WHERE s.id=? FOR UPDATE';
    public const Q_AERIQ_REQUEST_STATUS_3 = 'UPDATE solicitudes SET estado_id=? WHERE id=?';
    public const Q_AERIQ_REQUEST_STATUS_4 = 'INSERT INTO solicitudes_historial(solicitud_id,estado_id,usuario_id) VALUES(?,?,?)';
    public const Q_AERIQ_REQUEST_REOPEN_1 = "SELECT id FROM estados_solicitud WHERE codigo='en_revision'";
    public const Q_AERIQ_REQUEST_REOPEN_2 = 'SELECT id FROM estados_solicitud WHERE final=0 ORDER BY orden DESC LIMIT 1';
    public const Q_AERIQ_REQUEST_REOPEN_3 = 'SELECT e.final FROM solicitudes s JOIN estados_solicitud e ON e.id=s.estado_id WHERE s.id=? FOR UPDATE';
    public const Q_AERIQ_REQUEST_REOPEN_4 = 'UPDATE solicitudes SET estado_id=? WHERE id=?';
    public const Q_AERIQ_REQUEST_REOPEN_5 = 'INSERT INTO solicitudes_historial(solicitud_id,estado_id,usuario_id) VALUES(?,?,?)';
    public const Q_AERIQ_REQUEST_NOTIFY_1 = 'SELECT s.id,s.email,s.contacto,s.entidad,sv.nombre AS servicio,e.codigo,e.nombre AS estado FROM solicitudes s JOIN servicios sv ON sv.id=s.servicio_id JOIN estados_solicitud e ON e.id=s.estado_id WHERE s.id=?';
}
