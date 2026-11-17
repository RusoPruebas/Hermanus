package es.hermanus.actas.persistencia;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Tipos de cabildo, contenido del acta (asistentes y puntos) y buscador.
 *
 * <p>El buscador usa la búsqueda a texto completo de PostgreSQL con la
 * configuración "es_unaccent" (español y sin tildes): "restauracion pasos"
 * encuentra "restauración del paso". No hace falta Elasticsearch para el
 * volumen de actas de una hermandad.
 */
@Component
public class ActasSql {

    public record TipoCabildo(UUID id, String nombre, boolean activo) {
    }

    public record Asistente(UUID hermanoId, String nombre, String cargo) {
    }

    public record Punto(String titulo, String desarrollo, String acuerdo) {
    }

    public record ResultadoBusqueda(UUID id, String numero, String titulo, LocalDate fecha, String tipo,
                                    String estado, String origen, String fragmento) {
    }

    private final JdbcClient jdbc;

    public ActasSql(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    // ---- Tipos de cabildo ----

    public List<TipoCabildo> tipos() {
        return jdbc.sql("SELECT id, nombre, activo FROM tipo_cabildo ORDER BY nombre")
                .query(TipoCabildo.class)
                .list();
    }

    public Optional<TipoCabildo> tipo(UUID id) {
        return jdbc.sql("SELECT id, nombre, activo FROM tipo_cabildo WHERE id = :id")
                .param("id", id)
                .query(TipoCabildo.class)
                .optional();
    }

    public boolean existeTipo(String nombre) {
        return jdbc.sql("SELECT count(*) > 0 FROM tipo_cabildo WHERE lower(nombre) = lower(:nombre)")
                .param("nombre", nombre)
                .query(Boolean.class)
                .single();
    }

    public UUID crearTipo(UUID hermandad, String nombre) {
        UUID id = UUID.randomUUID();
        jdbc.sql("INSERT INTO tipo_cabildo (id, hermandad_id, nombre) VALUES (:id, :hermandad, :nombre)")
                .param("id", id)
                .param("hermandad", hermandad)
                .param("nombre", nombre)
                .update();
        return id;
    }

    // ---- Contenido del acta ----

    /** Sustituye asistentes y puntos: un acta se edita como un documento entero. */
    public void guardarContenido(UUID hermandad, UUID acta, List<Asistente> asistentes, List<Punto> puntos) {
        jdbc.sql("DELETE FROM acta_asistente WHERE acta_id = :acta").param("acta", acta).update();
        jdbc.sql("DELETE FROM acta_punto WHERE acta_id = :acta").param("acta", acta).update();

        for (int i = 0; i < asistentes.size(); i++) {
            Asistente a = asistentes.get(i);
            jdbc.sql("""
                            INSERT INTO acta_asistente (hermandad_id, acta_id, hermano_id, nombre, cargo, orden)
                            VALUES (:hermandad, :acta, :hermano, :nombre, :cargo, :orden)
                            """)
                    .param("hermandad", hermandad)
                    .param("acta", acta)
                    .param("hermano", a.hermanoId())
                    .param("nombre", a.nombre().strip())
                    .param("cargo", vacioANulo(a.cargo()))
                    .param("orden", i + 1)
                    .update();
        }
        for (int i = 0; i < puntos.size(); i++) {
            Punto p = puntos.get(i);
            jdbc.sql("""
                            INSERT INTO acta_punto (hermandad_id, acta_id, orden, titulo, desarrollo, acuerdo)
                            VALUES (:hermandad, :acta, :orden, :titulo, :desarrollo, :acuerdo)
                            """)
                    .param("hermandad", hermandad)
                    .param("acta", acta)
                    .param("orden", i + 1)
                    .param("titulo", p.titulo().strip())
                    .param("desarrollo", vacioANulo(p.desarrollo()))
                    .param("acuerdo", vacioANulo(p.acuerdo()))
                    .update();
        }
    }

    public List<Asistente> asistentes(UUID acta) {
        return jdbc.sql("SELECT hermano_id, nombre, cargo FROM acta_asistente WHERE acta_id = :acta ORDER BY orden")
                .param("acta", acta)
                .query(Asistente.class)
                .list();
    }

    public List<Punto> puntos(UUID acta) {
        return jdbc.sql("SELECT titulo, desarrollo, acuerdo FROM acta_punto WHERE acta_id = :acta ORDER BY orden")
                .param("acta", acta)
                .query(Punto.class)
                .list();
    }

    public void borrar(UUID acta) {
        // acta_asistente y acta_punto se borran en cascada (ON DELETE CASCADE).
        jdbc.sql("DELETE FROM acta WHERE id = :acta").param("acta", acta).update();
    }

    // ---- Buscador ----

    /**
     * Busca por texto (opcional), tipo y rango de fechas. Con texto, ordena por
     * relevancia y devuelve el fragmento donde aparece, con la coincidencia
     * entre «comillas latinas» para que el frontend la resalte (sin HTML).
     */
    public List<ResultadoBusqueda> buscar(String texto, UUID tipo, LocalDate desde, LocalDate hasta,
                                          boolean soloDefinitivas) {
        return jdbc.sql("""
                        WITH consulta AS (
                            SELECT CASE WHEN CAST(:texto AS text) IS NULL THEN NULL
                                        ELSE websearch_to_tsquery('es_unaccent', CAST(:texto AS text)) END AS q
                        )
                        SELECT a.id, a.numero, a.titulo, a.fecha, t.nombre AS tipo, a.estado, a.origen,
                               CASE WHEN c.q IS NULL THEN left(a.texto_plano, 220)
                                    ELSE ts_headline('es_unaccent', a.texto_plano, c.q,
                                         'StartSel=«, StopSel=», MaxWords=30, MinWords=12, MaxFragments=2, FragmentDelimiter= … ')
                               END AS fragmento
                        FROM acta a
                        JOIN tipo_cabildo t ON t.hermandad_id = a.hermandad_id AND t.id = a.tipo_cabildo_id
                        CROSS JOIN consulta c
                        WHERE (c.q IS NULL OR a.busqueda @@ c.q)
                          AND (CAST(:tipo AS uuid) IS NULL OR a.tipo_cabildo_id = CAST(:tipo AS uuid))
                          AND (CAST(:desde AS date) IS NULL OR a.fecha >= CAST(:desde AS date))
                          AND (CAST(:hasta AS date) IS NULL OR a.fecha <= CAST(:hasta AS date))
                          AND (NOT :soloDefinitivas OR a.estado IN ('FIRMADA', 'HISTORICA'))
                        ORDER BY CASE WHEN c.q IS NULL THEN 0 ELSE ts_rank(a.busqueda, c.q) END DESC, a.fecha DESC
                        LIMIT 100
                        """)
                .param("texto", texto)
                .param("tipo", tipo)
                .param("desde", desde)
                .param("hasta", hasta)
                .param("soloDefinitivas", soloDefinitivas)
                .query(ResultadoBusqueda.class)
                .list();
    }

    private static String vacioANulo(String valor) {
        return valor == null || valor.isBlank() ? null : valor.strip();
    }
}
