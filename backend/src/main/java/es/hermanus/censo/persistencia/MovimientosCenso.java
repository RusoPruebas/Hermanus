package es.hermanus.censo.persistencia;

import java.time.LocalDate;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import es.hermanus.censo.dominio.MotivoBaja;

/** Historial de altas, bajas y readmisiones (tabla hermano_movimiento). */
@Component
public class MovimientosCenso {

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
