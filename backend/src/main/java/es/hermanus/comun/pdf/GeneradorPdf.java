package es.hermanus.comun.pdf;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Locale;
import java.util.Map;

import org.springframework.stereotype.Component;
import org.thymeleaf.ITemplateEngine;
import org.thymeleaf.context.Context;

import com.openhtmltopdf.pdfboxout.PdfRendererBuilder;

/**
 * Genera PDF en el servidor: plantilla Thymeleaf (HTML + CSS) → PDF.
 *
 * <ul>
 *   <li>Thymeleaf rellena la plantilla y ESCAPA los datos: un nombre con
 *       caracteres especiales no rompe el documento ni inyecta nada.</li>
 *   <li>OpenHTMLtoPDF (sobre Apache PDFBox) convierte el HTML en PDF.</li>
 * </ul>
 * Las plantillas viven en resources/templates/pdf y deben ser XHTML bien
 * formado (etiquetas cerradas), que es lo que espera el conversor.
 */
@Component
public class GeneradorPdf {

    private static final Locale ESPANOL = Locale.of("es", "ES");

    private final ITemplateEngine plantillas;

    public GeneradorPdf(ITemplateEngine plantillas) {
        this.plantillas = plantillas;
    }

    public byte[] generar(String plantilla, Map<String, Object> datos) {
        String html = plantillas.process("pdf/" + plantilla, new Context(ESPANOL, datos));
        try (ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            new PdfRendererBuilder()
                    .useFastMode()
                    .withHtmlContent(html, null)
                    .toStream(salida)
                    .run();
            return salida.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudo generar el PDF " + plantilla, e);
        }
    }
}
