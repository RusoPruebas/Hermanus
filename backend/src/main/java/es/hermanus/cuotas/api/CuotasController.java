package es.hermanus.cuotas.api;

import java.math.BigDecimal;
import java.net.URI;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import es.hermanus.cuotas.dominio.Cuota;
import es.hermanus.cuotas.servicio.CuotasService;
import es.hermanus.cuotas.servicio.CuotasService.NuevaCuota;
import es.hermanus.cuotas.servicio.CuotasService.NuevaEmision;
import es.hermanus.cuotas.servicio.CuotasService.ResultadoEmision;
import es.hermanus.cuotas.persistencia.RecibosSql.ResumenEmision;

@RestController
@RequestMapping("/api/h/{hermandad}")
public class CuotasController {

    public record CuotaDto(UUID id, String nombre, BigDecimal importe, String periodicidad, boolean activa) {
        static CuotaDto desde(Cuota c) {
            return new CuotaDto(c.getId(), c.getNombre(), c.getImporte(), c.getPeriodicidad().name(), c.isActiva());
        }
    }

    private final CuotasService servicio;

    public CuotasController(CuotasService servicio) {
        this.servicio = servicio;
    }

    @GetMapping("/cuotas")
    public List<CuotaDto> listarCuotas() {
        return servicio.listarCuotas().stream().map(CuotaDto::desde).toList();
    }

    @PostMapping("/cuotas")
    public ResponseEntity<CuotaDto> crearCuota(@PathVariable String hermandad, @Valid @RequestBody NuevaCuota datos) {
        CuotaDto creada = CuotaDto.desde(servicio.crearCuota(datos));
        return ResponseEntity.created(URI.create("/api/h/" + hermandad + "/cuotas/" + creada.id())).body(creada);
    }

    @GetMapping("/emisiones")
    public List<ResumenEmision> listarEmisiones() {
        return servicio.listarEmisiones();
    }

    @PostMapping("/emisiones")
    public ResponseEntity<ResultadoEmision> emitir(@Valid @RequestBody NuevaEmision datos) {
        return ResponseEntity.status(HttpStatus.CREATED).body(servicio.emitir(datos));
    }

    @PostMapping("/emisiones/{id}/regenerar")
    public ResultadoEmision regenerar(@PathVariable UUID id) {
        return servicio.regenerar(id);
    }
}
