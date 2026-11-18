package es.hermanus.censo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.ResultSet;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;

import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

import com.healthmarketscience.jackcess.ColumnBuilder;
import com.healthmarketscience.jackcess.DataType;
import com.healthmarketscience.jackcess.Database;
import com.healthmarketscience.jackcess.DatabaseBuilder;
import com.healthmarketscience.jackcess.DateTimeType;
import com.healthmarketscience.jackcess.Table;
import com.healthmarketscience.jackcess.TableBuilder;
import com.jayway.jsonpath.JsonPath;

import es.hermanus.PruebaIntegracion;

/**
 * Importación del censo desde CSV y Excel. Todos los datos son ficticios
 * (los DNI tienen la letra correcta, pero no corresponden a nadie).
 */
@DisplayName("Censo: importación desde Excel y CSV")
class ImportacionCensoTest extends PruebaIntegracion {

    private static final String BASE = "/api/h/test-importacion/importaciones/censo";
    private static final String BASE_ALTA = "/api/h/test-importacion-alta/importaciones/censo";
    private static final String SECRETARIO = "secretario-importacion@test.es";
    private static final String SECRETARIO_ALTA = "secretario-alta@test.es";
    private static final String TESORERO = "tesorero-importacion@test.es";

    /** Mapeo de las columnas del CSV de ejemplo: NUMEROH;NOMBRE;APELLIDOS;FECHALTA;FECHANAC;NIF;POSTAL. */
    private static final String OPCIONES = """
            {"mapeo": {"NUMERO_ORIGEN": 0, "NOMBRE": 1, "APELLIDOS": 2, "FECHA_ALTA": 3,
                       "FECHA_NACIMIENTO": 4, "DNI": 5, "CODIGO_POSTAL": 6},
             "convertirMayusculas": true}
            """;

    private static final String OPCIONES_ACCESS = """
            {"mapeo": {"NUMERO_ORIGEN": 0, "NOMBRE": 1, "APELLIDOS": 2, "FECHA_ALTA": 3, "CODIGO_POSTAL": 4},
             "convertirMayusculas": true}
            """;

    @Test
    @DisplayName("Analizar un CSV con ';' propone el mapeo a partir de los nombres de columna del Access")
    void analizarPropone() throws Exception {
        String csv = "NUMEROH;NOMBRE;APELLIDOS;FECHALTA;FECHANAC;NIF;POSTAL\n1;Ana;Ruiz Gil;01/02/1990;;;\n";

        mvc.perform(multipart(BASE + "/analizar").file(csv("censo.csv", csv, StandardCharsets.UTF_8))
                        .with(user(SECRETARIO)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.formato").value("CSV"))
                .andExpect(jsonPath("$.totalFilas").value(1))
                .andExpect(jsonPath("$.columnas[2].nombre").value("APELLIDOS"))
                .andExpect(jsonPath("$.columnas[2].ejemplos[0]").value("Ruiz Gil"))
                .andExpect(jsonPath("$.propuesta.NUMERO_ORIGEN").value(0))
                .andExpect(jsonPath("$.propuesta.APELLIDOS").value(2))
                .andExpect(jsonPath("$.propuesta.FECHA_ALTA").value(3))
                .andExpect(jsonPath("$.propuesta.DNI").value(5));
    }

    @Test
    @DisplayName("Validar detecta errores y avisos fila a fila, sin guardar datos personales en las incidencias")
    void validarInforma() throws Exception {
        // Fila 2: correcta. Fila 3: DNI con letra mala. Fila 4: sin nombre.
        // Fila 5: año con dos cifras + CP de 4 cifras + apellidos con partícula.
        // Fila 6: DNI repetido (el de la fila 2). Fila 7: fecha de alta 30/12/1899 (vacía en Access).
        String csv = """
                NUMEROH;NOMBRE;APELLIDOS;FECHALTA;FECHANAC;NIF;POSTAL
                1;ANA;RUIZ GIL;01/02/1960;1950-01-01;12345678Z;41001
                2;Luis;Pérez Mora;01/02/1961;;12345678A;
                3;;Gómez Sanz;01/02/1962;;;
                4;JOSÉ MARÍA;MARTÍN DE LA ROSA;01/03/63;;;4001
                5;Eva;Díaz Paz;01/02/1964;;12345678Z;
                6;Pío;Ruano Vela;30/12/1899;;;
                """;

        ResultActions r = mvc.perform(multipart(BASE + "/validar")
                        .file(csv("censo.csv", csv, StandardCharsets.UTF_8))
                        .file(opciones(OPCIONES))
                        .with(user(SECRETARIO)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("ANALIZADA"))
                .andExpect(jsonPath("$.total").value(6))
                .andExpect(jsonPath("$.validas").value(1))
                .andExpect(jsonPath("$.avisos").value(1))
                .andExpect(jsonPath("$.errores").value(4));

        String json = r.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(JsonPath.<Object>read(json, "$.filas[?(@.fila == 3)].incidencias[0].mensaje").toString()).contains("DNI");
        assertThat(JsonPath.<Object>read(json, "$.filas[?(@.fila == 4)].incidencias[0].mensaje").toString()).contains("nombre");
        assertThat(JsonPath.<Object>read(json, "$.filas[?(@.fila == 5)].nombre").toString()).contains("José María");
        assertThat(JsonPath.<Object>read(json, "$.filas[?(@.fila == 5)].apellidos").toString()).contains("Martín de la Rosa");
        assertThat(JsonPath.<Object>read(json, "$.filas[?(@.fila == 5)].incidencias[*].mensaje").toString()).contains("1963");
        assertThat(JsonPath.<Object>read(json, "$.filas[?(@.fila == 6)].incidencias[*].mensaje").toString())
                .contains("repetido en el fichero (también en la fila 2)");
        assertThat(JsonPath.<Object>read(json, "$.filas[?(@.fila == 7)].incidencias[*].mensaje").toString()).contains("1899");

        // Por debajo de la aplicación: las incidencias no llevan el DNI, y los datos están cifrados.
        String id = JsonPath.read(json, "$.id");
        try (Connection c = conexionAdministrador();
             ResultSet rs = c.createStatement().executeQuery(
                     "SELECT incidencias::text, datos_cifrados FROM importacion_fila WHERE importacion_id = '" + id + "'")) {
            while (rs.next()) {
                assertThat(rs.getString(1)).doesNotContain("12345678");
                assertThat(new String(rs.getBytes(2), StandardCharsets.ISO_8859_1)).doesNotContain("Ruiz");
            }
        }
    }

    @Test
    @DisplayName("Un CSV guardado desde Excel en Windows (Windows-1252) conserva las tildes y la ñ")
    void csvWindows1252() throws Exception {
        String csv = "NOMBRE;APELLIDOS;FECHALTA\nÍñigo;Muñoz Peña;05/05/2005\n";

        mvc.perform(multipart(BASE + "/validar")
                        .file(csv("censo.csv", csv, Charset.forName("windows-1252")))
                        .file(opciones("""
                                {"mapeo": {"NOMBRE": 0, "APELLIDOS": 1, "FECHA_ALTA": 2}, "convertirMayusculas": false}
                                """))
                        .with(user(SECRETARIO)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.validas").value(1))
                .andExpect(jsonPath("$.errores").value(0));
    }

    @Test
    @DisplayName("Con el censo vacío, avisa si el nº antiguo no cuadra con la antigüedad")
    void avisaNumeracionDistinta() throws Exception {
        // El nº 1 antiguo tiene una fecha posterior a la del nº 2: probablemente la fecha está mal.
        String csv = """
                NUMEROH;NOMBRE;APELLIDOS;FECHALTA
                1;Ana;Uno Uno;01/01/1990
                2;Berta;Dos Dos;01/01/1980
                """;

        mvc.perform(multipart(BASE + "/validar")
                        .file(csv("censo.csv", csv, StandardCharsets.UTF_8))
                        .file(opciones("""
                                {"mapeo": {"NUMERO_ORIGEN": 0, "NOMBRE": 1, "APELLIDOS": 2, "FECHA_ALTA": 3}}
                                """))
                        .with(user(SECRETARIO)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.avisos").value(2))
                .andExpect(jsonPath("$.filas[0].incidencias[0].mensaje", containsString("le corresponde el nº 2")));
    }

    @Test
    @DisplayName("Un Excel (.xlsx) con fechas de verdad y apellidos en dos columnas se lee bien")
    void validarExcel() throws Exception {
        byte[] xlsx;
        try (XSSFWorkbook libro = new XSSFWorkbook(); ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            Sheet hoja = libro.createSheet("Hermanos");
            CellStyle fecha = libro.createCellStyle();
            fecha.setDataFormat(libro.getCreationHelper().createDataFormat().getFormat("dd/mm/yyyy"));
            Row cabecera = hoja.createRow(0);
            String[] columnas = {"Nombre", "Primer apellido", "Segundo apellido", "Fecha de alta", "CP"};
            for (int i = 0; i < columnas.length; i++) cabecera.createCell(i).setCellValue(columnas[i]);
            Row fila = hoja.createRow(1);
            fila.createCell(0).setCellValue("Carmen");
            fila.createCell(1).setCellValue("de la Torre");
            fila.createCell(2).setCellValue("Vidal");
            fila.createCell(3).setCellValue(LocalDate.of(1999, 4, 30));
            fila.getCell(3).setCellStyle(fecha);
            fila.createCell(4).setCellValue(4001); // Excel guarda el CP como número y se come el 0
            libro.write(salida);
            xlsx = salida.toByteArray();
        }
        MockMultipartFile fichero = new MockMultipartFile("fichero", "censo.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", xlsx);

        mvc.perform(multipart(BASE + "/analizar").file(fichero).with(user(SECRETARIO)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.formato").value("XLSX"))
                .andExpect(jsonPath("$.propuesta.APELLIDO1").value(1))
                .andExpect(jsonPath("$.propuesta.APELLIDO2").value(2))
                .andExpect(jsonPath("$.columnas[3].ejemplos[0]").value("1999-04-30"));

        mvc.perform(multipart(BASE + "/validar").file(fichero)
                        .file(opciones("""
                                {"mapeo": {"NOMBRE": 0, "APELLIDO1": 1, "APELLIDO2": 2, "FECHA_ALTA": 3, "CODIGO_POSTAL": 4}}
                                """))
                        .with(user(SECRETARIO)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.validas").value(1))
                .andExpect(jsonPath("$.errores").value(0));
    }

    @Test
    @DisplayName("Una base de datos de Access (.accdb) se lee directamente, eligiendo la tabla del censo")
    void validarAccess() throws Exception {
        // La base de datos se crea en el propio test con Jackcess: no hay ficheros binarios en el repositorio.
        Path ruta = Files.createTempFile("censo-test", ".accdb");
        Files.delete(ruta);
               try (Database bd = new DatabaseBuilder(ruta.toFile())
                .setFileFormat(Database.FileFormat.V2010)
                .create()) {
            // Una tabla que NO es el censo, para comprobar que se elige la buena.
            new TableBuilder("CUOTAS").addColumn(new ColumnBuilder("CONCEPTO", DataType.TEXT)).toTable(bd).addRow("Anual");
            Table hermanos = new TableBuilder("HERMANOS")
                    .addColumn(new ColumnBuilder("NUMEROH", DataType.LONG))
                    .addColumn(new ColumnBuilder("NOMBRE", DataType.TEXT))
                    .addColumn(new ColumnBuilder("APELLIDOS", DataType.TEXT))
                    .addColumn(new ColumnBuilder("FECHALTA", DataType.SHORT_DATE_TIME))
                    .addColumn(new ColumnBuilder("POSTAL", DataType.TEXT))
                    .toTable(bd);
                       hermanos.addRow(1, "ANA", "RUIZ GIL", fecha(1970, 5, 1), "41001");
            // Access guarda las fechas vacías como 30/12/1899: esta fila no tiene fecha de alta real.
                      hermanos.addRow(2, "LUIS", "PÉREZ MORA", fecha(1899, 12, 30), "4001");
        }
        MockMultipartFile fichero = new MockMultipartFile("fichero", "censo.accdb", "application/msaccess",
                Files.readAllBytes(ruta));
        Files.delete(ruta);

        mvc.perform(multipart(BASE + "/analizar").file(fichero).with(user(SECRETARIO)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.formato").value("ACCESS"))
                .andExpect(jsonPath("$.totalFilas").value(2))
                .andExpect(jsonPath("$.avisos[0]", containsString("HERMANOS")))
                .andExpect(jsonPath("$.propuesta.NUMERO_ORIGEN").value(0))
                .andExpect(jsonPath("$.propuesta.FECHA_ALTA").value(3))
                .andExpect(jsonPath("$.columnas[0].ejemplos[0]").value("1"))
                .andExpect(jsonPath("$.columnas[3].ejemplos[0]").value("1970-05-01"));

        mvc.perform(multipart(BASE + "/validar").file(fichero).file(opciones(OPCIONES_ACCESS))
                        .with(user(SECRETARIO)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.formato").value("ACCESS"))
                .andExpect(jsonPath("$.validas").value(1))
                .andExpect(jsonPath("$.errores").value(1))
                .andExpect(jsonPath("$.filas[0].incidencias[0].mensaje", containsString("1899")));
    }

    @Test
    @DisplayName("Un fichero .mdb que no es una base de datos de Access se rechaza con un mensaje claro")
    void accessDanado() throws Exception {
        mvc.perform(multipart(BASE + "/analizar")
                        .file(new MockMultipartFile("fichero", "censo.mdb", "application/msaccess", "no soy Access".getBytes()))
                        .with(user(SECRETARIO)).with(csrf()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail", containsString("Access")));
    }

    @Test
    @DisplayName("Sin los campos obligatorios en el mapeo, se rechaza antes de validar")
    void mapeoIncompleto() throws Exception {
        mvc.perform(multipart(BASE + "/validar")
                        .file(csv("censo.csv", "NOMBRE;FECHALTA\nAna;01/01/2000\n", StandardCharsets.UTF_8))
                        .file(opciones("""
                                {"mapeo": {"NOMBRE": 0, "FECHA_ALTA": 1}}
                                """))
                        .with(user(SECRETARIO)).with(csrf()))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    @DisplayName("Solo Secretaría puede importar")
    void soloSecretaria() throws Exception {
        mvc.perform(multipart(BASE + "/analizar")
                        .file(csv("censo.csv", "NOMBRE\nAna\n", StandardCharsets.UTF_8))
                        .with(user(TESORERO)).with(csrf()))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Confirmar crea los hermanos sin errores, numerados por antigüedad y con el DNI cifrado")
    void confirmar() throws Exception {
        String csv = """
                NUMEROH;NOMBRE;APELLIDOS;FECHALTA;NIF
                2;Benito;Segundo Alto;01/01/1985;87654321X
                1;Amparo;Primera Alta;01/01/1975;
                3;;Sin Nombre;01/01/1995;
                """;
        String json = mvc.perform(multipart(BASE_ALTA + "/validar")
                        .file(csv("censo.csv", csv, StandardCharsets.UTF_8))
                        .file(opciones("""
                                {"mapeo": {"NUMERO_ORIGEN": 0, "NOMBRE": 1, "APELLIDOS": 2, "FECHA_ALTA": 3, "DNI": 4}}
                                """))
                        .with(user(SECRETARIO_ALTA)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.validas").value(2))
                .andExpect(jsonPath("$.errores").value(1))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String id = JsonPath.read(json, "$.id");

        mvc.perform(post(BASE_ALTA + "/" + id + "/confirmar").with(user(SECRETARIO_ALTA)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.importados").value(2));

        // Ya en el censo: Amparo (1975) es la nº 1 aunque venía en la segunda fila.
        mvc.perform(get("/api/h/test-importacion-alta/hermanos").with(user(SECRETARIO_ALTA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].nombreCompleto", containsString("Amparo")))
                .andExpect(jsonPath("$[0].numeroHermano").value(1))
                .andExpect(jsonPath("$[0].numeroRegistro").value(1))
                .andExpect(jsonPath("$[1].nombreCompleto", containsString("Benito")))
                .andExpect(jsonPath("$[1].numeroHermano").value(2));

        // Por debajo: el DNI está cifrado y el staging se ha borrado.
        try (Connection c = conexionAdministrador()) {
            ResultSet rs = c.createStatement().executeQuery(
                    "SELECT dni_cifrado FROM hermano WHERE nombre = 'Benito' AND hermandad_id = 'd0000000-0000-4000-8000-000000000002'");
            assertThat(rs.next()).isTrue();
            assertThat(new String(rs.getBytes(1), StandardCharsets.ISO_8859_1)).doesNotContain("87654321");
            ResultSet filas = c.createStatement().executeQuery(
                    "SELECT count(*) FROM importacion_fila WHERE importacion_id = '" + id + "'");
            filas.next();
            assertThat(filas.getInt(1)).isZero();
        }

        // No se puede confirmar dos veces.
        mvc.perform(post(BASE_ALTA + "/" + id + "/confirmar").with(user(SECRETARIO_ALTA)).with(csrf()))
                .andExpect(status().isUnprocessableEntity());

        // Volver a subir el mismo fichero: el DNI ya está en el censo.
        mvc.perform(multipart(BASE_ALTA + "/validar")
                        .file(csv("censo.csv", csv, StandardCharsets.UTF_8))
                        .file(opciones("""
                                {"mapeo": {"NUMERO_ORIGEN": 0, "NOMBRE": 1, "APELLIDOS": 2, "FECHA_ALTA": 3, "DNI": 4}}
                                """))
                        .with(user(SECRETARIO_ALTA)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.filas[*].incidencias[*].mensaje", hasItem(containsString("Ya hay un hermano con este DNI"))));
    }

    @Test
    @DisplayName("Otra hermandad no puede ver ni confirmar una importación ajena")
    void aislamiento() throws Exception {
        String json = mvc.perform(multipart(BASE + "/validar")
                        .file(csv("censo.csv", "NOMBRE;APELLIDOS;FECHALTA\nAna;Ruiz;01/01/2000\n", StandardCharsets.UTF_8))
                        .file(opciones("""
                                {"mapeo": {"NOMBRE": 0, "APELLIDOS": 1, "FECHA_ALTA": 2}}
                                """))
                        .with(user(SECRETARIO)).with(csrf()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String id = JsonPath.read(json, "$.id");

        mvc.perform(get(BASE_ALTA + "/" + id).with(user(SECRETARIO_ALTA)))
                .andExpect(status().isNotFound());
        mvc.perform(post(BASE_ALTA + "/" + id + "/confirmar").with(user(SECRETARIO_ALTA)).with(csrf()))
                .andExpect(status().isNotFound());

        // Y su dueño la cancela: deja de poder confirmarse.
        mvc.perform(post(BASE + "/" + id + "/cancelar").with(user(SECRETARIO)).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(get(BASE + "/" + id).with(user(SECRETARIO)))
                .andExpect(jsonPath("$.estado").value("CANCELADA"));
    }

    private static MockMultipartFile csv(String nombre, String contenido, Charset juego) {
        return new MockMultipartFile("fichero", nombre, "text/csv", contenido.getBytes(juego));
    }

    private static MockMultipartFile opciones(String json) {
        return new MockMultipartFile("opciones", "", MediaType.APPLICATION_JSON_VALUE, json.getBytes(StandardCharsets.UTF_8));
    }

    private static java.util.Date fecha(int anio, int mes, int dia) {
        return java.util.Date.from(LocalDate.of(anio, mes, dia).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant());
    }
}
