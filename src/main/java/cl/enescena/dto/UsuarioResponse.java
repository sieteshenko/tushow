package cl.enescena.dto;

import java.time.LocalDateTime;

public record UsuarioResponse(
        Long id,
        String nombre,
        String correo,
        String rol,
        boolean verificado,
        boolean tienePassword,
        boolean conGoogle,
        boolean tieneShows,
        LocalDateTime fechaCreacion,
        LocalDateTime ultimoAcceso
) {
}
