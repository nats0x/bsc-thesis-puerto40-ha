-- Schema of the mini-TOS
-- Run once as MINITOS through the TOSAPP service

SET DEFINE OFF
SET ECHO OFF
WHENEVER SQLERROR EXIT FAILURE ROLLBACK

CREATE TABLE buque (
  id NUMBER(6) CONSTRAINT buque_pk PRIMARY KEY,
  nombre VARCHAR2(60) NOT NULL,
  imo VARCHAR2(7) NOT NULL CONSTRAINT buque_imo_uk UNIQUE,
  naviera VARCHAR2(30) NOT NULL,
  eslora_m NUMBER(4) NOT NULL
);

CREATE TABLE escala (
  id NUMBER(8) CONSTRAINT escala_pk PRIMARY KEY,
  buque_id NUMBER(6) NOT NULL CONSTRAINT escala_buque_fk REFERENCES buque (id),
  viaje VARCHAR2(12) NOT NULL CONSTRAINT escala_viaje_uk UNIQUE,
  desde_m NUMBER(4) NOT NULL,
  hasta_m NUMBER(4) NOT NULL,
  atraque DATE NOT NULL,
  salida DATE NOT NULL,
  mov_previstos NUMBER(6) NOT NULL,
  mov_hechos NUMBER(6) DEFAULT 0 NOT NULL,
  CONSTRAINT escala_muelle_ck CHECK (desde_m < hasta_m),
  CONSTRAINT escala_horas_ck CHECK (atraque < salida)
);

CREATE TABLE grua (
  nombre VARCHAR2(6) CONSTRAINT grua_pk PRIMARY KEY,
  posicion_m NUMBER(4) NOT NULL,
  estado VARCHAR2(12) NOT NULL CONSTRAINT grua_estado_ck CHECK (estado IN ('TRABAJANDO', 'LIBRE')),
  escala_id NUMBER(8) CONSTRAINT grua_escala_fk REFERENCES escala (id)
);

-- In the yard or on board, never both
CREATE TABLE contenedor (
  codigo VARCHAR2(11) CONSTRAINT contenedor_pk PRIMARY KEY,
  tipo VARCHAR2(4) NOT NULL,
  peso_kg NUMBER(6) NOT NULL,
  puerto_descarga VARCHAR2(5) NOT NULL,
  bloque VARCHAR2(1),
  escala_id NUMBER(8) CONSTRAINT contenedor_escala_fk REFERENCES escala (id),
  bahia NUMBER(3) NOT NULL,
  fila NUMBER(2) NOT NULL,
  altura NUMBER(2) NOT NULL,
  CONSTRAINT contenedor_sitio_ck CHECK ((bloque IS NOT NULL AND escala_id IS NULL)
    OR (bloque IS NULL AND escala_id IS NOT NULL))
);

CREATE INDEX contenedor_patio_ix ON contenedor (bloque, bahia, fila);
CREATE INDEX contenedor_escala_ix ON contenedor (escala_id);

-- KEEP for Application Continuity replays
CREATE SEQUENCE orden_seq START WITH 184300 CACHE 20 KEEP;

CREATE TABLE orden_trabajo (
  numero NUMBER(10) CONSTRAINT orden_pk PRIMARY KEY,
  contenedor VARCHAR2(11) NOT NULL,
  movimiento VARCHAR2(10) NOT NULL CONSTRAINT orden_movimiento_ck CHECK (movimiento IN ('DESCARGA', 'CARGA', 'TRASLADO')),
  bloque VARCHAR2(1) NOT NULL,
  equipo VARCHAR2(6),
  estado VARCHAR2(10) DEFAULT 'PENDIENTE' NOT NULL CONSTRAINT orden_estado_ck CHECK (estado IN ('PENDIENTE', 'ENVIADA', 'CONFIRMADA', 'FALLIDA')),
  creada TIMESTAMP DEFAULT SYSTIMESTAMP NOT NULL,
  enviada TIMESTAMP,
  confirmada TIMESTAMP,
  servidor VARCHAR2(20) NOT NULL,
  CONSTRAINT orden_contenedor_fk FOREIGN KEY (contenedor) REFERENCES contenedor (codigo)
);

CREATE INDEX orden_estado_ix ON orden_trabajo (estado, creada);

-- Rejects an interchange sent twice
CREATE TABLE edi_mensaje (
  id NUMBER GENERATED ALWAYS AS IDENTITY CONSTRAINT edi_mensaje_pk PRIMARY KEY,
  emisor VARCHAR2(35 CHAR) NOT NULL,
  referencia VARCHAR2(14 CHAR) NOT NULL,
  tipo VARCHAR2(6 CHAR) NOT NULL,
  fichero VARCHAR2(120 CHAR) NOT NULL,
  contenedores NUMBER(5) NOT NULL,
  viaje VARCHAR2(17 CHAR),
  recibido TIMESTAMP DEFAULT SYSTIMESTAMP NOT NULL,
  servidor VARCHAR2(20) NOT NULL,
  CONSTRAINT edi_mensaje_uk UNIQUE (emisor, referencia)
);

CREATE TABLE edi_rechazo (
  id NUMBER GENERATED ALWAYS AS IDENTITY CONSTRAINT edi_rechazo_pk PRIMARY KEY,
  fichero VARCHAR2(120 CHAR) NOT NULL,
  emisor VARCHAR2(35 CHAR),
  referencia VARCHAR2(14 CHAR),
  motivo VARCHAR2(200 CHAR) NOT NULL,
  instante TIMESTAMP DEFAULT SYSTIMESTAMP NOT NULL,
  servidor VARCHAR2(20) NOT NULL
);

-- P5 test, one row per transaction
CREATE TABLE prueba_tx (
  n NUMBER(12) CONSTRAINT prueba_tx_pk PRIMARY KEY,
  instante TIMESTAMP DEFAULT SYSTIMESTAMP NOT NULL,
  instancia VARCHAR2(16) NOT NULL,
  servidor VARCHAR2(20) NOT NULL
);

-- State of the P5 and P7 generators
CREATE TABLE prueba_ctrl (
  prueba VARCHAR2(3) CONSTRAINT prueba_ctrl_pk PRIMARY KEY,
  activa NUMBER(1) DEFAULT 0 NOT NULL,
  cerrada NUMBER(1) DEFAULT 0 NOT NULL,
  servidor VARCHAR2(20),
  inicio TIMESTAMP,
  ejecucion VARCHAR2(20),
  confirmados NUMBER(12) DEFAULT 0 NOT NULL,
  fallidos NUMBER(12) DEFAULT 0 NOT NULL,
  hueco_ms NUMBER(12) DEFAULT 0 NOT NULL,
  actualizado TIMESTAMP,
  v_instante TIMESTAMP,
  v_leidos NUMBER(12),
  v_distintos NUMBER(12),
  v_repetidos NUMBER(12),
  v_perdidos NUMBER(12),
  v_detalle VARCHAR2(200 CHAR)
);

INSERT INTO prueba_ctrl (prueba) VALUES ('P5');
INSERT INTO prueba_ctrl (prueba) VALUES ('P7');
COMMIT;

-- P11 test, fingerprints of CONTENEDOR
CREATE TABLE prueba_hash (
  id NUMBER GENERATED ALWAYS AS IDENTITY CONSTRAINT prueba_hash_pk PRIMARY KEY,
  instante TIMESTAMP DEFAULT SYSTIMESTAMP NOT NULL,
  filas NUMBER(12),
  hash VARCHAR2(40),
  servidor VARCHAR2(20) NOT NULL
);

WHENEVER SQLERROR CONTINUE
PROMPT Esquema MINITOS creado.
SELECT table_name FROM user_tables ORDER BY table_name;