package local.tfg.minitos;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.DefaultTransactionDefinition;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * This class represents the work orders (stored first, then sent to Kafka and confirmed by the ECS).
 */
@RestController
public class Ordenes {

    /** Logger of the class */
    private static final Logger log = LoggerFactory.getLogger(Ordenes.class);

    /** Columns of the ORDEN_TRABAJO table used by the Orden class */
    private static final String COLUMNAS = "numero, contenedor, movimiento, bloque, equipo, estado, creada, enviada, "
            + "confirmada, servidor";

    /** Maximum length of the name of a crane */
    private static final int EQUIPO_MAXIMO = 6;

    /** Access to the database */
    private final JdbcTemplate jdbc;
    /** Transaction manager */
    private final PlatformTransactionManager gestor;
    /** Kafka producer */
    private final KafkaTemplate<String, String> kafka;
    /** Server that runs the application */
    private final Entorno entorno;

    /**
     * Constructor of the Ordenes class
     * @param jdbc Access to the database
     * @param gestor Transaction manager
     * @param kafka Kafka producer
     * @param entorno Server that runs the application
     */
    public Ordenes(JdbcTemplate jdbc, PlatformTransactionManager gestor, KafkaTemplate<String, String> kafka,
            Entorno entorno) {
        this.jdbc = jdbc;
        this.gestor = gestor;
        this.kafka = kafka;
        this.entorno = entorno;
    }

    /**
     * Returns the last 50 orders and the number of orders in each state
     * @return Summary by state and list of orders
     */
    @GetMapping("/api/ordenes")
    public Map<String, Object> ordenes() {
        List<Orden> ultimas = new ArrayList<>();
        List<Map<String, Object>> filas = jdbc.queryForList(
                "SELECT " + COLUMNAS + " FROM orden_trabajo ORDER BY numero DESC FETCH FIRST 50 ROWS ONLY");
        for (int i = 0; i < filas.size(); i++) {
            ultimas.add(new Orden(filas.get(i)));
        }

        int pendientes = 0;
        int enviadas = 0;
        int confirmadas = 0;
        int fallidas = 0;
        filas = jdbc.queryForList("SELECT estado, COUNT(*) AS cuantas FROM orden_trabajo GROUP BY estado");
        for (int i = 0; i < filas.size(); i++) {
            EstadoOrden estado = EstadoOrden.valueOf(Util.texto(filas.get(i).get("estado")));
            int cuantas = Util.entero(filas.get(i).get("cuantas"));
            switch (estado) {
                case PENDIENTE:
                    pendientes = cuantas;
                    break;
                case ENVIADA:
                    enviadas = cuantas;
                    break;
                case CONFIRMADA:
                    confirmadas = cuantas;
                    break;
                case FALLIDA:
                    fallidas = cuantas;
                    break;
            }
        }
        Map<String, Object> resumen = new LinkedHashMap<>();
        resumen.put("pendientes", pendientes);
        resumen.put("enviadas", enviadas);
        resumen.put("confirmadas", confirmadas);
        resumen.put("fallidas", fallidas);

        Map<String, Object> respuesta = new LinkedHashMap<>();
        respuesta.put("resumen", resumen);
        respuesta.put("ordenes", ultimas);
        return respuesta;
    }

    /**
     * Adds a work order. A container on board only accepts DESCARGA, and one in the yard, CARGA or TRASLADO.
     * @param peticion JSON body with the container code and the movement
     * @return Order created, with the HTTP status 201
     * @throws ErrorPeticion If any parameter is invalid or the container is not in the terminal.
     */
    @PostMapping("/api/ordenes")
    public ResponseEntity<Orden> crear(@RequestBody Map<String, String> peticion) {
        String codigo = Iso6346.normalizar(peticion.get("contenedor"));
        if (!Iso6346.valido(codigo)) {
            throw new ErrorPeticion(HttpStatus.BAD_REQUEST, "El código de contenedor no cumple ISO 6346. "
                    + "Revisa las cuatro letras, las seis cifras y el dígito de control.");
        }
        Movimiento movimiento;
        try {
            movimiento = Movimiento.valueOf(Util.texto(peticion.get("movimiento")).trim().toUpperCase());
        } catch (RuntimeException e) {
            throw new ErrorPeticion(HttpStatus.BAD_REQUEST, "El movimiento debe ser DESCARGA, CARGA o TRASLADO.");
        }

        List<Map<String, Object>> filas = jdbc.queryForList("SELECT bloque FROM contenedor WHERE codigo = ?", codigo);
        if (filas.isEmpty()) {
            throw new ErrorPeticion(HttpStatus.NOT_FOUND, "El contenedor " + codigo + " no está en la terminal.");
        }
        String bloque = Util.texto(filas.get(0).get("bloque"));
        boolean aBordo = (bloque == null);
        if (aBordo && movimiento != Movimiento.DESCARGA) {
            throw new ErrorPeticion(HttpStatus.CONFLICT,
                    "El contenedor " + codigo + " está a bordo. Solo admite una orden de descarga.");
        }
        if (!aBordo && movimiento == Movimiento.DESCARGA) {
            throw new ErrorPeticion(HttpStatus.CONFLICT,
                    "El contenedor " + codigo + " ya está en el patio. Admite una orden de carga o de traslado.");
        }
        if (aBordo) {
            bloque = Patio.bloqueMenosOcupado(ocupacionDeLosBloques());
        }

        Long numero = jdbc.queryForObject("SELECT orden_seq.NEXTVAL FROM dual", Long.class);
        jdbc.update("INSERT INTO orden_trabajo (numero, contenedor, movimiento, bloque, servidor) "
                + "VALUES (?, ?, ?, ?, ?)", numero, codigo, movimiento.name(), bloque, entorno.getServidor());
        log.info("Orden " + numero + ": " + movimiento + " de " + codigo + " (" + movimiento.getDescripcion()
                + "), bloque " + bloque + ", pendiente de enviar");

        Map<String, Object> fila = jdbc.queryForMap("SELECT " + COLUMNAS + " FROM orden_trabajo WHERE numero = ?",
                numero);
        return ResponseEntity.status(HttpStatus.CREATED).body(new Orden(fila));
    }

    /**
     * Returns the containers stored in each block of the yard
     * @return Containers by letter of block
     */
    private Map<String, Integer> ocupacionDeLosBloques() {
        Map<String, Integer> ocupados = new HashMap<>();
        List<Map<String, Object>> filas = jdbc.queryForList(
                "SELECT bloque, COUNT(*) AS cuantos FROM contenedor WHERE bloque IS NOT NULL GROUP BY bloque");
        for (int i = 0; i < filas.size(); i++) {
            ocupados.put(Util.texto(filas.get(i).get("bloque")), Util.entero(filas.get(i).get("cuantos")));
        }
        return ocupados;
    }

    /**
     * Sends the pending orders to Kafka every second. Orders pending for over a minute are sent by any server.
     */
    @Scheduled(fixedDelay = 1000)
    public void enviarPendientes() {
        List<Map<String, Object>> filas;
        try {
            filas = jdbc.queryForList("SELECT " + COLUMNAS + " FROM orden_trabajo WHERE estado = 'PENDIENTE' "
                    + "AND (servidor = ? OR creada < SYSTIMESTAMP - INTERVAL '60' SECOND) "
                    + "ORDER BY numero FETCH FIRST 50 ROWS ONLY", entorno.getServidor());
        } catch (RuntimeException e) {
            return;
        }
        for (int i = 0; i < filas.size(); i++) {
            Orden orden = new Orden(filas.get(i));
            try {
                kafka.send("tos.ordenes", String.valueOf(orden.getNumero()), orden.mensajeParaElEcs()).get();
                jdbc.update("UPDATE orden_trabajo SET estado = 'ENVIADA', enviada = SYSTIMESTAMP "
                        + "WHERE numero = ? AND estado = 'PENDIENTE'", orden.getNumero());
            } catch (Exception e) {
                log.warn("Orden " + orden.getNumero() + ": no se ha podido enviar y sigue pendiente ("
                        + Util.resumen(e) + ")");
                return;
            }
        }
    }

    /**
     * Processes a confirmation of the ECS. A confirmed discharge adds one movement to its call.
     * @param mensaje JSON confirmation with the number, the crane and the result
     */
    @KafkaListener(topics = "ecs.confirmaciones", groupId = "minitos")
    public void confirmar(String mensaje) {
        long numero;
        try {
            numero = Long.parseLong(Util.campoJson(mensaje, "numero"));
        } catch (NumberFormatException e) {
            log.warn("Confirmación sin número de orden, se descarta: " + mensaje);
            return;
        }
        EstadoOrden estado = EstadoOrden.FALLIDA;
        if ("HECHO".equalsIgnoreCase(Util.campoJson(mensaje, "resultado"))) {
            estado = EstadoOrden.CONFIRMADA;
        }
        String equipo = Util.campoJson(mensaje, "equipo");
        if (equipo != null && equipo.length() > EQUIPO_MAXIMO) {
            equipo = equipo.substring(0, EQUIPO_MAXIMO);
        }

        int cambiadas;
        TransactionStatus transaccion = gestor.getTransaction(new DefaultTransactionDefinition());
        try {
            cambiadas = jdbc.update("UPDATE orden_trabajo SET estado = ?, equipo = ?, confirmada = SYSTIMESTAMP "
                    + "WHERE numero = ? AND estado IN ('PENDIENTE', 'ENVIADA')", estado.name(), equipo, numero);
            if (cambiadas == 1 && estado == EstadoOrden.CONFIRMADA) {
                jdbc.update("UPDATE escala SET mov_hechos = LEAST(mov_previstos, mov_hechos + 1) "
                        + "WHERE id = (SELECT c.escala_id FROM orden_trabajo o "
                        + "JOIN contenedor c ON c.codigo = o.contenedor "
                        + "WHERE o.numero = ? AND o.movimiento = 'DESCARGA')", numero);
            }
        } catch (RuntimeException e) {
            gestor.rollback(transaccion);
            throw e;
        }
        gestor.commit(transaccion);

        if (cambiadas == 1) {
            log.info("Orden " + numero + ": " + estado.name().toLowerCase() + " por " + equipo);
        }
    }
}