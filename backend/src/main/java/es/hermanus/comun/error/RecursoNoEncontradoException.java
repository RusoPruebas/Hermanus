package es.hermanus.comun.error;

/**
 * El recurso no existe... o pertenece a otra hermandad: RLS lo oculta y para
 * la aplicación es indistinguible. En ambos casos, 404.
 */
public class RecursoNoEncontradoException extends RuntimeException {

    public RecursoNoEncontradoException(String mensaje) {
        super(mensaje);
    }
}
