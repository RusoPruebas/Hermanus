package es.hermanus.censo.servicio;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import es.hermanus.censo.dominio.Hermano;
import es.hermanus.censo.dominio.MotivoBaja;
import es.hermanus.censo.persistencia.HermanoRepository;
import es.hermanus.censo.persistencia.HermanoVista;
import es.hermanus.censo.persistencia.HermanoVistaRepository;
import es.hermanus.censo.persistencia.MovimientosCenso;
import es.hermanus.comun.error.RecursoNoEncontradoException;
import es.hermanus.comun.numeracion.Contadores;
import es.hermanus.comun.seguridad.Permisos;
import es.hermanus.comun.seguridad.Rol;

@Service
public class CensoService {

    /** Datos de un alta. Si no se indica fecha de alta, se toma la de hoy. */
    public record NuevoHermano(
            @NotBlank @Size(max = 80) String nombre,
            @NotBlank @Size(max = 80) String apellido1,
            @Size(max = 80) String apellido2,
            LocalDate fechaNacimiento,
            LocalDate fechaAlta) {
    }

    /** Datos de una baja. Si no se indica fecha, se toma la de hoy. */
    public record BajaHermano(
            @NotNull MotivoBaja motivo,
            LocalDate fecha,
            @Size(max = 500) String observaciones) {
    }

    private final HermanoVistaRepository vistas;
    private final HermanoRepository hermanos;
    private final Contadores contadores;
    private final MovimientosCenso movimientos;

    public CensoService(HermanoVistaRepository vistas, HermanoRepository hermanos,
                        Contadores contadores, MovimientosCenso movimientos) {
        this.vistas = vistas;
        this.hermanos = hermanos;
        this.contadores = contadores;
        this.movimientos = movimientos;
    }

    @Transactional(readOnly = true)
    public List<HermanoVista> listarCenso() {
        // Matriz de permisos: el censo lo ven Hermano Mayor, Secretario y Tesorero.
        Permisos.exigirRol(Rol.HERMANO_MAYOR, Rol.SECRETARIO, Rol.TESORERO);
        return vistas.findAllByOrderByNumeroHermanoAscNumeroRegistroAsc();
    }

    @Transactional
    public HermanoVista darDeAlta(NuevoHermano datos, String emailUsuario) {
        Permisos.exigirRol(Rol.SECRETARIO);
        UUID hermandad = Permisos.hermandadActiva();

        int numeroRegistro = contadores.siguiente("HERMANO");
        LocalDate fechaAlta = datos.fechaAlta() != null ? datos.fechaAlta() : LocalDate.now();
        Hermano hermano = Hermano.alta(hermandad, numeroRegistro, datos.nombre(), datos.apellido1(),
                datos.apellido2(), datos.fechaNacimiento(), fechaAlta);

        // saveAndFlush: el INSERT debe existir antes de apuntar el movimiento (clave foránea).
        hermanos.saveAndFlush(hermano);
        movimientos.registrarAlta(hermandad, hermano.getId(), fechaAlta, emailUsuario);

        return vistas.findById(hermano.getId()).orElseThrow();
    }

    @Transactional
    public HermanoVista darDeBaja(UUID hermanoId, BajaHermano datos, String emailUsuario) {
        Permisos.exigirRol(Rol.SECRETARIO);
        UUID hermandad = Permisos.hermandadActiva();

        Hermano hermano = hermanos.findById(hermanoId)
                .orElseThrow(() -> new RecursoNoEncontradoException("Hermano no encontrado."));
        LocalDate fecha = datos.fecha() != null ? datos.fecha() : LocalDate.now();
        hermano.darDeBaja(fecha, datos.motivo());

        hermanos.saveAndFlush(hermano);
        movimientos.registrarBaja(hermandad, hermanoId, fecha, datos.motivo(), datos.observaciones(), emailUsuario);

        // La vista ya refleja la renumeración del resto de hermanos.
        return vistas.findById(hermanoId).orElseThrow();
    }
}
