package es.hermanus.censo.persistencia;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import es.hermanus.censo.dominio.Hermano;

/** Escritura del censo. Todas las consultas ven solo la hermandad activa (RLS). */
public interface HermanoRepository extends JpaRepository<Hermano, UUID> {

    /** ¿Hay OTRO hermano con este DNI? (comparando índices, sin descifrar). */
    boolean existsByDniHashAndIdNot(byte[] dniHash, UUID id);
}
