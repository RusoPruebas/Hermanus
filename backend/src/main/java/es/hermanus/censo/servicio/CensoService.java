package es.hermanus.censo.servicio;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import es.hermanus.censo.persistencia.HermanoVista;
import es.hermanus.censo.persistencia.HermanoVistaRepository;
import es.hermanus.comun.seguridad.Permisos;
import es.hermanus.comun.seguridad.Rol;

@Service
public class CensoService {

    private final HermanoVistaRepository hermanos;

    public CensoService(HermanoVistaRepository hermanos) {
        this.hermanos = hermanos;
    }

    @Transactional(readOnly = true)
    public List<HermanoVista> listarCenso() {
        // Matriz de permisos: el censo lo ven Hermano Mayor, Secretario y Tesorero.
        Permisos.exigirRol(Rol.HERMANO_MAYOR, Rol.SECRETARIO, Rol.TESORERO);
        return hermanos.findAllByOrderByNumeroHermanoAscNumeroRegistroAsc();
    }
}
