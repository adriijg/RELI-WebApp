package es.adri.demo.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import es.adri.demo.dto.NeutralMatchDTO;
import es.adri.demo.model.Competition;
import es.adri.demo.model.Match;
import es.adri.demo.model.MatchStatus;
import es.adri.demo.repository.CompetitionRepository;
import es.adri.demo.repository.FfmSyncRunRepository;
import es.adri.demo.repository.MatchRepository;
import es.adri.demo.service.FfmSyncService.ScheduledCheck;
import java.lang.reflect.Method;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Nuevo flujo automático ligero: una jornada por chequeo, reintento el lunes
 * por la tarde si faltan datos, horarios de la siguiente jornada chequeados
 * a diario hasta que aparezcan y domingo sin nada automático.
 */
class FfmScheduledSyncTest {

    // Lunes 2026-12-28 09:00 (tras la jornada del fin de semana).
    private static final LocalDateTime MONDAY = LocalDateTime.of(2026, 12, 28, 9, 0);

    private static Match match(int jornada, LocalDateTime date, MatchStatus status) {
        Match m = new Match();
        m.setJornada(jornada);
        m.setDate(date);
        m.setStatus(status);
        m.setRival("Rival " + jornada);
        return m;
    }

    private static NeutralMatchDTO neutral(MatchStatus status, Integer home, Integer away) {
        NeutralMatchDTO n = new NeutralMatchDTO();
        n.setStatus(status);
        n.setHomeGoals(home);
        n.setAwayGoals(away);
        return n;
    }

    @Test
    void lastAndNextMatchAroundTheWeekend() {
        Match played = match(10, LocalDateTime.of(2026, 12, 27, 17, 10), MatchStatus.FINISHED);
        Match older = match(9, LocalDateTime.of(2026, 12, 20, 17, 10), MatchStatus.FINISHED);
        Match next = match(11, LocalDateTime.of(2027, 1, 3, 0, 0), MatchStatus.SCHEDULED);
        List<Match> all = List.of(older, next, played);

        assertEquals(10, FfmSyncService.lastPlayedMatch(all, MONDAY).getJornada());
        assertEquals(11, FfmSyncService.nextMatch(all, MONDAY).getJornada());
    }

    @Test
    void resultsCompleteNeedsOurResultAndAllNeutrals() {
        Match ours = match(10, MONDAY.minusDays(1), MatchStatus.FINISHED);
        assertTrue(FfmSyncService.resultsComplete(ours,
                List.of(neutral(MatchStatus.FINISHED, 2, 1), neutral(MatchStatus.FINISHED, 0, 0))));
        // Un neutro sin resultado: la federación devolvió incompleto.
        assertFalse(FfmSyncService.resultsComplete(ours,
                List.of(neutral(MatchStatus.FINISHED, 2, 1), neutral(MatchStatus.SCHEDULED, null, null))));
        // Sin neutros guardados: aún no se ha traído la jornada.
        assertFalse(FfmSyncService.resultsComplete(ours, List.of()));
        // Nuestro partido sin finalizar.
        Match pending = match(10, MONDAY.minusDays(1), MatchStatus.SCHEDULED);
        assertFalse(FfmSyncService.resultsComplete(pending,
                List.of(neutral(MatchStatus.FINISHED, 2, 1))));
    }

    @Test
    void mondayMorningAlwaysFetchesWeekendResultsAfternoonOnlyIfIncomplete() {
        Match last = match(10, LocalDateTime.of(2026, 12, 27, 17, 10), MatchStatus.FINISHED);
        assertTrue(FfmSyncService.resultsCheckDue(ScheduledCheck.MONDAY_MORNING, last, true, MONDAY));
        assertFalse(FfmSyncService.resultsCheckDue(ScheduledCheck.MONDAY_AFTERNOON, last, true, MONDAY));
        assertTrue(FfmSyncService.resultsCheckDue(ScheduledCheck.MONDAY_AFTERNOON, last, false, MONDAY));
        assertTrue(FfmSyncService.resultsCheckDue(ScheduledCheck.DAILY, last, false, MONDAY.plusDays(1)));
        assertFalse(FfmSyncService.resultsCheckDue(ScheduledCheck.DAILY, last, true, MONDAY.plusDays(1)));
        // Parón/temporada acabada: fuera de la ventana de 4 días no se pide nada.
        assertFalse(FfmSyncService.resultsCheckDue(ScheduledCheck.MONDAY_MORNING, last, false,
                MONDAY.plusDays(14)));
    }

    @Test
    void scheduleCheckOnlyUntilRealTimeIsPublished() {
        Match unpublished = match(11, LocalDateTime.of(2027, 1, 3, 0, 0), MatchStatus.SCHEDULED);
        Match published = match(11, LocalDateTime.of(2027, 1, 3, 17, 10), MatchStatus.SCHEDULED);
        published.setLocation("Polideportivo Municipal");
        assertFalse(FfmSyncService.scheduleKnown(unpublished));
        assertTrue(FfmSyncService.scheduleKnown(published));

        assertTrue(FfmSyncService.scheduleCheckDue(unpublished, 11, MONDAY));
        assertTrue(FfmSyncService.scheduleCheckDue(unpublished, 11, MONDAY.plusDays(3)));
        assertFalse(FfmSyncService.scheduleCheckDue(published, 11, MONDAY));
        // Partido lejano: aún no toca chequear horarios.
        Match far = match(15, MONDAY.plusDays(30).withHour(0).withMinute(0), MatchStatus.SCHEDULED);
        assertFalse(FfmSyncService.scheduleCheckDue(far, 15, MONDAY));
        // Partido manual: protegido, no se chequea.
        Match manual = match(11, LocalDateTime.of(2027, 1, 3, 0, 0), MatchStatus.SCHEDULED);
        manual.setManual(true);
        assertFalse(FfmSyncService.scheduleCheckDue(manual, 11, MONDAY));
        // Sin partido en BD pero con jornada siguiente deducida: toca crearla.
        assertTrue(FfmSyncService.scheduleCheckDue(null, 11, MONDAY));
        assertFalse(FfmSyncService.scheduleCheckDue(null, null, MONDAY));
    }

    @Test
    void schedulerCronsNeverRunOnSundayAndUseMadridZone() throws Exception {
        assertCron("mondayMorning", "MON", "9");
        assertCron("mondayAfternoon", "MON", "17");
        assertCron("dailyPending", "TUE-SAT", "9");
    }

    private static void assertCron(String methodName, String days, String hour) throws Exception {
        Method method = FfmSyncScheduler.class.getMethod(methodName);
        Scheduled scheduled = method.getAnnotation(Scheduled.class);
        assertEquals("Europe/Madrid", scheduled.zone());
        assertTrue(scheduled.cron().contains(days), scheduled.cron());
        assertTrue(scheduled.cron().contains("0 0 " + hour + " "), scheduled.cron());
        assertFalse(scheduled.cron().contains("SUN"), scheduled.cron());
    }

    @Test
    void scheduledCheckAsksNothingWhenEverythingIsAlreadyKnown() {
        CompetitionRepository competitions = mock(CompetitionRepository.class);
        MatchRepository matches = mock(MatchRepository.class);
        NeutralMatchService neutrals = mock(NeutralMatchService.class);
        FfmSyncRunRepository runs = mock(FfmSyncRunRepository.class);
        FfmSyncService service = new FfmSyncService(
                competitions, matches, mock(MatchService.class), neutrals, runs);

        Competition competition = new Competition();
        competition.setId(1L);
        competition.setName("Liga");
        competition.setFfmCompeticion("123");
        when(competitions.findAll()).thenReturn(List.of(competition));

        LocalDateTime now = LocalDateTime.now();
        Match last = match(10, now.minusDays(1), MatchStatus.FINISHED);
        Match next = match(11, now.plusDays(6).withHour(17).withMinute(10), MatchStatus.SCHEDULED);
        next.setLocation("Polideportivo Municipal");
        when(matches.findByCompetitionId(1L)).thenReturn(List.of(last, next));
        when(neutrals.list(1L, 10)).thenReturn(List.of(neutral(MatchStatus.FINISHED, 2, 1)));

        // Reintento de tarde y chequeo diario: todo completo, cero peticiones
        // (ninguna ejecución registrada = ninguna pasada a la federación).
        service.syncScheduled(ScheduledCheck.MONDAY_AFTERNOON);
        service.syncScheduled(ScheduledCheck.DAILY);
        verify(runs, never()).save(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void politeGateIsExclusiveAndPausesBetweenRequests() {
        assertTrue(FfmPoliteGate.tryAcquire());
        try {
            assertTrue(FfmPoliteGate.isBusy());
            // Reentrante para el mismo hilo, pero el cerrojo queda tomado.
            assertTrue(FfmPoliteGate.tryAcquire());
            FfmPoliteGate.unlock();
        } finally {
            FfmPoliteGate.unlock();
        }
        assertFalse(FfmPoliteGate.isBusy());

        FfmPoliteGate.setMinGapForTest(120);
        try {
            FfmPoliteGate.politePause();
            long start = System.currentTimeMillis();
            FfmPoliteGate.politePause();
            long elapsed = System.currentTimeMillis() - start;
            assertTrue(elapsed >= 120, "pausa de cortesía demasiado corta: " + elapsed + " ms");
        } finally {
            FfmPoliteGate.setMinGapForTest(FfmPoliteGate.MIN_GAP_MS);
        }
    }
}
