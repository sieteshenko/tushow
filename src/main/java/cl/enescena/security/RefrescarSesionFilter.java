package cl.enescena.security;

import cl.enescena.model.Usuario;
import cl.enescena.repository.UsuarioRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Optional;

/**
 * Mantiene la sesión al día con la base: si el admin cambia el perfil de una cuenta,
 * o la cuenta desaparece, se refleja en el siguiente pedido sin volver a ingresar.
 */
public class RefrescarSesionFilter extends OncePerRequestFilter {

    private final UsuarioRepository usuarios;
    private final Sesiones sesiones;

    public RefrescarSesionFilter(UsuarioRepository usuarios, Sesiones sesiones) {
        this.usuarios = usuarios;
        this.sesiones = sesiones;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String ruta = request.getRequestURI();
        return !(ruta.startsWith("/api/") || ruta.equals("/admin.html"));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {

        Optional<SesionUsuario> actual = sesiones.actual();
        if (actual.isPresent()) {
            Optional<Usuario> usuario = usuarios.findById(actual.get().id());
            if (usuario.isEmpty()) {
                SecurityContextHolder.clearContext();
                HttpSession sesion = request.getSession(false);
                if (sesion != null) {
                    sesion.invalidate();
                }
            } else {
                SesionUsuario nueva = SesionUsuario.de(usuario.get());
                if (!nueva.equals(actual.get())) {
                    sesiones.guardar(nueva, request, response);
                }
            }
        }
        chain.doFilter(request, response);
    }
}
