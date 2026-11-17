package es.hermanus.comun.ficheros;

/**
 * Dónde se guardan los ficheros (actas firmadas, Word originales, escudos...).
 *
 * <p>El resto de la aplicación solo conoce esta interfaz. Hoy hay una
 * implementación en disco local (desarrollo y tests); al desplegar se añadirá
 * otra para un almacenamiento S3 europeo, sin tocar nada más.
 *
 * <p>Las claves las genera siempre la aplicación (nunca el usuario), con la
 * forma "{hermandadId}/{carpeta}/{uuid}".
 */
public interface AlmacenamientoFicheros {

    void guardar(String clave, byte[] contenido);

    byte[] leer(String clave);

    void borrar(String clave);
}
