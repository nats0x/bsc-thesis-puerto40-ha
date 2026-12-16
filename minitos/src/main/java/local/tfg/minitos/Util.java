package local.tfg.minitos;

import java.sql.SQLException;
import java.util.Date;

/**
 * This class represents the helper operations shared by the other classes.
 */
public class Util {

    /** Oracle error code of a repeated key (ORA-00001) */
    public static final int ORA_CLAVE_REPETIDA = 1;

    /** Oracle error code of a missing table (ORA-00942) */
    public static final int ORA_TABLA_NO_EXISTE = 942;

    /** Maximum length of an error summary */
    private static final int RESUMEN_MAXIMO = 200;

    /**
     * Constructor of the Util class (static members only)
     */
    private Util() {
    }

    /**
     * Returns the value of a column as text
     * @param valor Value of the column
     * @return Text of the column, or null if empty
     */
    public static String texto(Object valor) {
        if (valor == null) {
            return null;
        }
        return valor.toString();
    }

    /**
     * Returns the value of a column as a long number
     * @param valor Value of the column
     * @return Number of the column, or 0 if empty
     */
    public static long numero(Object valor) {
        if (valor == null) {
            return 0;
        }
        return ((Number) valor).longValue();
    }

    /**
     * Returns the value of a column as an int number
     * @param valor Value of the column
     * @return Number of the column, or 0 if empty
     */
    public static int entero(Object valor) {
        return (int) numero(valor);
    }

    /**
     * Returns the date of a column in milliseconds since 1970
     * @param valor Value of the column
     * @return Milliseconds of the date, or null if empty
     */
    public static Long milisegundos(Object valor) {
        if (valor == null) {
            return null;
        }
        return ((Date) valor).getTime();
    }

    /**
     * Returns the first line of the root cause of an error
     * @param error Exception caught
     * @return Message of 200 characters at most
     */
    public static String resumen(Throwable error) {
        Throwable causa = error;
        while (causa.getCause() != null) {
            causa = causa.getCause();
        }
        String texto = causa.getMessage();
        if (texto == null) {
            texto = causa.getClass().getSimpleName();
        }
        int salto = texto.indexOf('\n');
        if (salto > 0) {
            texto = texto.substring(0, salto);
        }
        texto = texto.trim();
        if (texto.length() > RESUMEN_MAXIMO) {
            texto = texto.substring(0, RESUMEN_MAXIMO);
        }
        return texto;
    }

    /**
     * Returns the Oracle error code of an exception
     * @param error Exception caught
     * @return Oracle error code, or 0 if the error is not from the database
     */
    public static int codigoOracle(Throwable error) {
        Throwable causa = error;
        while (causa != null) {
            if (causa instanceof SQLException) {
                return ((SQLException) causa).getErrorCode();
            }
            causa = causa.getCause();
        }
        return 0;
    }

    /**
     * Returns a text escaped to be placed inside a JSON string
     * @param texto Original text
     * @return Escaped text, or an empty text if null
     */
    public static String json(String texto) {
        if (texto == null) {
            return "";
        }
        String limpio = texto.replace("\\", "\\\\");
        limpio = limpio.replace("\"", "\\\"");
        limpio = limpio.replace("\n", " ");
        limpio = limpio.replace("\r", " ");
        limpio = limpio.replace("\t", " ");
        return limpio;
    }

    /**
     * Returns the value of a field of a flat JSON message
     * @param json JSON message
     * @param campo Name of the field
     * @return Value of the field, or null if missing
     */
    public static String campoJson(String json, String campo) {
        if (json == null) {
            return null;
        }
        int nombre = json.indexOf("\"" + campo + "\"");
        if (nombre < 0) {
            return null;
        }
        int inicio = json.indexOf(':', nombre + campo.length() + 2);
        if (inicio < 0) {
            return null;
        }
        inicio++;
        while (inicio < json.length() && json.charAt(inicio) == ' ') {
            inicio++;
        }
        if (inicio >= json.length()) {
            return null;
        }
        int fin;
        if (json.charAt(inicio) == '"') {
            inicio++;
            fin = json.indexOf('"', inicio);
            if (fin < 0) {
                return null;
            }
            return json.substring(inicio, fin);
        }
        fin = inicio;
        while (fin < json.length() && json.charAt(fin) != ',' && json.charAt(fin) != '}') {
            fin++;
        }
        return json.substring(inicio, fin).trim();
    }
}