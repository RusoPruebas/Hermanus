package es.hermanus.cuotas.persistencia;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import es.hermanus.cuotas.dominio.Recibo;

public interface ReciboRepository extends JpaRepository<Recibo, UUID> {
}
