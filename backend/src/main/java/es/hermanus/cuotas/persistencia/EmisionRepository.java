package es.hermanus.cuotas.persistencia;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import es.hermanus.cuotas.dominio.Emision;

public interface EmisionRepository extends JpaRepository<Emision, UUID> {

    boolean existsByCuotaIdAndPeriodo(UUID cuotaId, String periodo);
}
