package es.hermanus.cuotas;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;

import es.hermanus.PruebaIntegracion;

/**
 * Cobros sobre la hermandad "test-cuotas". Cada test crea su propia cuota y
 * emisión. Solo el test de morosos usa un vencimiento pasado; los demás vencen
 * en 2099 para no convertirse en deuda vencida con el paso del tiempo (si
 * vencieran en 2026, el test de morosos empezaría a fallar en enero).
 */
@DisplayName("Cobros: pagos, anulaciones y morosos")
class CobrosTest extends PruebaIntegracion {

    private static final String BASE = "/api/h/test-cuotas";
    private static final String TESORERO = "tesorero-cuotas@test.es";
    private static final String SECRETARIO = "secretario-cuotas@test.es";
    private static final String PEDRO = "f1000000-0000-4000-8000-000000000001";
    private static final String SARA = "f1000000-0000-4000-8000-000000000002";

    @Test
    @DisplayName("Cobrar un recibo pendiente: queda pagado con fecha y forma de pago")
    void cobrarRecibo() throws Exception {
        String recibo = reciboDe(PEDRO, emisionNueva("Cobro simple", "2099-12-31"));

        pagar(recibo, "BIZUM")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("PAGADO"))
                .andExpect(jsonPath("$.metodoPago").value("BIZUM"))
                .andExpect(jsonPath("$.fechaPago").value("2026-02-01"));
    }

    @Test
    @DisplayName("No se puede cobrar dos veces el mismo recibo (422)")
    void noSeCobraDosVeces() throws Exception {
        String recibo = reciboDe(PEDRO, emisionNueva("Cobro doble", "2099-12-31"));
        pagar(recibo, "EFECTIVO").andExpect(status().isOk());
        pagar(recibo, "EFECTIVO")
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.detail", containsString("ya está pagado")));
    }

    @Test
    @DisplayName("Deshacer un pago lo devuelve a pendiente, sin fecha ni forma de pago")
    void deshacerPago() throws Exception {
        String recibo = reciboDe(PEDRO, emisionNueva("Cobro deshecho", "2099-12-31"));
        pagar(recibo, "TRANSFERENCIA").andExpect(status().isOk());

        mvc.perform(post(BASE + "/recibos/" + recibo + "/deshacer-pago").with(user(TESORERO)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("PENDIENTE"))
                .andExpect(jsonPath("$.fechaPago").value(nullValue()))
                .andExpect(jsonPath("$.metodoPago").value(nullValue()));
    }

    @Test
    @DisplayName("Anular un recibo pendiente guarda el motivo; uno pagado no se puede anular sin deshacer el pago")
    void anular() throws Exception {
        String emision = emisionNueva("Anulaciones", "2099-12-31");
        String pendiente = reciboDe(PEDRO, emision);
        String pagado = reciboDe(SARA, emision);

        anularRecibo(pendiente)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("ANULADO"))
                .andExpect(jsonPath("$.motivoAnulacion").value("Emitido por error"));

        pagar(pagado, "EFECTIVO").andExpect(status().isOk());
        anularRecibo(pagado)
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.detail", containsString("deshaga primero el pago")));
    }

    @Test
    @DisplayName("Morosos: aparecen quienes tienen recibos vencidos sin pagar, y desaparecen al pagar")
    void morosos() throws Exception {
        String emision = emisionNueva("Vencida 2025", "2025-01-31");
        pagar(reciboDe(PEDRO, emision), "EFECTIVO").andExpect(status().isOk());

        mvc.perform(get(BASE + "/morosos").with(user(SECRETARIO)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].hermanoId", hasItem(SARA)))
                .andExpect(jsonPath("$[*].hermanoId", not(hasItem(PEDRO))))
                .andExpect(jsonPath("$[?(@.hermanoId == '" + SARA + "')].deuda").value(30.0));
    }

    @Test
    @DisplayName("El filtro por estado devuelve solo los recibos pendientes")
    void filtroPorEstado() throws Exception {
        String emision = emisionNueva("Filtro estado", "2099-12-31");
        pagar(reciboDe(PEDRO, emision), "EFECTIVO").andExpect(status().isOk());

        mvc.perform(get(BASE + "/emisiones/" + emision + "/recibos").param("estado", "pendiente").with(user(TESORERO)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].estado", not(hasItem("PAGADO"))))
                .andExpect(jsonPath("$[*].hermanoId", not(hasItem(PEDRO))));
    }

    @Test
    @DisplayName("Solo Tesorería registra cobros: Secretaría recibe 403")
    void secretariaNoCobra() throws Exception {
        String recibo = reciboDe(PEDRO, emisionNueva("Cobro prohibido", "2099-12-31"));
        mvc.perform(post(BASE + "/recibos/" + recibo + "/pago").with(user(SECRETARIO)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"metodo": "EFECTIVO"}
                                """))
                .andExpect(status().isForbidden());
    }

    // ---- Utilidades ----

    /** Crea una cuota anual y emite sus recibos. Devuelve el id de la emisión. */
    private String emisionNueva(String nombreCuota, String vencimiento) throws Exception {
        String cuota = JsonPath.read(mvc.perform(post(BASE + "/cuotas").with(user(TESORERO)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nombre": "%s", "importe": 30.00, "periodicidad": "ANUAL"}
                                """.formatted(nombreCuota)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8), "$.id");

        String anio = vencimiento.substring(0, 4);
        return JsonPath.read(mvc.perform(post(BASE + "/emisiones").with(user(TESORERO)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"cuotaId": "%s", "periodo": "%s", "fechaEmision": "%s-01-01", "fechaVencimiento": "%s"}
                                """.formatted(cuota, anio, anio, vencimiento)))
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

    private ResultActions pagar(String reciboId, String metodo) throws Exception {
        return mvc.perform(post(BASE + "/recibos/" + reciboId + "/pago").with(user(TESORERO)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"metodo": "%s", "fecha": "2026-02-01"}
                        """.formatted(metodo)));
    }

    private ResultActions anularRecibo(String reciboId) throws Exception {
        return mvc.perform(post(BASE + "/recibos/" + reciboId + "/anulacion").with(user(TESORERO)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"motivo": "Emitido por error"}
                        """));
    }
}
