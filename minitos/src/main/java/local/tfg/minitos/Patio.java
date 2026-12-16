package local.tfg.minitos;

import java.util.Map;

/**
 * This class represents the size of the container yard and its placement rule.
 */
public class Patio {

    /** Letters of the blocks */
    public static final String BLOQUES = "ABCDEFGH";

    /** Bays of each block */
    public static final int BAHIAS = 20;

    /** Rows of each block */
    public static final int FILAS = 6;

    /** Containers that fit in one stack */
    public static final int ALTURAS = 5;

    /**
     * Constructor of the Patio class (static members only)
     */
    private Patio() {
    }

    /**
     * Returns the containers that fit in one block
     * @return Capacity of one block
     */
    public static int capacidadDeUnBloque() {
        return BAHIAS * FILAS * ALTURAS;
    }

    /**
     * Returns the block with fewer containers. If two blocks tie, the first letter wins.
     * @param ocupados Containers of each block (a missing block is empty)
     * @return Letter of the chosen block
     */
    public static String bloqueMenosOcupado(Map<String, Integer> ocupados) {
        String elegido = null;
        int menor = 0;
        for (int i = 0; i < BLOQUES.length(); i++) {
            String bloque = BLOQUES.substring(i, i + 1);
            int cuantos = 0;
            if (ocupados.containsKey(bloque)) {
                cuantos = ocupados.get(bloque);
            }
            if (elegido == null || cuantos < menor) {
                elegido = bloque;
                menor = cuantos;
            }
        }
        return elegido;
    }
}