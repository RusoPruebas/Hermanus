package es.hermanus.actas.importacion;

import java.io.ByteArrayInputStream;
import java.text.Normalizer;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.springframework.stereotype.Component;

import es.hermanus.actas.persistencia.ActasSql.TipoCabildo;

/**
 * Extrae el texto de un acta en Word (.docx) e intenta deducir su fecha y su
 * tipo de cabildo. Lo deducido es solo una PROPUESTA: el secretario la revisa
 * antes de importar.
 *
 * <p>El fichero lo sube un usuario: se trata como no fiable. Se comprueba que
 * es realmente un .docx (empieza por "PK", es un zip) y POI se protege de
 * ficheros manipulados (bombas zip, entradas duplicadas, XXE).
 */
@Component
public class AnalizadorDocx {

    static final int MAXIMO_CARACTERES = 200_000;

    private static final Map<String, Integer> MESES = Map.ofEntries(
            Map.entry("enero", 1), Map.entry("febrero", 2), Map.entry("marzo", 3), Map.entry("abril", 4),
            Map.entry("mayo", 5), Map.entry("junio", 6), Map.entry("julio", 7), Map.entry("agosto", 8),
            Map.entry("septiembre", 9), Map.entry("setiembre", 9), Map.entry("octubre", 10),
            Map.entry("noviembre", 11), Map.entry("diciembre", 12));

    /** "a 10 de marzo de 2019", "10 de marzo del 2019" */
    private static final Pattern FECHA_TEXTO = Pattern.compile(
            "(\\d{1,2})\\s+de\\s+(enero|febrero|marzo|abril|mayo|junio|julio|agosto|septiembre|setiembre|octubre|noviembre|diciembre)\\s+(?:de|del)\\s+(\\d{4})",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** "10/03/2019", "10-3-2019" */
    private static final Pattern FECHA_NUMERICA = Pattern.compile("\\b(\\d{1,2})[/.-](\\d{1,2})[/.-](\\d{4})\\b");

    public record Analisis(String nombreFichero, String titulo, LocalDate fecha, UUID tipoCabildoId,
                           String tipoCabildo, String texto, String extracto, List<String> avisos, String error) {

        static Analisis conError(String nombreFichero, String error) {
            return new Analisis(nombreFichero, null, null, null, null, null, null, List.of(), error);
        }
    }

    public Analisis analizar(String nombreFichero, byte[] contenido, List<TipoCabildo> tipos) {
        String nombre = nombreFichero == null ? "documento.docx" : nombreFichero;
        if (!nombre.toLowerCase(Locale.ROOT).endsWith(".docx")) {
            return Analisis.conError(nombre, nombre.toLowerCase(Locale.ROOT).endsWith(".doc")
                    ? "Es un Word antiguo (.doc). Ábralo en Word y guárdelo como .docx."
                    : "Solo se pueden importar documentos de Word (.docx).");
        }
        if (contenido.length < 4 || contenido[0] != 'P' || contenido[1] != 'K') {
            return Analisis.conError(nombre, "El fichero no es un documento de Word válido.");
        }

        String texto;
        try (XWPFWordExtractor extractor = new XWPFWordExtractor(new XWPFDocument(new ByteArrayInputStream(contenido)))) {
            texto = limpiar(extractor.getText());
        } catch (Exception e) {
            return Analisis.conError(nombre, "No se ha podido leer el documento. ¿Está dañado o protegido con contraseña?");
        }
        if (texto.isBlank()) {
            return Analisis.conError(nombre, "El documento no contiene texto. Si es un escaneo, no se puede importar como texto.");
        }

        List<String> avisos = new ArrayList<>();
        if (texto.length() > MAXIMO_CARACTERES) {
            texto = texto.substring(0, MAXIMO_CARACTERES);
            avisos.add("El documento es muy largo: solo se importarán los primeros " + MAXIMO_CARACTERES + " caracteres.");
        }

        LocalDate fecha = detectarFecha(texto).orElse(null);
        if (fecha == null) {
            avisos.add("No se ha encontrado la fecha del cabildo. Indíquela a mano.");
        }
        Optional<TipoCabildo> tipo = detectarTipo(texto, tipos);
        if (tipo.isEmpty()) {
            avisos.add("No se ha reconocido el tipo de cabildo. Elíjalo a mano.");
        }

        return new Analisis(nombre, tituloDesdeNombre(nombre), fecha,
                tipo.map(TipoCabildo::id).orElse(null), tipo.map(TipoCabildo::nombre).orElse(null),
                texto, texto.length() > 600 ? texto.substring(0, 600) + "…" : texto, avisos, null);
    }

    /** La primera fecha válida que aparezca al principio del documento (el encabezado del acta). */
    static Optional<LocalDate> detectarFecha(String texto) {
        String inicio = texto.length() > 2000 ? texto.substring(0, 2000) : texto;
        Matcher m = FECHA_TEXTO.matcher(inicio);
        while (m.find()) {
            Optional<LocalDate> f = fecha(m.group(3), MESES.get(m.group(2).toLowerCase(Locale.ROOT)), m.group(1));
            if (f.isPresent()) return f;
        }
        m = FECHA_NUMERICA.matcher(inicio);
        while (m.find()) {
            Optional<LocalDate> f = fecha(m.group(3), Integer.parseInt(m.group(2)), m.group(1));
            if (f.isPresent()) return f;
        }
        return Optional.empty();
    }

    /** El tipo de cabildo cuyo nombre aparece en el texto (sin tildes ni mayúsculas); si hay varios, el más largo. */
    static Optional<TipoCabildo> detectarTipo(String texto, List<TipoCabildo> tipos) {
        String normalizado = normalizar(texto.length() > 3000 ? texto.substring(0, 3000) : texto);
        return tipos.stream()
                .filter(TipoCabildo::activo)
                .filter(t -> normalizado.contains(normalizar(t.nombre())))
                .max(Comparator.comparingInt(t -> t.nombre().length()));
    }

    private static Optional<LocalDate> fecha(String anio, int mes, String dia) {
        try {
            LocalDate f = LocalDate.of(Integer.parseInt(anio), mes, Integer.parseInt(dia));
            return f.isAfter(LocalDate.now()) || f.getYear() < 1500 ? Optional.empty() : Optional.of(f);
        } catch (DateTimeException | NumberFormatException e) {
            return Optional.empty();
        }
    }

    private static String tituloDesdeNombre(String nombre) {
        String sinExtension = nombre.replaceFirst("(?i)\\.docx$", "");
        String limpio = sinExtension.replaceAll("[_\\-]+", " ").strip();
        return limpio.isEmpty() ? null : limpio.substring(0, Math.min(200, limpio.length()));
    }

    private static String limpiar(String texto) {
        return texto.replace("\r", "")
                .replaceAll("[\\t\\u00A0]+", " ")
                .replaceAll(" {2,}", " ")
                .replaceAll("\\n{3,}", "\n\n")
                .strip();
    }

    private static String normalizar(String texto) {
        return Normalizer.normalize(texto, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }
}
