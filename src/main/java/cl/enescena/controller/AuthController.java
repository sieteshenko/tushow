package cl.enescena.controller;

import cl.enescena.dto.*;
import cl.enescena.model.Usuario;
import cl.enescena.security.LimiteIntentos;
import cl.enescena.security.Sesiones;
import cl.enescena.service.UsuarioService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.Locale;
import java.util.Map;

/** Registro, ingreso, verificación de correo y recuperación de contraseña. */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private static final Map<String, String> REVISA_TU_CORREO = Map.of(
            "message", "Si el correo es correcto, te enviamos un enlace. Revisa tu bandeja de entrada y spam.");

    private final UsuarioService usuarios;
    private final Sesiones sesiones;
    private final LimiteIntentos limite;
    private final boolean googleActivo;

    public AuthController(
            UsuarioService usuarios,
            Sesiones sesiones,
            LimiteIntentos limite,
            ObjectProvider<ClientRegistrationRepository> google
    ) {
        this.usuarios = usuarios;
        this.sesiones = sesiones;
        this.limite = limite;
        this.googleActivo = google.getIfAvailable() != null;
    }

    /** Qué métodos de ingreso están disponibles (el botón de Google se oculta si no está configurado). */
    @GetMapping("/config")
    public Map<String, Object> config() {
        return Map.of("google", googleActivo);
    }

    /** 204 sin sesión (no es un error: la mayoría de los visitantes no ha ingresado). */
    @GetMapping("/yo")
    public ResponseEntity<UsuarioResponse> yo() {
        return sesiones.actual()
                .map(sesion -> ResponseEntity.ok(usuarios.respuesta(sesion.id())))
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping("/registro")
    public Map<String, String> registrar(@RequestBody RegistroRequest datos, HttpServletRequest request) {
        limite.verificar("registro:" + request.getRemoteAddr(), 10, Duration.ofHours(1));
        limite.verificar("correo:" + clave(datos.correo()), 3, Duration.ofHours(1));
        usuarios.registrar(datos.nombre(), datos.correo(), datos.password());
        return REVISA_TU_CORREO;
    }

    @PostMapping("/reenviar")
    public Map<String, String> reenviar(@RequestBody CorreoRequest datos, HttpServletRequest request) {
        limite.verificar("reenviar:" + request.getRemoteAddr(), 10, Duration.ofHours(1));
        limite.verificar("correo:" + clave(datos.correo()), 3, Duration.ofHours(1));
        usuarios.reenviarVerificacion(datos.correo());
        return REVISA_TU_CORREO;
    }

    @PostMapping("/verificar")
    public UsuarioResponse verificar(
            @RequestBody TokenRequest datos,
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        limite.verificar("token:" + request.getRemoteAddr(), 20, Duration.ofMinutes(15));
        Usuario usuario = usuarios.verificar(datos.token());
        sesiones.iniciar(usuario, request, response);
        return usuarios.toResponse(usuario);
    }

    @PostMapping("/login")
    public UsuarioResponse ingresar(
            @RequestBody LoginRequest datos,
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        String porCuenta = "login:" + clave(datos.correo());
        limite.verificar("login-ip:" + request.getRemoteAddr(), 30, Duration.ofMinutes(15));
        limite.verificar(porCuenta, 8, Duration.ofMinutes(15));

        Usuario usuario = usuarios.ingresar(datos.correo(), datos.password());
        limite.olvidar(porCuenta);
        sesiones.iniciar(usuario, request, response);
        return usuarios.toResponse(usuario);
    }

    @PostMapping("/recuperar")
    public Map<String, String> recuperar(@RequestBody CorreoRequest datos, HttpServletRequest request) {
        limite.verificar("recuperar:" + request.getRemoteAddr(), 10, Duration.ofHours(1));
        limite.verificar("correo:" + clave(datos.correo()), 3, Duration.ofHours(1));
        usuarios.solicitarRecuperacion(datos.correo());
        return REVISA_TU_CORREO;
    }

    /** Nueva contraseña: cierra todas las sesiones de la cuenta y abre una nueva aquí. */
    @PostMapping("/restablecer")
    public UsuarioResponse restablecer(
            @RequestBody RestablecerRequest datos,
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        limite.verificar("token:" + request.getRemoteAddr(), 20, Duration.ofMinutes(15));
        Usuario usuario = usuarios.restablecer(datos.token(), datos.password());

        cerrarSesionActual(request);
        sesiones.cerrarTodas(usuario.getId());
        sesiones.iniciar(usuario, request, response);
        return usuarios.toResponse(usuario);
    }

    @PostMapping("/salir")
    public ResponseEntity<Void> salir(HttpServletRequest request) {
        cerrarSesionActual(request);
        return ResponseEntity.status(HttpStatus.NO_CONTENT).build();
    }

    private static void cerrarSesionActual(HttpServletRequest request) {
        SecurityContextHolder.clearContext();
        HttpSession sesion = request.getSession(false);
        if (sesion != null) {
            sesion.invalidate();
        }
    }

    private static String clave(String correo) {
        return correo == null ? "" : correo.trim().toLowerCase(Locale.ROOT);
    }
}
