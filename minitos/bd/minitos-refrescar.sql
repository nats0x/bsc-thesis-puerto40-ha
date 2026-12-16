-- Resets the demo data to the current time

SET DEFINE OFF
UPDATE escala SET desde_m = 30, hasta_m = 300, atraque = SYSDATE + (-10)/24, salida = SYSDATE + (16)/24, mov_previstos = 1460, mov_hechos = 590 WHERE id = 1;
UPDATE escala SET desde_m = 350, hasta_m = 610, atraque = SYSDATE + (-6)/24, salida = SYSDATE + (13)/24, mov_previstos = 980, mov_hechos = 340 WHERE id = 2;
UPDATE escala SET desde_m = 60, hasta_m = 290, atraque = SYSDATE + (22)/24, salida = SYSDATE + (35)/24, mov_previstos = 640, mov_hechos = 0 WHERE id = 3;
UPDATE escala SET desde_m = 410, hasta_m = 650, atraque = SYSDATE + (27)/24, salida = SYSDATE + (43)/24, mov_previstos = 820, mov_hechos = 0 WHERE id = 4;
UPDATE grua SET posicion_m = 150, estado = 'TRABAJANDO', escala_id = 1 WHERE nombre = 'STS1';
UPDATE grua SET posicion_m = 220, estado = 'TRABAJANDO', escala_id = 1 WHERE nombre = 'STS2';
UPDATE grua SET posicion_m = 460, estado = 'TRABAJANDO', escala_id = 2 WHERE nombre = 'STS3';
UPDATE grua SET posicion_m = 540, estado = 'TRABAJANDO', escala_id = 2 WHERE nombre = 'STS4';
UPDATE grua SET posicion_m = 660, estado = 'LIBRE', escala_id = NULL WHERE nombre = 'STS5';
COMMIT;
PROMPT Escalas y gruas puestas al dia.
SELECT id, viaje, TO_CHAR(atraque, 'DD/MM HH24:MI') AS atraque, TO_CHAR(salida, 'DD/MM HH24:MI') AS salida FROM escala ORDER BY atraque;