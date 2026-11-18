package es.hermanus.censo.importacion;

import java.nio.ByteBuffer;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Acceso a las tablas de staging (importacion / importacion_fila) y consultas
 * de apoyo sobre el censo. SQL directo: son inserciones masivas y lecturas
 * sencillas, donde JPA no aporta nada.
 */
@Component
public class ImportacionSql {

    public record Cabecera(UUID id, String formato, String estado, String nombreFichero,
                           int total, int validas, int avisos, int errores,
                           OffsetDateTime creadoEn, OffsetDateTime caducaEn, OffsetDateTime confirmadaEn) {
    }

    public record FilaGuardada(int numFila, String resultado, byte[] datosCifrados) {
    }

    public record IncidenciaGuardada(int numFila, String campo, String nivel, String mensaje) {
    }

    private static final String CABECERA = """
            SELECT id, formato, estado, nombre_fichero,
                   (resumen->>'total')::int AS total, (resumen->>'validas')::int AS validas,
                   (resumen->>'avisos')::int AS avisos, (resumen->>'errores')::int AS errores,
                   creado_en, caduca_en, confirmada_en
            FROM importacion WHERE id = :id AND tipo = 'CENSO'
            """;

    /** Clave para detectar posibles duplicados sin DNI: nombre completo (sin tildes) + nacimiento. */
    public record ClavePersona(String nombreCompleto, LocalDate nacimiento) {

        public static ClavePersona de(String nombre, String apellido1, String apellido2, LocalDate nacimiento) {
            String completo = String.join(" ", nombre, apellido1, apellido2 == null ? "" : apellido2).strip();
            String sinTildes = Normalizer.normalize(completo, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
            return new ClavePersona(sinTildes.toLowerCase(Locale.ROOT).replaceAll("\\s+", " "), nacimiento);
        }
    }

    private final JdbcClient jdbc;

    public ImportacionSql(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public UUID crear(UUID hermandad, String formato, String nombreFichero, String mapeoJson,
                      int total, int validas, int avisos, int errores, String emailUsuario) {
        return jdbc.sql("""
                        INSERT INTO importacion (hermandad_id, tipo, formato, nombre_fichero, mapeo, resumen, creado_por)
                        VALUES (:hermandad, 'CENSO', :formato, :nombre, CAST(:mapeo AS jsonb),
                                jsonb_build_object('total', :total, 'validas', :validas,
                                                   'avisos', :avisos, 'errores', :errores),
                                (SELECT id FROM usuario WHERE lower(email) = lower(:email)))
                        RETURNING id
                        """)
                .param("hermandad", hermandad)
                .param("formato", formato)
                .param("nombre", nombreFichero)
                .param("mapeo", mapeoJson)
                .param("total", total)
                .param("validas", validas)
                .param("avisos", avisos)
                .param("errores", errores)
                .param("email", emailUsuario)
                .query(UUID.class)
                .single();
    }

    public void insertarFila(UUID hermandad, UUID importacion, int numFila, byte[] datosCifrados,
                             String resultado, String incidenciasJson) {
        jdbc.sql("""
                        INSERT INTO importacion_fila (importacion_id, hermandad_id, num_fila, datos_cifrados,
                                                      resultado, incidencias)
                        VALUES (:importacion, :hermandad, :fila, :datos, :resultado, CAST(:incidencias AS jsonb))
                        """)
                .param("importacion", importacion)
                .param("hermandad", hermandad)
                .param("fila", numFila)
                .param("datos", datosCifrados)
                .param("resultado", resultado)
                .param("incidencias", incidenciasJson)
                .update();
    }

    /** Solo importaciones de censo; el RLS ya limita a la hermandad activa. */
    public Optional<Cabecera> cabecera(UUID id) {
        return jdbc.sql(CABECERA).param("id", id).query(Cabecera.class).optional();
    }

    /** Bloquea la importación: dos "confirmar" simultáneos no pueden crear los hermanos dos veces. */
    public Optional<Cabecera> cabeceraParaActualizar(UUID id) {
        return jdbc.sql(CABECERA + " FOR UPDATE").param("id", id).query(Cabecera.class).optional();
    }

    public List<FilaGuardada> filas(UUID importacion, Set<String> resultados) {
        return jdbc.sql("""
                        SELECT num_fila, resultado, datos_cifrados
                        FROM importacion_fila
                        WHERE importacion_id = :importacion AND resultado IN (:resultados)
                        ORDER BY num_fila
                        """)
                .param("importacion", importacion)
                .param("resultados", resultados)
                .query(FilaGuardada.class)
                .list();
    }

    public List<IncidenciaGuardada> incidencias(UUID importacion) {
        return jdbc.sql("""
                        SELECT f.num_fila, i.campo, i.nivel, i.mensaje
                        FROM importacion_fila f,
                             jsonb_to_recordset(f.incidencias) AS i(campo text, nivel text, mensaje text)
                        WHERE f.importacion_id = :importacion
                        ORDER BY f.num_fila
                        """)
                .param("importacion", importacion)
                .query(IncidenciaGuardada.class)
                .list();
    }

    public void finalizar(UUID importacion, String estado) {
        // Minimización: al cerrar la importación ya no hace falta la copia de los datos.
        jdbc.sql("DELETE FROM importacion_fila WHERE importacion_id = :id").param("id", importacion).update();
        jdbc.sql("""
                        UPDATE importacion
                        SET estado = :estado,
                            confirmada_en = CASE WHEN :estado = 'CONFIRMADA' THEN now() END
                        WHERE id = :id
                        """)
                .param("id", importacion)
                .param("estado", estado)
                .update();
    }

    // ---- Consultas sobre el censo actual ----

    public long hermanosEnCenso() {
        return jdbc.sql("SELECT count(*) FROM hermano").query(Long.class).single();
    }

    public Set<ByteBuffer> indicesDni() {
        Set<ByteBuffer> indices = new HashSet<>();
        jdbc.sql("SELECT dni_hash FROM hermano WHERE dni_hash IS NOT NULL")
                .query((rs, n) -> ByteBuffer.wrap(rs.getBytes(1)))
                .list()
                .forEach(indices::add);
        return indices;
    }

    public Set<ClavePersona> personasConNacimiento() {
        return new HashSet<>(jdbc.sql("""
                        SELECT nombre, apellido1, apellido2, fecha_nacimiento
                        FROM hermano WHERE fecha_nacimiento IS NOT NULL
                        """)
                .query((rs, n) -> ClavePersona.de(rs.getString(1), rs.getString(2), rs.getString(3),
                        rs.getObject(4, LocalDate.class)))
                .list());
    }
}
