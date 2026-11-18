package es.hermanus.censo.servicio;

import org.springframework.stereotype.Component;

import es.hermanus.censo.dominio.Hermano.DatosProtegidos;
import es.hermanus.censo.servicio.FichaHermanoService.Direccion;
import es.hermanus.comun.cifrado.Cifrador;
import es.hermanus.comun.seguridad.Permisos;

/**
 * Construye los datos protegidos (cifrados) de un hermano a partir de valores
 * en claro ya normalizados. Usa exactamente los mismos contextos de cifrado
 * que la ficha, así que lo importado se lee igual que lo editado a mano.
 */
@Component
public class DatosProtegidosHermano {

    private final Cifrador cifrador;

    public DatosProtegidosHermano(Cifrador cifrador) {
        this.cifrador = cifrador;
    }

    public DatosProtegidos construir(String dniNormalizado, String email, String movil, String fijo, Direccion direccion) {
        return new DatosProtegidos(
                cifrar(dniNormalizado, "dni"),
                dniNormalizado == null ? null : indiceDni(dniNormalizado),
                cifrar(email, "email"),
                cifrar(movil, "telefono_movil"),
                cifrar(fijo, "telefono_fijo"),
                cifrar(FichaHermanoService.DireccionCodec.codificar(direccion), "direccion"));
    }

    /** Índice HMAC del DNI en la hermandad activa: permite detectar duplicados sin descifrar. */
    public byte[] indiceDni(String dniNormalizado) {
        return cifrador.indice(dniNormalizado, contexto("dni"));
    }

    private byte[] cifrar(String valor, String campo) {
        return cifrador.cifrar(valor, contexto(campo));
    }

    private static String contexto(String campo) {
        return Permisos.hermandadActiva() + ":hermano." + campo;
    }
}
