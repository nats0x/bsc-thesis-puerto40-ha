package local.tfg.minitos;

import java.util.Map;

/**
 * This class represents a work order on a container.
 */
public class Orden {

    /** Number of the order */
    private long numero;
    /** ISO 6346 code of the container */
    private String contenedor;
    /** Movement of the order */
    private Movimiento movimiento;
    /** Yard block of origin or destination */
    private String bloque;
    /** Crane that did the movement, or null */
    private String equipo;
    /** State of the order */
    private EstadoOrden estado;
    /** Creation time, in milliseconds */
    private Long creada;
    /** Time sent to Kafka, or null */
    private Long enviada;
    /** Time of the ECS answer, or null */
    private Long confirmada;
    /** Server that created the order */
    private String servidor;

    /**
     * Constructor of the Orden class
     * @param fila Row of the ORDEN_TRABAJO table
     */
    public Orden(Map<String, Object> fila) {
        this.numero = Util.numero(fila.get("numero"));
        this.contenedor = Util.texto(fila.get("contenedor"));
        this.movimiento = Movimiento.valueOf(Util.texto(fila.get("movimiento")));
        this.bloque = Util.texto(fila.get("bloque"));
        this.equipo = Util.texto(fila.get("equipo"));
        this.estado = EstadoOrden.valueOf(Util.texto(fila.get("estado")));
        this.creada = Util.milisegundos(fila.get("creada"));
        this.enviada = Util.milisegundos(fila.get("enviada"));
        this.confirmada = Util.milisegundos(fila.get("confirmada"));
        this.servidor = Util.texto(fila.get("servidor"));
    }

    /**
     * Returns the message sent to the ECS through Kafka
     * @return JSON representation of the order
     */
    public String mensajeParaElEcs() {
        return "{\"numero\":" + numero + ",\"contenedor\":\"" + Util.json(contenedor) + "\",\"movimiento\":\""
                + movimiento + "\",\"bloque\":\"" + Util.json(bloque) + "\"}";
    }

    /**
     * Returns the number of the order
     * @return Number of the order
     */
    public long getNumero() {
        return numero;
    }

    /**
     * Returns the code of the container
     * @return Code of the container
     */
    public String getContenedor() {
        return contenedor;
    }

    /**
     * Returns the movement of the order
     * @return Movement of the order
     */
    public Movimiento getMovimiento() {
        return movimiento;
    }

    /**
     * Returns the yard block of the order
     * @return Yard block of the order
     */
    public String getBloque() {
        return bloque;
    }

    /**
     * Returns the crane that did the movement
     * @return Name of the crane, or null
     */
    public String getEquipo() {
        return equipo;
    }

    /**
     * Returns the state of the order
     * @return State of the order
     */
    public EstadoOrden getEstado() {
        return estado;
    }

    /**
     * Returns the creation time of the order
     * @return Creation time, in milliseconds
     */
    public Long getCreada() {
        return creada;
    }

    /**
     * Returns the time the order was sent to Kafka
     * @return Time sent, in milliseconds, or null
     */
    public Long getEnviada() {
        return enviada;
    }

    /**
     * Returns the time of the ECS answer
     * @return Time of the answer, in milliseconds, or null
     */
    public Long getConfirmada() {
        return confirmada;
    }

    /**
     * Returns the server that created the order
     * @return Server that created the order
     */
    public String getServidor() {
        return servidor;
    }
}