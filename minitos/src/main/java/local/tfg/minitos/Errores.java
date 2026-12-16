package local.tfg.minitos;

import java.util.HashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * This class represents the error handler of the API (answers with a JSON message).
 */
@RestControllerAdvice
public class Errores {

    /** Logger of the class */
    private static final Logger log = LoggerFactory.getLogger(Errores.class);

    /**
     * Constructor of the Errores class
     */
    public Errores() {
    }

    /**
     * Returns the response for a request that cannot be served
     * @param e Exception thrown by the controller
     * @return Response with the HTTP status and the message
     */
    @ExceptionHandler(ErrorPeticion.class)
    public ResponseEntity<Map<String, String>> peticion(ErrorPeticion e) {
        return ResponseEntity.status(e.getEstado()).body(mensaje(e.getMessage()));
    }

    /**
     * Returns the response for a database failure (HTTP 503)
     * @param e Data access exception
     * @return Response with the first line of the error
     */
    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<Map<String, String>> baseDatos(DataAccessException e) {
        log.warn("Base de datos: " + Util.resumen(e));
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(mensaje("La base de datos no responde. " + Util.resumen(e)));
    }

    /**
     * Returns the body of an error response
     * @param texto Error message
     * @return Map with the error key
     */
    private static Map<String, String> mensaje(String texto) {
        Map<String, String> cuerpo = new HashMap<>();
        cuerpo.put("error", texto);
        return cuerpo;
    }
}