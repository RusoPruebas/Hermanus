package es.hermanus.comun.ficheros;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Ficheros en un directorio del disco. Para desarrollo y tests (y válido para
 * un servidor propio con disco cifrado).
 */
@Component
@ConditionalOnProperty(name = "hermanus.almacenamiento.tipo", havingValue = "local", matchIfMissing = true)
public class AlmacenamientoLocal implements AlmacenamientoFicheros {

    private final Path raiz;

    public AlmacenamientoLocal(@Value("${hermanus.almacenamiento.directorio}") String directorio) {
        this.raiz = Path.of(directorio).toAbsolutePath().normalize();
        try {
            Files.createDirectories(raiz);
        } catch (IOException e) {
            throw new UncheckedIOException("No se puede crear el directorio de ficheros " + raiz, e);
        }
    }

    @Override
    public void guardar(String clave, byte[] contenido) {
        Path destino = ruta(clave);
        try {
            Files.createDirectories(destino.getParent());
            // Se escribe en un temporal y se mueve: nunca queda un fichero a medias.
            Path temporal = Files.createTempFile(destino.getParent(), "subida-", ".tmp");
            Files.write(temporal, contenido);
            Files.move(temporal, destino, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudo guardar el fichero", e);
        }
    }

    @Override
    public byte[] leer(String clave) {
        try {
            return Files.readAllBytes(ruta(clave));
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudo leer el fichero", e);
        }
    }

    @Override
    public void borrar(String clave) {
        try {
            Files.deleteIfExists(ruta(clave));
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudo borrar el fichero", e);
        }
    }

    /** Defensa en profundidad: aunque las claves las genera la app, nunca se sale del directorio raíz. */
    private Path ruta(String clave) {
        Path ruta = raiz.resolve(clave).normalize();
        if (!ruta.startsWith(raiz) || !clave.matches("[0-9a-f-]{36}/[a-z-]+/[0-9a-f-]{36}\\.bin")) {
            throw new IllegalArgumentException("Clave de fichero no válida");
        }
        return ruta;
    }
}
