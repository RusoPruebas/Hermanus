package es.hermanus.censo.persistencia;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import es.hermanus.censo.dominio.Hermano;

/** Escritura del censo. findById solo encuentra hermanos de la hermandad activa (RLS). */
public interface HermanoRepository extends JpaRepository<Hermano, UUID> {
}
