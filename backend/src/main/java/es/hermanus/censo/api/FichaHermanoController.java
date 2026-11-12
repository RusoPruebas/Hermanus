package es.hermanus.censo.api;

import java.util.Map;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import es.hermanus.censo.servicio.FichaHermanoService;
import es.hermanus.censo.servicio.FichaHermanoService.ActualizarHermano;
import es.hermanus.censo.servicio.FichaHermanoService.Ficha;

@RestController
@RequestMapping("/api/h/{hermandad}/hermanos/{id}")
public class FichaHermanoController {

    private final FichaHermanoService fichas;

    public FichaHermanoController(FichaHermanoService fichas) {
        this.fichas = fichas;
    }

    @GetMapping
    public Ficha consultar(@PathVariable UUID id) {
        return fichas.consultar(id);
    }

    /** Endpoint aparte (y no un campo más de la ficha) para que cada consulta del DNI quede auditada. */
    @GetMapping("/dni")
    public Map<String, String> verDni(@PathVariable UUID id) {
        String dni = fichas.verDni(id);
        return Map.of("dni", dni == null ? "" : dni);
    }

    @PutMapping
    public Ficha actualizar(@PathVariable UUID id, @Valid @RequestBody ActualizarHermano datos) {
        return fichas.actualizar(id, datos);
    }
}
