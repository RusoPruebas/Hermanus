package es.hermanus.comun.ficheros;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.UUID;

import org.springframework.stereotype.Component;

import es.hermanus.comun.cifrado.Cifrador;

/**
 * Guarda ficheros CIFRADOS (AES-256-GCM) y con su huella SHA-256:
 * <ul>
 *   <li>Quien tenga acceso al disco o al proveedor de almacenamiento no puede leerlos.</li>
 *   <li>El cifrado va ligado a la hermandad: un fichero copiado a otra no se descifra.</li>
 *   <li>Al leer se recalcula la huella: si el fichero se ha alterado, se detecta.</li>
 * </ul>
 */
@Component
public class FicherosProtegidos {

    public record FicheroGuardado(String clave, byte[] sha256, long tamanoBytes) {
    }

    private final AlmacenamientoFicheros almacenamiento;
    private final Cifrador cifrador;

    public FicherosProtegidos(AlmacenamientoFicheros almacenamiento, Cifrador cifrador) {
        this.almacenamiento = almacenamiento;
        this.cifrador = cifrador;
    }

    public FicheroGuardado guardar(UUID hermandad, String carpeta, byte[] contenido) {
        String clave = hermandad + "/" + carpeta + "/" + UUID.randomUUID() + ".bin";
        almacenamiento.guardar(clave, cifrador.cifrarBytes(contenido, contexto(hermandad)));
        return new FicheroGuardado(clave, sha256(contenido), contenido.length);
    }

    public byte[] leer(UUID hermandad, String clave, byte[] sha256Esperado) {
        byte[] contenido = cifrador.descifrarBytes(almacenamiento.leer(clave), contexto(hermandad));
        if (!MessageDigest.isEqual(sha256(contenido), sha256Esperado)) {
            throw new IllegalStateException("La huella del fichero " + clave + " no coincide: posible alteración");
        }
        return contenido;
    }

    public void borrar(String clave) {
        almacenamiento.borrar(clave);
    }

    public static byte[] sha256(byte[] contenido) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(contenido);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String contexto(UUID hermandad) {
        return hermandad + ":fichero";
    }
}
