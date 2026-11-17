package es.hermanus.actas.api;

import java.util.UUID;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import es.hermanus.actas.servicio.ActasService;
import es.hermanus.actas.servicio.ActasService.DetalleActa;
import es.hermanus.actas.servicio.DocumentosActaService;
import es.hermanus.actas.servicio.DocumentosActaService.Pdf;

@RestController
@RequestMapping("/api/h/{hermandad}/actas/{id}")
public class DocumentosActaController {

    private final DocumentosActaService documentos;
    private final ActasService actas;

    public DocumentosActaController(DocumentosActaService documentos, ActasService actas) {
        this.documentos = documentos;
        this.actas = actas;
    }

    /** PDF con formato oficial para imprimir y firmar (con aviso de "borrador" si no está cerrada). */
    @GetMapping("/pdf")
    public ResponseEntity<byte[]> pdf(@PathVariable UUID id) {
        return comoPdf(documentos.pdf(id));
    }

    /** Sube el acta firmada escaneada (campo "fichero", PDF). El acta queda FIRMADA. */
    @PostMapping(path = "/firmada", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public DetalleActa subirFirmada(@PathVariable UUID id, @RequestPart("fichero") MultipartFile fichero,
                                    Authentication usuario) {
        documentos.subirFirmada(id, fichero, usuario.getName());
        return actas.detalle(id);
    }

    @GetMapping("/firmada")
    public ResponseEntity<byte[]> descargarFirmada(@PathVariable UUID id) {
        return comoPdf(documentos.descargarFirmada(id));
    }

    private static ResponseEntity<byte[]> comoPdf(Pdf pdf) {
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.inline().filename(pdf.nombreFichero()).build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(pdf.contenido());
    }
}
