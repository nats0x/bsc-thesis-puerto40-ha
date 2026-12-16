-- Drops the schema of the mini-TOS
-- Run as MINITOS with the application stopped

SET DEFINE OFF
DROP TABLE prueba_hash PURGE;
DROP TABLE prueba_ctrl PURGE;
DROP TABLE prueba_tx PURGE;
DROP TABLE edi_rechazo PURGE;
DROP TABLE edi_mensaje PURGE;
DROP TABLE orden_trabajo PURGE;
DROP SEQUENCE orden_seq;
DROP TABLE contenedor CASCADE CONSTRAINTS PURGE;
DROP TABLE grua PURGE;
DROP TABLE escala CASCADE CONSTRAINTS PURGE;
DROP TABLE buque CASCADE CONSTRAINTS PURGE;
PROMPT Esquema MINITOS borrado.
SELECT table_name FROM user_tables ORDER BY table_name;