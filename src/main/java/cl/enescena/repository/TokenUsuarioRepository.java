package cl.enescena.repository;

import cl.enescena.model.TipoToken;
import cl.enescena.model.TokenUsuario;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface TokenUsuarioRepository extends JpaRepository<TokenUsuario, Long> {

    Optional<TokenUsuario> findByTokenHash(String tokenHash);

    /** Invalida los enlaces anteriores del mismo tipo: solo vale el último enviado. */
    @Modifying
    @Query("update TokenUsuario t set t.usado = true where t.usuario.id = :usuarioId and t.tipo = :tipo and t.usado = false")
    int invalidar(@Param("usuarioId") Long usuarioId, @Param("tipo") TipoToken tipo);
}
