package es.hermanus.censo.persistencia;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import es.hermanus.censo.dominio.MotivoBaja;

/** Historial de altas, bajas y readmisiones (tabla hermano_movimiento). */
@Component
public class MovimientosCenso {

    public record Movimiento(LocalDate fecha, String tipo, String motivo) {
    }

    private static final String REGISTRAR = """
            INSERT INTO hermano_movimiento (hermandad_id, hermano_id, tipo, fecha, motivo, observaciones, usuario_id)
            VALUES (:hermandad, :hermano, :tipo, :fecha, :motivo, :observaciones,
                    (SELECT id FROM usuario WHERE lower(email) = lower(:email)))
            """;

    private final JdbcClient jdbc;

    public MovimientosCenso(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void registrarAlta(UUID hermandad, UUID hermano, LocalDate fecha, String emailUsuario) {
        registrar(hermandad, hermano, "ALTA", fecha, null, null, emailUsuario);
    }

    public void registrarBaja(UUID hermandad, UUID hermano, LocalDate fecha, MotivoBaja motivo,
                              String observaciones, String emailUsuario) {
        registrar(hermandad, hermano, "BAJA", fecha, motivo.name(), observaciones, emailUsuario);
    }

    public List<Movimiento> listar(UUID hermano) {
        return jdbc.sql("""
                        SELECT fecha, tipo, motivo FROM hermano_movimiento
                        WHERE hermano_id = :hermano
                        ORDER BY fecha, creado_en
                        """)
                .param("hermano", hermano)
                .query(Movimiento.class)
                .list();
    }

    private void registrar(UUID hermandad, UUID hermano, String tipo, LocalDate fecha, String motivo,
                           String observaciones, String emailUsuario) {
        jdbc.sql(REGISTRAR)
                .param("hermandad", hermandad)
                .param("hermano", hermano)
                .param("tipo", tipo)
                .param("fecha", fecha)
                .param("motivo", motivo)
                .param("observaciones", observaciones)
                .param("email", emailUsuario)
                .update();
    }
}
