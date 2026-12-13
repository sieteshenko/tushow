package cl.enescena.dto;

/** Datos editables desde "Mi show". Los de contacto son privados y se aplican al instante. */
public record PerfilShowRequest(
        String nombreArtistico,
        String biografia,
        String region,
        String comuna,
        String icono,
        String categoria,
        String nombreContacto,
        String correoContacto,
        String telefonoContacto
) {
}
