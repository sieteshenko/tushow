package cl.enescena.security;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Límite de intentos en memoria (ventana deslizante) contra fuerza bruta y envío masivo de correos.
 * Se reinicia con cada deploy; suficiente para una sola instancia.
 */
@Component
public class LimiteIntentos {

    private static final int MAX_CLAVES = 50_000;

    private final Map<String, Deque<Long>> intentos = new ConcurrentHashMap<>();

    public void verificar(String clave, int maximo, Duration ventana) {
        long ahora = System.currentTimeMillis();
        long desde = ahora - ventana.toMillis();
        if (intentos.size() > MAX_CLAVES) {
            limpiar(desde);
        }
        Deque<Long> registro = intentos.computeIfAbsent(clave, k -> new ArrayDeque<>());
        synchronized (registro) {
            while (!registro.isEmpty() && registro.peekFirst() < desde) {
                registro.pollFirst();
            }
            if (registro.size() >= maximo) {
                throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                        "Demasiados intentos. Espera unos minutos y vuelve a intentarlo.");
            }
            registro.addLast(ahora);
        }
    }

    /** Tras un ingreso correcto, los fallos anteriores de esa clave dejan de contar. */
    public void olvidar(String clave) {
        intentos.remove(clave);
    }

    private void limpiar(long desde) {
        intentos.entrySet().removeIf(entrada -> {
            synchronized (entrada.getValue()) {
                Long ultimo = entrada.getValue().peekLast();
                return ultimo == null || ultimo < desde;
            }
        });
    }
}
