package local.tfg.minitos;

/**
 * This enum represents the state of a work order.
 */
public enum EstadoOrden {
    /** Stored in the database, not sent yet */
    PENDIENTE,
    /** Sent to Kafka, waiting for the ECS */
    ENVIADA,
    /** Movement done by the crane */
    CONFIRMADA,
    /** Movement not done by the crane */
    FALLIDA
}