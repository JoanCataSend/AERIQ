# Fichero: 3-actualizar.sql
# Autor: Codigo Norte
# Descripción: Actualización no destructiva de una base con datos al esquema actual.
# Fecha: 2026-09-25
# Copyright (c) 2026 Codigo Norte
-- =====================================================================
-- AERIQ · 3-actualizar.sql
-- Pone al día una base que ya tiene datos, SIN borrar nada, con los cambios
-- de estructura posteriores a 1-instalar.sql (noviembre de 2026):
--   · HU35: rangos realistas y salto máximo por magnitud, y motivo de
--     descarte en las mediciones (las descartadas se guardan como no válidas).
--   · HU36: tablas de avisos entre personas (estados_aviso, avisos,
--     aviso_mensajes).
--   · Mensajes desde Android sin duplicados (aviso_peticiones).
--   · Chat de las solicitudes: respuestas desde el panel y mensajes del solicitante
--     desde su enlace (solicitud_respuestas, solicitudes.clave_chat y visto_admin_en).
--   · Solicitudes: catálogo de resultados o informes pedidos
--     (resultados_solicitud, solicitud_resultados) y vista_solicitudes.
--   · T77: usuarios.invitacion_avisada_en (aviso de invitación caducada).
-- Se importa en phpMyAdmin con la base seleccionada. Se puede repetir.
-- En una instalación nueva no hace falta: 1-instalar.sql ya lo incluye.
-- =====================================================================
SET NAMES utf8mb4;
SET time_zone = '+00:00';

-- ------------------------------------------------------------ HU35 · Mediciones descartadas
ALTER TABLE magnitudes ADD COLUMN IF NOT EXISTS salto_maximo DOUBLE NULL AFTER umbral_alto_defecto;
ALTER TABLE magnitudes DROP CONSTRAINT IF EXISTS magnitud_salto;
ALTER TABLE magnitudes ADD CONSTRAINT magnitud_salto CHECK (salto_maximo IS NULL OR salto_maximo > 0);
UPDATE magnitudes SET valor_minimo=0,valor_maximo=500,salto_maximo=100 WHERE id=14;
UPDATE magnitudes SET valor_minimo=-20,valor_maximo=70,salto_maximo=10 WHERE id=12;
ALTER TABLE mediciones ADD COLUMN IF NOT EXISTS motivo_descarte VARCHAR(20) NULL AFTER valida;
-- Las lecturas guardadas como válidas que quedan fuera del rango nuevo (p. ej. 900 ppb de un sensor sin calibrar)
-- pasan a no válidas con su motivo: no se borran, pero dejan de salir en mapas e informes, como las nuevas.
UPDATE mediciones m JOIN magnitudes t ON t.id=m.magnitud_id SET m.valida=0,m.motivo_descarte='fuera_de_rango'
 WHERE m.valida=1 AND (m.valor<t.valor_minimo OR m.valor>t.valor_maximo);
-- Las lecturas no válidas anteriores no tenían motivo: se marcan como fuera de rango si lo están.
UPDATE mediciones m JOIN magnitudes t ON t.id=m.magnitud_id SET m.motivo_descarte='fuera_de_rango'
 WHERE m.valida=0 AND m.motivo_descarte IS NULL AND (m.valor<t.valor_minimo OR m.valor>t.valor_maximo);
UPDATE mediciones SET motivo_descarte='anomala' WHERE valida=0 AND motivo_descarte IS NULL;
ALTER TABLE mediciones DROP CONSTRAINT IF EXISTS medicion_descarte;
ALTER TABLE mediciones ADD CONSTRAINT medicion_descarte CHECK ((valida = 1 AND motivo_descarte IS NULL) OR (valida = 0 AND motivo_descarte IN ('fuera_de_rango','anomala')));
CREATE OR REPLACE VIEW vista_mediciones AS
 SELECT m.id,m.capturada_en AS fecha_utc,o.nombre AS organizacion,
 c.nombre AS campana,z.nombre AS zona,d.nombre AS dispositivo,
 CONCAT(u.nombre,' ',u.apellidos) AS trabajador,
 t.nombre AS magnitud,m.valor,t.unidad,m.latitud,m.longitud,
 IF(m.simulado,'Simulado','Real') AS origen,
 IF(m.valida,'Válida',CONCAT('Descartada: ',CASE m.motivo_descarte WHEN 'fuera_de_rango' THEN 'fuera de rango' WHEN 'anomala' THEN 'anómala' ELSE 'sin motivo' END)) AS validacion
 FROM mediciones m JOIN asignaciones a ON a.id=m.asignacion_id
 JOIN organizaciones o ON o.id=a.organizacion_id JOIN campanas c ON c.id=a.campana_id
 JOIN zonas z ON z.id=c.zona_id
 JOIN dispositivos d ON d.id=a.dispositivo_id JOIN usuarios u ON u.id=a.trabajador_id
 JOIN magnitudes t ON t.id=m.magnitud_id;

-- ------------------------------------------------------------ HU36 · Avisos entre personas
-- ============================================================ Avisos entre personas (HU36)
-- Conversaciones tipo solicitud entre dos cuentas de la misma organización: el admin principal con
-- admins y operadores; el admin de campaña con los operadores de su campaña (y con el admin principal).
-- Quién puede escribir a quién lo decide el servidor (server/Avisos.php), no el formulario.
CREATE TABLE IF NOT EXISTS estados_aviso (
 id TINYINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
 codigo VARCHAR(30) NOT NULL UNIQUE,
 nombre VARCHAR(60) NOT NULL,
 orden TINYINT UNSIGNED NOT NULL,
 final BOOLEAN NOT NULL DEFAULT FALSE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
INSERT IGNORE INTO estados_aviso (id,codigo,nombre,orden,final) VALUES
 (1,'abierto','Abierto',1,0),
 (2,'respondido','Respondido',2,0),
 (3,'cerrado','Cerrado',3,1);

CREATE TABLE IF NOT EXISTS avisos (
 id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
 organizacion_id BIGINT UNSIGNED NOT NULL,
 creado_por BIGINT UNSIGNED NOT NULL,
 destinatario_id BIGINT UNSIGNED NOT NULL,
 asunto VARCHAR(160) NOT NULL,
 estado_id TINYINT UNSIGNED NOT NULL DEFAULT 1,
 creado_en DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 actualizado_en DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 -- Última vez que cada parte abrió la conversación: lo que llegó después es «nuevo».
 visto_creador_en DATETIME(3) NULL,
 visto_destinatario_en DATETIME(3) NULL,
 FOREIGN KEY (creado_por,organizacion_id) REFERENCES usuarios(id,organizacion_id),
 FOREIGN KEY (destinatario_id,organizacion_id) REFERENCES usuarios(id,organizacion_id),
 FOREIGN KEY (estado_id) REFERENCES estados_aviso(id),
 CHECK (creado_por <> destinatario_id),
 INDEX (creado_por,actualizado_en), INDEX (destinatario_id,actualizado_en)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS aviso_mensajes (
 id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
 aviso_id BIGINT UNSIGNED NOT NULL,
 autor_id BIGINT UNSIGNED NOT NULL,
 texto TEXT NOT NULL,
 creado_en DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 FOREIGN KEY (aviso_id) REFERENCES avisos(id) ON DELETE CASCADE,
 FOREIGN KEY (autor_id) REFERENCES usuarios(id),
 INDEX (aviso_id,creado_en)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ------------------------------------------------------------ Solicitudes · resultados o informes pedidos
CREATE TABLE IF NOT EXISTS resultados_solicitud (
 id TINYINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
 codigo VARCHAR(30) NOT NULL UNIQUE,
 nombre VARCHAR(80) NOT NULL,
 orden TINYINT UNSIGNED NOT NULL DEFAULT 0,
 activo BOOLEAN NOT NULL DEFAULT TRUE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
INSERT IGNORE INTO resultados_solicitud (id,codigo,nombre,orden) VALUES
 (1,'informe_tecnico','Informe técnico con conclusiones',1),
 (2,'datos_csv','Datos de medición descargables (CSV)',2),
 (3,'mapa','Mapa de la zona medida',3),
 (4,'evolucion','Evolución temporal y picos',4),
 (5,'otro','Otro',5);
CREATE TABLE IF NOT EXISTS solicitud_resultados (
 solicitud_id BIGINT UNSIGNED NOT NULL,
 resultado_id TINYINT UNSIGNED NOT NULL,
 PRIMARY KEY (solicitud_id,resultado_id),
 FOREIGN KEY (solicitud_id) REFERENCES solicitudes(id) ON DELETE CASCADE,
 FOREIGN KEY (resultado_id) REFERENCES resultados_solicitud(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE OR REPLACE VIEW vista_solicitudes AS
 SELECT s.id,s.recibida_en,sv.nombre AS servicio,t.nombre AS tipo_organizacion,e.nombre AS estado,
 s.entidad,s.contacto,s.email,s.telefono,s.municipio,s.provincia,s.zona,s.superficie,s.duracion,s.inicio_deseado,
 (SELECT GROUP_CONCAT(o.nombre ORDER BY o.orden SEPARATOR ', ') FROM solicitud_objetivos so
  JOIN objetivos_medicion o ON o.id=so.objetivo_id WHERE so.solicitud_id=s.id) AS objetivos,
 (SELECT GROUP_CONCAT(r.nombre ORDER BY r.orden SEPARATOR ', ') FROM solicitud_resultados sr
  JOIN resultados_solicitud r ON r.id=sr.resultado_id WHERE sr.solicitud_id=s.id) AS resultados,
 (SELECT MAX(h.cambiado_en) FROM solicitudes_historial h WHERE h.solicitud_id=s.id) AS ultimo_cambio
 FROM solicitudes s JOIN servicios sv ON sv.id=s.servicio_id
 LEFT JOIN tipos_organizacion t ON t.id=s.tipo_organizacion_id
 JOIN estados_solicitud e ON e.id=s.estado_id;

-- ------------------------------------------------------------ Respuestas a solicitudes desde el panel
-- Respuestas que el admin principal escribe al solicitante desde el panel; cada una sale por correo.
CREATE TABLE IF NOT EXISTS solicitud_respuestas (
 id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
 solicitud_id BIGINT UNSIGNED NOT NULL,
 usuario_id BIGINT UNSIGNED NULL,
 mensaje TEXT NOT NULL,
 enviada_en DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 correo_enviado BOOLEAN NOT NULL DEFAULT FALSE,
 FOREIGN KEY (solicitud_id) REFERENCES solicitudes(id) ON DELETE CASCADE,
 FOREIGN KEY (usuario_id) REFERENCES usuarios(id) ON DELETE SET NULL,
 INDEX (solicitud_id,enviada_en)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
-- Chat con el solicitante: quién escribe cada mensaje, enlace privado de la solicitud y último visto del admin.
ALTER TABLE solicitud_respuestas ADD COLUMN IF NOT EXISTS de_solicitante BOOLEAN NOT NULL DEFAULT FALSE AFTER mensaje;
ALTER TABLE solicitudes ADD COLUMN IF NOT EXISTS clave_chat CHAR(48) NULL AFTER recibida_en;
ALTER TABLE solicitudes ADD COLUMN IF NOT EXISTS visto_admin_en DATETIME NULL AFTER clave_chat;
CREATE UNIQUE INDEX IF NOT EXISTS clave_chat ON solicitudes (clave_chat);
-- Respuestas por correo del solicitante (leídas del buzón): su Message-ID, para no guardarlas dos veces.
ALTER TABLE solicitud_respuestas ADD COLUMN IF NOT EXISTS id_correo VARCHAR(255) NULL AFTER correo_enviado;
CREATE UNIQUE INDEX IF NOT EXISTS id_correo ON solicitud_respuestas (id_correo);

-- ------------------------------------------------------------ Mensajes desde Android sin duplicados
CREATE TABLE IF NOT EXISTS aviso_peticiones (
  autor_id BIGINT UNSIGNED NOT NULL,
  peticion_uuid CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  contenido_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  aviso_id BIGINT UNSIGNED NULL,
  PRIMARY KEY (autor_id, peticion_uuid),
  CONSTRAINT fk_peticion_autor FOREIGN KEY (autor_id) REFERENCES usuarios(id) ON DELETE CASCADE,
  CONSTRAINT fk_peticion_aviso FOREIGN KEY (aviso_id) REFERENCES avisos(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ------------------------------------------------------------ Radio de interpolación hasta 100 m (T61)
-- El CHECK antiguo (20-50 m) no tenía nombre: se busca por su condición, se quita y se crea con nombre.
SET @radio_check := (SELECT CONSTRAINT_NAME FROM information_schema.CHECK_CONSTRAINTS WHERE CONSTRAINT_SCHEMA=DATABASE() AND TABLE_NAME='campanas' AND CHECK_CLAUSE LIKE '%radio_m%' LIMIT 1);
SET @radio_sql := IF(@radio_check IS NULL,'SELECT 1',CONCAT('ALTER TABLE campanas DROP CONSTRAINT `',@radio_check,'`'));
PREPARE radio_stmt FROM @radio_sql; EXECUTE radio_stmt; DEALLOCATE PREPARE radio_stmt;
ALTER TABLE campanas ADD CONSTRAINT campana_radio CHECK (radio_m BETWEEN 20 AND 100);

-- ------------------------------------------------------------ Estado de las cuentas (mismos cinco que el panel)
-- Distingue la invitación caducada de la pendiente y la cuenta sin activar de la desactivada.
CREATE OR REPLACE VIEW vista_usuarios AS
 SELECT u.id,CONCAT(u.nombre,' ',u.apellidos) AS nombre,u.email,
 o.nombre AS organizacion,r.nombre AS rol,
 CASE WHEN u.debe_cambiar_clave AND u.invitacion_expira_en<UTC_TIMESTAMP() THEN 'Invitación caducada'
      WHEN u.debe_cambiar_clave THEN 'Invitación pendiente'
      WHEN u.activo THEN 'Activa'
      WHEN u.verificado_en IS NULL THEN 'Sin activar' ELSE 'Desactivada' END AS estado,
 (SELECT GROUP_CONCAT(i.proveedor) FROM identidades_externas i WHERE i.usuario_id=u.id) AS accesos_externos
 FROM usuarios u JOIN roles r ON r.id=u.rol_id
 LEFT JOIN organizaciones o ON o.id=u.organizacion_id;

-- ------------------------------------------------------------ T77: aviso de invitación caducada
-- Marca cuándo se avisó por correo al admin de que la invitación de una cuenta caducó (solo se avisa una vez).
ALTER TABLE usuarios ADD COLUMN IF NOT EXISTS invitacion_avisada_en DATETIME NULL AFTER invitacion_expira_en;

SELECT 'Base actualizada' AS resultado,
 (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE() AND TABLE_TYPE='BASE TABLE') AS tablas;
