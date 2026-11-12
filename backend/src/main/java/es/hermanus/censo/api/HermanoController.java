package es.hermanus.censo.api;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import es.hermanus.censo.servicio.CensoService;
import es.hermanus.censo.servicio.CensoService.BajaHermano;
import es.hermanus.censo.servicio.CensoService.NuevoHermano;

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

    @PostMapping
    public ResponseEntity<HermanoResumen> darDeAlta(@PathVariable String hermandad,
                                                    @Valid @RequestBody NuevoHermano datos,
                                                    Authentication usuario) {
        HermanoResumen creado = HermanoResumen.desde(censo.darDeAlta(datos, usuario.getName()));
        URI ubicacion = URI.create("/api/h/" + hermandad + "/hermanos/" + creado.id());
        return ResponseEntity.created(ubicacion).body(creado);
    }

    @PostMapping("/{id}/baja")
    public HermanoResumen darDeBaja(@PathVariable UUID id,
                                    @Valid @RequestBody BajaHermano datos,
                                    Authentication usuario) {
        return HermanoResumen.desde(censo.darDeBaja(id, datos, usuario.getName()));
    }
}
