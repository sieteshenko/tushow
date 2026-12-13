package cl.enescena.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.List;

@Entity
@Table(name = "artistas")
@Getter
@Setter
public class Artista {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "nombre_artistico", nullable = false)
    private String nombreArtistico;

    @Column(nullable = false, unique = true)
    private String slug;

    @Column(columnDefinition = "TEXT")
    private String biografia;

    private String region;

    private String comuna;

    private String icono;

    @Column(name = "url_imagen_perfil")
    private String urlImagenPerfil;

    private Boolean destacado;

    @Column(name = "destacado_hasta")
    private LocalDateTime destacadoHasta;

    @Column(name = "shows_realizados")
    private Integer showsRealizados;

    @Enumerated(EnumType.STRING)
    private EstadoArtista estado;

    @Column(name = "fecha_creacion", insertable = false, updatable = false)
    private LocalDateTime fechaCreacion;

    @Column(name = "nombre_contacto")
    private String nombreContacto;

    @Column(name = "correo_contacto")
    private String correoContacto;

    @Column(name = "telefono_contacto")
    private String telefonoContacto;

    @Column(name = "motivo_rechazo")
    private String motivoRechazo;

    /** Cuenta dueña del show. Nulo en artistas creados antes de las cuentas. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "usuario_id")
    private Usuario usuario;

    @Column(
            name = "fecha_actualizacion",
            insertable = false,
            updatable = false
    )
    private LocalDateTime fechaActualizacion;

    @OneToMany(mappedBy = "artista", fetch = FetchType.LAZY)
    private List<PaqueteShow> paquetes;

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(
            name = "artista_categoria",
            joinColumns = @JoinColumn(name = "artista_id"),
            inverseJoinColumns = @JoinColumn(name = "categoria_id")
    )
    private List<Categoria> categorias;

    @OneToMany(mappedBy = "artista", fetch = FetchType.LAZY)
    private List<DisponibilidadArtista> disponibilidades;

    @OneToMany(mappedBy = "artista", fetch = FetchType.LAZY)
    @OrderBy("orden ASC")
    private List<MediaArtista> medios;
}