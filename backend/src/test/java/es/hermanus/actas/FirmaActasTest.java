package es.hermanus.actas;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;

import com.jayway.jsonpath.JsonPath;

import es.hermanus.PruebaIntegracion;

/** PDF oficial del acta, subida del acta firmada e inmutabilidad. Hermandad "test-escritura". */
@DisplayName("Actas: PDF oficial, firma e inmutabilidad")
class FirmaActasTest extends PruebaIntegracion {

    private static final String BASE = "/api/h/test-escritura/actas";
    private static final String SECRETARIO = "secretario@test.es";
    private static final String CABILDO_GENERAL = "e3000000-0000-4000-8000-000000000001";

    @Test
    @DisplayName("El PDF de un acta cerrada tiene número, orden del día, acuerdos y firmantes")
    void pdfOficial() throws Exception {
        String acta = cerrada(crearActa("Reforma de las Reglas"));

        String texto = textoPdf(mvc.perform(get(BASE + "/" + acta + "/pdf").with(user(SECRETARIO)))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andReturn().getResponse().getContentAsByteArray());

        assertThat(texto)
                .contains("Hermandad de Pruebas de Escritura")
                .contains("Acta nº 2026/")
                .contains("Reforma de las Reglas")
                .contains("Acuerdo:")
                .contains("doy fe")
                .contains("Ana Antiguo")      // firma del Hermano Mayor (asistente con ese cargo)
                .contains("Bruno Bravo")      // firma del Secretario
                .doesNotContain("BORRADOR");
    }

    @Test
    @DisplayName("El PDF de un borrador lleva el aviso de que no tiene validez")
    void pdfBorrador() throws Exception {
        String acta = crearActa("Punto en borrador");
        String texto = textoPdf(mvc.perform(get(BASE + "/" + acta + "/pdf").with(user(SECRETARIO)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray());
        assertThat(texto).contains("BORRADOR");
    }

    @Test
    @DisplayName("Subir el acta firmada la deja FIRMADA; se descarga idéntica y en disco está cifrada")
    void subirYDescargarFirmada() throws Exception {
        String acta = cerrada(crearActa("Punto para firmar"));
        byte[] escaneo = pdfDePrueba();

        mvc.perform(multipart(BASE + "/" + acta + "/firmada")
                        .file(new MockMultipartFile("fichero", "acta-firmada.pdf", "application/pdf", escaneo))
                        .with(user(SECRETARIO)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("FIRMADA"))
                .andExpect(jsonPath("$.firmadaEn").value(notNullValue()));

        byte[] descargado = mvc.perform(get(BASE + "/" + acta + "/firmada").with(user(SECRETARIO)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(descargado).isEqualTo(escaneo);

        try (Stream<Path> guardados = Files.walk(DIRECTORIO_FICHEROS)) {
            List<Path> ficheros = guardados.filter(Files::isRegularFile).toList();
            assertThat(ficheros).isNotEmpty();
            for (Path f : ficheros) {
                assertThat(new String(Files.readAllBytes(f), StandardCharsets.ISO_8859_1))
                        .as("los ficheros se guardan cifrados").doesNotContain("%PDF");
            }
        }
    }

    @Test
    @DisplayName("Un acta firmada no se puede modificar ni reabrir, y la base de datos lo impide incluso al administrador")
    void firmadaEsInmutable() throws Exception {
        String acta = cerrada(crearActa("Punto inmutable"));
        mvc.perform(multipart(BASE + "/" + acta + "/firmada")
                        .file(new MockMultipartFile("fichero", "firmada.pdf", "application/pdf", pdfDePrueba()))
                        .with(user(SECRETARIO)).with(csrf()))
                .andExpect(status().isOk());

        int version = JsonPath.read(mvc.perform(get(BASE + "/" + acta).with(user(SECRETARIO)))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8), "$.version");
        mvc.perform(put(BASE + "/" + acta).with(user(SECRETARIO)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tipoCabildoId": "%s", "fecha": "2026-01-10", "puntos": [{"titulo": "Cambio"}], "version": %d}
                                """.formatted(CABILDO_GENERAL, version)))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.detail", containsString("firmada")));

        mvc.perform(post(BASE + "/" + acta + "/reabrir").with(user(SECRETARIO)).with(csrf()))
                .andExpect(status().is(422));

        // Ni siquiera saltándose la aplicación: el trigger de la base de datos lo bloquea.
        try (Connection bd = conexionAdministrador();
             PreparedStatement update = bd.prepareStatement("UPDATE acta SET titulo = 'manipulada' WHERE id = ?")) {
            update.setObject(1, UUID.fromString(acta));
            assertThatThrownBy(update::executeUpdate).hasMessageContaining("firmada");
        }
    }

    @Test
    @DisplayName("Solo se admite un PDF como acta firmada, y solo si el acta está cerrada")
    void validacionesDeLaFirma() throws Exception {
        String borrador = crearActa("Punto sin cerrar");
        mvc.perform(multipart(BASE + "/" + borrador + "/firmada")
                        .file(new MockMultipartFile("fichero", "f.pdf", "application/pdf", pdfDePrueba()))
                        .with(user(SECRETARIO)).with(csrf()))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.detail", containsString("pendiente de firma")));

        String cerrada = cerrada(crearActa("Punto con foto"));
        mvc.perform(multipart(BASE + "/" + cerrada + "/firmada")
                        .file(new MockMultipartFile("fichero", "foto.jpg", "image/jpeg", new byte[] {(byte) 0xFF, (byte) 0xD8, 1, 2, 3}))
                        .with(user(SECRETARIO)).with(csrf()))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.detail", containsString("PDF")));
    }

    // ---- Utilidades ----

    private String crearActa(String punto) throws Exception {
        String json = mvc.perform(post(BASE).with(user(SECRETARIO)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "tipoCabildoId": "%s",
                                  "fecha": "2026-01-10",
                                  "horaInicio": "20:30",
                                  "horaFin": "22:00",
                                  "lugar": "la Casa Hermandad",
                                  "convocatoria": "SEGUNDA",
                                  "asistentes": [
                                    {"nombre": "Ana Antiguo", "cargo": "Hermano Mayor"},
                                    {"nombre": "Bruno Bravo", "cargo": "Secretario"}
                                  ],
                                  "puntos": [{"titulo": "%s", "desarrollo": "Se expone el asunto.\\nSe debate.",
                                              "acuerdo": "Se aprueba por unanimidad."}]
                                }
                                """.formatted(CABILDO_GENERAL, punto)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return JsonPath.read(json, "$.id");
    }

    private String cerrada(String acta) throws Exception {
        mvc.perform(post(BASE + "/" + acta + "/cerrar").with(user(SECRETARIO)).with(csrf()))
                .andExpect(status().isOk());
        return acta;
    }

    private static byte[] pdfDePrueba() throws Exception {
        try (PDDocument documento = new PDDocument(); ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            documento.addPage(new PDPage());
            documento.save(salida);
            return salida.toByteArray();
        }
    }

    private static String textoPdf(byte[] pdf) throws Exception {
        try (PDDocument documento = Loader.loadPDF(pdf)) {
            return new PDFTextStripper().getText(documento);
        }
    }
}
