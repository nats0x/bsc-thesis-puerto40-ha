package local.tfg.minitos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * This class represents the unit tests of the Iso6346 class.
 */
public class Iso6346Test {

    /**
     * Checks that a real code with its check digit is valid
     */
    @Test
    public void codigoCorrecto() {
        assertTrue(Iso6346.valido("CSQU3054383"));
    }

    /**
     * Checks that a code with another check digit is not valid
     */
    @Test
    public void cifraDeControlEquivocada() {
        assertFalse(Iso6346.valido("CSQU3054384"));
    }

    /**
     * Checks that the fourth letter must be U, J or Z
     */
    @Test
    public void categoriaEquivocada() {
        assertFalse(Iso6346.valido("CSQX3054383"));
    }

    /**
     * Checks that a code with another length is not valid
     */
    @Test
    public void longitudEquivocada() {
        assertFalse(Iso6346.valido("CSQU305438"));
    }

    /**
     * Checks that the check digit of CSQU305438 is 3
     */
    @Test
    public void calculoDeLaCifra() {
        assertEquals(3, Iso6346.digitoDeControl("CSQU305438"));
    }

    /**
     * Checks that spaces and hyphens are removed and the code is in upper case
     */
    @Test
    public void normalizar() {
        assertEquals("CSQU3054383", Iso6346.normalizar(" csqu 305438-3 "));
    }
}