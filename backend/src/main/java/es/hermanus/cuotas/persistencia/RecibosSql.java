package es.hermanus.cuotas.persistencia;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Operaciones masivas sobre recibos, en SQL: generar cientos de recibos es UNA
 * sentencia INSERT ... SELECT, no cientos de inserciones desde Java.
 */
@Component
public class RecibosSql {

    public record ResumenEmision(UUID id, String periodo, String cuota, BigDecimal importe,
                                 LocalDate fechaEmision, LocalDate fechaVencimiento,
                                 long recibos, long pendientes, long pagados, BigDecimal cobrado) {
    }

    private static final String PENDIENTES_DE_GENERAR = """
            FROM v_hermano v
            WHERE v.estado = 'ACTIVO'
              AND NOT EXISTS (SELECT 1 FROM recibo r WHERE r.emision_id = :emision AND r.hermano_id = v.id)
            """;

    private final JdbcClient jdbc;

    public RecibosSql(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Bloquea la emisión hasta el final de la transacción: dos generaciones
     * simultáneas de la misma emisión se ejecutan una detrás de otra.
     */
    public void bloquearEmision(UUID emision) {
        jdbc.sql("SELECT id FROM emision WHERE id = :emision FOR UPDATE")
                .param("emision", emision)
                .query(UUID.class)
                .single();
    }

    /** Hermanos activos que todavía no tienen recibo en esta emisión. */
    public int contarPendientesDeGenerar(UUID emision) {
        return jdbc.sql("SELECT count(*) " + PENDIENTES_DE_GENERAR)
                .param("emision", emision)
                .query(Integer.class)
                .single();
    }

    /**
     * Crea hasta "cantidad" recibos de los que falten, numerados desde
     * "primerNumero" en orden de número de hermano. Guarda una copia del titular
     * y de su número: el recibo es un documento y no debe cambiar si cambia la ficha.
     *
     * <p>El LIMIT es importante: si alguien da de alta a un hermano entre el
     * recuento y este INSERT, no se usan más números de los reservados; ese
     * hermano quedará para la siguiente regeneración.
     */
    public int generar(UUID hermandad, UUID emision, BigDecimal importe, int anio, int primerNumero, int cantidad) {
        return jdbc.sql("""
                        INSERT INTO recibo (hermandad_id, emision_id, hermano_id, numero, importe,
                                            titular_nombre, numero_hermano_emision)
                        SELECT :hermandad, :emision, v.id,
                               CAST(:anio AS text) || '/' ||
                                 lpad(CAST(CAST(:primero AS bigint) + row_number() OVER (ORDER BY v.numero_hermano) - 1 AS text), 6, '0'),
                               :importe,
                               v.nombre || ' ' || v.apellido1 || coalesce(' ' || v.apellido2, ''),
                               v.numero_hermano
                        """ + PENDIENTES_DE_GENERAR + """
                        ORDER BY v.numero_hermano
                        LIMIT :cantidad
                        """)
                .param("hermandad", hermandad)
                .param("emision", emision)
                .param("anio", String.valueOf(anio))
                .param("primero", primerNumero)
                .param("importe", importe)
                .param("cantidad", cantidad)
                .update();
    }

    public List<ResumenEmision> resumenEmisiones() {
        return jdbc.sql("""
                        SELECT e.id, e.periodo, c.nombre AS cuota, e.importe, e.fecha_emision, e.fecha_vencimiento,
                               count(r.id) AS recibos,
                               count(r.id) FILTER (WHERE r.estado = 'PENDIENTE') AS pendientes,
                               count(r.id) FILTER (WHERE r.estado = 'PAGADO') AS pagados,
                               coalesce(sum(r.importe) FILTER (WHERE r.estado = 'PAGADO'), 0) AS cobrado
                        FROM emision e
                        JOIN cuota c ON c.hermandad_id = e.hermandad_id AND c.id = e.cuota_id
                        LEFT JOIN recibo r ON r.emision_id = e.id
                        GROUP BY e.id, c.nombre
                        ORDER BY e.fecha_emision DESC, e.periodo DESC
                        """)
                .query(ResumenEmision.class)
                .list();
    }
}
