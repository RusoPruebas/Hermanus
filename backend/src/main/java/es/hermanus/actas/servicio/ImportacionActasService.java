package es.hermanus.actas.servicio;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import es.hermanus.actas.dominio.Acta;
import es.hermanus.actas.importacion.AnalizadorDocx;
import es.hermanus.actas.importacion.AnalizadorDocx.Analisis;
import es.hermanus.actas.persistencia.ActaRepository;
import es.hermanus.actas.persistencia.ActasSql;
import es.hermanus.actas.persistencia.ActasSql.TipoCabildo;
import es.hermanus.comun.auditoria.Auditoria;
import es.hermanus.comun.auditoria.Auditoria.Accion;
import es.hermanus.comun.error.ReglaNegocioException;
import es.hermanus.comun.seguridad.Permisos;
import es.hermanus.comun.seguridad.Rol;

/**
 * Importación de actas antiguas en dos pasos:
 * <ol>
 *   <li>analizar: se suben los .docx y se devuelve lo detectado. No se guarda nada.</li>
 *   <li>importar: el secretario confirma (o corrige) y se crean las actas HISTÓRICAS.</li>
 * </ol>
 * El texto viaja al navegador y vuelve en la confirmación. Es seguro porque solo
 * Secretaría puede importar, y equivale a que escribiera el acta a mano.
 */
@Service
public class ImportacionActasService {

    private static final int MAXIMO_FICHEROS = 50;

    public record ActaImportada(
            @NotNull UUID tipoCabildoId,
            @Size(max = 200) String titulo,
            @NotNull LocalDate fecha,
            @NotBlank @Size(max = 200_000) String texto) {
    }

    public record ResultadoImportacion(int importadas, List<UUID> ids) {
    }

    private final AnalizadorDocx analizador;
    private final ActasSql sql;
    private final ActaRepository actas;
    private final Auditoria auditoria;

    public ImportacionActasService(AnalizadorDocx analizador, ActasSql sql, ActaRepository actas, Auditoria auditoria) {
        this.analizador = analizador;
        this.sql = sql;
        this.actas = actas;
        this.auditoria = auditoria;
    }

    @Transactional(readOnly = true)
    public List<Analisis> analizar(List<MultipartFile> ficheros) {
        Permisos.exigirRol(Rol.SECRETARIO);
        if (ficheros == null || ficheros.isEmpty()) {
            throw new ReglaNegocioException("No se ha recibido ningún documento.");
        }
        if (ficheros.size() > MAXIMO_FICHEROS) {
            throw new ReglaNegocioException("Como máximo " + MAXIMO_FICHEROS + " documentos cada vez.");
        }
        List<TipoCabildo> tipos = sql.tipos();
        return ficheros.stream()
                .map(f -> analizador.analizar(f.getOriginalFilename(), bytes(f), tipos))
                .toList();
    }

    @Transactional
    public ResultadoImportacion importar(List<ActaImportada> datos) {
        Permisos.exigirRol(Rol.SECRETARIO);
        if (datos.isEmpty()) {
            throw new ReglaNegocioException("No hay actas que importar.");
        }
        UUID hermandad = Permisos.hermandadActiva();
        List<UUID> ids = datos.stream().map(d -> {
            sql.tipo(d.tipoCabildoId()).orElseThrow(() -> new ReglaNegocioException("El tipo de cabildo no existe."));
            Acta acta = Acta.historica(hermandad, d.tipoCabildoId(), d.titulo(), d.fecha(), d.texto().strip());
            actas.save(acta);
            return acta.getId();
        }).toList();
        actas.flush();
        ids.forEach(id -> auditoria.registrar(Accion.IMPORTACION, "ACTA", id, List.of("docx")));
        return new ResultadoImportacion(ids.size(), ids);
    }

    private static byte[] bytes(MultipartFile fichero) {
        try {
            return fichero.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
