package es.hermanus.comun.error;

/** Una operación válida en forma pero que incumple una regla del negocio (respuesta 422). */
public class ReglaNegocioException extends RuntimeException {

    public ReglaNegocioException(String mensaje) {
        super(mensaje);
    }
}
