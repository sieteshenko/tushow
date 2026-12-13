package cl.enescena.repository;

import cl.enescena.model.Usuario;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface UsuarioRepository extends JpaRepository<Usuario, Long> {

    Optional<Usuario> findByCorreo(String correo);

    Optional<Usuario> findByGoogleSub(String googleSub);

    List<Usuario> findTop50ByCorreoContainingOrderByCorreoAsc(String correo);
}
