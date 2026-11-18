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
 * <p>Los datos sensibles se guardan ya cifrados (byte[]): la entidad nunca
 * los ve en claro. Cifrar y descifrar es cosa del servicio.
 */
@Entity
@Table(name = "hermano")
public class Hermano {

    /** Datos sensibles ya cifrados, tal como se guardan en la base de datos. */
    public record DatosProtegidos(byte[] dniCifrado, byte[] dniHash, byte[] emailCifrado,
                                  byte[] telefonoMovilCifrado, byte[] telefonoFijoCifrado,
                                  byte[] direccionCifrada) {
    }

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

    @Column(name = "dni_cifrado")
    private byte[] dniCifrado;

    @Column(name = "dni_hash")
    private byte[] dniHash;

    @Column(name = "email_cifrado")
    private byte[] emailCifrado;

    @Column(name = "telefono_movil_cifrado")
    private byte[] telefonoMovilCifrado;

    @Column(name = "telefono_fijo_cifrado")
    private byte[] telefonoFijoCifrado;

    @Column(name = "direccion_cifrada")
    private byte[] direccionCifrada;

    /** Referencia al libro de registro en papel (se conserva al importar; hoy no se muestra). */
    @Column(name = "libro_registro")
    private String libroRegistro;

    @Column(name = "folio_registro")
    private String folioRegistro;

    @Column(name = "orden_registro")
    private String ordenRegistro;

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
        Hermano h = new Hermano();
        h.id = UUID.randomUUID();
        h.hermandadId = hermandadId;
        h.numeroRegistro = numeroRegistro;
        h.fechaAlta = fechaAlta;
        h.fechaAntiguedad = fechaAlta; // regla por defecto; el secretario podrá ajustarla
        h.estado = EstadoHermano.ACTIVO;
        h.actualizarDatosPersonales(nombre, apellido1, apellido2, fechaNacimiento);
        return h;
    }

    public void actualizarDatosPersonales(String nombre, String apellido1, String apellido2,
                                          LocalDate fechaNacimiento) {
        if (fechaNacimiento != null && fechaNacimiento.isAfter(fechaAlta)) {
            throw new ReglaNegocioException("La fecha de nacimiento no puede ser posterior a la fecha de alta.");
        }
        this.nombre = nombre.strip();
        this.apellido1 = apellido1.strip();
        this.apellido2 = apellido2 == null || apellido2.isBlank() ? null : apellido2.strip();
        this.fechaNacimiento = fechaNacimiento;
    }

    public void establecerDatosProtegidos(DatosProtegidos datos) {
        this.dniCifrado = datos.dniCifrado();
        this.dniHash = datos.dniHash();
        this.emailCifrado = datos.emailCifrado();
        this.telefonoMovilCifrado = datos.telefonoMovilCifrado();
        this.telefonoFijoCifrado = datos.telefonoFijoCifrado();
        this.direccionCifrada = datos.direccionCifrada();
    }

    public void establecerReferenciaLibro(String libro, String folio, String orden) {
        this.libroRegistro = libro;
        this.folioRegistro = folio;
        this.ordenRegistro = orden;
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

    public UUID getId() { return id; }
    public UUID getHermandadId() { return hermandadId; }
    public String getNombre() { return nombre; }
    public String getApellido1() { return apellido1; }
    public String getApellido2() { return apellido2; }
    public LocalDate getFechaNacimiento() { return fechaNacimiento; }
    public LocalDate getFechaAlta() { return fechaAlta; }
    public EstadoHermano getEstado() { return estado; }
    public LocalDate getFechaBaja() { return fechaBaja; }
    public MotivoBaja getMotivoBaja() { return motivoBaja; }
    public byte[] getDniCifrado() { return dniCifrado; }
    public byte[] getEmailCifrado() { return emailCifrado; }
    public byte[] getTelefonoMovilCifrado() { return telefonoMovilCifrado; }
    public byte[] getTelefonoFijoCifrado() { return telefonoFijoCifrado; }
    public byte[] getDireccionCifrada() { return direccionCifrada; }
    public Integer getVersion() { return version; }
}
