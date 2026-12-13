package cl.enescena.controller;

import cl.enescena.dto.CambioAdminResponse;
import cl.enescena.dto.RechazarArtistaRequest;
import cl.enescena.service.RevisionCambiosService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Cambios de shows publicados que esperan revisión. Solo ADMIN (ver SecurityConfig). */
@RestController
@RequestMapping("/api/admin/cambios")
public class AdminCambioController {

    private final RevisionCambiosService revision;

    public AdminCambioController(RevisionCambiosService revision) {
        this.revision = revision;
    }

    @GetMapping
    public List<CambioAdminResponse> pendientes() {
        return revision.pendientes();
    }

    @PatchMapping("/{id}/aprobar")
    public ResponseEntity<Void> aprobar(@PathVariable Long id) {
        revision.aprobar(id);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{id}/rechazar")
    public ResponseEntity<Void> rechazar(@PathVariable Long id, @RequestBody RechazarArtistaRequest datos) {
        revision.rechazar(id, datos.motivo());
        return ResponseEntity.noContent().build();
    }
}
