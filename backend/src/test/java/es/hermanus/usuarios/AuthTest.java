package es.hermanus.usuarios;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MvcResult;

import es.hermanus.PruebaIntegracion;

@DisplayName("Login: sesión, CSRF y credenciales")
class AuthTest extends PruebaIntegracion {

    private static final String LOGIN = "/api/auth/login";

    private static String credenciales(String email, String password) {
        return """
                {"email": "%s", "password": "%s"}
                """.formatted(email, password);
    }

    @Test
    @DisplayName("Login correcto: devuelve el usuario y sus hermandades, y la sesión queda abierta")
    void loginCorrectoAbreSesion() throws Exception {
        MvcResult resultado = mvc.perform(post(LOGIN).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(credenciales("secretario@demo.es", "Hermanus2026!")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("secretario@demo.es"))
                .andExpect(jsonPath("$.hermandades.length()").value(1))
                .andExpect(jsonPath("$.hermandades[0].slug").value("demo-ejemplo"))
                .andExpect(jsonPath("$.hermandades[0].rol").value("SECRETARIO"))
                .andReturn();

        MockHttpSession sesion = (MockHttpSession) resultado.getRequest().getSession(false);

        mvc.perform(get("/api/auth/yo").session(sesion))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("secretario@demo.es"));
    }

    @Test
    @DisplayName("El email no distingue mayúsculas")
    void emailSinDistinguirMayusculas() throws Exception {
        mvc.perform(post(LOGIN).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(credenciales("Secretario@Demo.ES", "Hermanus2026!")))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Contraseña incorrecta: 401")
    void passwordIncorrecta() throws Exception {
        mvc.perform(post(LOGIN).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(credenciales("secretario@demo.es", "otra-cosa")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Usuario inexistente: el mismo 401 (no se revela qué emails existen)")
    void usuarioInexistente() throws Exception {
        mvc.perform(post(LOGIN).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(credenciales("nadie@demo.es", "Hermanus2026!")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Sin token CSRF el login se rechaza (403)")
    void loginSinCsrf() throws Exception {
        mvc.perform(post(LOGIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(credenciales("secretario@demo.es", "Hermanus2026!")))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Sin sesión, /api/auth/yo responde 401")
    void yoSinSesion() throws Exception {
        mvc.perform(get("/api/auth/yo"))
                .andExpect(status().isUnauthorized());
    }
}
