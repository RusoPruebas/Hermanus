package es.hermanus.actas;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;

import com.jayway.jsonpath.JsonPath;

import es.hermanus.PruebaIntegracion;

/**
 * Importación de actas en Word. Los .docx se crean en el propio test con POI,
 * así no hay ficheros binarios en el repositorio.
 */
@DisplayName("Actas: importación desde Word")
class ImportacionActasTest extends PruebaIntegracion {

    private static final String BASE = "/api/h/test-escritura/actas";
    private static final String SECRETARIO = "secretario@test.es";
    private static final String CABILDO_OFICIALES = "e3000000-0000-4000-8000-000000000002";
    private static final String TIPO_DOCX = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";

    @Test
    @DisplayName("Analizar un .docx extrae el texto y detecta la fecha y el tipo de cabildo")
    void analizarDetectaFechaYTipo() throws Exception {
        byte[] docx = docx(
                "ACTA DEL CABILDO DE OFICIALES",
                "En la Casa Hermandad, a 10 de marzo de 2019, se reúnen los oficiales de la Junta.",
                "1. Se aprueba restaurar el baldaquino del altar de cultos.");

        mvc.perform(multipart(BASE + "/importacion/analizar")
                        .file(new MockMultipartFile("ficheros", "acta_oficiales_marzo-2019.docx", TIPO_DOCX, docx))
                        .with(user(SECRETARIO)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].error").doesNotExist())
                .andExpect(jsonPath("$[0].fecha").value("2019-03-10"))
                .andExpect(jsonPath("$[0].tipoCabildoId").value(CABILDO_OFICIALES))
                .andExpect(jsonPath("$[0].titulo").value("acta oficiales marzo 2019"))
                .andExpect(jsonPath("$[0].texto", containsString("baldaquino")))
                .andExpect(jsonPath("$[0].avisos.length()").value(0));
    }

    @Test
    @DisplayName("Sin fecha reconocible, avisa para que se indique a mano")
    void avisaSinFecha() throws Exception {
        byte[] docx = docx("Acta sin fecha clara", "Se trató el reparto de papeletas.");

        mvc.perform(multipart(BASE + "/importacion/analizar")
                        .file(new MockMultipartFile("ficheros", "sin-fecha.docx", TIPO_DOCX, docx))
                        .with(user(SECRETARIO)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].fecha").doesNotExist())
                .andExpect(jsonPath("$[0].avisos[0]", containsString("fecha")));
    }

    @Test
    @DisplayName("Un fichero que no es Word se rechaza con un mensaje claro, sin parar el resto")
    void ficheroNoValido() throws Exception {
        mvc.perform(multipart(BASE + "/importacion/analizar")
                        .file(new MockMultipartFile("ficheros", "foto.jpg", "image/jpeg", new byte[] {1, 2, 3, 4}))
                        .file(new MockMultipartFile("ficheros", "falso.docx", TIPO_DOCX, "no soy un zip".getBytes()))
                        .file(new MockMultipartFile("ficheros", "antiguo.doc", "application/msword", new byte[] {1, 2, 3, 4}))
                        .file(new MockMultipartFile("ficheros", "bueno.docx", TIPO_DOCX, docx("Acta a 1 de enero de 2020")))
                        .with(user(SECRETARIO)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].error", containsString(".docx")))
                .andExpect(jsonPath("$[1].error", containsString("no es un documento de Word válido")))
                .andExpect(jsonPath("$[2].error", containsString("guárdelo como .docx")))
                .andExpect(jsonPath("$[3].error").doesNotExist())
                .andExpect(jsonPath("$[3].fecha").value("2020-01-01"));
    }

    @Test
    @DisplayName("Confirmar la importación crea actas históricas que aparecen en el buscador")
    void importarYBuscar() throws Exception {
        String respuesta = mvc.perform(post(BASE + "/importacion").with(user(SECRETARIO)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                [{"tipoCabildoId": "%s", "titulo": "Cabildo del retablo", "fecha": "2017-05-14",
                                  "texto": "Acuerdo: se aprueba encargar el nuevo retablo para la capilla."}]
                                """.formatted(CABILDO_OFICIALES)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.importadas").value(1))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String id = JsonPath.read(respuesta, "$.ids[0]");

        mvc.perform(get(BASE + "/" + id).with(user(SECRETARIO)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("HISTORICA"))
                .andExpect(jsonPath("$.origen").value("IMPORTADA"));

        mvc.perform(get(BASE).param("texto", "retablos").with(user(SECRETARIO)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(id))
                .andExpect(jsonPath("$[0].fragmento", containsString("«retablo»")));
    }

    @Test
    @DisplayName("Solo Secretaría importa actas: Tesorería recibe 403")
    void tesoreriaNoImporta() throws Exception {
        mvc.perform(multipart(BASE + "/importacion/analizar")
                        .file(new MockMultipartFile("ficheros", "acta.docx", TIPO_DOCX, docx("Acta")))
                        .with(user("tesorero@test.es")).with(csrf()))
                .andExpect(status().isForbidden());
    }

    /** Crea un .docx en memoria con un párrafo por cada línea. */
    private static byte[] docx(String... parrafos) throws Exception {
        try (XWPFDocument documento = new XWPFDocument(); ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            for (String texto : parrafos) {
                documento.createParagraph().createRun().setText(texto);
            }
            documento.write(salida);
            return salida.toByteArray();
        }
    }
}
