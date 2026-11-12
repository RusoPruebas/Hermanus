package es.hermanus.censo.api;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import es.hermanus.censo.servicio.CensoService;

/**
 * El {hermandad} de la ruta lo resuelve TenantFilter antes de llegar aquí;
 * el controlador ni siquiera necesita leerlo.
 */
@RestController
@RequestMapping("/api/h/{hermandad}/hermanos")
public class HermanoController {

    private final CensoService censo;

    public HermanoController(CensoService censo) {
        this.censo = censo;
    }

    @GetMapping
    public List<HermanoResumen> listar() {
        return censo.listarCenso().stream()
                .map(HermanoResumen::desde)
                .toList();
    }
}
