package es.hermanus.actas.persistencia;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Metadatos de los ficheros de las actas (tabla documento). El contenido está en AlmacenamientoFicheros. */
@Component
public class DocumentosSql {

    public record Documento(UUID id, String nombreOriginal, String mime, long tamanoBytes, byte[] sha256,
                            String storageKey, OffsetDateTime subidoEn) {
    }

    private final JdbcClient jdbc;

    public DocumentosSql(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void registrar(UUID hermandad, UUID acta, String tipo, String nombreOriginal, String mime,
                          long tamano, byte[] sha256, String storageKey, String emailUsuario) {
        jdbc.sql("""
                        INSERT INTO documento (hermandad_id, acta_id, tipo, nombre_original, mime, tamano_bytes,
                                               sha256, storage_key, subido_por)
                        VALUES (:hermandad, :acta, :tipo, :nombre, :mime, :tamano, :sha256, :clave,
                                (SELECT id FROM usuario WHERE lower(email) = lower(:email)))
                        """)
                .param("hermandad", hermandad)
                .param("acta", acta)
                .param("tipo", tipo)
                .param("nombre", nombreOriginal)
                .param("mime", mime)
                .param("tamano", tamano)
                .param("sha256", sha256)
                .param("clave", storageKey)
                .param("email", emailUsuario)
                .update();
    }

    public Optional<Documento> delActa(UUID acta, String tipo) {
        return jdbc.sql("""
                        SELECT id, nombre_original, mime, tamano_bytes, sha256, storage_key, subido_en
                        FROM documento WHERE acta_id = :acta AND tipo = :tipo
                        """)
                .param("acta", acta)
                .param("tipo", tipo)
                .query(Documento.class)
                .optional();
    }
}
