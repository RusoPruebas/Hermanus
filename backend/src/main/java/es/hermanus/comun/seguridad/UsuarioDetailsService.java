package es.hermanus.comun.seguridad;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

/**
 * Carga el usuario por email para que Spring Security compruebe la contraseña.
 * Los roles no van aquí: dependen de la hermandad y los resuelve TenantFilter.
 */
@Service
class UsuarioDetailsService implements UserDetailsService {

    private final JdbcClient jdbc;

    UsuarioDetailsService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public UserDetails loadUserByUsername(String email) {
        return jdbc.sql("SELECT email, password_hash, activo FROM usuario WHERE lower(email) = lower(:email)")
                .param("email", email)
                .query((fila, n) -> User.withUsername(fila.getString("email"))
                        .password(fila.getString("password_hash"))
                        .disabled(!fila.getBoolean("activo"))
                        .build())
                .optional()
                .orElseThrow(() -> new UsernameNotFoundException("Usuario no encontrado"));
    }
}
