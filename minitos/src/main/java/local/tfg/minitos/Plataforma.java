package local.tfg.minitos;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Hashtable;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.common.Node;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * This class represents the state of the platform seen from this server (RAC, Kafka and mailbox).
 */
@RestController
public class Plataforma {

    /** Logger of the class */
    private static final Logger log = LoggerFactory.getLogger(Plataforma.class);

    /** Query of the instance, node and service of the connection */
    private static final String CONSULTA = "SELECT SYS_CONTEXT('USERENV', 'INSTANCE_NAME') AS instancia, "
            + "SYS_CONTEXT('USERENV', 'SERVER_HOST') AS nodo, "
            + "SYS_CONTEXT('USERENV', 'SERVICE_NAME') AS servicio FROM dual";

    /** Access to the database */
    private final JdbcTemplate jdbc;
    /** Server that runs the application */
    private final Entorno entorno;
    /** EDI mailbox */
    private final BuzonEdi buzon;
    /** List of Kafka brokers, separated by commas */
    private final String brokers;
    /** Number of brokers of the list */
    private final int brokersEsperados;
    /** Kafka administration client */
    private Admin admin;
    /** Last result of each check (shared between threads) */
    private final Hashtable<String, Map<String, Object>> ultimo = new Hashtable<>();

    /**
     * Constructor of the Plataforma class
     * @param jdbc Access to the database
     * @param entorno Server that runs the application
     * @param buzon EDI mailbox
     * @param brokers List of brokers (spring.kafka.bootstrap-servers property)
     */
    public Plataforma(JdbcTemplate jdbc, Entorno entorno, BuzonEdi buzon,
            @Value("${spring.kafka.bootstrap-servers}") String brokers) {
        this.jdbc = jdbc;
        this.entorno = entorno;
        this.buzon = buzon;
        this.brokers = brokers;
        this.brokersEsperados = brokers.split(",").length;

        Map<String, Object> baseDatos = new LinkedHashMap<>();
        baseDatos.put("disponible", false);
        baseDatos.put("instancia", null);
        baseDatos.put("nodo", null);
        baseDatos.put("servicio", null);
        baseDatos.put("error", "sin comprobar todavía");
        ultimo.put("baseDatos", baseDatos);

        Map<String, Object> kafka = new LinkedHashMap<>();
        kafka.put("disponible", false);
        kafka.put("brokers", new ArrayList<String>());
        kafka.put("esperados", brokersEsperados);
        kafka.put("error", "sin comprobar todavía");
        ultimo.put("kafka", kafka);
    }

    /**
     * Returns the last state stored of the database, Kafka and the mailbox
     * @return Server, time and state of each service
     */
    @GetMapping("/api/estado")
    public Map<String, Object> estado() {
        Map<String, Object> respuesta = new LinkedHashMap<>();
        respuesta.put("servidor", entorno.getServidor());
        respuesta.put("hora", System.currentTimeMillis());
        respuesta.put("baseDatos", ultimo.get("baseDatos"));
        respuesta.put("kafka", ultimo.get("kafka"));
        respuesta.put("buzon", buzon.estado());
        return respuesta;
    }

    /**
     * Checks every 2 seconds which RAC instance serves the connection. Only the changes are logged.
     */
    @Scheduled(fixedDelay = 2000)
    public void comprobarBaseDatos() {
        Map<String, Object> anterior = ultimo.get("baseDatos");
        Map<String, Object> actual = new LinkedHashMap<>();
        try {
            Map<String, Object> fila = jdbc.queryForMap(CONSULTA);
            actual.put("disponible", true);
            actual.put("instancia", Util.texto(fila.get("instancia")));
            actual.put("nodo", Util.texto(fila.get("nodo")));
            actual.put("servicio", Util.texto(fila.get("servicio")));
            actual.put("error", null);
        } catch (RuntimeException e) {
            actual.put("disponible", false);
            actual.put("instancia", anterior.get("instancia"));
            actual.put("nodo", anterior.get("nodo"));
            actual.put("servicio", anterior.get("servicio"));
            actual.put("error", Util.resumen(e));
        }
        actual.put("comprobado", System.currentTimeMillis());

        boolean antes = anterior.get("disponible").equals(true);
        boolean ahora = actual.get("disponible").equals(true);
        if (ahora && (!antes || !actual.get("instancia").equals(anterior.get("instancia")))) {
            log.info("Base de datos: atiende la instancia " + actual.get("instancia") + " en " + actual.get("nodo"));
        }
        if (!ahora && antes) {
            log.warn("Base de datos: sin respuesta (" + actual.get("error") + ")");
        }
        ultimo.put("baseDatos", actual);
    }

    /**
     * Checks every 5 seconds which Kafka brokers are running. Only the changes are logged.
     */
    @Scheduled(fixedDelay = 5000)
    public void comprobarKafka() {
        Map<String, Object> anterior = ultimo.get("kafka");
        List<String> nombres = new ArrayList<>();
        String error = null;
        try {
            if (admin == null) {
                Map<String, Object> opciones = new HashMap<>();
                opciones.put("bootstrap.servers", brokers);
                opciones.put("client.id", "minitos-plataforma");
                opciones.put("request.timeout.ms", "3000");
                opciones.put("default.api.timeout.ms", "4000");
                admin = Admin.create(opciones);
            }
            List<Node> nodos = new ArrayList<>(admin.describeCluster().nodes().get());
            for (int i = 0; i < nodos.size(); i++) {
                nombres.add(nodos.get(i).host());
            }
            Collections.sort(nombres);
        } catch (Exception e) {
            error = Util.resumen(e);
        }

        Map<String, Object> actual = new LinkedHashMap<>();
        actual.put("disponible", !nombres.isEmpty());
        actual.put("brokers", nombres);
        actual.put("esperados", brokersEsperados);
        actual.put("error", error);
        actual.put("comprobado", System.currentTimeMillis());

        if (!nombres.equals(anterior.get("brokers")) || !anterior.containsKey("comprobado")) {
            log.info("Kafka: " + nombres.size() + " de " + brokersEsperados + " brokers disponibles " + nombres);
        }
        ultimo.put("kafka", actual);
    }
}