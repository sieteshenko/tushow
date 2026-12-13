package cl.enescena.controller;

import cl.enescena.dto.CrearDisponibilidadRequest;
import cl.enescena.dto.MiShowResponse;
import cl.enescena.dto.PaqueteRequest;
import cl.enescena.dto.PerfilShowRequest;
import cl.enescena.security.Sesiones;
import cl.enescena.service.MiShowService;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/** Panel "Mi show": cada operación verifica que el show sea de la cuenta en sesión. */
@RestController
@RequestMapping("/api/mi-show")
public class MiShowController {

    private final MiShowService servicio;
    private final Sesiones sesiones;

    public MiShowController(MiShowService servicio, Sesiones sesiones) {
        this.servicio = servicio;
        this.sesiones = sesiones;
    }

    private Long cuenta() {
        return sesiones.requerir().id();
    }

    @GetMapping
    public List<MiShowResponse> misShows() {
        return servicio.misShows(cuenta());
    }

    @PutMapping(value = "/{id}/perfil", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public MiShowResponse editarPerfil(
            @PathVariable Long id,
            @RequestPart("datos") PerfilShowRequest datos,
            @RequestPart(value = "foto", required = false) MultipartFile foto
    ) {
        return servicio.editarPerfil(cuenta(), id, datos, foto);
    }

    @PostMapping(value = "/{id}/galeria", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public MiShowResponse agregarMedios(
            @PathVariable Long id,
            @RequestPart(value = "galeria", required = false) List<MultipartFile> archivos
    ) {
        return servicio.agregarMedios(cuenta(), id, archivos);
    }

    @DeleteMapping("/{id}/galeria/{mediaId}")
    public MiShowResponse quitarMedio(@PathVariable Long id, @PathVariable Long mediaId) {
        return servicio.quitarMedio(cuenta(), id, mediaId);
    }

    @PostMapping("/{id}/paquetes")
    public MiShowResponse crearPaquete(@PathVariable Long id, @RequestBody PaqueteRequest datos) {
        return servicio.crearPaquete(cuenta(), id, datos);
    }

    @PutMapping("/{id}/paquetes/{paqueteId}")
    public MiShowResponse editarPaquete(
            @PathVariable Long id,
            @PathVariable Long paqueteId,
            @RequestBody PaqueteRequest datos
    ) {
        return servicio.editarPaquete(cuenta(), id, paqueteId, datos);
    }

    @DeleteMapping("/{id}/paquetes/{paqueteId}")
    public MiShowResponse desactivarPaquete(@PathVariable Long id, @PathVariable Long paqueteId) {
        return servicio.desactivarPaquete(cuenta(), id, paqueteId);
    }

    @PostMapping("/{id}/fechas")
    public MiShowResponse agregarFecha(@PathVariable Long id, @RequestBody CrearDisponibilidadRequest datos) {
        return servicio.agregarFecha(cuenta(), id, datos);
    }

    @DeleteMapping("/{id}/fechas/{fechaId}")
    public MiShowResponse quitarFecha(@PathVariable Long id, @PathVariable Long fechaId) {
        return servicio.quitarFecha(cuenta(), id, fechaId);
    }
}
