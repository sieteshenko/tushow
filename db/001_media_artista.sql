-- Crea media_artista usando el mismo tipo que artistas.id (INT, INT UNSIGNED, BIGINT...).
SET @tipo_id = (
  SELECT COLUMN_TYPE
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'artistas'
    AND COLUMN_NAME = 'id'
);

SET @crear = CONCAT(
  'CREATE TABLE IF NOT EXISTS media_artista (',
  '  id             BIGINT       NOT NULL AUTO_INCREMENT,',
  '  artista_id     ', @tipo_id, ' NOT NULL,',
  '  tipo           VARCHAR(10)  NOT NULL,',
  '  archivo        VARCHAR(64)  NOT NULL,',
  '  content_type   VARCHAR(50)  NOT NULL,',
  '  tamano_bytes   BIGINT       NOT NULL,',
  '  orden          INT          NOT NULL,',
  '  fecha_creacion TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,',
  '  PRIMARY KEY (id),',
  '  UNIQUE KEY uk_media_archivo (archivo),',
  '  KEY idx_media_artista (artista_id, orden),',
  '  CONSTRAINT fk_media_artista FOREIGN KEY (artista_id)',
  '    REFERENCES artistas (id) ON DELETE CASCADE',
  ')'
);

PREPARE crear_media FROM @crear;
EXECUTE crear_media;
DEALLOCATE PREPARE crear_media;

-- Comprobación: artista_id debe tener el mismo tipo que artistas.id
SELECT TABLE_NAME, COLUMN_NAME, COLUMN_TYPE
FROM information_schema.COLUMNS
WHERE TABLE_SCHEMA = DATABASE()
  AND ((TABLE_NAME = 'artistas' AND COLUMN_NAME = 'id')
    OR (TABLE_NAME = 'media_artista' AND COLUMN_NAME = 'artista_id'));
