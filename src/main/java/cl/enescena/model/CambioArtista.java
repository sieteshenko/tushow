package cl.enescena.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * Cambio de perfil de un show ya publicado, a la espera de revisión.
 * Un campo nulo significa "sin cambio". Hay como máximo uno PENDIENTE por artista.
 */
@Entity
@Table(name = "cambios_artista")
@Getter
@Setter
public class CambioArtista {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "artista_id", nullable = false)
    private Artista artista;

    @Column(name = "nombre_artistico")
    private String nombreArtistico;

    @Column(columnDefinition = "TEXT")
    private String biografia;

    private String region;

    private String comuna;

    private String icono;

    private String categoria;

    @Column(name = "foto_archivo", length = 64)
    private String fotoArchivo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private EstadoCambio estado = EstadoCambio.PENDIENTE;

    @Column(name = "motivo_rechazo", length = 500)
    private String motivoRechazo;

    @Column(name = "fecha_creacion", insertable = false, updatable = false)
    private LocalDateTime fechaCreacion;

    @Column(name = "fecha_revision")
    private LocalDateTime fechaRevision;
}
