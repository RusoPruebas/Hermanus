package es.hermanus.comun.cifrado;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Cifrado de datos sensibles en la aplicación (la clave nunca llega a la BD).
 *
 * <ul>
 *   <li><b>AES-256-GCM</b>: cifra y además detecta cualquier manipulación.</li>
 *   <li><b>Contexto como AAD</b> ("hermandadId:campo"): el dato cifrado queda
 *       ligado a su hermandad y a su campo. Copiarlo a otra hermandad u otra
 *       columna lo hace indescifrable.</li>
 *   <li><b>Una clave maestra</b> (variable de entorno) de la que se derivan dos
 *       subclaves con HMAC: una para cifrar y otra para los índices de búsqueda.</li>
 *   <li>Formato: [versión 1 byte][IV 12 bytes][texto cifrado + etiqueta]. La
 *       versión permite rotar el algoritmo o la clave en el futuro.</li>
 * </ul>
 */
@Component
public class Cifrador {

    private static final byte VERSION = 1;
    private static final int LONGITUD_IV = 12;
    private static final int BITS_ETIQUETA = 128;

    private final SecretKey claveCifrado;
    private final byte[] claveIndice;
    private final SecureRandom aleatorio = new SecureRandom();

    public Cifrador(@Value("${hermanus.cifrado.clave-maestra}") String claveMaestraBase64) {
        byte[] maestra = Base64.getDecoder().decode(claveMaestraBase64);
        if (maestra.length != 32) {
            throw new IllegalStateException("La clave maestra de cifrado debe tener 32 bytes (256 bits) en Base64");
        }
        this.claveCifrado = new SecretKeySpec(hmac(maestra, "hermanus-cifrado-v1"), "AES");
        this.claveIndice = hmac(maestra, "hermanus-indice-v1");
    }

    public byte[] cifrar(String texto, String contexto) {
        if (texto == null) {
            return null;
        }
        return cifrarBytes(texto.getBytes(StandardCharsets.UTF_8), contexto);
    }

    public String descifrar(byte[] datos, String contexto) {
        if (datos == null) {
            return null;
        }
        return new String(descifrarBytes(datos, contexto), StandardCharsets.UTF_8);
    }

    /** Cifra datos binarios (ficheros) con el mismo formato que los textos. */
    public byte[] cifrarBytes(byte[] datos, String contexto) {
        try {
            byte[] iv = new byte[LONGITUD_IV];
            aleatorio.nextBytes(iv);
            Cipher cifrado = Cipher.getInstance("AES/GCM/NoPadding");
            cifrado.init(Cipher.ENCRYPT_MODE, claveCifrado, new GCMParameterSpec(BITS_ETIQUETA, iv));
            cifrado.updateAAD(contexto.getBytes(StandardCharsets.UTF_8));
            byte[] resultado = cifrado.doFinal(datos);
            return ByteBuffer.allocate(1 + LONGITUD_IV + resultado.length)
                    .put(VERSION).put(iv).put(resultado)
                    .array();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("No se pudo cifrar el dato", e);
        }
    }

    public byte[] descifrarBytes(byte[] datos, String contexto) {
        if (datos.length < 1 + LONGITUD_IV || datos[0] != VERSION) {
            throw new IllegalStateException("Formato de dato cifrado no reconocido");
        }
        try {
            Cipher cifrado = Cipher.getInstance("AES/GCM/NoPadding");
            cifrado.init(Cipher.DECRYPT_MODE, claveCifrado,
                    new GCMParameterSpec(BITS_ETIQUETA, datos, 1, LONGITUD_IV));
            cifrado.updateAAD(contexto.getBytes(StandardCharsets.UTF_8));
            return cifrado.doFinal(datos, 1 + LONGITUD_IV, datos.length - 1 - LONGITUD_IV);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("No se pudo descifrar el dato (¿manipulado o de otro contexto?)", e);
        }
    }

    /**
     * Índice para búsquedas exactas y unicidad sin descifrar (p. ej. DNI).
     * Es determinista dentro de un contexto, pero distinto entre hermandades:
     * nadie puede saber si una persona está en dos hermandades comparando índices.
     */
    public byte[] indice(String valorNormalizado, String contexto) {
        return hmac(hmac(claveIndice, contexto), valorNormalizado);
    }

    private static byte[] hmac(byte[] clave, String datos) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(clave, "HmacSHA256"));
            return mac.doFinal(datos.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
