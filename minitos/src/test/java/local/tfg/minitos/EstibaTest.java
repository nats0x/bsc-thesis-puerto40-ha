package local.tfg.minitos;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * This class represents the unit tests of the Estiba class.
 */
public class EstibaTest {

    /**
     * Checks the bays of section 1 (01 for 20 feet, 02 for 40 feet)
     */
    @Test
    public void bahiasDeLaPrimeraSeccion() {
        assertEquals(1, Estiba.bahia(1, "22G1"));
        assertEquals(2, Estiba.bahia(1, "45G1"));
    }

    /**
     * Checks the bays of section 2 (05 and 06)
     */
    @Test
    public void bahiasDeLaSegundaSeccion() {
        assertEquals(5, Estiba.bahia(2, "22G1"));
        assertEquals(6, Estiba.bahia(2, "42G1"));
    }

    /**
     * Checks the rows of a vessel with six rows (06, 04, 02, 01, 03 and 05)
     */
    @Test
    public void filasConNumeroPar() {
        assertEquals(6, Estiba.fila(1, 6));
        assertEquals(4, Estiba.fila(2, 6));
        assertEquals(2, Estiba.fila(3, 6));
        assertEquals(1, Estiba.fila(4, 6));
        assertEquals(3, Estiba.fila(5, 6));
        assertEquals(5, Estiba.fila(6, 6));
    }

    /**
     * Checks the rows of a vessel with five rows (04, 02, 00, 01 and 03)
     */
    @Test
    public void filasConNumeroImpar() {
        assertEquals(4, Estiba.fila(1, 5));
        assertEquals(2, Estiba.fila(2, 5));
        assertEquals(0, Estiba.fila(3, 5));
        assertEquals(1, Estiba.fila(4, 5));
        assertEquals(3, Estiba.fila(5, 5));
    }

    /**
     * Checks the tiers on deck (82 for the first, 86 for the third)
     */
    @Test
    public void alturasEnCubierta() {
        assertEquals(82, Estiba.altura(1));
        assertEquals(86, Estiba.altura(3));
    }

    /**
     * Checks the full position of a 40 feet container
     */
    @Test
    public void posicionCompleta() {
        assertEquals("020484", Estiba.posicion(1, 2, 2, 6, "45G1"));
    }

    /**
     * Checks the TEU of a container (1 for 20 feet, 2 for 40 or 45 feet)
     */
    @Test
    public void teu() {
        assertEquals(1, Estiba.teu("22G1"));
        assertEquals(2, Estiba.teu("42G1"));
        assertEquals(2, Estiba.teu("L5G1"));
    }
}