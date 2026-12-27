package es.adri.demo.service;

import es.adri.demo.model.EmailToken;
import es.adri.demo.model.User;
import es.adri.demo.repository.EmailTokenRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static org.springframework.http.HttpStatus.BAD_REQUEST;

/**
 * Tokens de verificación de email y de recuperación de contraseña.
 * <p>
 * Fiabilidad: el correo se envía <b>después del commit</b> que guarda el
 * token (nunca llega un enlace cuyo token no exista aún), con reintentos y
 * resultado comprobado; si SMTP falla tras los reintentos se alerta al admin
 * y el token sigue válido, así que el usuario puede pedir otro correo sin
 * quedarse en un callejón sin salida. Los reenvíos tienen cooldown para no
 * bombardear un buzón ni invalidar el enlace anterior cada pocos segundos.
 */
@Service
public class EmailTokenService {

    private static final Logger log = LoggerFactory.getLogger(EmailTokenService.class);
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final long TOKEN_HOURS = 24;

    private final EmailTokenRepository tokenRepository;
    private final AsyncEmailService asyncEmailService;
    private final EmailService emailService;
    private final EmailTemplateService templateService;
    private final AdminAlertService adminAlertService;

    @Value("${app.email.frontend-url:http://localhost:5173}")
    private String frontendUrl;

    @Value("${app.email.resend-cooldown-seconds:60}")
    private long resendCooldownSeconds = 60;

    public EmailTokenService(EmailTokenRepository tokenRepository, AsyncEmailService asyncEmailService,
                             EmailService emailService, EmailTemplateService templateService,
                             AdminAlertService adminAlertService) {
        this.tokenRepository = tokenRepository;
        this.asyncEmailService = asyncEmailService;
        this.emailService = emailService;
        this.templateService = templateService;
        this.adminAlertService = adminAlertService;
    }

    /**
     * Crea el token y programa el envío tras el commit.
     *
     * @return false si el cooldown de reenvío lo frena (el enlace anterior
     *         sigue válido); true si el envío quedó programado
     */
    @Transactional
    public boolean sendVerification(User user) {
        return sendTokenMail(user, EmailToken.Type.VERIFY_EMAIL, "Confirma tu email en RELI",
                token -> templateService.verification(user.getUsername(),
                        frontendUrl + "?verifyEmail=" + token));
    }

    @Transactional
    public void verify(String rawToken) {
        EmailToken token = findValid(rawToken, EmailToken.Type.VERIFY_EMAIL);
        User user = token.getUser();
        user.setEmailVerified(true);
        token.setUsedAt(LocalDateTime.now());
        tokenRepository.save(token);
    }

    @Transactional
    public boolean sendPasswordReset(User user) {
        return sendTokenMail(user, EmailToken.Type.RESET_PASSWORD, "Recupera tu contraseña de RELI",
                token -> templateService.passwordReset(frontendUrl + "?resetPassword=" + token));
    }

    @Transactional
    public void resetPassword(String rawToken, String encodedPassword, org.springframework.security.crypto.password.PasswordEncoder passwordEncoder) {
        EmailToken token = findValid(rawToken, EmailToken.Type.RESET_PASSWORD);
        User user = token.getUser();
        user.setPassword(passwordEncoder.encode(encodedPassword));
        user.setPasswordLoginEnabled(true);
        user.setEmailVerified(true);
        token.setUsedAt(LocalDateTime.now());
        tokenRepository.save(token);
    }

    private boolean sendTokenMail(User user, EmailToken.Type type, String subject,
                                  java.util.function.Function<String, String> bodyOf) {
        if (!emailService.isEnabled()) {
            log.error("Correo desactivado (EMAIL_ENABLED=false o sin definir): no se puede enviar {} a {}",
                    type, user.getEmail());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "El envío de correos está desactivado (EMAIL_ENABLED=false)");
        }
        if (inCooldown(user, type)) {
            log.info("Reenvío {} frenado por cooldown para {} (el enlace anterior sigue válido)",
                    type, user.getEmail());
            return false;
        }
        String token = createToken(user, type);
        String recipient = user.getEmail();
        String html = bodyOf.apply(token);
        AfterCommit.run(() -> asyncEmailService.sendWithRetryAsync(recipient, subject, html,
                () -> {
                },
                () -> {
                    log.error("Correo {} no enviado a {} tras los reintentos; el token sigue válido "
                            + "y el usuario puede pedir otro", type, recipient);
                    adminAlertService.alert("email-send-failure",
                            "No salen los correos de la web",
                            "Un correo de " + (type == EmailToken.Type.VERIFY_EMAIL
                                    ? "verificación de cuenta" : "recuperación de contraseña")
                                    + " no se pudo enviar tras los reintentos.\n"
                                    + "Revisa la contraseña de aplicación de Gmail en el .env del NAS "
                                    + "(EMAIL_ENABLED, GMAIL_USER, GMAIL_PASSWORD) y el panel admin de correos.");
                }));
        return true;
    }

    /** Hay un token reciente sin usar: no crear otro ni reenviar todavía. */
    private boolean inCooldown(User user, EmailToken.Type type) {
        if (resendCooldownSeconds <= 0) {
            return false;
        }
        return tokenRepository.findFirstByUserAndTypeOrderByCreatedAtDesc(user, type)
                .filter(existing -> existing.getUsedAt() == null)
                .filter(existing -> existing.getCreatedAt() != null)
                .map(existing -> Duration.between(existing.getCreatedAt(), LocalDateTime.now())
                        .getSeconds() < resendCooldownSeconds)
                .orElse(false);
    }

    private String createToken(User user, EmailToken.Type type) {
        tokenRepository.deleteByUserAndType(user, type);
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        tokenRepository.save(new EmailToken(hash(raw), user, type,
                LocalDateTime.now().plusHours(type == EmailToken.Type.RESET_PASSWORD ? 1 : TOKEN_HOURS)));
        return raw;
    }

    private EmailToken findValid(String rawToken, EmailToken.Type type) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new ResponseStatusException(BAD_REQUEST, "Token no válido");
        }
        EmailToken token = tokenRepository.findByTokenHashAndType(hash(rawToken), type)
                .orElseThrow(() -> new ResponseStatusException(BAD_REQUEST, "Token no válido o caducado"));
        if (token.getUsedAt() != null || token.getExpiresAt().isBefore(LocalDateTime.now())) {
            throw new ResponseStatusException(BAD_REQUEST, "Token no válido o caducado");
        }
        return token;
    }

    private static String hash(String raw) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 no disponible", e);
        }
    }
}
