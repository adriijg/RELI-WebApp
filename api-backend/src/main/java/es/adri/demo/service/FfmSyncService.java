package es.adri.demo.service;

import es.adri.demo.dto.FfmSyncActionDTO;
import es.adri.demo.dto.FfmSyncResultDTO;
import es.adri.demo.dto.MatchRequestDTO;
import es.adri.demo.dto.NeutralMatchDTO;
import es.adri.demo.model.Competition;
import es.adri.demo.model.FfmSyncRun;
import es.adri.demo.model.Match;
import es.adri.demo.model.MatchStatus;
import es.adri.demo.repository.CompetitionRepository;
import es.adri.demo.repository.FfmSyncRunRepository;
import es.adri.demo.repository.MatchRepository;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.Duration;
import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Service
public class FfmSyncService {

    private static final Logger log = LoggerFactory.getLogger(FfmSyncService.class);

    private static final DateTimeFormatter DATE_TIME_FORMAT = DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm");

    private static final Pattern RE_TEAMS = Pattern.compile(
            "NFG_VisEquipos\\?cod_primaria=\\d+&Codigo_Equipo=(\\d+)[^>]*>\\s*([^<]+?)\\s*</a>");
    private static final Pattern RE_COMP = Pattern.compile("equipo1=(\\d+)&equipo2=(\\d+)");
    private static final Pattern RE_DATES = Pattern.compile("fa-clock-o[^>]*></i>\\s*(\\d{2}-\\d{2}-\\d{4})");
    private static final Pattern RE_TIMES = Pattern.compile("esconder\">\\s*(\\d{2}:\\d{2})");
    private static final Pattern RE_CAMPO = Pattern.compile("Campo:</b></span>\\s*([^<]+?)\\s*(?:<|$)");
    private static final Pattern RE_ROUND_OPT =
            Pattern.compile("<option[^>]*value=\"(\\d+)\"[^>]*>\\s*\\d+\\s*-\\s*(\\d{2}-\\d{2}-\\d{4})");
    private static final Pattern RE_SCORE = Pattern.compile("(?<!\\d)(\\d{1,2})\\s*-\\s*(\\d{1,2})(?!\\d)");
    private static final Pattern RE_RESULTADO_SPAN = Pattern.compile(
            "resultado_(?:cerrada|prov|enjuego)[^>]*>\\s*(\\d{1,2})\\s*-[^<]*<.*?resultado_(?:cerrada|prov|enjuego)[^>]*>\\s*(\\d{1,2})\\s*<",
            Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern RE_SELECT = Pattern.compile("<select.*?</select>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern RE_TAG = Pattern.compile("<[^>]+>");
    private static final Pattern RE_DATE = Pattern.compile("\\d{2}-\\d{2}-\\d{4}");
    private static final Pattern RE_TIME = Pattern.compile("\\d{2}:\\d{2}");
    private static final Pattern RE_CODACTA = Pattern.compile(
            "NFG_CmpPartido\\?cod_primaria=\\d+&CodActa=(\\d+)&cod_acta=\\d+",
            Pattern.CASE_INSENSITIVE);

    private static final Set<String> UPPER_TOKENS = Set.of(
            "FS", "F.S", "CD", "AD", "UD", "CF", "FF", "CE", "AT", "SD", "FC", "AC");
    private static final Set<String> LOWER_TOKENS = Set.of(
            "de", "del", "la", "el", "los", "las", "y", "e", "al");

    private final CompetitionRepository competitionRepository;
    private final MatchRepository matchRepository;
    private final MatchService matchService;
    private final NeutralMatchService neutralMatchService;
    private final FfmSyncRunRepository runRepository;

    /** Alertas al admin ante fallos del chequeo automatico (opcional en tests). */
    private AdminAlertService adminAlertService;

    /** Motor de historias de Instagram (opcional en tests). Se evalúa tras
     *  cada sincronización: nuevo horario y resultado dependen de datos
     *  recién traídos. Con el interruptor apagado no hace nada. */
    private InstagramAutomationEngine instagramAutomationEngine;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setInstagramAutomationEngine(InstagramAutomationEngine engine) {
        this.instagramAutomationEngine = engine;
    }

    private void evaluateInstagramAutomation() {
        if (instagramAutomationEngine == null) {
            return;
        }
        AfterCommit.run(() -> {
            try {
                instagramAutomationEngine.evaluate(
                        java.time.LocalDateTime.now(java.time.ZoneId.of("Europe/Madrid")));
            } catch (Exception e) {
                log.error("Automatización Instagram tras sincronización FFM: fallo", e);
            }
        });
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setAdminAlertService(AdminAlertService adminAlertService) {
        this.adminAlertService = adminAlertService;
    }

    private void alertAdmin(String key, String subject, String body) {
        if (adminAlertService != null) {
            adminAlertService.alert(key, subject, body);
        }
    }

    private void clearAdminAlerts(String prefix) {
        if (adminAlertService != null) {
            adminAlertService.clearByPrefix(prefix);
        }
    }

    @Value("${app.ffm.base-url:https://parla.ffmadrid.es}")
    private String baseUrl;

    @Value("${app.ffm.user:}")
    private String ffmUser;

    @Value("${app.ffm.password:}")
    private String ffmPassword;

    @Value("${app.ffm.device-id:}")
    private String ffmDeviceId;

    @Value("${app.ffm.cod-primaria:1000128}")
    private String codPrimaria;

    @Value("${app.ffm.cod-agrupacion:1}")
    private String codAgrupacion;

    @Value("${app.ffm.tipo-juego:3}")
    private String tipoJuego;

    public FfmSyncService(CompetitionRepository competitionRepository,
                          MatchRepository matchRepository,
                          MatchService matchService,
                          NeutralMatchService neutralMatchService,
                          FfmSyncRunRepository runRepository) {
        this.competitionRepository = competitionRepository;
        this.matchRepository = matchRepository;
        this.matchService = matchService;
        this.neutralMatchService = neutralMatchService;
        this.runRepository = runRepository;
    }

    /** Partido parseado de la web de la federacion. */
    public record FfmMatch(int jornada, LocalDateTime date, String venue,
                           String homeCode, String homeName,
                           String awayCode, String awayName,
                           Integer homeGoals, Integer awayGoals, boolean wePlay, Boolean weAreHome,
                           String codacta) {
    }

    /** Resultado de sincronizar una jornada o un partido desde la federacion. */
    public record FfmJornadaResultDTO(Long competitionId, String competitionName, Integer jornada,
                                      int games, boolean ourUpdated, int neutralSaved, String message) {
    }

    // ---------- API publica ----------

    @Transactional(readOnly = true)
    public FfmSyncResultDTO preview(Long competitionId) {
        Competition competition = getCompetition(competitionId);
        FfmConfig config = configOf(competition);
        List<FfmMatch> ours = fetchOurMatches(config);
        List<Match> existing = matchRepository.findByCompetitionId(competition.getId());
        List<FfmSyncActionDTO> actions = computeActions(competition, ours, existing);
        return resultOf(competition, ours, actions, null);
    }

    @Transactional
    public FfmSyncResultDTO apply(Long competitionId) {
        return apply(competitionId, FfmSyncRun.Trigger.MANUAL);
    }

    @Transactional
    public FfmSyncResultDTO apply(Long competitionId, FfmSyncRun.Trigger trigger) {
        Competition competition = getCompetition(competitionId);
        FfmSyncRun run = new FfmSyncRun();
        run.setCompetitionId(competition.getId());
        run.setCompetitionName(competition.getName());
        run.setTriggeredBy(trigger);
        run.setStartedAt(LocalDateTime.now());
        run = runRepository.save(run);
        try {
            FfmConfig config = configOf(competition);
            List<FfmMatch> ours = fetchOurMatches(config);
            List<Match> existing = matchRepository.findByCompetitionId(competition.getId());
            List<FfmSyncActionDTO> actions = computeActions(competition, ours, existing);
            int created = 0;
            int updated = 0;
            for (int i = 0; i < ours.size(); i++) {
                FfmMatch parsed = ours.get(i);
                FfmSyncActionDTO action = actions.get(i);
                if ("SKIP".equals(action.getAction())) {
                    continue;
                }
                Match target = findExisting(existing, competition.getId(), parsed);
                if (target != null && target.isManual()) {
                    continue;
                }
                if (target == null) {
                    matchService.createMatchFromScraping(toRequest(competition, parsed, null));
                    created++;
                } else if ("UPDATED".equals(action.getAction())) {
                    matchService.updateMatchFromScraping(target.getId(), toRequest(competition, parsed, target));
                    updated++;
                }
            }
            long unchanged = actions.stream().filter(a -> "UNCHANGED".equals(a.getAction())).count();
            run.setRoundsChecked((int) ours.stream().map(FfmMatch::jornada).distinct().count());
            run.setCreated(created);
            run.setUpdated(updated);
            run.setUnchanged((int) unchanged);
            run.setStatus(FfmSyncRun.Status.OK);
            run.setFinishedAt(LocalDateTime.now());
            run = runRepository.save(run);
            FfmSyncResultDTO result = resultOf(competition, ours, actions, run.getId());
            result.setCreated(created);
            result.setUpdated(updated);
            result.setUnchanged((int) unchanged);
            evaluateInstagramAutomation();
            return result;
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            run.setStatus(FfmSyncRun.Status.FAILED);
            run.setFinishedAt(LocalDateTime.now());
            run.setError(truncate(e.toString(), 2000));
            runRepository.save(run);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Fallo al sincronizar con la federacion: " + e.getMessage());
        }
    }

    /**
     * Sincroniza los resultados de UNA jornada: nuestro partido (Match) y el resto
     * de partidos de la jornada (NeutralMatch, para la clasificacion).
     * Una sola sesion y una sola peticion a la federacion.
     */
    @Transactional
    public FfmJornadaResultDTO syncJornadaResults(Long competitionId, Integer jornada) {
        Competition competition = getCompetition(competitionId);
        if (jornada == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Falta la jornada");
        }
        FfmConfig config = configOf(competition);
        List<FfmMatch> parsed = fetchJornadaMatches(config, jornada);
        FfmJornadaResultDTO result = applyJornadaResults(competition, parsed, true);
        evaluateInstagramAutomation();
        return result;
    }

    /**
     * Sincroniza el resultado de UN partido nuestro (busca su jornada en la
     * federacion). No toca los partidos de otros equipos.
     */
    @Transactional
    public FfmJornadaResultDTO syncMatchResult(Long matchId) {
        Match match = matchRepository.findById(matchId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Partido no encontrado"));
        if (match.isManual()) {
            return new FfmJornadaResultDTO(match.getCompetition() != null ? match.getCompetition().getId() : null,
                    match.getCompetition() != null ? match.getCompetition().getName() : null,
                    match.getJornada(), 0, false, 0, "Partido manual: protegido contra sobreescritura");
        }
        Competition competition = match.getCompetition();
        if (competition == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El partido no tiene competicion");
        }
        if (match.getJornada() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El partido no tiene jornada");
        }
        FfmConfig config = configOf(competition);
        List<FfmMatch> parsed = fetchJornadaMatches(config, match.getJornada());
        FfmMatch ours = parsed.stream().filter(FfmMatch::wePlay).findFirst().orElse(null);
        if (ours == null) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "La federación no publica nuestro partido en la jornada " + match.getJornada());
        }
        MatchRequestDTO req = toRequest(competition, ours, match);
        matchService.updateMatchFromScraping(match.getId(), req);
        evaluateInstagramAutomation();
        return new FfmJornadaResultDTO(competition.getId(), competition.getName(), match.getJornada(),
                1, true, 0, "Resultado: " + req.getOurGoals() + "-" + req.getRivalGoals());
    }

    private FfmJornadaResultDTO applyJornadaResults(Competition competition, List<FfmMatch> parsed, boolean includeNeutral) {
        List<Match> existing = matchRepository.findByCompetitionId(competition.getId());
        int jornada = parsed.isEmpty() ? 0 : parsed.get(0).jornada();
        Map<String, NeutralMatchDTO> existingNeutral = includeNeutral
                ? neutralMatchService.list(competition.getId(), jornada).stream()
                        .collect(Collectors.toMap(
                                n -> neutralKey(n.getHomeCode(), n.getAwayCode()), n -> n, (a, b) -> a))
                : Map.of();
        int games = 0;
        boolean ourUpdated = false;
        int neutralSaved = 0;
        for (FfmMatch p : parsed) {
            games++;
            if (p.wePlay()) {
                Match target = findExisting(existing, competition.getId(), p);
                if (target != null) {
                    if (target.isManual()) {
                        log.info("Partido {} J{} es manual: se omite sobreescritura desde federación", target.getId(), target.getJornada());
                        continue;
                    }
                    matchService.updateMatchFromScraping(target.getId(), toRequest(competition, p, target));
                    ourUpdated = true;
                } else if (p.date() != null) {
                    // La jornada trae nuestro partido y aún no existe en BD
                    // (p. ej. primera vez que se chequea la siguiente jornada
                    // sin haber hecho nunca la sincronización total).
                    matchService.createMatchFromScraping(toRequest(competition, p, null));
                    ourUpdated = true;
                }
            } else if (includeNeutral) {
                NeutralMatchDTO extNeutral = existingNeutral.get(neutralKey(p.homeCode(), p.awayCode()));
                if (extNeutral != null && Boolean.TRUE.equals(extNeutral.getManual())) {
                    log.info("Partido neutral J{} {}-{} es manual: se omite sobreescritura", p.jornada(), p.homeCode(), p.awayCode());
                    continue;
                }
                upsertNeutralFromFfm(competition, p, extNeutral);
                neutralSaved++;
            }
        }
        String msg = "Jornada " + jornada + ": " + games + " partidos leidos, " + neutralSaved + " guardados";
        return new FfmJornadaResultDTO(competition.getId(), competition.getName(),
                parsed.isEmpty() ? null : parsed.get(0).jornada(), games, ourUpdated, neutralSaved, msg);
    }

    private void upsertNeutralFromFfm(Competition competition, FfmMatch p, NeutralMatchDTO existing) {
        boolean finished = p.homeGoals() != null && p.awayGoals() != null;
        NeutralMatchDTO dto = new NeutralMatchDTO();
        dto.setId(existing != null ? existing.getId() : null);
        dto.setCompetitionId(competition.getId());
        dto.setJornada(p.jornada());
        dto.setHomeName(smartTitle(p.homeName()));
        dto.setAwayName(smartTitle(p.awayName()));
        dto.setHomeCode(p.homeCode());
        dto.setAwayCode(p.awayCode());
        dto.setDate(p.date() != null ? p.date().toString() : (existing != null ? existing.getDate() : null));
        dto.setVenue(p.venue() != null ? p.venue() : (existing != null ? existing.getVenue() : null));
        dto.setStatus(finished ? MatchStatus.FINISHED
                : (existing != null ? existing.getStatus() : MatchStatus.SCHEDULED));
        dto.setHomeGoals(finished ? p.homeGoals() : (existing != null ? existing.getHomeGoals() : null));
        dto.setAwayGoals(finished ? p.awayGoals() : (existing != null ? existing.getAwayGoals() : null));
        dto.setCodacta(p.codacta() != null ? p.codacta() : (existing != null ? existing.getCodacta() : null));
        dto.setManual(false);
        neutralMatchService.upsert(dto);
    }

    private static String neutralKey(String homeCode, String awayCode) {
        return (homeCode == null ? "" : homeCode) + "-" + (awayCode == null ? "" : awayCode);
    }

    /** Tipo de chequeo automático (ver {@link FfmSyncScheduler}). */
    public enum ScheduledCheck {
        /** Lunes por la mañana: resultados de la jornada del fin de semana. */
        MONDAY_MORNING,
        /** Lunes por la tarde: reintento si faltaban datos por la mañana. */
        MONDAY_AFTERNOON,
        /** Martes a sábado: solo lo que siga pendiente (horarios/resultados). */
        DAILY
    }

    /**
     * Chequeo automático ligero: como mucho UNA jornada por chequeo y
     * competición (~3 peticiones), nunca la temporada entera.
     *
     * <ul>
     *   <li>Lunes por la mañana se traen los resultados de la última jornada
     *       jugada (la del fin de semana).</li>
     *   <li>Si devuelven nulo o incompletos, el lunes por la tarde se repite
     *       esa misma jornada; si aún así faltan, se sigue chequeando cada
     *       mañana de martes a sábado.</li>
     *   <li>Después se miran los horarios de la siguiente jornada: si aún no
     *       están publicados (sin hora real en BD), chequeo diario de martes
     *       a sábado hasta que aparezcan. En cuanto están, no se vuelve a
     *       pedir esa jornada.</li>
     *   <li>El domingo no hay nada automático: la sincronización tras el
     *       partido la pide Adrián a mano.</li>
     * </ul>
     *
     * Si ya hay una importación/sincronización FFM en curso, el chequeo se
     * salta entero en vez de solaparse (el siguiente cron lo recogerá).
     */
    public void syncScheduled(ScheduledCheck check) {
        if (!FfmPoliteGate.tryAcquire()) {
            log.warn("Chequeo programado FFM {}: ya hay un trabajo FFM en curso, se salta", check);
            return;
        }
        try {
            for (Competition competition : competitionRepository.findAll()) {
                if (competition.getFfmCompeticion() == null || competition.getFfmCompeticion().isBlank()) {
                    continue;
                }
                try {
                    syncScheduledCompetition(competition, check);
                } catch (Exception e) {
                    log.error("Chequeo programado FFM {}: fallo en {}", check, competition.getName(), e);
                    alertAdmin("ffm-failure-" + competition.getId(),
                            "Fallo en el scraping automático de la federación",
                            "El chequeo automático (" + check + ") de " + competition.getName()
                                    + " falló: " + e.getMessage());
                }
            }
        } finally {
            FfmPoliteGate.unlock();
        }
    }

    private void syncScheduledCompetition(Competition competition, ScheduledCheck check) {
        LocalDateTime now = LocalDateTime.now();
        List<Match> matches = matchRepository.findByCompetitionId(competition.getId());

        // 1) Resultados de la última jornada jugada.
        Match last = lastPlayedMatch(matches, now);
        if (last != null) {
            boolean complete = resultsComplete(last,
                    neutralMatchService.list(competition.getId(), last.getJornada()));
            if (resultsCheckDue(check, last, complete, now)) {
                runScheduledJornadaCheck(competition, last.getJornada(), "resultados");
            } else {
                log.info("Chequeo programado FFM {}: {} J{} resultados {}",
                        check, competition.getName(), last.getJornada(),
                        complete ? "ya completos, no se pide nada" : "fuera de ventana, no se pide nada");
            }
        }

        // 2) Horarios de la siguiente jornada, hasta que estén publicados.
        Match next = nextMatch(matches, now);
        Integer nextJornada = null;
        if (next != null) {
            nextJornada = next.getJornada();
        } else if (last != null && last.getDate() != null
                && last.getDate().isAfter(now.minusDays(14))) {
            // Aún no hay partido futuro en BD (nunca se hizo la total):
            // la siguiente jornada es la posterior a la última jugada.
            nextJornada = last.getJornada() + 1;
        }
        if (scheduleCheckDue(next, nextJornada, now)) {
            runScheduledJornadaCheck(competition, nextJornada, "horarios");
        } else if (nextJornada != null) {
            log.info("Chequeo programado FFM {}: {} J{} horarios ya conocidos o fuera de ventana, no se pide nada",
                    check, competition.getName(), nextJornada);
        }

        if (check == ScheduledCheck.DAILY && now.getDayOfWeek() == DayOfWeek.TUESDAY) {
            alertIfTuesdayStillNoData(competition, now);
        }
    }

    /**
     * Martes y sigue sin datos: el lunes no trajo resultados completos o aun
     * no hay horario/sede de la siguiente jornada. Una alerta por jornada.
     * Se evalua despues del chequeo de hoy, releyendo BD, para no avisar si
     * la pasada de esta manana ya lo trajo.
     */
    private void alertIfTuesdayStillNoData(Competition competition, LocalDateTime now) {
        List<Match> fresh = matchRepository.findByCompetitionId(competition.getId());
        Match last = lastPlayedMatch(fresh, now);
        Match next = nextMatch(fresh, now);
        java.util.List<String> pending = new java.util.ArrayList<>();
        Integer jornada = null;
        if (last != null && !last.getDate().isBefore(now.minusDays(4))
                && !resultsComplete(last, neutralMatchService.list(competition.getId(), last.getJornada()))) {
            pending.add("resultados de la jornada " + last.getJornada() + " incompletos");
            jornada = last.getJornada();
        }
        if (next != null && !next.isManual() && !scheduleKnown(next)
                && !next.getDate().isAfter(now.plusDays(10))) {
            pending.add("horario/sede de la jornada " + next.getJornada() + " sin publicar");
            jornada = next.getJornada();
        }
        if (!pending.isEmpty()) {
            alertAdmin("ffm-tuesday-no-data-" + competition.getId() + "-" + jornada + "-" + now.toLocalDate(),
                    "Martes y la federación sigue sin datos (" + competition.getName() + ")",
                    "Tras los chequeos del lunes y de hoy martes sigue pendiente: "
                            + String.join("; ", pending) + ".\n"
                            + "Se seguira chequeando cada manana hasta el sabado; "
                            + "si quieres, sincroniza la jornada a mano desde el panel.");
        }
    }

    /** Una pasada a UNA jornada, registrada como ejecución programada. */
    private void runScheduledJornadaCheck(Competition competition, int jornada, String what) {
        FfmSyncRun run = new FfmSyncRun();
        run.setCompetitionId(competition.getId());
        run.setCompetitionName(competition.getName());
        run.setTriggeredBy(FfmSyncRun.Trigger.SCHEDULED);
        run.setStartedAt(LocalDateTime.now());
        try {
            FfmJornadaResultDTO result = syncJornadaResults(competition.getId(), jornada);
            run.setRoundsChecked(1);
            run.setUpdated((result.ourUpdated() ? 1 : 0) + result.neutralSaved());
            run.setUnchanged(Math.max(0, result.games() - result.neutralSaved()));
            run.setStatus(FfmSyncRun.Status.OK);
            run.setFinishedAt(LocalDateTime.now());
            runRepository.save(run);
            clearAdminAlerts("ffm-failure-" + competition.getId());
            clearAdminAlerts("ffm-device-" + competition.getId());
            log.info("Chequeo programado FFM: {} J{} {} OK ({} partidos)",
                    competition.getName(), jornada, what, result.games());
        } catch (Exception e) {
            run.setStatus(FfmSyncRun.Status.FAILED);
            run.setFinishedAt(LocalDateTime.now());
            run.setError(truncate(e.toString(), 2000));
            runRepository.save(run);
            log.error("Chequeo programado FFM: fallo al traer {} de {} J{}",
                    what, competition.getName(), jornada, e);
            String detail = String.valueOf(e.getMessage());
            if (detail.contains("10005") || detail.contains("FFM_DEVICE_ID")) {
                alertAdmin("ffm-device-" + competition.getId(),
                        "Novanet rechaza el dispositivo del scraping",
                        "La federacion no acepta el dispositivo configurado para " + competition.getName()
                                + " (jornada " + jornada + ").\n" + detail + "\n"
                                + "Hay que autorizar el dispositivo o renovar FFM_DEVICE_ID en el .env del NAS.");
            } else {
                alertAdmin("ffm-failure-" + competition.getId() + "-" + jornada,
                        "Fallo en el scraping automático de la federación",
                        "No se pudieron traer " + what + " de " + competition.getName()
                                + " jornada " + jornada + ": " + detail);
            }
        }
    }

    // ---------- Decisiones del chequeo automático (puras, testeables) ----------

    /** Último partido nuestro ya jugado (con jornada), o null si no hay. */
    static Match lastPlayedMatch(List<Match> matches, LocalDateTime now) {
        return matches.stream()
                .filter(m -> m.getDate() != null && !m.getDate().isAfter(now) && m.getJornada() != null)
                .max(Comparator.comparing(Match::getDate))
                .orElse(null);
    }

    /** Próximo partido nuestro (con jornada), o null si no hay ninguno en BD. */
    static Match nextMatch(List<Match> matches, LocalDateTime now) {
        return matches.stream()
                .filter(m -> m.getDate() != null && m.getDate().isAfter(now) && m.getJornada() != null)
                .min(Comparator.comparing(Match::getDate))
                .orElse(null);
    }

    /**
     * Resultados completos en BD: nuestro partido finalizado (o manual, que
     * el scraping no puede tocar) y todos los neutros de la jornada con
     * resultado. Si falta algo, la federación devolvió nulo/incompleto y
     * toca reintentar en el siguiente chequeo.
     */
    static boolean resultsComplete(Match ours, List<NeutralMatchDTO> neutrals) {
        boolean oursOk = ours.isManual() || ours.getStatus() == MatchStatus.FINISHED;
        if (!oursOk || neutrals == null || neutrals.isEmpty()) {
            return false;
        }
        return neutrals.stream().allMatch(n -> n.getStatus() == MatchStatus.FINISHED
                && n.getHomeGoals() != null && n.getAwayGoals() != null);
    }

    /**
     * Horario conocido: hay hora real (no el 00:00 de «aún sin publicar») y
     * sede. Si llega la hora pero no la sede se sigue chequeando a diario,
     * porque el aviso de horario necesita ambas y si no, no saldria nunca.
     */
    static boolean scheduleKnown(Match next) {
        return next != null && hasTime(next.getDate())
                && next.getLocation() != null && !next.getLocation().isBlank();
    }

    /**
     * ¿Toca pedir resultados de la última jornada? El lunes por la mañana
     * siempre (es la jornada del fin de semana, aunque Adrián la hubiera
     * sincronizado a mano el domingo pueden faltar neutros); el resto de
     * chequeos solo si siguen incompletos. Fuera de la ventana de 4 días
     * desde el partido (parón, temporada acabada) no se pide nada.
     */
    static boolean resultsCheckDue(ScheduledCheck check, Match last, boolean complete, LocalDateTime now) {
        if (last == null || last.getJornada() == null || last.getDate() == null) {
            return false;
        }
        if (last.getDate().isBefore(now.minusDays(4))) {
            return false;
        }
        return check == ScheduledCheck.MONDAY_MORNING || !complete;
    }

    /**
     * ¿Toca pedir horarios de la siguiente jornada? Solo si aún no están
     * publicados y el partido es cercano (10 días); un partido manual no se
     * toca. Si el partido aún no existe en BD ({@code next == null} pero hay
     * jornada siguiente deducida), toca pedirla para crearlo.
     */
    static boolean scheduleCheckDue(Match next, Integer nextJornada, LocalDateTime now) {
        if (nextJornada == null) {
            return false;
        }
        if (next == null) {
            return true;
        }
        if (next.isManual() || scheduleKnown(next)) {
            return false;
        }
        return !next.getDate().isAfter(now.plusDays(10));
    }

    @Transactional(readOnly = true)
    public List<FfmSyncRun> lastRuns() {
        return runRepository.findTop20ByOrderByStartedAtDesc();
    }

    // ---------- Nucleo ----------

    private Competition getCompetition(Long id) {
        return competitionRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Competicion no encontrada"));
    }

    private record FfmConfig(String competicion, String grupo, String temporada, String ourCode) {
    }

    private FfmConfig configOf(Competition competition) {
        if (competition.getFfmCompeticion() == null || competition.getFfmCompeticion().isBlank()
                || competition.getFfmGrupo() == null || competition.getFfmGrupo().isBlank()
                || competition.getFfmTemporada() == null || competition.getFfmTemporada().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La competicion no tiene configuracion FFM (competicion, grupo y temporada)");
        }
        String ourCode = competition.getFfmOurCode() == null || competition.getFfmOurCode().isBlank()
                ? "320143" : competition.getFfmOurCode().trim();
        return new FfmConfig(competition.getFfmCompeticion().trim(),
                competition.getFfmGrupo().trim(), competition.getFfmTemporada().trim(), ourCode);
    }

    private void checkCredentials() {
        if (ffmUser == null || ffmUser.isBlank() || ffmPassword == null || ffmPassword.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Faltan las credenciales FFM en el servidor (FFM_USER / FFM_PASS)");
        }
    }

    private HttpClient openSession(boolean polite) throws Exception {
        checkCredentials();
        HttpClient client = HttpClient.newBuilder()
                .cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL))
                .followRedirects(HttpClient.Redirect.NEVER)
                .connectTimeout(Duration.ofSeconds(30))
                .build();
        try {
            client.send(HttpRequest.newBuilder(URI.create(baseUrl + "/")).GET().timeout(Duration.ofSeconds(15)).build(),
                    HttpResponse.BodyHandlers.discarding());
        } catch (Exception ignored) {
        }
        if (ffmDeviceId == null || ffmDeviceId.isBlank()) {
            throw new IllegalStateException("Falta FFM_DEVICE_ID en el servidor (device-id autorizado de Novanet)");
        }
        String deviceId = ffmDeviceId.trim();
        if (polite) {
            FfmPoliteGate.politePause();
        }
        String loginBody = "NUser=" + urlEncode(ffmUser)
                + "&NPass=" + urlEncode(ffmPassword)
                + "&deviceid=" + urlEncode(deviceId)
                + "&LoginAjax=1";
        HttpResponse<String> login = client.send(
                HttpRequest.newBuilder(URI.create(baseUrl + "/nfg/NLogin"))
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/126.0.0.0")
                        .header("Referer", baseUrl + "/")
                        .header("X-Requested-With", "XMLHttpRequest")
                        .POST(HttpRequest.BodyPublishers.ofString(loginBody))
                        .timeout(Duration.ofSeconds(30))
                        .build(),
                HttpResponse.BodyHandlers.ofString());

        String resp = login.body();
        if (login.statusCode() == 302) {
            String location = login.headers().firstValue("Location").orElse("");
            if (location.contains("NLogin")) {
                HttpResponse<String> session = client.send(
                        HttpRequest.newBuilder(URI.create(baseUrl + location))
                                .GET().timeout(Duration.ofSeconds(30)).build(),
                        HttpResponse.BodyHandlers.ofString());
                resp = session.body();
            }
        }
        if (resp == null || (!resp.contains("estado=\"1\"") && !resp.contains("estado='1'"))) {
            if (resp != null && resp.contains("10005")) {
                Matcher m = Pattern.compile("NURL=\"([^\"]+)\"").matcher(resp);
                String nurl = m.find() ? (baseUrl + m.group(1)) : baseUrl;
                throw new IllegalStateException("Novanet requiere validar este dispositivo (error 10005). "
                        + "Abre este enlace para autorizarlo o configura FFM_DEVICE_ID: " + nurl);
            }
            throw new IllegalStateException("Login rechazado por la federacion");
        }
        return client;
    }

    private List<FfmMatch> fetchOurMatches(FfmConfig config) {
        try {
            HttpClient client = openSession(false);
            // Descubrir jornadas desde la primera pagina
            String first = fetchJornada(client, config, 1, false);
            List<Integer> rounds = roundRange(first);
            List<FfmMatch> all = new ArrayList<>(parseJornada(first, 1, config.ourCode()));
            for (int round : rounds) {
                if (round == 1) {
                    continue;
                }
                all.addAll(parseJornada(fetchJornada(client, config, round, false), round, config.ourCode()));
            }
            List<FfmMatch> ours = new ArrayList<>();
            for (FfmMatch match : all) {
                if (match.wePlay()) {
                    ours.add(match);
                }
            }
            if (ours.isEmpty()) {
                throw new IllegalStateException(
                        "La federación no devolvió ningún partido nuestro "
                        + "(¿sesión caducada, HTML cambiado o código de equipo incorrecto?)");
            }
            ours.sort(Comparator.comparingInt(FfmMatch::jornada));
            return ours;
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            log.error("Fallo leyendo el calendario de la federacion (competicion {}): {}",
                    config.competicion(), e.toString());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "No se pudo leer la federacion: " + e.getMessage());
        }
    }

    /** Una sola sesion + una sola peticion: descarga y parsea UNA jornada. */
    private List<FfmMatch> fetchJornadaMatches(FfmConfig config, int jornada) {
        try {
            HttpClient client = openSession(true);
            List<FfmMatch> parsed = parseJornada(fetchJornada(client, config, jornada, true), jornada, config.ourCode());
            if (parsed.isEmpty()) {
                throw new IllegalStateException(
                        "La federación no devolvió partidos de la jornada " + jornada
                        + " (¿sesión caducada o HTML cambiado?)");
            }
            return parsed;
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            log.error("Fallo leyendo la jornada {} de la federacion (competicion {}): {}",
                    jornada, config.competicion(), e.toString());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "No se pudo leer la jornada " + jornada + " de la federacion: " + e.getMessage());
        }
    }

    private String fetchJornada(HttpClient client, FfmConfig config, int round, boolean polite) throws Exception {
        String url = baseUrl + "/nfg/NPcd/NFG_CmpJornada"
                + "?cod_primaria=" + urlEncode(codPrimaria)
                + "&CodCompeticion=" + urlEncode(config.competicion())
                + "&CodGrupo=" + urlEncode(config.grupo())
                + "&CodTemporada=" + urlEncode(config.temporada())
                + "&CodJornada=" + round
                + "&cod_agrupacion=" + urlEncode(codAgrupacion)
                + "&Sch_Tipo_Juego=" + urlEncode(tipoJuego);
        if (polite) {
            FfmPoliteGate.politePause();
        }
        HttpResponse<byte[]> response = client.send(
                HttpRequest.newBuilder(URI.create(url)).GET().timeout(Duration.ofSeconds(30)).build(),
                HttpResponse.BodyHandlers.ofByteArray());
        if (response.statusCode() == 403 || response.statusCode() == 429) {
            throw new IllegalStateException("La federación está limitando las peticiones desde nuestra IP (HTTP "
                    + response.statusCode() + "). Espera unos minutos y reintenta");
        }
        if (response.statusCode() != 200) {
            throw new IllegalStateException("La federacion devolvio HTTP " + response.statusCode());
        }
        String html = decode(response.body());
        if (html.length() > 2000 && html.substring(0, 2000).contains("<title>Novanet | Login")) {
            throw new IllegalStateException("Sesion caducada en la federacion");
        }
        return html;
    }

    public static String decode(byte[] bytes) {
        CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        try {
            return decoder.decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            return new String(bytes, java.nio.charset.Charset.forName("windows-1252"));
        }
    }

    public static List<Integer> roundRange(String html) {
        Matcher matcher = RE_ROUND_OPT.matcher(html);
        Set<Integer> rounds = new java.util.TreeSet<>();
        while (matcher.find()) {
            rounds.add(Integer.parseInt(matcher.group(1)));
        }
        return new ArrayList<>(rounds);
    }

    public static List<FfmMatch> parseJornada(String html, int jornada, String ourCode) {
        int loopIdx = html.indexOf("<!--loop de partidos");
        String tableHtml = loopIdx != -1 ? html.substring(0, loopIdx) : html;

        Map<String, String> names = new LinkedHashMap<>();
        Matcher teams = RE_TEAMS.matcher(tableHtml);
        while (teams.find()) {
            names.putIfAbsent(teams.group(1), teams.group(2).trim().replaceAll("\\s+", " "));
        }
        List<Object[]> dates = findAll(RE_DATES, tableHtml);
        List<Object[]> times = findAll(RE_TIMES, tableHtml);
        List<Object[]> campos = findAll(RE_CAMPO, tableHtml);
        List<Object[]> actas = findAll(RE_CODACTA, tableHtml);
        String fallback = null;
        Matcher roundOpt = RE_ROUND_OPT.matcher(tableHtml);
        while (roundOpt.find()) {
            if (Integer.parseInt(roundOpt.group(1)) == jornada) {
                fallback = roundOpt.group(2);
            }
        }

        if (tableHtml.contains("portlet-body body_fed")) {
            String[] parts = tableHtml.split("portlet-body\\s+body_fed");
            if (parts.length > 1) {
                List<FfmMatch> out = new ArrayList<>();
                for (int i = 1; i < parts.length; i++) {
                    String part = parts[i];
                    Matcher compM = RE_COMP.matcher(part);
                    if (!compM.find()) {
                        continue;
                    }
                    String e1 = compM.group(1);
                    String e2 = compM.group(2);

                    Matcher teamsM = RE_TEAMS.matcher(part);
                    Map<String, String> partNames = new LinkedHashMap<>();
                    while (teamsM.find()) {
                        partNames.putIfAbsent(teamsM.group(1), teamsM.group(2).trim().replaceAll("\\s+", " "));
                    }

                    Matcher dateM = RE_DATES.matcher(part);
                    String fecha = dateM.find() ? dateM.group(1).trim() : fallback;
                    Matcher timeM = RE_TIMES.matcher(part);
                    String hora = timeM.find() ? timeM.group(1).trim() : "00:00";
                    Matcher campoM = RE_CAMPO.matcher(part);
                    String venue = campoM.find() ? campoM.group(1).trim().replaceAll("\\s+", " ") : null;
                    Matcher actaM = RE_CODACTA.matcher(part);
                    String codacta = actaM.find() ? actaM.group(1).trim() : null;

                    Integer homeGoals = null;
                    Integer awayGoals = null;
                    Matcher scoreM = RE_RESULTADO_SPAN.matcher(part);
                    if (scoreM.find()) {
                        homeGoals = Integer.parseInt(scoreM.group(1));
                        awayGoals = Integer.parseInt(scoreM.group(2));
                    }

                    LocalDateTime date = null;
                    if (fecha != null) {
                        try {
                            date = LocalDateTime.parse(fecha + " " + hora, DATE_TIME_FORMAT);
                        } catch (Exception ignored) {
                            date = null;
                        }
                    }
                    boolean wePlay = ourCode.equals(e1) || ourCode.equals(e2);
                    Boolean weAreHome = wePlay ? ourCode.equals(e1) : null;
                    out.add(new FfmMatch(jornada, date, venue == null || venue.isBlank() ? null : venue.trim(),
                            e1, partNames.getOrDefault(e1, names.getOrDefault(e1, e1)),
                            e2, partNames.getOrDefault(e2, names.getOrDefault(e2, e2)),
                            homeGoals, awayGoals, wePlay, weAreHome, codacta));
                }
                if (!out.isEmpty()) {
                    return out;
                }
            }
        }

        List<Object[]> comps = new ArrayList<>();
        Set<String> seenPairs = new LinkedHashSet<>();
        Matcher comp = RE_COMP.matcher(tableHtml);
        while (comp.find()) {
            String key = comp.group(1) + "-" + comp.group(2);
            if (seenPairs.add(key)) {
                comps.add(new Object[]{comp.group(1), comp.group(2), comp.start()});
            }
        }

        List<FfmMatch> out = new ArrayList<>();
        for (int i = 0; i < comps.size(); i++) {
            String e1 = (String) comps.get(i)[0];
            String e2 = (String) comps.get(i)[1];
            int pos = (int) comps.get(i)[2];
            int lo = i > 0 ? (int) comps.get(i - 1)[2] : 0;
            int hi = i < comps.size() - 1 ? (int) comps.get(i + 1)[2] : tableHtml.length();
            String fecha = nearest(dates, pos, lo, hi);
            String hora = nearest(times, pos, lo, hi);
            String venue = nearest(campos, pos, lo, hi);
            String codacta = nearest(actas, pos, lo, hi);
            if (fecha == null) {
                fecha = fallback;
            }
            if (hora == null) {
                hora = "00:00";
            }
            Integer homeGoals = null;
            Integer awayGoals = null;
            int scoreHi = Math.min(pos + 200, hi);
            String scoreSeg = tableHtml.substring(lo, scoreHi);
            Matcher spanScore = RE_RESULTADO_SPAN.matcher(scoreSeg);
            if (spanScore.find()) {
                homeGoals = Integer.parseInt(spanScore.group(1));
                awayGoals = Integer.parseInt(spanScore.group(2));
            } else if (!scoreSeg.contains("resultado_")) {
                String seg = RE_SELECT.matcher(scoreSeg).replaceAll(" ");
                seg = RE_TAG.matcher(seg).replaceAll(" ");
                seg = RE_DATE.matcher(seg).replaceAll(" ");
                seg = RE_TIME.matcher(seg).replaceAll(" ");
                Matcher score = RE_SCORE.matcher(seg);
                if (score.find()) {
                    homeGoals = Integer.parseInt(score.group(1));
                    awayGoals = Integer.parseInt(score.group(2));
                }
            }
            LocalDateTime date = null;
            if (fecha != null) {
                try {
                    date = LocalDateTime.parse(fecha + " " + hora, DATE_TIME_FORMAT);
                } catch (Exception ignored) {
                    date = null;
                }
            }
            boolean wePlay = ourCode.equals(e1) || ourCode.equals(e2);
            Boolean weAreHome = wePlay ? ourCode.equals(e1) : null;
            out.add(new FfmMatch(jornada, date, venue == null || venue.isBlank() ? null : venue.trim(),
                    e1, names.getOrDefault(e1, e1), e2, names.getOrDefault(e2, e2),
                    homeGoals, awayGoals, wePlay, weAreHome, codacta));
        }
        return out;
    }

    private static List<Object[]> findAll(Pattern pattern, String html) {
        List<Object[]> out = new ArrayList<>();
        Matcher matcher = pattern.matcher(html);
        while (matcher.find()) {
            out.add(new Object[]{matcher.group(1).trim().replaceAll("\\s+", " "), matcher.start()});
        }
        return out;
    }

    private static String nearest(List<Object[]> items, int pos, int lo, int hi) {
        String best = null;
        int bestDist = Integer.MAX_VALUE;
        for (Object[] item : items) {
            int itemPos = (int) item[1];
            if (itemPos > lo && itemPos < hi) {
                int dist = Math.abs(itemPos - pos);
                if (dist < bestDist) {
                    bestDist = dist;
                    best = (String) item[0];
                }
            }
        }
        return best;
    }

    // ---------- Comparacion con la BD ----------

    public static String norm(String name) {
        if (name == null) {
            return "";
        }
        String decomposed = Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return decomposed.toUpperCase().replaceAll("[^A-Z0-9 ]", " ").replaceAll("\\s+", " ").trim();
    }

    public static String smartTitle(String name) {
        if (name == null || name.isEmpty() || !name.equals(name.toUpperCase())) {
            return name;
        }
        List<String> out = new ArrayList<>();
        String[] words = name.split("\\s+");
        for (int i = 0; i < words.length; i++) {
            String word = words[i];
            String core = word.replaceAll("^\\.+|\\.+$", "");
            if (UPPER_TOKENS.contains(core)) {
                out.add(word);
            } else if (i > 0 && LOWER_TOKENS.contains(word.toLowerCase())) {
                out.add(word.toLowerCase());
            } else if (word.isEmpty()) {
                out.add(word);
            } else {
                out.add(word.substring(0, 1).toUpperCase() + word.substring(1).toLowerCase());
            }
        }
        return String.join(" ", out);
    }

    private static boolean hasTime(LocalDateTime date) {
        return date != null && (date.getHour() != 0 || date.getMinute() != 0);
    }

    private static boolean sameDay(LocalDateTime a, LocalDateTime b) {
        return a != null && b != null && a.toLocalDate().equals(b.toLocalDate());
    }

    private Match findExisting(List<Match> existing, Long competitionId, FfmMatch parsed) {
        String rival = parsed.weAreHome() ? parsed.awayName() : parsed.homeName();
        String wanted = norm(rival);
        for (Match match : existing) {
            if (match.getJornada() != null && match.getJornada() == parsed.jornada()
                    && norm(match.getRival()).equals(wanted)) {
                return match;
            }
        }
        String wantDay = parsed.date() == null ? "" : parsed.date().toLocalDate().toString();
        for (Match match : existing) {
            if ((match.getJornada() == null || match.getJornada() == 0)
                    && norm(match.getRival()).equals(wanted)
                    && match.getDate() != null
                    && match.getDate().toLocalDate().toString().equals(wantDay)) {
                return match;
            }
        }
        return null;
    }

    private MatchRequestDTO toRequest(Competition competition, FfmMatch parsed, Match existing) {
        boolean home = Boolean.TRUE.equals(parsed.weAreHome());
        String rival = parsed.weAreHome() ? parsed.awayName() : parsed.homeName();
        Integer ourGoals = parsed.weAreHome() ? parsed.homeGoals() : parsed.awayGoals();
        Integer rivalGoals = parsed.weAreHome() ? parsed.awayGoals() : parsed.homeGoals();
        boolean finished = ourGoals != null && rivalGoals != null;

        LocalDateTime baseDate = existing == null ? null : existing.getDate();
        LocalDateTime newDate;
        if (hasTime(parsed.date())) {
            newDate = parsed.date();
        } else if (baseDate != null && sameDay(parsed.date(), baseDate)) {
            newDate = baseDate;
        } else if (existing == null) {
            newDate = parsed.date();
        } else if (parsed.date() != null && !sameDay(parsed.date(), baseDate)) {
            newDate = parsed.date();
        } else {
            newDate = baseDate;
        }
        String venue = parsed.venue() == null || parsed.venue().isBlank()
                ? (existing == null ? null : existing.getLocation())
                : parsed.venue();

        MatchRequestDTO dto = new MatchRequestDTO();
        dto.setRival(smartTitle(rival));
        dto.setHome(home);
        dto.setDate(newDate);
        dto.setLocation(venue);
        if (finished) {
            dto.setStatus(MatchStatus.FINISHED);
            dto.setOurGoals(ourGoals);
            dto.setRivalGoals(rivalGoals);
        } else if (existing == null) {
            dto.setStatus(MatchStatus.SCHEDULED);
            dto.setOurGoals(0);
            dto.setRivalGoals(0);
        } else {
            dto.setStatus(existing.getStatus());
            dto.setOurGoals(existing.getOurGoals());
            dto.setRivalGoals(existing.getRivalGoals());
        }
        dto.setJornada(parsed.jornada());
        dto.setCompetitionId(competition.getId());
        dto.setManual(false);
        return dto;
    }

    private List<FfmSyncActionDTO> computeActions(Competition competition, List<FfmMatch> ours, List<Match> existing) {
        List<FfmSyncActionDTO> actions = new ArrayList<>();
        for (FfmMatch parsed : ours) {
            String rival = parsed.weAreHome() ? parsed.awayName() : parsed.homeName();
            Match target = findExisting(existing, competition.getId(), parsed);
            MatchRequestDTO wanted = toRequest(competition, parsed, target);
            FfmSyncActionDTO action = new FfmSyncActionDTO();
            action.setJornada(parsed.jornada());
            action.setRival(smartTitle(rival));
            action.setHome(parsed.weAreHome());
            action.setDate(wanted.getDate() == null ? null : wanted.getDate().toString());
            action.setVenue(wanted.getLocation());
            action.setStatus(wanted.getStatus() == null ? null : wanted.getStatus().name());
            if (target != null && target.isManual()) {
                action.setAction("SKIP");
                action.setDetail("Partido manual (protegido contra sobreescritura)");
            } else if (parsed.date() == null) {
                action.setAction("SKIP");
                action.setDetail("Sin fecha en la federacion");
            } else if (target == null) {
                action.setAction("CREATED");
                action.setDetail("Nuevo partido");
            } else if (changed(target, wanted)) {
                action.setAction("UPDATED");
                action.setDetail(describeChanges(target, wanted));
            } else {
                action.setAction("UNCHANGED");
                action.setDetail("");
            }
            actions.add(action);
        }
        return actions;
    }

    private boolean changed(Match current, MatchRequestDTO wanted) {
        return !equalsNullable(current.getRival(), wanted.getRival())
                || current.isHome() != wanted.isHome()
                || !equalsNullable(current.getDate(), wanted.getDate())
                || !equalsNullable(current.getLocation(), wanted.getLocation())
                || current.getStatus() != wanted.getStatus()
                || !equalsNullable(current.getOurGoals(), wanted.getOurGoals())
                || !equalsNullable(current.getRivalGoals(), wanted.getRivalGoals())
                || !equalsNullable(current.getJornada(), wanted.getJornada());
    }

    private boolean equalsNullable(Object a, Object b) {
        return a == null ? b == null : a.equals(b);
    }

    private String describeChanges(Match current, MatchRequestDTO wanted) {
        List<String> parts = new ArrayList<>();
        if (!equalsNullable(current.getRival(), wanted.getRival())) {
            parts.add("rival");
        }
        if (current.isHome() != wanted.isHome()) {
            parts.add("local/visitante");
        }
        if (!equalsNullable(current.getDate(), wanted.getDate())) {
            parts.add("fecha/hora");
        }
        if (!equalsNullable(current.getLocation(), wanted.getLocation())) {
            parts.add("sede");
        }
        if (current.getStatus() != wanted.getStatus()) {
            parts.add("estado");
        }
        if (!equalsNullable(current.getOurGoals(), wanted.getOurGoals())
                || !equalsNullable(current.getRivalGoals(), wanted.getRivalGoals())) {
            parts.add("goles");
        }
        if (!equalsNullable(current.getJornada(), wanted.getJornada())) {
            parts.add("jornada");
        }
        return parts.isEmpty() ? "" : "Cambia: " + String.join(", ", parts);
    }

    private FfmSyncResultDTO resultOf(Competition competition, List<FfmMatch> ours,
                                      List<FfmSyncActionDTO> actions, Long runId) {
        FfmSyncResultDTO result = new FfmSyncResultDTO();
        result.setCompetitionId(competition.getId());
        result.setCompetitionName(competition.getName());
        result.setRoundsChecked((int) ours.stream().map(FfmMatch::jornada).distinct().count());
        result.setCreated((int) actions.stream().filter(a -> "CREATED".equals(a.getAction())).count());
        result.setUpdated((int) actions.stream().filter(a -> "UPDATED".equals(a.getAction())).count());
        result.setUnchanged((int) actions.stream().filter(a -> "UNCHANGED".equals(a.getAction())).count());
        result.setRestWeeks(new ArrayList<>());
        result.setActions(actions);
        result.setRunId(runId);
        return result;
    }

    private String urlEncode(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    private String truncate(String value, int max) {
        if (value == null || value.length() <= max) {
            return value;
        }
        return value.substring(0, max);
    }
}
