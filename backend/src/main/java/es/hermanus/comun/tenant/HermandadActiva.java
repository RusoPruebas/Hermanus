package es.hermanus.comun.tenant;

import java.util.UUID;

import es.hermanus.comun.seguridad.Rol;

/** La hermandad de la petición en curso y el rol que tiene en ella el usuario. */
public record HermandadActiva(UUID id, Rol rol) {
}
