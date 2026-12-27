package es.adri.demo.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import es.adri.demo.model.EmailToken;
import es.adri.demo.model.Match;
import es.adri.demo.model.MatchStatus;
import es.adri.demo.model.Role;
import es.adri.demo.model.User;
import es.adri.demo.repository.CompetitionRepository;
import es.adri.demo.repository.EmailTokenRepository;
import es.adri.demo.repository.MatchRepository;
import es.adri.demo.repository.UserRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * Fiabilidad de correos: verificacion de cuentas (tras commit, cooldown,
 * fallo SMTP sin quemar el token), aviso de horario (flag solo si SMTP
 * acepta, re-aviso si cambia hora/sede, sede que llega tarde) y alertas al
 * admin deduplicadas. Sin correos reales: todo mockeado.
 */
class EmailReliabilityTest {

    private static User user(String email, boolean verified) {
        User u = new User();
        u.setUsername(email.split("@")[0]);
        u.setEmail(email);
        u.setEmailVerified(verified);
        u.setRole(Role.ROLE_USER);
        return u;
    }

    private static Match confirmedMatch() {
        Match m = new Match();
        m.setId(7L);
        m.setRival("CD Ejemplo");
        m.setDate(LocalDateTime.of(2027, 1, 3, 17, 10));
        m.setLocation("Polideportivo Municipal");
        m.setStatus(MatchStatus.SCHEDULED);
        m.setJornada(11);
        return m;
    }

    private static PlatformTransactionManager fakeTxManager() {
        return new PlatformTransactionManager() {
            @Override
            public TransactionStatus getTransaction(TransactionDefinition definition) {
                return new SimpleTransactionStatus();
            }

            @Override
            public void commit(TransactionStatus status) {
            }

            @Override
            public void rollback(TransactionStatus status) {
            }
        };
    }

    // ---------- AsyncEmailService: resultado comprobado ----------

    @Test
    void sendWithRetrySyncReportsSmtpFailureAfterRetries() {
        EmailService email = mock(EmailService.class);
        when(email.isEnabled()).thenReturn(true);
        doThrow(new IllegalStateException("535 BadCredentials"))
                .when(email).send(anyString(), anyString(), anyString(), any());
        AsyncEmailService async = new AsyncEmailService(email);
        async.setRetryDelayMsForTest(0);

        assertFalse(async.sendWithRetrySync("a@b.es", "Asunto", "<p>x</p>"));
        verify(email, times(3)).send(anyString(), anyString(), anyString(), any());
    }

    @Test
    void sendWithRetrySyncReportsDisabled() {
        EmailService email = mock(EmailService.class);
        when(email.isEnabled()).thenReturn(false);
        AsyncEmailService async = new AsyncEmailService(email);
        async.setRetryDelayMsForTest(0);

        assertFalse(async.sendWithRetrySync("a@b.es", "Asunto", "<p>x</p>"));
        verify(email, never()).send(anyString(), anyString(), anyString(), any());
    }

    // ---------- Verificacion de cuentas ----------

    private EmailTokenService tokenService(EmailTokenRepository tokens, AsyncEmailService async,
                                           EmailService email, AdminAlertService alerts) {
        EmailTemplateService templates = mock(EmailTemplateService.class);
        when(templates.verification(anyString(), anyString())).thenReturn("<p>verifica</p>");
        when(templates.passwordReset(anyString())).thenReturn("<p>reset</p>");
        return new EmailTokenService(tokens, async, email, templates, alerts);
    }

    @Test
    void verificationSendsAfterTokenIsSaved() {
        EmailTokenRepository tokens = mock(EmailTokenRepository.class);
        AsyncEmailService async = mock(AsyncEmailService.class);
        EmailService email = mock(EmailService.class);
        when(email.isEnabled()).thenReturn(true);
        when(tokens.findFirstByUserAndTypeOrderByCreatedAtDesc(any(), any())).thenReturn(Optional.empty());
        EmailTokenService service = tokenService(tokens, async, email, mock(AdminAlertService.class));

        assertTrue(service.sendVerification(user("nuevo@b.es", false)));

        ArgumentCaptor<EmailToken> saved = ArgumentCaptor.forClass(EmailToken.class);
        verify(tokens).save(saved.capture());
        assertEquals(EmailToken.Type.VERIFY_EMAIL, saved.getValue().getType());
        // Sin transaccion activa en el test, el envio sale al momento (tras guardar).
        verify(async).sendWithRetryAsync(eq("nuevo@b.es"), anyString(), anyString(), any(), any());
    }

    @Test
    void verificationResendCooldownKeepsPreviousLinkValid() {
        EmailTokenRepository tokens = mock(EmailTokenRepository.class);
        AsyncEmailService async = mock(AsyncEmailService.class);
        EmailService email = mock(EmailService.class);
        when(email.isEnabled()).thenReturn(true);
        EmailToken recent = new EmailToken("hash", user("nuevo@b.es", false),
                EmailToken.Type.VERIFY_EMAIL, LocalDateTime.now().plusHours(24));
        recent.setCreatedAt(LocalDateTime.now().minusSeconds(10));
        when(tokens.findFirstByUserAndTypeOrderByCreatedAtDesc(any(), any()))
                .thenReturn(Optional.of(recent));
        EmailTokenService service = tokenService(tokens, async, email, mock(AdminAlertService.class));

        assertFalse(service.sendVerification(user("nuevo@b.es", false)));
        verify(tokens, never()).save(any());
        verify(tokens, never()).deleteByUserAndType(any(), any());
        verify(async, never()).sendWithRetryAsync(anyString(), anyString(), anyString(), any(), any());
    }

    @Test
    void verificationWithEmailDisabledFailsClearly() {
        EmailService email = mock(EmailService.class);
        when(email.isEnabled()).thenReturn(false);
        EmailTokenService service = tokenService(mock(EmailTokenRepository.class),
                mock(AsyncEmailService.class), email, mock(AdminAlertService.class));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.sendVerification(user("nuevo@b.es", false)));
        assertEquals(503, ex.getStatusCode().value());
    }

    @Test
    void verificationSmtpFailureAlertsAdminAndTokenStaysValid() {
        EmailTokenRepository tokens = mock(EmailTokenRepository.class);
        AsyncEmailService async = mock(AsyncEmailService.class);
        EmailService email = mock(EmailService.class);
        AdminAlertService alerts = mock(AdminAlertService.class);
        when(email.isEnabled()).thenReturn(true);
        when(tokens.findFirstByUserAndTypeOrderByCreatedAtDesc(any(), any())).thenReturn(Optional.empty());
        // SMTP falla tras reintentos: se ejecuta el callback de fallo.
        doAnswer(invocation -> {
            Runnable onFailure = invocation.getArgument(4);
            onFailure.run();
            return null;
        }).when(async).sendWithRetryAsync(anyString(), anyString(), anyString(), any(), any());
        EmailTokenService service = tokenService(tokens, async, email, alerts);

        assertTrue(service.sendVerification(user("nuevo@b.es", false)));
        verify(alerts).alert(eq("email-send-failure"), anyString(), anyString());
        // El token no se marca usado: el usuario puede pedir otro correo.
        ArgumentCaptor<EmailToken> saved = ArgumentCaptor.forClass(EmailToken.class);
        verify(tokens).save(saved.capture());
        assertEquals(null, saved.getValue().getUsedAt());
    }

    // ---------- Aviso de horario ----------

    private MatchNotificationService notificationService(MatchRepository matches, UserRepository users,
                                                         AsyncEmailService async, EmailService email,
                                                         AdminAlertService alerts) {
        EmailTemplateService templates = mock(EmailTemplateService.class);
        when(templates.infoCard(anyString())).thenReturn("<table></table>");
        when(templates.matchRow(anyString(), anyString())).thenReturn("<tr></tr>");
        when(templates.scheduleWrapper(anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn("<html>aviso</html>");
        return new MatchNotificationService(matches, mock(CompetitionRepository.class), users,
                email, async, templates, alerts, fakeTxManager());
    }

    private static void asyncSucceeds(AsyncEmailService async) {
        doAnswer(invocation -> {
            Runnable onSuccess = invocation.getArgument(3);
            onSuccess.run();
            return null;
        }).when(async).sendWithRetryAsync(anyString(), anyString(), anyString(), any(), any());
    }

    private static void asyncFails(AsyncEmailService async) {
        doAnswer(invocation -> {
            Runnable onFailure = invocation.getArgument(4);
            onFailure.run();
            return null;
        }).when(async).sendWithRetryAsync(anyString(), anyString(), anyString(), any(), any());
    }

    @Test
    void scheduleFlagOnlyMarkedWhenSmtpAccepts() {
        MatchRepository matches = mock(MatchRepository.class);
        UserRepository users = mock(UserRepository.class);
        AsyncEmailService async = mock(AsyncEmailService.class);
        EmailService email = mock(EmailService.class);
        when(email.isEnabled()).thenReturn(true);
        when(users.findByEmailVerifiedTrue()).thenReturn(List.of(user("a@b.es", true)));
        asyncSucceeds(async);
        MatchNotificationService service = notificationService(matches, users, async, email,
                mock(AdminAlertService.class));
        Match match = confirmedMatch();

        service.notifyIfConfirmed(match);

        verify(matches).markScheduleNotified(eq(7L), any(), eq(match.getDate()), eq(match.getLocation()));
    }

    @Test
    void scheduleFlagNotBurnedWhenSmtpFailsAndAdminIsAlerted() {
        MatchRepository matches = mock(MatchRepository.class);
        UserRepository users = mock(UserRepository.class);
        AsyncEmailService async = mock(AsyncEmailService.class);
        EmailService email = mock(EmailService.class);
        AdminAlertService alerts = mock(AdminAlertService.class);
        when(email.isEnabled()).thenReturn(true);
        when(users.findByEmailVerifiedTrue()).thenReturn(List.of(user("a@b.es", true)));
        asyncFails(async);
        MatchNotificationService service = notificationService(matches, users, async, email, alerts);

        service.notifyIfConfirmed(confirmedMatch());

        verify(matches, never()).markScheduleNotified(any(), any(), any(), any());
        verify(alerts).alert(eq("schedule-mail-failure-7"), anyString(), anyString());
    }

    @Test
    void noNewDataNoMailAndChangeReNotifies() {
        MatchRepository matches = mock(MatchRepository.class);
        UserRepository users = mock(UserRepository.class);
        AsyncEmailService async = mock(AsyncEmailService.class);
        EmailService email = mock(EmailService.class);
        when(email.isEnabled()).thenReturn(true);
        when(users.findByEmailVerifiedTrue()).thenReturn(List.of(user("a@b.es", true)));
        asyncSucceeds(async);
        MatchNotificationService service = notificationService(matches, users, async, email,
                mock(AdminAlertService.class));

        Match match = confirmedMatch();
        match.setScheduleNotifiedAt(LocalDateTime.now().minusDays(1));
        match.setScheduleNotifiedDate(match.getDate());
        match.setScheduleNotifiedLocation(match.getLocation());
        service.notifyIfConfirmed(match);
        verify(async, never()).sendWithRetryAsync(anyString(), anyString(), anyString(), any(), any());

        // La federacion mueve la hora: re-aviso con asunto de cambio.
        match.setDate(match.getDate().plusHours(2));
        service.notifyIfConfirmed(match);
        ArgumentCaptor<String> subject = ArgumentCaptor.forClass(String.class);
        verify(async).sendWithRetryAsync(anyString(), subject.capture(), anyString(), any(), any());
        assertTrue(subject.getValue().startsWith("Cambio de horario"), subject.getValue());
    }

    @Test
    void venueArrivingLateTriggersNoticeAndScheduleCheckKeepsWaitingForVenue() {
        Match match = confirmedMatch();
        match.setLocation(null);
        assertFalse(MatchNotificationService.isScheduleConfirmed(match));
        // El chequeo automatico sigue pidiendo la jornada hasta que haya sede.
        assertFalse(FfmSyncService.scheduleKnown(match));
        match.setLocation("Polideportivo Municipal");
        assertTrue(MatchNotificationService.isScheduleConfirmed(match));
        assertTrue(FfmSyncService.scheduleKnown(match));
    }

    @Test
    void legacyNotifiedMatchAdoptsCurrentScheduleWithoutResending() {
        MatchRepository matches = mock(MatchRepository.class);
        UserRepository users = mock(UserRepository.class);
        AsyncEmailService async = mock(AsyncEmailService.class);
        EmailService email = mock(EmailService.class);
        when(email.isEnabled()).thenReturn(true);
        MatchNotificationService service = notificationService(matches, users, async, email,
                mock(AdminAlertService.class));

        Match match = confirmedMatch();
        match.setScheduleNotifiedAt(LocalDateTime.now().minusDays(3));
        service.notifyIfConfirmed(match);

        verify(async, never()).sendWithRetryAsync(anyString(), anyString(), anyString(), any(), any());
        assertEquals(match.getDate(), match.getScheduleNotifiedDate());
        assertEquals(match.getLocation(), match.getScheduleNotifiedLocation());
    }

    // ---------- Alertas al admin ----------

    @Test
    void adminAlertIsDeduplicatedPerIncidentAndClearsOnResolve() {
        AsyncEmailService async = mock(AsyncEmailService.class);
        EmailService email = mock(EmailService.class);
        UserRepository users = mock(UserRepository.class);
        when(email.isEnabled()).thenReturn(true);
        when(users.findByEmailVerifiedTrue()).thenReturn(List.of());
        when(async.sendWithRetrySync(anyString(), anyString(), anyString())).thenReturn(true);
        AdminAlertService alerts = new AdminAlertService(async, email, users);
        org.springframework.test.util.ReflectionTestUtils.setField(alerts, "from", "club@b.es");

        assertTrue(alerts.alert("ffm-failure-1-11", "Fallo", "detalle"));
        assertFalse(alerts.alert("ffm-failure-1-11", "Fallo", "detalle"));
        verify(async, times(1)).sendWithRetrySync(anyString(), anyString(), anyString());

        alerts.clearByPrefix("ffm-failure-1");
        assertTrue(alerts.alert("ffm-failure-1-11", "Fallo otra vez", "detalle"));
    }
}
