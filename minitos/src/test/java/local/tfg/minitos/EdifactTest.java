package local.tfg.minitos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

/**
 * This class represents the unit tests of the Edifact class.
 */
public class EdifactTest {

    /** Valid COPRAR interchange with two containers */
    private static final String COPRAR = "UNB+UNOA:2+NAVIERA1+TFGTERM+261205:1830+000037'\n"
            + "UNH+1+COPRAR:D:95B:UN:ITG12'\n"
            + "BGM+43+ORD000037+9'\n"
            + "TDT+20+ATX2611+1++NV1:172:20'\n"
            + "LOC+11+ESTFG:139:6'\n"
            + "NAD+CA+NV1:160:20'\n"
            + "EQD+CN+TFGU1000008+22G1:102:5++3+5'\n"
            + "MEA+AAE+G+KGM:24500'\n"
            + "EQD+CN+TFGU1000136+45G1:102:5++3+5'\n"
            + "CNT+16:2'\n"
            + "UNT+10+1'\n"
            + "UNZ+1+000037'\n";

    /**
     * Checks the data read from a valid interchange
     * @throws FormatoEdiException If the interchange is not valid.
     */
    @Test
    public void leeUnCoprar() throws FormatoEdiException {
        MensajeEdi mensaje = Edifact.leer(COPRAR);
        assertEquals("NAVIERA1", mensaje.getEmisor());
        assertEquals("000037", mensaje.getReferencia());
        assertEquals(TipoMensajeEdi.COPRAR, mensaje.getTipo());
        assertEquals("ATX2611", mensaje.getViaje());
        assertEquals(2, mensaje.getContenedores().size());
        assertEquals("TFGU1000136", mensaje.getContenedores().get(1));
    }

    /**
     * Checks that a file without the final UNZ is rejected
     */
    @Test
    public void faltaElUnz() {
        String cortado = COPRAR.replace("UNZ+1+000037'\n", "");
        assertThrows(FormatoEdiException.class, () -> Edifact.leer(cortado));
    }

    /**
     * Checks that a UNT with a wrong count of segments is rejected
     */
    @Test
    public void untConOtroRecuento() {
        String malContado = COPRAR.replace("UNT+10+1'", "UNT+9+1'");
        assertThrows(FormatoEdiException.class, () -> Edifact.leer(malContado));
    }

    /**
     * Checks that a UNZ with a reference other than the UNB one is rejected
     */
    @Test
    public void unzConOtraReferencia() {
        String otraReferencia = COPRAR.replace("UNZ+1+000037'", "UNZ+1+000038'");
        assertThrows(FormatoEdiException.class, () -> Edifact.leer(otraReferencia));
    }

    /**
     * Checks that a message type not accepted by the terminal is rejected
     */
    @Test
    public void tipoNoAdmitido() {
        String otroTipo = COPRAR.replace("COPRAR:D:95B", "INVOIC:D:96A");
        assertThrows(FormatoEdiException.class, () -> Edifact.leer(otroTipo));
    }

    /**
     * Checks that an empty file is rejected
     */
    @Test
    public void ficheroVacio() {
        assertThrows(FormatoEdiException.class, () -> Edifact.leer("  "));
    }
}