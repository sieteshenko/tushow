package cl.enescena.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

/** Reglas comunes al publicar un show y al editarlo desde "Mi show". */
public final class ValidacionShow {

    private ValidacionShow() {
    }

    public static void fecha(LocalDate fecha, LocalTime desde, LocalTime hasta) {
        if (fecha == null) {
            throw new IllegalArgumentException("La fecha disponible es obligatoria");
        }
        if (fecha.isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("La fecha " + fecha + " ya pasó");
        }
        if (fecha.isAfter(LocalDate.now().plusYears(2))) {
            throw new IllegalArgumentException("Solo puedes publicar fechas de los próximos 2 años");
        }
        if (desde == null || hasta == null) {
            throw new IllegalArgumentException("Debes indicar hora de inicio y término para " + fecha);
        }
        if (!hasta.isAfter(desde)) {
            throw new IllegalArgumentException("La hora de término debe ser posterior a la hora de inicio");
        }
    }

    public static void paquete(String nombre, Integer duracionMinutos, BigDecimal precio) {
        if (nombre == null || nombre.isBlank() || nombre.trim().length() > 120) {
            throw new IllegalArgumentException("Cada opción necesita un nombre (máximo 120 caracteres)");
        }
        // Un show debe terminar el mismo día en que empieza.
        if (duracionMinutos == null || duracionMinutos < 1 || duracionMinutos > 1439) {
            throw new IllegalArgumentException("La duración debe estar entre 1 y 1439 minutos");
        }
        if (precio == null || precio.signum() <= 0 || precio.compareTo(new BigDecimal("100000000")) > 0) {
            throw new IllegalArgumentException("El precio debe ser mayor que cero");
        }
    }
}
