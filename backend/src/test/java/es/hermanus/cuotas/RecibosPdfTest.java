package es.hermanus.cuotas;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import com.jayway.jsonpath.JsonPath;

import es.hermanus.PruebaIntegracion;

/** Recibos en PDF, sobre la hermandad "test-cuotas". Se lee el texto del PDF generado. */
@DisplayName("Recibos en PDF")
class RecibosPdfTest extends PruebaIntegracion {

    private static final String BASE = "/api/h/test-cuotas";
    private static final String TESORERO = "tesorero-cuotas@test.es";
    private static final String PEDRO = "f1000000-0000-4000-8000-000000000001";

    @Test
    @DisplayName("Un recibo suelto es un PDF con la hermandad, el número, el titular y el importe")
    void reciboSuelto() throws Exception {
        String emision = emisionNueva("PDF suelto");
        String recibo = reciboDe(PEDRO, emision);

        byte[] pdf = mvc.perform(get(BASE + "/recibos/" + recibo + "/pdf").with(user(TESORERO)))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("inline")))
                .andReturn().getResponse().getContentAsByteArray();

        String texto = textoDe(pdf);
        assertThat(texto)
                .contains("Hermandad de Pruebas de Cuotas")
                .contains("2099/")
                .contains("Pedro Primero")
                .contains("PDF suelto 2099")
                .contains("30,00");
    }

    @Test
    @DisplayName("Un recibo pagado lleva el sello de PAGADO con la fecha")
    void reciboPagadoLlevaSello() throws Exception {
        String recibo = reciboDe(PEDRO, emisionNueva("PDF pagado"));
        mvc.perform(post(BASE + "/recibos/" + recibo + "/pago").with(user(TESORERO)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"metodo": "BIZUM", "fecha": "2026-03-05"}
                                """))
                .andExpect(status().isOk());

        byte[] pdf = mvc.perform(get(BASE + "/recibos/" + recibo + "/pdf").with(user(TESORERO)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();

        assertThat(textoDe(pdf)).contains("PAGADO").contains("05/03/2026").contains("Bizum");
    }

    @Test
    @DisplayName("Los recibos de una emisión salen en un solo PDF, tres por folio")
    void pdfDeLaEmision() throws Exception {
        String emision = emisionNueva("PDF emisión");

        byte[] pdf = mvc.perform(get(BASE + "/emisiones/" + emision + "/recibos/pdf").with(user(TESORERO)))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andReturn().getResponse().getContentAsByteArray();

        try (PDDocument documento = Loader.loadPDF(pdf)) {
            String texto = new PDFTextStripper().getText(documento);
            // Cada recibo lleva su número "2099/xxxxxx" una sola vez.
            int recibos = texto.split("2099/", -1).length - 1;
            assertThat(recibos).as("un recibo por hermano activo").isGreaterThanOrEqualTo(3);
            assertThat(documento.getNumberOfPages()).isEqualTo((recibos + 2) / 3);
        }
    }

    // ---- Utilidades ----

    private String emisionNueva(String nombreCuota) throws Exception {
        String cuota = JsonPath.read(mvc.perform(post(BASE + "/cuotas").with(user(TESORERO)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nombre": "%s", "importe": 30.00, "periodicidad": "ANUAL"}
                                """.formatted(nombreCuota)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8), "$.id");

        return JsonPath.read(mvc.perform(post(BASE + "/emisiones").with(user(TESORERO)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"cuotaId": "%s", "periodo": "2099", "fechaEmision": "2099-01-01", "fechaVencimiento": "2099-12-31"}
                                """.formatted(cuota)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8), "$.emisionId");
    }

    private String reciboDe(String hermanoId, String emisionId) throws Exception {
        String json = mvc.perform(get(BASE + "/emisiones/" + emisionId + "/recibos").with(user(TESORERO)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        List<String> ids = JsonPath.read(json, "$[?(@.hermanoId == '" + hermanoId + "')].id");
        return ids.get(0);
    }

    private static String textoDe(byte[] pdf) throws Exception {
        assertThat(new String(pdf, 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
        try (PDDocument documento = Loader.loadPDF(pdf)) {
            return new PDFTextStripper().getText(documento);
        }
    }
}
