package cl.enescena.security;

import cl.enescena.model.Usuario;
import cl.enescena.service.UsuarioService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Vuelta desde Google: crea o vincula la cuenta y reemplaza la autenticación de Google
 * por la sesión propia de SHOW*BOOK (la misma que con correo y contraseña).
 */
@Component
public class GoogleLoginHandler implements AuthenticationSuccessHandler {

    private final UsuarioService usuarios;
    private final Sesiones sesiones;

    public GoogleLoginHandler(UsuarioService usuarios, Sesiones sesiones) {
        this.usuarios = usuarios;
        this.sesiones = sesiones;
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
                                        Authentication authentication) throws IOException {
        OAuth2User google = (OAuth2User) authentication.getPrincipal();
        String sub = google.getAttribute("sub");
        String correo = google.getAttribute("email");
        String nombre = google.getAttribute("name");
        boolean verificado = Boolean.TRUE.equals(google.getAttribute("email_verified"));

        try {
            Usuario usuario = usuarios.ingresarConGoogle(sub, correo, nombre, verificado);
            sesiones.iniciar(usuario, request, response);
            response.sendRedirect("/#/cuenta?ingreso=google");
        } catch (IllegalArgumentException e) {
            SecurityContextHolder.clearContext();
            HttpSession sesion = request.getSession(false);
            if (sesion != null) {
                sesion.invalidate();
            }
            response.sendRedirect("/#/ingresar?error=google-correo");
        }
    }
}
