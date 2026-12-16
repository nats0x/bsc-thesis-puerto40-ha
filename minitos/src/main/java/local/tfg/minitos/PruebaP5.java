package local.tfg.minitos;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * This class represents the P5 test (numbered transactions while a RAC node goes down).
 */
@RestController
public class PruebaP5 {

    /** Logger of the class */
    private static final Logger log = LoggerFactory.getLogger(PruebaP5.class);

    /** Number at which the generator stops by itself */
    private static final long MAXIMO = 20000;

    /** Milliseconds without confirmations that are logged as an outage */
    private static final long CORTE_MS = 2000;

    /** Transactions returned to draw the strip of the test */
    private static final int ULTIMAS = 120;

    /** Access to the database */
    private final JdbcTemplate jdbc;
    /** Server that runs the application */
    private final Entorno entorno;
    /** Number of the next transaction (0 while the generator is stopped) */
    private long siguiente = 0;
    /** Time of the last confirmation, in milliseconds */
    private long ultimaConfirmacion = 0;

    /**
     * Constructor of the PruebaP5 class
     * @param jdbc Access to the database
     * @param entorno Server that runs the application
     */
    public PruebaP5(JdbcTemplate jdbc, Entorno entorno) {
        this.jdbc = jdbc;
        this.entorno = entorno;
    }

    /**
     * Adds one numbered transaction every half second. If the insert fails, the same number is repeated.
     */
    @Scheduled(fixedDelay = 500)
    public void generar() {
        boolean meToca;
        try {
            Map<String, Object> control = jdbc.queryForMap(
                    "SELECT activa, servidor FROM prueba_ctrl WHERE prueba = 'P5'");
            meToca = Util.entero(control.get("activa")) == 1
                    && entorno.getServidor().equals(Util.texto(control.get("servidor")));
        } catch (RuntimeException e) {
            if (siguiente > 0) {
                log.warn("P5: la base de datos no responde (" + Util.resumen(e) + ")");
            }
            return;
        }
        if (!meToca) {
            siguiente = 0;
            return;
        }

        try {
            if (siguiente == 0) {
                siguiente = jdbc.queryForObject("SELECT NVL(MAX(n), 0) + 1 FROM prueba_tx", Long.class);
                ultimaConfirmacion = System.currentTimeMillis();
                log.info("P5: generador en marcha en " + entorno.getServidor() + " desde n=" + siguiente);
            }
            if (siguiente > MAXIMO) {
                jdbc.update("UPDATE prueba_ctrl SET activa = 0 WHERE prueba = 'P5'");
                log.warn("P5: el generador ha llegado a " + MAXIMO + " transacciones y se para");
                return;
            }
            jdbc.update("INSERT INTO prueba_tx (n, instancia, servidor) "
                    + "VALUES (?, SYS_CONTEXT('USERENV', 'INSTANCE_NAME'), ?)", siguiente, entorno.getServidor());
            pasarAlSiguiente("confirmada");
        } catch (RuntimeException e) {
            if (siguiente > 0 && Util.codigoOracle(e) == Util.ORA_CLAVE_REPETIDA) {
                pasarAlSiguiente("ya estaba confirmada");
            } else {
                log.warn("P5 n=" + siguiente + " sin confirmar, se repite el mismo número (" + Util.resumen(e) + ")");
            }
        }
    }

    /**
     * Logs the confirmed transaction and moves on to the next number
     * @param resultado Text for the log
     */
    private void pasarAlSiguiente(String resultado) {
        long ahora = System.currentTimeMillis();
        long espera = ahora - ultimaConfirmacion;
        if (espera >= CORTE_MS) {
            log.warn("P5 n=" + siguiente + " " + resultado + " tras " + (espera / 100) / 10.0
                    + " s sin confirmaciones");
        } else {
            log.info("P5 n=" + siguiente + " " + resultado);
        }
        ultimaConfirmacion = ahora;
        siguiente++;
    }

    /**
     * Returns the result of the test (missing numbers, longest gap and count by instance)
     * @return Result of the test and its last 120 transactions
     */
    @GetMapping("/api/pruebas/p5")
    public Map<String, Object> estado() {
        Map<String, Object> control = jdbc.queryForMap(
                "SELECT activa, servidor, inicio FROM prueba_ctrl WHERE prueba = 'P5'");
        List<Map<String, Object>> filas = jdbc.queryForList(
                "SELECT n, instante, instancia, servidor FROM prueba_tx ORDER BY n");

        long primero = 0;
        long ultimo = 0;
        long instanteAnterior = 0;
        long mayorIntervalo = 0;
        long mayorIntervaloEn = 0;
        Map<String, InstanciaP5> porInstancia = new TreeMap<>();

        for (int i = 0; i < filas.size(); i++) {
            Map<String, Object> fila = filas.get(i);
            long n = Util.numero(fila.get("n"));
            long instante = Util.milisegundos(fila.get("instante"));
            String instancia = Util.texto(fila.get("instancia"));

            if (primero == 0) {
                primero = n;
            } else if (instante - instanteAnterior > mayorIntervalo) {
                mayorIntervalo = instante - instanteAnterior;
                mayorIntervaloEn = n;
            }
            ultimo = n;
            instanteAnterior = instante;

            if (!porInstancia.containsKey(instancia)) {
                porInstancia.put(instancia, new InstanciaP5(instancia));
            }
            porInstancia.get(instancia).anotar(n, instante);
        }

        long total = filas.size();
        long faltan = 0;
        if (total > 0) {
            faltan = (ultimo - primero + 1) - total;
        }

        List<Map<String, Object>> ultimas = new ArrayList<>();
        for (int i = filas.size() - 1; i >= 0 && ultimas.size() < ULTIMAS; i--) {
            Map<String, Object> fila = filas.get(i);
            Map<String, Object> transaccion = new LinkedHashMap<>();
            transaccion.put("n", Util.numero(fila.get("n")));
            transaccion.put("instante", Util.milisegundos(fila.get("instante")));
            transaccion.put("instancia", Util.texto(fila.get("instancia")));
            transaccion.put("servidor", Util.texto(fila.get("servidor")));
            ultimas.add(transaccion);
        }

        Map<String, Object> respuesta = new LinkedHashMap<>();
        respuesta.put("activa", Util.entero(control.get("activa")) == 1);
        respuesta.put("servidor", Util.texto(control.get("servidor")));
        respuesta.put("inicio", Util.milisegundos(control.get("inicio")));
        respuesta.put("total", total);
        respuesta.put("primero", primero);
        respuesta.put("ultimo", ultimo);
        respuesta.put("faltan", faltan);
        respuesta.put("mayorIntervaloMs", mayorIntervalo);
        respuesta.put("mayorIntervaloEn", mayorIntervaloEn);
        respuesta.put("instancias", new ArrayList<>(porInstancia.values()));
        respuesta.put("ultimas", ultimas);
        return respuesta;
    }

    /**
     * Runs an action of the test (iniciar, parar or vaciar)
     * @param peticion JSON body with the action
     * @return Result of the test after the action
     * @throws ErrorPeticion If the action is not possible in the current state.
     */
    @PostMapping("/api/pruebas/p5")
    public Map<String, Object> controlar(@RequestBody Map<String, String> peticion) {
        String accion = peticion.get("accion");
        Integer filas = jdbc.queryForObject("SELECT COUNT(*) FROM prueba_tx", Integer.class);
        Integer activa = jdbc.queryForObject("SELECT activa FROM prueba_ctrl WHERE prueba = 'P5'", Integer.class);

        if ("iniciar".equals(accion)) {
            if (activa == 1) {
                throw new ErrorPeticion(HttpStatus.CONFLICT, "El generador ya está en marcha.");
            }
            if (filas > 0) {
                throw new ErrorPeticion(HttpStatus.CONFLICT,
                        "La tabla guarda la serie anterior. Vacíala antes de iniciar otra.");
            }
            jdbc.update("UPDATE prueba_ctrl SET activa = 1, servidor = ?, inicio = SYSTIMESTAMP "
                    + "WHERE prueba = 'P5'", entorno.getServidor());
            log.info("P5: se pide iniciar el generador en " + entorno.getServidor());
        } else if ("parar".equals(accion)) {
            jdbc.update("UPDATE prueba_ctrl SET activa = 0 WHERE prueba = 'P5'");
            log.info("P5: se pide parar el generador");
        } else if ("vaciar".equals(accion)) {
            if (activa == 1) {
                throw new ErrorPeticion(HttpStatus.CONFLICT,
                        "El generador está en marcha. Páralo antes de vaciar la tabla.");
            }
            jdbc.update("DELETE FROM prueba_tx");
            log.info("P5: tabla PRUEBA_TX vaciada");
        } else {
            throw new ErrorPeticion(HttpStatus.BAD_REQUEST, "La acción debe ser iniciar, parar o vaciar.");
        }
        return estado();
    }
}