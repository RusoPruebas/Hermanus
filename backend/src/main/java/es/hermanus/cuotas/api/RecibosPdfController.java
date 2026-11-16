package es.hermanus.cuotas.api;

import java.util.UUID;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import es.hermanus.cuotas.servicio.RecibosPdfService;
import es.hermanus.cuotas.servicio.RecibosPdfService.Pdf;

@RestController
@RequestMapping("/api/h/{hermandad}")
public class RecibosPdfController {

    private final RecibosPdfService pdfs;

    public RecibosPdfController(RecibosPdfService pdfs) {
        this.pdfs = pdfs;
    }

    @GetMapping("/recibos/{id}/pdf")
    public ResponseEntity<byte[]> recibo(@PathVariable UUID id) {
        return comoPdf(pdfs.recibo(id));
    }

    /**
     * Todos los recibos de una emisión, tres por folio.
     * ?estado=PENDIENTE (por defecto), PAGADO, ANULADO o TODOS.
     */
    @GetMapping("/emisiones/{id}/recibos/pdf")
    public ResponseEntity<byte[]> deEmision(@PathVariable UUID id,
                                            @RequestParam(defaultValue = "PENDIENTE") String estado) {
        String filtro = "TODOS".equalsIgnoreCase(estado) ? null : estado.toUpperCase();
        return comoPdf(pdfs.deEmision(id, filtro));
    }

    /** "inline": el navegador lo abre en su visor, desde donde se puede imprimir o guardar. */
    private static ResponseEntity<byte[]> comoPdf(Pdf pdf) {
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.inline().filename(pdf.nombreFichero()).build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(pdf.contenido());
    }
}
