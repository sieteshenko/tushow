package cl.enescena.controller;

import cl.enescena.dto.CambiarRolRequest;
import cl.enescena.dto.UsuarioResponse;
import cl.enescena.security.Sesiones;
import cl.enescena.service.UsuarioService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Búsqueda de cuentas y cambio de perfil. Solo ADMIN (ver SecurityConfig). */
@RestController
@RequestMapping("/api/admin/usuarios")
public class AdminUsuarioController {

    private final UsuarioService usuarios;
    private final Sesiones sesiones;

    public AdminUsuarioController(UsuarioService usuarios, Sesiones sesiones) {
        this.usuarios = usuarios;
        this.sesiones = sesiones;
    }

    @GetMapping
    public List<UsuarioResponse> buscar(@RequestParam(defaultValue = "") String correo) {
        return usuarios.buscar(correo);
    }

    @PatchMapping("/{id}/rol")
    public UsuarioResponse cambiarRol(@PathVariable Long id, @RequestBody CambiarRolRequest datos) {
        return usuarios.cambiarRol(id, datos.rol(), sesiones.actual());
    }
}
