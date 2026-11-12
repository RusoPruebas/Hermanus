package es.hermanus.censo.api;

import java.time.LocalDate;
import java.util.UUID;

import es.hermanus.censo.persistencia.HermanoVista;

/**
 * Lo que la API devuelve de cada hermano en el listado. Nunca se devuelve la
 * entidad directamente: así controlamos qué datos salen (minimización).
 */
public record HermanoResumen(
        UUID id,
        Integer numeroHermano,
        Integer numeroRegistro,
        String nombreCompleto,
        LocalDate fechaAlta,
        Integer aniosAntiguedad,
        String estado) {

    static HermanoResumen desde(HermanoVista h) {
        String apellidos = h.getApellido2() == null
                ? h.getApellido1()
                : h.getApellido1() + " " + h.getApellido2();
        return new HermanoResumen(
                h.getId(),
                h.getNumeroHermano(),
                h.getNumeroRegistro(),
                apellidos + ", " + h.getNombre(),
                h.getFechaAlta(),
                h.getAniosAntiguedad(),
                h.getEstado());
    }
}
