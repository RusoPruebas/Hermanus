package es.hermanus.actas.servicio;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import es.hermanus.actas.dominio.Acta;
import es.hermanus.actas.dominio.EstadoActa;
import es.hermanus.actas.persistencia.ActaRepository;
import es.hermanus.actas.persistencia.ActasSql;
import es.hermanus.actas.persistencia.ActasSql.Asistente;
import es.hermanus.actas.persistencia.ActasSql.Punto;
import es.hermanus.actas.persistencia.DocumentosSql;
import es.hermanus.actas.persistencia.DocumentosSql.Documento;
import es.hermanus.comun.auditoria.Auditoria;
import es.hermanus.comun.auditoria.Auditoria.Accion;
import es.hermanus.comun.error.RecursoNoEncontradoException;
import es.hermanus.comun.error.ReglaNegocioException;
import es.hermanus.comun.ficheros.FicherosProtegidos;
import es.hermanus.comun.ficheros.FicherosProtegidos.FicheroGuardado;
import es.hermanus.comun.pdf.GeneradorPdf;
import es.hermanus.comun.seguridad.Permisos;
import es.hermanus.comun.seguridad.Rol;
import es.hermanus.comun.tenant.TenantContext;

/**
 * Documentos de un acta: el PDF oficial para imprimir y firmar, y el acta
 * firmada escaneada. Al subir la firmada, el acta queda FIRMADA e inmutable.
 *
 * <p>Ningún método es readOnly porque todos escriben en la auditoría.
 */
@Service
public class DocumentosActaService {

    private static final Rol[] TODOS = {Rol.HERMANO_MAYOR, Rol.SECRETARIO, Rol.TESORERO, Rol.JUNTA};
    private static final String FIRMADO = "ACTA_PDF_FIRMADO";
    private static final DateTimeFormatter FECHA_LARGA =
            DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy", Locale.of("es", "ES"));
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm");

    public record Pdf(String nombreFichero, byte[] contenido) {
    }

    private final ActaRepository actas;
    private final ActasSql sql;
    private final DocumentosSql documentos;
    private final FicherosProtegidos ficheros;
    private final GeneradorPdf generador;
    private final JdbcClient jdbc;
    private final Auditoria auditoria;

    public DocumentosActaService(ActaRepository actas, ActasSql sql, DocumentosSql documentos,
                                 FicherosProtegidos ficheros, GeneradorPdf generador, JdbcClient jdbc,
                                 Auditoria auditoria) {
        this.actas = actas;
        this.sql = sql;
        this.documentos = documentos;
        this.ficheros = ficheros;
        this.generador = generador;
        this.jdbc = jdbc;
        this.auditoria = auditoria;
    }

    /** PDF con formato de acta, generado al momento. En borrador lleva el aviso "sin validez". */
    @Transactional
    public Pdf pdf(UUID id) {
        Permisos.exigirRol(TODOS);
        Acta acta = buscarVisible(id);
        auditoria.registrar(Accion.DESCARGA, "ACTA", id, List.of("pdf"));
        byte[] contenido = generador.generar("acta", Map.of("hermandad", datosHermandad(), "acta", datosActa(acta)));
        return new Pdf(nombreFichero(acta, ""), contenido);
    }

    /** Sube el acta firmada (PDF escaneado). Solo para actas cerradas pendientes de firma. */
    @Transactional
    public void subirFirmada(UUID id, MultipartFile fichero, String emailUsuario) {
        Permisos.exigirRol(Rol.SECRETARIO);
        Acta acta = buscarVisible(id);
        byte[] contenido = leer(fichero);
        if (contenido.length < 5 || !"%PDF-".equals(new String(contenido, 0, 5))) {
            throw new ReglaNegocioException("El acta firmada debe ser un fichero PDF (escaneado).");
        }

        acta.firmar(); // valida que esté PENDIENTE_FIRMA antes de guardar nada
        FicheroGuardado guardado = ficheros.guardar(acta.getHermandadId(), "actas-firmadas", contenido);
        try {
            documentos.registrar(acta.getHermandadId(), id, FIRMADO, nombreOriginal(fichero), "application/pdf",
                    guardado.tamanoBytes(), guardado.sha256(), guardado.clave(), emailUsuario);
            actas.saveAndFlush(acta);
        } catch (RuntimeException e) {
            ficheros.borrar(guardado.clave()); // si la base de datos falla, no dejamos el fichero huérfano
            throw e;
        }
        auditoria.registrar(Accion.MODIFICACION, "ACTA", id, List.of("firma"));
    }

    /** Descarga el acta firmada, comprobando que su huella SHA-256 no ha cambiado. */
    @Transactional
    public Pdf descargarFirmada(UUID id) {
        Permisos.exigirRol(TODOS);
        Acta acta = buscarVisible(id);
        Documento doc = documentos.delActa(id, FIRMADO)
                .orElseThrow(() -> new RecursoNoEncontradoException("Esta acta no tiene el documento firmado."));
        auditoria.registrar(Accion.DESCARGA, "ACTA", id, List.of("pdf_firmado"));
        return new Pdf(nombreFichero(acta, "-firmada"), ficheros.leer(acta.getHermandadId(), doc.storageKey(), doc.sha256()));
    }

    // ---- Interno ----

    private Acta buscarVisible(UUID id) {
        Acta acta = actas.findById(id).orElseThrow(() -> new RecursoNoEncontradoException("Acta no encontrada."));
        Rol rol = TenantContext.actual().orElseThrow().rol();
        if ((rol == Rol.TESORERO || rol == Rol.JUNTA) && !acta.getEstado().esDefinitiva()) {
            throw new RecursoNoEncontradoException("Acta no encontrada.");
        }
        return acta;
    }

    /** Datos ya redactados y formateados para la plantilla (como mapas, que Thymeleaf lee directamente). */
    private Map<String, Object> datosActa(Acta acta) {
        String tipo = sql.tipo(acta.getTipoCabildoId()).map(ActasSql.TipoCabildo::nombre).orElse("Cabildo");
        List<Asistente> asistentes = sql.asistentes(acta.getId());
        List<Punto> puntos = sql.puntos(acta.getId());

        Map<String, Object> d = new HashMap<>();
        d.put("tipo", tipo);
        d.put("tituloDocumento", tipo + " " + acta.getFecha().format(FECHA_LARGA));
        d.put("borrador", acta.getEstado() == EstadoActa.BORRADOR);
        d.put("historica", acta.getEstado() == EstadoActa.HISTORICA);
        d.put("lineaNumero", (acta.getNumero() != null ? "Acta nº " + acta.getNumero() + " · " : "")
                + acta.getFecha().format(FECHA_LARGA));
        d.put("numAsistentes", acta.getNumAsistentes());

        if (acta.getEstado() == EstadoActa.HISTORICA) {
            String texto = jdbc.sql("SELECT texto_plano FROM acta WHERE id = :id").param("id", acta.getId())
                    .query(String.class).single();
            d.put("parrafosHistoricos", parrafos(texto));
            return d;
        }

        d.put("apertura", apertura(acta, tipo));
        d.put("asistentes", asistentes.stream()
                .map(a -> a.cargo() == null ? a.nombre() : a.nombre() + " (" + a.cargo() + ")").toList());
        d.put("puntos", java.util.stream.IntStream.range(0, puntos.size()).mapToObj(i -> {
            Punto p = puntos.get(i);
            Map<String, Object> punto = new HashMap<>();
            punto.put("orden", i + 1);
            punto.put("titulo", p.titulo());
            punto.put("parrafos", parrafos(p.desarrollo()));
            punto.put("acuerdo", p.acuerdo());
            return punto;
        }).toList());
        d.put("cierre", "Y no habiendo más asuntos que tratar, se levanta la sesión"
                + (acta.getHoraFin() != null ? " siendo las " + acta.getHoraFin().format(HORA) + " horas" : "")
                + ", de todo lo cual, como Secretario, doy fe.");
        d.put("firmaHermanoMayor", nombreConCargo(asistentes, "hermano mayor"));
        d.put("firmaSecretario", nombreConCargo(asistentes, "secretari"));
        return d;
    }

    private static String apertura(Acta acta, String tipo) {
        StringBuilder s = new StringBuilder();
        s.append(acta.getLugar() != null ? "En " + acta.getLugar() + ", a " : "A ");
        s.append(acta.getFecha().format(FECHA_LARGA));
        if (acta.getHoraInicio() != null) {
            s.append(", siendo las ").append(acta.getHoraInicio().format(HORA)).append(" horas");
        }
        if (acta.getConvocatoria() != null) {
            s.append(", en ").append("PRIMERA".equals(acta.getConvocatoria()) ? "primera" : "segunda").append(" convocatoria");
        }
        s.append(", se reúne el ").append(tipo).append(" con la asistencia de los hermanos que se relacionan, para tratar el siguiente orden del día.");
        return s.toString();
    }

    private static String nombreConCargo(List<Asistente> asistentes, String cargo) {
        return asistentes.stream()
                .filter(a -> a.cargo() != null && a.cargo().toLowerCase(Locale.ROOT).contains(cargo))
                .map(Asistente::nombre)
                .findFirst()
                .orElse("");
    }

    private static List<String> parrafos(String texto) {
        if (texto == null || texto.isBlank()) {
            return List.of();
        }
        return Arrays.stream(texto.split("\\n\\s*\\n|\\n")).map(String::strip).filter(s -> !s.isEmpty()).toList();
    }

    private Map<String, Object> datosHermandad() {
        return jdbc.sql("SELECT nombre, sede FROM hermandad WHERE id = :id")
                .param("id", Permisos.hermandadActiva())
                .query((fila, n) -> {
                    Map<String, Object> h = new HashMap<>();
                    h.put("nombre", fila.getString("nombre"));
                    h.put("sede", fila.getString("sede"));
                    return h;
                })
                .single();
    }

    private static String nombreFichero(Acta acta, String sufijo) {
        String base = acta.getNumero() != null ? "acta-" + acta.getNumero().replace('/', '-') : "acta-" + acta.getFecha();
        return base + sufijo + ".pdf";
    }

    private static String nombreOriginal(MultipartFile fichero) {
        String nombre = fichero.getOriginalFilename();
        return nombre == null || nombre.isBlank() ? "acta-firmada.pdf" : nombre.substring(0, Math.min(200, nombre.length()));
    }

    private static byte[] leer(MultipartFile fichero) {
        try {
            return fichero.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
