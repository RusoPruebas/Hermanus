package es.hermanus.cuotas.servicio;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import es.hermanus.comun.auditoria.Auditoria;
import es.hermanus.comun.auditoria.Auditoria.Accion;
import es.hermanus.comun.error.RecursoNoEncontradoException;
import es.hermanus.comun.error.ReglaNegocioException;
import es.hermanus.comun.seguridad.Permisos;
import es.hermanus.comun.seguridad.Rol;
import es.hermanus.cuotas.dominio.MetodoPago;
import es.hermanus.cuotas.dominio.Recibo;
import es.hermanus.cuotas.persistencia.ConsultasRecibos;
import es.hermanus.cuotas.persistencia.ConsultasRecibos.Moroso;
import es.hermanus.cuotas.persistencia.ConsultasRecibos.ReciboVista;
import es.hermanus.cuotas.persistencia.ReciboRepository;

/** Cobros: marcar pagos, deshacerlos, anular recibos y consultar pendientes y morosos. */
@Service
public class CobrosService {

    private static final Rol[] PUEDEN_CONSULTAR = {Rol.HERMANO_MAYOR, Rol.SECRETARIO, Rol.TESORERO};
    private static final List<String> ESTADOS = List.of("PENDIENTE", "PAGADO", "ANULADO");

    /** Si no se indica fecha, se toma la de hoy. */
    public record Pago(LocalDate fecha, @NotNull MetodoPago metodo) {
    }

    public record Anulacion(@NotBlank @Size(max = 300) String motivo) {
    }

    private final ReciboRepository recibos;
    private final ConsultasRecibos consultas;
    private final Auditoria auditoria;

    public CobrosService(ReciboRepository recibos, ConsultasRecibos consultas, Auditoria auditoria) {
        this.recibos = recibos;
        this.consultas = consultas;
        this.auditoria = auditoria;
    }

    @Transactional(readOnly = true)
    public List<ReciboVista> recibosDeEmision(UUID emision, String estado) {
        Permisos.exigirRol(PUEDEN_CONSULTAR);
        String filtro = estado == null || estado.isBlank() ? null : estado.toUpperCase();
        if (filtro != null && !ESTADOS.contains(filtro)) {
            throw new ReglaNegocioException("Estado no válido: use PENDIENTE, PAGADO o ANULADO.");
        }
        return consultas.deEmision(emision, filtro);
    }

    @Transactional(readOnly = true)
    public List<ReciboVista> recibosDeHermano(UUID hermano) {
        Permisos.exigirRol(PUEDEN_CONSULTAR);
        return consultas.deHermano(hermano);
    }

    @Transactional(readOnly = true)
    public List<Moroso> morosos(int minimoRecibos) {
        Permisos.exigirRol(PUEDEN_CONSULTAR);
        return consultas.morosos(Math.max(1, minimoRecibos));
    }

    @Transactional
    public ReciboVista pagar(UUID id, Pago pago) {
        Permisos.exigirRol(Rol.TESORERO);
        Recibo recibo = buscar(id);
        recibo.pagar(pago.fecha() != null ? pago.fecha() : LocalDate.now(), pago.metodo());
        return guardar(recibo, "pago");
    }

    @Transactional
    public ReciboVista deshacerPago(UUID id) {
        Permisos.exigirRol(Rol.TESORERO);
        Recibo recibo = buscar(id);
        recibo.deshacerPago();
        return guardar(recibo, "pago_deshecho");
    }

    @Transactional
    public ReciboVista anular(UUID id, Anulacion anulacion) {
        Permisos.exigirRol(Rol.TESORERO);
        Recibo recibo = buscar(id);
        recibo.anular(anulacion.motivo());
        return guardar(recibo, "anulacion");
    }

    private Recibo buscar(UUID id) {
        return recibos.findById(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("Recibo no encontrado."));
    }

    private ReciboVista guardar(Recibo recibo, String cambio) {
        recibos.saveAndFlush(recibo);
        auditoria.registrar(Accion.MODIFICACION, "RECIBO", recibo.getId(), List.of(cambio));
        return consultas.porId(recibo.getId());
    }
}
