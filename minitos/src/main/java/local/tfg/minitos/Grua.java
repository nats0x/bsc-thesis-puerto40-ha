package local.tfg.minitos;

import java.util.Map;

/**
 * This class represents a ship-to-shore crane of the quay.
 */
public class Grua {

    /** Name of the crane */
    private String nombre;
    /** Metre of the quay where the crane is */
    private int posicionMetro;
    /** State of the crane (TRABAJANDO or LIBRE) */
    private String estado;
    /** Identifier of the call served, or null if free */
    private Long escalaId;

    /**
     * Constructor of the Grua class
     * @param fila Row of the GRUA table
     */
    public Grua(Map<String, Object> fila) {
        this.nombre = Util.texto(fila.get("nombre"));
        this.posicionMetro = Util.entero(fila.get("posicion_m"));
        this.estado = Util.texto(fila.get("estado"));
        if (fila.get("escala_id") != null) {
            this.escalaId = Util.numero(fila.get("escala_id"));
        }
    }

    /**
     * Returns whether the crane works on a call
     * @param escala Call to check
     * @return True if the crane serves the call, false otherwise
     */
    public boolean atiende(Escala escala) {
        return escalaId != null && escalaId == escala.getId();
    }

    /**
     * Returns the name of the crane
     * @return Name of the crane
     */
    public String getNombre() {
        return nombre;
    }

    /**
     * Returns the metre of the quay where the crane is
     * @return Metre of the quay
     */
    public int getPosicionMetro() {
        return posicionMetro;
    }

    /**
     * Returns the state of the crane
     * @return State of the crane
     */
    public String getEstado() {
        return estado;
    }

    /**
     * Returns the identifier of the call served
     * @return Identifier of the call, or null if free
     */
    public Long getEscalaId() {
        return escalaId;
    }
}