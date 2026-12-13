package cl.enescena.service;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.HtmlUtils;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Envía correos por la API HTTPS de Brevo (Railway bloquea SMTP fuera del plan Pro).
 * Sin BREVO_API_KEY, escribe el enlace en el log para poder probar en local.
 * El envío ocurre en segundo plano y solo si la transacción se confirma.
 */
@Service
public class CorreoService {

    private static final Logger log = LoggerFactory.getLogger(CorreoService.class);

    private final String apiKey;
    private final String remitente;
    private final RestClient cliente;
    private final ExecutorService envios = Executors.newSingleThreadExecutor(r -> {
        Thread hilo = new Thread(r, "envio-correos");
        hilo.setDaemon(true);
        return hilo;
    });

    public CorreoService(
            @Value("${app.mail.brevo-api-key:}") String apiKey,
            @Value("${app.mail.from:}") String remitente
    ) {
        this.apiKey = apiKey;
        this.remitente = remitente;

        SimpleClientHttpRequestFactory tiempos = new SimpleClientHttpRequestFactory();
        tiempos.setConnectTimeout(Duration.ofSeconds(5));
        tiempos.setReadTimeout(Duration.ofSeconds(15));
        this.cliente = RestClient.builder()
                .baseUrl("https://api.brevo.com/v3")
                .requestFactory(tiempos)
                .build();

        if (!activo()) {
            log.warn("Envío de correos desactivado (falta BREVO_API_KEY o MAIL_FROM): "
                    + "los enlaces se escriben en este log.");
        }
    }

    public boolean activo() {
        return !apiKey.isBlank() && !remitente.isBlank();
    }

    /** Correo con un párrafo y un botón. Todo el texto se escapa. */
    public void enviarEnlace(String para, String nombre, String asunto, String mensaje, String boton, String enlace) {
        String html = """
                <div style="font-family:Arial,sans-serif;max-width:480px;margin:auto;color:#1e1e1e">
                  <h2 style="margin:0 0 16px">SHOW*BOOK</h2>
                  <p>Hola %s,</p>
                  <p>%s</p>
                  <p style="margin:28px 0"><a href="%s" style="background:#ff6a00;color:#fff;padding:12px 22px;border-radius:99px;text-decoration:none;font-weight:bold">%s</a></p>
                  <p style="color:#666;font-size:12px">Si no fuiste tú, ignora este correo.</p>
                </div>
                """.formatted(
                HtmlUtils.htmlEscape(nombre),
                HtmlUtils.htmlEscape(mensaje),
                HtmlUtils.htmlEscape(enlace),
                HtmlUtils.htmlEscape(boton)
        );

        Runnable envio = () -> enviar(para, nombre, asunto, html, enlace);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    envios.submit(envio);
                }
            });
        } else {
            envios.submit(envio);
        }
    }

    private void enviar(String para, String nombre, String asunto, String html, String enlace) {
        if (!activo()) {
            log.info("[CORREO] Para {} | {}: {}", para, asunto, enlace);
            return;
        }
        try {
            cliente.post()
                    .uri("/smtp/email")
                    .header("api-key", apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of(
                            "sender", Map.of("name", "SHOW*BOOK", "email", remitente),
                            "to", List.of(Map.of("email", para, "name", nombre)),
                            "subject", asunto,
                            "htmlContent", html
                    ))
                    .retrieve()
                    .toBodilessEntity();
        } catch (Exception e) {
            // No se escribe el enlace: en producción daría acceso a la cuenta a quien lea el log.
            log.error("No se pudo enviar el correo '{}' a {}: {}", asunto, para, e.getMessage());
        }
    }

    @PreDestroy
    void cerrar() {
        envios.shutdown();
    }
}
