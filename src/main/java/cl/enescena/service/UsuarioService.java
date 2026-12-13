package cl.enescena.service;

import cl.enescena.dto.UsuarioResponse;
import cl.enescena.model.*;
import cl.enescena.repository.ArtistaRepository;
import cl.enescena.repository.ReservaRepository;
import cl.enescena.repository.TokenUsuarioRepository;
import cl.enescena.repository.UsuarioRepository;
import cl.enescena.security.SesionUsuario;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

@Service
public class UsuarioService {

    private static final Duration DURACION_VERIFICACION = Duration.ofHours(24);
    private static final Duration DURACION_RECUPERACION = Duration.ofHours(1);
    private static final Pattern FORMATO_CORREO = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final SecureRandom ALEATORIO = new SecureRandom();

    private final UsuarioRepository usuarios;
    private final TokenUsuarioRepository tokens;
    private final ArtistaRepository artistas;
    private final ReservaRepository reservas;
    private final PasswordEncoder encoder;
    private final CorreoService correos;
    private final String appUrl;
    private final String adminEmail;
    // Se compara contra este hash cuando el correo no existe, para que la respuesta tarde lo mismo.
    private final String hashFalso;

    public UsuarioService(
            UsuarioRepository usuarios,
            TokenUsuarioRepository tokens,
            ArtistaRepository artistas,
            ReservaRepository reservas,
            PasswordEncoder encoder,
            CorreoService correos,
            @Value("${app.url:http://localhost:8080}") String appUrl,
            @Value("${app.admin-email:}") String adminEmail
    ) {
        this.usuarios = usuarios;
        this.tokens = tokens;
        this.artistas = artistas;
        this.reservas = reservas;
        this.encoder = encoder;
        this.correos = correos;
        this.appUrl = appUrl.replaceAll("/+$", "");
        this.adminEmail = adminEmail.trim().toLowerCase(Locale.ROOT);
        this.hashFalso = encoder.encode("cuenta-inexistente-" + ALEATORIO.nextLong());
    }

    // ---------------------------------------------------------------- registro

    /** Siempre responde igual: no revela si el correo ya tenía cuenta. */
    @Transactional
    public void registrar(String nombre, String correo, String password) {
        String limpio = normalizarCorreo(correo);
        String nombreLimpio = validarNombre(nombre);
        validarPassword(password);

        Optional<Usuario> existente = usuarios.findByCorreo(limpio);
        if (existente.isPresent() && existente.get().isCorreoVerificado()) {
            Usuario usuario = existente.get();
            correos.enviarEnlace(usuario.getCorreo(), usuario.getNombre(),
                    "Ya tienes una cuenta en SHOW*BOOK",
                    "Alguien intentó crear una cuenta con tu correo, pero ya tienes una. "
                            + "Si olvidaste tu contraseña, puedes crear una nueva.",
                    "Recuperar contraseña",
                    appUrl + "/#/recuperar");
            return;
        }

        // Sin verificar: quien confirme el correo es quien lo controla, así que se reemplazan los datos.
        Usuario usuario = existente.orElseGet(Usuario::new);
        usuario.setCorreo(limpio);
        usuario.setNombre(nombreLimpio);
        usuario.setPasswordHash(encoder.encode(password));
        usuario = usuarios.save(usuario);
        enviarVerificacion(usuario);
    }

    @Transactional
    public void reenviarVerificacion(String correo) {
        buscarPorCorreo(correo)
                .filter(usuario -> !usuario.isCorreoVerificado())
                .ifPresent(this::enviarVerificacion);
    }

    @Transactional
    public Usuario verificar(String token) {
        Usuario usuario = consumir(token, TipoToken.VERIFICACION);
        marcarVerificado(usuario);
        alIngresar(usuario);
        return usuario;
    }

    // ---------------------------------------------------------------- ingreso

    @Transactional
    public Usuario ingresar(String correo, String password) {
        Usuario usuario = buscarPorCorreo(correo).orElse(null);
        String hash = usuario != null && usuario.getPasswordHash() != null
                ? usuario.getPasswordHash()
                : hashFalso;
        boolean correcta = password != null && encoder.matches(password, hash);

        if (usuario == null || usuario.getPasswordHash() == null || !correcta) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Correo o contraseña incorrectos");
        }
        if (!usuario.isCorreoVerificado()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Confirma tu correo antes de ingresar. Revisa tu bandeja o pide un enlace nuevo.");
        }
        alIngresar(usuario);
        return usuario;
    }

    /**
     * Ingreso con Google. Si ya existe una cuenta con ese correo se vinculan; si esa cuenta
     * nunca confirmó su correo, se borra su contraseña: pudo crearla otra persona.
     */
    @Transactional
    public Usuario ingresarConGoogle(String sub, String correo, String nombre, boolean correoVerificado) {
        if (!correoVerificado) {
            throw new IllegalArgumentException("Tu cuenta de Google no tiene el correo verificado");
        }
        String limpio = normalizarCorreo(correo);

        Usuario usuario = usuarios.findByGoogleSub(sub)
                .or(() -> usuarios.findByCorreo(limpio))
                .orElse(null);

        if (usuario == null) {
            usuario = new Usuario();
            usuario.setCorreo(limpio);
            usuario.setNombre(nombreDesde(nombre, limpio));
        } else if (usuario.getGoogleSub() == null && !usuario.isCorreoVerificado()) {
            usuario.setPasswordHash(null);
        }
        usuario.setGoogleSub(sub);
        usuario = usuarios.save(usuario);

        marcarVerificado(usuario);
        alIngresar(usuario);
        return usuario;
    }

    // ---------------------------------------------------------------- recuperación

    @Transactional
    public void solicitarRecuperacion(String correo) {
        buscarPorCorreo(correo).ifPresent(usuario -> {
            String token = crearToken(usuario, TipoToken.RECUPERACION, DURACION_RECUPERACION);
            correos.enviarEnlace(usuario.getCorreo(), usuario.getNombre(),
                    "Crea una nueva contraseña",
                    "Recibimos una solicitud para cambiar la contraseña de tu cuenta. El enlace vence en 1 hora.",
                    "Crear nueva contraseña",
                    appUrl + "/#/restablecer/" + token);
        });
    }

    /** Cambia la contraseña. Quien la cambia demuestra controlar el correo, así que queda verificado. */
    @Transactional
    public Usuario restablecer(String token, String password) {
        validarPassword(password);
        Usuario usuario = consumir(token, TipoToken.RECUPERACION);
        usuario.setPasswordHash(encoder.encode(password));
        marcarVerificado(usuario);
        alIngresar(usuario);
        return usuario;
    }

    // ---------------------------------------------------------------- perfiles

    @Transactional(readOnly = true)
    public UsuarioResponse respuesta(Long id) {
        Usuario usuario = usuarios.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Debes iniciar sesión"));
        return toResponse(usuario);
    }

    @Transactional(readOnly = true)
    public List<UsuarioResponse> buscar(String texto) {
        String filtro = texto == null ? "" : texto.trim().toLowerCase(Locale.ROOT);
        return usuarios.findTop50ByCorreoContainingOrderByCorreoAsc(filtro)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public UsuarioResponse cambiarRol(Long id, String rol, Optional<SesionUsuario> quienCambia) {
        RolUsuario nuevo;
        try {
            nuevo = RolUsuario.valueOf(rol == null ? "" : rol.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Perfil no válido. Usa BASICO, ARTISTA, MANAGER o ADMIN");
        }

        Usuario usuario = usuarios.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado"));

        boolean esSuPropiaCuenta = quienCambia.map(s -> s.id().equals(id)).orElse(false);
        if (esSuPropiaCuenta && nuevo != RolUsuario.ADMIN) {
            throw new IllegalStateException("No puedes quitarte tu propio perfil de administrador");
        }

        usuario.setRol(nuevo);
        return toResponse(usuario);
    }

    /** Al aprobar su primer show, una cuenta BASICO pasa a ARTISTA. Manager y admin conservan su perfil. */
    @Transactional
    public void alAprobarShow(Usuario duenio) {
        if (duenio != null && duenio.getRol() == RolUsuario.BASICO) {
            duenio.setRol(RolUsuario.ARTISTA);
        }
    }

    public UsuarioResponse toResponse(Usuario usuario) {
        return new UsuarioResponse(
                usuario.getId(),
                usuario.getNombre(),
                usuario.getCorreo(),
                usuario.getRol().name(),
                usuario.isCorreoVerificado(),
                usuario.getPasswordHash() != null,
                usuario.getGoogleSub() != null,
                artistas.existsByUsuarioId(usuario.getId()),
                usuario.getFechaCreacion(),
                usuario.getUltimoAcceso()
        );
    }

    // ---------------------------------------------------------------- internos

    private void enviarVerificacion(Usuario usuario) {
        String token = crearToken(usuario, TipoToken.VERIFICACION, DURACION_VERIFICACION);
        correos.enviarEnlace(usuario.getCorreo(), usuario.getNombre(),
                "Confirma tu correo",
                "Para activar tu cuenta en SHOW*BOOK, confirma tu correo. El enlace vence en 24 horas.",
                "Confirmar correo",
                appUrl + "/#/verificar/" + token);
    }

    /**
     * Correo verificado: se le asocian los shows y reservas antiguos hechos con ese correo,
     * y si ya tiene un show publicado pasa a ARTISTA.
     */
    private void marcarVerificado(Usuario usuario) {
        usuario.setCorreoVerificado(true);
        usuarios.saveAndFlush(usuario);
        artistas.asociarPorCorreo(usuario, usuario.getCorreo());
        reservas.asociarPorCorreo(usuario, usuario.getCorreo());
        if (usuario.getRol() == RolUsuario.BASICO
                && artistas.existsByUsuarioIdAndEstado(usuario.getId(), EstadoArtista.PUBLICADO)) {
            usuario.setRol(RolUsuario.ARTISTA);
        }
    }

    private void alIngresar(Usuario usuario) {
        usuario.setUltimoAcceso(LocalDateTime.now());
        if (!adminEmail.isEmpty()
                && usuario.isCorreoVerificado()
                && usuario.getCorreo().equals(adminEmail)) {
            usuario.setRol(RolUsuario.ADMIN);
        }
    }

    private String crearToken(Usuario usuario, TipoToken tipo, Duration duracion) {
        tokens.invalidar(usuario.getId(), tipo);

        byte[] bytes = new byte[32];
        ALEATORIO.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        TokenUsuario registro = new TokenUsuario();
        registro.setUsuario(usuario);
        registro.setTipo(tipo);
        registro.setTokenHash(sha256(token));
        registro.setExpira(LocalDateTime.now().plus(duracion));
        tokens.save(registro);
        return token;
    }

    private Usuario consumir(String token, TipoToken tipo) {
        if (token == null || token.isBlank() || token.length() > 100) {
            throw new IllegalArgumentException("El enlace no es válido");
        }
        TokenUsuario registro = tokens.findByTokenHash(sha256(token.trim()))
                .filter(t -> t.getTipo() == tipo)
                .filter(t -> !t.isUsado())
                .filter(t -> t.getExpira().isAfter(LocalDateTime.now()))
                .orElseThrow(() -> new IllegalArgumentException(
                        "El enlace no es válido o ya venció. Pide uno nuevo."));
        registro.setUsado(true);
        return registro.getUsuario();
    }

    private Optional<Usuario> buscarPorCorreo(String correo) {
        try {
            return usuarios.findByCorreo(normalizarCorreo(correo));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    public static String normalizarCorreo(String correo) {
        String limpio = correo == null ? "" : correo.trim().toLowerCase(Locale.ROOT);
        if (limpio.length() > 190 || !FORMATO_CORREO.matcher(limpio).matches()) {
            throw new IllegalArgumentException("Ingresa un correo válido");
        }
        return limpio;
    }

    private static String validarNombre(String nombre) {
        String limpio = nombre == null ? "" : nombre.trim();
        if (limpio.isEmpty() || limpio.length() > 120) {
            throw new IllegalArgumentException("Ingresa tu nombre (máximo 120 caracteres)");
        }
        return limpio;
    }

    private static void validarPassword(String password) {
        // BCrypt solo usa los primeros 72 bytes.
        if (password == null || password.length() < 8
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("La contraseña debe tener entre 8 y 72 caracteres");
        }
    }

    private static String nombreDesde(String nombre, String correo) {
        String limpio = nombre == null ? "" : nombre.trim();
        if (limpio.isEmpty()) {
            limpio = correo.substring(0, correo.indexOf('@'));
        }
        return limpio.length() > 120 ? limpio.substring(0, 120) : limpio;
    }

    private static String sha256(String valor) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(valor.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
