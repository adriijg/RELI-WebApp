package es.adri.demo.service;

import es.adri.demo.dto.QuintetTallyDTO;
import es.adri.demo.dto.StandingDTO;
import es.adri.demo.model.Competition;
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
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Automatización de historias de Instagram con el scraping (2.2.0).
 *
 * <p>Definición cerrada con Adrián el 2026-12-27:
 * <ul>
 *   <li><b>Nuevo horario</b>: cuando el scraping publique la hora/pabellón
 *       del próximo partido; si cambia después, historia de horario
 *       actualizado (la clave incluye fecha/hora y pabellón).</li>
 *   <li><b>Previa</b> 24 h antes y <b>hoy jugamos</b> 2 h antes.</li>
 *   <li><b>Resultado</b> en cuanto el scraping detecte el marcador final.
 *       Si Adrián mete el resultado a mano, NO sale automática: la sube él
 *       con el botón (ver {@code Match.resultEnteredManually}).</li>
 *   <li><b>Clasificación</b> tras la pasada del lunes, con la jornada
 *       completa.</li>
 *   <li><b>Quinteto</b> el viernes por la mañana.</li>
 * </ul>
 *
 * <p>Seguridad: nace apagada (interruptor en BD) y en modo prueba
 * ({@code INSTAGRAM_DRY_RUN=true}: genera, sube a Supabase, crea el
 * contenedor en Meta y registra, sin publicar). Solo publica de verdad
 * con el interruptor encendido Y el dry-run desactivado. Anti-duplicado
 * siempre: una historia ya publicada (a mano o automática) no se repite.
 *
 * <p>Se evalúa tras cada sincronización FFM y cada 15 minutos desde
 * {@link InstagramAutomationScheduler} (para previa/hoy/quinteto, que
 * dependen de la hora y no del scraping).
 */
@Service
public class InstagramAutomationEngine {

    private static final Logger log = LoggerFactory.getLogger(InstagramAutomationEngine.class);
    static final int MAX_POLLS = 15;
    static final long POLL_DELAY_MS = 2_000;

    private final InstagramAutomationConfigRepository configRepository;
    private final InstagramPublicationRepository publicationRepository;
    private final MatchRepository matchRepository;
    private final CompetitionRepository competitionRepository;
    private final SeasonRepository seasonRepository;
    private final NeutralMatchRepository neutralMatchRepository;
    private final StatRepository statRepository;
    private final PlayerRepository playerRepository;
    private final CompetitionService competitionService;
    private final QuintetVoteService quintetVoteService;
    private final InstagramStoryRenderer renderer;
    private final ImageStorageService imageStorageService;
    private final MetaInstagramClient metaClient;
    private final Sleeper sleeper;

    @FunctionalInterface
    interface Sleeper {
        void sleep(long millis) throws InterruptedException;
    }

    @Autowired
    public InstagramAutomationEngine(InstagramAutomationConfigRepository configRepository,
                                     InstagramPublicationRepository publicationRepository,
                                     MatchRepository matchRepository,
                                     CompetitionRepository competitionRepository,
                                     SeasonRepository seasonRepository,
                                     NeutralMatchRepository neutralMatchRepository,
                                     StatRepository statRepository,
                                     PlayerRepository playerRepository,
                                     CompetitionService competitionService,
                                     QuintetVoteService quintetVoteService,
                                     InstagramStoryRenderer renderer,
                                     ImageStorageService imageStorageService,
                                     MetaInstagramClient metaClient) {
        this(configRepository, publicationRepository, matchRepository, competitionRepository,
                seasonRepository, neutralMatchRepository, statRepository, playerRepository,
                competitionService, quintetVoteService, renderer, imageStorageService,
                metaClient, Thread::sleep);
    }

    InstagramAutomationEngine(InstagramAutomationConfigRepository configRepository,
                              InstagramPublicationRepository publicationRepository,
                              MatchRepository matchRepository,
                              CompetitionRepository competitionRepository,
                              SeasonRepository seasonRepository,
                              NeutralMatchRepository neutralMatchRepository,
                              StatRepository statRepository,
                              PlayerRepository playerRepository,
                              CompetitionService competitionService,
                              QuintetVoteService quintetVoteService,
                              InstagramStoryRenderer renderer,
                              ImageStorageService imageStorageService,
                              MetaInstagramClient metaClient,
                              Sleeper sleeper) {
        this.configRepository = configRepository;
        this.publicationRepository = publicationRepository;
        this.matchRepository = matchRepository;
        this.competitionRepository = competitionRepository;
        this.seasonRepository = seasonRepository;
        this.neutralMatchRepository = neutralMatchRepository;
        this.statRepository = statRepository;
        this.playerRepository = playerRepository;
        this.competitionService = competitionService;
        this.quintetVoteService = quintetVoteService;
        this.renderer = renderer;
        this.imageStorageService = imageStorageService;
        this.metaClient = metaClient;
        this.sleeper = sleeper;
    }

    public boolean isEnabled() {
        return configRepository.findById(1L).map(c -> c.isEnabled()).orElse(false);
    }

    public boolean isDryRun() {
        return metaClient.isDryRun();
    }

    /**
     * Evalúa los disparadores y actúa sobre los que toquen. Devuelve
     * cuántas historias se han generado (dry-run o publicadas).
     * Con el interruptor apagado no hace nada.
     */
    @Transactional
    public int evaluate(LocalDateTime now) {
        if (!isEnabled()) {
            return 0;
        }
        discardExpiredDryRuns(now);
        int acted = 0;
        for (InstagramStoryData candidate : candidates(now)) {
            try {
                if (act(candidate, now)) {
                    acted++;
                }
            } catch (Exception e) {
                // Una historia que falla no debe tumbar las demás ni la
                // sincronización que nos llamó; queda registrada FAILED.
                log.error("Automatización Instagram: fallo con {} ({})",
                        candidate.title(), candidate.dedupeKey(), e);
            }
        }
        return acted;
    }

    /** Historias que tocan ahora según la definición cerrada. */
    List<InstagramStoryData> candidates(LocalDateTime now) {
        List<InstagramStoryData> out = new ArrayList<>();
        Season season = seasonRepository.findByCurrentTrue().orElse(null);
        List<Competition> competitions = season != null
                ? competitionRepository.findBySeasonId(season.getId())
                : competitionRepository.findAll();
        for (Competition competition : competitions) {
            List<Match> matches = matchRepository.findByCompetitionId(competition.getId());
            Match next = nextMatch(matches, now);
            Match last = lastFinished(matches, now);
            if (next != null) {
                addScheduleStories(out, next, now);
            }
            if (last != null) {
                addResultStory(out, last, now);
                addStandingsStory(out, competition, last, next, now);
                if (season != null) {
                    addQuintetStory(out, season, last, now);
                }
            }
        }
        return out;
    }

    private void addScheduleStories(List<InstagramStoryData> out, Match next, LocalDateTime now) {
        // Solo partidos futuros: un horario de un partido ya jugado o en
        // curso no genera historia (borde detectado el 2026-12-27 al
        // encender el modo prueba: salió el nuevo horario de un partido
        // jugado ese mismo día porque no había registro previo).
        if (!scheduleKnown(next) || !next.getDate().isAfter(now)) {
            return;
        }
        // Nuevo horario: solo del próximo partido y cercano, para no
        // anunciar horarios lejanos al encender la automatización.
        if (!next.getDate().isAfter(now.plusDays(14))) {
            String fingerprint = next.getDate().format(java.time.format.DateTimeFormatter.ISO_LOCAL_DATE_TIME)
                    + "|" + next.getLocation().trim();
            boolean updated = publicationRepository
                    .existsByDedupeKeyStartingWithAndStatusIn(
                            "AUTO:NUEVO_HORARIO:match:" + next.getId() + ":",
                            List.of(InstagramPublication.Status.DRY_RUN,
                                    InstagramPublication.Status.PUBLISHED));
            out.add(base(InstagramPublication.Type.NUEVO_HORARIO,
                    (updated ? "Horario actualizado vs " : "Nuevo horario vs ") + next.getRival()
                            + jornadaSuffix(next),
                    "NUEVO_HORARIO:match:" + next.getId() + ":" + fingerprint, next)
                    .scheduleUpdated(updated)
                    .build());
        }
        LocalDateTime previaAt = next.getDate().minusHours(24);
        LocalDateTime hoyAt = next.getDate().minusHours(2);
        if (!now.isBefore(previaAt) && now.isBefore(hoyAt)) {
            out.add(base(InstagramPublication.Type.PREPARTIDO,
                    "Prepartido vs " + next.getRival() + jornadaSuffix(next),
                    "PREPARTIDO:match:" + next.getId(), next).build());
        }
        if (!now.isBefore(hoyAt) && now.isBefore(next.getDate())) {
            long hours = Math.max(1, Math.round(Duration.between(now, next.getDate()).toMinutes() / 60.0));
            out.add(base(InstagramPublication.Type.HOY_JUGAMOS,
                    "Hoy jugamos vs " + next.getRival() + jornadaSuffix(next),
                    "HOY_JUGAMOS:match:" + next.getId(), next)
                    .hoursToGo((int) hours)
                    .build());
        }
    }

    private void addResultStory(List<InstagramStoryData> out, Match last, LocalDateTime now) {
        if (last.getDate() == null || last.getDate().isBefore(now.minusDays(4))) {
            return;
        }
        if (last.isResultEnteredManually() || last.isManual()) {
            // Resultado tecleado por Adrián: no sale automática, la sube él.
            return;
        }
        if (last.getOurGoals() == null || last.getRivalGoals() == null) {
            return;
        }
        boolean win = last.getOurGoals() > last.getRivalGoals();
        boolean draw = last.getOurGoals().equals(last.getRivalGoals());
        InstagramPublication.Type type = win
                ? InstagramPublication.Type.VICTORIA
                : InstagramPublication.Type.DERROTA_EMPATE;
        List<InstagramStoryData.Scorer> scorers = statRepository.findByMatchId(last.getId()).stream()
                .filter(s -> s.getGoals() != null && s.getGoals() > 0)
                .map(s -> new InstagramStoryData.Scorer(
                        s.getPlayer().getNickname() != null && !s.getPlayer().getNickname().isBlank()
                                ? s.getPlayer().getNickname() : s.getPlayer().getName(),
                        s.getGoals()))
                .sorted(Comparator.comparingInt(InstagramStoryData.Scorer::goals).reversed()
                        .thenComparing(InstagramStoryData.Scorer::name))
                .toList();
        out.add(base(type,
                (win ? "Victoria " : draw ? "Empate " : "Derrota ")
                        + last.getOurGoals() + "-" + last.getRivalGoals()
                        + " vs " + last.getRival(),
                type.name() + ":match:" + last.getId(), last)
                .score(last.getOurGoals(), last.getRivalGoals())
                .scorers(scorers)
                .build());
    }

    private void addStandingsStory(List<InstagramStoryData> out, Competition competition,
                                   Match last, Match next, LocalDateTime now) {
        DayOfWeek day = now.getDayOfWeek();
        // Tras la pasada del lunes; margen hasta el miércoles si el lunes
        // la jornada aún no estaba completa.
        if (day != DayOfWeek.MONDAY && day != DayOfWeek.TUESDAY && day != DayOfWeek.WEDNESDAY) {
            return;
        }
        if (last.getJornada() == null || last.getDate() == null
                || last.getDate().isBefore(now.minusDays(5))) {
            return;
        }
        List<NeutralMatch> neutrals = neutralMatchRepository
                .findByCompetitionIdAndJornada(competition.getId(), last.getJornada());
        boolean complete = !neutrals.isEmpty() && neutrals.stream().allMatch(
                n -> n.getStatus() == MatchStatus.FINISHED
                        && n.getHomeGoals() != null && n.getAwayGoals() != null);
        if (!complete) {
            return;
        }
        List<StandingDTO> standings = competitionService.getStandings(
                competition.getId(), last.getJornada());
        if (standings.isEmpty()) {
            return;
        }
        List<InstagramStoryData.StandingRow> rows = window(standings);
        InstagramStoryData.Builder builder = InstagramStoryData.builder(
                        InstagramPublication.Type.CLASIFICACION,
                        "Clasificación tras la J" + last.getJornada(),
                        "CLASIFICACION:competition:" + competition.getId()
                                + ":jornada:" + last.getJornada())
                .jornada(last.getJornada())
                .rows(rows);
        if (next != null && next.getDate() != null) {
            builder.nextMatch(new InstagramStoryData.NextMatch(
                    next.getRival(), next.isHome(), next.getJornada(), next.getDate()));
        }
        out.add(builder.build());
    }

    private void addQuintetStory(List<InstagramStoryData> out, Season season,
                                 Match last, LocalDateTime now) {
        if (now.getDayOfWeek() != DayOfWeek.FRIDAY || now.toLocalTime().isBefore(LocalTime.of(9, 0))) {
            return;
        }
        if (last.getJornada() == null || last.getDate() == null
                || last.getDate().isBefore(now.minusDays(7))) {
            return;
        }
        QuintetTallyDTO tally = quintetVoteService.tally(season.getId(), last.getJornada());
        if (tally == null || tally.getQuintet() == null || tally.getQuintet().size() < 5) {
            return;
        }
        Map<Long, Player> playersById = playerRepository.findAllById(
                        tally.getQuintet().stream().map(r -> r.getPlayerId()).toList())
                .stream().collect(Collectors.toMap(Player::getId, Function.identity()));
        int mvpIndex = 0;
        for (int i = 1; i < tally.getQuintet().size(); i++) {
            if (tally.getQuintet().get(i).getVotes() > tally.getQuintet().get(mvpIndex).getVotes()) {
                mvpIndex = i;
            }
        }
        List<InstagramStoryData.QuintetPlayer> players = new ArrayList<>();
        for (int i = 0; i < Math.min(5, tally.getQuintet().size()); i++) {
            var rank = tally.getQuintet().get(i);
            Player player = playersById.get(rank.getPlayerId());
            players.add(new InstagramStoryData.QuintetPlayer(
                    rank.getNickname() != null && !rank.getNickname().isBlank()
                            ? rank.getNickname()
                            : rank.getName() != null ? rank.getName() : "Jugador",
                    positionLabel(rank.getPosition()),
                    player != null ? player.getJerseyNumber() : null,
                    i == mvpIndex));
        }
        out.add(InstagramStoryData.builder(InstagramPublication.Type.QUINTETO,
                        "Quinteto ideal (J" + last.getJornada() + ")",
                        "QUINTETO:season:" + season.getId() + ":jornada:" + last.getJornada())
                .seasonId(season.getId())
                .jornada(last.getJornada())
                .players(players)
                .build());
    }

    /**
     * Actúa sobre una historia candidata: anti-duplicado, render, subida,
     * contenedor y, solo si no hay dry-run, publicación. Devuelve true si
     * se generó algo (dry-run o publicada).
     */
    boolean act(InstagramStoryData data, LocalDateTime now) {
        String autoKey = "AUTO:" + data.dedupeKey();
        // Si Adrián ya la publicó a mano, la automatización la salta.
        if (publicationRepository.existsByDedupeKeyStartingWithAndStatus(
                "PUBLISH:" + data.dedupeKey() + ":", InstagramPublication.Status.PUBLISHED)) {
            return false;
        }
        Optional<InstagramPublication> existing = publicationRepository.findByDedupeKey(autoKey);
        if (existing.isPresent()) {
            InstagramPublication.Status status = existing.get().getStatus();
            if (status == InstagramPublication.Status.PUBLISHED) {
                return false;
            }
            if (status == InstagramPublication.Status.DISCARDED) {
                return false;
            }
            if (status == InstagramPublication.Status.DRY_RUN && metaClient.isDryRun()) {
                return false;
            }
            if (status == InstagramPublication.Status.DRY_RUN
                    && !isStillCurrent(data, existing.get(), now)) {
                // Dry-run caducado (p. ej. el nuevo horario de un partido
                // ya jugado): se descarta y nunca se publica de verdad.
                existing.get().setStatus(InstagramPublication.Status.DISCARDED);
                publicationRepository.save(existing.get());
                log.info("Automatización Instagram: dry-run caducado descartado ({})",
                        data.title());
                return false;
            }
            // FAILED se reintenta; DRY_RUN vigente pasa a real al
            // desactivar el modo prueba. En ambos casos se reutiliza la fila.
        }
        metaClient.requireConfigured();
        byte[] jpeg = renderer.renderJpeg(data);
        ImageStorageService.UploadedImage uploaded = imageStorageService.uploadInstagramStoryBytes(jpeg);

        InstagramPublication publication = existing.orElseGet(InstagramPublication::new);
        publication.setType(data.type());
        publication.setStatus(InstagramPublication.Status.SCHEDULED);
        publication.setDedupeKey(autoKey);
        publication.setMatchId(data.matchId());
        publication.setSeasonId(data.seasonId());
        publication.setJornada(data.jornada());
        publication.setTitle(data.title());
        publication.setImageUrl(uploaded.url());
        publication = publicationRepository.save(publication);

        try {
            String containerId = metaClient.createStoryContainer(uploaded.url());
            publication.setContainerId(containerId);
            String containerStatus = pollUntilReady(containerId);
            publication.setContainerStatus(containerStatus);
            if (!"FINISHED".equals(containerStatus)) {
                publication.setStatus(InstagramPublication.Status.FAILED);
                publicationRepository.save(publication);
                log.warn("Automatización Instagram: contenedor {} en estado {} para {}",
                        containerId, containerStatus, data.title());
                return false;
            }
            if (metaClient.isDryRun()) {
                publication.setStatus(InstagramPublication.Status.DRY_RUN);
                publicationRepository.save(publication);
                log.info("Automatización Instagram (dry-run): {} lista sin publicar", data.title());
                return true;
            }
            String mediaId = metaClient.publishStoryContainer(containerId);
            publication.setMediaId(mediaId);
            publication.setStatus(InstagramPublication.Status.PUBLISHED);
            publication.setPublishedAt(LocalDateTime.now());
            publicationRepository.save(publication);
            log.info("Automatización Instagram: publicada {}", data.title());
            return true;
        } catch (RuntimeException e) {
            publication.setStatus(InstagramPublication.Status.FAILED);
            publicationRepository.save(publication);
            throw e;
        }
    }

    /**
     * Descarta los registros DRY_RUN automáticos caducados antes de
     * evaluar candidatos, para que uno viejo (p. ej. el nuevo horario de
     * un partido ya jugado, generado al encender el modo prueba el
     * 2026-12-27) nunca se reutilice ni se publique al desactivar el
     * dry-run, aunque su historia ya no sea candidata.
     */
    void discardExpiredDryRuns(LocalDateTime now) {
        for (InstagramPublication row : publicationRepository
                .findByStatusAndDedupeKeyStartingWith(
                        InstagramPublication.Status.DRY_RUN, "AUTO:")) {
            LocalDateTime matchDate = row.getMatchId() == null ? null
                    : matchRepository.findById(row.getMatchId())
                            .map(Match::getDate).orElse(null);
            if (!isStillCurrent(row.getType(), matchDate, row.getCreatedAt(), now)) {
                row.setStatus(InstagramPublication.Status.DISCARDED);
                publicationRepository.save(row);
                log.info("Automatización Instagram: dry-run caducado descartado ({})",
                        row.getTitle());
            }
        }
    }

    /**
     * Un registro DRY_RUN solo se reutiliza para publicar de verdad si la
     * historia sigue vigente: partido aún futuro para nuevo
     * horario/previa/hoy jugamos, y registro reciente dentro de la
     * ventana de su tipo para resultado/clasificación/quinteto (la
     * jornada vigente). Sin fecha de creación se trata como caducado.
     */
    static boolean isStillCurrent(InstagramStoryData data,
                                  InstagramPublication existing, LocalDateTime now) {
        return isStillCurrent(data.type(), data.date(), existing.getCreatedAt(), now);
    }

    static boolean isStillCurrent(InstagramPublication.Type type, LocalDateTime matchDate,
                                  LocalDateTime createdAt, LocalDateTime now) {
        if (createdAt == null || createdAt.isAfter(now)) {
            return false;
        }
        Duration maxAge = switch (type) {
            case NUEVO_HORARIO -> Duration.ofDays(14);
            case PREPARTIDO -> Duration.ofHours(24);
            case HOY_JUGAMOS -> Duration.ofHours(2);
            case VICTORIA, DERROTA_EMPATE -> Duration.ofDays(4);
            case CLASIFICACION -> Duration.ofDays(5);
            case QUINTETO -> Duration.ofDays(7);
        };
        if (Duration.between(createdAt, now).compareTo(maxAge) > 0) {
            return false;
        }
        return switch (type) {
            case NUEVO_HORARIO, PREPARTIDO, HOY_JUGAMOS ->
                    matchDate != null && matchDate.isAfter(now);
            case VICTORIA, DERROTA_EMPATE, CLASIFICACION, QUINTETO -> true;
        };
    }

    private InstagramStoryData.Builder base(InstagramPublication.Type type, String title,
                                            String dedupeKey, Match match) {
        return InstagramStoryData.builder(type, title, dedupeKey)
                .matchId(match.getId())
                .jornada(match.getJornada())
                .rival(match.getRival())
                .home(match.isHome())
                .date(match.getDate())
                .location(match.getLocation());
    }

    private String jornadaSuffix(Match match) {
        return match.getJornada() != null ? " (J" + match.getJornada() + ")" : "";
    }

    static Match nextMatch(List<Match> matches, LocalDateTime now) {
        return matches.stream()
                .filter(m -> m.getDate() != null && m.getDate().isAfter(now)
                        && m.getStatus() == MatchStatus.SCHEDULED)
                .min(Comparator.comparing(Match::getDate))
                .orElse(null);
    }

    static Match lastFinished(List<Match> matches, LocalDateTime now) {
        return matches.stream()
                .filter(m -> m.getDate() != null && !m.getDate().isAfter(now)
                        && m.getStatus() == MatchStatus.FINISHED)
                .max(Comparator.comparing(Match::getDate))
                .orElse(null);
    }

    /** Horario conocido: hora real (no el 00:00 de «sin publicar») y pabellón. */
    static boolean scheduleKnown(Match match) {
        return match.getDate() != null
                && !(match.getDate().getHour() == 0 && match.getDate().getMinute() == 0)
                && match.getLocation() != null && !match.getLocation().isBlank();
    }

    /** Ventana de 6 filas alrededor de Real Lisiados, como en el panel. */
    static List<InstagramStoryData.StandingRow> window(List<StandingDTO> standings) {
        List<InstagramStoryData.StandingRow> rows = new ArrayList<>();
        for (int i = 0; i < standings.size(); i++) {
            StandingDTO row = standings.get(i);
            rows.add(new InstagramStoryData.StandingRow(
                    i + 1, row.getTeamName(), row.getPoints(), row.isUs()));
        }
        int ourIndex = -1;
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).isUs()) {
                ourIndex = i;
                break;
            }
        }
        int start = 0;
        if (ourIndex >= 6) {
            start = Math.min(ourIndex - 2, rows.size() - 6);
        }
        return rows.subList(start, Math.min(start + 6, rows.size()));
    }

    private String positionLabel(String position) {
        if (position == null) {
            return "";
        }
        return switch (position.toUpperCase()) {
            case "PORTERO" -> "Portero";
            case "CIERRE" -> "Cierre";
            case "ALA" -> "Ala";
            case "PIVOT", "PÍVOT" -> "Pívot";
            default -> position;
        };
    }

    private String pollUntilReady(String containerId) {
        String status = "IN_PROGRESS";
        for (int attempt = 0; attempt < MAX_POLLS; attempt++) {
            status = metaClient.containerStatus(containerId);
            if (!"IN_PROGRESS".equals(status)) {
                return status;
            }
            if (attempt < MAX_POLLS - 1) {
                try {
                    sleeper.sleep(POLL_DELAY_MS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return status;
                }
            }
        }
        return status;
    }
}
