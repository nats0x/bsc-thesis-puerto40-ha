package local.tfg.minitos;

/**
 * This class represents the containers of a vessel bound for one port of discharge.
 */
public class PuertoDescarga implements Comparable<PuertoDescarga> {

    /** UN/LOCODE of the port */
    private String puerto;
    /** Containers bound for the port */
    private int contenedores;

    /**
     * Constructor of the PuertoDescarga class
     * @param puerto UN/LOCODE of the port
     */
    public PuertoDescarga(String puerto) {
        this.puerto = puerto;
        this.contenedores = 0;
    }

    /**
     * Adds one container to the count of the port
     */
    public void sumarUno() {
        contenedores++;
    }

    /**
     * Compares two ports. The one with more containers goes first, then by code.
     * @param otro Port to compare with
     * @return Negative if this port goes first, positive if it goes after, 0 if equal
     */
    @Override
    public int compareTo(PuertoDescarga otro) {
        if (otro.contenedores != this.contenedores) {
            return otro.contenedores - this.contenedores;
        }
        return this.puerto.compareTo(otro.puerto);
    }

    /**
     * Returns the code of the port
     * @return UN/LOCODE of the port
     */
    public String getPuerto() {
        return puerto;
    }

    /**
     * Returns the containers bound for the port
     * @return Containers bound for the port
     */
    public int getContenedores() {
        return contenedores;
    }
}