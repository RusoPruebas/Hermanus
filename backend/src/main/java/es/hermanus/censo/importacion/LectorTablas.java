package es.hermanus.censo.importacion;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.stereotype.Component;

import com.healthmarketscience.jackcess.Column;
import com.healthmarketscience.jackcess.Database;
import com.healthmarketscience.jackcess.DatabaseBuilder;
import com.healthmarketscience.jackcess.Table;
import com.healthmarketscience.jackcess.util.MemFileChannel;

import es.hermanus.comun.error.ReglaNegocioException;

/**
 * Lee una base de datos de Access, un Excel (.xlsx) o un CSV y lo convierte en una tabla de texto:
 * cabeceras + filas. Las fechas de Excel salen en ISO (AAAA-MM-DD) para no
 * depender del formato regional con el que se guardó el fichero.
 */
@Component
public class LectorTablas {

    static final int MAXIMO_FILAS = 20_000;

    public record Tabla(String formato, List<String> columnas, List<List<String>> filas, List<String> avisos) {
    }

    public Tabla leer(String nombreFichero, byte[] contenido) {
        String nombre = nombreFichero == null ? "" : nombreFichero.toLowerCase(Locale.ROOT);
        if (nombre.endsWith(".xlsx") || nombre.endsWith(".xls")) {
            return leerExcel(contenido);
        }
        if (nombre.endsWith(".csv") || nombre.endsWith(".txt")) {
            return leerCsv(contenido);
        }
        if (nombre.endsWith(".mdb") || nombre.endsWith(".accdb")) {
            return leerAccess(contenido);
        }
        throw new ReglaNegocioException("Formato no admitido. Use una base de datos de Access (.mdb, .accdb), "
                + "un Excel (.xlsx) o un CSV.");
    }

    // ---- Excel ----

    private Tabla leerExcel(byte[] contenido) {
        DataFormatter formateador = new DataFormatter(Locale.of("es", "ES"));
        try (Workbook libro = WorkbookFactory.create(new ByteArrayInputStream(contenido))) {
            Sheet hoja = libro.getSheetAt(0);
            List<List<String>> todas = new ArrayList<>();
            for (Row fila : hoja) {
                List<String> valores = new ArrayList<>();
                for (int c = 0; c < Math.max(fila.getLastCellNum(), 0); c++) {
                    valores.add(texto(fila.getCell(c), formateador));
                }
                todas.add(valores);
            }
            return construir("XLSX", todas, List.of());
        } catch (ReglaNegocioException e) {
            throw e;
        } catch (Exception e) {
            throw new ReglaNegocioException("No se ha podido leer el Excel. ¿Está dañado o protegido con contraseña?");
        }
    }

    private static String texto(Cell celda, DataFormatter formateador) {
        if (celda == null) {
            return "";
        }
        CellType tipo = celda.getCellType() == CellType.FORMULA ? celda.getCachedFormulaResultType() : celda.getCellType();
        if (tipo == CellType.NUMERIC && DateUtil.isCellDateFormatted(celda)) {
            return celda.getDateCellValue().toInstant().atZone(ZoneId.systemDefault()).toLocalDate().toString();
        }
        return formateador.formatCellValue(celda).strip();
    }

    // ---- Access ----

    /**
     * Abre la base de datos EN MEMORIA (MemFileChannel) y en solo lectura: el fichero
     * con datos de hermanos nunca se escribe en el disco del servidor.
     * Si hay varias tablas, se elige la que tiene más columnas reconocibles.
     */
    private Tabla leerAccess(byte[] contenido) {
        try (Database bd = new DatabaseBuilder()
                .setChannel(MemFileChannel.newChannel(new ByteArrayInputStream(contenido), "r"))
                .setReadOnly(true)
               
                .open()) {
            List<Table> tablas = new ArrayList<>();
            for (String nombreTabla : bd.getTableNames()) {
                tablas.add(bd.getTable(nombreTabla));
            }
            if (tablas.isEmpty()) {
                throw new ReglaNegocioException("La base de datos de Access no tiene ninguna tabla.");
            }
            Table elegida = tablas.stream()
                    .max(Comparator.comparingLong(LectorTablas::columnasReconocidas)
                            .thenComparingInt(Table::getRowCount))
                    .orElseThrow();

            List<String> avisos = new ArrayList<>();
            if (tablas.size() > 1) {
                avisos.add("Se ha leído la tabla «" + elegida.getName() + "», que es la que parece contener el censo. "
                        + "Si no es la correcta, exporte la tabla adecuada a Excel y súbala.");
            }
            List<String> columnas = elegida.getColumns().stream().map(Column::getName).toList();
            List<List<String>> todas = new ArrayList<>();
            todas.add(columnas);
            for (com.healthmarketscience.jackcess.Row fila : elegida) {
                List<String> valores = new ArrayList<>(columnas.size());
                for (String columna : columnas) {
                    valores.add(textoAccess(fila.get(columna)));
                }
                todas.add(valores);
            }
            return construir("ACCESS", todas, avisos);
        } catch (ReglaNegocioException e) {
            throw e;
        } catch (Exception e) {
            throw new ReglaNegocioException("No se ha podido abrir la base de datos de Access. Si está protegida con "
                    + "contraseña, quítesela (o exporte la tabla a Excel) y vuelva a intentarlo.");
        }
    }

    private static long columnasReconocidas(Table tabla) {
        return tabla.getColumns().stream().filter(c -> CampoDestino.proponer(c.getName()).isPresent()).count();
    }

    /** Fechas en ISO; números sin ".0"; Sí/No como texto. */
    private static String textoAccess(Object valor) {
        return switch (valor) {
            case null -> "";
            case LocalDateTime f -> f.toLocalDate().toString();
            case Date f -> f.toInstant().atZone(ZoneId.systemDefault()).toLocalDate().toString();
            case Boolean b -> b ? "Sí" : "No";
            case Double d when d == Math.rint(d) && !d.isInfinite() -> String.valueOf(d.longValue());
            case Float d when d == Math.rint(d) && !d.isInfinite() -> String.valueOf(d.longValue());
            case BigDecimal d -> d.stripTrailingZeros().toPlainString();
            case byte[] ignorado -> ""; // fotos u objetos OLE: no se importan
            default -> valor.toString().strip();
        };
    }

    // ---- CSV ----

    private Tabla leerCsv(byte[] contenido) {
        List<String> avisos = new ArrayList<>();
        String texto = decodificar(contenido, avisos);
        if (texto.startsWith("﻿")) {
            texto = texto.substring(1);
        }
        char separador = detectarSeparador(texto);
        return construir("CSV", parsearCsv(texto, separador), avisos);
    }

    /**
     * Los CSV guardados con Excel en Windows suelen venir en Windows-1252, no en
     * UTF-8: si no es UTF-8 válido, se lee como Windows-1252 (así la ñ y las
     * tildes no se estropean).
     */
    private static String decodificar(byte[] contenido, List<String> avisos) {
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(contenido)).toString();
        } catch (CharacterCodingException e) {
            avisos.add("El fichero no estaba en UTF-8; se ha leído con la codificación de Windows (Windows-1252).");
            return new String(contenido, Charset.forName("windows-1252"));
        }
    }

    /** El separador más frecuente en la primera línea: ";" (Excel en español), "," o tabulador. */
    static char detectarSeparador(String texto) {
        int fin = texto.indexOf('\n');
        String primera = fin < 0 ? texto : texto.substring(0, fin);
        char mejor = ';';
        long maximo = -1;
        for (char c : new char[] {';', ',', '\t'}) {
            long veces = primera.chars().filter(x -> x == c).count();
            if (veces > maximo) {
                maximo = veces;
                mejor = c;
            }
        }
        return mejor;
    }

    /** CSV según RFC 4180: comillas, comillas dobles escapadas y saltos de línea dentro de comillas. */
    static List<List<String>> parsearCsv(String texto, char separador) {
        List<List<String>> filas = new ArrayList<>();
        List<String> fila = new ArrayList<>();
        StringBuilder campo = new StringBuilder();
        boolean entreComillas = false;
        for (int i = 0; i < texto.length(); i++) {
            char c = texto.charAt(i);
            if (entreComillas) {
                if (c == '"' && i + 1 < texto.length() && texto.charAt(i + 1) == '"') {
                    campo.append('"');
                    i++;
                } else if (c == '"') {
                    entreComillas = false;
                } else {
                    campo.append(c);
                }
            } else if (c == '"') {
                entreComillas = true;
            } else if (c == separador) {
                fila.add(campo.toString().strip());
                campo.setLength(0);
            } else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < texto.length() && texto.charAt(i + 1) == '\n') {
                    i++;
                }
                fila.add(campo.toString().strip());
                campo.setLength(0);
                filas.add(fila);
                fila = new ArrayList<>();
            } else {
                campo.append(c);
            }
        }
        if (campo.length() > 0 || !fila.isEmpty()) {
            fila.add(campo.toString().strip());
            filas.add(fila);
        }
        return filas;
    }

    // ---- Común ----

    private static Tabla construir(String formato, List<List<String>> todas, List<String> avisos) {
        List<List<String>> noVacias = todas.stream().filter(f -> f.stream().anyMatch(v -> !v.isBlank())).toList();
        if (noVacias.isEmpty()) {
            throw new ReglaNegocioException("El fichero está vacío.");
        }
        List<String> columnas = noVacias.getFirst().stream().map(String::strip).toList();
        List<List<String>> filas = noVacias.subList(1, noVacias.size());
        if (filas.isEmpty()) {
            throw new ReglaNegocioException("El fichero solo tiene la fila de cabeceras: no hay hermanos que importar.");
        }
        if (filas.size() > MAXIMO_FILAS) {
            throw new ReglaNegocioException("El fichero tiene más de " + MAXIMO_FILAS + " filas.");
        }
        return new Tabla(formato, columnas, filas, avisos);
    }
}
