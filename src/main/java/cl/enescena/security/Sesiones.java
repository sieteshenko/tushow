package cl.enescena.security;

import cl.enescena.model.Usuario;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

/** Inicio de sesión manual (correo y contraseña, Google) y acceso al usuario actual. */
@Component
public class Sesiones {

    private final SecurityContextRepository repositorio = new HttpSessionSecurityContextRepository();
    private final FindByIndexNameSessionRepository<? extends Session> sesionesGuardadas;

    public Sesiones(FindByIndexNameSessionRepository<? extends Session> sesionesGuardadas) {
        this.sesionesGuardadas = sesionesGuardadas;
    }

    public SecurityContextRepository repositorio() {
        return repositorio;
    }

    public void iniciar(Usuario usuario, HttpServletRequest request, HttpServletResponse response) {
        // Id de sesión nuevo al iniciar sesión (evita fijación de sesión).
        if (request.getSession(false) != null) {
            request.changeSessionId();
        }
        guardar(SesionUsuario.de(usuario), request, response);
    }

    /** Reemplaza el usuario de la sesión actual (por ejemplo, cuando cambia su perfil). */
    public void guardar(SesionUsuario sesion, HttpServletRequest request, HttpServletResponse response) {
        Authentication autenticacion = UsernamePasswordAuthenticationToken
                .authenticated(sesion, null, sesion.permisos());
        SecurityContext contexto = SecurityContextHolder.createEmptyContext();
        contexto.setAuthentication(autenticacion);
        SecurityContextHolder.setContext(contexto);
        request.getSession(true);
        repositorio.saveContext(contexto, request, response);
    }

    public Optional<SesionUsuario> actual() {
        Authentication autenticacion = SecurityContextHolder.getContext().getAuthentication();
        if (autenticacion != null && autenticacion.getPrincipal() instanceof SesionUsuario sesion) {
            return Optional.of(sesion);
        }
        return Optional.empty();
    }

    public SesionUsuario requerir() {
        return actual().orElseThrow(() ->
                new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Debes iniciar sesión"));
    }

    public SesionUsuario requerirVerificado() {
        SesionUsuario sesion = requerir();
        if (!sesion.verificado()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Confirma tu correo para continuar");
        }
        return sesion;
    }

    /** Cierra todas las sesiones abiertas de una cuenta, en cualquier dispositivo. */
    public void cerrarTodas(Long usuarioId) {
        sesionesGuardadas.findByPrincipalName(String.valueOf(usuarioId))
                .keySet()
                .forEach(sesionesGuardadas::deleteById);
    }
}
