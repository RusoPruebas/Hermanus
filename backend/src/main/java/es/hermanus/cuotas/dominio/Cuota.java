package es.hermanus.cuotas.dominio;

import java.math.BigDecimal;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import es.hermanus.comun.error.ReglaNegocioException;

/** Definición de una cuota: "Cuota anual, 30,00 €, anual". */
@Entity
@Table(name = "cuota")
public class Cuota {

    @Id
    private UUID id;

    @Column(name = "hermandad_id", nullable = false, updatable = false)
    private UUID hermandadId;

    private String nombre;

    @Column(precision = 10, scale = 2)
    private BigDecimal importe;

    @Enumerated(EnumType.STRING)
    private Periodicidad periodicidad;

    private boolean activa;

    protected Cuota() {
        // Requerido por JPA
    }

    public static Cuota nueva(UUID hermandadId, String nombre, BigDecimal importe, Periodicidad periodicidad) {
        if (importe.signum() < 0) {
            throw new ReglaNegocioException("El importe no puede ser negativo.");
        }
        Cuota c = new Cuota();
        c.id = UUID.randomUUID();
        c.hermandadId = hermandadId;
        c.nombre = nombre.strip();
        c.importe = importe.setScale(2, java.math.RoundingMode.HALF_UP);
        c.periodicidad = periodicidad;
        c.activa = true;
        return c;
    }

    public UUID getId() { return id; }
    public String getNombre() { return nombre; }
    public BigDecimal getImporte() { return importe; }
    public Periodicidad getPeriodicidad() { return periodicidad; }
    public boolean isActiva() { return activa; }
}
