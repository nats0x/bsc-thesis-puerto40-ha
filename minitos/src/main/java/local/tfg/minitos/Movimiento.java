package local.tfg.minitos;

/**
 * This enum represents the movement of a work order.
 */
public enum Movimiento {
    /** From the vessel to the yard */
    DESCARGA("del buque al patio"),
    /** From the yard to the vessel */
    CARGA("del patio al buque"),
    /** From one yard block to another */
    TRASLADO("de un bloque del patio a otro");

    /** Description of the movement */
    private final String descripcion;

    /**
     * Constructor of the Movimiento enum
     * @param descripcion Description of the movement
     */
    Movimiento(String descripcion) {
        this.descripcion = descripcion;
    }

    /**
     * Returns the description of the movement
     * @return Description of the movement
     */
    public String getDescripcion() {
        return descripcion;
    }
}