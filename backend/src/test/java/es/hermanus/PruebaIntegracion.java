package es.hermanus;

import java.sql.Connection;
import java.sql.DriverManager;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Duration;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

/**
 * Base de los tests de integración: la aplicación completa contra un
 * PostgreSQL REAL en Docker (Testcontainers).
 *
 * <p>Decisión importante: NO usamos @ServiceConnection. Con él, Spring se
 * conectaría como superusuario de PostgreSQL, que se salta Row-Level Security,
 * y los tests de aislamiento pasarían sin probar nada. Aquí el contenedor
 * ejecuta el MISMO infra/postgres/init.sql que el docker-compose y la app usa
 * los MISMOS usuarios que en producción: app_migraciones y app_runtime.
 *
 * <p>Un único contenedor para todos los tests (patrón "singleton container"):
 * se arranca una vez y Spring reutiliza el contexto entre clases de test.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class PruebaIntegracion {

    private static final String PASSWORD_ADMIN = "postgres_test";

    private static final GenericContainer<?> POSTGRES =
            new GenericContainer<>(DockerImageName.parse("postgres:17-alpine"))
                    .withEnv("POSTGRES_PASSWORD", PASSWORD_ADMIN)
                    .withCopyFileToContainer(
                            MountableFile.forHostPath("../infra/postgres/init.sql"),
                            "/docker-entrypoint-initdb.d/01-init.sql")
                    .withExposedPorts(5432)
                    // PostgreSQL avisa dos veces: una al ejecutar el init y otra ya listo.
                    .waitingFor(Wait.forLogMessage(".*database system is ready to accept connections.*\\s", 2)
                            .withStartupTimeout(Duration.ofSeconds(90)));

    /** Directorio temporal para los ficheros (actas firmadas...) durante los tests. */
    protected static final Path DIRECTORIO_FICHEROS = directorioTemporal();

    static {
        POSTGRES.start();
    }

    private static Path directorioTemporal() {
        try {
            return Files.createTempDirectory("hermanus-ficheros-test");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String urlJdbc() {
        return "jdbc:postgresql://" + POSTGRES.getHost() + ":" + POSTGRES.getMappedPort(5432) + "/hermanus";
    }

    @DynamicPropertySource
    static void conexionBaseDeDatos(DynamicPropertyRegistry propiedades) {
        propiedades.add("spring.datasource.url", PruebaIntegracion::urlJdbc);
        propiedades.add("spring.datasource.username", () -> "app_runtime");
        propiedades.add("spring.datasource.password", () -> "runtime_dev");
        propiedades.add("spring.flyway.url", PruebaIntegracion::urlJdbc);
        propiedades.add("spring.flyway.user", () -> "app_migraciones");
        propiedades.add("spring.flyway.password", () -> "migraciones_dev");
        propiedades.add("hermanus.almacenamiento.tipo", () -> "local");
        propiedades.add("hermanus.almacenamiento.directorio", DIRECTORIO_FICHEROS::toString);
    }

    /**
     * Conexión como administrador, SOLO para que los tests inspeccionen la base
     * de datos "por debajo" de la aplicación (p. ej. comprobar que un dato está
     * realmente cifrado). La aplicación nunca usa este usuario.
     */
    protected static Connection conexionAdministrador() throws SQLException {
        return DriverManager.getConnection(urlJdbc(), "postgres", PASSWORD_ADMIN);
    }

    @Autowired
    protected MockMvc mvc;
}
