package es.hermanus.usuarios.servicio;

import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Datos del usuario conectado y las hermandades a las que pertenece. */
@Service
public class UsuarioActualService {

    public record Membresia(String slug, String hermandad, String rol, String cargo) {
    }

    public record UsuarioActual(String email, String nombre, List<Membresia> hermandades) {
    }

    private final JdbcClient jdbc;

    public UsuarioActualService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public UsuarioActual cargar(String email) {
        String nombre = jdbc.sql("SELECT nombre FROM usuario WHERE lower(email) = lower(:email)")
                .param("email", email)
                .query(String.class)
                .single();

        List<Membresia> hermandades = jdbc.sql("""
                        SELECT h.slug, h.nombre AS hermandad, uh.rol, uh.cargo
                        FROM usuario u
                        JOIN usuario_hermandad uh ON uh.usuario_id = u.id AND uh.activo
                        JOIN hermandad h          ON h.id = uh.hermandad_id AND h.activa
                        WHERE lower(u.email) = lower(:email)
                        ORDER BY h.nombre
                        """)
                .param("email", email)
                .query(Membresia.class)
                .list();

        return new UsuarioActual(email, nombre, hermandades);
    }
}
