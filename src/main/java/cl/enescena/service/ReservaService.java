package cl.enescena.service;

import cl.enescena.dto.CrearReservaRequest;
import cl.enescena.dto.ReservaResponse;
import cl.enescena.model.*;
import cl.enescena.repository.ArtistaRepository;
import cl.enescena.repository.DisponibilidadArtistaRepository;
import cl.enescena.repository.PaqueteShowRepository;
import cl.enescena.repository.ReservaRepository;
import cl.enescena.repository.UsuarioRepository;
import cl.enescena.security.SesionUsuario;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

@Service
public class ReservaService {

    private static final BigDecimal COMISION = new BigDecimal("0.06");

    private final ReservaRepository reservaRepository;
    private final ArtistaRepository artistaRepository;
    private final PaqueteShowRepository paqueteShowRepository;
    private final DisponibilidadArtistaRepository disponibilidadRepository;
    private final UsuarioRepository usuarioRepository;

    public ReservaService(
            ReservaRepository reservaRepository,
            ArtistaRepository artistaRepository,
            PaqueteShowRepository paqueteShowRepository,
            DisponibilidadArtistaRepository disponibilidadRepository,
            UsuarioRepository usuarioRepository) {

        this.reservaRepository = reservaRepository;
        this.artistaRepository = artistaRepository;
        this.paqueteShowRepository = paqueteShowRepository;
        this.disponibilidadRepository = disponibilidadRepository;
        this.usuarioRepository = usuarioRepository;
    }

    /** Estados que ya no ocupan el horario del artista. */
    public static final List<EstadoReserva> INACTIVAS =
            List.of(EstadoReserva.CANCELADA, EstadoReserva.REEMBOLSADA);

    @Transactional
    public ReservaResponse crear(CrearReservaRequest request, SesionUsuario cliente) {

        /*
         * Las reservas de un mismo artista se procesan de a una.
         *
         * Debe ser la primera consulta de la transacción: con REPEATABLE READ,
         * una lectura previa fijaría una foto de los datos anterior al bloqueo
         * y no veríamos la reserva que acaba de confirmar otra solicitud.
         */
        Artista artista = artistaRepository
                .findByIdForUpdate(request.getArtistaId())
                // Mismo error que si no existiera, para no revelar solicitudes en revisión.
                .filter(encontrado -> encontrado.getEstado() == EstadoArtista.PUBLICADO)
                .orElseThrow(() ->
                        new RuntimeException("Artista no encontrado")
                );

        PaqueteShow paquete = paqueteShowRepository
                .findById(request.getPaqueteShowId())
                .orElseThrow(() ->
                        new RuntimeException("Paquete no encontrado")
                );

        if (!paquete.getArtista().getId().equals(artista.getId())) {
            throw new RuntimeException(
                    "El paquete no pertenece al artista seleccionado"
            );
        }

        if (!Boolean.TRUE.equals(paquete.getActivo())) {
            throw new IllegalArgumentException(
                    "Esa opción ya no está disponible. Elige otra."
            );
        }

        if (request.getFechaEvento() == null
                || request.getFechaEvento().isBefore(LocalDate.now())) {
            throw new IllegalArgumentException(
                    "La fecha del evento ya pasó"
            );
        }

        DisponibilidadArtista disponibilidad =
                disponibilidadRepository
                        .findByArtistaIdAndFechaDisponibleAndEstado(
                                artista.getId(),
                                request.getFechaEvento(),
                                EstadoDisponibilidad.DISPONIBLE
                        )
                        .orElseThrow(() ->
                                new RuntimeException(
                                        "La fecha seleccionada no está disponible"
                                )
                        );

        /*
         * VALIDACIÓN DE HORARIO
         */
        LocalTime horaInicio = request.getHoraEvento();

        if (horaInicio == null) {
            throw new RuntimeException(
                    "Debes seleccionar una hora para el evento"
            );
        }

        if (disponibilidad.getHoraDesde() == null ||
                disponibilidad.getHoraHasta() == null) {

            throw new RuntimeException(
                    "El artista no tiene un rango horario configurado para esta fecha"
            );
        }

        Integer duracion = paquete.getDuracionMinutos();

        if (duracion == null || duracion <= 0) {
            throw new IllegalArgumentException(
                    "El paquete no tiene una duración válida"
            );
        }

        /*
         * Se compara en segundos desde las 00:00 porque LocalTime.plusMinutes
         * da la vuelta a medianoche (23:30 + 60 min = 00:30).
         */
        long inicio = horaInicio.toSecondOfDay();
        long fin = segundoDeTermino(horaInicio, duracion);

        if (request.getFechaEvento().equals(LocalDate.now())
                && !horaInicio.isAfter(LocalTime.now())) {
            throw new IllegalArgumentException(
                    "Esa hora ya pasó. Elige una hora posterior."
            );
        }

        if (inicio < disponibilidad.getHoraDesde().toSecondOfDay() ||
                fin > disponibilidad.getHoraHasta().toSecondOfDay()) {

            throw new RuntimeException(
                    "El horario seleccionado está fuera de la disponibilidad del artista"
            );
        }

        /*
         * VALIDAR CRUCE CON OTRAS RESERVAS
         */
        var reservasDelDia =
                reservaRepository.findByArtistaIdAndFechaEvento(
                        artista.getId(),
                        request.getFechaEvento()
                );

        for (Reserva existente : reservasDelDia) {

            // Por compatibilidad con reservas antiguas sin hora
            if (existente.getHoraEvento() == null ||
                    existente.getDuracionMinutos() == null) {
                continue;
            }

            // Una reserva cancelada o reembolsada libera su horario.
            if (INACTIVAS.contains(existente.getEstado())) {
                continue;
            }

            long inicioExistente =
                    existente.getHoraEvento().toSecondOfDay();

            long finExistente =
                    segundoDeTermino(
                            existente.getHoraEvento(),
                            existente.getDuracionMinutos()
                    );

            boolean seCruzan =
                    inicio < finExistente
                            && fin > inicioExistente;

            if (seCruzan) {
                throw new IllegalStateException(
                        "El artista ya tiene una reserva que se cruza con ese horario"
                );
            }
        }

        /*
         * PRECIOS
         */
        BigDecimal subtotal = paquete.getPrecio();

        BigDecimal comisionServicio =
                subtotal.multiply(COMISION);

        BigDecimal descuento = BigDecimal.ZERO;

        BigDecimal total =
                subtotal
                        .add(comisionServicio)
                        .subtract(descuento);

        /*
         * CREACIÓN DE LA RESERVA
         */
        Reserva reserva = new Reserva();

        reserva.setFolio(generarFolio());

        reserva.setArtista(artista);
        reserva.setPaqueteShow(paquete);
        reserva.setDisponibilidad(disponibilidad);

        // El correo es siempre el de la cuenta: no se puede reservar a nombre de otro correo.
        reserva.setUsuario(usuarioRepository.getReferenceById(cliente.id()));
        String nombre = request.getNombreCliente();
        reserva.setNombreCliente(nombre == null || nombre.isBlank() ? cliente.nombre() : nombre.trim());
        reserva.setCorreoCliente(cliente.correo());
        reserva.setTelefonoCliente(request.getTelefonoCliente());

        reserva.setFechaEvento(request.getFechaEvento());
        reserva.setHoraEvento(request.getHoraEvento());

        reserva.setDireccionEvento(request.getDireccionEvento());
        reserva.setComunaEvento(request.getComunaEvento());
        reserva.setRegionEvento(request.getRegionEvento());

        reserva.setCantidadInvitados(request.getCantidadInvitados());
        reserva.setMensajeCliente(request.getMensajeCliente());

        /*
         * Snapshot del paquete al momento de reservar.
         */
        reserva.setNombrePaquete(paquete.getNombre());
        reserva.setDuracionMinutos(paquete.getDuracionMinutos());

        reserva.setSubtotal(subtotal);
        reserva.setComisionServicio(comisionServicio);
        reserva.setDescuento(descuento);
        reserva.setTotal(total);

        reserva.setMoneda(paquete.getMoneda());

        reserva.setEstado(EstadoReserva.PENDIENTE_PAGO);

        Reserva guardada =
                reservaRepository.save(reserva);

        /*
         * IMPORTANTE:
         *
         * Ya NO marcamos la disponibilidad completa como RESERVADO.
         *
         * El artista puede tener varias reservas dentro del mismo día,
         * siempre que los horarios no se crucen.
         */

        return toResponse(guardada);
    }

    // Puede superar 86.400 si termina después de medianoche.
    private long segundoDeTermino(LocalTime inicio, int duracionMinutos) {
        return inicio.toSecondOfDay() + duracionMinutos * 60L;
    }

    private String generarFolio() {

        return UUID.randomUUID()
                .toString()
                .substring(0, 8)
                .toUpperCase();
    }

    private ReservaResponse toResponse(Reserva reserva) {

        return new ReservaResponse(
                reserva.getId(),
                reserva.getFolio(),

                reserva.getArtista().getNombreArtistico(),
                reserva.getNombrePaquete(),

                reserva.getFechaEvento(),
                reserva.getHoraEvento(),

                reserva.getNombreCliente(),
                reserva.getCorreoCliente(),

                reserva.getSubtotal(),
                reserva.getComisionServicio(),
                reserva.getDescuento(),
                reserva.getTotal(),

                reserva.getMoneda(),
                reserva.getEstado().name()
        );
    }

    /** Solo las reservas de la cuenta que inició sesión. */
    @Transactional(readOnly = true)
    public List<ReservaResponse> misReservas(Long usuarioId) {

        return reservaRepository
                .findByUsuarioIdOrderByFechaEventoDesc(usuarioId)
                .stream()
                .map(this::toResponse)
                .toList();
    }
}