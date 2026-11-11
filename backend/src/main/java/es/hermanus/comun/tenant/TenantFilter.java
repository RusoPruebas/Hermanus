package es.hermanus.comun.tenant;

import java.io.IOException;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import es.hermanus.comun.seguridad.Rol;

/**
 * Identifica la hermandad a partir de la URL (/api/h/{slug}/...) y comprueba
 * que el usuario autenticado PERTENECE a ella.
 *
 * <p>Se ejecuta después de Spring Security (orden por defecto de los filtros),
 * así que aquí ya sabemos quién es el usuario.
 *
 * <p>Si la hermandad no existe o el usuario no pertenece a ella, respondemos
 * 404 en ambos casos: así no se puede averiguar qué hermandades existen
 * probando URLs.
 */
@Component
public class TenantFilter extends OncePerRequestFilter {

    private static final Pattern RUTA_CON_HERMANDAD =
            Pattern.compile("^/api/h/([a-z0-9-]{3,50})(/.*)?$");

    private static final String MEMBRESIA = """
            SELECT h.id, uh.rol
            FROM hermandad h
            JOIN usuario_hermandad uh ON uh.hermandad_id = h.id AND uh.activo
            JOIN usuario u            ON u.id = uh.usuario_id   AND u.activo
            WHERE h.slug = :slug
              AND h.activa
              AND lower(u.email) = lower(:email)
            """;

    private final JdbcClient jdbc;

    public TenantFilter(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest peticion,
                                    HttpServletResponse respuesta,
                                    FilterChain cadena) throws ServletException, IOException {

        Matcher ruta = RUTA_CON_HERMANDAD.matcher(peticion.getRequestURI());
        if (!ruta.matches()) {
            cadena.doFilter(peticion, respuesta);
            return;
        }

        Authentication usuario = SecurityContextHolder.getContext().getAuthentication();
        if (usuario == null || !usuario.isAuthenticated()) {
            respuesta.sendError(HttpServletResponse.SC_UNAUTHORIZED);
            return;
        }

        Optional<HermandadActiva> hermandad = buscarMembresia(ruta.group(1), usuario.getName());
        if (hermandad.isEmpty()) {
            respuesta.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }

        try {
            TenantContext.establecer(hermandad.get());
            cadena.doFilter(peticion, respuesta);
        } finally {
            // Imprescindible: el hilo vuelve al pool de Tomcat y lo usará otra petición.
            TenantContext.limpiar();
        }
    }

    private Optional<HermandadActiva> buscarMembresia(String slug, String email) {
        return jdbc.sql(MEMBRESIA)
                .param("slug", slug)
                .param("email", email)
                .query((fila, n) -> new HermandadActiva(
                        fila.getObject("id", UUID.class),
                        Rol.valueOf(fila.getString("rol"))))
                .optional();
    }
}
