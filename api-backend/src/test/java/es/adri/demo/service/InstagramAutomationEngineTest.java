package es.adri.demo.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import es.adri.demo.dto.QuintetRankDTO;
import es.adri.demo.dto.QuintetTallyDTO;
import es.adri.demo.dto.StandingDTO;
import es.adri.demo.model.Competition;
import es.adri.demo.model.InstagramAutomationConfig;
import es.adri.demo.model.InstagramPublication;
import es.adri.demo.model.Match;
import es.adri.demo.model.MatchStatus;
import es.adri.demo.model.NeutralMatch;
import es.adri.demo.model.Player;
import es.adri.demo.model.Season;
import es.adri.demo.repository.CompetitionRepository;
import es.adri.demo.repository.InstagramAutomationConfigRepository;
import es.adri.demo.repository.InstagramPublicationRepository;
import es.adri.demo.repository.MatchRepository;
import es.adri.demo.repository.NeutralMatchRepository;
import es.adri.demo.repository.PlayerRepository;
import es.adri.demo.repository.SeasonRepository;
import es.adri.demo.repository.StatRepository;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Automatización de historias (2.2.0): disparadores de la definición
 * cerrada con Adrián, supresión si el resultado se mete a mano,
 * interruptor apagado, modo prueba sin publicar y anti-duplicado.
 */
class InstagramAutomationEngineTest {

    // Domingo 2027-01-03 17:10: próximo partido. Anterior: domingo 2026-12-27.
    private static final LocalDateTime NEXT_DATE = LocalDateTime.of(2027, 1, 3, 17, 10);
    private static final LocalDateTime LAST_DATE = LocalDateTime.of(2026, 12, 27, 17, 10);
    private static final String IMAGE_URL =
            "https://example.supabase.co/storage/v1/object/public/images/instagram/auto.jpg";

    private final InstagramAutomationConfigRepository configRepository =
            mock(InstagramAutomationConfigRepository.class);
    private final InstagramPublicationRepository publicationRepository =
            mock(InstagramPublicationRepository.class);
    private final MatchRepository matchRepository = mock(MatchRepository.class);
    private final CompetitionRepository competitionRepository = mock(CompetitionRepository.class);
    private final SeasonRepository seasonRepository = mock(SeasonRepository.class);
    private final NeutralMatchRepository neutralMatchRepository = mock(NeutralMatchRepository.class);
    private final StatRepository statRepository = mock(StatRepository.class);
    private final PlayerRepository playerRepository = mock(PlayerRepository.class);
    private final CompetitionService competitionService = mock(CompetitionService.class);
    private final QuintetVoteService quintetVoteService = mock(QuintetVoteService.class);
    private final ImageStorageService storage = mock(ImageStorageService.class);
    private final MetaInstagramClient meta = mock(MetaInstagramClient.class);
    private final List<InstagramPublication> saved = new ArrayList<>();
    private List<Match> matches = new ArrayList<>();

    private InstagramAutomationEngine engine(boolean enabled, boolean dryRun) {
        InstagramAutomationConfig config = new InstagramAutomationConfig();
        config.setEnabled(enabled);
        when(configRepository.findById(1L)).thenReturn(Optional.of(config));

        Season season = new Season();
        season.setId(2L);
        season.setCurrent(true);
        when(seasonRepository.findByCurrentTrue()).thenReturn(Optional.of(season));
        Competition competition = new Competition();
        competition.setId(1L);
        competition.setSeason(season);
        when(competitionRepository.findBySeasonId(2L)).thenReturn(List.of(competition));
        when(matchRepository.findByCompetitionId(1L)).thenAnswer(inv -> matches);
        when(statRepository.findByMatchId(any())).thenReturn(List.of());
        when(neutralMatchRepository.findByCompetitionIdAndJornada(any(), any()))
                .thenReturn(List.of());
        when(publicationRepository.findByDedupeKey(anyString())).thenReturn(Optional.empty());
        when(publicationRepository.findByStatusAndDedupeKeyStartingWith(any(), anyString()))
                .thenReturn(List.of());
        when(publicationRepository.existsByDedupeKeyStartingWithAndStatus(anyString(), any()))
                .thenReturn(false);
        when(publicationRepository.existsByDedupeKeyStartingWithAndStatusIn(anyString(), anyList()))
                .thenReturn(false);
        when(publicationRepository.save(any(InstagramPublication.class))).thenAnswer(inv -> {
            InstagramPublication publication = inv.getArgument(0);
            if (publication.getId() == null) {
                publication.setId(7L);
            }
            saved.add(publication);
            return publication;
        });
        when(storage.uploadInstagramStoryBytes(any()))
                .thenReturn(new ImageStorageService.UploadedImage("instagram/auto.jpg", IMAGE_URL));
        when(meta.isDryRun()).thenReturn(dryRun);
        when(meta.createStoryContainer(IMAGE_URL)).thenReturn("container-auto");
        when(meta.containerStatus("container-auto")).thenReturn("FINISHED");
        when(meta.publishStoryContainer("container-auto")).thenReturn("media-auto");

        return new InstagramAutomationEngine(configRepository, publicationRepository,
                matchRepository, competitionRepository, seasonRepository,
                neutralMatchRepository, statRepository, playerRepository,
                competitionService, quintetVoteService, new InstagramStoryRenderer(),
                storage, meta, millis -> { });
    }

    private Match nextMatch() {
        Match match = new Match();
        match.setId(16L);
        match.setRival("Rival F.S.");
        match.setHome(true);
        match.setDate(NEXT_DATE);
        match.setLocation("Pabellón Cantueña");
        match.setStatus(MatchStatus.SCHEDULED);
        match.setJornada(12);
        return match;
    }

    private Match lastMatch() {
        Match match = new Match();
        match.setId(15L);
        match.setRival("Rival F.S.");
        match.setHome(true);
        match.setDate(LAST_DATE);
        match.setLocation("Pabellón Cantueña");
        match.setStatus(MatchStatus.FINISHED);
        match.setOurGoals(5);
        match.setRivalGoals(2);
        match.setJornada(11);
        return match;
    }

    private List<InstagramPublication.Type> types(List<InstagramStoryData> candidates) {
        return candidates.stream().map(InstagramStoryData::type).toList();
    }

    @Test
    void nuevoHorarioWhenScheduleKnown() {
        matches = List.of(nextMatch());
        List<InstagramStoryData> candidates =
                engine(true, true).candidates(LocalDateTime.of(2026, 12, 29, 10, 0));
        assertEquals(List.of(InstagramPublication.Type.NUEVO_HORARIO), types(candidates));
        assertTrue(candidates.get(0).dedupeKey().contains("2027-01-03T17:10:00|Pabellón Cantueña"));
        assertFalse(candidates.get(0).scheduleUpdated());
    }

    @Test
    void nuevoHorarioChangedScheduleIsUpdatedStory() {
        matches = List.of(nextMatch());
        InstagramAutomationEngine engine = engine(true, true);
        when(publicationRepository.existsByDedupeKeyStartingWithAndStatusIn(
                eq("AUTO:NUEVO_HORARIO:match:16:"), anyList())).thenReturn(true);
        List<InstagramStoryData> candidates =
                engine.candidates(LocalDateTime.of(2026, 12, 29, 10, 0));
        assertTrue(candidates.get(0).scheduleUpdated());
        assertTrue(candidates.get(0).title().startsWith("Horario actualizado"));
    }

    @Test
    void previa24hAndHoyJugamos2h() {
        matches = List.of(nextMatch());
        InstagramAutomationEngine engine = engine(true, true);
        assertTrue(types(engine.candidates(NEXT_DATE.minusHours(24)))
                .contains(InstagramPublication.Type.PREPARTIDO));
        assertFalse(types(engine.candidates(NEXT_DATE.minusHours(25)))
                .contains(InstagramPublication.Type.PREPARTIDO));
        List<InstagramStoryData> hoy = engine.candidates(NEXT_DATE.minusHours(2));
        assertTrue(types(hoy).contains(InstagramPublication.Type.HOY_JUGAMOS));
        assertFalse(types(hoy).contains(InstagramPublication.Type.PREPARTIDO));
    }

    @Test
    void resultadoFromScrapingButNotWhenEnteredManually() {
        Match last = lastMatch();
        matches = List.of(last);
        InstagramAutomationEngine engine = engine(true, true);
        LocalDateTime monday = LocalDateTime.of(2026, 12, 28, 9, 30);
        assertTrue(types(engine.candidates(monday))
                .contains(InstagramPublication.Type.VICTORIA));

        // Adrián mete el resultado a mano: no sale automática.
        last.setResultEnteredManually(true);
        assertFalse(types(engine.candidates(monday))
                .contains(InstagramPublication.Type.VICTORIA));

        // Partido manual de toda la vida: tampoco.
        last.setResultEnteredManually(false);
        last.setManual(true);
        assertFalse(types(engine.candidates(monday))
                .contains(InstagramPublication.Type.VICTORIA));
    }

    @Test
    void clasificacionMondayWithCompleteJornada() {
        matches = List.of(lastMatch());
        InstagramAutomationEngine engine = engine(true, true);
        NeutralMatch neutral = new NeutralMatch();
        neutral.setStatus(MatchStatus.FINISHED);
        neutral.setHomeGoals(1);
        neutral.setAwayGoals(0);
        when(neutralMatchRepository.findByCompetitionIdAndJornada(1L, 11))
                .thenReturn(List.of(neutral));
        when(competitionService.getStandings(1L, 11)).thenReturn(List.of(
                new StandingDTO("Equipo A", false, 11, 9, 1, 1, 40, 10, 30, 28, ""),
                new StandingDTO("Real Lisiados", true, 11, 8, 1, 2, 35, 12, 23, 25, "")));
        // Lunes 2026-12-28 tras la pasada de las 09:00.
        assertTrue(types(engine.candidates(LocalDateTime.of(2026, 12, 28, 10, 0)))
                .contains(InstagramPublication.Type.CLASIFICACION));
        // El domingo anterior no: es historia del lunes.
        assertFalse(types(engine.candidates(LocalDateTime.of(2026, 12, 27, 20, 0)))
                .contains(InstagramPublication.Type.CLASIFICACION));
    }

    @Test
    void quintetoFridayMorning() {
        matches = List.of(lastMatch());
        InstagramAutomationEngine engine = engine(true, true);
        List<QuintetRankDTO> quintet = new ArrayList<>();
        List<Player> players = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            quintet.add(new QuintetRankDTO((long) i, 20 - i, "Jugador " + i, null,
                    i == 1 ? "PORTERO" : "ALA"));
            Player player = new Player();
            player.setId((long) i);
            player.setJerseyNumber(i);
            players.add(player);
        }
        when(quintetVoteService.tally(2L, 11))
                .thenReturn(new QuintetTallyDTO(40, true, quintet, quintet));
        when(playerRepository.findAllById(anyList())).thenReturn(players);
        // Viernes 2027-01-01 10:00.
        assertTrue(types(engine.candidates(LocalDateTime.of(2027, 1, 1, 10, 0)))
                .contains(InstagramPublication.Type.QUINTETO));
        // El jueves no, y el viernes antes de las 09:00 tampoco.
        assertFalse(types(engine.candidates(LocalDateTime.of(2026, 12, 31, 10, 0)))
                .contains(InstagramPublication.Type.QUINTETO));
        assertFalse(types(engine.candidates(LocalDateTime.of(2027, 1, 1, 8, 0)))
                .contains(InstagramPublication.Type.QUINTETO));
    }

    @Test
    void disabledSwitchDoesNothing() {
        matches = List.of(nextMatch());
        int acted = engine(false, true).evaluate(LocalDateTime.of(2026, 12, 29, 10, 0));
        assertEquals(0, acted);
        verify(meta, never()).createStoryContainer(anyString());
        verify(storage, never()).uploadInstagramStoryBytes(any());
    }

    @Test
    void dryRunGeneratesWithoutPublishing() {
        matches = List.of(nextMatch());
        int acted = engine(true, true).evaluate(LocalDateTime.of(2026, 12, 29, 10, 0));
        assertEquals(1, acted);
        verify(meta, never()).publishStoryContainer(anyString());
        assertEquals(InstagramPublication.Status.DRY_RUN,
                saved.get(saved.size() - 1).getStatus());
    }

    @Test
    void enabledWithoutDryRunPublishes() {
        matches = List.of(nextMatch());
        int acted = engine(true, false).evaluate(LocalDateTime.of(2026, 12, 29, 10, 0));
        assertEquals(1, acted);
        verify(meta).publishStoryContainer("container-auto");
        InstagramPublication last = saved.get(saved.size() - 1);
        assertEquals(InstagramPublication.Status.PUBLISHED, last.getStatus());
        assertEquals("media-auto", last.getMediaId());
    }

    @Test
    void antiDuplicateSkipsManuallyPublishedAndAlreadyDryRun() {
        matches = List.of(nextMatch());
        InstagramAutomationEngine engine = engine(true, true);
        when(publicationRepository.existsByDedupeKeyStartingWithAndStatus(
                anyString(), eq(InstagramPublication.Status.PUBLISHED))).thenReturn(true);
        assertEquals(0, engine.evaluate(LocalDateTime.of(2026, 12, 29, 10, 0)));
        verify(meta, never()).createStoryContainer(anyString());

        when(publicationRepository.existsByDedupeKeyStartingWithAndStatus(
                anyString(), eq(InstagramPublication.Status.PUBLISHED))).thenReturn(false);
        InstagramPublication previous = new InstagramPublication();
        previous.setStatus(InstagramPublication.Status.DRY_RUN);
        when(publicationRepository.findByDedupeKey(anyString()))
                .thenReturn(Optional.of(previous));
        assertEquals(0, engine.evaluate(LocalDateTime.of(2026, 12, 29, 10, 0)));
        verify(meta, never()).createStoryContainer(anyString());
    }

    @Test
    void pastOrInProgressMatchScheduleDoesNotTrigger() {
        // Borde 2026-12-27: partido jugado ese día a las 16:00; al
        // encender el modo prueba a las 20:45 no debe salir nuevo horario
        // (ni previa ni hoy jugamos) aunque no haya registro previo.
        Match played = nextMatch();
        played.setDate(LocalDateTime.of(2026, 12, 27, 16, 0));
        matches = List.of(played);
        assertTrue(engine(true, true)
                .candidates(LocalDateTime.of(2026, 12, 27, 20, 45)).isEmpty());

        // Partido en curso (empezó hace media hora): tampoco.
        played.setDate(LocalDateTime.of(2026, 12, 27, 20, 15));
        assertTrue(engine(true, true)
                .candidates(LocalDateTime.of(2026, 12, 27, 20, 45)).isEmpty());
    }

    @Test
    void expiredDryRunIsDiscardedAndNeverPublished() {
        matches = List.of(nextMatch());
        InstagramAutomationEngine engine = engine(true, false);
        InstagramPublication stale = new InstagramPublication();
        stale.setType(InstagramPublication.Type.NUEVO_HORARIO);
        stale.setStatus(InstagramPublication.Status.DRY_RUN);
        stale.setDedupeKey("AUTO:NUEVO_HORARIO:match:16:2027-01-03T17:10:00|Pabellón Cantueña");
        stale.setMatchId(16L);
        stale.setCreatedAt(LocalDateTime.of(2026, 12, 10, 10, 0));
        when(publicationRepository.findByDedupeKey(anyString()))
                .thenReturn(Optional.of(stale));
        when(publicationRepository.findByStatusAndDedupeKeyStartingWith(any(), anyString()))
                .thenReturn(List.of(stale));
        when(matchRepository.findById(16L)).thenReturn(Optional.of(nextMatch()));

        assertEquals(0, engine.evaluate(LocalDateTime.of(2026, 12, 29, 10, 0)));
        assertEquals(InstagramPublication.Status.DISCARDED, stale.getStatus());
        verify(meta, never()).createStoryContainer(anyString());
        verify(meta, never()).publishStoryContainer(anyString());
    }

    @Test
    void pastMatchDryRunFromSwitchOnIsDiscarded() {
        // El DRY_RUN real del 2026-12-27 20:45: nuevo horario de la J11 ya
        // jugada. Aunque Adrián desactive el dry-run, nunca se publica.
        matches = List.of();
        InstagramAutomationEngine engine = engine(true, false);
        InstagramPublication j11 = new InstagramPublication();
        j11.setType(InstagramPublication.Type.NUEVO_HORARIO);
        j11.setStatus(InstagramPublication.Status.DRY_RUN);
        j11.setDedupeKey("AUTO:NUEVO_HORARIO:match:15:2026-12-27T16:00:00|Pabellón Cantueña");
        j11.setMatchId(15L);
        j11.setTitle("Nuevo horario vs Aquí No Hay Quien Marque F.S (J11)");
        j11.setCreatedAt(LocalDateTime.of(2026, 12, 27, 20, 45));
        when(publicationRepository.findByStatusAndDedupeKeyStartingWith(any(), anyString()))
                .thenReturn(List.of(j11));
        Match played = lastMatch();
        played.setDate(LocalDateTime.of(2026, 12, 27, 16, 0));
        when(matchRepository.findById(15L)).thenReturn(Optional.of(played));

        assertEquals(0, engine.evaluate(LocalDateTime.of(2026, 12, 28, 10, 0)));
        assertEquals(InstagramPublication.Status.DISCARDED, j11.getStatus());
        verify(meta, never()).publishStoryContainer(anyString());
    }

    @Test
    void currentDryRunIsReusedWhenDryRunTurnsOff() {
        matches = List.of(nextMatch());
        InstagramAutomationEngine engine = engine(true, false);
        InstagramPublication current = new InstagramPublication();
        current.setType(InstagramPublication.Type.NUEVO_HORARIO);
        current.setStatus(InstagramPublication.Status.DRY_RUN);
        current.setMatchId(16L);
        current.setCreatedAt(LocalDateTime.of(2026, 12, 28, 10, 0));
        when(publicationRepository.findByDedupeKey(anyString()))
                .thenReturn(Optional.of(current));
        when(publicationRepository.findByStatusAndDedupeKeyStartingWith(any(), anyString()))
                .thenReturn(List.of(current));
        when(matchRepository.findById(16L)).thenReturn(Optional.of(nextMatch()));

        assertEquals(1, engine.evaluate(LocalDateTime.of(2026, 12, 29, 10, 0)));
        verify(meta).publishStoryContainer("container-auto");
        assertEquals(InstagramPublication.Status.PUBLISHED, current.getStatus());
    }
}
