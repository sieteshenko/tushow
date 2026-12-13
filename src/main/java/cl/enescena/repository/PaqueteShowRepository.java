package cl.enescena.repository;

import cl.enescena.model.PaqueteShow;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PaqueteShowRepository
        extends JpaRepository<PaqueteShow, Long> {

    List<PaqueteShow> findByArtistaIdOrderByOrdenAsc(Long artistaId);

    long countByArtistaIdAndActivoTrue(Long artistaId);
}
