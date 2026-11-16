package es.hermanus.cuotas.servicio;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import es.hermanus.comun.auditoria.Auditoria;
import es.hermanus.comun.auditoria.Auditoria.Accion;
import es.hermanus.comun.error.RecursoNoEncontradoException;
import es.hermanus.comun.error.ReglaNegocioException;
import es.hermanus.comun.pdf.GeneradorPdf;
import es.hermanus.comun.seguridad.Permisos;
import es.hermanus.comun.seguridad.Rol;
import es.hermanus.cuotas.persistencia.ConsultasRecibos;
import es.hermanus.cuotas.persistencia.ConsultasRecibos.ReciboVista;

/**
 * Recibos en PDF: uno suelto o todos los de una emisión (tres por folio, para
 * imprimir y recortar). Cada descarga queda en la auditoría.
 *
 * <p>No es readOnly porque escribe en el registro de auditoría.
 */
@Service
public class RecibosPdfService {

    private static final Rol[] PUEDEN_DESCARGAR = {Rol.HERMANO_MAYOR, Rol.SECRETARIO, Rol.TESORERO};
    private static final Locale ESPANOL = Locale.of("es", "ES");
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final Map<String, String> FORMAS_PAGO = Map.of(
            "EFECTIVO", "Efectivo", "TRANSFERENCIA", "Transferencia", "DOMICILIACION", "Domiciliación",
            "BIZUM", "Bizum", "OTRO", "Otro");

    public record DatosHermandad(String nombre, String sede, String cif) {
    }

    public record Pdf(String nombreFichero, byte[] contenido) {
    }

    private final ConsultasRecibos consultas;
    private final GeneradorPdf generador;
    private final JdbcClient jdbc;
    private final Auditoria auditoria;

    public RecibosPdfService(ConsultasRecibos consultas, GeneradorPdf generador, JdbcClient jdbc, Auditoria auditoria) {
        this.consultas = consultas;
        this.generador = generador;
        this.jdbc = jdbc;
        this.auditoria = auditoria;
    }

    @Transactional
    public Pdf recibo(UUID id) {
        Permisos.exigirRol(PUEDEN_DESCARGAR);
        ReciboVista recibo;
        try {
            recibo = consultas.porId(id);
        } catch (org.springframework.dao.EmptyResultDataAccessException e) {
            throw new RecursoNoEncontradoException("Recibo no encontrado.");
        }
        auditoria.registrar(Accion.DESCARGA, "RECIBO", id, List.of("pdf"));
        return new Pdf("recibo-" + recibo.numero().replace('/', '-') + ".pdf",
                generar(List.of(recibo), "Recibo " + recibo.numero()));
    }

    @Transactional
    public Pdf deEmision(UUID emision, String estado) {
        Permisos.exigirRol(PUEDEN_DESCARGAR);
        List<ReciboVista> recibos = consultas.deEmision(emision, estado);
        if (recibos.isEmpty()) {
            throw new ReglaNegocioException("No hay recibos que imprimir con ese filtro.");
        }
        auditoria.registrar(Accion.DESCARGA, "EMISION", emision, List.of("pdf_recibos"));
        ReciboVista primero = recibos.getFirst();
        return new Pdf("recibos-" + primero.periodo() + ".pdf",
                generar(recibos, "Recibos " + primero.cuota() + " " + primero.periodo()));
    }

    private byte[] generar(List<ReciboVista> recibos, String titulo) {
        DatosHermandad h = datosHermandad();
        Map<String, Object> hermandad = new HashMap<>();
        hermandad.put("nombre", h.nombre());
        hermandad.put("sede", h.sede());
        hermandad.put("cif", h.cif());
        return generador.generar("recibos", Map.of(
                "titulo", titulo,
                "hermandad", hermandad,
                "recibos", recibos.stream().map(RecibosPdfService::paraImprimir).toList()));
    }

    private DatosHermandad datosHermandad() {
        return jdbc.sql("SELECT nombre, sede, cif FROM hermandad WHERE id = :id")
                .param("id", Permisos.hermandadActiva())
                .query(DatosHermandad.class)
                .single();
    }

    /**
     * Datos ya formateados para la plantilla (la plantilla no formatea nada).
     * Se pasan como mapa: es la forma más directa de que Thymeleaf los lea.
     */
    private static Map<String, Object> paraImprimir(ReciboVista r) {
        boolean pagado = "PAGADO".equals(r.estado());
        Map<String, Object> recibo = new HashMap<>();
        recibo.put("numero", r.numero());
        recibo.put("titular", r.titularNombre());
        recibo.put("numeroHermano", r.numeroHermano() == null ? "—" : r.numeroHermano().toString());
        recibo.put("concepto", r.cuota() + " " + r.periodo());
        recibo.put("vencimiento", fecha(r.fechaVencimiento()));
        recibo.put("importe", euros(r.importe()));
        recibo.put("pagado", pagado);
        recibo.put("anulado", "ANULADO".equals(r.estado()));
        recibo.put("detallePago", pagado
                ? fecha(r.fechaPago()) + " · " + FORMAS_PAGO.getOrDefault(r.metodoPago(), r.metodoPago())
                : null);
        return recibo;
    }

    private static String fecha(LocalDate fecha) {
        return fecha == null ? "" : fecha.format(FECHA);
    }

    private static String euros(BigDecimal importe) {
        return NumberFormat.getCurrencyInstance(ESPANOL).format(importe);
    }
}
