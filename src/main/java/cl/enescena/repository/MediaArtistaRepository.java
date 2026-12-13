package cl.enescena.repository;

import cl.enescena.model.EstadoMedia;
import cl.enescena.model.MediaArtista;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface MediaArtistaRepository extends JpaRepository<MediaArtista, Long> {

    List<MediaArtista> findByArtistaIdAndEstado(Long artistaId, EstadoMedia estado);

    long countByArtistaId(Long artistaId);

    List<MediaArtista> findByArtistaIdOrderByOrdenAsc(Long artistaId);

    @Query("select coalesce(max(m.orden), 0) from MediaArtista m where m.artista.id = :artistaId")
    int maxOrden(@Param("artistaId") Long artistaId);
}
