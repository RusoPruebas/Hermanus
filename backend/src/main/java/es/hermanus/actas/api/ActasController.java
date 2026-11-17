package es.hermanus.actas.api;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import es.hermanus.actas.persistencia.ActasSql.ResultadoBusqueda;
import es.hermanus.actas.persistencia.ActasSql.TipoCabildo;
import es.hermanus.actas.servicio.ActasService;
import es.hermanus.actas.servicio.ActasService.DatosActa;
import es.hermanus.actas.servicio.ActasService.DetalleActa;

@RestController
@RequestMapping("/api/h/{hermandad}")
public class ActasController {

    public record NuevoTipo(@NotBlank @Size(max = 80) String nombre) {
    }

    private final ActasService actas;

    public ActasController(ActasService actas) {
        this.actas = actas;
    }

    @GetMapping("/tipos-cabildo")
    public List<TipoCabildo> tipos() {
        return actas.tipos();
    }

    @PostMapping("/tipos-cabildo")
    public TipoCabildo crearTipo(@Valid @RequestBody NuevoTipo datos) {
        return actas.crearTipo(datos.nombre());
    }

    /** Buscador: ?texto=restauracion paso&tipo={id}&desde=2019-01-01&hasta=2026-12-31 (todo opcional). */
    @GetMapping("/actas")
    public List<ResultadoBusqueda> buscar(@RequestParam(required = false) String texto,
                                          @RequestParam(required = false) UUID tipo,
                                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
                                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta) {
        return actas.buscar(texto, tipo, desde, hasta);
    }

    @GetMapping("/actas/{id}")
    public DetalleActa detalle(@PathVariable UUID id) {
        return actas.detalle(id);
    }

    @PostMapping("/actas")
    public ResponseEntity<DetalleActa> crear(@PathVariable String hermandad, @Valid @RequestBody DatosActa datos) {
        DetalleActa creada = actas.crear(datos);
        return ResponseEntity.created(URI.create("/api/h/" + hermandad + "/actas/" + creada.id())).body(creada);
    }

    @PutMapping("/actas/{id}")
    public DetalleActa modificar(@PathVariable UUID id, @Valid @RequestBody DatosActa datos) {
        return actas.modificar(id, datos);
    }

    @PostMapping("/actas/{id}/cerrar")
    public DetalleActa cerrar(@PathVariable UUID id) {
        return actas.cerrarRedaccion(id);
    }

    @PostMapping("/actas/{id}/reabrir")
    public DetalleActa reabrir(@PathVariable UUID id) {
        return actas.reabrir(id);
    }

    @DeleteMapping("/actas/{id}")
    public ResponseEntity<Void> eliminar(@PathVariable UUID id) {
        actas.eliminar(id);
        return ResponseEntity.noContent().build();
    }
}
