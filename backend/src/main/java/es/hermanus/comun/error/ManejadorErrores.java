package es.hermanus.comun.error;

import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

/**
 * Traduce las excepciones de la aplicación a respuestas HTTP con el formato
 * estándar ProblemDetail (RFC 9457): {"status", "title", "detail"}.
 * El "detail" está pensado para mostrarse tal cual al usuario.
 */
@RestControllerAdvice
class ManejadorErrores {

    @ExceptionHandler(ReglaNegocioException.class)
    ProblemDetail reglaNegocio(ReglaNegocioException e) {
        ProblemDetail problema = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(422), e.getMessage());
        problema.setTitle("Operación no permitida");
        return problema;
    }

    @ExceptionHandler(RecursoNoEncontradoException.class)
    ProblemDetail noEncontrado(RecursoNoEncontradoException e) {
        ProblemDetail problema = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
        problema.setTitle("No encontrado");
        return problema;
    }

    /** Dos personas editaron lo mismo a la vez: gana la primera y la segunda debe recargar. */
    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    ProblemDetail conflicto(ObjectOptimisticLockingFailureException e) {
        ProblemDetail problema = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
                "Otra persona ha modificado este registro. Recargue la página y vuelva a intentarlo.");
        problema.setTitle("Modificación simultánea");
        return problema;
    }

    /** Fichero mayor que spring.servlet.multipart.max-file-size. */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ProblemDetail ficheroDemasiadoGrande(MaxUploadSizeExceededException e) {
        ProblemDetail problema = ProblemDetail.forStatusAndDetail(HttpStatus.CONTENT_TOO_LARGE,
                "El fichero es demasiado grande (máximo 30 MB). Si es una base de datos de Access, ábrala y use "
                        + "«Compactar y reparar base de datos»: suele reducir mucho su tamaño.");
        problema.setTitle("Fichero demasiado grande");
        return problema;
    }
}
