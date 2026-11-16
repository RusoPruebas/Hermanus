package es.hermanus.cuotas.dominio;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import es.hermanus.comun.error.ReglaNegocioException;

/**
 * Una emisión = "los recibos de la cuota X para el periodo Y".
 * Guarda una copia del importe: si la cuota sube después, lo emitido no cambia.
 */
@Entity
@Table(name = "emision")
public class Emision {

    @Id
    private UUID id;

    @Column(name = "hermandad_id", nullable = false, updatable = false)
    private UUID hermandadId;

    @Column(name = "cuota_id", nullable = false, updatable = false)
    private UUID cuotaId;

    private String periodo;

    @Column(name = "fecha_emision", nullable = false)
    private LocalDate fechaEmision;

    @Column(name = "fecha_vencimiento", nullable = false)
    private LocalDate fechaVencimiento;

    @Column(precision = 10, scale = 2, nullable = false)
    private BigDecimal importe;

    protected Emision() {
        // Requerido por JPA
    }

    public static Emision de(Cuota cuota, UUID hermandadId, String periodo,
                             LocalDate fechaEmision, LocalDate fechaVencimiento) {
        if (!cuota.isActiva()) {
            throw new ReglaNegocioException("La cuota \"" + cuota.getNombre() + "\" no está activa.");
        }
        if (!cuota.getPeriodicidad().admite(periodo)) {
            throw new ReglaNegocioException("El periodo \"" + periodo + "\" no corresponde a una cuota "
                    + cuota.getPeriodicidad().name().toLowerCase() + ". Ejemplo válido: "
                    + cuota.getPeriodicidad().ejemplo() + ".");
        }
        if (fechaVencimiento.isBefore(fechaEmision)) {
            throw new ReglaNegocioException("La fecha de vencimiento no puede ser anterior a la de emisión.");
        }
        Emision e = new Emision();
        e.id = UUID.randomUUID();
        e.hermandadId = hermandadId;
        e.cuotaId = cuota.getId();
        e.periodo = periodo;
        e.fechaEmision = fechaEmision;
        e.fechaVencimiento = fechaVencimiento;
        e.importe = cuota.getImporte();
        return e;
    }

    public UUID getId() { return id; }
    public UUID getHermandadId() { return hermandadId; }
    public String getPeriodo() { return periodo; }
    public LocalDate getFechaEmision() { return fechaEmision; }
    public BigDecimal getImporte() { return importe; }
}
