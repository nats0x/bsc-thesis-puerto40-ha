package local.tfg.minitos;

import org.springframework.http.HttpStatus;

/**
 * This class represents the exception of a request that cannot be served.
 */
public class ErrorPeticion extends RuntimeException {

    /** Version of the class for serialization */
    private static final long serialVersionUID = 1L;

    /** HTTP status of the response */
    private final HttpStatus estado;

    /**
     * Constructor of the ErrorPeticion class
     * @param estado HTTP status of the response
     * @param mensaje Message for the user
     */
    public ErrorPeticion(HttpStatus estado, String mensaje) {
        super(mensaje);
        this.estado = estado;
    }

    /**
     * Returns the HTTP status of the response
     * @return HTTP status of the response
     */
    public HttpStatus getEstado() {
        return estado;
    }
}