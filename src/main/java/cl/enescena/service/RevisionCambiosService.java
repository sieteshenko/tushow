package cl.enescena.service;

import cl.enescena.dto.CambioAdminResponse;
import cl.enescena.dto.MediaResponse;
import cl.enescena.model.*;
import cl.enescena.repository.CambioArtistaRepository;
import cl.enescena.repository.CategoriaRepository;
import cl.enescena.repository.MediaArtistaRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** El admin aprueba o rechaza los cambios de perfil y fotos nuevas de shows ya publicados. */
@Service
public class RevisionCambiosService {

    private final CambioArtistaRepository cambios;
    private final MediaArtistaRepository medias;
    private final CategoriaRepository categorias;
    private final GaleriaService galeria;

    public RevisionCambiosService(
            CambioArtistaRepository cambios,
            MediaArtistaRepository medias,
            CategoriaRepository categorias,
            GaleriaService galeria
    ) {
        this.cambios = cambios;
        this.medias = medias;
        this.categorias = categorias;
        this.galeria = galeria;
    }

    @Transactional(readOnly = true)
    public List<CambioAdminResponse> pendientes() {
        return cambios.findByEstadoOrderByIdAsc(EstadoCambio.PENDIENTE)
                .stream()
                .map(cambio -> {
                    Artista artista = cambio.getArtista();
                    return new CambioAdminResponse(
                            cambio.getId(),
                            artista.getId(),
                            artista.getSlug(),
                            artista.getUsuario() == null ? null : artista.getUsuario().getCorreo(),
                            MiShowService.perfil(artista),
                            MiShowService.propuesto(artista, cambio),
                            medias.findByArtistaIdAndEstado(artista.getId(), EstadoMedia.PENDIENTE)
                                    .stream()
                                    .map(m -> new MediaResponse(m.getId(), "/media/" + m.getArchivo(),
                                            m.getTipo().name(), m.getEstado().name()))
                                    .toList(),
                            cambio.getFechaCreacion()
                    );
                })
                .toList();
    }

    @Transactional
    public void aprobar(Long cambioId) {
        CambioArtista cambio = pendiente(cambioId);
        Artista artista = cambio.getArtista();

        if (cambio.getNombreArtistico() != null) artista.setNombreArtistico(cambio.getNombreArtistico());
        if (cambio.getBiografia() != null) artista.setBiografia(cambio.getBiografia());
        if (cambio.getRegion() != null) artista.setRegion(cambio.getRegion());
        if (cambio.getComuna() != null) artista.setComuna(cambio.getComuna());
        if (cambio.getIcono() != null) artista.setIcono(cambio.getIcono());
        if (cambio.getCategoria() != null) {
            Categoria categoria = categorias.findByNombre(cambio.getCategoria())
                    .orElseThrow(() -> new IllegalStateException(
                            "La categoría " + cambio.getCategoria() + " ya no existe"));
            artista.setCategorias(new ArrayList<>(List.of(categoria)));
        }
        if (cambio.getFotoArchivo() != null) {
            galeria.borrarAlConfirmar(GaleriaService.nombreDesdeUrl(artista.getUrlImagenPerfil()));
            artista.setUrlImagenPerfil("/media/" + cambio.getFotoArchivo());
        }

        medias.findByArtistaIdAndEstado(artista.getId(), EstadoMedia.PENDIENTE)
                .forEach(media -> media.setEstado(EstadoMedia.PUBLICADO));

        cambio.setEstado(EstadoCambio.APROBADO);
        cambio.setFechaRevision(LocalDateTime.now());
    }

    @Transactional
    public void rechazar(Long cambioId, String motivo) {
        if (motivo == null || motivo.isBlank()) {
            throw new IllegalArgumentException("Debe indicar un motivo de rechazo");
        }
        CambioArtista cambio = pendiente(cambioId);

        galeria.borrarAlConfirmar(cambio.getFotoArchivo());
        medias.findByArtistaIdAndEstado(cambio.getArtista().getId(), EstadoMedia.PENDIENTE)
                .forEach(galeria::quitar);

        cambio.setEstado(EstadoCambio.RECHAZADO);
        cambio.setMotivoRechazo(motivo.trim().length() > 500 ? motivo.trim().substring(0, 500) : motivo.trim());
        cambio.setFechaRevision(LocalDateTime.now());
    }

    private CambioArtista pendiente(Long cambioId) {
        return cambios.findById(cambioId)
                .filter(c -> c.getEstado() == EstadoCambio.PENDIENTE)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Ese cambio ya no está pendiente"));
    }
}
