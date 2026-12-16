package local.tfg.minitos;

/**
 * This class represents the exception of an EDI file that cannot be read.
 */
public class FormatoEdiException extends Exception {

    /** Version of the class for serialization */
    private static final long serialVersionUID = 1L;

    /**
     * Constructor of the FormatoEdiException class
     * @param mensaje Reason of the rejection
     */
    public FormatoEdiException(String mensaje) {
        super(mensaje);
    }
}