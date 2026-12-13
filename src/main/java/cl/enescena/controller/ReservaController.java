package cl.enescena.controller;

import cl.enescena.dto.CrearReservaRequest;
import cl.enescena.dto.ReservaResponse;
import cl.enescena.security.Sesiones;
import cl.enescena.service.ReservaService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Reservas de la cuenta que inició sesión (ver SecurityConfig). */
@RestController
@RequestMapping("/api/reservas")
public class ReservaController {

    private final ReservaService reservaService;
    private final Sesiones sesiones;

    public ReservaController(ReservaService reservaService, Sesiones sesiones) {
        this.reservaService = reservaService;
        this.sesiones = sesiones;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ReservaResponse crear(@RequestBody CrearReservaRequest request) {
        return reservaService.crear(request, sesiones.requerirVerificado());
    }

    @GetMapping
    public List<ReservaResponse> misReservas() {
        return reservaService.misReservas(sesiones.requerir().id());
    }
}
