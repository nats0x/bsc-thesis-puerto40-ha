package local.tfg.minitos;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * This class represents the views of the terminal (quay, yard and stowage plan).
 */
@RestController
public class Terminal {

    /** Length of the quay, in metres */
    private static final int LONGITUD_MUELLE = 700;

    /** Query of the calls with the name and the line of their vessel */
    private static final String ESCALAS = "SELECT e.id, b.nombre AS buque, b.naviera, e.viaje, e.desde_m, e.hasta_m, "
            + "e.atraque, e.salida, e.mov_previstos, e.mov_hechos "
            + "FROM escala e JOIN buque b ON b.id = e.buque_id ";

    /** Access to the database */
    private final JdbcTemplate jdbc;

    /**
     * Constructor of the Terminal class
     * @param jdbc Access to the database
     */
    public Terminal(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Returns the calls, the cranes and the indicators of the quay
     * @return Calls of the last 12 hours and the next 48, cranes and indicators
     */
    @GetMapping("/api/muelle")
    public Map<String, Object> muelle() {
        List<Escala> escalas = new ArrayList<>();
        List<Map<String, Object>> filas = jdbc.queryForList(ESCALAS
                + "WHERE e.salida >= SYSDATE - 12/24 AND e.atraque <= SYSDATE + 48/24 ORDER BY e.atraque, e.id");
        for (int i = 0; i < filas.size(); i++) {
            escalas.add(new Escala(filas.get(i)));
        }

        List<Grua> gruas = new ArrayList<>();
        filas = jdbc.queryForList("SELECT nombre, posicion_m, estado, escala_id FROM grua ORDER BY nombre");
        for (int i = 0; i < filas.size(); i++) {
            gruas.add(new Grua(filas.get(i)));
        }

        int atracados = 0;
        int previstos = 0;
        int hechos = 0;
        int metrosOcupados = 0;
        double horasDeGrua = 0;
        for (int i = 0; i < escalas.size(); i++) {
            Escala escala = escalas.get(i);
            if (escala.getEstado() == EstadoEscala.EN_OPERACION) {
                atracados++;
                previstos = previstos + escala.getMovPrevistos();
                hechos = hechos + escala.getMovHechos();
                metrosOcupados = metrosOcupados + escala.metrosDeMuelle();
                horasDeGrua = horasDeGrua + escala.horasAtracado() * gruasQueAtienden(gruas, escala);
            }
        }
        int asignadas = 0;
        for (int i = 0; i < gruas.size(); i++) {
            if (gruas.get(i).getEscalaId() != null) {
                asignadas++;
            }
        }
        int productividad = 0;
        if (horasDeGrua > 0) {
            productividad = (int) (hechos / horasDeGrua + 0.5);
        }
        Integer sinConfirmar = jdbc.queryForObject(
                "SELECT COUNT(*) FROM orden_trabajo WHERE estado IN ('PENDIENTE', 'ENVIADA')", Integer.class);

        Map<String, Object> indicadores = new LinkedHashMap<>();
        indicadores.put("buquesAtracados", atracados);
        indicadores.put("ocupacionMuelle", metrosOcupados * 100 / LONGITUD_MUELLE);
        indicadores.put("movimientosPrevistos", previstos);
        indicadores.put("movimientosHechos", hechos);
        indicadores.put("movimientosHoraGrua", productividad);
        indicadores.put("gruasAsignadas", asignadas);
        indicadores.put("gruasTotales", gruas.size());
        indicadores.put("ordenesSinConfirmar", sinConfirmar);

        Map<String, Object> respuesta = new LinkedHashMap<>();
        respuesta.put("ahora", System.currentTimeMillis());
        respuesta.put("longitudMuelle", LONGITUD_MUELLE);
        respuesta.put("escalas", escalas);
        respuesta.put("gruas", gruas);
        respuesta.put("indicadores", indicadores);
        return respuesta;
    }

    /**
     * Returns the number of cranes that work on a call
     * @param gruas Cranes of the quay
     * @param escala Call to check
     * @return Number of cranes that serve the call
     */
    private static int gruasQueAtienden(List<Grua> gruas, Escala escala) {
        int cuantas = 0;
        for (int i = 0; i < gruas.size(); i++) {
            if (gruas.get(i).atiende(escala)) {
                cuantas++;
            }
        }
        return cuantas;
    }

    /**
     * Returns the eight blocks of the yard with the owner of each container
     * @return Blocks, containers, TEU and capacity of the yard
     */
    @GetMapping("/api/patio")
    public Map<String, Object> patio() {
        Map<String, Bloque> porLetra = new HashMap<>();
        List<Bloque> bloques = new ArrayList<>();
        for (int i = 0; i < Patio.BLOQUES.length(); i++) {
            String letra = Patio.BLOQUES.substring(i, i + 1);
            Bloque bloque = new Bloque(letra, Patio.BAHIAS, Patio.FILAS, Patio.ALTURAS);
            porLetra.put(letra, bloque);
            bloques.add(bloque);
        }

        List<Map<String, Object>> filas = jdbc.queryForList("SELECT bloque, bahia, fila, altura, tipo, "
                + "SUBSTR(codigo, 1, 4) AS propietario FROM contenedor WHERE bloque IS NOT NULL");
        for (int i = 0; i < filas.size(); i++) {
            Map<String, Object> fila = filas.get(i);
            Bloque bloque = porLetra.get(Util.texto(fila.get("bloque")));
            if (bloque != null) {
                bloque.colocar(Util.entero(fila.get("bahia")), Util.entero(fila.get("fila")),
                        Util.entero(fila.get("altura")), Util.texto(fila.get("propietario")),
                        Util.texto(fila.get("tipo")));
            }
        }

        int total = 0;
        int teu = 0;
        for (int i = 0; i < bloques.size(); i++) {
            total = total + bloques.get(i).getContenedores();
            teu = teu + bloques.get(i).getTeu();
        }
        Map<String, Object> respuesta = new LinkedHashMap<>();
        respuesta.put("contenedores", total);
        respuesta.put("teu", teu);
        respuesta.put("capacidad", Patio.BLOQUES.length() * Patio.capacidadDeUnBloque());
        respuesta.put("bloques", bloques);
        return respuesta;
    }

    /**
     * Returns the containers on board a call with their ISO 9711 position
     * @param id Identifier of the call
     * @return Call, size of the vessel, containers and ports of discharge
     * @throws ErrorPeticion If the call does not exist.
     */
    @GetMapping("/api/escalas/{id}/plano")
    public Map<String, Object> plano(@PathVariable("id") long id) {
        List<Map<String, Object>> filas = jdbc.queryForList(ESCALAS + "WHERE e.id = ?", id);
        if (filas.isEmpty()) {
            throw new ErrorPeticion(HttpStatus.NOT_FOUND, "No existe la escala " + id + ".");
        }
        Escala escala = new Escala(filas.get(0));

        List<Contenedor> contenedores = new ArrayList<>();
        filas = jdbc.queryForList("SELECT codigo, bahia, fila, altura, puerto_descarga, tipo, peso_kg "
                + "FROM contenedor WHERE escala_id = ? ORDER BY bahia, fila, altura", id);
        for (int i = 0; i < filas.size(); i++) {
            contenedores.add(new Contenedor(filas.get(i)));
        }

        int bahias = 1;
        int filasDelBuque = 1;
        int alturas = 1;
        int teu = 0;
        Map<String, PuertoDescarga> porPuerto = new HashMap<>();
        for (int i = 0; i < contenedores.size(); i++) {
            Contenedor contenedor = contenedores.get(i);
            bahias = Math.max(bahias, contenedor.getBahia());
            filasDelBuque = Math.max(filasDelBuque, contenedor.getFila());
            alturas = Math.max(alturas, contenedor.getAltura());
            teu = teu + contenedor.getTeu();
            String puerto = contenedor.getPuertoDescarga();
            if (!porPuerto.containsKey(puerto)) {
                porPuerto.put(puerto, new PuertoDescarga(puerto));
            }
            porPuerto.get(puerto).sumarUno();
        }
        for (int i = 0; i < contenedores.size(); i++) {
            contenedores.get(i).calcularPosicion(filasDelBuque);
        }
        List<PuertoDescarga> puertos = new ArrayList<>(porPuerto.values());
        Collections.sort(puertos);

        Map<String, Object> respuesta = new LinkedHashMap<>();
        respuesta.put("escala", escala);
        respuesta.put("bahias", bahias);
        respuesta.put("filas", filasDelBuque);
        respuesta.put("alturas", alturas);
        respuesta.put("teu", teu);
        respuesta.put("contenedores", contenedores);
        respuesta.put("puertos", puertos);
        return respuesta;
    }
}