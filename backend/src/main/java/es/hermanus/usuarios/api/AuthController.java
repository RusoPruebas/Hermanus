package es.hermanus.usuarios.api;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import es.hermanus.usuarios.servicio.UsuarioActualService;
import es.hermanus.usuarios.servicio.UsuarioActualService.UsuarioActual;

/**
 * Autenticación para el frontend. El cierre de sesión (POST /api/auth/logout)
 * lo gestiona directamente Spring Security (ver SeguridadConfig).
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    public record Credenciales(@NotBlank String email, @NotBlank String password) {
    }

    private final AuthenticationManager authenticationManager;
    private final SecurityContextRepository contextoSeguridad;
    private final UsuarioActualService usuarios;

    public AuthController(AuthenticationManager authenticationManager,
                          SecurityContextRepository contextoSeguridad,
                          UsuarioActualService usuarios) {
        this.authenticationManager = authenticationManager;
        this.contextoSeguridad = contextoSeguridad;
        this.usuarios = usuarios;
    }

    /** El frontend lo llama al arrancar y tras login/logout: deja la cookie XSRF-TOKEN preparada. */
    @GetMapping("/csrf")
    public ResponseEntity<Void> csrf(CsrfToken token) {
        token.getToken(); // fuerza a generar el token y escribir la cookie
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/login")
    public ResponseEntity<UsuarioActual> login(@Valid @RequestBody Credenciales credenciales,
                                               HttpServletRequest peticion,
                                               HttpServletResponse respuesta) {
        Authentication autenticacion;
        try {
            autenticacion = authenticationManager.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(
                            credenciales.email().trim(), credenciales.password()));
        } catch (AuthenticationException e) {
            // Mismo mensaje si el email no existe o la contraseña es incorrecta.
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        // Nuevo identificador de sesión al autenticarse (evita "session fixation").
        if (peticion.getSession(false) != null) {
            peticion.changeSessionId();
        }

        SecurityContext contexto = SecurityContextHolder.createEmptyContext();
        contexto.setAuthentication(autenticacion);
        SecurityContextHolder.setContext(contexto);
        contextoSeguridad.saveContext(contexto, peticion, respuesta);

        return ResponseEntity.ok(usuarios.cargar(autenticacion.getName()));
    }

    /** Quién soy y a qué hermandades pertenezco. 401 si no hay sesión. */
    @GetMapping("/yo")
    public UsuarioActual yo(Authentication autenticacion) {
        return usuarios.cargar(autenticacion.getName());
    }
}
