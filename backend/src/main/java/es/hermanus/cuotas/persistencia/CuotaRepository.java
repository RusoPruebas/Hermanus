package es.hermanus.cuotas.persistencia;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import es.hermanus.cuotas.dominio.Cuota;

public interface CuotaRepository extends JpaRepository<Cuota, UUID> {

    boolean existsByNombreIgnoreCase(String nombre);

    List<Cuota> findAllByOrderByNombreAsc();
}
