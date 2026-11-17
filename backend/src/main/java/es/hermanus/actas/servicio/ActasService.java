package es.hermanus.actas.servicio;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import es.hermanus.actas.dominio.Acta;
import es.hermanus.actas.persistencia.ActaRepository;
import es.hermanus.actas.persistencia.ActasSql;
import es.hermanus.actas.persistencia.ActasSql.Asistente;
import es.hermanus.actas.persistencia.ActasSql.Punto;
import es.hermanus.actas.persistencia.ActasSql.ResultadoBusqueda;
import es.hermanus.actas.persistencia.ActasSql.TipoCabildo;
import es.hermanus.comun.auditoria.Auditoria;
import es.hermanus.comun.auditoria.Auditoria.Accion;
import es.hermanus.comun.error.RecursoNoEncontradoException;
import es.hermanus.comun.error.ReglaNegocioException;
import es.hermanus.comun.numeracion.Contadores;
import es.hermanus.comun.seguridad.Permisos;
import es.hermanus.comun.seguridad.Rol;
import es.hermanus.comun.tenant.TenantContext;

/**
 * Actas. Matriz de permisos:
 * <ul>
 *   <li>Secretaría redacta, cierra, reabre y elimina borradores.</li>
 *   <li>Hermano Mayor y Secretaría ven todas las actas.</li>
 *   <li>Tesorería y Junta solo ven las firmadas e históricas; para ellos,
 *       un borrador "no existe" (404).</li>
 * </ul>
 */
@Service
public class ActasService {

    private static final Rol[] TODOS = {Rol.HERMANO_MAYOR, Rol.SECRETARIO, Rol.TESORERO, Rol.JUNTA};
    private static final DateTimeFormatter FECHA_LARGA =
            DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy", Locale.of("es", "ES"));

    public record AsistenteDto(UUID hermanoId, @NotBlank @Size(max = 150) String nombre, @Size(max = 80) String cargo) {
    }

    public record PuntoDto(@NotBlank @Size(max = 300) String titulo,
                           @Size(max = 20000) String desarrollo,
                           @Size(max = 5000) String acuerdo) {
    }

    /** Contenido completo de un acta en redacción. "version" solo al modificar. */
    public record DatosActa(
            @NotNull UUID tipoCabildoId,
            @Size(max = 200) String titulo,
            @NotNull LocalDate fecha,
            LocalTime horaInicio,
            LocalTime horaFin,
            @Size(max = 200) String lugar,
            String convocatoria,
            @PositiveOrZero Integer numAsistentes,
            @Valid @Size(max = 500) List<AsistenteDto> asistentes,
            @Valid @Size(max = 100) List<PuntoDto> puntos,
            Integer version) {
    }

    public record DetalleActa(UUID id, String numero, String titulo, UUID tipoCabildoId, String tipoCabildo,
                              LocalDate fecha, LocalTime horaInicio, LocalTime horaFin, String lugar,
                              String convocatoria, Integer numAsistentes, String estado, String origen,
                              OffsetDateTime firmadaEn, List<Asistente> asistentes, List<Punto> puntos,
                              Integer version) {
    }

    private final ActaRepository actas;
    private final ActasSql sql;
    private final Contadores contadores;
    private final Auditoria auditoria;

    public ActasService(ActaRepository actas, ActasSql sql, Contadores contadores, Auditoria auditoria) {
        this.actas = actas;
        this.sql = sql;
        this.contadores = contadores;
        this.auditoria = auditoria;
    }

    // ---- Tipos de cabildo ----

    @Transactional(readOnly = true)
    public List<TipoCabildo> tipos() {
        Permisos.exigirRol(TODOS);
        return sql.tipos();
    }

    @Transactional
    public TipoCabildo crearTipo(String nombre) {
        Permisos.exigirRol(Rol.HERMANO_MAYOR, Rol.SECRETARIO);
        String limpio = nombre.strip();
        if (sql.existeTipo(limpio)) {
            throw new ReglaNegocioException("Ya existe un tipo de cabildo con ese nombre.");
        }
        return new TipoCabildo(sql.crearTipo(Permisos.hermandadActiva(), limpio), limpio, true);
    }

    // ---- Consulta ----

    @Transactional(readOnly = true)
    public List<ResultadoBusqueda> buscar(String texto, UUID tipo, LocalDate desde, LocalDate hasta) {
        Permisos.exigirRol(TODOS);
        String consulta = texto == null || texto.isBlank() ? null : texto.strip();
        return sql.buscar(consulta, tipo, desde, hasta, soloDefinitivas());
    }

    @Transactional(readOnly = true)
    public DetalleActa detalle(UUID id) {
        Permisos.exigirRol(TODOS);
        return construirDetalle(buscarVisible(id));
    }

    // ---- Redacción ----

    @Transactional
    public DetalleActa crear(DatosActa datos) {
        Permisos.exigirRol(Rol.SECRETARIO);
        Acta acta = Acta.borrador(Permisos.hermandadActiva());
        aplicar(acta, datos);
        auditoria.registrar(Accion.CREACION, "ACTA", acta.getId(), List.of("borrador"));
        return construirDetalle(acta);
    }

    @Transactional
    public DetalleActa modificar(UUID id, DatosActa datos) {
        Permisos.exigirRol(Rol.SECRETARIO);
        Acta acta = buscarVisible(id);
        if (!Objects.equals(acta.getVersion(), datos.version())) {
            throw new ObjectOptimisticLockingFailureException(Acta.class, id);
        }
        aplicar(acta, datos);
        auditoria.registrar(Accion.MODIFICACION, "ACTA", id, List.of("contenido"));
        return construirDetalle(acta);
    }

    @Transactional
    public DetalleActa cerrarRedaccion(UUID id) {
        Permisos.exigirRol(Rol.SECRETARIO);
        Acta acta = buscarVisible(id);
        String numero = acta.getNumero() != null ? null : siguienteNumero(acta.getFecha().getYear());
        acta.cerrarRedaccion(numero, sql.puntos(id).size());
        actas.saveAndFlush(acta);
        auditoria.registrar(Accion.MODIFICACION, "ACTA", id, List.of("cierre_redaccion"));
        return construirDetalle(acta);
    }

    @Transactional
    public DetalleActa reabrir(UUID id) {
        Permisos.exigirRol(Rol.SECRETARIO);
        Acta acta = buscarVisible(id);
        acta.reabrir();
        actas.saveAndFlush(acta);
        auditoria.registrar(Accion.MODIFICACION, "ACTA", id, List.of("reapertura"));
        return construirDetalle(acta);
    }

    @Transactional
    public void eliminar(UUID id) {
        Permisos.exigirRol(Rol.SECRETARIO);
        Acta acta = buscarVisible(id);
        acta.exigirBorrable();
        sql.borrar(id);
        auditoria.registrar(Accion.BAJA, "ACTA", id, List.of("borrador_eliminado"));
    }

    // ---- Interno ----

    private void aplicar(Acta acta, DatosActa datos) {
        if (datos.convocatoria() != null && !List.of("PRIMERA", "SEGUNDA").contains(datos.convocatoria())) {
            throw new ReglaNegocioException("La convocatoria debe ser PRIMERA o SEGUNDA.");
        }
        TipoCabildo tipo = sql.tipo(datos.tipoCabildoId())
                .orElseThrow(() -> new ReglaNegocioException("El tipo de cabildo no existe."));

        acta.actualizarCabecera(tipo.id(), datos.titulo(), datos.fecha(), datos.horaInicio(), datos.horaFin(),
                datos.lugar(), datos.convocatoria(), datos.numAsistentes());

        List<Asistente> asistentes = (datos.asistentes() == null ? List.<AsistenteDto>of() : datos.asistentes())
                .stream().map(a -> new Asistente(a.hermanoId(), a.nombre(), a.cargo())).toList();
        List<Punto> puntos = (datos.puntos() == null ? List.<PuntoDto>of() : datos.puntos())
                .stream().map(p -> new Punto(p.titulo(), p.desarrollo(), p.acuerdo())).toList();

        acta.actualizarTexto(textoParaBuscar(acta, tipo.nombre(), asistentes, puntos));
        actas.saveAndFlush(acta); // la cabecera debe existir antes que su contenido (claves foráneas)
        sql.guardarContenido(acta.getHermandadId(), acta.getId(), asistentes, puntos);
    }

    /** Todo lo que se debe poder encontrar con el buscador, en un solo texto. */
    private static String textoParaBuscar(Acta acta, String tipo, List<Asistente> asistentes, List<Punto> puntos) {
        List<String> partes = new ArrayList<>();
        partes.add(tipo + " celebrado el " + acta.getFecha().format(FECHA_LARGA)
                + (acta.getLugar() != null ? " en " + acta.getLugar() : "") + ".");
        if (acta.getTitulo() != null) {
            partes.add(acta.getTitulo() + ".");
        }
        if (!asistentes.isEmpty()) {
            partes.add("Asistentes: " + String.join(", ", asistentes.stream()
                    .map(a -> a.cargo() == null ? a.nombre() : a.nombre() + " (" + a.cargo() + ")").toList()) + ".");
        }
        for (int i = 0; i < puntos.size(); i++) {
            Punto p = puntos.get(i);
            partes.add((i + 1) + ". " + p.titulo() + "."
                    + (p.desarrollo() != null ? " " + p.desarrollo() : "")
                    + (p.acuerdo() != null ? " Acuerdo: " + p.acuerdo() : ""));
        }
        return String.join("\n", partes);
    }

    private String siguienteNumero(int anio) {
        return anio + "/" + String.format("%03d", contadores.siguiente("ACTA-" + anio));
    }

    /** Para Tesorería y Junta, un acta que no es definitiva se comporta como inexistente. */
    private Acta buscarVisible(UUID id) {
        Acta acta = actas.findById(id).orElseThrow(() -> new RecursoNoEncontradoException("Acta no encontrada."));
        if (soloDefinitivas() && !acta.getEstado().esDefinitiva()) {
            throw new RecursoNoEncontradoException("Acta no encontrada.");
        }
        return acta;
    }

    private static boolean soloDefinitivas() {
        Rol rol = TenantContext.actual().orElseThrow().rol();
        return rol == Rol.TESORERO || rol == Rol.JUNTA;
    }

    private DetalleActa construirDetalle(Acta a) {
        String tipo = sql.tipo(a.getTipoCabildoId()).map(TipoCabildo::nombre).orElse("");
        return new DetalleActa(a.getId(), a.getNumero(), a.getTitulo(), a.getTipoCabildoId(), tipo, a.getFecha(),
                a.getHoraInicio(), a.getHoraFin(), a.getLugar(), a.getConvocatoria(), a.getNumAsistentes(),
                a.getEstado().name(), a.getOrigen(), a.getFirmadaEn(), sql.asistentes(a.getId()),
                sql.puntos(a.getId()), a.getVersion());
    }
}
