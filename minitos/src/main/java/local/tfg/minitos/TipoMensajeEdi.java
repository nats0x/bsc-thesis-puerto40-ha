package local.tfg.minitos;

/**
 * This enum represents the EDIFACT message types accepted by the terminal.
 */
public enum TipoMensajeEdi {
    /** Stowage plan of the vessel */
    BAPLIE("Plano de estiba del buque"),
    /** Loading or discharge order */
    COPRAR("Orden de carga o descarga"),
    /** Loading and discharge report */
    COARRI("Informe de carga y descarga"),
    /** Gate in and gate out report */
    CODECO("Entradas y salidas por la puerta"),
    /** Pick-up or delivery notice */
    COPARN("Aviso de retirada o entrega"),
    /** Stowage instructions */
    MOVINS("Instrucciones de estiba"),
    /** Verified gross mass of the container */
    VERMAS("Masa bruta verificada (VGM)");

    /** Description of the message type */
    private final String descripcion;

    /**
     * Constructor of the TipoMensajeEdi enum
     * @param descripcion Description of the message type
     */
    TipoMensajeEdi(String descripcion) {
        this.descripcion = descripcion;
    }

    /**
     * Returns the description of the message type
     * @return Description of the message type
     */
    public String getDescripcion() {
        return descripcion;
    }
}