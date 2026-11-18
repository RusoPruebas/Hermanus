package es.hermanus.censo.importacion;

import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import es.hermanus.censo.dominio.Hermano;
import es.hermanus.censo.importacion.ImportacionSql.Cabecera;
import es.hermanus.censo.importacion.ImportacionSql.ClavePersona;
import es.hermanus.censo.importacion.ImportacionSql.FilaGuardada;
import es.hermanus.censo.importacion.LectorTablas.Tabla;
import es.hermanus.censo.importacion.NormalizadorFila.FilaNormalizada;
import es.hermanus.censo.importacion.NormalizadorFila.Incidencia;
import es.hermanus.censo.importacion.NormalizadorFila.Nivel;
import es.hermanus.censo.persistencia.HermanoRepository;
import es.hermanus.censo.persistencia.MovimientosCenso;
import es.hermanus.censo.servicio.DatosProtegidosHermano;
import es.hermanus.censo.servicio.FichaHermanoService.Direccion;
import es.hermanus.comun.auditoria.Auditoria;
import es.hermanus.comun.auditoria.Auditoria.Accion;
import es.hermanus.comun.cifrado.Cifrador;
import es.hermanus.comun.error.RecursoNoEncontradoException;
import es.hermanus.comun.error.ReglaNegocioException;
import es.hermanus.comun.numeracion.Contadores;
import es.hermanus.comun.seguridad.Permisos;
import es.hermanus.comun.seguridad.Rol;

/**
 * Importación del censo desde Excel o CSV en tres pasos:
 * <ol>
 *   <li><b>analizar</b>: lee el fichero y propone a qué campo va cada columna. No guarda nada.</li>
 *   <li><b>validar</b>: con el mapeo elegido, revisa fila a fila y guarda el resultado cifrado
 *       (staging). Devuelve el informe de errores y avisos.</li>
 *   <li><b>confirmar</b>: crea los hermanos de las filas sin errores y borra el staging.</li>
 * </ol>
 * Solo Secretaría. Las incidencias no contienen datos personales; los datos de cada fila
 * están cifrados y se borran al confirmar, cancelar o caducar (7 días).
 */
@Service
public class ImportacionCensoService {

    private static final int EJEMPLOS_POR_COLUMNA = 3;
    private static final Set<String> IMPORTABLES = Set.of("VALIDA", "AVISO");

    public record Columna(int indice, String nombre, List<String> ejemplos) {
    }

    public record CampoDisponible(CampoDestino campo, String etiqueta, boolean obligatorio) {
    }

    public record Analisis(String nombreFichero, String formato, int totalFilas, List<Columna> columnas,
                           Map<CampoDestino, Integer> propuesta, List<CampoDisponible> campos, List<String> avisos) {
    }

    /**
     * "convertirMayusculas" es Boolean (no boolean) a propósito: Jackson 3 rechaza el JSON
     * si falta un campo primitivo. Si no viene, no se convierte.
     */
    public record OpcionesValidacion(Map<CampoDestino, Integer> mapeo, Boolean convertirMayusculas) {

        public boolean conMayusculasConvertidas() {
            return Boolean.TRUE.equals(convertirMayusculas);
        }
    }

    public record FilaInforme(int fila, String resultado, String nombre, String apellidos, LocalDate fechaAlta,
                              List<Incidencia> incidencias) {
    }

    public record Informe(UUID id, String estado, String nombreFichero, String formato,
                          int total, int validas, int avisos, int errores,
                          OffsetDateTime caducaEn, OffsetDateTime confirmadaEn, List<FilaInforme> filas) {
    }

    public record ResultadoConfirmacion(int importados) {
    }

    private final LectorTablas lector;
    private final ImportacionSql sql;
    private final Cifrador cifrador;
    private final DatosProtegidosHermano datosProtegidos;
    private final HermanoRepository hermanos;
    private final MovimientosCenso movimientos;
    private final Contadores contadores;
    private final Auditoria auditoria;

    public ImportacionCensoService(LectorTablas lector, ImportacionSql sql, Cifrador cifrador,
                                   DatosProtegidosHermano datosProtegidos, HermanoRepository hermanos,
                                   MovimientosCenso movimientos, Contadores contadores, Auditoria auditoria) {
        this.lector = lector;
        this.sql = sql;
        this.cifrador = cifrador;
        this.datosProtegidos = datosProtegidos;
        this.hermanos = hermanos;
        this.movimientos = movimientos;
        this.contadores = contadores;
        this.auditoria = auditoria;
    }

    // ---- Paso 1 ----

    public Analisis analizar(MultipartFile fichero) {
        Permisos.exigirRol(Rol.SECRETARIO);
        Tabla tabla = leer(fichero);

        List<Columna> columnas = new ArrayList<>();
        Map<CampoDestino, Integer> propuesta = new EnumMap<>(CampoDestino.class);
        for (int c = 0; c < tabla.columnas().size(); c++) {
            String nombre = tabla.columnas().get(c);
            columnas.add(new Columna(c, nombre, ejemplos(tabla, c)));
            int indice = c;
            // Si dos columnas apuntan al mismo campo, se queda la primera.
            CampoDestino.proponer(nombre).ifPresent(campo -> propuesta.putIfAbsent(campo, indice));
        }
        // "Apellidos" juntos y separados a la vez sería ambiguo: mandan los separados.
        if (propuesta.containsKey(CampoDestino.APELLIDO1)) {
            propuesta.remove(CampoDestino.APELLIDOS);
        }
        List<CampoDisponible> campos = List.of(CampoDestino.values()).stream()
                .map(c -> new CampoDisponible(c, c.etiqueta(), obligatorio(c)))
                .toList();
        return new Analisis(fichero.getOriginalFilename(), tabla.formato(), tabla.filas().size(),
                columnas, propuesta, campos, tabla.avisos());
    }

    // ---- Paso 2 ----

    @Transactional
    public Informe validar(MultipartFile fichero, OpcionesValidacion opciones, String emailUsuario) {
        Permisos.exigirRol(Rol.SECRETARIO);
        UUID hermandad = Permisos.hermandadActiva();
        Tabla tabla = leer(fichero);
        Map<CampoDestino, Integer> mapeo = comprobarMapeo(opciones, tabla.columnas().size());

        NormalizadorFila normalizador = new NormalizadorFila(LocalDate.now(), opciones.conMayusculasConvertidas());
        List<FilaNormalizada> filas = new ArrayList<>();
        for (List<String> fila : tabla.filas()) {
            filas.add(normalizador.normalizar(fila, mapeo));
        }
        List<List<Incidencia>> extra = comprobarDuplicados(filas);
        if (sql.hermanosEnCenso() == 0) {
            compararNumeracion(filas, extra);
        }

        int validas = 0;
        int avisos = 0;
        int errores = 0;
        List<String> resultados = new ArrayList<>();
        List<List<Incidencia>> todas = new ArrayList<>();
        for (int i = 0; i < filas.size(); i++) {
            List<Incidencia> inc = new ArrayList<>(filas.get(i).incidencias());
            inc.addAll(extra.get(i));
            String resultado = inc.stream().anyMatch(x -> x.nivel() == Nivel.ERROR) ? "ERROR"
                    : inc.isEmpty() ? "VALIDA" : "AVISO";
            switch (resultado) {
                case "VALIDA" -> validas++;
                case "AVISO" -> avisos++;
                default -> errores++;
            }
            resultados.add(resultado);
            todas.add(inc);
        }

        UUID id = sql.crear(hermandad, tabla.formato(), nombreFichero(fichero), mapeoJson(mapeo, tabla.columnas()),
                filas.size(), validas, avisos, errores, emailUsuario);
        for (int i = 0; i < filas.size(); i++) {
            byte[] datos = cifrador.cifrar(serializar(filas.get(i).valores()), contexto(hermandad, id));
            sql.insertarFila(hermandad, id, numeroFila(i), datos, resultados.get(i), Json.incidencias(todas.get(i)));
        }
        return informe(id);
    }

    // ---- Consulta ----

    @Transactional(readOnly = true)
    public Informe informe(UUID id) {
        Permisos.exigirRol(Rol.SECRETARIO);
        UUID hermandad = Permisos.hermandadActiva();
        Cabecera c = sql.cabecera(id).orElseThrow(() -> new RecursoNoEncontradoException("Importación no encontrada."));

        Map<Integer, List<Incidencia>> incidencias = sql.incidencias(id).stream().collect(Collectors.groupingBy(
                ImportacionSql.IncidenciaGuardada::numFila, LinkedHashMap::new,
                Collectors.mapping(i -> new Incidencia(i.campo(), Nivel.valueOf(i.nivel()), i.mensaje()),
                        Collectors.toList())));
        // Solo las filas con algo que revisar: las válidas no aportan nada al informe.
        List<FilaInforme> filas = sql.filas(id, Set.of("AVISO", "ERROR")).stream().map(f -> {
            Map<CampoDestino, String> v = deserializar(cifrador.descifrar(f.datosCifrados(), contexto(hermandad, id)));
            String apellidos = String.join(" ", noNulo(v.get(CampoDestino.APELLIDO1)),
                    noNulo(v.get(CampoDestino.APELLIDO2))).strip();
            String alta = v.get(CampoDestino.FECHA_ALTA);
            return new FilaInforme(f.numFila(), f.resultado(), v.get(CampoDestino.NOMBRE), apellidos,
                    alta == null ? null : LocalDate.parse(alta), incidencias.getOrDefault(f.numFila(), List.of()));
        }).toList();

        return new Informe(c.id(), c.estado(), c.nombreFichero(), c.formato(), c.total(), c.validas(),
                c.avisos(), c.errores(), c.caducaEn(), c.confirmadaEn(), filas);
    }

    // ---- Paso 3 ----

    @Transactional
    public ResultadoConfirmacion confirmar(UUID id, String emailUsuario) {
        Permisos.exigirRol(Rol.SECRETARIO);
        UUID hermandad = Permisos.hermandadActiva();
        Cabecera c = abierta(id);

        record Pendiente(int fila, Map<CampoDestino, String> v) {
            LocalDate alta() { return LocalDate.parse(v.get(CampoDestino.FECHA_ALTA)); }
            Integer numeroOrigen() { return entero(v.get(CampoDestino.NUMERO_ORIGEN)); }
        }
        List<Pendiente> pendientes = new ArrayList<>(sql.filas(id, IMPORTABLES).stream()
                .map(f -> new Pendiente(f.numFila(),
                        deserializar(cifrador.descifrar(f.datosCifrados(), contexto(hermandad, id)))))
                .toList());
        if (pendientes.isEmpty()) {
            throw new ReglaNegocioException("No hay ninguna fila sin errores que importar.");
        }

        // Desde la validación alguien ha podido dar de alta a mano a la misma persona.
        Set<ByteBuffer> existentes = sql.indicesDni();
        for (Pendiente p : pendientes) {
            String dni = p.v().get(CampoDestino.DNI);
            if (dni != null && existentes.contains(ByteBuffer.wrap(datosProtegidos.indiceDni(dni)))) {
                throw new ReglaNegocioException("El DNI de la fila " + p.fila()
                        + " ya está en el censo (se ha dado de alta después de validar). Vuelva a validar el fichero.");
            }
        }

        // El nº de registro sigue el orden de antigüedad: así el nº de hermano coincide con el del libro.
        pendientes.sort(Comparator.comparing(Pendiente::alta)
                .thenComparing(Pendiente::numeroOrigen, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(Pendiente::fila));
        int numero = contadores.reservar("HERMANO", pendientes.size());

        List<Hermano> nuevos = new ArrayList<>();
        for (Pendiente p : pendientes) {
            Map<CampoDestino, String> v = p.v();
            String nacimiento = v.get(CampoDestino.FECHA_NACIMIENTO);
            Hermano h = Hermano.alta(hermandad, numero++, v.get(CampoDestino.NOMBRE), v.get(CampoDestino.APELLIDO1),
                    v.get(CampoDestino.APELLIDO2), nacimiento == null ? null : LocalDate.parse(nacimiento), p.alta());
            h.establecerDatosProtegidos(datosProtegidos.construir(v.get(CampoDestino.DNI), v.get(CampoDestino.EMAIL),
                    v.get(CampoDestino.TELEFONO_MOVIL), v.get(CampoDestino.TELEFONO_FIJO),
                    new Direccion(v.get(CampoDestino.CALLE), v.get(CampoDestino.CODIGO_POSTAL),
                            v.get(CampoDestino.LOCALIDAD), v.get(CampoDestino.PROVINCIA))));
            h.establecerReferenciaLibro(v.get(CampoDestino.LIBRO), v.get(CampoDestino.FOLIO), v.get(CampoDestino.ORDEN));
            nuevos.add(h);
        }
        // saveAllAndFlush: los INSERT deben existir antes de apuntar los movimientos (clave foránea).
        hermanos.saveAllAndFlush(nuevos);
        for (Hermano h : nuevos) {
            movimientos.registrarAlta(hermandad, h.getId(), h.getFechaAlta(), emailUsuario);
        }

        sql.finalizar(id, "CONFIRMADA");
        auditoria.registrar(Accion.IMPORTACION, "IMPORTACION", c.id(),
                List.of("censo", c.formato(), nuevos.size() + " hermanos"));
        return new ResultadoConfirmacion(nuevos.size());
    }

    @Transactional
    public void cancelar(UUID id) {
        Permisos.exigirRol(Rol.SECRETARIO);
        abierta(id);
        sql.finalizar(id, "CANCELADA");
    }

    // ---- Comprobaciones entre filas ----

    /** DNI repetido (error) y misma persona con mismo nacimiento (aviso), en el fichero y en el censo. */
    private List<List<Incidencia>> comprobarDuplicados(List<FilaNormalizada> filas) {
        Set<ByteBuffer> dniCenso = sql.indicesDni();
        Set<ClavePersona> personasCenso = sql.personasConNacimiento();
        Map<String, Integer> dniFichero = new HashMap<>();
        Map<ClavePersona, Integer> personasFichero = new HashMap<>();

        List<List<Incidencia>> extra = new ArrayList<>();
        for (int i = 0; i < filas.size(); i++) {
            List<Incidencia> inc = new ArrayList<>();
            FilaNormalizada f = filas.get(i);
            String dni = f.valor(CampoDestino.DNI);
            if (dni != null) {
                Integer anterior = dniFichero.putIfAbsent(dni, i);
                if (anterior != null) {
                    inc.add(new Incidencia("DNI", Nivel.ERROR,
                            "El DNI está repetido en el fichero (también en la fila " + numeroFila(anterior) + ")."));
                } else if (dniCenso.contains(ByteBuffer.wrap(datosProtegidos.indiceDni(dni)))) {
                    inc.add(new Incidencia("DNI", Nivel.ERROR, "Ya hay un hermano con este DNI en el censo."));
                }
            }
            String nombre = f.valor(CampoDestino.NOMBRE);
            String ap1 = f.valor(CampoDestino.APELLIDO1);
            String nacimiento = f.valor(CampoDestino.FECHA_NACIMIENTO);
            if (nombre != null && ap1 != null && nacimiento != null) {
                ClavePersona clave = ClavePersona.de(nombre, ap1, f.valor(CampoDestino.APELLIDO2), LocalDate.parse(nacimiento));
                Integer anterior = personasFichero.putIfAbsent(clave, i);
                if (anterior != null) {
                    inc.add(new Incidencia("nombre", Nivel.AVISO, "Posible duplicado: mismo nombre y nacimiento que la fila "
                            + numeroFila(anterior) + "."));
                } else if (personasCenso.contains(clave)) {
                    inc.add(new Incidencia("nombre", Nivel.AVISO,
                            "Posible duplicado: ya hay en el censo alguien con el mismo nombre y nacimiento."));
                }
            }
            extra.add(inc);
        }
        return extra;
    }

    /**
     * Con el censo vacío, el nº de hermano que tendrá cada fila es su puesto por antigüedad.
     * Si no coincide con el del programa antiguo, se avisa: suele indicar una fecha mal escrita.
     */
    private static void compararNumeracion(List<FilaNormalizada> filas, List<List<Incidencia>> extra) {
        record Puesto(int indice, LocalDate alta, Integer numeroOrigen) {
        }
        List<Puesto> puestos = new ArrayList<>();
        for (int i = 0; i < filas.size(); i++) {
            FilaNormalizada f = filas.get(i);
            boolean conError = f.tieneErrores() || extra.get(i).stream().anyMatch(x -> x.nivel() == Nivel.ERROR);
            if (!conError) {
                puestos.add(new Puesto(i, LocalDate.parse(f.valor(CampoDestino.FECHA_ALTA)),
                        entero(f.valor(CampoDestino.NUMERO_ORIGEN))));
            }
        }
        puestos.sort(Comparator.comparing(Puesto::alta)
                .thenComparing(Puesto::numeroOrigen, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(Puesto::indice));
        for (int n = 0; n < puestos.size(); n++) {
            Puesto p = puestos.get(n);
            if (p.numeroOrigen() != null && p.numeroOrigen() != n + 1) {
                extra.get(p.indice()).add(new Incidencia("nº antiguo", Nivel.AVISO,
                        "Por su fecha de alta le corresponde el nº " + (n + 1) + ", pero en el programa antiguo tenía el "
                                + p.numeroOrigen() + ". Revise la fecha de alta."));
            }
        }
    }

    // ---- Utilidades ----

    private Tabla leer(MultipartFile fichero) {
        if (fichero == null || fichero.isEmpty()) {
            throw new ReglaNegocioException("No se ha recibido ningún fichero.");
        }
        try {
            Tabla tabla = lector.leer(fichero.getOriginalFilename(), fichero.getBytes());
            if (tabla.filas().isEmpty()) {
                throw new ReglaNegocioException("El fichero no tiene filas de datos debajo de la cabecera.");
            }
            return tabla;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private Cabecera abierta(UUID id) {
        Cabecera c = sql.cabeceraParaActualizar(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("Importación no encontrada."));
        if (!c.estado().equals("ANALIZADA")) {
            throw new ReglaNegocioException("Esta importación ya está " + c.estado().toLowerCase() + ".");
        }
        if (c.caducaEn().isBefore(OffsetDateTime.now())) {
            throw new ReglaNegocioException("Esta importación ha caducado. Vuelva a subir el fichero.");
        }
        return c;
    }

    private static Map<CampoDestino, Integer> comprobarMapeo(OpcionesValidacion opciones, int numColumnas) {
        if (opciones == null || opciones.mapeo() == null) {
            throw new ReglaNegocioException("Indique a qué campo corresponde cada columna.");
        }
        Map<CampoDestino, Integer> mapeo = new EnumMap<>(CampoDestino.class);
        Set<Integer> usadas = new HashSet<>();
        opciones.mapeo().forEach((campo, columna) -> {
            if (columna == null) return;
            if (columna < 0 || columna >= numColumnas) {
                throw new ReglaNegocioException("La columna elegida para «" + campo.etiqueta() + "» no existe.");
            }
            if (!usadas.add(columna)) {
                throw new ReglaNegocioException("Una misma columna está asignada a dos campos.");
            }
            mapeo.put(campo, columna);
        });
        if (!mapeo.containsKey(CampoDestino.NOMBRE) || !mapeo.containsKey(CampoDestino.FECHA_ALTA)
                || !(mapeo.containsKey(CampoDestino.APELLIDO1) || mapeo.containsKey(CampoDestino.APELLIDOS))) {
            throw new ReglaNegocioException("Faltan campos obligatorios: nombre, apellidos y fecha de alta.");
        }
        if (mapeo.containsKey(CampoDestino.APELLIDO1) && mapeo.containsKey(CampoDestino.APELLIDOS)) {
            throw new ReglaNegocioException("Elija «Apellidos (juntos)» o «Primer apellido», pero no los dos.");
        }
        return mapeo;
    }

    private static boolean obligatorio(CampoDestino c) {
        return c == CampoDestino.NOMBRE || c == CampoDestino.FECHA_ALTA;
    }

    private static List<String> ejemplos(Tabla tabla, int columna) {
        return tabla.filas().stream()
                .map(f -> columna < f.size() ? f.get(columna).strip() : "")
                .filter(v -> !v.isEmpty())
                .limit(EJEMPLOS_POR_COLUMNA)
                .toList();
    }

    /** Nº de fila tal como la ve el usuario en Excel: la 1 es la cabecera. */
    private static int numeroFila(int indice) {
        return indice + 2;
    }

    private static String nombreFichero(MultipartFile fichero) {
        String nombre = fichero.getOriginalFilename();
        return nombre == null || nombre.isBlank() ? "fichero" : nombre;
    }

    private static String mapeoJson(Map<CampoDestino, Integer> mapeo, List<String> columnas) {
        Map<String, String> m = new LinkedHashMap<>();
        mapeo.forEach((campo, col) -> m.put(campo.name(), columnas.get(col)));
        return Json.objeto(m);
    }

    private static String contexto(UUID hermandad, UUID importacion) {
        return hermandad + ":importacion." + importacion;
    }

    private static String serializar(Map<CampoDestino, String> valores) {
        Properties p = new Properties();
        valores.forEach((campo, valor) -> {
            if (valor != null) p.setProperty(campo.name(), valor);
        });
        StringWriter w = new StringWriter();
        try {
            p.store(w, null);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return w.toString();
    }

    private static Map<CampoDestino, String> deserializar(String texto) {
        Properties p = new Properties();
        try {
            p.load(new StringReader(texto));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        Map<CampoDestino, String> v = new EnumMap<>(CampoDestino.class);
        p.stringPropertyNames().forEach(k -> v.put(CampoDestino.valueOf(k), p.getProperty(k)));
        return v;
    }

    private static Integer entero(String valor) {
        try {
            return valor == null ? null : Integer.valueOf(valor);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String noNulo(String s) {
        return s == null ? "" : s;
    }
}
