package es.hermanus.comun.auditoria;

import java.util.List;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import es.hermanus.comun.tenant.TenantContext;

/**
 * Registro de accesos: quién consulta o modifica qué, cuándo y desde dónde.
 *
 * <p>Se guardan los NOMBRES de los campos, nunca sus valores: si no, el
 * registro sería otra copia del censo sin cifrar. La tabla es de solo
 * inserción para la aplicación (sin UPDATE ni DELETE).
 *
 * <p>Va en la misma transacción que la operación: si la operación falla, no
 * queda un apunte de algo que no ocurrió.
 */
@Component
public class Auditoria {

    public enum Accion { CONSULTA, CREACION, MODIFICACION, BAJA, DESCARGA, IMPORTACION }

    private static final String REGISTRAR = """
            INSERT INTO registro_auditoria (hermandad_id, usuario_id, accion, entidad, entidad_id, detalle, ip, user_agent)
            VALUES (:hermandad,
                    (SELECT id FROM usuario WHERE lower(email) = lower(:email)),
                    :accion, :entidad, :entidadId,
                    jsonb_build_object('campos', to_jsonb(string_to_array(:campos, ','))),
                    CAST(:ip AS inet), :agente)
            """;

    private final JdbcClient jdbc;

    public Auditoria(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void registrar(Accion accion, String entidad, UUID entidadId, List<String> campos) {
        Authentication usuario = SecurityContextHolder.getContext().getAuthentication();
        HttpServletRequest peticion = peticionActual();
        jdbc.sql(REGISTRAR)
                .param("hermandad", TenantContext.actual().map(h -> h.id()).orElse(null))
                .param("email", usuario == null ? null : usuario.getName())
                .param("accion", accion.name())
                .param("entidad", entidad)
                .param("entidadId", entidadId)
                .param("campos", String.join(",", campos))
                .param("ip", peticion == null ? null : peticion.getRemoteAddr())
                .param("agente", peticion == null ? null : peticion.getHeader("User-Agent"))
                .update();
    }

    private static HttpServletRequest peticionActual() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes atributos
                ? atributos.getRequest()
                : null;
    }
}
