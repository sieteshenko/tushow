package cl.enescena.config;

import cl.enescena.repository.UsuarioRepository;
import cl.enescena.security.GoogleLoginHandler;
import cl.enescena.security.RefrescarSesionFilter;
import cl.enescena.security.Sesiones;
import cl.enescena.security.SpaCsrfTokenRequestHandler;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.authentication.www.BasicAuthenticationEntryPoint;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.web.savedrequest.NullRequestCache;
import org.springframework.security.web.util.matcher.AnyRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

@Configuration
public class SecurityConfig {

    @Value("${admin.username}")
    private String adminUsername;

    @Value("${admin.password}")
    private String adminPassword;

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /** Usuario de admin por HTTP Basic: se mantiene durante la transición a cuentas ADMIN. */
    @Bean
    public UserDetailsService userDetailsService(PasswordEncoder passwordEncoder) {
        var admin = User.builder()
                .username(adminUsername)
                .password(passwordEncoder.encode(adminPassword))
                .roles("ADMIN")
                .build();
        return new InMemoryUserDetailsManager(admin);
    }

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            Sesiones sesiones,
            UsuarioRepository usuarios,
            ObjectProvider<ClientRegistrationRepository> google,
            GoogleLoginHandler googleLoginHandler
    ) throws Exception {

        RequestMatcher zonaAdmin = request -> {
            String ruta = request.getRequestURI();
            return ruta.equals("/admin.html") || ruta.startsWith("/api/admin/");
        };

        // Admin sin sesión: el navegador pide usuario y contraseña (HTTP Basic), como hasta ahora.
        BasicAuthenticationEntryPoint pedirBasic = new BasicAuthenticationEntryPoint();
        pedirBasic.setRealmName("SHOW*BOOK Admin");
        pedirBasic.afterPropertiesSet();

        // Resto de la API: 401 en JSON, sin ventana del navegador.
        AuthenticationEntryPoint sinSesion = (request, response, error) ->
                responderJson(response, 401, "Debes iniciar sesión");

        AccessDeniedHandler denegado = (request, response, error) ->
                responderJson(response, 403, error instanceof CsrfException
                        ? "Tu sesión cambió. Recarga la página e inténtalo de nuevo."
                        : "No tienes permiso para esta acción");

        http
                // Con sesiones por cookie, CSRF es obligatorio: la página envía X-XSRF-TOKEN.
                .csrf(csrf -> csrf
                        .csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
                        .csrfTokenRequestHandler(new SpaCsrfTokenRequestHandler()))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/admin.html", "/api/admin/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/artistas/**").permitAll()
                        .requestMatchers("/api/artistas/**", "/api/reservas/**", "/api/mi-show/**").authenticated()
                        .anyRequest().permitAll())
                .httpBasic(basic -> basic.authenticationEntryPoint(pedirBasic))
                .exceptionHandling(errores -> errores
                        .defaultAuthenticationEntryPointFor(pedirBasic, zonaAdmin)
                        .defaultAuthenticationEntryPointFor(sinSesion, AnyRequestMatcher.INSTANCE)
                        .accessDeniedHandler(denegado))
                // No guardar pedidos anónimos en sesión (crearía sesiones innecesarias).
                .requestCache(cache -> cache.requestCache(new NullRequestCache()))
                // El cierre de sesión es POST /api/auth/salir.
                .logout(logout -> logout.disable())
                .addFilterAfter(new RefrescarSesionFilter(usuarios, sesiones), SecurityContextHolderFilter.class);

        // Ingreso con Google solo si GOOGLE_CLIENT_ID está configurado.
        ClientRegistrationRepository registros = google.getIfAvailable();
        if (registros != null) {
            http.oauth2Login(oauth -> oauth
                    .clientRegistrationRepository(registros)
                    .loginPage("/#/ingresar")
                    .successHandler(googleLoginHandler)
                    .failureHandler((request, response, error) ->
                            response.sendRedirect("/#/ingresar?error=google")));
        }

        return http.build();
    }

    private static void responderJson(HttpServletResponse response, int estado, String mensaje) throws IOException {
        response.setStatus(estado);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("{\"status\":" + estado + ",\"message\":\"" + mensaje + "\"}");
    }
}
