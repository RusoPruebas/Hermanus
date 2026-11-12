package es.hermanus.comun.seguridad;

import java.util.Set;
import java.util.UUID;

import org.springframework.security.access.AccessDeniedException;

import es.hermanus.comun.tenant.HermandadActiva;
import es.hermanus.comun.tenant.TenantContext;

/**
 * Comprobación de permisos por rol dentro de la hermandad activa.
 *
 * <p>Se llama al principio de cada método de servicio. Si el rol no está
 * permitido, lanza AccessDeniedException y Spring Security responde 403.
 * Se hace en el servicio (y no solo en el controlador) para que ninguna otra
 * vía de entrada pueda saltárselo.
 */
public final class Permisos {

    private Permisos() {
    }

    public static void exigirRol(Rol... permitidos) {
        Rol actual = activa().rol();
        if (!Set.of(permitidos).contains(actual)) {
            throw new AccessDeniedException("El rol " + actual + " no tiene acceso a esta operación");
        }
    }

    public static UUID hermandadActiva() {
        return activa().id();
    }

    private static HermandadActiva activa() {
        return TenantContext.actual()
                .orElseThrow(() -> new AccessDeniedException("No hay hermandad activa"));
    }
}
