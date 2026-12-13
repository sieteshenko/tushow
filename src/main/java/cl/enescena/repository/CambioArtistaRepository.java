package cl.enescena.repository;

import cl.enescena.model.CambioArtista;
import cl.enescena.model.EstadoCambio;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CambioArtistaRepository extends JpaRepository<CambioArtista, Long> {

    Optional<CambioArtista> findFirstByArtistaIdAndEstado(Long artistaId, EstadoCambio estado);

    Optional<CambioArtista> findFirstByArtistaIdOrderByIdDesc(Long artistaId);

    List<CambioArtista> findByEstadoOrderByIdAsc(EstadoCambio estado);
}
