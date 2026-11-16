package es.hermanus.cuotas.dominio;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import es.hermanus.comun.error.ReglaNegocioException;

/**
 * Recibo de cuota. Se crean en bloque con SQL (ver RecibosSql); esta entidad
 * se usa para los cambios de estado, que es donde están las reglas:
 *
 * <pre>
 *   PENDIENTE --pagar--> PAGADO --deshacerPago--> PENDIENTE
 *   PENDIENTE --anular-> ANULADO
 * </pre>
 */
@Entity
@Table(name = "recibo")
public class Recibo {

    @Id
    private UUID id;

    @Column(name = "hermandad_id", nullable = false, updatable = false)
    private UUID hermandadId;

    @Column(nullable = false, updatable = false)
    private String numero;

    @Enumerated(EnumType.STRING)
    private EstadoRecibo estado;

    @Column(name = "fecha_pago")
    private LocalDate fechaPago;

    @Enumerated(EnumType.STRING)
    @Column(name = "metodo_pago")
    private MetodoPago metodoPago;

    @Column(name = "motivo_anulacion")
    private String motivoAnulacion;

    @Version
    private Integer version;

    protected Recibo() {
        // Requerido por JPA
    }

    public void pagar(LocalDate fecha, MetodoPago metodo) {
        if (estado == EstadoRecibo.PAGADO) {
            throw new ReglaNegocioException("El recibo " + numero + " ya está pagado.");
        }
        if (estado == EstadoRecibo.ANULADO) {
            throw new ReglaNegocioException("El recibo " + numero + " está anulado y no se puede cobrar.");
        }
        if (fecha.isAfter(LocalDate.now())) {
            throw new ReglaNegocioException("La fecha de pago no puede ser futura.");
        }
        this.estado = EstadoRecibo.PAGADO;
        this.fechaPago = fecha;
        this.metodoPago = metodo;
    }

    /** Para corregir un cobro registrado por error. */
    public void deshacerPago() {
        if (estado != EstadoRecibo.PAGADO) {
            throw new ReglaNegocioException("El recibo " + numero + " no está pagado.");
        }
        this.estado = EstadoRecibo.PENDIENTE;
        this.fechaPago = null;
        this.metodoPago = null;
    }

    public void anular(String motivo) {
        if (estado == EstadoRecibo.PAGADO) {
            throw new ReglaNegocioException("El recibo " + numero
                    + " está pagado. Si el cobro fue un error, deshaga primero el pago.");
        }
        if (estado == EstadoRecibo.ANULADO) {
            throw new ReglaNegocioException("El recibo " + numero + " ya está anulado.");
        }
        this.estado = EstadoRecibo.ANULADO;
        this.motivoAnulacion = motivo.strip();
    }

    public UUID getId() { return id; }
    public String getNumero() { return numero; }
    public EstadoRecibo getEstado() { return estado; }
}
