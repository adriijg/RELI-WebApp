package es.adri.demo.service;

import es.adri.demo.model.Match;
import es.adri.demo.model.MatchPhase;
import es.adri.demo.model.MatchStatus;
import es.adri.demo.model.User;
import es.adri.demo.repository.CompetitionRepository;
import es.adri.demo.repository.MatchRepository;
import es.adri.demo.repository.UserRepository;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Avisos por email del horario de los partidos.
 * <p>
 * Un partido pasa a tener "horario confirmado" cuando esta programado, tiene una
 * hora real (distinta de las 00:00) y una sede. En ese momento se avisa a los
 * usuarios verificados. El aviso se dispara tanto desde las ediciones manuales
 * del admin como desde el scraping, porque se llama desde {@link MatchService}:
 * si el scraping no encuentra datos nuevos, no se manda nada.
 * <p>
 * Fiabilidad: el envio sale despues del commit que guarda el partido y el flag
 * {@link Match#getScheduleNotifiedAt()} solo se marca cuando SMTP acepta el
 * correo para todos los destinatarios; si falla, queda sin marcar y el
 * siguiente chequeo lo reintenta (y se alerta al admin). Se guarda ademas la
 * fecha/sede avisadas: si la federacion cambia hora o sede despues, se
 * re-avisa con los datos nuevos; si no cambian, no se repite.
 */
@Service
public class MatchNotificationService {

    private static final Logger log = LoggerFactory.getLogger(MatchNotificationService.class);
    private static final DateTimeFormatter DATE_TIME_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private final MatchRepository matchRepository;
    private final CompetitionRepository competitionRepository;
    private final UserRepository userRepository;
    private final EmailService emailService;
    private final AsyncEmailService asyncEmailService;
    private final EmailTemplateService templateService;
    private final AdminAlertService adminAlertService;
    private final TransactionTemplate transactionTemplate;

    @Value("${app.email.frontend-url:http://localhost:5173}")
    private String frontendUrl;

    public MatchNotificationService(MatchRepository matchRepository,
                                    CompetitionRepository competitionRepository,
                                    UserRepository userRepository,
                                    EmailService emailService,
                                    AsyncEmailService asyncEmailService,
                                    EmailTemplateService templateService,
                                    AdminAlertService adminAlertService,
                                    PlatformTransactionManager transactionManager) {
        this.matchRepository = matchRepository;
        this.competitionRepository = competitionRepository;
        this.userRepository = userRepository;
        this.emailService = emailService;
        this.asyncEmailService = asyncEmailService;
        this.templateService = templateService;
        this.adminAlertService = adminAlertService;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    /** Asunto + cuerpo HTML del aviso de horario. */
    public record ScheduleMail(String subject, String html) {
    }

    /**
     * Un horario esta confirmado cuando el partido esta programado, la hora no es
     * 00:00 (la federacion usa 00:00 cuando aun no ha fijado hora) y hay sede.
     */
    public static boolean isScheduleConfirmed(Match match) {
        return match != null && match.getStatus() == MatchStatus.SCHEDULED && hasConfirmedSchedule(match);
    }

    public static boolean hasConfirmedSchedule(Match match) {
        if (match == null) {
            return false;
        }
        if (match.getDate() == null || match.getDate().toLocalTime().equals(LocalTime.MIDNIGHT)) {
            return false;
        }
        return match.getLocation() != null && !match.getLocation().isBlank();
    }

    /** ¿Lo ya avisado coincide con la fecha/sede actuales? */
    static boolean alreadyNotifiedForCurrentSchedule(Match match) {
        return match.getScheduleNotifiedAt() != null
                && Objects.equals(match.getScheduleNotifiedDate(), match.getDate())
                && Objects.equals(normalize(match.getScheduleNotifiedLocation()), normalize(match.getLocation()));
    }

    private static String normalize(String s) {
        return s == null ? null : s.trim();
    }

    /**
     * Envia el aviso si el horario acaba de quedar confirmado o si la fecha/sede
     * cambiaron desde el ultimo aviso. Sin datos nuevos no manda nada.
     */
    @Transactional
    public void notifyIfConfirmed(Match match) {
        if (match == null || !isScheduleConfirmed(match)) {
            return;
        }
        if (!emailService.isEnabled()) {
            log.warn("Horario confirmado (partido id={}) pero el correo esta desactivado: no se avisa",
                    match.getId());
            return;
        }
        if (alreadyNotifiedForCurrentSchedule(match)) {
            return;
        }
        if (match.getScheduleNotifiedAt() != null && match.getScheduleNotifiedDate() == null) {
            // Partido avisado antes de guardar fecha/sede avisadas: se adopta
            // el horario actual como avisado sin reenviar a todo el mundo. Si
            // la federacion lo cambia a partir de ahora, si se re-avisara.
            match.setScheduleNotifiedDate(match.getDate());
            match.setScheduleNotifiedLocation(match.getLocation());
            matchRepository.save(match);
            return;
        }
        boolean change = match.getScheduleNotifiedAt() != null;
        ScheduleMail mail = buildScheduleMail(match, change);
        Long matchId = match.getId();
        LocalDateTime notifiedDate = match.getDate();
        String notifiedLocation = match.getLocation();
        String rival = match.getRival();
        AfterCommit.run(() -> dispatch(matchId, rival, mail, notifiedDate, notifiedLocation));
    }

    /** Envia a los verificados y solo marca el flag si SMTP acepta todos. */
    private void dispatch(Long matchId, String rival, ScheduleMail mail,
                          LocalDateTime notifiedDate, String notifiedLocation) {
        List<User> users = userRepository.findByEmailVerifiedTrue();
        if (users.isEmpty()) {
            log.info("Aviso de horario sin destinatarios verificados (partido id={}): no se marca", matchId);
            return;
        }
        AtomicInteger remaining = new AtomicInteger(users.size());
        AtomicInteger failures = new AtomicInteger();
        for (User user : users) {
            asyncEmailService.sendWithRetryAsync(user.getEmail(), mail.subject(), mail.html(),
                    () -> finishDispatch(matchId, rival, users.size(), remaining, failures,
                            notifiedDate, notifiedLocation),
                    () -> {
                        failures.incrementAndGet();
                        finishDispatch(matchId, rival, users.size(), remaining, failures,
                                notifiedDate, notifiedLocation);
                    });
        }
    }

    private void finishDispatch(Long matchId, String rival, int recipients, AtomicInteger remaining,
                                AtomicInteger failures, LocalDateTime notifiedDate, String notifiedLocation) {
        if (remaining.decrementAndGet() != 0) {
            return;
        }
        if (failures.get() == 0) {
            transactionTemplate.executeWithoutResult(status ->
                    matchRepository.markScheduleNotified(matchId, LocalDateTime.now(),
                            notifiedDate, notifiedLocation));
            log.info("Aviso de horario enviado a {} usuarios (partido id={}, rival={})",
                    recipients, matchId, rival);
        } else {
            log.error("Aviso de horario partido id={}: {} de {} envios fallaron; flag sin marcar, "
                    + "se reintentara en el siguiente chequeo", matchId, failures.get(), recipients);
            adminAlertService.alert("schedule-mail-failure-" + matchId,
                    "No salió el aviso de horario del próximo partido",
                    "El aviso de horario contra " + rival + " falló para " + failures.get()
                            + " de " + recipients + " usuarios verificados.\n"
                            + "No se marcó como enviado: se reintentará en el siguiente chequeo. "
                            + "Revisa la contraseña de aplicación de Gmail en el .env del NAS.");
        }
    }

    /** Reenvio manual del aviso de horario de un partido (ignora el flag). */
    @Transactional
    public int resend(Long matchId) {
        Match match = matchRepository.findById(matchId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Partido no encontrado"));
        if (!emailService.isEnabled()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "El envio de correos esta desactivado (EMAIL_ENABLED=false)");
        }
        if (!hasConfirmedSchedule(match)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "El partido no tiene horario confirmado (hora distinta de 00:00 y sede)");
        }
        ScheduleMail mail = buildScheduleMail(match, false);
        List<User> users = userRepository.findByEmailVerifiedTrue();
        int failures = 0;
        for (User user : users) {
            if (!asyncEmailService.sendWithRetrySync(user.getEmail(), mail.subject(), mail.html())) {
                failures++;
            }
        }
        if (failures > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "El aviso fallo para " + failures + " de " + users.size()
                            + " usuarios; no se marco como enviado");
        }
        if (!users.isEmpty()) {
            match.setScheduleNotifiedAt(LocalDateTime.now());
            match.setScheduleNotifiedDate(match.getDate());
            match.setScheduleNotifiedLocation(match.getLocation());
            matchRepository.save(match);
        }
        return users.size();
    }

    /** HTML del aviso para un partido concreto. */
    public ScheduleMail buildScheduleMail(Match match) {
        return buildScheduleMail(match, false);
    }

    public ScheduleMail buildScheduleMail(Match match, boolean scheduleChanged) {
        String rival = match.getRival() == null ? "" : match.getRival();
        String competitionName = match.getCompetition() == null ? null : match.getCompetition().getName();
        String subject = (scheduleChanged ? "Cambio de horario: Real Lisiados vs "
                : "Horario confirmado: Real Lisiados vs ") + rival;
        String dateStr = match.getDate() == null ? "Fecha por confirmar" : match.getDate().format(DATE_TIME_FORMAT);
        String intro = scheduleChanged
                ? "<p>Hola, la federaci&oacute;n ha cambiado el horario del pr&oacute;ximo partido. "
                        + "Este es el horario nuevo.</p>"
                : "<p>Hola, ya tenemos confirmado el horario del pr&oacute;ximo partido. Te esperamos en la grada.</p>";
        String inner = intro
                + templateService.infoCard(
                        templateService.matchRow("Partido", "Real Lisiados vs " + escapeHtml(rival))
                                + templateService.matchRow("Fecha", escapeHtml(dateStr))
                                + (match.getLocation() == null ? ""
                                        : templateService.matchRow("Sede", escapeHtml(match.getLocation())))
                                + (match.getJornada() == null ? ""
                                        : templateService.matchRow("Jornada", "Jornada " + match.getJornada()))
                                + (match.getPhase() == null ? ""
                                        : templateService.matchRow("Fase", phaseLabel(match.getPhase())))
                                + (match.getGroupName() == null || match.getGroupName().isBlank() ? ""
                                        : templateService.matchRow("Grupo", escapeHtml(match.getGroupName())))
                                + (competitionName == null || competitionName.isBlank() ? ""
                                        : templateService.matchRow("Competici\u00f3n", escapeHtml(competitionName))));
        String html = templateService.scheduleWrapper(subject, inner,
                "Ver calendario", frontendUrl + "/calendario",
                "Recibes este aviso por tener la cuenta verificada.");
        return new ScheduleMail(subject, html);
    }

    /** HTML de ejemplo para la vista previa del panel admin (sin enviar nada). */
    @Transactional(readOnly = true)
    public ScheduleMail buildEmailPreview(Long competitionId) {
        Match match = findNextScheduledMatch(competitionId).orElseGet(() -> {
            Match example = new Match();
            example.setRival("CD Ejemplo");
            example.setDate(LocalDateTime.now().plusDays(6).withHour(17).withMinute(30));
            example.setLocation("Polideportivo Municipal");
            example.setJornada(12);
            example.setStatus(MatchStatus.SCHEDULED);
            return example;
        });
        if (match.getCompetition() == null && competitionId != null) {
            competitionRepository.findById(competitionId).ifPresent(match::setCompetition);
        }
        return buildScheduleMail(match);
    }

    /**
     * Envia a una unica direccion el aviso del proximo partido de una competicion.
     * Para probar la configuracion desde el panel admin sin spamear a los usuarios.
     */
    @Transactional(readOnly = true)
    public void sendNextMatchPreview(Long competitionId, String recipient) {
        if (!emailService.isEnabled()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "El envio de correos esta desactivado (EMAIL_ENABLED=false)");
        }
        Match next = findNextScheduledMatch(competitionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "No hay proximo partido programado para esta competicion"));
        ScheduleMail mail = buildScheduleMail(next);
        emailService.send(recipient, "[PRUEBA] " + mail.subject(), mail.html());
    }

    private Optional<Match> findNextScheduledMatch(Long competitionId) {
        return matchRepository.findFirstByCompetitionIdAndStatusAndDateGreaterThanEqualOrderByDateAsc(
                competitionId, MatchStatus.SCHEDULED, LocalDateTime.now());
    }

    private static String phaseLabel(MatchPhase phase) {
        return switch (phase) {
            case LIGUILLA -> "Liguilla";
            case DIECISEISAVOS -> "Dieciseisavos";
            case OCTAVOS -> "Octavos";
            case CUARTOS -> "Cuartos";
            case SEMIFINAL -> "Semifinal";
            case FINAL -> "Final";
        };
    }

    private static String escapeHtml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
