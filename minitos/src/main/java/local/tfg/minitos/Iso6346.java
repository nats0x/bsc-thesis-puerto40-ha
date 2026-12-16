package local.tfg.minitos;

/**
 * This class represents the ISO 6346 container code (owner, category, serial and check digit).
 */
public class Iso6346 {

    /** Length of a container code */
    private static final int LONGITUD = 11;

    /** Letters allowed, in order */
    private static final String LETRAS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ";

    /** Value of each letter, from A to Z */
    private static final int[] VALORES = { 10, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 23, 24, 25, 26, 27, 28, 29,
            30, 31, 32, 34, 35, 36, 37, 38 };

    /**
     * Constructor of the Iso6346 class (static members only)
     */
    private Iso6346() {
    }

    /**
     * Returns a code in upper case, without spaces or hyphens
     * @param codigo Code as received
     * @return Clean code, or an empty text if null
     */
    public static String normalizar(String codigo) {
        if (codigo == null) {
            return "";
        }
        return codigo.replace(" ", "").replace("-", "").trim().toUpperCase();
    }

    /**
     * Returns whether a clean code has a valid format and check digit
     * @param codigo Code of 11 characters
     * @return True if the code is valid, false otherwise
     */
    public static boolean valido(String codigo) {
        if (codigo == null || codigo.length() != LONGITUD) {
            return false;
        }
        for (int i = 0; i < 4; i++) {
            if (LETRAS.indexOf(codigo.charAt(i)) < 0) {
                return false;
            }
        }
        char categoria = codigo.charAt(3);
        if (categoria != 'U' && categoria != 'J' && categoria != 'Z') {
            return false;
        }
        for (int i = 4; i < LONGITUD; i++) {
            if (codigo.charAt(i) < '0' || codigo.charAt(i) > '9') {
                return false;
            }
        }
        int cifraDeControl = codigo.charAt(LONGITUD - 1) - '0';
        return digitoDeControl(codigo) == cifraDeControl;
    }

    /**
     * Returns the check digit of the first ten characters of a code
     * @param codigo Code with at least ten valid characters
     * @return Check digit, from 0 to 9
     */
    public static int digitoDeControl(String codigo) {
        int suma = 0;
        int peso = 1;
        for (int i = 0; i < LONGITUD - 1; i++) {
            char c = codigo.charAt(i);
            int valor;
            if (c >= '0' && c <= '9') {
                valor = c - '0';
            } else {
                valor = VALORES[LETRAS.indexOf(c)];
            }
            suma = suma + valor * peso;
            peso = peso * 2;
        }
        return suma % 11 % 10;
    }
}