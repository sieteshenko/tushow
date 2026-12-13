package cl.enescena.service;

import cl.enescena.dto.CrearDisponibilidadRequest;
import cl.enescena.dto.MiShowResponse;
import cl.enescena.dto.PaqueteRequest;
import cl.enescena.dto.PerfilShowRequest;
import cl.enescena.model.*;
import cl.enescena.repository.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Panel "Mi show". Fechas, opciones y contacto se aplican al instante.
 * Nombre, descripción, ubicación, ícono, categoría y fotos de un show ya publicado
 * quedan en revisión (cambios_artista / media PENDIENTE) hasta que el admin los apruebe.
 */
@Service
public class MiShowService {

    private final ArtistaRepository artistas;
    private final CategoriaRepository categorias;
    private final PaqueteShowRepository paquetes;
    private final DisponibilidadArtistaRepository fechas;
    private final ReservaRepository reservas;
    private final CambioArtistaRepository cambios;
    private final MediaArtistaRepository medias;
    private final GaleriaService galeria;

    public MiShowService(
            ArtistaRepository artistas,
            CategoriaRepository categorias,
            PaqueteShowRepository paquetes,
            DisponibilidadArtistaRepository fechas,
            ReservaRepository reservas,
            CambioArtistaRepository cambios,
            MediaArtistaRepository medias,
            GaleriaService galeria
    ) {
        this.artistas = artistas;
        this.categorias = categorias;
        this.paquetes = paquetes;
        this.fechas = fechas;
        this.reservas = reservas;
        this.cambios = cambios;
        this.medias = medias;
        this.galeria = galeria;
    }

    // ---------------------------------------------------------------- lectura

    @Transactional(readOnly = true)
    public List<MiShowResponse> misShows(Long usuarioId) {
        return artistas.findByUsuarioIdOrderByIdAsc(usuarioId)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    // ---------------------------------------------------------------- perfil y fotos

    @Transactional
    public MiShowResponse editarPerfil(Long usuarioId, Long artistaId, PerfilShowRequest datos, MultipartFile foto) {
        Artista artista = propio(usuarioId, artistaId, false);

        String nombre = texto(datos.nombreArtistico());
        if (nombre == null || nombre.length() > 255) {
            throw new IllegalArgumentException("Ingresa el nombre artístico");
        }
        Categoria categoria = categorias.findByNombre(datos.categoria())
                .orElseThrow(() -> new IllegalArgumentException("Categoría no encontrada: " + datos.categoria()));

        // Contacto: privado, no se publica; se aplica siempre al instante.
        artista.setNombreContacto(texto(datos.nombreContacto()));
        String correo = texto(datos.correoContacto());
        if (correo != null) {
            artista.setCorreoContacto(UsuarioService.normalizarCorreo(correo));
        }
        artista.setTelefonoContacto(texto(datos.telefonoContacto()));

        if (artista.getEstado() != EstadoArtista.PUBLICADO) {
            // Aún no es público: se edita directo. Si fue rechazado, vuelve a revisión.
            artista.setNombreArtistico(nombre);
            artista.setBiografia(texto(datos.biografia()));
            artista.setRegion(texto(datos.region()));
            artista.setComuna(texto(datos.comuna()));
            artista.setIcono(texto(datos.icono()));
            artista.setCategorias(new java.util.ArrayList<>(List.of(categoria)));
            if (foto != null) {
                galeria.borrarAlConfirmar(GaleriaService.nombreDesdeUrl(artista.getUrlImagenPerfil()));
                artista.setUrlImagenPerfil("/media/" + galeria.guardarFoto(foto));
            }
            volverARevisionSiRechazado(artista);
            return toResponse(artista);
        }

        // Publicado: lo que cambie queda pendiente; un cambio nuevo reemplaza al pendiente anterior.
        CambioArtista cambio = cambios.findFirstByArtistaIdAndEstado(artistaId, EstadoCambio.PENDIENTE)
                .orElseGet(() -> {
                    CambioArtista nuevo = new CambioArtista();
                    nuevo.setArtista(artista);
                    return nuevo;
                });
        cambio.setNombreArtistico(siCambia(nombre, artista.getNombreArtistico()));
        cambio.setBiografia(siCambia(texto(datos.biografia()), artista.getBiografia()));
        cambio.setRegion(siCambia(texto(datos.region()), artista.getRegion()));
        cambio.setComuna(siCambia(texto(datos.comuna()), artista.getComuna()));
        cambio.setIcono(siCambia(texto(datos.icono()), artista.getIcono()));
        cambio.setCategoria(siCambia(categoria.getNombre(), categoriaActual(artista)));
        if (foto != null) {
            galeria.borrarAlConfirmar(cambio.getFotoArchivo());
            cambio.setFotoArchivo(galeria.guardarFoto(foto));
        }

        if (tieneContenido(cambio)) {
            cambios.save(cambio);
        } else if (cambio.getId() != null) {
            cambios.delete(cambio);
        }
        return toResponse(artista);
    }

    @Transactional
    public MiShowResponse agregarMedios(Long usuarioId, Long artistaId, List<MultipartFile> archivos) {
        Artista artista = propio(usuarioId, artistaId, false);
        if (archivos == null || archivos.isEmpty()) {
            throw new IllegalArgumentException("Elige al menos una foto o video");
        }

        if (artista.getEstado() == EstadoArtista.PUBLICADO) {
            galeria.agregar(artista, archivos, EstadoMedia.PENDIENTE);
            // El admin revisa las fotos nuevas en "Cambios pendientes".
            if (cambios.findFirstByArtistaIdAndEstado(artistaId, EstadoCambio.PENDIENTE).isEmpty()) {
                CambioArtista cambio = new CambioArtista();
                cambio.setArtista(artista);
                cambios.save(cambio);
            }
        } else {
            galeria.agregar(artista, archivos, EstadoMedia.PUBLICADO);
            volverARevisionSiRechazado(artista);
        }

        return toResponse(artista);
    }

    @Transactional
    public MiShowResponse quitarMedio(Long usuarioId, Long artistaId, Long mediaId) {
        Artista artista = propio(usuarioId, artistaId, false);
        MediaArtista media = medias.findById(mediaId)
                .filter(m -> m.getArtista().getId().equals(artistaId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Foto no encontrada"));
        galeria.quitar(media);
        medias.flush();
        limpiarCambioVacio(artistaId);
        return toResponse(artista);
    }

    // ---------------------------------------------------------------- opciones

    @Transactional
    public MiShowResponse crearPaquete(Long usuarioId, Long artistaId, PaqueteRequest datos) {
        Artista artista = propio(usuarioId, artistaId, true);
        ValidacionShow.paquete(datos.nombre(), datos.duracionMinutos(), datos.precio());

        int orden = paquetes.findByArtistaIdOrderByOrdenAsc(artistaId).stream()
                .map(PaqueteShow::getOrden)
                .filter(Objects::nonNull)
                .max(Integer::compare)
                .orElse(0);

        PaqueteShow paquete = new PaqueteShow();
        paquete.setArtista(artista);
        paquete.setNombre(datos.nombre().trim());
        paquete.setDescripcion(texto(datos.descripcion()));
        paquete.setDuracionMinutos(datos.duracionMinutos());
        paquete.setPrecio(datos.precio());
        paquete.setMoneda("CLP");
        paquete.setActivo(true);
        paquete.setOrden(orden + 1);
        paquetes.save(paquete);
        return toResponse(artista);
    }

    /** Las reservas ya hechas guardan su propia copia de nombre, duración y precio. */
    @Transactional
    public MiShowResponse editarPaquete(Long usuarioId, Long artistaId, Long paqueteId, PaqueteRequest datos) {
        Artista artista = propio(usuarioId, artistaId, true);
        PaqueteShow paquete = paqueteDe(artistaId, paqueteId);
        ValidacionShow.paquete(datos.nombre(), datos.duracionMinutos(), datos.precio());

        paquete.setNombre(datos.nombre().trim());
        paquete.setDescripcion(texto(datos.descripcion()));
        paquete.setDuracionMinutos(datos.duracionMinutos());
        paquete.setPrecio(datos.precio());
        if (datos.activo() != null) {
            cambiarActivo(artista, paquete, datos.activo());
        }
        return toResponse(artista);
    }

    /** No se borra (puede tener reservas): se desactiva y deja de ofrecerse. */
    @Transactional
    public MiShowResponse desactivarPaquete(Long usuarioId, Long artistaId, Long paqueteId) {
        Artista artista = propio(usuarioId, artistaId, true);
        cambiarActivo(artista, paqueteDe(artistaId, paqueteId), false);
        return toResponse(artista);
    }

    // ---------------------------------------------------------------- fechas

    @Transactional
    public MiShowResponse agregarFecha(Long usuarioId, Long artistaId, CrearDisponibilidadRequest datos) {
        Artista artista = propio(usuarioId, artistaId, true);
        ValidacionShow.fecha(datos.fecha(), datos.horaDesde(), datos.horaHasta());

        DisponibilidadArtista fecha = fechas.findFirstByArtistaIdAndFechaDisponible(artistaId, datos.fecha())
                .orElse(null);
        if (fecha != null && fecha.getEstado() == EstadoDisponibilidad.DISPONIBLE) {
            throw new IllegalStateException("Ya tienes el " + datos.fecha()
                    + " disponible. Quítalo primero si quieres cambiar el horario.");
        }
        if (fecha == null) {
            fecha = new DisponibilidadArtista();
            fecha.setArtista(artista);
            fecha.setFechaDisponible(datos.fecha());
        }
        fecha.setHoraDesde(datos.horaDesde());
        fecha.setHoraHasta(datos.horaHasta());
        fecha.setEstado(EstadoDisponibilidad.DISPONIBLE);
        fechas.save(fecha);
        return toResponse(artista);
    }

    @Transactional
    public MiShowResponse quitarFecha(Long usuarioId, Long artistaId, Long fechaId) {
        Artista artista = propio(usuarioId, artistaId, true);
        DisponibilidadArtista fecha = fechas.findById(fechaId)
                .filter(f -> f.getArtista().getId().equals(artistaId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Fecha no encontrada"));

        if (reservas.existsByArtistaIdAndFechaEventoAndEstadoNotIn(
                artistaId, fecha.getFechaDisponible(), ReservaService.INACTIVAS)) {
            throw new IllegalStateException("Esa fecha tiene reservas activas: no se puede quitar");
        }
        // Las reservas canceladas siguen apuntando a la fecha: en ese caso se bloquea en vez de borrarla.
        if (reservas.existsByDisponibilidadId(fechaId)) {
            fecha.setEstado(EstadoDisponibilidad.BLOQUEADO);
        } else {
            fechas.delete(fecha);
        }
        return toResponse(artista);
    }

    // ---------------------------------------------------------------- internos

    /**
     * Show de la cuenta, o 404 (no se revela si existe). Con bloquear, toma la misma fila
     * que bloquea una reserva, para que no choquen con quitar fechas u opciones.
     */
    private Artista propio(Long usuarioId, Long artistaId, boolean bloquear) {
        return (bloquear ? artistas.findByIdForUpdate(artistaId) : artistas.findById(artistaId))
                .filter(a -> a.getUsuario() != null && a.getUsuario().getId().equals(usuarioId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Show no encontrado"));
    }

    private PaqueteShow paqueteDe(Long artistaId, Long paqueteId) {
        return paquetes.findById(paqueteId)
                .filter(p -> p.getArtista().getId().equals(artistaId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Opción no encontrada"));
    }

    private void cambiarActivo(Artista artista, PaqueteShow paquete, boolean activo) {
        if (!activo && Boolean.TRUE.equals(paquete.getActivo())) {
            if (paquetes.countByArtistaIdAndActivoTrue(artista.getId()) <= 1) {
                throw new IllegalStateException("Tu show debe tener al menos una opción activa");
            }
        }
        paquete.setActivo(activo);
    }

    private void volverARevisionSiRechazado(Artista artista) {
        if (artista.getEstado() == EstadoArtista.RECHAZADO) {
            artista.setEstado(EstadoArtista.PENDIENTE_REVISION);
            artista.setMotivoRechazo(null);
        }
    }

    private void limpiarCambioVacio(Long artistaId) {
        cambios.findFirstByArtistaIdAndEstado(artistaId, EstadoCambio.PENDIENTE)
                .filter(c -> !tieneContenido(c))
                .ifPresent(cambios::delete);
    }

    /** Un cambio vale la pena si modifica algún campo o hay fotos nuevas esperando revisión. */
    private boolean tieneContenido(CambioArtista c) {
        boolean campos = c.getNombreArtistico() != null || c.getBiografia() != null || c.getRegion() != null
                || c.getComuna() != null || c.getIcono() != null || c.getCategoria() != null
                || c.getFotoArchivo() != null;
        return campos || !medias.findByArtistaIdAndEstado(c.getArtista().getId(), EstadoMedia.PENDIENTE).isEmpty();
    }

    MiShowResponse toResponse(Artista artista) {
        Long id = artista.getId();
        LocalDate hoy = LocalDate.now();

        // Consultas (no las colecciones del artista): Hibernate guarda antes los cambios de esta transacción.
        List<MiShowResponse.Paquete> listaPaquetes = paquetes.findByArtistaIdOrderByOrdenAsc(id).stream()
                .map(p -> new MiShowResponse.Paquete(p.getId(), p.getNombre(), p.getDescripcion(),
                        p.getDuracionMinutos(), p.getPrecio(), Boolean.TRUE.equals(p.getActivo())))
                .toList();

        List<MiShowResponse.Fecha> listaFechas = fechas
                .findByArtistaIdAndEstadoAndFechaDisponibleGreaterThanEqualOrderByFechaDisponibleAsc(
                        id, EstadoDisponibilidad.DISPONIBLE, hoy)
                .stream()
                .map(f -> new MiShowResponse.Fecha(f.getId(), f.getFechaDisponible(), f.getHoraDesde(),
                        f.getHoraHasta(), reservas.existsByArtistaIdAndFechaEventoAndEstadoNotIn(
                        id, f.getFechaDisponible(), ReservaService.INACTIVAS)))
                .toList();

        MiShowResponse.Cambio cambio = cambios.findFirstByArtistaIdOrderByIdDesc(id)
                .filter(c -> c.getEstado() != EstadoCambio.APROBADO)
                .map(c -> new MiShowResponse.Cambio(c.getId(), c.getEstado().name(), c.getMotivoRechazo(),
                        propuesto(artista, c)))
                .orElse(null);

        List<MiShowResponse.ReservaRecibida> recibidas = reservas
                .findByArtistaIdOrderByFechaEventoDescHoraEventoDesc(id)
                .stream()
                .map(r -> new MiShowResponse.ReservaRecibida(r.getFolio(), r.getFechaEvento(), r.getHoraEvento(),
                        r.getNombrePaquete(), r.getDuracionMinutos(), r.getNombreCliente(), r.getCorreoCliente(),
                        r.getTelefonoCliente(), r.getDireccionEvento(), r.getComunaEvento(), r.getRegionEvento(),
                        r.getCantidadInvitados(), r.getMensajeCliente(), r.getSubtotal(),
                        r.getEstado() == null ? null : r.getEstado().name()))
                .toList();

        List<MediaArtista> todas = medias.findByArtistaIdOrderByOrdenAsc(id);

        return new MiShowResponse(
                id,
                artista.getSlug(),
                artista.getEstado().name(),
                artista.getMotivoRechazo(),
                perfil(artista),
                artista.getNombreContacto(),
                artista.getCorreoContacto(),
                artista.getTelefonoContacto(),
                listaPaquetes,
                listaFechas,
                todas.stream()
                        .map(m -> new cl.enescena.dto.MediaResponse(m.getId(), "/media/" + m.getArchivo(),
                                m.getTipo().name(), m.getEstado().name()))
                        .toList(),
                cambio,
                recibidas
        );
    }

    static MiShowResponse.Perfil perfil(Artista artista) {
        return new MiShowResponse.Perfil(
                artista.getNombreArtistico(),
                artista.getBiografia(),
                artista.getRegion(),
                artista.getComuna(),
                artista.getIcono(),
                categoriaActual(artista),
                artista.getUrlImagenPerfil()
        );
    }

    /** Cómo quedaría el perfil si se aprueba el cambio. */
    static MiShowResponse.Perfil propuesto(Artista artista, CambioArtista c) {
        return new MiShowResponse.Perfil(
                c.getNombreArtistico() != null ? c.getNombreArtistico() : artista.getNombreArtistico(),
                c.getBiografia() != null ? c.getBiografia() : artista.getBiografia(),
                c.getRegion() != null ? c.getRegion() : artista.getRegion(),
                c.getComuna() != null ? c.getComuna() : artista.getComuna(),
                c.getIcono() != null ? c.getIcono() : artista.getIcono(),
                c.getCategoria() != null ? c.getCategoria() : categoriaActual(artista),
                c.getFotoArchivo() != null ? "/media/" + c.getFotoArchivo() : artista.getUrlImagenPerfil()
        );
    }

    static String categoriaActual(Artista artista) {
        return artista.getCategorias() == null || artista.getCategorias().isEmpty()
                ? null
                : artista.getCategorias().get(0).getNombre();
    }

    private static String siCambia(String nuevo, String actual) {
        return Objects.equals(nuevo, actual) ? null : nuevo;
    }

    private static String texto(String valor) {
        if (valor == null) {
            return null;
        }
        String limpio = valor.trim();
        return limpio.isEmpty() ? null : limpio;
    }
}
