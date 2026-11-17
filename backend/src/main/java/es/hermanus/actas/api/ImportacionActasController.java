package es.hermanus.actas.api;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;

import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import es.hermanus.actas.importacion.AnalizadorDocx.Analisis;
import es.hermanus.actas.servicio.ImportacionActasService;
import es.hermanus.actas.servicio.ImportacionActasService.ActaImportada;
import es.hermanus.actas.servicio.ImportacionActasService.ResultadoImportacion;

@RestController
@Validated
@RequestMapping("/api/h/{hermandad}/actas/importacion")
public class ImportacionActasController {

    private final ImportacionActasService importacion;

    public ImportacionActasController(ImportacionActasService importacion) {
        this.importacion = importacion;
    }

    /** Paso 1: sube uno o varios .docx (campo "ficheros") y devuelve lo detectado en cada uno. */
    @PostMapping(path = "/analizar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public List<Analisis> analizar(@RequestPart("ficheros") List<MultipartFile> ficheros) {
        return importacion.analizar(ficheros);
    }

    /** Paso 2: confirma las actas revisadas y las crea como históricas. */
    @PostMapping
    public ResultadoImportacion importar(@RequestBody @Size(max = 50) List<@Valid ActaImportada> actas) {
        return importacion.importar(actas);
    }
}
