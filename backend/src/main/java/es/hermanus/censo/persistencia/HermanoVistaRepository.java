package es.hermanus.censo.persistencia;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Fíjate en que NO hay ningún "WHERE hermandad_id = ...": el filtrado por
 * hermandad lo hace PostgreSQL con Row-Level Security.
 * (En PostgreSQL, ASC deja los NULL al final: las bajas, sin número, van detrás.)
 */
public interface HermanoVistaRepository extends JpaRepository<HermanoVista, UUID> {

    List<HermanoVista> findAllByOrderByNumeroHermanoAscNumeroRegistroAsc();
}
