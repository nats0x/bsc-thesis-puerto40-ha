package local.tfg.minitos;

import java.util.Map;

/**
 * This class represents a container on board a vessel.
 */
public class Contenedor {

    /** ISO 6346 code of the container */
    private String codigo;
    /** Section of the vessel, from 1 */
    private int bahia;
    /** Row counted from port side, from 1 */
    private int fila;
    /** Tier in the stack, from 1 */
    private int altura;
    /** UN/LOCODE of the port of discharge */
    private String puertoDescarga;
    /** ISO 6346 type of the container */
    private String tipo;
    /** Verified gross mass, in kilograms */
    private int pesoKg;
    /** ISO 9711 position of six digits */
    private String posicion;

    /**
     * Constructor of the Contenedor class
     * @param datos Row of the CONTENEDOR table
     */
    public Contenedor(Map<String, Object> datos) {
        this.codigo = Util.texto(datos.get("codigo"));
        this.bahia = Util.entero(datos.get("bahia"));
        this.fila = Util.entero(datos.get("fila"));
        this.altura = Util.entero(datos.get("altura"));
        this.puertoDescarga = Util.texto(datos.get("puerto_descarga"));
        this.tipo = Util.texto(datos.get("tipo"));
        this.pesoKg = Util.entero(datos.get("peso_kg"));
    }

    /**
     * Returns the code of the container
     * @return Code of the container
     */
    public String getCodigo() {
        return codigo;
    }

    /**
     * Returns the section of the vessel
     * @return Section of the vessel
     */
    public int getBahia() {
        return bahia;
    }

    /**
     * Returns the row counted from port side
     * @return Row counted from port side
     */
    public int getFila() {
        return fila;
    }

    /**
     * Returns the tier in the stack
     * @return Tier in the stack
     */
    public int getAltura() {
        return altura;
    }

    /**
     * Returns the port of discharge
     * @return UN/LOCODE of the port of discharge
     */
    public String getPuertoDescarga() {
        return puertoDescarga;
    }

    /**
     * Returns the type of the container
     * @return ISO 6346 type of the container
     */
    public String getTipo() {
        return tipo;
    }

    /**
     * Returns the verified gross mass
     * @return Verified gross mass, in kilograms
     */
    public int getPesoKg() {
        return pesoKg;
    }

    /**
     * Returns the TEU of the container
     * @return 1 for 20 feet, 2 for 40 or 45 feet
     */
    public int getTeu() {
        return Estiba.teu(tipo);
    }

    /**
     * Returns the ISO 9711 position of the container
     * @return Position of six digits, or null if not calculated yet
     */
    public String getPosicion() {
        return posicion;
    }

    /**
     * Sets the ISO 9711 position of the container
     * @param filasDelBuque Number of rows of the vessel
     */
    public void calcularPosicion(int filasDelBuque) {
        this.posicion = Estiba.posicion(bahia, fila, altura, filasDelBuque, tipo);
    }
}