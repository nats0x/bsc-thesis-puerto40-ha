package local.tfg.minitos;

import java.io.IOException;
import java.net.InetAddress;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletResponse;

/**
 * This class represents the server that runs the application (app01 or app02).
 */
@Component
public class Entorno implements Filter {

    /** Short name of the server */
    private final String servidor;

    /**
     * Constructor of the Entorno class. If the name is empty, the host name is used.
     * @param configurado Value of the minitos.servidor property
     */
    public Entorno(@Value("${minitos.servidor:}") String configurado) {
        if (configurado == null || configurado.trim().isEmpty()) {
            this.servidor = nombreDelEquipo();
        } else {
            this.servidor = configurado.trim().toLowerCase();
        }
    }

    /**
     * Returns the name of the server
     * @return Name of the server
     */
    public String getServidor() {
        return servidor;
    }

    /**
     * Adds the X-Servidor header to every response
     * @param peticion Request received
     * @param respuesta Response to send
     * @param cadena Rest of the filters
     * @throws IOException If the response cannot be written.
     * @throws ServletException If another filter fails.
     */
    @Override
    public void doFilter(ServletRequest peticion, ServletResponse respuesta, FilterChain cadena)
            throws IOException, ServletException {
        if (respuesta instanceof HttpServletResponse) {
            HttpServletResponse http = (HttpServletResponse) respuesta;
            http.setHeader("X-Servidor", servidor);
        }
        cadena.doFilter(peticion, respuesta);
    }

    /**
     * Returns the host name in lower case and without the domain
     * @return Host name, or desconocido if it cannot be read
     */
    private static String nombreDelEquipo() {
        String nombre;
        try {
            nombre = InetAddress.getLocalHost().getHostName();
        } catch (IOException e) {
            nombre = "desconocido";
        }
        int punto = nombre.indexOf('.');
        if (punto > 0) {
            nombre = nombre.substring(0, punto);
        }
        return nombre.toLowerCase();
    }
}