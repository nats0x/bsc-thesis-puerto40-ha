package local.tfg.minitos;

import java.util.List;

/**
 * This class represents the data read from an EDIFACT interchange.
 */
public class MensajeEdi {

    /** Code of the sender */
    private String emisor;
    /** Reference of the interchange */
    private String referencia;
    /** Type of the message */
    private TipoMensajeEdi tipo;
    /** Voyage number of the vessel, or null */
    private String viaje;
    /** Codes of the containers of the message */
    private List<String> contenedores;

    /**
     * Constructor of the MensajeEdi class
     * @param emisor Code of the sender
     * @param referencia Reference of the interchange
     * @param tipo Type of the message
     * @param viaje Voyage number of the vessel, or null
     * @param contenedores Codes of the containers of the message
     */
    public MensajeEdi(String emisor, String referencia, TipoMensajeEdi tipo, String viaje, List<String> contenedores) {
        this.emisor = emisor;
        this.referencia = referencia;
        this.tipo = tipo;
        this.viaje = viaje;
        this.contenedores = contenedores;
    }

    /**
     * Returns the code of the sender
     * @return Code of the sender
     */
    public String getEmisor() {
        return emisor;
    }

    /**
     * Returns the reference of the interchange
     * @return Reference of the interchange
     */
    public String getReferencia() {
        return referencia;
    }

    /**
     * Returns the type of the message
     * @return Type of the message
     */
    public TipoMensajeEdi getTipo() {
        return tipo;
    }

    /**
     * Returns the voyage number of the vessel
     * @return Voyage number of the vessel, or null
     */
    public String getViaje() {
        return viaje;
    }

    /**
     * Returns the codes of the containers of the message
     * @return Codes of the containers of the message
     */
    public List<String> getContenedores() {
        return contenedores;
    }
}