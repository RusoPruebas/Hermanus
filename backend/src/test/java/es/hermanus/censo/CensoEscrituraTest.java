package es.hermanus.censo;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import es.hermanus.PruebaIntegracion;

/**
 * Altas y bajas. Trabaja sobre la hermandad "test-escritura" (db/testdata),
 * así no altera los datos que comprueban los tests de lectura.
 * Los tests no dependen del orden en que se ejecuten.
 */
@DisplayName("Censo: altas, bajas y renumeración")
class CensoEscrituraTest extends PruebaIntegracion {

    private static final String CENSO = "/api/h/test-escritura/hermanos";
    private static final String SECRETARIO = "secretario@test.es";

    private static final String ANA = "e1000000-0000-4000-8000-00000000000a";   // alta 1970
    private static final String BRUNO = "e1000000-0000-4000-8000-00000000000b"; // alta 2000
    private static final String CELIA = "e1000000-0000-4000-8000-00000000000c"; // alta 2010
    private static final String ZOE = "e1000000-0000-4000-8000-00000000000f";   // alta 2015

    @Test
    @DisplayName("Alta: recibe el siguiente nº de registro, queda activo y con número de hermano")
    void altaDeHermano() throws Exception {
        mvc.perform(post(CENSO).with(user(SECRETARIO)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nombre": "Daniel", "apellido1": "Díaz", "apellido2": "Duro"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", containsString(CENSO + "/")))
                .andExpect(jsonPath("$.numeroRegistro").value(5))
                .andExpect(jsonPath("$.nombreCompleto").value("Díaz Duro, Daniel"))
                .andExpect(jsonPath("$.estado").value("ACTIVO"))
                .andExpect(jsonPath("$.numeroHermano").value(notNullValue()));
    }

    @Test
    @DisplayName("Baja: el hermano pierde su número y los posteriores suben un puesto")
    void bajaRenumera() throws Exception {
        mvc.perform(post(CENSO + "/" + ANA + "/baja").with(user(SECRETARIO)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"motivo": "FALLECIMIENTO", "fecha": "2025-06-01"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("BAJA"))
                .andExpect(jsonPath("$.numeroHermano").value(nullValue()));

        // Bruno era el nº 2 y pasa a ser el 1; Celia, del 3 al 2.
        mvc.perform(get(CENSO).with(user(SECRETARIO)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == '" + BRUNO + "')].numeroHermano").value(1))
                .andExpect(jsonPath("$[?(@.id == '" + CELIA + "')].numeroHermano").value(2));
    }

    @Test
    @DisplayName("No se puede dar de baja dos veces al mismo hermano (422)")
    void dobleBaja() throws Exception {
        String baja = """
                {"motivo": "VOLUNTARIA"}
                """;
        mvc.perform(post(CENSO + "/" + ZOE + "/baja").with(user(SECRETARIO)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(baja))
                .andExpect(status().isOk());

        mvc.perform(post(CENSO + "/" + ZOE + "/baja").with(user(SECRETARIO)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(baja))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.detail").value("Este hermano ya está dado de baja."));
    }

    @Test
    @DisplayName("La fecha de baja no puede ser anterior a la de alta (422) y no cambia nada")
    void bajaConFechaAnteriorAlAlta() throws Exception {
        mvc.perform(post(CENSO + "/" + CELIA + "/baja").with(user(SECRETARIO)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"motivo": "VOLUNTARIA", "fecha": "2005-01-01"}
                                """))
                .andExpect(status().is(422));

        mvc.perform(get(CENSO).with(user(SECRETARIO)))
                .andExpect(jsonPath("$[?(@.id == '" + CELIA + "')].estado").value("ACTIVO"));
    }

    @Test
    @DisplayName("Un alta sin nombre se rechaza por validación (400)")
    void altaSinNombre() throws Exception {
        mvc.perform(post(CENSO).with(user(SECRETARIO)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nombre": "", "apellido1": "Díaz"}
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("El tesorero no puede dar altas: solo Secretaría (403)")
    void tesoreroNoDaAltas() throws Exception {
        mvc.perform(post(CENSO).with(user("tesorero@test.es")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nombre": "Eva", "apellido1": "Estévez"}
                                """))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("No se puede dar de baja a un hermano de otra hermandad, ni sabiendo su id (404)")
    void bajaEnOtraHermandad() throws Exception {
        // La secretaria de demo-ejemplo usa SU hermandad en la URL, con el id de Bruno (de test-escritura).
        mvc.perform(post("/api/h/demo-ejemplo/hermanos/" + BRUNO + "/baja")
                        .with(user("secretario@demo.es")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"motivo": "VOLUNTARIA"}
                                """))
                .andExpect(status().isNotFound());
    }
}
