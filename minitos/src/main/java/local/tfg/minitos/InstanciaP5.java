package local.tfg.minitos;

/**
 * This class represents the P5 transactions served by one RAC instance.
 */
public class InstanciaP5 {

    /** Name of the instance */
    private String instancia;
    /** Transactions served by the instance */
    private long transacciones;
    /** Number of the last transaction served */
    private long ultimoNumero;
    /** Time of the last transaction, in milliseconds */
    private long ultimoInstante;

    /**
     * Constructor of the InstanciaP5 class
     * @param instancia Name of the instance
     */
    public InstanciaP5(String instancia) {
        this.instancia = instancia;
        this.transacciones = 0;
    }

    /**
     * Adds a transaction to the count of the instance
     * @param numero Number of the transaction
     * @param instante Time of the transaction, in milliseconds
     */
    public void anotar(long numero, long instante) {
        transacciones++;
        ultimoNumero = numero;
        ultimoInstante = instante;
    }

    /**
     * Returns the name of the instance
     * @return Name of the instance
     */
    public String getInstancia() {
        return instancia;
    }

    /**
     * Returns the transactions served by the instance
     * @return Transactions served by the instance
     */
    public long getTransacciones() {
        return transacciones;
    }

    /**
     * Returns the number of the last transaction served
     * @return Number of the last transaction served
     */
    public long getUltimoNumero() {
        return ultimoNumero;
    }

    /**
     * Returns the time of the last transaction
     * @return Time of the last transaction, in milliseconds
     */
    public long getUltimoInstante() {
        return ultimoInstante;
    }
}