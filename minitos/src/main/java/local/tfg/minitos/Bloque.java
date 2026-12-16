package local.tfg.minitos;

/**
 * This class represents a block of the container yard (a grid of stacks).
 */
public class Bloque {

    /** Letter of the block */
    private String bloque;
    /** Number of bays */
    private int bahias;
    /** Number of rows */
    private int filas;
    /** Containers that fit in one stack */
    private int alturaMaxima;
    /** Containers stored in the block */
    private int contenedores;
    /** TEU stored in the block */
    private int teu;
    /** Owner of each slot, by bay, row and tier */
    private String[][][] pilas;

    /**
     * Constructor of the Bloque class
     * @param bloque Letter of the block
     * @param bahias Number of bays
     * @param filas Number of rows
     * @param alturaMaxima Containers that fit in one stack
     */
    public Bloque(String bloque, int bahias, int filas, int alturaMaxima) {
        this.bloque = bloque;
        this.bahias = bahias;
        this.filas = filas;
        this.alturaMaxima = alturaMaxima;
        this.contenedores = 0;
        this.teu = 0;
        this.pilas = new String[bahias][filas][alturaMaxima];
    }

    /**
     * Adds a container to its slot. If the slot is outside the block or taken, nothing is done.
     * @param bahia Bay of the slot, from 1
     * @param fila Row of the slot, from 1
     * @param altura Tier of the slot, from 1
     * @param propietario Owner of the container
     * @param tipo ISO 6346 type of the container
     */
    public void colocar(int bahia, int fila, int altura, String propietario, String tipo) {
        boolean bahiaValida = bahia >= 1 && bahia <= bahias;
        boolean filaValida = fila >= 1 && fila <= filas;
        boolean alturaValida = altura >= 1 && altura <= alturaMaxima;
        if (bahiaValida && filaValida && alturaValida && pilas[bahia - 1][fila - 1][altura - 1] == null) {
            pilas[bahia - 1][fila - 1][altura - 1] = propietario;
            contenedores++;
            teu = teu + Estiba.teu(tipo);
        }
    }

    /**
     * Returns the letter of the block
     * @return Letter of the block
     */
    public String getBloque() {
        return bloque;
    }

    /**
     * Returns the number of bays
     * @return Number of bays
     */
    public int getBahias() {
        return bahias;
    }

    /**
     * Returns the number of rows
     * @return Number of rows
     */
    public int getFilas() {
        return filas;
    }

    /**
     * Returns the containers that fit in one stack
     * @return Containers that fit in one stack
     */
    public int getAlturaMaxima() {
        return alturaMaxima;
    }

    /**
     * Returns the containers stored in the block
     * @return Containers stored in the block
     */
    public int getContenedores() {
        return contenedores;
    }

    /**
     * Returns the TEU stored in the block
     * @return TEU stored in the block
     */
    public int getTeu() {
        return teu;
    }

    /**
     * Returns the owner of each slot of the block
     * @return Owner of each slot, by bay, row and tier
     */
    public String[][][] getPilas() {
        return pilas;
    }
}