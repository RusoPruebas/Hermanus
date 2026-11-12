package es.hermanus.censo.persistencia;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

/**
 * Lectura del censo desde la vista v_hermano, que añade el número de hermano
 * calculado y los años de antigüedad. Es solo lectura (@Immutable): las altas,
 * bajas y ediciones se harán sobre la tabla hermano.
 */
@Entity
@Immutable
@Table(name = "v_hermano")
public class HermanoVista {

    @Id
    private UUID id;

    @Column(name = "numero_registro")
    private Integer numeroRegistro;

    @Column(name = "numero_hermano")
    private Integer numeroHermano;

    private String nombre;
    private String apellido1;
    private String apellido2;

    @Column(name = "fecha_alta")
    private LocalDate fechaAlta;

    @Column(name = "anios_antiguedad")
    private Integer aniosAntiguedad;

    private String estado;

    protected HermanoVista() {
        // Requerido por JPA
    }

    public UUID getId() {
        return id;
    }

    public Integer getNumeroRegistro() {
        return numeroRegistro;
    }

    public Integer getNumeroHermano() {
        return numeroHermano;
    }

    public String getNombre() {
        return nombre;
    }

    public String getApellido1() {
        return apellido1;
    }

    public String getApellido2() {
        return apellido2;
    }

    public LocalDate getFechaAlta() {
        return fechaAlta;
    }

    public Integer getAniosAntiguedad() {
        return aniosAntiguedad;
    }

    public String getEstado() {
        return estado;
    }
}
