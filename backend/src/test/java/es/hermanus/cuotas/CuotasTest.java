package es.hermanus.cuotas;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;

import es.hermanus.PruebaIntegracion;

/**
 * Cuotas y emisión de recibos, sobre la hermandad "test-cuotas" (db/testdata).
 * Cada test crea su propia cuota: no dependen del orden de ejecución.
 */
@DisplayName("Cuotas: definición, emisión de recibos y numeración")
class CuotasTest extends PruebaIntegracion {

    private static final String BASE = "/api/h/test-cuotas";
    private static final String TESORERO = "tesorero-cuotas@test.es";
    private static final String SECRETARIO = "secretario-cuotas@test.es";
    private static final String HERMANA_DE_BAJA = "f1000000-0000-4000-8000-000000000004";

    @Test
    @DisplayName("Emitir genera un recibo por hermano activo, con numeración consecutiva y sin las bajas")
    void emitirGeneraUnReciboPorActivo() throws Exception {
        String cuota = crearCuota("Anual consecutiva", "ANUAL");
        int activos = contarActivos();

        String emision = emitir(cuota, "2026")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.recibosGenerados").value(activos))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        UUID emisionId = UUID.fromString(JsonPath.read(emision, "$.emisionId"));

        List<Integer> numeros = numerosDeRecibo(emisionId);
        assertThat(numeros).hasSize(activos);
        for (int i = 1; i < numeros.size(); i++) {
            assertThat(numeros.get(i)).as("numeración sin huecos").isEqualTo(numeros.get(i - 1) + 1);
        }
        assertThat(tieneRecibo(emisionId, HERMANA_DE_BAJA)).as("las bajas no reciben recibo").isFalse();
    }

    @Test
    @DisplayName("No se puede emitir dos veces el mismo periodo (422)")
    void noSeEmiteDosVeces() throws Exception {
        String cuota = crearCuota("Anual duplicada", "ANUAL");
        emitir(cuota, "2026").andExpect(status().isCreated());
        emitir(cuota, "2026")
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.detail", containsString("ya se emitieron")));
    }

    @Test
    @DisplayName("El periodo debe corresponder a la periodicidad de la cuota (422)")
    void periodoIncompatible() throws Exception {
        String cuota = crearCuota("Anual mal periodo", "ANUAL");
        emitir(cuota, "2026-S1")
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.detail", containsString("Ejemplo válido: 2026")));
    }

    @Test
    @DisplayName("Regenerar crea solo los recibos de las altas posteriores, y una segunda vez no crea ninguno")
    void regenerarSoloCreaLosQueFaltan() throws Exception {
        String cuota = crearCuota("Semestral regenerable", "SEMESTRAL");
        String emision = emitir(cuota, "2026-S2").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String emisionId = JsonPath.read(emision, "$.emisionId");

        // Alta de un hermano DESPUÉS de emitir.
        mvc.perform(post(BASE + "/hermanos").with(user(SECRETARIO)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nombre": "Nuevo", "apellido1": "Posterior"}
                                """))
                .andExpect(status().isCreated());

        mvc.perform(post(BASE + "/emisiones/" + emisionId + "/regenerar").with(user(TESORERO)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recibosGenerados").value(1));

        mvc.perform(post(BASE + "/emisiones/" + emisionId + "/regenerar").with(user(TESORERO)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recibosGenerados").value(0));
    }

    @Test
    @DisplayName("El resumen de emisiones muestra recibos emitidos y pendientes")
    void resumenDeEmisiones() throws Exception {
        String cuota = crearCuota("Trimestral resumen", "TRIMESTRAL");
        emitir(cuota, "2026-T4").andExpect(status().isCreated());

        mvc.perform(get(BASE + "/emisiones").with(user(SECRETARIO)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.cuota == 'Trimestral resumen')].periodo").value("2026-T4"))
                .andExpect(jsonPath("$[?(@.cuota == 'Trimestral resumen')].pendientes").value(contarActivos()));
    }

    @Test
    @DisplayName("Solo Tesorería crea cuotas: Secretaría recibe 403")
    void secretariaNoCreaCuotas() throws Exception {
        mvc.perform(post(BASE + "/cuotas").with(user(SECRETARIO)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nombre": "No permitida", "importe": 10, "periodicidad": "ANUAL"}
                                """))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Dos cuotas no pueden llamarse igual (422)")
    void nombreDeCuotaUnico() throws Exception {
        crearCuota("Nombre repetido", "ANUAL");
        mvc.perform(post(BASE + "/cuotas").with(user(TESORERO)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nombre": "nombre REPETIDO", "importe": 10, "periodicidad": "ANUAL"}
                                """))
                .andExpect(status().is(422));
    }

    // ---- Utilidades ----

    private String crearCuota(String nombre, String periodicidad) throws Exception {
        String json = mvc.perform(post(BASE + "/cuotas").with(user(TESORERO)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nombre": "%s", "importe": 30.00, "periodicidad": "%s"}
                                """.formatted(nombre, periodicidad)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return JsonPath.read(json, "$.id");
    }

    private ResultActions emitir(String cuotaId, String periodo) throws Exception {
        return mvc.perform(post(BASE + "/emisiones").with(user(TESORERO)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"cuotaId": "%s", "periodo": "%s", "fechaEmision": "2026-01-15", "fechaVencimiento": "2099-12-31"}
                        """.formatted(cuotaId, periodo)));
    }

    private int contarActivos() throws Exception {
        String json = mvc.perform(get(BASE + "/hermanos").with(user(SECRETARIO)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        List<?> activos = JsonPath.read(json, "$[?(@.estado == 'ACTIVO')]");
        return activos.size();
    }

    private static List<Integer> numerosDeRecibo(UUID emisionId) throws Exception {
        List<Integer> numeros = new ArrayList<>();
        try (Connection bd = conexionAdministrador();
             PreparedStatement consulta = bd.prepareStatement(
                     "SELECT numero FROM recibo WHERE emision_id = ? ORDER BY numero")) {
            consulta.setObject(1, emisionId);
            try (ResultSet fila = consulta.executeQuery()) {
                while (fila.next()) {
                    numeros.add(Integer.parseInt(fila.getString(1).split("/")[1]));
                }
            }
        }
        return numeros;
    }

    private static boolean tieneRecibo(UUID emisionId, String hermanoId) throws Exception {
        try (Connection bd = conexionAdministrador();
             PreparedStatement consulta = bd.prepareStatement(
                     "SELECT 1 FROM recibo WHERE emision_id = ? AND hermano_id = ?")) {
            consulta.setObject(1, emisionId);
            consulta.setObject(2, UUID.fromString(hermanoId));
            try (ResultSet fila = consulta.executeQuery()) {
                return fila.next();
            }
        }
    }
}
