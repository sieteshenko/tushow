package cl.enescena.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(name = "usuarios")
@Getter
@Setter
public class Usuario {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Siempre en minúsculas. */
    @Column(nullable = false, unique = true, length = 190)
    private String correo;

    @Column(nullable = false, length = 120)
    private String nombre;

    /** Nulo si la cuenta solo entra con Google. */
    @Column(name = "password_hash", length = 100)
    private String passwordHash;

    @Column(name = "google_sub", unique = true, length = 64)
    private String googleSub;

    @Column(name = "correo_verificado", nullable = false)
    private boolean correoVerificado;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private RolUsuario rol = RolUsuario.BASICO;

    @Column(name = "fecha_creacion", insertable = false, updatable = false)
    private LocalDateTime fechaCreacion;

    @Column(name = "ultimo_acceso")
    private LocalDateTime ultimoAcceso;
}
