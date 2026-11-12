package es.hermanus.censo.dominio;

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
 * Hermano del censo. Las reglas del negocio viven AQUÍ, no en el servicio:
 * no se puede crear un hermano incoherente ni darlo de baja dos veces, venga
 * la orden de donde venga (API, importación, tests...).
 *
 * <p>Por ahora solo se mapean los datos básicos. Los datos cifrados (DNI,
 * contacto, dirección) llegarán con su propio paso.
 */
@Entity
@Table(name = "hermano")
public class Hermano {

    @Id
    private UUID id;

    @Column(name = "hermandad_id", nullable = false, updatable = false)
    private UUID hermandadId;

    @Column(name = "numero_registro", nullable = false, updatable = false)
    private Integer numeroRegistro;

    private String nombre;
    private String apellido1;
    private String apellido2;

    @Column(name = "fecha_nacimiento")
    private LocalDate fechaNacimiento;

    @Column(name = "fecha_alta", nullable = false)
    private LocalDate fechaAlta;

    @Column(name = "fecha_antiguedad", nullable = false)
    private LocalDate fechaAntiguedad;

    @Enumerated(EnumType.STRING)
    private EstadoHermano estado;

    @Column(name = "fecha_baja")
    private LocalDate fechaBaja;

    @Enumerated(EnumType.STRING)
    @Column(name = "motivo_baja")
    private MotivoBaja motivoBaja;

    /** Bloqueo optimista: si dos personas editan a la vez, la segunda recibe un 409. */
    @Version
    private Integer version;

    protected Hermano() {
        // Requerido por JPA
    }

    public static Hermano alta(UUID hermandadId, int numeroRegistro, String nombre, String apellido1,
                               String apellido2, LocalDate fechaNacimiento, LocalDate fechaAlta) {
        if (fechaAlta.isAfter(LocalDate.now())) {
            throw new ReglaNegocioException("La fecha de alta no puede ser futura.");
        }
        if (fechaNacimiento != null && fechaNacimiento.isAfter(fechaAlta)) {
            throw new ReglaNegocioException("La fecha de nacimiento no puede ser posterior a la fecha de alta.");
        }
        Hermano h = new Hermano();
        h.id = UUID.randomUUID();
        h.hermandadId = hermandadId;
        h.numeroRegistro = numeroRegistro;
        h.nombre = nombre.strip();
        h.apellido1 = apellido1.strip();
        h.apellido2 = apellido2 == null || apellido2.isBlank() ? null : apellido2.strip();
        h.fechaNacimiento = fechaNacimiento;
        h.fechaAlta = fechaAlta;
        h.fechaAntiguedad = fechaAlta; // regla por defecto; el secretario podrá ajustarla
        h.estado = EstadoHermano.ACTIVO;
        return h;
    }

    public void darDeBaja(LocalDate fecha, MotivoBaja motivo) {
        if (estado == EstadoHermano.BAJA) {
            throw new ReglaNegocioException("Este hermano ya está dado de baja.");
        }
        if (fecha.isBefore(fechaAlta)) {
            throw new ReglaNegocioException("La fecha de baja no puede ser anterior a la fecha de alta.");
        }
        if (fecha.isAfter(LocalDate.now())) {
            throw new ReglaNegocioException("La fecha de baja no puede ser futura.");
        }
        this.estado = EstadoHermano.BAJA;
        this.fechaBaja = fecha;
        this.motivoBaja = motivo;
    }

    public UUID getId() {
        return id;
    }

    public UUID getHermandadId() {
        return hermandadId;
    }

    public LocalDate getFechaAlta() {
        return fechaAlta;
    }

    public EstadoHermano getEstado() {
        return estado;
    }
}
