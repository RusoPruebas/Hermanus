package es.hermanus.cuotas.api;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import es.hermanus.cuotas.persistencia.ConsultasRecibos.Moroso;
import es.hermanus.cuotas.persistencia.ConsultasRecibos.ReciboVista;
import es.hermanus.cuotas.servicio.CobrosService;
import es.hermanus.cuotas.servicio.CobrosService.Anulacion;
import es.hermanus.cuotas.servicio.CobrosService.Pago;

@RestController
@RequestMapping("/api/h/{hermandad}")
public class CobrosController {

    private final CobrosService cobros;

    public CobrosController(CobrosService cobros) {
        this.cobros = cobros;
    }

    /** Recibos de una emisión. Opcional: ?estado=PENDIENTE|PAGADO|ANULADO */
    @GetMapping("/emisiones/{id}/recibos")
    public List<ReciboVista> recibosDeEmision(@PathVariable UUID id,
                                              @RequestParam(required = false) String estado) {
        return cobros.recibosDeEmision(id, estado);
    }

    /** Recibos de un hermano (para la tarjeta de cuotas de su ficha). */
    @GetMapping("/hermanos/{id}/recibos")
    public List<ReciboVista> recibosDeHermano(@PathVariable UUID id) {
        return cobros.recibosDeHermano(id);
    }

    /** Hermanos con recibos vencidos sin pagar. ?minimoRecibos=2 para un criterio más estricto. */
    @GetMapping("/morosos")
    public List<Moroso> morosos(@RequestParam(defaultValue = "1") int minimoRecibos) {
        return cobros.morosos(minimoRecibos);
    }

    @PostMapping("/recibos/{id}/pago")
    public ReciboVista pagar(@PathVariable UUID id, @Valid @RequestBody Pago pago) {
        return cobros.pagar(id, pago);
    }

    @PostMapping("/recibos/{id}/deshacer-pago")
    public ReciboVista deshacerPago(@PathVariable UUID id) {
        return cobros.deshacerPago(id);
    }

    @PostMapping("/recibos/{id}/anulacion")
    public ReciboVista anular(@PathVariable UUID id, @Valid @RequestBody Anulacion anulacion) {
        return cobros.anular(id, anulacion);
    }
}
