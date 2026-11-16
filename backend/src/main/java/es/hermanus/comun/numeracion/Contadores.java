package es.hermanus.comun.numeracion;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import es.hermanus.comun.tenant.TenantContext;

/**
 * Numeración sin huecos por hermandad (nº de registro, nº de recibo...).
 *
 * <p>El UPDATE bloquea la fila del contador hasta el final de la transacción:
 * dos operaciones simultáneas nunca obtienen el mismo número, y si la
 * transacción falla, los números no se pierden. Por eso no usamos secuencias
 * de PostgreSQL, que dejan huecos y son globales.
 */
@Component
public class Contadores {

    private static final String RESERVAR = """
            INSERT INTO contador (hermandad_id, clave, ultimo) VALUES (:hermandad, :clave, :cantidad)
            ON CONFLICT (hermandad_id, clave) DO UPDATE SET ultimo = contador.ultimo + :cantidad
            RETURNING ultimo
            """;

    private final JdbcClient jdbc;

    public Contadores(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** El siguiente número. Debe llamarse dentro de una transacción. */
    public int siguiente(String clave) {
        return reservar(clave, 1);
    }

    /**
     * Reserva un bloque de "cantidad" números consecutivos y devuelve el
     * PRIMERO. Debe llamarse dentro de una transacción.
     */
    public int reservar(String clave, int cantidad) {
        if (cantidad < 1) {
            throw new IllegalArgumentException("La cantidad debe ser al menos 1");
        }
        var hermandad = TenantContext.actual()
                .orElseThrow(() -> new IllegalStateException("No hay hermandad activa"));
        int ultimo = jdbc.sql(RESERVAR)
                .param("hermandad", hermandad.id())
                .param("clave", clave)
                .param("cantidad", cantidad)
                .query(Integer.class)
                .single();
        return ultimo - cantidad + 1;
    }
}
