package local.tfg.minitos;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * This class represents the P11 test (fingerprint of the CONTENEDOR table before and after its recovery).
 */
@RestController
public class PruebaP11 {

    /** Query of the fingerprint (number of rows and sum of the hash of each row) */
    private static final String HUELLA = "SELECT COUNT(*) AS filas, "
            + "TO_CHAR(NVL(SUM(ORA_HASH(codigo || '|' || tipo || '|' || peso_kg || '|' || puerto_descarga || '|' "
            + "|| bloque || '|' || escala_id || '|' || bahia || '|' || fila || '|' || altura)), 0)) AS hash "
            + "FROM contenedor";

    /** Access to the database */
    private final JdbcTemplate jdbc;
    /** Server that runs the application */
    private final Entorno entorno;

    /**
     * Constructor of the PruebaP11 class
     * @param jdbc Access to the database
     * @param entorno Server that runs the application
     */
    public PruebaP11(JdbcTemplate jdbc, Entorno entorno) {
        this.jdbc = jdbc;
        this.entorno = entorno;
    }

    /**
     * Returns the current fingerprint and stores it in the history if it has changed
     * @return Current fingerprint and the last ten stored
     * @throws DataAccessException If the query fails for a reason other than a missing table.
     */
    @GetMapping("/api/pruebas/p11")
    public Map<String, Object> huella() {
        Long filas = null;
        String hash = null;
        try {
            Map<String, Object> fila = jdbc.queryForMap(HUELLA);
            filas = Util.numero(fila.get("filas"));
            hash = Util.texto(fila.get("hash"));
        } catch (DataAccessException e) {
            if (Util.codigoOracle(e) != Util.ORA_TABLA_NO_EXISTE) {
                throw e;
            }
        }

        List<Map<String, Object>> anteriores = historial();
        boolean cambia = true;
        if (!anteriores.isEmpty()) {
            Object ultimoHash = anteriores.get(0).get("hash");
            Object ultimasFilas = anteriores.get(0).get("filas");
            if (hash == null) {
                cambia = (ultimoHash != null);
            } else {
                cambia = !hash.equals(ultimoHash) || !filas.equals(ultimasFilas);
            }
        }
        if (cambia) {
            jdbc.update("INSERT INTO prueba_hash (filas, hash, servidor) VALUES (?, ?, ?)", filas, hash,
                    entorno.getServidor());
            anteriores = historial();
        }

        Map<String, Object> actual = new LinkedHashMap<>();
        actual.put("instante", System.currentTimeMillis());
        actual.put("existe", hash != null);
        actual.put("filas", filas);
        actual.put("hash", hash);
        actual.put("servidor", entorno.getServidor());

        Map<String, Object> respuesta = new LinkedHashMap<>();
        respuesta.put("actual", actual);
        respuesta.put("anteriores", anteriores);
        return respuesta;
    }

    /**
     * Returns the last ten fingerprints stored
     * @return Fingerprints, from the newest to the oldest
     */
    private List<Map<String, Object>> historial() {
        List<Map<String, Object>> huellas = new ArrayList<>();
        List<Map<String, Object>> filas = jdbc.queryForList("SELECT instante, filas, hash, servidor "
                + "FROM prueba_hash ORDER BY id DESC FETCH FIRST 10 ROWS ONLY");
        for (int i = 0; i < filas.size(); i++) {
            Map<String, Object> fila = filas.get(i);
            Map<String, Object> huella = new LinkedHashMap<>();
            huella.put("instante", Util.milisegundos(fila.get("instante")));
            huella.put("existe", fila.get("hash") != null);
            if (fila.get("filas") == null) {
                huella.put("filas", null);
            } else {
                huella.put("filas", Util.numero(fila.get("filas")));
            }
            huella.put("hash", Util.texto(fila.get("hash")));
            huella.put("servidor", Util.texto(fila.get("servidor")));
            huellas.add(huella);
        }
        return huellas;
    }
}