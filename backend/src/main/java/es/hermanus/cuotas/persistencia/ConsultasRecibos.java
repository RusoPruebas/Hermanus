package es.hermanus.cuotas.persistencia;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Listados de recibos y de morosos (solo lectura, en SQL). */
@Component
public class ConsultasRecibos {

    public record ReciboVista(UUID id, String numero, UUID hermanoId, String titularNombre,
                              Integer numeroHermano, BigDecimal importe, String estado,
                              LocalDate fechaPago, String metodoPago, String motivoAnulacion,
                              String cuota, String periodo, LocalDate fechaVencimiento, boolean vencido) {
    }

    public record Moroso(UUID hermanoId, String nombreCompleto, Integer numeroHermano,
                         long recibosVencidos, BigDecimal deuda, LocalDate vencidoDesde) {
    }

    private static final String SELECT_RECIBOS = """
            SELECT r.id, r.numero, r.hermano_id, r.titular_nombre,
                   r.numero_hermano_emision AS numero_hermano, r.importe, r.estado,
                   r.fecha_pago, r.metodo_pago, r.motivo_anulacion,
                   c.nombre AS cuota, e.periodo, e.fecha_vencimiento,
                   (r.estado = 'PENDIENTE' AND e.fecha_vencimiento < current_date) AS vencido
            FROM recibo r
            JOIN emision e ON e.hermandad_id = r.hermandad_id AND e.id = r.emision_id
            JOIN cuota c   ON c.hermandad_id = e.hermandad_id AND c.id = e.cuota_id
            """;

    private final JdbcClient jdbc;

    public ConsultasRecibos(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<ReciboVista> deEmision(UUID emision, String estado) {
        return jdbc.sql(SELECT_RECIBOS + """
                        WHERE r.emision_id = :emision
                          AND (CAST(:estado AS text) IS NULL OR r.estado = :estado)
                        ORDER BY r.numero
                        """)
                .param("emision", emision)
                .param("estado", estado)
                .query(ReciboVista.class)
                .list();
    }

    public List<ReciboVista> deHermano(UUID hermano) {
        return jdbc.sql(SELECT_RECIBOS + """
                        WHERE r.hermano_id = :hermano
                        ORDER BY e.fecha_emision DESC, r.numero DESC
                        """)
                .param("hermano", hermano)
                .query(ReciboVista.class)
                .list();
    }

    public ReciboVista porId(UUID recibo) {
        return jdbc.sql(SELECT_RECIBOS + " WHERE r.id = :recibo")
                .param("recibo", recibo)
                .query(ReciboVista.class)
                .single();
    }

    /** Hermanos (activos o no) con al menos "minimoRecibos" recibos vencidos sin pagar. */
    public List<Moroso> morosos(int minimoRecibos) {
        return jdbc.sql("""
                        SELECT d.hermano_id,
                               h.apellido1 || coalesce(' ' || h.apellido2, '') || ', ' || h.nombre AS nombre_completo,
                               h.numero_hermano,
                               d.recibos_vencidos, d.deuda, d.vencido_desde
                        FROM v_deuda_hermano d
                        JOIN v_hermano h ON h.id = d.hermano_id
                        WHERE d.recibos_vencidos >= :minimo
                        ORDER BY d.deuda DESC, d.vencido_desde
                        """)
                .param("minimo", minimoRecibos)
                .query(Moroso.class)
                .list();
    }
}
