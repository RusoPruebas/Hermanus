package es.hermanus.actas.dominio;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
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
 * Cabecera del acta y sus reglas de estado. Los asistentes y los puntos del
 * orden del día se guardan aparte (ContenidoActaSql) y se sustituyen enteros
 * en cada guardado, que es como se edita un acta: como un documento.
 *
 * <p>Un acta FIRMADA no se puede modificar: lo impide esta clase y, además,
 * un trigger en la base de datos.
 */
@Entity
@Table(name = "acta")
public class Acta {

    @Id
    private UUID id;

    @Column(name = "hermandad_id", nullable = false, updatable = false)
    private UUID hermandadId;

    @Column(name = "tipo_cabildo_id", nullable = false)
    private UUID tipoCabildoId;

    private String numero;
    private String titulo;
    private LocalDate fecha;

    @Column(name = "hora_inicio")
    private LocalTime horaInicio;

    @Column(name = "hora_fin")
    private LocalTime horaFin;

    private String lugar;
    private String convocatoria;

    @Column(name = "num_asistentes")
    private Integer numAsistentes;

    @Column(nullable = false, updatable = false)
    private String origen;

    @Enumerated(EnumType.STRING)
    private EstadoActa estado;

    /** Texto completo para el buscador (la columna "busqueda" la calcula PostgreSQL a partir de él). */
    @Column(name = "texto_plano", nullable = false)
    private String textoPlano;

    @Column(name = "firmada_en")
    private OffsetDateTime firmadaEn;

    @Version
    private Integer version;

    protected Acta() {
        // Requerido por JPA
    }

    public static Acta borrador(UUID hermandadId) {
        Acta a = new Acta();
        a.id = UUID.randomUUID();
        a.hermandadId = hermandadId;
        a.origen = "NATIVA";
        a.estado = EstadoActa.BORRADOR;
        a.textoPlano = "";
        return a;
    }

    /** Acta antigua importada de Word: solo texto, para consulta y búsqueda. */
    public static Acta historica(UUID hermandadId, UUID tipoCabildoId, String titulo, LocalDate fecha, String texto) {
        if (fecha.isAfter(LocalDate.now())) {
            throw new ReglaNegocioException("La fecha de un acta antigua no puede ser futura.");
        }
        Acta a = new Acta();
        a.id = UUID.randomUUID();
        a.hermandadId = hermandadId;
        a.tipoCabildoId = tipoCabildoId;
        a.titulo = vacioANulo(titulo);
        a.fecha = fecha;
        a.origen = "IMPORTADA";
        a.estado = EstadoActa.HISTORICA;
        a.textoPlano = texto;
        return a;
    }

    public void actualizarCabecera(UUID tipoCabildoId, String titulo, LocalDate fecha, LocalTime horaInicio,
                                   LocalTime horaFin, String lugar, String convocatoria, Integer numAsistentes) {
        exigirEditable();
        if (horaInicio != null && horaFin != null && horaFin.isBefore(horaInicio)) {
            throw new ReglaNegocioException("La hora de fin no puede ser anterior a la de inicio.");
        }
        this.tipoCabildoId = tipoCabildoId;
        this.titulo = vacioANulo(titulo);
        this.fecha = fecha;
        this.horaInicio = horaInicio;
        this.horaFin = horaFin;
        this.lugar = vacioANulo(lugar);
        this.convocatoria = convocatoria;
        this.numAsistentes = numAsistentes;
    }

    public void actualizarTexto(String textoPlano) {
        this.textoPlano = textoPlano;
    }

    /** Fin de la redacción: recibe su número y ya no se puede editar hasta que se reabra. */
    public void cerrarRedaccion(String numero, int puntosDelOrdenDelDia) {
        if (estado != EstadoActa.BORRADOR) {
            throw new ReglaNegocioException("Solo se puede cerrar un acta en borrador.");
        }
        if (puntosDelOrdenDelDia == 0) {
            throw new ReglaNegocioException("El acta debe tener al menos un punto en el orden del día.");
        }
        if (fecha.isAfter(LocalDate.now())) {
            throw new ReglaNegocioException("No se puede cerrar el acta de un cabildo que aún no se ha celebrado.");
        }
        if (this.numero == null) {
            this.numero = numero; // al reabrir y volver a cerrar conserva su número
        }
        this.estado = EstadoActa.PENDIENTE_FIRMA;
    }

    /** Se ha subido el acta firmada: desde ahora es inmutable (aquí y por trigger en la base de datos). */
    public void firmar() {
        if (estado != EstadoActa.PENDIENTE_FIRMA) {
            throw new ReglaNegocioException("Solo se puede adjuntar el acta firmada cuando está cerrada y pendiente de firma.");
        }
        this.estado = EstadoActa.FIRMADA;
        this.firmadaEn = OffsetDateTime.now();
    }

    public void reabrir() {
        if (estado != EstadoActa.PENDIENTE_FIRMA) {
            throw new ReglaNegocioException("Solo se puede reabrir un acta pendiente de firma.");
        }
        this.estado = EstadoActa.BORRADOR;
    }

    public void exigirBorrable() {
        if (estado != EstadoActa.BORRADOR) {
            throw new ReglaNegocioException("Solo se pueden eliminar actas en borrador.");
        }
    }

    private void exigirEditable() {
        if (estado == EstadoActa.FIRMADA) {
            throw new ReglaNegocioException("El acta está firmada y no se puede modificar. Las correcciones se hacen mediante diligencia.");
        }
        if (estado == EstadoActa.PENDIENTE_FIRMA) {
            throw new ReglaNegocioException("El acta está cerrada y pendiente de firma. Reábrala para modificarla.");
        }
    }

    private static String vacioANulo(String valor) {
        return valor == null || valor.isBlank() ? null : valor.strip();
    }

    public UUID getId() { return id; }
    public UUID getHermandadId() { return hermandadId; }
    public UUID getTipoCabildoId() { return tipoCabildoId; }
    public String getNumero() { return numero; }
    public String getTitulo() { return titulo; }
    public LocalDate getFecha() { return fecha; }
    public LocalTime getHoraInicio() { return horaInicio; }
    public LocalTime getHoraFin() { return horaFin; }
    public String getLugar() { return lugar; }
    public String getConvocatoria() { return convocatoria; }
    public Integer getNumAsistentes() { return numAsistentes; }
    public String getOrigen() { return origen; }
    public EstadoActa getEstado() { return estado; }
    public OffsetDateTime getFirmadaEn() { return firmadaEn; }
    public Integer getVersion() { return version; }
}
