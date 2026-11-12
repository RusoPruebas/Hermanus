package es.hermanus.comun.numeracion;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import es.hermanus.comun.tenant.TenantContext;

/**
 * Numeración sin huecos por hermandad (nº de registro, nº de recibo...).
 *
 * <p>El UPDATE bloquea la fila del contador hasta el final de la transacción:
 * dos altas simultáneas nunca obtienen el mismo número, y si la transacción
 * falla, el número no se pierde. Por eso no usamos secuencias de PostgreSQL,
 * que dejan huecos y son globales.
 */
@Component
public class Contadores {

    private static final String SIGUIENTE = """
            INSERT INTO contador (hermandad_id, clave, ultimo) VALUES (:hermandad, :clave, 1)
            ON CONFLICT (hermandad_id, clave) DO UPDATE SET ultimo = contador.ultimo + 1
            RETURNING ultimo
            """;

    private final JdbcClient jdbc;

    public Contadores(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Debe llamarse dentro de una transacción. */
    public int siguiente(String clave) {
        var hermandad = TenantContext.actual()
                .orElseThrow(() -> new IllegalStateException("No hay hermandad activa"));
        return jdbc.sql(SIGUIENTE)
                .param("hermandad", hermandad.id())
                .param("clave", clave)
                .query(Integer.class)
                .single();
    }
}
