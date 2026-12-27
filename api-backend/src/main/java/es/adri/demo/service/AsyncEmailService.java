package es.adri.demo.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/**
 * Envio de correos con reintentos.
 * <p>
 * El envio SMTP puede tardar o fallar de forma puntual; hacerlo en el hilo de la
 * peticion (registro, sincronizacion...) bloquea al usuario y, si falla, el correo
 * se pierde silenciosamente. Aqui se reintenta y, cuando el llamante necesita
 * saber si el correo salio de verdad (verificacion de cuentas, aviso de horario),
 * {@link #sendWithRetrySync} devuelve el resultado en vez de darlo por enviado.
 */
@Service
public class AsyncEmailService {

    private static final Logger log = LoggerFactory.getLogger(AsyncEmailService.class);
    private static final int MAX_ATTEMPTS = 3;

    private final EmailService emailService;

    @Value("${app.email.retry-delay-ms:2000}")
    private long retryDelayMs = 2_000;

    public AsyncEmailService(EmailService emailService) {
        this.emailService = emailService;
    }

    /** Solo para tests: evita esperar los 2 s entre reintentos. */
    void setRetryDelayMsForTest(long retryDelayMs) {
        this.retryDelayMs = retryDelayMs;
    }

    @Async
    public void sendWithRetry(String recipient, String subject, String html) {
        sendWithRetrySync(recipient, subject, html, null);
    }

    @Async
    public void sendWithRetry(String recipient, String subject, String html, String replyTo) {
        sendWithRetrySync(recipient, subject, html, replyTo);
    }

    /**
     * Envia en segundo plano con reintentos y avisa del resultado: exactamente
     * uno de los dos callbacks se ejecuta, para que el llamante solo marque
     * algo como «avisado» cuando SMTP acepto el correo de verdad.
     */
    @Async
    public void sendWithRetryAsync(String recipient, String subject, String html,
                                   Runnable onSuccess, Runnable onFailure) {
        if (sendWithRetrySync(recipient, subject, html, null)) {
            onSuccess.run();
        } else {
            onFailure.run();
        }
    }

    /**
     * Envia con reintentos en el hilo actual y dice si SMTP acepto el correo.
     * Devuelve {@code false} si el correo esta desactivado o si fallan todos
     * los intentos: nunca da un envio por bueno sin confirmacion.
     */
    public boolean sendWithRetrySync(String recipient, String subject, String html) {
        return sendWithRetrySync(recipient, subject, html, null);
    }

    public boolean sendWithRetrySync(String recipient, String subject, String html, String replyTo) {
        if (!emailService.isEnabled()) {
            log.warn("Correo desactivado (EMAIL_ENABLED=false o sin definir): no se envia a {}", recipient);
            return false;
        }
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                emailService.send(recipient, subject, html, replyTo);
                return true;
            } catch (Exception e) {
                log.warn("Fallo enviando correo a {} (intento {}/{}): {}",
                        recipient, attempt, MAX_ATTEMPTS, e.getMessage());
                if (attempt < MAX_ATTEMPTS) {
                    sleep(retryDelayMs);
                }
            }
        }
        log.error("No se pudo enviar el correo a {} tras {} intentos", recipient, MAX_ATTEMPTS);
        return false;
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
