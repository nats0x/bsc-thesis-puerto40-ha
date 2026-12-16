package local.tfg.minitos;

import java.util.Map;

/**
 * This class represents the call of a vessel at the terminal.
 */
public class Escala {

    /** Milliseconds of one hour */
    private static final double MS_POR_HORA = 3600000.0;

    /** Identifier of the call */
    private long id;
    /** Name of the vessel */
    private String buque;
    /** Shipping line of the vessel */
    private String naviera;
    /** Voyage number of the vessel */
    private String viaje;
    /** Metre of the quay where the berth starts */
    private int desdeMetro;
    /** Metre of the quay where the berth ends */
    private int hastaMetro;
    /** Estimated time of berthing, in milliseconds */
    private Long atraque;
    /** Estimated time of departure, in milliseconds */
    private Long salida;
    /** Planned movements of the call */
    private int movPrevistos;
    /** Movements already done */
    private int movHechos;

    /**
     * Constructor of the Escala class
     * @param fila Row of the ESCALA table joined with BUQUE
     */
    public Escala(Map<String, Object> fila) {
        this.id = Util.numero(fila.get("id"));
        this.buque = Util.texto(fila.get("buque"));
        this.naviera = Util.texto(fila.get("naviera"));
        this.viaje = Util.texto(fila.get("viaje"));
        this.desdeMetro = Util.entero(fila.get("desde_m"));
        this.hastaMetro = Util.entero(fila.get("hasta_m"));
        this.atraque = Util.milisegundos(fila.get("atraque"));
        this.salida = Util.milisegundos(fila.get("salida"));
        this.movPrevistos = Util.entero(fila.get("mov_previstos"));
        this.movHechos = Util.entero(fila.get("mov_hechos"));
    }

    /**
     * Returns the state of the call at the current time
     * @return State of the call
     */
    public EstadoEscala getEstado() {
        long ahora = System.currentTimeMillis();
        if (ahora < atraque) {
            return EstadoEscala.PREVISTA;
        }
        if (ahora < salida) {
            return EstadoEscala.EN_OPERACION;
        }
        return EstadoEscala.TERMINADA;
    }

    /**
     * Returns the metres of quay used by the vessel
     * @return Metres of quay used by the vessel
     */
    public int metrosDeMuelle() {
        return hastaMetro - desdeMetro;
    }

    /**
     * Returns the hours since the vessel berthed
     * @return Hours berthed, or 0 if not berthed yet
     */
    public double horasAtracado() {
        long milisegundos = System.currentTimeMillis() - atraque;
        if (milisegundos < 0) {
            return 0;
        }
        return milisegundos / MS_POR_HORA;
    }

    /**
     * Returns the identifier of the call
     * @return Identifier of the call
     */
    public long getId() {
        return id;
    }

    /**
     * Returns the name of the vessel
     * @return Name of the vessel
     */
    public String getBuque() {
        return buque;
    }

    /**
     * Returns the shipping line of the vessel
     * @return Shipping line of the vessel
     */
    public String getNaviera() {
        return naviera;
    }

    /**
     * Returns the voyage number of the vessel
     * @return Voyage number of the vessel
     */
    public String getViaje() {
        return viaje;
    }

    /**
     * Returns the metre where the berth starts
     * @return Metre where the berth starts
     */
    public int getDesdeMetro() {
        return desdeMetro;
    }

    /**
     * Returns the metre where the berth ends
     * @return Metre where the berth ends
     */
    public int getHastaMetro() {
        return hastaMetro;
    }

    /**
     * Returns the estimated time of berthing
     * @return Time of berthing, in milliseconds
     */
    public Long getAtraque() {
        return atraque;
    }

    /**
     * Returns the estimated time of departure
     * @return Time of departure, in milliseconds
     */
    public Long getSalida() {
        return salida;
    }

    /**
     * Returns the planned movements of the call
     * @return Planned movements of the call
     */
    public int getMovPrevistos() {
        return movPrevistos;
    }

    /**
     * Returns the movements already done
     * @return Movements already done
     */
    public int getMovHechos() {
        return movHechos;
    }
}