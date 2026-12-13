package cl.enescena.dto;

import java.time.LocalDateTime;
import java.util.List;

/** Cambio pendiente de un show publicado, con lo actual y lo propuesto lado a lado. */
public record CambioAdminResponse(
        Long id,
        Long artistaId,
        String slug,
        String correoDuenio,
        MiShowResponse.Perfil actual,
        MiShowResponse.Perfil propuesto,
        List<MediaResponse> mediasPendientes,
        LocalDateTime fecha
) {
}
