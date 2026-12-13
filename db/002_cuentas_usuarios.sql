-- =====================================================================
-- SHOW*BOOK: cuentas de usuario, perfiles, sesiones y revisión de cambios
-- Ejecutar en DBeaver con "Execute SQL Script" (Alt+X), con la base activa y SIN texto seleccionado.
-- Cada sentencia ocupa una sola línea para que DBeaver no la corte.
-- Solo agrega tablas y columnas; se puede ejecutar más de una vez.
-- =====================================================================

-- Tipo real de artistas.id (INT, BIGINT, UNSIGNED...)
SET @tipo_artista = (SELECT COLUMN_TYPE FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'artistas' AND COLUMN_NAME = 'id');

-- 1. Usuarios
CREATE TABLE IF NOT EXISTS usuarios (id BIGINT NOT NULL AUTO_INCREMENT, correo VARCHAR(190) NOT NULL, nombre VARCHAR(120) NOT NULL, password_hash VARCHAR(100) NULL, google_sub VARCHAR(64) NULL, correo_verificado TINYINT(1) NOT NULL DEFAULT 0, rol VARCHAR(20) NOT NULL DEFAULT 'BASICO', fecha_creacion TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP, ultimo_acceso TIMESTAMP NULL, PRIMARY KEY (id), UNIQUE KEY uk_usuarios_correo (correo), UNIQUE KEY uk_usuarios_google (google_sub));

-- 2. Tokens de verificación y recuperación (solo se guarda el hash)
CREATE TABLE IF NOT EXISTS tokens_usuario (id BIGINT NOT NULL AUTO_INCREMENT, usuario_id BIGINT NOT NULL, tipo VARCHAR(20) NOT NULL, token_hash CHAR(64) NOT NULL, expira DATETIME NOT NULL, usado TINYINT(1) NOT NULL DEFAULT 0, PRIMARY KEY (id), UNIQUE KEY uk_tokens_hash (token_hash), KEY idx_tokens_usuario (usuario_id, tipo), CONSTRAINT fk_tokens_usuario FOREIGN KEY (usuario_id) REFERENCES usuarios (id) ON DELETE CASCADE);

-- 3. Dueño de cada artista y de cada reserva
SET @s = IF((SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'artistas' AND COLUMN_NAME = 'usuario_id') = 0, 'ALTER TABLE artistas ADD COLUMN usuario_id BIGINT NULL, ADD KEY idx_artistas_usuario (usuario_id), ADD CONSTRAINT fk_artistas_usuario FOREIGN KEY (usuario_id) REFERENCES usuarios (id) ON DELETE SET NULL', 'SELECT ''artistas.usuario_id ya existe''');
PREPARE p FROM @s;
EXECUTE p;
DEALLOCATE PREPARE p;

SET @s = IF((SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'reservas' AND COLUMN_NAME = 'usuario_id') = 0, 'ALTER TABLE reservas ADD COLUMN usuario_id BIGINT NULL, ADD KEY idx_reservas_usuario (usuario_id), ADD CONSTRAINT fk_reservas_usuario FOREIGN KEY (usuario_id) REFERENCES usuarios (id) ON DELETE SET NULL', 'SELECT ''reservas.usuario_id ya existe''');
PREPARE p FROM @s;
EXECUTE p;
DEALLOCATE PREPARE p;

-- 4. Fotos y videos pendientes de revisión
SET @s = IF((SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'media_artista' AND COLUMN_NAME = 'estado') = 0, 'ALTER TABLE media_artista ADD COLUMN estado VARCHAR(12) NOT NULL DEFAULT ''PUBLICADO''', 'SELECT ''media_artista.estado ya existe''');
PREPARE p FROM @s;
EXECUTE p;
DEALLOCATE PREPARE p;

-- 5. Cambios de perfil pendientes de revisión (artista_id con el mismo tipo que artistas.id)
SET @s = CONCAT('CREATE TABLE IF NOT EXISTS cambios_artista (id BIGINT NOT NULL AUTO_INCREMENT, artista_id ', @tipo_artista, ' NOT NULL, nombre_artistico VARCHAR(255) NULL, biografia TEXT NULL, region VARCHAR(255) NULL, comuna VARCHAR(255) NULL, icono VARCHAR(255) NULL, categoria VARCHAR(255) NULL, foto_archivo VARCHAR(64) NULL, estado VARCHAR(12) NOT NULL DEFAULT ''PENDIENTE'', motivo_rechazo VARCHAR(500) NULL, fecha_creacion TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP, fecha_revision TIMESTAMP NULL, PRIMARY KEY (id), KEY idx_cambios_artista (artista_id, estado), CONSTRAINT fk_cambios_artista FOREIGN KEY (artista_id) REFERENCES artistas (id) ON DELETE CASCADE)');
PREPARE p FROM @s;
EXECUTE p;
DEALLOCATE PREPARE p;

-- 6. Sesiones (esquema oficial de Spring Session para MySQL)
CREATE TABLE IF NOT EXISTS SPRING_SESSION (PRIMARY_ID CHAR(36) NOT NULL, SESSION_ID CHAR(36) NOT NULL, CREATION_TIME BIGINT NOT NULL, LAST_ACCESS_TIME BIGINT NOT NULL, MAX_INACTIVE_INTERVAL INT NOT NULL, EXPIRY_TIME BIGINT NOT NULL, PRINCIPAL_NAME VARCHAR(100), CONSTRAINT SPRING_SESSION_PK PRIMARY KEY (PRIMARY_ID), UNIQUE KEY SPRING_SESSION_IX1 (SESSION_ID), KEY SPRING_SESSION_IX2 (EXPIRY_TIME), KEY SPRING_SESSION_IX3 (PRINCIPAL_NAME)) ENGINE=InnoDB ROW_FORMAT=DYNAMIC;

CREATE TABLE IF NOT EXISTS SPRING_SESSION_ATTRIBUTES (SESSION_PRIMARY_ID CHAR(36) NOT NULL, ATTRIBUTE_NAME VARCHAR(200) NOT NULL, ATTRIBUTE_BYTES BLOB NOT NULL, CONSTRAINT SPRING_SESSION_ATTRIBUTES_PK PRIMARY KEY (SESSION_PRIMARY_ID, ATTRIBUTE_NAME), CONSTRAINT SPRING_SESSION_ATTRIBUTES_FK FOREIGN KEY (SESSION_PRIMARY_ID) REFERENCES SPRING_SESSION (PRIMARY_ID) ON DELETE CASCADE) ENGINE=InnoDB ROW_FORMAT=DYNAMIC;

-- Comprobación: deben aparecer 8 filas (5 tablas nuevas + 3 columnas nuevas).
SELECT TABLE_NAME, COLUMN_NAME, COLUMN_TYPE FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND ((TABLE_NAME IN ('artistas', 'reservas') AND COLUMN_NAME = 'usuario_id') OR (TABLE_NAME = 'media_artista' AND COLUMN_NAME = 'estado') OR (TABLE_NAME IN ('usuarios', 'tokens_usuario', 'cambios_artista', 'SPRING_SESSION', 'SPRING_SESSION_ATTRIBUTES') AND ORDINAL_POSITION = 1)) ORDER BY TABLE_NAME;
