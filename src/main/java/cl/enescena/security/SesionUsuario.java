package cl.enescena.security;

import cl.enescena.model.RolUsuario;
import cl.enescena.model.Usuario;
import org.springframework.security.core.AuthenticatedPrincipal;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * Usuario guardado en la sesión. Se serializa en MySQL (Spring Session), por eso es un record simple.
 * getName() es el id: Spring Session lo usa para encontrar todas las sesiones de una cuenta.
 */
public record SesionUsuario(
        Long id,
        String correo,
        String nombre,
        RolUsuario rol,
        boolean verificado
) implements AuthenticatedPrincipal, Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    public static SesionUsuario de(Usuario usuario) {
        return new SesionUsuario(
                usuario.getId(),
                usuario.getCorreo(),
                usuario.getNombre(),
                usuario.getRol(),
                usuario.isCorreoVerificado()
        );
    }

    @Override
    public String getName() {
        return String.valueOf(id);
    }

    public List<GrantedAuthority> permisos() {
        return List.of(
                new SimpleGrantedAuthority("ROLE_USUARIO"),
                new SimpleGrantedAuthority("ROLE_" + rol.name())
        );
    }
}
