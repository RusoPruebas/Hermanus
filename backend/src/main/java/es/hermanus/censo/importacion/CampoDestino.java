package es.hermanus.censo.importacion;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Campos de Hermanus a los que se puede asignar una columna del fichero.
 * Los sinónimos permiten proponer el mapeo automáticamente (ya incluyen los
 * nombres de columna del Access de la cofradía: NOMBRE, APELLIDOS, FECHALTA...).
 */
public enum CampoDestino {
    NOMBRE("Nombre", "nombre", "nombres", "name"),
    APELLIDOS("Apellidos (juntos)", "apellidos"),
    APELLIDO1("Primer apellido", "apellido1", "primerapellido", "1apellido", "1erapellido"),
    APELLIDO2("Segundo apellido", "apellido2", "segundoapellido", "2apellido"),
    FECHA_ALTA("Fecha de alta", "fechalta", "fechaalta", "fechadealta", "alta", "fechaingreso", "ingreso"),
    FECHA_NACIMIENTO("Fecha de nacimiento", "fechanac", "fechanacimiento", "fechadenacimiento", "nacimiento"),
    DNI("DNI / NIE", "nif", "dni", "nie", "documento"),
    TELEFONO_MOVIL("Móvil", "movil", "celular", "telefonomovil"),
    TELEFONO_FIJO("Teléfono fijo", "telefono", "tlf", "tfno", "fijo", "telefonofijo"),
    EMAIL("Correo electrónico", "email", "correo", "mail", "correoelectronico"),
    CALLE("Domicilio", "domicilio", "direccion", "calle"),
    CODIGO_POSTAL("Código postal", "postal", "cp", "codigopostal"),
    LOCALIDAD("Localidad", "poblacion", "localidad", "municipio", "ciudad"),
    PROVINCIA("Provincia", "provincia"),
    NUMERO_ORIGEN("Nº de hermano en el sistema antiguo", "numeroh", "numero", "num", "numerohermano", "nhermano", "n"),
    LIBRO("Libro de registro", "libro"),
    FOLIO("Folio", "folio"),
    ORDEN("Nº de orden en el libro", "norden", "orden", "numeroorden");

    private final String etiqueta;
    private final List<String> sinonimos;

    CampoDestino(String etiqueta, String... sinonimos) {
        this.etiqueta = etiqueta;
        this.sinonimos = List.of(sinonimos);
    }

    public String etiqueta() {
        return etiqueta;
    }

    /** Propone un campo para un nombre de columna ("FECHALTA", "Fecha de alta", "Teléfono"...). */
    public static Optional<CampoDestino> proponer(String columna) {
        String clave = normalizar(columna);
        return Arrays.stream(values()).filter(c -> c.sinonimos.contains(clave)).findFirst();
    }

    static String normalizar(String texto) {
        return Normalizer.normalize(texto == null ? "" : texto, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]", "");
    }
}
