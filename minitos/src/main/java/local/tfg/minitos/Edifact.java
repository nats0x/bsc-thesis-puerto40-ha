package local.tfg.minitos;

import java.util.ArrayList;
import java.util.List;

/**
 * This class represents a simple reader of EDIFACT interchanges.
 */
public class Edifact {

    /** Optional header with the usual separators */
    private static final String UNA_HABITUAL = "UNA:+.? '";

    /** Maximum length of the sender code */
    private static final int EMISOR_MAXIMO = 35;

    /** Maximum length of the interchange reference */
    private static final int REFERENCIA_MAXIMA = 14;

    /** Maximum length of the voyage number */
    private static final int VIAJE_MAXIMO = 17;

    /**
     * Constructor of the Edifact class (static members only)
     */
    private Edifact() {
    }

    /**
     * Reads an interchange and checks the counts of its UNT and UNZ segments
     * @param contenido Text of the file
     * @return Data of the interchange
     * @throws FormatoEdiException If the file is not valid or is incomplete.
     */
    public static MensajeEdi leer(String contenido) throws FormatoEdiException {
        String texto = sinCabecera(contenido);

        String emisor = null;
        String referencia = null;
        String referenciaFinal = null;
        String tipo = null;
        String viaje = null;
        List<String> contenedores = new ArrayList<>();

        boolean dentroDeMensaje = false;
        String referenciaMensaje = null;
        int segmentosDelMensaje = 0;
        int mensajes = 0;
        String mensajesDeclarados = null;

        List<String> segmentos = partir(texto, '\'');
        for (int i = 0; i < segmentos.size(); i++) {
            List<String> elementos = partir(segmentos.get(i).trim(), '+');
            String etiqueta = elementos.get(0);
            if (dentroDeMensaje) {
                segmentosDelMensaje++;
            }
            switch (etiqueta) {
                case "UNB":
                    emisor = dato(elementos, 2);
                    referencia = dato(elementos, 5);
                    break;
                case "UNH":
                    dentroDeMensaje = true;
                    segmentosDelMensaje = 1;
                    mensajes++;
                    referenciaMensaje = dato(elementos, 1);
                    if (tipo == null) {
                        tipo = dato(elementos, 2);
                    }
                    break;
                case "TDT":
                    if (viaje == null && !dato(elementos, 2).isEmpty()) {
                        viaje = dato(elementos, 2);
                    }
                    break;
                case "EQD":
                    if (dato(elementos, 1).equals("CN") && !dato(elementos, 2).isEmpty()) {
                        contenedores.add(Iso6346.normalizar(dato(elementos, 2)));
                    }
                    break;
                case "UNT":
                    comprobarUnt(dato(elementos, 1), dato(elementos, 2), segmentosDelMensaje, referenciaMensaje);
                    dentroDeMensaje = false;
                    break;
                case "UNZ":
                    mensajesDeclarados = dato(elementos, 1);
                    referenciaFinal = dato(elementos, 2);
                    break;
                default:
                    break;
            }
        }

        if (emisor == null) {
            throw new FormatoEdiException("falta el segmento UNB");
        }
        if (emisor.isEmpty() || referencia.isEmpty()) {
            throw new FormatoEdiException("el segmento UNB no trae emisor o referencia");
        }
        if (emisor.length() > EMISOR_MAXIMO || referencia.length() > REFERENCIA_MAXIMA) {
            throw new FormatoEdiException("el emisor o la referencia del UNB son demasiado largos");
        }
        if (tipo == null || tipo.isEmpty()) {
            throw new FormatoEdiException("falta el segmento UNH con el tipo de mensaje");
        }
        if (dentroDeMensaje) {
            throw new FormatoEdiException("falta el segmento UNT que cierra el mensaje");
        }
        if (referenciaFinal == null) {
            throw new FormatoEdiException("falta el segmento UNZ, el fichero está incompleto");
        }
        if (!referencia.equals(referenciaFinal)) {
            throw new FormatoEdiException("la referencia del UNZ no coincide con la del UNB");
        }
        if (!mensajesDeclarados.equals(String.valueOf(mensajes))) {
            throw new FormatoEdiException("el UNZ declara " + mensajesDeclarados + " mensajes y el intercambio tiene "
                    + mensajes);
        }
        TipoMensajeEdi tipoMensaje;
        try {
            tipoMensaje = TipoMensajeEdi.valueOf(tipo);
        } catch (IllegalArgumentException e) {
            throw new FormatoEdiException("el tipo de mensaje " + tipo + " no se admite en esta terminal");
        }
        if (viaje != null && viaje.length() > VIAJE_MAXIMO) {
            viaje = viaje.substring(0, VIAJE_MAXIMO);
        }
        return new MensajeEdi(emisor, referencia, tipoMensaje, viaje, contenedores);
    }

    /**
     * Returns the text of a file without the optional UNA header
     * @param contenido Text of the file
     * @return Text that starts at the UNB segment
     * @throws FormatoEdiException If the file is empty, uses other separators or the escape character.
     */
    private static String sinCabecera(String contenido) throws FormatoEdiException {
        if (contenido == null || contenido.trim().isEmpty()) {
            throw new FormatoEdiException("el fichero está vacío");
        }
        String texto = contenido.trim();
        if (texto.startsWith("UNA")) {
            if (!texto.startsWith(UNA_HABITUAL)) {
                throw new FormatoEdiException("usa separadores distintos de los habituales");
            }
            texto = texto.substring(UNA_HABITUAL.length());
        }
        if (texto.indexOf('?') >= 0) {
            throw new FormatoEdiException("usa el carácter de escape ?, que este lector no admite");
        }
        return texto;
    }

    /**
     * Checks the UNT segment that closes a message
     * @param declarados Number of segments declared by the UNT
     * @param referencia Reference repeated by the UNT
     * @param contados Segments counted from the UNH, both included
     * @param referenciaMensaje Reference of the UNH
     * @throws FormatoEdiException If the count or the reference do not match.
     */
    private static void comprobarUnt(String declarados, String referencia, int contados, String referenciaMensaje)
            throws FormatoEdiException {
        if (referenciaMensaje == null) {
            throw new FormatoEdiException("hay un segmento UNT sin su UNH");
        }
        if (!declarados.equals(String.valueOf(contados))) {
            throw new FormatoEdiException("el UNT declara " + declarados + " segmentos y el mensaje tiene " + contados);
        }
        if (!referencia.equals(referenciaMensaje)) {
            throw new FormatoEdiException("la referencia del UNT no coincide con la del UNH");
        }
    }

    /**
     * Returns the pieces of a text split by a separator
     * @param texto Text to split
     * @param separador Character that separates the pieces
     * @return List of pieces, empty ones included
     */
    private static List<String> partir(String texto, char separador) {
        List<String> trozos = new ArrayList<>();
        int inicio = 0;
        int fin = texto.indexOf(separador);
        while (fin >= 0) {
            trozos.add(texto.substring(inicio, fin));
            inicio = fin + 1;
            fin = texto.indexOf(separador, inicio);
        }
        trozos.add(texto.substring(inicio));
        return trozos;
    }

    /**
     * Returns the first component of an element of a segment
     * @param elementos Elements of the segment (0 is the tag)
     * @param posicion Position of the element
     * @return First component, or an empty text if missing
     */
    private static String dato(List<String> elementos, int posicion) {
        if (posicion >= elementos.size()) {
            return "";
        }
        return partir(elementos.get(posicion), ':').get(0).trim();
    }
}