package es.hermanus.actas;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;

import es.hermanus.PruebaIntegracion;

/** Actas sobre la hermandad "test-escritura" (db/testdata). Cada test crea sus propias actas. */
@DisplayName("Actas: redacción, cierre, buscador y permisos")
class ActasTest extends PruebaIntegracion {

    private static final String BASE = "/api/h/test-escritura";
    private static final String SECRETARIO = "secretario@test.es";
    private static final String TESORERO = "tesorero@test.es";
    private static final String CABILDO_GENERAL = "e3000000-0000-4000-8000-000000000001";
    private static final String ACTA_HISTORICA = "e4000000-0000-4000-8000-000000000001";

    @Test
    @DisplayName("Crear un borrador guarda cabecera, asistentes y orden del día")
    void crearBorrador() throws Exception {
        crear("Cabildo de cuentas", "Aprobación de cuentas", "Se presentan las cuentas.", "Se aprueban por unanimidad.")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.estado").value("BORRADOR"))
                .andExpect(jsonPath("$.numero").doesNotExist())
                .andExpect(jsonPath("$.tipoCabildo").value("Cabildo General"))
                .andExpect(jsonPath("$.asistentes.length()").value(2))
                .andExpect(jsonPath("$.asistentes[0].cargo").value("Hermano Mayor"))
                .andExpect(jsonPath("$.puntos[0].acuerdo").value("Se aprueban por unanimidad."));
    }

    @Test
    @DisplayName("El buscador encuentra sin tildes y devuelve el fragmento con la coincidencia resaltada")
    void buscadorSinTildes() throws Exception {
        crear("Cabildo de patrimonio", "Patrimonio", "El prioste informa del estado de la candelería.",
                "Se aprueba la restauración de la candelería del paso de palio.").andExpect(status().isCreated());

        mvc.perform(get(BASE + "/actas").param("texto", "restauracion candeleria").with(user(SECRETARIO)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].titulo").value("Cabildo de patrimonio"))
                .andExpect(jsonPath("$[0].fragmento", containsString("«restauración»")))
                .andExpect(jsonPath("$[0].fragmento", containsString("«candelería»")));
    }

    @Test
    @DisplayName("Cerrar la redacción asigna número y bloquea la edición; reabrir la permite de nuevo")
    void cerrarYReabrir() throws Exception {
        String acta = idDe(crear("Cabildo para cerrar", "Único punto", null, "Acuerdo de prueba."));

        mvc.perform(post(BASE + "/actas/" + acta + "/cerrar").with(user(SECRETARIO)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("PENDIENTE_FIRMA"))
                .andExpect(jsonPath("$.numero", matchesPattern("2026/\\d{3}")));

        int version = versionDe(acta);
        modificar(acta, version)
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.detail", containsString("Reábrala")));

        mvc.perform(post(BASE + "/actas/" + acta + "/reabrir").with(user(SECRETARIO)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("BORRADOR"));

        modificar(acta, versionDe(acta)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("No se puede cerrar un acta sin puntos en el orden del día (422)")
    void cerrarSinPuntos() throws Exception {
        String acta = idDe(mvc.perform(post(BASE + "/actas").with(user(SECRETARIO)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"tipoCabildoId": "%s", "titulo": "Sin puntos", "fecha": "2026-01-10", "puntos": []}
                        """.formatted(CABILDO_GENERAL))));

        mvc.perform(post(BASE + "/actas/" + acta + "/cerrar").with(user(SECRETARIO)).with(csrf()))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.detail", containsString("orden del día")));
    }

    @Test
    @DisplayName("Un borrador se puede eliminar; un acta cerrada, no")
    void eliminar() throws Exception {
        String borrador = idDe(crear("Borrador a eliminar", "Punto", null, null));
        mvc.perform(delete(BASE + "/actas/" + borrador).with(user(SECRETARIO)).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(get(BASE + "/actas/" + borrador).with(user(SECRETARIO)))
                .andExpect(status().isNotFound());

        String cerrada = idDe(crear("Acta cerrada", "Punto", null, null));
        mvc.perform(post(BASE + "/actas/" + cerrada + "/cerrar").with(user(SECRETARIO)).with(csrf()))
                .andExpect(status().isOk());
        mvc.perform(delete(BASE + "/actas/" + cerrada).with(user(SECRETARIO)).with(csrf()))
                .andExpect(status().is(422));
    }

    @Test
    @DisplayName("Tesorería solo ve actas firmadas o históricas: un borrador para ella no existe (404)")
    void tesoreriaSoloVeDefinitivas() throws Exception {
        String borrador = idDe(crear("Borrador reservado", "Punto reservado", null, null));

        mvc.perform(get(BASE + "/actas/" + borrador).with(user(TESORERO)))
                .andExpect(status().isNotFound());
        mvc.perform(get(BASE + "/actas/" + ACTA_HISTORICA).with(user(TESORERO)))
                .andExpect(status().isOk());
        mvc.perform(get(BASE + "/actas").with(user(TESORERO)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].estado", not(hasItem("BORRADOR"))))
                .andExpect(jsonPath("$[*].id", hasItem(ACTA_HISTORICA)));
    }

    @Test
    @DisplayName("Solo Secretaría redacta actas: Tesorería recibe 403")
    void tesoreriaNoRedacta() throws Exception {
        mvc.perform(post(BASE + "/actas").with(user(TESORERO)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tipoCabildoId": "%s", "fecha": "2026-01-10"}
                                """.formatted(CABILDO_GENERAL)))
                .andExpect(status().isForbidden());
    }

    // ---- Utilidades ----

    private ResultActions crear(String titulo, String punto, String desarrollo, String acuerdo) throws Exception {
        return mvc.perform(post(BASE + "/actas").with(user(SECRETARIO)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {
                          "tipoCabildoId": "%s",
                          "titulo": "%s",
                          "fecha": "2026-01-10",
                          "horaInicio": "20:00",
                          "lugar": "Casa Hermandad",
                          "convocatoria": "SEGUNDA",
                          "asistentes": [
                            {"nombre": "Ana Antiguo", "cargo": "Hermano Mayor"},
                            {"nombre": "Bruno Bravo", "cargo": "Secretario"}
                          ],
                          "puntos": [{"titulo": "%s", "desarrollo": %s, "acuerdo": %s}]
                        }
                        """.formatted(CABILDO_GENERAL, titulo, punto, json(desarrollo), json(acuerdo))));
    }

    private ResultActions modificar(String acta, int version) throws Exception {
        return mvc.perform(put(BASE + "/actas/" + acta).with(user(SECRETARIO)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"tipoCabildoId": "%s", "titulo": "Modificada", "fecha": "2026-01-10",
                         "puntos": [{"titulo": "Punto modificado"}], "version": %d}
                        """.formatted(CABILDO_GENERAL, version)));
    }

    private static String json(String valor) {
        return valor == null ? "null" : "\"" + valor + "\"";
    }

    private static String idDe(ResultActions resultado) throws Exception {
        return JsonPath.read(resultado.andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8), "$.id");
    }

    private int versionDe(String acta) throws Exception {
        return JsonPath.read(mvc.perform(get(BASE + "/actas/" + acta).with(user(SECRETARIO)))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8), "$.version");
    }
}
