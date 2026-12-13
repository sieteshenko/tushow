package cl.enescena.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/** Todo lo que ve el dueño de un show en su panel. */
public record MiShowResponse(
        Long id,
        String slug,
        String estado,
        String motivoRechazo,
        Perfil perfil,
        String nombreContacto,
        String correoContacto,
        String telefonoContacto,
        List<Paquete> paquetes,
        List<Fecha> fechas,
        List<MediaResponse> galeria,
        Cambio cambio,
        List<ReservaRecibida> reservas
) {

    public record Perfil(
            String nombreArtistico,
            String biografia,
            String region,
            String comuna,
            String icono,
            String categoria,
            String urlImagenPerfil
    ) {
    }

    public record Paquete(
            Long id,
            String nombre,
            String descripcion,
            Integer duracionMinutos,
            BigDecimal precio,
            boolean activo
    ) {
    }

    public record Fecha(
            Long id,
            LocalDate fecha,
            LocalTime horaDesde,
            LocalTime horaHasta,
            boolean conReservas
    ) {
    }

    /** Último cambio enviado a revisión: PENDIENTE, o RECHAZADO con su motivo. */
    public record Cambio(
            Long id,
            String estado,
            String motivoRechazo,
            Perfil propuesto
    ) {
    }

    public record ReservaRecibida(
            String folio,
            LocalDate fechaEvento,
            LocalTime horaEvento,
            String paquete,
            Integer duracionMinutos,
            String nombreCliente,
            String correoCliente,
            String telefonoCliente,
            String direccionEvento,
            String comunaEvento,
            String regionEvento,
            Integer cantidadInvitados,
            String mensajeCliente,
            BigDecimal subtotal,
            String estado
    ) {
    }
}
