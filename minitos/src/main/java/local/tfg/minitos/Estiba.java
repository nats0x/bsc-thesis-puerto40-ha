package local.tfg.minitos;

/**
 * This class represents the stowage position rules of ISO 9711 (bay, row and tier).
 */
public class Estiba {

    /** ISO tier just below the first tier on deck */
    private static final int BASE_CUBIERTA = 80;

    /**
     * Constructor of the Estiba class (static members only)
     */
    private Estiba() {
    }

    /**
     * Returns whether a container is 40 or 45 feet long
     * @param tipo ISO 6346 type of the container
     * @return True if the container is 40 or 45 feet long, false otherwise
     */
    public static boolean esLargo(String tipo) {
        return tipo != null && (tipo.startsWith("4") || tipo.startsWith("L"));
    }

    /**
     * Returns the TEU of a container
     * @param tipo ISO 6346 type of the container
     * @return 1 for 20 feet, 2 for 40 or 45 feet
     */
    public static int teu(String tipo) {
        if (esLargo(tipo)) {
            return 2;
        }
        return 1;
    }

    /**
     * Returns the ISO bay of a container. Section 1 holds bays 01, 02 and 03.
     * @param seccion Section of the vessel, from 1
     * @param tipo ISO 6346 type of the container
     * @return Odd bay for 20 feet, even bay for 40 or 45 feet
     */
    public static int bahia(int seccion, String tipo) {
        int primera = 4 * seccion - 3;
        if (esLargo(tipo)) {
            return primera + 1;
        }
        return primera;
    }

    /**
     * Returns the ISO row of a row counted from port side
     * @param fila Row counted from port side, from 1
     * @param filas Number of rows of the vessel
     * @return 00 in the centre, odd to starboard, even to port
     */
    public static int fila(int fila, int filas) {
        if (filas % 2 == 1) {
            int centro = (filas + 1) / 2;
            if (fila == centro) {
                return 0;
            }
            if (fila > centro) {
                return 2 * (fila - centro) - 1;
            }
            return 2 * (centro - fila);
        }
        int mitad = filas / 2;
        if (fila > mitad) {
            return 2 * (fila - mitad) - 1;
        }
        return 2 * (mitad - fila + 1);
    }

    /**
     * Returns the ISO tier of a container on deck
     * @param altura Tier in the stack, from 1
     * @return 82 for the first tier, 84 for the second, and so on
     */
    public static int altura(int altura) {
        return BASE_CUBIERTA + 2 * altura;
    }

    /**
     * Returns the full ISO 9711 position of a container
     * @param seccion Section of the vessel, from 1
     * @param fila Row counted from port side, from 1
     * @param altura Tier in the stack, from 1
     * @param filas Number of rows of the vessel
     * @param tipo ISO 6346 type of the container
     * @return Position of six digits, for example 030482
     */
    public static String posicion(int seccion, int fila, int altura, int filas, String tipo) {
        return dosCifras(bahia(seccion, tipo)) + dosCifras(fila(fila, filas)) + dosCifras(altura(altura));
    }

    /**
     * Returns a number written with two digits
     * @param numero Number from 0 to 99
     * @return Text of two digits, for example 03
     */
    private static String dosCifras(int numero) {
        if (numero < 10) {
            return "0" + numero;
        }
        return String.valueOf(numero);
    }
}