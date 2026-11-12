package es.hermanus;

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

    private static final GenericContainer<?> POSTGRES =
            new GenericContainer<>(DockerImageName.parse("postgres:17-alpine"))
                    .withEnv("POSTGRES_PASSWORD", "postgres_test")
                    .withCopyFileToContainer(
                            MountableFile.forHostPath("../infra/postgres/init.sql"),
                            "/docker-entrypoint-initdb.d/01-init.sql")
                    .withExposedPorts(5432)
                    // PostgreSQL avisa dos veces: una al ejecutar el init y otra ya listo.
                    .waitingFor(Wait.forLogMessage(".*database system is ready to accept connections.*\\s", 2)
                            .withStartupTimeout(Duration.ofSeconds(90)));

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void conexionBaseDeDatos(DynamicPropertyRegistry propiedades) {
        String url = "jdbc:postgresql://" + POSTGRES.getHost() + ":"
                + POSTGRES.getMappedPort(5432) + "/hermanus";
        propiedades.add("spring.datasource.url", () -> url);
        propiedades.add("spring.datasource.username", () -> "app_runtime");
        propiedades.add("spring.datasource.password", () -> "runtime_dev");
        propiedades.add("spring.flyway.url", () -> url);
        propiedades.add("spring.flyway.user", () -> "app_migraciones");
        propiedades.add("spring.flyway.password", () -> "migraciones_dev");
    }

    @Autowired
    protected MockMvc mvc;
}
