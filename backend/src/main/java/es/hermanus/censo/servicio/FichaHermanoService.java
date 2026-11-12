package es.hermanus.censo.servicio;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import es.hermanus.censo.dominio.Dni;
import es.hermanus.censo.dominio.Hermano;
import es.hermanus.censo.dominio.Hermano.DatosProtegidos;
import es.hermanus.censo.persistencia.HermanoRepository;
import es.hermanus.censo.persistencia.HermanoVista;
import es.hermanus.censo.persistencia.HermanoVistaRepository;
import es.hermanus.censo.persistencia.MovimientosCenso;
import es.hermanus.censo.persistencia.MovimientosCenso.Movimiento;
import es.hermanus.comun.auditoria.Auditoria;
import es.hermanus.comun.auditoria.Auditoria.Accion;
import es.hermanus.comun.cifrado.Cifrador;
import es.hermanus.comun.error.ReglaNegocioException;
import es.hermanus.comun.error.RecursoNoEncontradoException;
import es.hermanus.comun.seguridad.Permisos;
import es.hermanus.comun.seguridad.Rol;

/**
 * Ficha completa del hermano: datos personales, contacto (cifrado) e historial.
 *
 * <p>Nota: estos métodos NO son readOnly aunque consulten, porque escriben en
 * el registro de auditoría (una transacción de solo lectura no puede insertar).
 */
@Service
public class FichaHermanoService {

    private static final String TELEFONO = "^[+0-9 ]{9,20}$";

    public record Direccion(
            @Size(max = 150) String calle,
            @Size(max = 10) String codigoPostal,
            @Size(max = 80) String localidad,
            @Size(max = 80) String provincia) {
    }

    /** Sustituye todos los datos editables. "version" es la que tenía la ficha al abrirla. */
    public record ActualizarHermano(
            @NotBlank @Size(max = 80) String nombre,
            @NotBlank @Size(max = 80) String apellido1,
            @Size(max = 80) String apellido2,
            LocalDate fechaNacimiento,
            @Size(max = 20) String dni,
            @Pattern(regexp = TELEFONO, message = "Teléfono no válido") String telefonoMovil,
            @Pattern(regexp = TELEFONO, message = "Teléfono no válido") String telefonoFijo,
            @Email @Size(max = 120) String email,
            @Valid Direccion direccion,
            @NotNull Integer version) {
    }

    public record Ficha(
            UUID id,
            Integer numeroHermano,
            Integer numeroRegistro,
            String nombre,
            String apellido1,
            String apellido2,
            LocalDate fechaNacimiento,
            LocalDate fechaAlta,
            Integer aniosAntiguedad,
            String estado,
            LocalDate fechaBaja,
            String motivoBaja,
            String dniEnmascarado,
            String telefonoMovil,
            String telefonoFijo,
            String email,
            Direccion direccion,
            List<Movimiento> historial,
            Integer version) {
    }

    private final HermanoRepository hermanos;
    private final HermanoVistaRepository vistas;
    private final MovimientosCenso movimientos;
    private final Cifrador cifrador;
    private final Auditoria auditoria;

    public FichaHermanoService(HermanoRepository hermanos, HermanoVistaRepository vistas,
                               MovimientosCenso movimientos, Cifrador cifrador, Auditoria auditoria) {
        this.hermanos = hermanos;
        this.vistas = vistas;
        this.movimientos = movimientos;
        this.cifrador = cifrador;
        this.auditoria = auditoria;
    }

    @Transactional
    public Ficha consultar(UUID id) {
        Permisos.exigirRol(Rol.HERMANO_MAYOR, Rol.SECRETARIO, Rol.TESORERO);
        Hermano hermano = buscar(id);
        auditoria.registrar(Accion.CONSULTA, "HERMANO", id, List.of("ficha"));
        return construirFicha(hermano);
    }

    /** El DNI completo solo lo ven Hermano Mayor y Secretaría, y cada consulta queda registrada. */
    @Transactional
    public String verDni(UUID id) {
        Permisos.exigirRol(Rol.HERMANO_MAYOR, Rol.SECRETARIO);
        Hermano hermano = buscar(id);
        auditoria.registrar(Accion.CONSULTA, "HERMANO", id, List.of("dni"));
        return descifrar(hermano.getDniCifrado(), "dni");
    }

    @Transactional
    public Ficha actualizar(UUID id, ActualizarHermano datos) {
        Permisos.exigirRol(Rol.SECRETARIO);
        Hermano hermano = buscar(id);
        if (!Objects.equals(hermano.getVersion(), datos.version())) {
            throw new ObjectOptimisticLockingFailureException(Hermano.class, id);
        }

        String dni = Dni.normalizar(datos.dni());
        byte[] dniHash = dni == null ? null : cifrador.indice(dni, contexto("dni"));
        if (dniHash != null && hermanos.existsByDniHashAndIdNot(dniHash, id)) {
            throw new ReglaNegocioException("Ya hay otro hermano con ese DNI en el censo.");
        }

        hermano.actualizarDatosPersonales(datos.nombre(), datos.apellido1(), datos.apellido2(),
                datos.fechaNacimiento());
        hermano.establecerDatosProtegidos(new DatosProtegidos(
                cifrar(dni, "dni"),
                dniHash,
                cifrar(vacioANulo(datos.email()), "email"),
                cifrar(telefono(datos.telefonoMovil()), "telefono_movil"),
                cifrar(telefono(datos.telefonoFijo()), "telefono_fijo"),
                cifrar(DireccionCodec.codificar(datos.direccion()), "direccion")));
        hermanos.saveAndFlush(hermano);

        auditoria.registrar(Accion.MODIFICACION, "HERMANO", id, List.of(
                "nombre", "apellidos", "fecha_nacimiento", "dni", "email", "telefonos", "direccion"));
        return construirFicha(hermano);
    }

    private Hermano buscar(UUID id) {
        return hermanos.findById(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("Hermano no encontrado."));
    }

    private Ficha construirFicha(Hermano h) {
        HermanoVista vista = vistas.findById(h.getId()).orElseThrow();
        return new Ficha(
                h.getId(),
                vista.getNumeroHermano(),
                vista.getNumeroRegistro(),
                h.getNombre(),
                h.getApellido1(),
                h.getApellido2(),
                h.getFechaNacimiento(),
                h.getFechaAlta(),
                vista.getAniosAntiguedad(),
                h.getEstado().name(),
                h.getFechaBaja(),
                h.getMotivoBaja() == null ? null : h.getMotivoBaja().name(),
                Dni.enmascarar(descifrar(h.getDniCifrado(), "dni")),
                descifrar(h.getTelefonoMovilCifrado(), "telefono_movil"),
                descifrar(h.getTelefonoFijoCifrado(), "telefono_fijo"),
                descifrar(h.getEmailCifrado(), "email"),
                DireccionCodec.decodificar(descifrar(h.getDireccionCifrada(), "direccion")),
                movimientos.listar(h.getId()),
                h.getVersion());
    }

    /** Contexto del cifrado: liga cada dato a su hermandad y a su campo. */
    private static String contexto(String campo) {
        return Permisos.hermandadActiva() + ":hermano." + campo;
    }

    private byte[] cifrar(String valor, String campo) {
        return cifrador.cifrar(valor, contexto(campo));
    }

    private String descifrar(byte[] valor, String campo) {
        return cifrador.descifrar(valor, contexto(campo));
    }

    private static String vacioANulo(String valor) {
        return valor == null || valor.isBlank() ? null : valor.strip();
    }

    private static String telefono(String valor) {
        String limpio = vacioANulo(valor);
        return limpio == null ? null : limpio.replace(" ", "");
    }

    /**
     * La dirección se cifra como un único bloque: una línea por campo.
     * Formato sencillo y sin dependencias; los saltos de línea se eliminan
     * de cada campo para que no rompan el formato.
     */
    static final class DireccionCodec {

        private DireccionCodec() {
        }

        static String codificar(Direccion d) {
            if (d == null || (vacio(d.calle()) && vacio(d.codigoPostal()) && vacio(d.localidad()) && vacio(d.provincia()))) {
                return null;
            }
            return String.join("\n", limpiar(d.calle()), limpiar(d.codigoPostal()),
                    limpiar(d.localidad()), limpiar(d.provincia()));
        }

        static Direccion decodificar(String texto) {
            if (texto == null) {
                return null;
            }
            String[] partes = texto.split("\n", -1);
            return new Direccion(nulo(partes, 0), nulo(partes, 1), nulo(partes, 2), nulo(partes, 3));
        }

        private static boolean vacio(String s) {
            return s == null || s.isBlank();
        }

        private static String limpiar(String s) {
            return s == null ? "" : s.replaceAll("[\\r\\n]", " ").strip();
        }

        private static String nulo(String[] partes, int i) {
            return i < partes.length && !partes[i].isEmpty() ? partes[i] : null;
        }
    }
}
