package es.hermanus.cuotas.servicio;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import es.hermanus.comun.error.RecursoNoEncontradoException;
import es.hermanus.comun.error.ReglaNegocioException;
import es.hermanus.comun.numeracion.Contadores;
import es.hermanus.comun.seguridad.Permisos;
import es.hermanus.comun.seguridad.Rol;
import es.hermanus.cuotas.dominio.Cuota;
import es.hermanus.cuotas.dominio.Emision;
import es.hermanus.cuotas.dominio.Periodicidad;
import es.hermanus.cuotas.persistencia.CuotaRepository;
import es.hermanus.cuotas.persistencia.EmisionRepository;
import es.hermanus.cuotas.persistencia.RecibosSql;
import es.hermanus.cuotas.persistencia.RecibosSql.ResumenEmision;

/**
 * Cuotas y emisión de recibos. Matriz de permisos: las gestiona Tesorería;
 * Hermano Mayor y Secretaría pueden consultarlas.
 */
@Service
public class CuotasService {

    private static final Rol[] PUEDEN_CONSULTAR = {Rol.HERMANO_MAYOR, Rol.SECRETARIO, Rol.TESORERO};

    public record NuevaCuota(
            @NotBlank @Size(max = 60) String nombre,
            @NotNull @DecimalMin("0.00") @Digits(integer = 8, fraction = 2) BigDecimal importe,
            @NotNull Periodicidad periodicidad) {
    }

    /** Si no se indica fecha de emisión, se toma la de hoy. */
    public record NuevaEmision(
            @NotNull UUID cuotaId,
            @NotBlank String periodo,
            LocalDate fechaEmision,
            @NotNull LocalDate fechaVencimiento) {
    }

    public record ResultadoEmision(UUID emisionId, int recibosGenerados) {
    }

    private final CuotaRepository cuotas;
    private final EmisionRepository emisiones;
    private final RecibosSql recibos;
    private final Contadores contadores;

    public CuotasService(CuotaRepository cuotas, EmisionRepository emisiones,
                         RecibosSql recibos, Contadores contadores) {
        this.cuotas = cuotas;
        this.emisiones = emisiones;
        this.recibos = recibos;
        this.contadores = contadores;
    }

    @Transactional(readOnly = true)
    public List<Cuota> listarCuotas() {
        Permisos.exigirRol(PUEDEN_CONSULTAR);
        return cuotas.findAllByOrderByNombreAsc();
    }

    @Transactional
    public Cuota crearCuota(NuevaCuota datos) {
        Permisos.exigirRol(Rol.TESORERO);
        if (cuotas.existsByNombreIgnoreCase(datos.nombre().strip())) {
            throw new ReglaNegocioException("Ya existe una cuota con ese nombre.");
        }
        Cuota cuota = Cuota.nueva(Permisos.hermandadActiva(), datos.nombre(), datos.importe(), datos.periodicidad());
        return cuotas.saveAndFlush(cuota);
    }

    @Transactional(readOnly = true)
    public List<ResumenEmision> listarEmisiones() {
        Permisos.exigirRol(PUEDEN_CONSULTAR);
        return recibos.resumenEmisiones();
    }

    /** Crea la emisión y un recibo por cada hermano activo, en una sola transacción. */
    @Transactional
    public ResultadoEmision emitir(NuevaEmision datos) {
        Permisos.exigirRol(Rol.TESORERO);
        Cuota cuota = cuotas.findById(datos.cuotaId())
                .orElseThrow(() -> new RecursoNoEncontradoException("Cuota no encontrada."));
        String periodo = datos.periodo().strip().toUpperCase();
        if (emisiones.existsByCuotaIdAndPeriodo(cuota.getId(), periodo)) {
            throw new ReglaNegocioException("Los recibos de \"" + cuota.getNombre() + "\" para " + periodo
                    + " ya se emitieron. Use \"regenerar\" para crear los que falten.");
        }
        LocalDate fechaEmision = datos.fechaEmision() != null ? datos.fechaEmision() : LocalDate.now();
        Emision emision = Emision.de(cuota, Permisos.hermandadActiva(), periodo, fechaEmision, datos.fechaVencimiento());
        emisiones.saveAndFlush(emision);

        return new ResultadoEmision(emision.getId(), generarRecibosQueFalten(emision));
    }

    /** Crea los recibos de los hermanos activos que aún no lo tengan (p. ej. altas posteriores). */
    @Transactional
    public ResultadoEmision regenerar(UUID emisionId) {
        Permisos.exigirRol(Rol.TESORERO);
        Emision emision = emisiones.findById(emisionId)
                .orElseThrow(() -> new RecursoNoEncontradoException("Emisión no encontrada."));
        return new ResultadoEmision(emisionId, generarRecibosQueFalten(emision));
    }

    private int generarRecibosQueFalten(Emision emision) {
        recibos.bloquearEmision(emision.getId());
        int pendientes = recibos.contarPendientesDeGenerar(emision.getId());
        if (pendientes == 0) {
            return 0;
        }
        int anio = emision.getFechaEmision().getYear();
        int primero = contadores.reservar("RECIBO-" + anio, pendientes);
        return recibos.generar(emision.getHermandadId(), emision.getId(), emision.getImporte(), anio, primero, pendientes);
    }
}
