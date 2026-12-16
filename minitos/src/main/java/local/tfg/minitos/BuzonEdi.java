package local.tfg.minitos;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Hashtable;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.DefaultTransactionDefinition;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * This class represents the EDI mailbox (reserves, registers and archives each file).
 */
@RestController
public class BuzonEdi {

    /** Logger of the class */
    private static final Logger log = LoggerFactory.getLogger(BuzonEdi.class);

    /** Milliseconds after which a file in en_curso is abandoned */
    private static final long ABANDONADO_MS = 5 * 60 * 1000;

    /** Milliseconds without a pass after which the mailbox is not available */
    private static final long SIN_PASADAS_MS = 15000;

    /** Passes between two searches of abandoned files (one minute) */
    private static final int PASADAS_POR_MINUTO = 30;

    /** Maximum length of a file name */
    private static final int NOMBRE_MAXIMO = 120;

    /** Maximum size of a file, in bytes */
    private static final long BYTES_MAXIMOS = 1000000;

    /** Maximum length of a rejection reason */
    private static final int MOTIVO_MAXIMO = 200;

    /** Folder of the mailbox, mounted by NFS */
    private final File raiz;
    /** Folder where the shipping lines leave the files */
    private final File entrada;
    /** Folder of the files being processed */
    private final File enCurso;
    /** Folder of the registered files */
    private final File procesados;
    /** Folder of the invalid or repeated files */
    private final File rechazados;
    /** Access to the database */
    private final JdbcTemplate jdbc;
    /** Transaction manager */
    private final PlatformTransactionManager gestor;
    /** Kafka producer */
    private final KafkaTemplate<String, String> kafka;
    /** Server that runs the application */
    private final Entorno entorno;
    /** Counts of the last pass (shared between threads) */
    private final Hashtable<String, Long> recuento = new Hashtable<>();
    /** Passes done since the start */
    private int pasadas = 0;
    /** True if the last pass could not read the folder */
    private boolean sinAcceso = false;

    /**
     * Constructor of the BuzonEdi class
     * @param ruta Folder of the mailbox (minitos.edi.buzon property)
     * @param jdbc Access to the database
     * @param gestor Transaction manager
     * @param kafka Kafka producer
     * @param entorno Server that runs the application
     */
    public BuzonEdi(@Value("${minitos.edi.buzon}") String ruta, JdbcTemplate jdbc, PlatformTransactionManager gestor,
            KafkaTemplate<String, String> kafka, Entorno entorno) {
        this.raiz = new File(ruta);
        this.entrada = new File(raiz, "entrada");
        this.enCurso = new File(raiz, "en_curso");
        this.procesados = new File(raiz, "procesados");
        this.rechazados = new File(raiz, "rechazados");
        this.jdbc = jdbc;
        this.gestor = gestor;
        this.kafka = kafka;
        this.entorno = entorno;
        recuento.put("enEntrada", 0L);
        recuento.put("enCurso", 0L);
        recuento.put("ultimaPasada", 0L);
    }

    /**
     * Returns the state of the mailbox for /api/estado
     * @return Availability, path and files waiting or being processed
     */
    public Map<String, Object> estado() {
        long desdeLaUltima = System.currentTimeMillis() - recuento.get("ultimaPasada");
        Map<String, Object> estado = new LinkedHashMap<>();
        estado.put("disponible", desdeLaUltima < SIN_PASADAS_MS);
        estado.put("ruta", raiz.getPath());
        estado.put("enEntrada", recuento.get("enEntrada"));
        estado.put("enCurso", recuento.get("enCurso"));
        return estado;
    }

    /**
     * Returns the last interchanges, the last rejections and the count by server
     * @return Summary, messages and rejections
     */
    @GetMapping("/api/edi")
    public Map<String, Object> vista() {
        List<Map<String, Object>> porServidor = new ArrayList<>();
        List<Map<String, Object>> filas = jdbc.queryForList(
                "SELECT servidor, COUNT(*) AS mensajes FROM edi_mensaje GROUP BY servidor ORDER BY servidor");
        for (int i = 0; i < filas.size(); i++) {
            Map<String, Object> fila = filas.get(i);
            Map<String, Object> servidor = new LinkedHashMap<>();
            servidor.put("servidor", Util.texto(fila.get("servidor")));
            servidor.put("mensajes", Util.entero(fila.get("mensajes")));
            porServidor.add(servidor);
        }

        List<Map<String, Object>> mensajes = new ArrayList<>();
        filas = jdbc.queryForList("SELECT id, emisor, referencia, tipo, fichero, contenedores, viaje, recibido, "
                + "servidor FROM edi_mensaje ORDER BY recibido DESC, id DESC FETCH FIRST 50 ROWS ONLY");
        for (int i = 0; i < filas.size(); i++) {
            Map<String, Object> fila = filas.get(i);
            Map<String, Object> mensaje = new LinkedHashMap<>();
            mensaje.put("id", Util.numero(fila.get("id")));
            mensaje.put("emisor", Util.texto(fila.get("emisor")));
            mensaje.put("referencia", Util.texto(fila.get("referencia")));
            mensaje.put("tipo", Util.texto(fila.get("tipo")));
            mensaje.put("descripcion", TipoMensajeEdi.valueOf(Util.texto(fila.get("tipo"))).getDescripcion());
            mensaje.put("fichero", Util.texto(fila.get("fichero")));
            mensaje.put("contenedores", Util.entero(fila.get("contenedores")));
            mensaje.put("viaje", Util.texto(fila.get("viaje")));
            mensaje.put("recibido", Util.milisegundos(fila.get("recibido")));
            mensaje.put("servidor", Util.texto(fila.get("servidor")));
            mensajes.add(mensaje);
        }

        List<Map<String, Object>> rechazos = new ArrayList<>();
        filas = jdbc.queryForList("SELECT fichero, emisor, referencia, motivo, instante, servidor "
                + "FROM edi_rechazo ORDER BY instante DESC, id DESC FETCH FIRST 50 ROWS ONLY");
        for (int i = 0; i < filas.size(); i++) {
            Map<String, Object> fila = filas.get(i);
            Map<String, Object> rechazo = new LinkedHashMap<>();
            rechazo.put("fichero", Util.texto(fila.get("fichero")));
            rechazo.put("emisor", Util.texto(fila.get("emisor")));
            rechazo.put("referencia", Util.texto(fila.get("referencia")));
            rechazo.put("motivo", Util.texto(fila.get("motivo")));
            rechazo.put("instante", Util.milisegundos(fila.get("instante")));
            rechazo.put("servidor", Util.texto(fila.get("servidor")));
            rechazos.add(rechazo);
        }

        Map<String, Object> resumen = new LinkedHashMap<>();
        resumen.put("registrados", jdbc.queryForObject("SELECT COUNT(*) FROM edi_mensaje", Integer.class));
        resumen.put("rechazados", jdbc.queryForObject("SELECT COUNT(*) FROM edi_rechazo", Integer.class));
        resumen.put("enEntrada", recuento.get("enEntrada"));
        resumen.put("enCurso", recuento.get("enCurso"));
        resumen.put("porServidor", porServidor);

        Map<String, Object> respuesta = new LinkedHashMap<>();
        respuesta.put("resumen", resumen);
        respuesta.put("mensajes", mensajes);
        respuesta.put("rechazos", rechazos);
        return respuesta;
    }

    /**
     * Performs a pass over the mailbox every 2 seconds. Only the .edi files are processed, by name order.
     */
    @Scheduled(fixedDelay = 2000)
    public void revisar() {
        File[] nuevos = entrada.listFiles();
        if (nuevos == null) {
            if (!sinAcceso) {
                log.warn("Buzón EDI: no se puede leer la carpeta " + entrada.getPath());
                sinAcceso = true;
            }
            return;
        }
        if (sinAcceso) {
            log.info("Buzón EDI: la carpeta vuelve a estar accesible");
            sinAcceso = false;
        }

        Arrays.sort(nuevos);
        long pendientes = 0;
        for (int i = 0; i < nuevos.length; i++) {
            File fichero = nuevos[i];
            if (fichero.getName().endsWith(".edi")) {
                boolean terminado = false;
                try {
                    terminado = procesar(fichero);
                } catch (Exception e) {
                    log.warn("EDI " + fichero.getName() + ": no se ha podido procesar (" + Util.resumen(e) + ")");
                }
                if (!terminado) {
                    pendientes++;
                }
            }
        }

        pasadas++;
        File[] reservados = enCurso.listFiles();
        long enProceso = 0;
        if (reservados != null) {
            enProceso = reservados.length;
            if (pasadas % PASADAS_POR_MINUTO == 0) {
                devolverAbandonados(reservados);
            }
        }
        recuento.put("enEntrada", pendientes);
        recuento.put("enCurso", enProceso);
        recuento.put("ultimaPasada", System.currentTimeMillis());
    }

    /**
     * Processes a file. It is reserved by moving it to en_curso, so only one server gets it.
     * @param origen File of the entrada folder
     * @return True if the file is no longer pending, false if it must be retried
     * @throws IOException If the file cannot be read.
     */
    private boolean procesar(File origen) throws IOException {
        String nombre = origen.getName();
        File reservado = new File(enCurso, nombre);
        if (!origen.renameTo(reservado)) {
            return !origen.exists();
        }

        if (nombre.length() > NOMBRE_MAXIMO) {
            rechazar(reservado, nombre.substring(0, NOMBRE_MAXIMO), null, null,
                    "El nombre del fichero supera los 120 caracteres");
            return true;
        }
        if (reservado.length() > BYTES_MAXIMOS) {
            rechazar(reservado, nombre, null, null, "El fichero ocupa más de 1 MB");
            return true;
        }

        MensajeEdi mensaje;
        try {
            mensaje = Edifact.leer(leerFichero(reservado));
        } catch (FormatoEdiException e) {
            rechazar(reservado, nombre, null, null, "Formato no válido: " + e.getMessage());
            return true;
        }

        try {
            registrar(mensaje, nombre);
        } catch (RuntimeException e) {
            if (Util.codigoOracle(e) != Util.ORA_CLAVE_REPETIDA) {
                log.warn("EDI " + nombre + ": la base de datos no responde, se reintenta (" + Util.resumen(e) + ")");
                reservado.renameTo(origen);
                return false;
            }
            tratarRepetido(reservado, nombre, mensaje);
            return true;
        }

        avisar(mensaje, nombre);
        reservado.renameTo(new File(procesados, nombre));
        log.info("EDI " + nombre + ": registrado " + mensaje.getTipo() + " " + mensaje.getReferencia() + " de "
                + mensaje.getEmisor() + " con " + mensaje.getContenedores().size() + " contenedores");
        return true;
    }

    /**
     * Stores the interchange and adds its containers to the call, in one transaction
     * @param mensaje Interchange read
     * @param nombre Name of the file
     */
    private void registrar(MensajeEdi mensaje, String nombre) {
        int contenedores = mensaje.getContenedores().size();
        TransactionStatus transaccion = gestor.getTransaction(new DefaultTransactionDefinition());
        try {
            jdbc.update("INSERT INTO edi_mensaje (emisor, referencia, tipo, fichero, contenedores, viaje, servidor) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?)", mensaje.getEmisor(), mensaje.getReferencia(),
                    mensaje.getTipo().name(), nombre, contenedores, mensaje.getViaje(), entorno.getServidor());
            if (mensaje.getViaje() != null && contenedores > 0) {
                jdbc.update("UPDATE escala SET mov_previstos = mov_previstos + ? WHERE viaje = ?", contenedores,
                        mensaje.getViaje());
            }
        } catch (RuntimeException e) {
            gestor.rollback(transaccion);
            throw e;
        }
        gestor.commit(transaccion);
    }

    /**
     * Processes an interchange already registered. The same file is archived, another file is rejected.
     * @param reservado File in the en_curso folder
     * @param nombre Name of the file
     * @param mensaje Interchange read
     */
    private void tratarRepetido(File reservado, String nombre, MensajeEdi mensaje) {
        List<Map<String, Object>> filas = jdbc.queryForList(
                "SELECT fichero FROM edi_mensaje WHERE emisor = ? AND referencia = ?", mensaje.getEmisor(),
                mensaje.getReferencia());
        String anterior = "";
        if (!filas.isEmpty()) {
            anterior = Util.texto(filas.get(0).get("fichero"));
        }
        if (nombre.equals(anterior)) {
            reservado.renameTo(new File(procesados, nombre));
            log.info("EDI " + nombre + ": ya estaba registrado, se archiva sin repetir nada");
        } else {
            rechazar(reservado, nombre, mensaje.getEmisor(), mensaje.getReferencia(), "Duplicado del intercambio "
                    + mensaje.getReferencia() + " de " + mensaje.getEmisor() + ", registrado con el fichero "
                    + anterior);
        }
    }

    /**
     * Stores the rejection and moves the file to the rechazados folder
     * @param reservado File in the en_curso folder
     * @param nombre Name of the file for the table
     * @param emisor Code of the sender, or null
     * @param referencia Reference of the interchange, or null
     * @param motivo Reason of the rejection
     */
    private void rechazar(File reservado, String nombre, String emisor, String referencia, String motivo) {
        String texto = motivo;
        if (texto.length() > MOTIVO_MAXIMO) {
            texto = texto.substring(0, MOTIVO_MAXIMO);
        }
        jdbc.update("INSERT INTO edi_rechazo (fichero, emisor, referencia, motivo, servidor) VALUES (?, ?, ?, ?, ?)",
                nombre, emisor, referencia, texto, entorno.getServidor());
        File destino = new File(rechazados, reservado.getName());
        if (destino.exists()) {
            destino = new File(rechazados, System.currentTimeMillis() + "-" + reservado.getName());
        }
        reservado.renameTo(destino);
        log.warn("EDI " + nombre + ": rechazado. " + texto);
    }

    /**
     * Sends a Kafka notice of a new interchange. If Kafka fails, the interchange stays registered.
     * @param mensaje Interchange registered
     * @param nombre Name of the file
     */
    private void avisar(MensajeEdi mensaje, String nombre) {
        String aviso = "{\"emisor\":\"" + Util.json(mensaje.getEmisor()) + "\",\"referencia\":\""
                + Util.json(mensaje.getReferencia()) + "\",\"tipo\":\"" + mensaje.getTipo()
                + "\",\"fichero\":\"" + Util.json(nombre) + "\",\"contenedores\":" + mensaje.getContenedores().size()
                + ",\"servidor\":\"" + entorno.getServidor() + "\"}";
        try {
            kafka.send("edi.mensajes", mensaje.getEmisor() + "/" + mensaje.getReferencia(), aviso);
        } catch (RuntimeException e) {
            log.warn("EDI " + nombre + ": registrado, pero no se pudo avisar por Kafka (" + Util.resumen(e) + ")");
        }
    }

    /**
     * Returns to entrada the files left in en_curso by a server that went down
     * @param reservados Files of the en_curso folder
     */
    private void devolverAbandonados(File[] reservados) {
        long limite = System.currentTimeMillis() - ABANDONADO_MS;
        for (int i = 0; i < reservados.length; i++) {
            File fichero = reservados[i];
            if (fichero.lastModified() > 0 && fichero.lastModified() < limite) {
                String nombre = fichero.getName();
                if (fichero.renameTo(new File(entrada, nombre))) {
                    log.warn("EDI " + nombre + ": llevaba más de cinco minutos en curso y vuelve a entrada");
                }
            }
        }
    }

    /**
     * Returns the whole text of a file (ISO 8859-1, the encoding of UNOA)
     * @param fichero File to read
     * @return Text of the file
     * @throws IOException If the file cannot be read.
     */
    private static String leerFichero(File fichero) throws IOException {
        StringBuilder texto = new StringBuilder();
        try (FileInputStream bytes = new FileInputStream(fichero);
                BufferedReader lector = new BufferedReader(new InputStreamReader(bytes, "ISO-8859-1"))) {
            int caracter = lector.read();
            while (caracter != -1) {
                texto.append((char) caracter);
                caracter = lector.read();
            }
        }
        return texto.toString();
    }
}