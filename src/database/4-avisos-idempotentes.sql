-- Migración no destructiva: ejecutar una vez antes de publicar Android actualizado.
USE `jcatsen_pbio`;
CREATE TABLE IF NOT EXISTS aviso_peticiones (
  autor_id BIGINT UNSIGNED NOT NULL,
  peticion_uuid CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  contenido_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  aviso_id BIGINT UNSIGNED NULL,
  PRIMARY KEY (autor_id, peticion_uuid),
  CONSTRAINT fk_peticion_autor FOREIGN KEY (autor_id) REFERENCES usuarios(id) ON DELETE CASCADE,
  CONSTRAINT fk_peticion_aviso FOREIGN KEY (aviso_id) REFERENCES avisos(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
