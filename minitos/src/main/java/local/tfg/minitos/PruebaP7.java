package local.tfg.minitos;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Hashtable;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.PartitionInfo;
import org.apache.kafka.common.TopicPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * This class represents the P7 test (numbered Kafka messages while a broker goes down).
 */
@RestController
public class PruebaP7 {

    /** Logger of the class */
    private static final Logger log = LoggerFactory.getLogger(PruebaP7.class);

    /** Topic of the test */
    private static final String TOPIC = "pruebas.secuencia";

    /** Milliseconds without confirmations that are logged as an outage */
    private static final long CORTE_MS = 1000;

    /** Milliseconds given to the producer to store its last count */
    private static final long ESPERA_CIERRE_MS = 10000;

    /** Maximum milliseconds to read the whole topic */
    private static final long LECTURA_MAXIMA_MS = 60000;

    /** Access to the database */
    private final JdbcTemplate jdbc;
    /** Kafka producer */
    private final KafkaTemplate<String, String> kafka;
    /** Server that runs the application */
    private final Entorno entorno;
    /** List of Kafka brokers, separated by commas */
    private final String brokers;
    /** Counts of the sequence of this server (shared between threads) */
    private final Hashtable<String, Long> serie = new Hashtable<>();

    /**
     * Constructor of the PruebaP7 class
     * @param jdbc Access to the database
     * @param kafka Kafka producer
     * @param entorno Server that runs the application
     * @param brokers List of brokers (spring.kafka.bootstrap-servers property)
     */
    public PruebaP7(JdbcTemplate jdbc, KafkaTemplate<String, String> kafka, Entorno entorno,
            @Value("${spring.kafka.bootstrap-servers}") String brokers) {
        this.jdbc = jdbc;
        this.kafka = kafka;
        this.entorno = entorno;
        this.brokers = brokers;
        serie.put("confirmados", 0L);
        serie.put("fallidos", 0L);
        serie.put("ultimaConfirmacion", 0L);
        serie.put("mayorIntervalo", 0L);
    }

    /**
     * Sends the next number every tenth of a second. If Kafka does not confirm it, the same number is repeated.
     */
    @Scheduled(fixedDelay = 100)
    public void enviar() {
        Long ejecucion = serie.get("ejecucion");
        if (ejecucion == null) {
            return;
        }
        long n = serie.get("confirmados") + 1;
        boolean confirmado;
        try {
            kafka.send(TOPIC, String.valueOf(n), ejecucion + ";" + n).get();
            confirmado = true;
        } catch (Exception e) {
            confirmado = false;
            log.warn("P7 n=" + n + " sin confirmar, se repite el mismo número (" + Util.resumen(e) + ")");
        }
        if (!ejecucion.equals(serie.get("ejecucion"))) {
            return;
        }
        if (!confirmado) {
            serie.put("fallidos", serie.get("fallidos") + 1);
            return;
        }
        long ahora = System.currentTimeMillis();
        long intervalo = ahora - serie.get("ultimaConfirmacion");
        if (intervalo > serie.get("mayorIntervalo")) {
            serie.put("mayorIntervalo", intervalo);
        }
        if (intervalo >= CORTE_MS) {
            log.warn("P7 n=" + n + " confirmado tras " + (intervalo / 100) / 10.0 + " s sin confirmaciones");
        }
        serie.put("ultimaConfirmacion", ahora);
        serie.put("confirmados", n);
    }

    /**
     * Starts or stops the sequence every second, as the PRUEBA_CTRL table says, and stores its count
     */
    @Scheduled(fixedDelay = 1000)
    public void anotar() {
        Map<String, Object> control;
        try {
            control = jdbc.queryForMap("SELECT activa, servidor, ejecucion FROM prueba_ctrl WHERE prueba = 'P7'");
        } catch (RuntimeException e) {
            return;
        }
        Long pedida = null;
        if (Util.entero(control.get("activa")) == 1
                && entorno.getServidor().equals(Util.texto(control.get("servidor")))) {
            pedida = Long.valueOf(Util.texto(control.get("ejecucion")));
        }
        Long enMarcha = serie.get("ejecucion");

        if (enMarcha != null && !enMarcha.equals(pedida)) {
            serie.remove("ejecucion");
            guardarRecuento(enMarcha, 1);
            log.info("P7: secuencia " + enMarcha + " parada con " + serie.get("confirmados") + " confirmados");
            return;
        }
        if (enMarcha == null && pedida != null) {
            serie.put("confirmados", 0L);
            serie.put("fallidos", 0L);
            serie.put("mayorIntervalo", 0L);
            serie.put("ultimaConfirmacion", System.currentTimeMillis());
            serie.put("ejecucion", pedida);
            log.info("P7: secuencia " + pedida + " en marcha en " + entorno.getServidor());
            return;
        }
        if (enMarcha != null) {
            guardarRecuento(enMarcha, 0);
        }
    }

    /**
     * Stores the count of the sequence in the PRUEBA_CTRL table
     * @param ejecucion Identifier of the sequence
     * @param cerrada 1 if the producer has stopped, 0 otherwise
     */
    private void guardarRecuento(Long ejecucion, int cerrada) {
        try {
            jdbc.update("UPDATE prueba_ctrl SET confirmados = ?, fallidos = ?, hueco_ms = ?, cerrada = ?, "
                    + "actualizado = SYSTIMESTAMP WHERE prueba = 'P7' AND ejecucion = ?", serie.get("confirmados"),
                    serie.get("fallidos"), serie.get("mayorIntervalo"), cerrada, String.valueOf(ejecucion));
        } catch (RuntimeException e) {
            log.warn("P7: no se ha podido guardar el recuento (" + Util.resumen(e) + ")");
        }
    }

    /**
     * Returns the count stored and the result of the last verification
     * @return State of the test
     */
    @GetMapping("/api/pruebas/p7")
    public Map<String, Object> estado() {
        Map<String, Object> fila = jdbc.queryForMap("SELECT activa, cerrada, servidor, inicio, confirmados, fallidos, "
                + "hueco_ms, actualizado, v_instante, v_leidos, v_distintos, v_repetidos, v_perdidos, v_detalle "
                + "FROM prueba_ctrl WHERE prueba = 'P7'");

        Map<String, Object> verificacion = null;
        if (fila.get("v_instante") != null) {
            verificacion = new LinkedHashMap<>();
            verificacion.put("instante", Util.milisegundos(fila.get("v_instante")));
            verificacion.put("leidos", Util.numero(fila.get("v_leidos")));
            verificacion.put("distintos", Util.numero(fila.get("v_distintos")));
            verificacion.put("repetidos", Util.numero(fila.get("v_repetidos")));
            verificacion.put("perdidos", Util.numero(fila.get("v_perdidos")));
            verificacion.put("detalle", Util.texto(fila.get("v_detalle")));
        }

        Map<String, Object> respuesta = new LinkedHashMap<>();
        respuesta.put("activa", Util.entero(fila.get("activa")) == 1);
        respuesta.put("cerrada", Util.entero(fila.get("cerrada")) == 1);
        respuesta.put("servidor", Util.texto(fila.get("servidor")));
        respuesta.put("inicio", Util.milisegundos(fila.get("inicio")));
        respuesta.put("confirmados", Util.numero(fila.get("confirmados")));
        respuesta.put("fallidos", Util.numero(fila.get("fallidos")));
        respuesta.put("mayorIntervaloMs", Util.numero(fila.get("hueco_ms")));
        respuesta.put("actualizado", Util.milisegundos(fila.get("actualizado")));
        respuesta.put("verificacion", verificacion);
        return respuesta;
    }

    /**
     * Runs an action of the test (iniciar, parar or verificar)
     * @param peticion JSON body with the action
     * @return State of the test after the action
     * @throws ErrorPeticion If the action is not possible in the current state.
     */
    @PostMapping("/api/pruebas/p7")
    public Map<String, Object> controlar(@RequestBody Map<String, String> peticion) {
        String accion = peticion.get("accion");
        Integer activa = jdbc.queryForObject("SELECT activa FROM prueba_ctrl WHERE prueba = 'P7'", Integer.class);

        if ("iniciar".equals(accion)) {
            if (activa == 1) {
                throw new ErrorPeticion(HttpStatus.CONFLICT, "La secuencia ya está en marcha.");
            }
            String ejecucion = String.valueOf(System.currentTimeMillis());
            jdbc.update("UPDATE prueba_ctrl SET activa = 1, cerrada = 0, servidor = ?, inicio = SYSTIMESTAMP, "
                    + "ejecucion = ?, confirmados = 0, fallidos = 0, hueco_ms = 0, actualizado = SYSTIMESTAMP, "
                    + "v_instante = NULL, v_leidos = NULL, v_distintos = NULL, v_repetidos = NULL, "
                    + "v_perdidos = NULL, v_detalle = NULL WHERE prueba = 'P7'", entorno.getServidor(), ejecucion);
            log.info("P7: se pide iniciar la secuencia " + ejecucion + " en " + entorno.getServidor());
        } else if ("parar".equals(accion)) {
            jdbc.update("UPDATE prueba_ctrl SET activa = 0 WHERE prueba = 'P7'");
            log.info("P7: se pide parar la secuencia");
        } else if ("verificar".equals(accion)) {
            if (activa == 1) {
                throw new ErrorPeticion(HttpStatus.CONFLICT,
                        "La secuencia está en marcha. Párala antes de verificar.");
            }
            verificar();
        } else {
            throw new ErrorPeticion(HttpStatus.BAD_REQUEST, "La acción debe ser iniciar, parar o verificar.");
        }
        return estado();
    }

    /**
     * Checks that the topic holds every confirmed number, from 1 to the last one
     * @throws ErrorPeticion If the sequence cannot be verified yet or the topic cannot be read.
     */
    private void verificar() {
        Map<String, Object> control = jdbc.queryForMap(
                "SELECT cerrada, ejecucion, confirmados, actualizado FROM prueba_ctrl WHERE prueba = 'P7'");
        String ejecucion = Util.texto(control.get("ejecucion"));
        if (ejecucion == null) {
            throw new ErrorPeticion(HttpStatus.CONFLICT, "Todavía no se ha ejecutado ninguna secuencia.");
        }
        long sinActualizar = System.currentTimeMillis() - Util.milisegundos(control.get("actualizado"));
        if (Util.entero(control.get("cerrada")) == 0 && sinActualizar < ESPERA_CIERRE_MS) {
            throw new ErrorPeticion(HttpStatus.CONFLICT,
                    "El productor está guardando su último recuento. Repite la verificación en unos segundos.");
        }
        long confirmados = Util.numero(control.get("confirmados"));

        List<Long> leidos = leerTopic(ejecucion, confirmados);
        Set<Long> distintos = new HashSet<>(leidos);
        long repetidos = leidos.size() - distintos.size();

        long perdidos = 0;
        long primerPerdido = 0;
        for (long n = 1; n <= confirmados; n++) {
            if (!distintos.contains(n)) {
                perdidos++;
                if (primerPerdido == 0) {
                    primerPerdido = n;
                }
            }
        }

        String detalle;
        if (perdidos > 0) {
            detalle = "Faltan " + perdidos + " mensajes confirmados. El primero es el " + primerPerdido + ".";
        } else if (repetidos > 0) {
            detalle = "La serie del 1 al " + confirmados + " está completa, con " + repetidos + " mensajes repetidos.";
        } else {
            detalle = "La serie del 1 al " + confirmados + " está completa y sin repetidos.";
        }
        jdbc.update("UPDATE prueba_ctrl SET v_instante = SYSTIMESTAMP, v_leidos = ?, v_distintos = ?, "
                + "v_repetidos = ?, v_perdidos = ?, v_detalle = ? WHERE prueba = 'P7'", leidos.size(),
                distintos.size(), repetidos, perdidos, detalle);
        log.info("P7: verificación. Leídos " + leidos.size() + ", distintos " + distintos.size() + ", repetidos "
                + repetidos + ", confirmados perdidos " + perdidos);
    }

    /**
     * Returns the numbers of a sequence read from the whole topic
     * @param ejecucion Identifier of the sequence
     * @param confirmados Last number confirmed (later numbers are ignored)
     * @return Numbers read, repeated ones included
     * @throws ErrorPeticion If the topic cannot be read in one minute.
     */
    private List<Long> leerTopic(String ejecucion, long confirmados) {
        String prefijo = ejecucion + ";";
        List<Long> numeros = new ArrayList<>();

        Map<String, Object> opciones = new HashMap<>();
        opciones.put("bootstrap.servers", brokers);
        opciones.put("key.deserializer", "org.apache.kafka.common.serialization.StringDeserializer");
        opciones.put("value.deserializer", "org.apache.kafka.common.serialization.StringDeserializer");
        opciones.put("request.timeout.ms", "10000");
        opciones.put("default.api.timeout.ms", "15000");
        try (KafkaConsumer<String, String> consumidor = new KafkaConsumer<>(opciones)) {
            List<PartitionInfo> datos = consumidor.partitionsFor(TOPIC);
            List<TopicPartition> particiones = new ArrayList<>();
            for (int i = 0; i < datos.size(); i++) {
                particiones.add(new TopicPartition(TOPIC, datos.get(i).partition()));
            }
            consumidor.assign(particiones);
            consumidor.seekToBeginning(particiones);
            Map<TopicPartition, Long> finales = consumidor.endOffsets(particiones);

            long limite = System.currentTimeMillis() + LECTURA_MAXIMA_MS;
            boolean hayMas = true;
            while (hayMas && System.currentTimeMillis() < limite) {
                ConsumerRecords<String, String> lote = consumidor.poll(Duration.ofSeconds(1));
                hayMas = false;
                for (int p = 0; p < particiones.size(); p++) {
                    TopicPartition particion = particiones.get(p);
                    List<ConsumerRecord<String, String>> registros = lote.records(particion);
                    for (int i = 0; i < registros.size(); i++) {
                        String valor = registros.get(i).value();
                        if (valor != null && valor.startsWith(prefijo)) {
                            long n = Long.parseLong(valor.substring(prefijo.length()));
                            if (n <= confirmados) {
                                numeros.add(n);
                            }
                        }
                    }
                    if (consumidor.position(particion) < finales.get(particion)) {
                        hayMas = true;
                    }
                }
            }
            if (hayMas) {
                throw new ErrorPeticion(HttpStatus.SERVICE_UNAVAILABLE,
                        "La lectura del topic ha tardado más de un minuto. Repite la verificación.");
            }
        } catch (ErrorPeticion e) {
            throw e;
        } catch (RuntimeException e) {
            throw new ErrorPeticion(HttpStatus.SERVICE_UNAVAILABLE,
                    "No se ha podido leer el topic " + TOPIC + ". " + Util.resumen(e));
        }
        return numeros;
    }
}