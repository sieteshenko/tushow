package cl.enescena.service;

import cl.enescena.dto.MediaResponse;
import cl.enescena.model.Artista;
import cl.enescena.model.EstadoMedia;
import cl.enescena.model.MediaArtista;
import cl.enescena.repository.MediaArtistaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.List;

/**
 * Archivos de foto de perfil y galería ligados a la transacción:
 * si la transacción falla se borran los recién escritos, y los reemplazados
 * solo se borran cuando la transacción se confirma.
 */
@Service
public class GaleriaService {

    public static final int MAX_GALERIA = 6;

    private final MediaStorage storage;
    private final MediaArtistaRepository medias;

    public GaleriaService(MediaStorage storage, MediaArtistaRepository medias) {
        this.storage = storage;
        this.medias = medias;
    }

    /** Guarda la foto de perfil y devuelve el nombre del archivo. */
    public String guardarFoto(MultipartFile foto) {
        MediaStorage.Archivo archivo = storage.guardar(foto, true, "La foto de perfil");
        borrarSiFalla(archivo.nombre());
        return archivo.nombre();
    }

    /** Agrega archivos al final de la galería, respetando el máximo de 6 por artista. */
    public void agregar(Artista artista, List<MultipartFile> archivos, EstadoMedia estado) {
        if (archivos == null || archivos.isEmpty()) {
            return;
        }
        long actuales = artista.getId() == null ? 0 : medias.countByArtistaId(artista.getId());
        if (actuales + archivos.size() > MAX_GALERIA) {
            throw new IllegalArgumentException("Puedes tener hasta " + MAX_GALERIA
                    + " fotos o videos" + (actuales > 0 ? " (ya tienes " + actuales + ")" : ""));
        }

        int orden = artista.getId() == null ? 0 : medias.maxOrden(artista.getId());
        int numero = 1;
        for (MultipartFile item : archivos) {
            MediaStorage.Archivo archivo =
                    storage.guardar(item, false, "El archivo " + numero++ + " de la galería");
            borrarSiFalla(archivo.nombre());

            MediaArtista media = new MediaArtista();
            media.setArtista(artista);
            media.setTipo(archivo.tipo());
            media.setArchivo(archivo.nombre());
            media.setContentType(archivo.contentType());
            media.setTamanoBytes(archivo.tamano());
            media.setOrden(++orden);
            media.setEstado(estado);
            medias.save(media);
        }
    }

    public void quitar(MediaArtista media) {
        medias.delete(media);
        borrarAlConfirmar(media.getArchivo());
    }

    /** Borra el archivo del disco solo si la transacción se confirma. */
    public void borrarAlConfirmar(String archivo) {
        if (archivo == null) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                storage.borrar(archivo);
            }
        });
    }

    public static String nombreDesdeUrl(String url) {
        return url != null && url.startsWith("/media/") ? url.substring("/media/".length()) : null;
    }

    public List<MediaResponse> respuesta(Artista artista, boolean soloPublicadas) {
        if (artista.getMedios() == null) {
            return List.of();
        }
        List<MediaResponse> lista = new ArrayList<>();
        for (MediaArtista media : artista.getMedios()) {
            if (soloPublicadas && media.getEstado() != EstadoMedia.PUBLICADO) {
                continue;
            }
            lista.add(new MediaResponse(
                    media.getId(),
                    "/media/" + media.getArchivo(),
                    media.getTipo().name(),
                    media.getEstado().name()
            ));
        }
        return lista;
    }

    private void borrarSiFalla(String archivo) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) {
                    storage.borrar(archivo);
                }
            }
        });
    }
}
