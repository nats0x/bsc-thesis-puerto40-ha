-- P11 test, constraints of CONTENEDOR after RECOVER TABLE
-- Run as MINITOS

SET DEFINE OFF
ALTER TABLE contenedor ADD CONSTRAINT contenedor_pk PRIMARY KEY (codigo);
CREATE INDEX contenedor_patio_ix ON contenedor (bloque, bahia, fila);
CREATE INDEX contenedor_escala_ix ON contenedor (escala_id);
ALTER TABLE orden_trabajo ADD CONSTRAINT orden_contenedor_fk FOREIGN KEY (contenedor) REFERENCES contenedor (codigo);
PROMPT Restricciones de CONTENEDOR y de ORDEN_TRABAJO:
SELECT table_name, constraint_name, constraint_type, status
  FROM user_constraints
  WHERE table_name IN ('CONTENEDOR', 'ORDEN_TRABAJO')
  ORDER BY table_name, constraint_type, constraint_name;
SELECT index_name, status FROM user_indexes WHERE table_name = 'CONTENEDOR' ORDER BY index_name;