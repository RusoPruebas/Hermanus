package es.hermanus.actas.persistencia;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import es.hermanus.actas.dominio.Acta;

public interface ActaRepository extends JpaRepository<Acta, UUID> {
}
