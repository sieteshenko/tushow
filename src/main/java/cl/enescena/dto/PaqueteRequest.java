package cl.enescena.dto;

import java.math.BigDecimal;

public record PaqueteRequest(
        String nombre,
        String descripcion,
        Integer duracionMinutos,
        BigDecimal precio,
        Boolean activo
) {
}
