package es.hermanus.censo;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import es.hermanus.PruebaIntegracion;

/**
 * Lo más crítico de Hermanus: cada hermandad ve SOLO sus datos y cada rol
 * solo lo que le corresponde. Usa los datos ficticios de db/demo.
 */
@DisplayName("Censo: aislamiento entre hermandades, permisos y numeración")
class CensoAislamientoTest extends PruebaIntegracion {

    private static final String CENSO_EJEMPLO = "/api/h/demo-ejemplo/hermanos";
    private static final String CENSO_PRUEBA = "/api/h/demo-prueba/hermanos";

    @Test
    @DisplayName("La secretaria ve el censo de su hermandad con el número de hermano calculado")
    void secretariaVeSuCensoNumerado() throws Exception {
        mvc.perform(get(CENSO_EJEMPLO).with(user("secretario@demo.es")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(12))
                // Carmen y Antonio tienen la MISMA fecha de alta: desempata el nº de registro.
                .andExpect(jsonPath("$[0].nombreCompleto").value("Serrano Molina, Carmen"))
                .andExpect(jsonPath("$[0].numeroHermano").value(1))
                .andExpect(jsonPath("$[1].nombreCompleto").value("Delgado Ruiz, Antonio"))
                .andExpect(jsonPath("$[1].numeroHermano").value(2))
                // 10 activos numerados del 1 al 10, sin huecos pese a las bajas.
                .andExpect(jsonPath("$[9].numeroHermano").value(10))
                // Las bajas van al final y sin número.
                .andExpect(jsonPath("$[10].estado").value("BAJA"))
                .andExpect(jsonPath("$[10].numeroHermano").value(nullValue()))
                .andExpect(jsonPath("$[11].estado").value("BAJA"));
    }

    @Test
    @DisplayName("Cada hermandad ve solo a sus hermanos")
    void cadaHermandadVeSoloLosSuyos() throws Exception {
        mvc.perform(get(CENSO_PRUEBA).with(user("hermanomayor@demo.es")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[*].nombreCompleto", not(hasItem("Serrano Molina, Carmen"))));
    }

    @Test
    @DisplayName("Un usuario no puede entrar en una hermandad a la que no pertenece (404, no revela si existe)")
    void noSeAccedeAOtraHermandad() throws Exception {
        mvc.perform(get(CENSO_PRUEBA).with(user("secretario@demo.es")))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("Una hermandad inexistente responde igual que una ajena: 404")
    void hermandadInexistente() throws Exception {
        mvc.perform(get("/api/h/no-existe/hermanos").with(user("secretario@demo.es")))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("El rol JUNTA no tiene acceso al censo (403)")
    void rolJuntaNoVeElCenso() throws Exception {
        // El tesorero de demo-ejemplo es vocal (JUNTA) en demo-prueba.
        mvc.perform(get(CENSO_PRUEBA).with(user("tesorero@demo.es")))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("El mismo usuario sí ve el censo donde es tesorero")
    void mismoUsuarioDistintoRolSegunHermandad() throws Exception {
        mvc.perform(get(CENSO_EJEMPLO).with(user("tesorero@demo.es")))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Sin sesión no se ve nada (401)")
    void sinSesion() throws Exception {
        mvc.perform(get(CENSO_EJEMPLO))
                .andExpect(status().isUnauthorized());
    }
}
