package local.tfg.minitos;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

/**
 * This class represents the unit tests of the Patio class.
 */
public class PatioTest {

    /**
     * Checks that block A is chosen when the yard is empty
     */
    @Test
    public void patioVacio() {
        assertEquals("A", Patio.bloqueMenosOcupado(new HashMap<>()));
    }

    /**
     * Checks that the block with fewer containers is chosen
     */
    @Test
    public void ganaElMenosOcupado() {
        Map<String, Integer> ocupados = new HashMap<>();
        ocupados.put("A", 500);
        ocupados.put("B", 120);
        ocupados.put("C", 300);
        ocupados.put("D", 400);
        ocupados.put("E", 400);
        ocupados.put("F", 400);
        ocupados.put("G", 90);
        ocupados.put("H", 400);
        assertEquals("G", Patio.bloqueMenosOcupado(ocupados));
    }

    /**
     * Checks that a block of 20 bays, 6 rows and 5 tiers holds 600 containers
     */
    @Test
    public void capacidad() {
        assertEquals(600, Patio.capacidadDeUnBloque());
    }
}