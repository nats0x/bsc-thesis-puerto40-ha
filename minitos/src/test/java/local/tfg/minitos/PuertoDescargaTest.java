package local.tfg.minitos;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * This class represents the unit tests of the PuertoDescarga class.
 */
public class PuertoDescargaTest {

    /**
     * Checks that the port with more containers goes first, then by code
     */
    @Test
    public void ordenDeLaLista() {
        PuertoDescarga valencia = new PuertoDescarga("ESVLC");
        PuertoDescarga genova = new PuertoDescarga("ITGOA");
        PuertoDescarga pireo = new PuertoDescarga("GRPIR");
        valencia.sumarUno();
        genova.sumarUno();
        genova.sumarUno();
        pireo.sumarUno();

        List<PuertoDescarga> puertos = new ArrayList<>();
        puertos.add(valencia);
        puertos.add(pireo);
        puertos.add(genova);
        Collections.sort(puertos);

        assertEquals("ITGOA", puertos.get(0).getPuerto());
        assertEquals("ESVLC", puertos.get(1).getPuerto());
        assertEquals("GRPIR", puertos.get(2).getPuerto());
    }
}