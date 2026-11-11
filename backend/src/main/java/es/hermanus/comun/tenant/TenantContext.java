package es.hermanus.comun.tenant;

import java.util.Optional;

/**
 * Hermandad activa en la petición en curso.
 *
 * <p>Se guarda en un ThreadLocal porque en Spring MVC cada petición se atiende
 * en un hilo. Lo fija {@link TenantFilter} al principio de la petición y lo
 * borra al final, pase lo que pase.
 */
public final class TenantContext {

    private static final ThreadLocal<HermandadActiva> HERMANDAD_ACTUAL = new ThreadLocal<>();

    private TenantContext() {
    }

    public static Optional<HermandadActiva> actual() {
        return Optional.ofNullable(HERMANDAD_ACTUAL.get());
    }

    static void establecer(HermandadActiva hermandad) {
        HERMANDAD_ACTUAL.set(hermandad);
    }

    static void limpiar() {
        HERMANDAD_ACTUAL.remove();
    }
}
