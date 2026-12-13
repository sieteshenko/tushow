package cl.enescena.repository;

import cl.enescena.model.EstadoReserva;
import cl.enescena.model.Reserva;
import cl.enescena.model.Usuario;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ReservaRepository extends JpaRepository<Reserva, Long> {

    Optional<Reserva> findByFolio(String folio);

    List<Reserva> findByArtistaIdAndFechaEvento(
            Long artistaId,
            LocalDate fechaEvento
    );

    List<Reserva> findByUsuarioIdOrderByFechaEventoDesc(Long usuarioId);

    List<Reserva> findByArtistaIdOrderByFechaEventoDescHoraEventoDesc(Long artistaId);

    boolean existsByPaqueteShowIdAndEstadoNotIn(Long paqueteId, Collection<EstadoReserva> estados);

    boolean existsByArtistaIdAndFechaEventoAndEstadoNotIn(
            Long artistaId, LocalDate fecha, Collection<EstadoReserva> estados);

    boolean existsByDisponibilidadId(Long disponibilidadId);

    /** Asigna a la cuenta las reservas antiguas hechas con su correo (ya verificado). */
    @Modifying
    @Query("update Reserva r set r.usuario = :usuario where r.usuario is null and lower(r.correoCliente) = :correo")
    int asociarPorCorreo(@Param("usuario") Usuario usuario, @Param("correo") String correo);
}
