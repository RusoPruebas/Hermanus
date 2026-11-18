package es.hermanus.censo.importacion;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Normaliza y valida UNA fila del fichero. No tiene dependencias de Spring ni
 * de base de datos: es lógica pura, fácil de probar. Las comprobaciones que
 * miran otras filas o el censo (duplicados) las hace el servicio.
 *
 * <p>Errores = la fila no se importa. Avisos = se importa, pero conviene revisarla.
 */
public final class NormalizadorFila {

    public enum Nivel { ERROR, AVISO }

    /** Sin datos personales: solo el campo y un mensaje fijo. */
    public record Incidencia(String campo, Nivel nivel, String mensaje) {
    }

    public record FilaNormalizada(Map<CampoDestino, String> valores, List<Incidencia> incidencias) {

        public boolean tieneErrores() {
            return incidencias.stream().anyMatch(i -> i.nivel() == Nivel.ERROR);
        }

        public String resultado() {
            if (tieneErrores()) return "ERROR";
            return incidencias.isEmpty() ? "VALIDA" : "AVISO";
        }

        public String valor(CampoDestino campo) {
            return valores.get(campo);
        }
    }

    private static final String LETRAS_DNI = "TRWAGMYFPDXBNJZSQVHLCKE";
    private static final Pattern FORMATO_DNI = Pattern.compile("^[XYZ]?\\d{7,8}[A-Z]$");
    private static final Pattern FECHA_ISO = Pattern.compile("^(\\d{4})-(\\d{1,2})-(\\d{1,2})(?:[ T].*)?$");
    private static final Pattern FECHA_ES = Pattern.compile("^(\\d{1,2})[/.-](\\d{1,2})[/.-](\\d{2}|\\d{4})(?:\\s.*)?$");
    private static final Pattern TELEFONO = Pattern.compile("^\\+?\\d{9,15}$");
    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private static final Set<String> PARTICULAS = Set.of("de", "del", "la", "las", "los", "y", "san", "santa", "e");
    /** Access guarda a veces las fechas vacías como 30/12/1899. */
    private static final LocalDate FECHA_VACIA_ACCESS = LocalDate.of(1899, 12, 30);

    private final LocalDate hoy;
    private final boolean convertirMayusculas;

    public NormalizadorFila(LocalDate hoy, boolean convertirMayusculas) {
        this.hoy = hoy;
        this.convertirMayusculas = convertirMayusculas;
    }

    public FilaNormalizada normalizar(List<String> fila, Map<CampoDestino, Integer> mapeo) {
        Map<CampoDestino, String> v = new EnumMap<>(CampoDestino.class);
        List<Incidencia> inc = new ArrayList<>();

        // Nombre y apellidos
        String nombre = nombrePropio(celda(fila, mapeo, CampoDestino.NOMBRE));
        if (nombre == null) {
            inc.add(new Incidencia("nombre", Nivel.ERROR, "Falta el nombre."));
        }
        v.put(CampoDestino.NOMBRE, nombre);
        apellidos(fila, mapeo, v, inc);

        // Fechas
        LocalDate alta = fecha(celda(fila, mapeo, CampoDestino.FECHA_ALTA), "fecha de alta", inc);
        if (alta == null && inc.stream().noneMatch(i -> i.campo().equals("fecha de alta"))) {
            inc.add(new Incidencia("fecha de alta", Nivel.ERROR, "Falta la fecha de alta."));
        } else if (alta != null && alta.isAfter(hoy)) {
            inc.add(new Incidencia("fecha de alta", Nivel.ERROR, "La fecha de alta es futura."));
            alta = null;
        }
        v.put(CampoDestino.FECHA_ALTA, alta == null ? null : alta.toString());

        LocalDate nacimiento = fecha(celda(fila, mapeo, CampoDestino.FECHA_NACIMIENTO), "fecha de nacimiento", inc);
        if (nacimiento != null && alta != null && nacimiento.isAfter(alta)) {
            inc.add(new Incidencia("fecha de nacimiento", Nivel.ERROR, "La fecha de nacimiento es posterior a la de alta."));
        }
        v.put(CampoDestino.FECHA_NACIMIENTO, nacimiento == null ? null : nacimiento.toString());

        // DNI
        String dni = celda(fila, mapeo, CampoDestino.DNI);
        if (dni != null) {
            String limpio = dni.replaceAll("[\\s.\\-]", "").toUpperCase(Locale.ROOT);
            if (dniValido(limpio)) {
                v.put(CampoDestino.DNI, limpio);
            } else {
                inc.add(new Incidencia("DNI", Nivel.ERROR, "El DNI o NIE no es válido (revise los números y la letra)."));
            }
        }

        // Contacto: si el formato es raro, se avisa y no se importa ese dato (el resto sí).
        v.put(CampoDestino.TELEFONO_MOVIL, telefono(celda(fila, mapeo, CampoDestino.TELEFONO_MOVIL), "móvil", inc));
        v.put(CampoDestino.TELEFONO_FIJO, telefono(celda(fila, mapeo, CampoDestino.TELEFONO_FIJO), "teléfono fijo", inc));
        String email = celda(fila, mapeo, CampoDestino.EMAIL);
        if (email != null && !EMAIL.matcher(email).matches()) {
            inc.add(new Incidencia("correo", Nivel.AVISO, "El correo no parece válido y no se importará."));
            email = null;
        }
        v.put(CampoDestino.EMAIL, email == null ? null : email.toLowerCase(Locale.ROOT));

        // Dirección
        v.put(CampoDestino.CALLE, celda(fila, mapeo, CampoDestino.CALLE));
        v.put(CampoDestino.CODIGO_POSTAL, codigoPostal(celda(fila, mapeo, CampoDestino.CODIGO_POSTAL), inc));
        v.put(CampoDestino.LOCALIDAD, nombrePropio(celda(fila, mapeo, CampoDestino.LOCALIDAD)));
        v.put(CampoDestino.PROVINCIA, nombrePropio(celda(fila, mapeo, CampoDestino.PROVINCIA)));

        // Datos del sistema antiguo
        String numero = celda(fila, mapeo, CampoDestino.NUMERO_ORIGEN);
        if (numero != null && !numero.matches("\\d+")) {
            inc.add(new Incidencia("nº antiguo", Nivel.AVISO, "El número de hermano antiguo no es un número y se ignorará."));
            numero = null;
        }
        v.put(CampoDestino.NUMERO_ORIGEN, numero);
        v.put(CampoDestino.LIBRO, celda(fila, mapeo, CampoDestino.LIBRO));
        v.put(CampoDestino.FOLIO, celda(fila, mapeo, CampoDestino.FOLIO));
        v.put(CampoDestino.ORDEN, celda(fila, mapeo, CampoDestino.ORDEN));

        return new FilaNormalizada(v, inc);
    }

    // ---- Apellidos ----

    private void apellidos(List<String> fila, Map<CampoDestino, Integer> mapeo,
                           Map<CampoDestino, String> v, List<Incidencia> inc) {
        String ap1 = nombrePropio(celda(fila, mapeo, CampoDestino.APELLIDO1));
        String ap2 = nombrePropio(celda(fila, mapeo, CampoDestino.APELLIDO2));
        String juntos = nombrePropio(celda(fila, mapeo, CampoDestino.APELLIDOS));
        if (ap1 == null && juntos != null) {
            List<String> grupos = separarApellidos(juntos);
            ap1 = grupos.get(0);
            ap2 = grupos.size() > 1 ? String.join(" ", grupos.subList(1, grupos.size())) : null;
            if (grupos.size() > 2) {
                inc.add(new Incidencia("apellidos", Nivel.AVISO,
                        "Los apellidos tienen más de dos partes; se ha tomado la primera como primer apellido. Revíselo."));
            }
        }
        if (ap1 == null) {
            inc.add(new Incidencia("apellidos", Nivel.ERROR, "Falta el primer apellido."));
        }
        v.put(CampoDestino.APELLIDO1, ap1);
        v.put(CampoDestino.APELLIDO2, ap2);
    }

    /**
     * Agrupa los apellidos teniendo en cuenta las partículas:
     * "Martín de la Rosa" → ["Martín", "de la Rosa"]; "García Pérez" → ["García", "Pérez"].
     */
    static List<String> separarApellidos(String apellidos) {
        List<String> grupos = new ArrayList<>();
        StringBuilder actual = new StringBuilder();
        for (String palabra : apellidos.strip().split("\\s+")) {
            if (!actual.isEmpty()) actual.append(' ');
            actual.append(palabra);
            if (!PARTICULAS.contains(palabra.toLowerCase(Locale.ROOT))) {
                grupos.add(actual.toString());
                actual.setLength(0);
            }
        }
        if (!actual.isEmpty()) {
            if (grupos.isEmpty()) grupos.add(actual.toString());
            else grupos.set(grupos.size() - 1, grupos.getLast() + " " + actual);
        }
        return grupos;
    }

    // ---- Fechas ----

    /** Admite fechas ISO (de Excel) y dd/mm/aaaa. Con año de dos cifras, avisa. */
    private LocalDate fecha(String valor, String campo, List<Incidencia> inc) {
        if (valor == null) return null;
        try {
            Matcher iso = FECHA_ISO.matcher(valor);
            Matcher es = FECHA_ES.matcher(valor);
            LocalDate f;
            if (iso.matches()) {
                f = LocalDate.of(Integer.parseInt(iso.group(1)), Integer.parseInt(iso.group(2)), Integer.parseInt(iso.group(3)));
            } else if (es.matches()) {
                int anio = Integer.parseInt(es.group(3));
                if (es.group(3).length() == 2) {
                    int siglo = anio <= hoy.getYear() % 100 ? 2000 : 1900;
                    anio += siglo;
                    inc.add(new Incidencia(campo, Nivel.AVISO,
                            "El año está escrito con dos cifras; se ha interpretado como " + anio + ". Compruébelo."));
                }
                f = LocalDate.of(anio, Integer.parseInt(es.group(2)), Integer.parseInt(es.group(1)));
            } else {
                inc.add(new Incidencia(campo, campo.equals("fecha de alta") ? Nivel.ERROR : Nivel.AVISO,
                        "La " + campo + " no tiene un formato reconocible (use dd/mm/aaaa)."));
                return null;
            }
            if (f.equals(FECHA_VACIA_ACCESS)) {
                inc.add(new Incidencia(campo, campo.equals("fecha de alta") ? Nivel.ERROR : Nivel.AVISO,
                        "La " + campo + " está vacía en el programa antiguo (30/12/1899)."));
                return null;
            }
            return f;
        } catch (DateTimeException | NumberFormatException e) {
            inc.add(new Incidencia(campo, campo.equals("fecha de alta") ? Nivel.ERROR : Nivel.AVISO,
                    "La " + campo + " no es una fecha válida."));
            return null;
        }
    }

    // ---- Otros ----

    private static String telefono(String valor, String campo, List<Incidencia> inc) {
        if (valor == null) return null;
        String limpio = valor.replaceAll("[\\s.\\-()]", "");
        if (limpio.startsWith("00")) limpio = "+" + limpio.substring(2);
        if (!TELEFONO.matcher(limpio).matches()) {
            inc.add(new Incidencia(campo, Nivel.AVISO, "El " + campo + " no parece válido y no se importará."));
            return null;
        }
        return limpio;
    }

    /** Excel suele convertir "04001" en 4001: se rellena con ceros a la izquierda. */
    private static String codigoPostal(String valor, List<Incidencia> inc) {
        if (valor == null) return null;
        String limpio = valor.replaceAll("\\s", "");
        if (limpio.matches("\\d{4}")) {
            return "0" + limpio;
        }
        if (!limpio.matches("\\d{5}")) {
            inc.add(new Incidencia("código postal", Nivel.AVISO, "El código postal no tiene 5 cifras; se importa tal cual."));
        }
        return limpio;
    }

    static boolean dniValido(String dni) {
        if (!FORMATO_DNI.matcher(dni).matches()) return false;
        String numero = dni.substring(0, dni.length() - 1).replace('X', '0').replace('Y', '1').replace('Z', '2');
        return LETRAS_DNI.charAt((int) (Long.parseLong(numero) % 23)) == dni.charAt(dni.length() - 1);
    }

    /** Solo si se ha pedido y el texto está ENTERO en mayúsculas: "MARTÍN DE LA ROSA" → "Martín de la Rosa". */
    String nombrePropio(String valor) {
        if (valor == null || !convertirMayusculas || !valor.equals(valor.toUpperCase(Locale.ROOT))) {
            return valor;
        }
        String[] palabras = valor.toLowerCase(Locale.ROOT).split(" ");
        StringBuilder r = new StringBuilder();
        for (int i = 0; i < palabras.length; i++) {
            String p = palabras[i];
            if (i > 0) r.append(' ');
            if (i > 0 && PARTICULAS.contains(p)) {
                r.append(p);
            } else {
                r.append(capitalizar(p));
            }
        }
        return r.toString();
    }

    private static String capitalizar(String palabra) {
        // "garcía-pérez" → "García-Pérez"
        StringBuilder r = new StringBuilder();
        boolean siguienteMayuscula = true;
        for (char c : palabra.toCharArray()) {
            r.append(siguienteMayuscula ? Character.toUpperCase(c) : c);
            siguienteMayuscula = c == '-' || c == '\'';
        }
        return r.toString();
    }

    private static String celda(List<String> fila, Map<CampoDestino, Integer> mapeo, CampoDestino campo) {
        Integer columna = mapeo.get(campo);
        if (columna == null || columna < 0 || columna >= fila.size()) return null;
        String valor = fila.get(columna).strip().replaceAll("\\s+", " ");
        return valor.isEmpty() ? null : valor;
    }
}
