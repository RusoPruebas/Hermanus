package es.hermanus.censo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;

import es.hermanus.PruebaIntegracion;

/**
 * Ficha del hermano: datos cifrados, DNI enmascarado, auditoría y edición
 * concurrente. Hermandad "test-escritura" (db/testdata). Cada test prepara sus
 * propios datos: no dependen del orden de ejecución.
 */
@DisplayName("Ficha del hermano: cifrado, auditoría y edición")
class FichaHermanoTest extends PruebaIntegracion {

    private static final String CENSO = "/api/h/test-escritura/hermanos";
    private static final String SECRETARIO = "secretario@test.es";
    private static final String TESORERO = "tesorero@test.es";

    private static final String BRUNO = "e1000000-0000-4000-8000-00000000000b";
    private static final String CELIA = "e1000000-0000-4000-8000-00000000000c";

    @Test
    @DisplayName("Guardar la ficha: se normaliza, se devuelve el DNI enmascarado y el contacto")
    void guardarYConsultar() throws Exception {
        guardar(BRUNO, "12.345.678-z", versionActual(BRUNO))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dniEnmascarado").value("••••••78Z"))
                .andExpect(jsonPath("$.telefonoMovil").value("600112233"))
                .andExpect(jsonPath("$.email").value("bruno@ejemplo.es"))
                .andExpect(jsonPath("$.direccion.localidad").value("Villaejemplo"));

        mvc.perform(get(CENSO + "/" + BRUNO).with(user(SECRETARIO)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dniEnmascarado").value("••••••78Z"))
                .andExpect(jsonPath("$.direccion.calle").value("C/ Ejemplo, 1"));
    }

    @Test
    @DisplayName("En la base de datos el DNI y el contacto están cifrados de verdad")
    void datosCifradosEnBaseDeDatos() throws Exception {
        guardar(BRUNO, "12345678Z", versionActual(BRUNO)).andExpect(status().isOk());

        try (Connection bd = conexionAdministrador();
             PreparedStatement consulta = bd.prepareStatement(
                     "SELECT dni_cifrado, email_cifrado, telefono_movil_cifrado FROM hermano WHERE id = ?")) {
            consulta.setObject(1, UUID.fromString(BRUNO));
            try (ResultSet fila = consulta.executeQuery()) {
                assertThat(fila.next()).isTrue();
                assertThat(comoTexto(fila.getBytes("dni_cifrado"))).doesNotContain("12345678");
                assertThat(comoTexto(fila.getBytes("email_cifrado"))).doesNotContain("bruno");
                assertThat(comoTexto(fila.getBytes("telefono_movil_cifrado"))).doesNotContain("600112233");
            }
        }
    }

    @Test
    @DisplayName("Ver el DNI completo queda registrado en la auditoría")
    void verDniQuedaAuditado() throws Exception {
        guardar(BRUNO, "12345678Z", versionActual(BRUNO)).andExpect(status().isOk());

        mvc.perform(get(CENSO + "/" + BRUNO + "/dni").with(user(SECRETARIO)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dni").value("12345678Z"));

        try (Connection bd = conexionAdministrador();
             PreparedStatement consulta = bd.prepareStatement("""
                     SELECT count(*) FROM registro_auditoria
                     WHERE entidad_id = ? AND accion = 'CONSULTA' AND detalle @> '{"campos": ["dni"]}'
                     """)) {
            consulta.setObject(1, UUID.fromString(BRUNO));
            try (ResultSet fila = consulta.executeQuery()) {
                fila.next();
                assertThat(fila.getInt(1)).isPositive();
            }
        }
    }

    @Test
    @DisplayName("El tesorero ve la ficha con el DNI enmascarado, pero no el DNI completo (403)")
    void tesoreroNoVeElDniCompleto() throws Exception {
        mvc.perform(get(CENSO + "/" + BRUNO).with(user(TESORERO)))
                .andExpect(status().isOk());
        mvc.perform(get(CENSO + "/" + BRUNO + "/dni").with(user(TESORERO)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Un DNI con la letra mal se rechaza (422)")
    void dniInvalido() throws Exception {
        guardar(CELIA, "12345678A", versionActual(CELIA))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.detail", containsString("DNI")));
    }

    @Test
    @DisplayName("Dos hermanos no pueden tener el mismo DNI (422)")
    void dniDuplicado() throws Exception {
        guardar(BRUNO, "87654321X", versionActual(BRUNO)).andExpect(status().isOk());
        guardar(CELIA, "87654321X", versionActual(CELIA))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.detail").value("Ya hay otro hermano con ese DNI en el censo."));
    }

    @Test
    @DisplayName("Si dos personas editan a la vez, la segunda recibe un 409 en vez de pisar los cambios")
    void edicionSimultanea() throws Exception {
        int versionAlAbrir = versionActual(CELIA);
        guardar(CELIA, null, versionAlAbrir).andExpect(status().isOk());
        guardar(CELIA, null, versionAlAbrir).andExpect(status().isConflict());
    }

    // ---- Utilidades ----

    private int versionActual(String id) throws Exception {
        String json = mvc.perform(get(CENSO + "/" + id).with(user(SECRETARIO)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return JsonPath.read(json, "$.version");
    }

    private ResultActions guardar(String id, String dni, int version) throws Exception {
        String nombre = id.equals(BRUNO) ? "Bruno" : "Celia";
        String apellido = id.equals(BRUNO) ? "Bravo" : "Cruz";
        String dniJson = dni == null ? "null" : "\"" + dni + "\"";
        return mvc.perform(put(CENSO + "/" + id).with(user(SECRETARIO)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {
                          "nombre": "%s",
                          "apellido1": "%s",
                          "dni": %s,
                          "telefonoMovil": "600 11 22 33",
                          "email": "bruno@ejemplo.es",
                          "direccion": {"calle": "C/ Ejemplo, 1", "codigoPostal": "00000",
                                        "localidad": "Villaejemplo", "provincia": "Provincia"},
                          "version": %d
                        }
                        """.formatted(nombre, apellido, dniJson, version)));
    }

    private static String comoTexto(byte[] datos) {
        return datos == null ? "" : new String(datos, StandardCharsets.ISO_8859_1);
    }
}
