package es.hermanus.comun.seguridad;

import java.util.Set;

import org.springframework.security.access.AccessDeniedException;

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
        Rol actual = TenantContext.actual()
                .orElseThrow(() -> new AccessDeniedException("No hay hermandad activa"))
                .rol();
        if (!Set.of(permitidos).contains(actual)) {
            throw new AccessDeniedException("El rol " + actual + " no tiene acceso a esta operación");
        }
    }
}
