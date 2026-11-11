package es.hermanus.comun.tenant;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;

import javax.sql.DataSource;

import org.springframework.jdbc.datasource.DelegatingDataSource;

/**
 * Envuelve el pool de conexiones: cada vez que la aplicación toma una conexión,
 * le dice a PostgreSQL qué hermandad está activa. Las políticas RLS leen ese
 * valor con current_hermandad().
 *
 * <p>Por qué es seguro con un pool: el valor se SOBRESCRIBE en cada préstamo
 * (con la hermandad actual o vacío si no hay ninguna). Una conexión nunca
 * arrastra la hermandad de la petición anterior. Vacío = NULL = no se ve nada.
 */
public class TenantAwareDataSource extends DelegatingDataSource {

    private static final String FIJAR_HERMANDAD =
            "SELECT set_config('app.hermandad_id', ?, false)";

    public TenantAwareDataSource(DataSource destino) {
        super(destino);
    }

    @Override
    public Connection getConnection() throws SQLException {
        return prepararConexion(super.getConnection());
    }

    @Override
    public Connection getConnection(String usuario, String password) throws SQLException {
        return prepararConexion(super.getConnection(usuario, password));
    }

    private Connection prepararConexion(Connection conexion) throws SQLException {
        String hermandadId = TenantContext.actual()
                .map(h -> h.id().toString())
                .orElse("");
        try (PreparedStatement sentencia = conexion.prepareStatement(FIJAR_HERMANDAD)) {
            sentencia.setString(1, hermandadId);
            sentencia.execute();
        } catch (SQLException e) {
            conexion.close();
            throw e;
        }
        return conexion;
    }
}
