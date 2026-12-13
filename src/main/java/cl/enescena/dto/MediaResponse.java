package cl.enescena.dto;

public record MediaResponse(
        Long id,
        String url,
        String tipo,
        String estado
) {
}
