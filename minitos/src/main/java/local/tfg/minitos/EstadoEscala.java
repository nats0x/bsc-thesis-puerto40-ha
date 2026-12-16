package local.tfg.minitos;

/**
 * This enum represents the state of a vessel call.
 */
public enum EstadoEscala {
    /** Vessel not berthed yet */
    PREVISTA,
    /** Vessel berthed, cranes working */
    EN_OPERACION,
    /** Vessel already departed */
    TERMINADA
}