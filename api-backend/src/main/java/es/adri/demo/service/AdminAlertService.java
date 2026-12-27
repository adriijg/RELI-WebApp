package es.adri.demo.service;

import es.adri.demo.model.Role;
import es.adri.demo.repository.UserRepository;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Alertas por correo solo para el admin (Adrián): scraping automático que
 * falla, Novanet que rechaza el dispositivo, martes sin datos, correo que
 * no sale...
 * <p>
 * Una alerta por incidente, no por reintento: la misma clave no se repite
 * en {@value #SUPPRESS_HOURS} h y se limpia cuando el problema se resuelve
 * ({@link #clear(String)}), para que si vuelve a pasar sí avise. La
 * deduplicación es en memoria: un reinicio del backend puede repetir una
 * alerta, que es preferible a quedarse sin aviso.
 * <p>
 * Destinatarios: {@code ADMIN_ALERT_EMAIL} si está definida; si no, la
 * cuenta remitente del club ({@code GMAIL_USER}) y los usuarios con rol
 * ADMIN y email verificado.
 */
@Service
public class AdminAlertService {

    private static final Logger log = LoggerFactory.getLogger(AdminAlertService.class);
    static final long SUPPRESS_HOURS = 12;

    private final AsyncEmailService asyncEmailService;
    private final EmailService emailService;
    private final UserRepository userRepository;
    private final ConcurrentHashMap<String, LocalDateTime> lastSentByKey = new ConcurrentHashMap<>();

    @Value("${app.email.admin-alert-to:}")
    private String adminAlertTo;

    @Value("${app.email.from:}")
    private String from;

    public AdminAlertService(AsyncEmailService asyncEmailService, EmailService emailService,
                             UserRepository userRepository) {
        this.asyncEmailService = asyncEmailService;
        this.emailService = emailService;
        this.userRepository = userRepository;
    }

    /**
     * Manda la alerta si no se mandó ya por el mismo incidente.
     *
     * @return true si se envió a al menos un destinatario
     */
    public boolean alert(String incidentKey, String subject, String bodyText) {
        if (!emailService.isEnabled()) {
            log.warn("Alerta admin no enviada (correo desactivado): {} — {}", incidentKey, subject);
            return false;
        }
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime last = lastSentByKey.get(incidentKey);
        if (last != null && Duration.between(last, now).toHours() < SUPPRESS_HOURS) {
            log.info("Alerta admin repetida suprimida ({}): {}", incidentKey, subject);
            return false;
        }
        Set<String> recipients = recipients();
        if (recipients.isEmpty()) {
            log.warn("Alerta admin sin destinatarios ({}): {}", incidentKey, subject);
            return false;
        }
        String html = "<p>" + escapeHtml(bodyText).replace("\n", "<br>") + "</p>"
                + "<p>— Aviso automático de la web de Real Lisiados. "
                + "No se repetirá por el mismo incidente.</p>";
        boolean anySent = false;
        for (String recipient : recipients) {
            anySent |= asyncEmailService.sendWithRetrySync(recipient, "[RELI] " + subject, html);
        }
        if (anySent) {
            lastSentByKey.put(incidentKey, now);
        }
        return anySent;
    }

    /** El incidente se resolvió: la próxima vez que pase, sí hay que avisar. */
    public void clear(String incidentKey) {
        lastSentByKey.remove(incidentKey);
    }

    /** Limpia todas las alertas cuyo prefijo coincide (p. ej. una competición). */
    public void clearByPrefix(String prefix) {
        lastSentByKey.keySet().removeIf(key -> key.startsWith(prefix));
    }

    private Set<String> recipients() {
        Set<String> recipients = new LinkedHashSet<>();
        if (adminAlertTo != null && !adminAlertTo.isBlank()) {
            recipients.add(adminAlertTo.trim());
        } else if (from != null && !from.isBlank()) {
            recipients.add(from.trim());
        }
        try {
            userRepository.findByEmailVerifiedTrue().stream()
                    .filter(user -> user.getRole() == Role.ROLE_ADMIN)
                    .map(user -> user.getEmail())
                    .filter(email -> email != null && !email.isBlank())
                    .forEach(recipients::add);
        } catch (Exception e) {
            log.warn("No se pudieron leer los admins para la alerta: {}", e.getMessage());
        }
        return recipients;
    }

    private static String escapeHtml(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
