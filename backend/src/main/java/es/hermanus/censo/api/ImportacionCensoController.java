package es.hermanus.censo.api;

import java.util.UUID;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import es.hermanus.censo.importacion.ImportacionCensoService;
import es.hermanus.censo.importacion.ImportacionCensoService.Analisis;
import es.hermanus.censo.importacion.ImportacionCensoService.Informe;
import es.hermanus.censo.importacion.ImportacionCensoService.OpcionesValidacion;
import es.hermanus.censo.importacion.ImportacionCensoService.ResultadoConfirmacion;

@RestController
@RequestMapping("/api/h/{hermandad}/importaciones/censo")
public class ImportacionCensoController {

    private final ImportacionCensoService importacion;

    public ImportacionCensoController(ImportacionCensoService importacion) {
        this.importacion = importacion;
    }

    /** Paso 1: sube el fichero (campo "fichero") y devuelve sus columnas y el mapeo propuesto. */
    @PostMapping(path = "/analizar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Analisis analizar(@RequestPart("fichero") MultipartFile fichero) {
        return importacion.analizar(fichero);
    }

    /** Paso 2: el mismo fichero + "opciones" (JSON con el mapeo). Guarda el staging y devuelve el informe. */
    @PostMapping(path = "/validar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Informe validar(@RequestPart("fichero") MultipartFile fichero,
                           @RequestPart("opciones") OpcionesValidacion opciones,
                           Authentication usuario) {
        return importacion.validar(fichero, opciones, usuario.getName());
    }

    @GetMapping("/{id}")
    public Informe informe(@PathVariable UUID id) {
        return importacion.informe(id);
    }

    /** Paso 3: crea los hermanos de las filas válidas y con avisos. */
    @PostMapping("/{id}/confirmar")
    public ResultadoConfirmacion confirmar(@PathVariable UUID id, Authentication usuario) {
        return importacion.confirmar(id, usuario.getName());
    }

    @PostMapping("/{id}/cancelar")
    public ResponseEntity<Void> cancelar(@PathVariable UUID id) {
        importacion.cancelar(id);
        return ResponseEntity.noContent().build();
    }
}
