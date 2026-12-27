import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import PageHeader from '../../components/admin/PageHeader';
import Badge from '../../components/admin/Badge';
import EmptyState from '../../components/admin/EmptyState';
import LoadingState from '../../components/admin/LoadingState';
import crestUrl from '../../assets/reli-badge.png';
import { useSeasons } from '../../hooks/useSeasons';
import {
  getAllPlayers,
  getCompetitions,
  getInstagramStatus,
  getMatchDetail,
  getMatches,
  getQuintetTally,
  getStandings,
  dryRunInstagramStory,
  publishInstagramStory,
  registerInstagramPreview,
  setInstagramEnabled,
  toPage,
} from '../../services/api';
import {
  STORY_TYPES,
  buildClasificacion,
  buildHoyJugamos,
  buildNuevoHorario,
  buildPrepartido,
  buildQuinteto,
  buildEjemplo,
  buildResultado,
  pickLastFinishedMatch,
  pickLastResultMatch,
  pickNextMatch,
  resultOutcome,
} from '../../instagram/storyData';
import { downloadStory, drawStory, loadStoryFonts, storyToJpegBlob } from '../../instagram/storyRenderer';

function StoryCard({ story, meta, crest, fontsReady, onRegister, registering, onDryRun, dryRunning, dryRunResult, onPublish, publishing, publishResult }) {
  const canvasRef = useRef(null);

  useEffect(() => {
    if (story && canvasRef.current) {
      drawStory(canvasRef.current, story, crest);
    }
  }, [story, crest, fontsReady]);


  return (
    <article className="rounded-2xl border border-card-border bg-card-bg overflow-hidden flex flex-col">
      <header className="px-4 py-3 flex items-center justify-between gap-2 border-b border-card-border">
        <div>
          <h3 className="font-black uppercase tracking-tight text-sm">{meta?.label}</h3>
          <p className="hidden sm:block text-[11px] font-bold uppercase tracking-widest text-muted-foreground">{meta?.hint}</p>
        </div>
        <Badge variant={story?.isExample ? 'yellow' : 'green'}>
          {story?.isExample ? 'Ejemplo' : 'Lista'}
        </Badge>
      </header>

      {story ? (
        <>
          <div className="bg-black/40 px-3 py-2">
            <canvas
              ref={canvasRef}
              width={1080}
              height={1920}
              className="mx-auto block h-auto w-full max-w-[min(100%,30vh)] sm:max-w-[210px] rounded-lg bg-re-rojo shadow-lg"
              aria-label={`Vista previa: ${story.title}`}
            />
          </div>
          <div className="p-3 space-y-2 mt-auto">
            <p className="text-xs font-medium text-muted-foreground break-words">{story.title}</p>
            {story.isExample && (
              <p className="text-xs font-bold text-amber-600 dark:text-amber-400">
                Vista previa de ejemplo: aún no hay un caso real de este tipo.
                Solo sirve para ver la plantilla; no se registra ni se publica.
              </p>
            )}
            <div className="grid grid-cols-2 gap-2">
              <button
                type="button"
                onClick={() => downloadStory(canvasRef.current, `reli-${story.type.toLowerCase()}.png`)}
                className="px-2 py-2.5 rounded-xl bg-re-rojo text-white text-[11px] font-black uppercase tracking-widest hover:brightness-110 transition"
              >
                Descargar PNG
              </button>
              <button
                type="button"
                disabled={dryRunning || story.isExample}
                onClick={() => onDryRun(canvasRef.current, story)}
                className="px-2 py-2.5 rounded-xl bg-emerald-600 text-white text-[11px] font-black uppercase tracking-widest hover:brightness-110 transition disabled:opacity-50"
              >
                {dryRunning ? 'Probando…' : 'Probar publicación (dry-run)'}
              </button>
              <button
                type="button"
                disabled={publishing || dryRunning || story.isExample}
                onClick={() => onPublish(canvasRef.current, story)}
                className="px-2 py-2.5 rounded-xl bg-amber-500 text-black text-[11px] font-black uppercase tracking-widest hover:brightness-110 transition disabled:opacity-50"
              >
                {publishing ? 'Publicando…' : 'Publicar historia'}
              </button>
              <button
                type="button"
                disabled={registering || story.isExample}
                onClick={() => onRegister(story)}
                className="px-2 py-2.5 rounded-xl border border-card-border text-[10px] font-black uppercase tracking-widest hover:bg-muted/10 transition disabled:opacity-50"
              >
                Registrar vista previa
              </button>
            </div>
            {dryRunResult && (
              <div className={`rounded-xl border px-3 py-2 text-xs font-bold break-words ${
                dryRunResult.ok
                  ? 'border-emerald-500/40 bg-emerald-500/10'
                  : 'border-re-rojo/40 bg-re-rojo/10'
              }`}>
                <p>{dryRunResult.message}</p>
                {dryRunResult.containerStatus && (
                  <p className="mt-1">Contenedor en Meta: {dryRunResult.containerStatus}</p>
                )}
                {dryRunResult.imageUrl && (
                  <p className="mt-1">
                    Imagen en Supabase:{' '}
                    <a href={dryRunResult.imageUrl} target="_blank" rel="noreferrer" className="underline">
                      ver JPEG
                    </a>
                  </p>
                )}
                <p className="mt-1">No se ha publicado nada en Instagram.</p>
              </div>
            )}
            {publishResult && (
              <div className={`rounded-xl border px-3 py-2 text-xs font-bold break-words ${
                publishResult.ok
                  ? 'border-amber-500/50 bg-amber-500/10'
                  : 'border-re-rojo/40 bg-re-rojo/10'
              }`}>
                <p>{publishResult.message}</p>
                {publishResult.imageUrl && (
                  <p className="mt-1">
                    Imagen en Supabase:{' '}
                    <a href={publishResult.imageUrl} target="_blank" rel="noreferrer" className="underline">
                      ver JPEG
                    </a>
                  </p>
                )}
                {publishResult.ok && (
                  <p className="mt-1">Ya está en @reallisiados: visible durante 24 horas.</p>
                )}
              </div>
            )}
          </div>
        </>
      ) : (
        <div className="p-4 flex-1 flex items-center">
          <p className="text-sm text-muted-foreground font-medium">
            Faltan datos reales para generar esta historia. Si faltan datos, no se publica:
            así funcionará también la automatización.
          </p>
        </div>
      )}
    </article>
  );
}

export default function InstagramAdmin() {
  const { currentSeason } = useSeasons();
  const [matches, setMatches] = useState([]);
  const [competitions, setCompetitions] = useState([]);
  const [players, setPlayers] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const [nextMatchId, setNextMatchId] = useState('');
  const [winMatchId, setWinMatchId] = useState('');
  const [notWinMatchId, setNotWinMatchId] = useState('');
  const [competitionId, setCompetitionId] = useState('');
  const [quintetJornada, setQuintetJornada] = useState('');

  const [winScorersStats, setWinScorersStats] = useState([]);
  const [notWinScorersStats, setNotWinScorersStats] = useState([]);
  const [tally, setTally] = useState(null);
  const [standings, setStandings] = useState([]);

  const [crest, setCrest] = useState(null);
  const [fontsReady, setFontsReady] = useState(false);

  const [status, setStatus] = useState(null);
  const [statusError, setStatusError] = useState('');
  const [registering, setRegistering] = useState(false);
  const [dryRunningType, setDryRunningType] = useState('');
  const [dryRunResults, setDryRunResults] = useState({});
  const [publishingType, setPublishingType] = useState('');
  const [publishResults, setPublishResults] = useState({});
  // Confirmación antes de publicar: { canvas, story, force } o null.
  const [publishConfirm, setPublishConfirm] = useState(null);
  const [notice, setNotice] = useState('');

  useEffect(() => {
    loadStoryFonts().then(() => setFontsReady(true));
    const img = new Image();
    img.onload = () => setCrest(img);
    img.src = crestUrl;
  }, []);

  useEffect(() => {
    let cancelled = false;
    (async () => {
      try {
        const [matchesData, competitionsData, playersData] = await Promise.all([
          getMatches({ page: 0, size: 200, sortBy: 'date', direction: 'desc' }),
          getCompetitions({ size: 200 }),
          getAllPlayers().catch(() => []),
        ]);
        if (cancelled) return;
        const matchList = toPage(matchesData).content;
        const competitionList = toPage(competitionsData).content;
        setMatches(matchList);
        setCompetitions(competitionList);
        setPlayers(Array.isArray(playersData) ? playersData : toPage(playersData).content);

        const next = pickNextMatch(matchList);
        const last = pickLastFinishedMatch(matchList);
        const lastWin = pickLastResultMatch(matchList, 'win');
        const lastNotWin = pickLastResultMatch(matchList, 'notWin');
        if (next) setNextMatchId(String(next.id));
        if (lastWin) setWinMatchId(String(lastWin.id));
        if (lastNotWin) setNotWinMatchId(String(lastNotWin.id));
        if (last?.jornada) setQuintetJornada(String(last.jornada));
        const preferred = competitionList.find((competition) => competition.ffmCompeticion)
          || competitionList[0];
        if (preferred) setCompetitionId(String(preferred.id));
      } catch (err) {
        if (!cancelled) setError(err?.message || 'Error al cargar los datos');
      } finally {
        if (!cancelled) setLoading(false);
      }
    })();
    return () => { cancelled = true; };
  }, []);

  const loadStatus = useCallback(() => {
    getInstagramStatus()
      .then((data) => { setStatus(data); setStatusError(''); })
      .catch(() => {
        setStatus(null);
        setStatusError('El backend aún no tiene el registro de Instagram (llega con este mismo cambio).');
      });
  }, []);

  useEffect(loadStatus, [loadStatus]);

  const scheduledMatches = useMemo(
    () => matches.filter((match) => match.status === 'SCHEDULED' && match.date),
    [matches],
  );
  const finishedMatches = useMemo(
    () => matches.filter((match) => match.status === 'FINISHED' && resultOutcome(match) != null),
    [matches],
  );
  const winMatches = useMemo(
    () => finishedMatches.filter((match) => resultOutcome(match) === 'win'),
    [finishedMatches],
  );
  const notWinMatches = useMemo(
    () => finishedMatches.filter((match) => resultOutcome(match) !== 'win'),
    [finishedMatches],
  );
  const nextMatch = matches.find((match) => String(match.id) === nextMatchId) ?? null;
  const winMatch = matches.find((match) => String(match.id) === winMatchId) ?? null;
  const notWinMatch = matches.find((match) => String(match.id) === notWinMatchId) ?? null;
  const lastFinishedMatch = useMemo(() => pickLastFinishedMatch(matches), [matches]);

  useEffect(() => {
    if (!winMatchId) { setWinScorersStats([]); return; }
    getMatchDetail(winMatchId)
      .then((detail) => setWinScorersStats(detail?.stats ?? []))
      .catch(() => setWinScorersStats([]));
  }, [winMatchId]);

  useEffect(() => {
    if (!notWinMatchId) { setNotWinScorersStats([]); return; }
    getMatchDetail(notWinMatchId)
      .then((detail) => setNotWinScorersStats(detail?.stats ?? []))
      .catch(() => setNotWinScorersStats([]));
  }, [notWinMatchId]);

  useEffect(() => {
    if (!currentSeason?.id || !quintetJornada) { setTally(null); return; }
    getQuintetTally(currentSeason.id, Number(quintetJornada))
      .then(setTally)
      .catch(() => setTally(null));
  }, [currentSeason?.id, quintetJornada]);

  useEffect(() => {
    if (!competitionId) { setStandings([]); return; }
    getStandings(competitionId)
      .then((data) => setStandings(Array.isArray(data) ? data : []))
      .catch(() => setStandings([]));
  }, [competitionId]);

  // Las siete tarjetas siempre con vista previa: real si hay datos de ese
  // tipo y, si no, ejemplo marcado (nunca registrable ni publicable).
  const stories = useMemo(() => [
    (nextMatch ? buildNuevoHorario(nextMatch) : null) ?? buildEjemplo('NUEVO_HORARIO', { match: nextMatch }),
    (nextMatch ? buildPrepartido(nextMatch) : null) ?? buildEjemplo('PREPARTIDO', { match: nextMatch }),
    (nextMatch ? buildHoyJugamos(nextMatch) : null) ?? buildEjemplo('HOY_JUGAMOS', { match: nextMatch }),
    (winMatch ? buildResultado(winMatch, winScorersStats) : null)
      ?? buildEjemplo('VICTORIA', { match: lastFinishedMatch }),
    (notWinMatch ? buildResultado(notWinMatch, notWinScorersStats) : null)
      ?? buildEjemplo('DERROTA_EMPATE', { match: lastFinishedMatch }),
    buildQuinteto({
      seasonId: currentSeason?.id,
      jornada: quintetJornada ? Number(quintetJornada) : null,
      tally,
      players,
    }) ?? buildEjemplo('QUINTETO'),
    buildClasificacion({
      competitionId: competitionId ? Number(competitionId) : null,
      jornada: lastFinishedMatch?.jornada ?? null,
      standings,
      nextMatch,
    }) ?? buildEjemplo('CLASIFICACION'),
  ], [nextMatch, winMatch, notWinMatch, winScorersStats, notWinScorersStats,
    lastFinishedMatch, currentSeason?.id, quintetJornada, tally, players,
    competitionId, standings]);

  const handleToggle = async () => {
    if (!status) return;
    try {
      setStatus(await setInstagramEnabled(!status.enabled));
      setNotice('');
    } catch (err) {
      setNotice(err?.message || 'No se pudo cambiar el interruptor');
    }
  };

  const handleRegister = async (story) => {
    if (story.isExample) return; // un ejemplo nunca se registra ni se publica
    setRegistering(true);
    setNotice('');
    try {
      await registerInstagramPreview({
        type: story.type,
        dedupeKey: story.dedupeKey,
        matchId: story.matchId ?? null,
        seasonId: story.seasonId ?? currentSeason?.id ?? null,
        jornada: story.jornada ?? null,
        title: story.title,
      });
      setNotice(`Vista previa registrada: ${story.title}. No se ha publicado nada.`);
      loadStatus();
    } catch (err) {
      setNotice(err?.message || 'No se pudo registrar la vista previa');
    } finally {
      setRegistering(false);
    }
  };

  const handleDryRun = async (canvas, story) => {
    if (story.isExample) return; // un ejemplo nunca se registra ni se publica
    setDryRunningType(story.type);
    setDryRunResults((prev) => ({ ...prev, [story.type]: null }));
    try {
      const blob = await storyToJpegBlob(canvas, 0.92);
      const result = await dryRunInstagramStory({
        blob,
        type: story.type,
        title: story.title,
        matchId: story.matchId ?? null,
        seasonId: story.seasonId ?? currentSeason?.id ?? null,
        jornada: story.jornada ?? null,
      });
      setDryRunResults((prev) => ({
        ...prev,
        [story.type]: {
          ok: true,
          message: result.message || 'Prueba correcta: contenedor creado en Meta.',
          containerStatus: result.containerStatus,
          imageUrl: result.imageUrl,
        },
      }));
      loadStatus();
    } catch (err) {
      setDryRunResults((prev) => ({
        ...prev,
        [story.type]: { ok: false, message: err?.message || 'La prueba dry-run ha fallado' },
      }));
    } finally {
      setDryRunningType('');
    }
  };

  const handlePublishClick = (canvas, story) => {
    if (story.isExample) return; // un ejemplo nunca se registra ni se publica
    setPublishConfirm({ canvas, story, force: false });
  };

  const handlePublishConfirmed = async () => {
    if (!publishConfirm) return;
    const { canvas, story, force } = publishConfirm;
    setPublishConfirm(null);
    setPublishingType(story.type);
    setPublishResults((prev) => ({ ...prev, [story.type]: null }));
    try {
      const blob = await storyToJpegBlob(canvas, 0.92);
      const result = await publishInstagramStory({
        blob,
        type: story.type,
        title: story.title,
        matchId: story.matchId ?? null,
        seasonId: story.seasonId ?? currentSeason?.id ?? null,
        jornada: story.jornada ?? null,
        dedupeKey: story.dedupeKey ?? null,
        force,
      });
      setPublishResults((prev) => ({
        ...prev,
        [story.type]: {
          ok: true,
          message: result.message || 'Historia publicada en @reallisiados.',
          imageUrl: result.imageUrl,
        },
      }));
      loadStatus();
    } catch (err) {
      if (err?.status === 409 && !force) {
        // Ya publicada: segunda confirmación expresa para repetir.
        setPublishConfirm({ canvas, story, force: true });
      } else {
        setPublishResults((prev) => ({
          ...prev,
          [story.type]: { ok: false, message: err?.message || 'No se pudo publicar la historia' },
        }));
      }
    } finally {
      setPublishingType('');
    }
  };

  if (loading) return <LoadingState label="Cargando historias…" />;

  return (
    <div>
      <PageHeader
        title="Instagram"
        subtitle="Historias con datos reales, automatización y registro. Publicar pide confirmación."
      />

      {error && (
        <div className="mb-6 rounded-2xl border border-re-rojo/40 bg-re-rojo/10 px-4 py-3 text-sm font-bold">{error}</div>
      )}

      <section className="mb-4 rounded-2xl border border-card-border bg-card-bg p-4 flex flex-col md:flex-row md:items-center gap-3 justify-between">
        <div>
          <h2 className="font-black uppercase tracking-tight">Automatización</h2>
          <p className="text-sm text-muted-foreground font-medium mt-1 max-w-xl">
            {status?.enabled
              ? status?.dryRun
                ? 'Encendida en modo prueba: cuando el scraping traiga un horario o un resultado, y en previa, hoy jugamos, clasificación y quinteto, la historia se genera y queda registrada aquí, pero no se publica nada en Instagram.'
                : 'Encendida de verdad: las historias de nuevo horario, previa, hoy jugamos, resultado del scraping, clasificación y quinteto se publican solas en @reallisiados. Si metes un resultado a mano, esa no sale automática: la subes tú con el botón.'
              : 'Apagada: no se genera ni se publica nada solo. Al encenderla nace en modo prueba (se genera y se registra sin publicar) hasta desactivar el modo prueba en el servidor.'}
          </p>
          {statusError && <p className="text-sm font-bold text-re-rojo mt-2">{statusError}</p>}
          {notice && <p className="text-sm font-bold mt-2">{notice}</p>}
        </div>
        <button
          type="button"
          disabled={!status}
          onClick={handleToggle}
          aria-pressed={Boolean(status?.enabled)}
          className={`shrink-0 px-5 py-3 rounded-xl text-[11px] font-black uppercase tracking-widest transition disabled:opacity-50 ${
            status?.enabled
              ? 'bg-emerald-500 text-white'
              : 'border border-card-border hover:bg-muted/10'
          }`}
        >
          {status?.enabled
            ? (status?.dryRun ? 'Encendida · modo prueba' : 'Encendida · publica de verdad')
            : 'Apagada'}
        </button>
      </section>

      <details className="mb-4 rounded-2xl border border-card-border bg-card-bg px-4 py-3">
        <summary className="cursor-pointer text-[11px] font-black uppercase tracking-widest">
          Elegir partidos y jornada de las historias
        </summary>
        <div className="mt-4 grid gap-4 md:grid-cols-2 xl:grid-cols-5">
        <label className="block">
          <span className="text-[11px] font-black uppercase tracking-widest text-muted-foreground">Próximo partido</span>
          <select
            value={nextMatchId}
            onChange={(event) => setNextMatchId(event.target.value)}
            className="mt-2 w-full rounded-xl border border-card-border px-3 py-2.5 font-bold text-sm"
          >
            <option value="">Sin partido</option>
            {scheduledMatches.map((match) => (
              <option key={match.id} value={match.id}>
                {match.jornada ? `J${match.jornada} · ` : ''}vs {match.rival}
              </option>
            ))}
          </select>
        </label>
        <label className="block">
          <span className="text-[11px] font-black uppercase tracking-widest text-muted-foreground">Victoria</span>
          <select
            value={winMatchId}
            onChange={(event) => setWinMatchId(event.target.value)}
            className="mt-2 w-full rounded-xl border border-card-border px-3 py-2.5 font-bold text-sm"
          >
            <option value="">Sin caso (ejemplo)</option>
            {winMatches.map((match) => (
              <option key={match.id} value={match.id}>
                {match.jornada ? `J${match.jornada} · ` : ''}{match.ourGoals}-{match.rivalGoals} vs {match.rival}
              </option>
            ))}
          </select>
        </label>
        <label className="block">
          <span className="text-[11px] font-black uppercase tracking-widest text-muted-foreground">Derrota / empate</span>
          <select
            value={notWinMatchId}
            onChange={(event) => setNotWinMatchId(event.target.value)}
            className="mt-2 w-full rounded-xl border border-card-border px-3 py-2.5 font-bold text-sm"
          >
            <option value="">Sin caso (ejemplo)</option>
            {notWinMatches.map((match) => (
              <option key={match.id} value={match.id}>
                {match.jornada ? `J${match.jornada} · ` : ''}{match.ourGoals}-{match.rivalGoals} vs {match.rival}
              </option>
            ))}
          </select>
        </label>
        <label className="block">
          <span className="text-[11px] font-black uppercase tracking-widest text-muted-foreground">Competición</span>
          <select
            value={competitionId}
            onChange={(event) => setCompetitionId(event.target.value)}
            className="mt-2 w-full rounded-xl border border-card-border px-3 py-2.5 font-bold text-sm"
          >
            <option value="">Sin competición</option>
            {competitions.map((competition) => (
              <option key={competition.id} value={competition.id}>{competition.name}</option>
            ))}
          </select>
        </label>
        <label className="block">
          <span className="text-[11px] font-black uppercase tracking-widest text-muted-foreground">Jornada del quinteto</span>
          <input
            type="number"
            min="1"
            value={quintetJornada}
            onChange={(event) => setQuintetJornada(event.target.value)}
            className="mt-2 w-full rounded-xl border border-card-border px-3 py-2.5 font-bold text-sm bg-card-bg"
          />
        </label>
        </div>
      </details>

      <section className="grid grid-cols-2 gap-3 xl:grid-cols-4">
        {stories.map((story, index) => (
          <StoryCard
            key={STORY_TYPES[index].id}
            story={story}
            meta={STORY_TYPES[index]}
            crest={crest}
            fontsReady={fontsReady}
            onRegister={handleRegister}
            registering={registering}
            onDryRun={handleDryRun}
            dryRunning={dryRunningType === story?.type}
            dryRunResult={story ? dryRunResults[story.type] : null}
            onPublish={handlePublishClick}
            publishing={publishingType === story?.type}
            publishResult={story ? publishResults[story.type] : null}
          />
        ))}
      </section>

      <details className="mt-6 rounded-2xl border border-card-border bg-card-bg px-4 py-3">
        <summary className="cursor-pointer font-black uppercase tracking-tight">
          Registro de publicaciones{status?.publications?.length ? ` (${status.publications.length})` : ''}
        </summary>
        <div className="mt-4">
        {status?.publications?.length ? (
          <ul className="divide-y divide-card-border rounded-2xl border border-card-border bg-card-bg overflow-hidden">
            {status.publications.map((publication) => (
              <li key={publication.id} className="px-4 py-3 flex flex-wrap items-center gap-3 justify-between">
                <span className="font-bold text-sm">{publication.title || publication.dedupeKey}</span>
                <span className="flex items-center gap-2">
                  <Badge variant="slate">{publication.type}</Badge>
                  <Badge variant={publication.status === 'PUBLISHED' ? 'green' : publication.status === 'FAILED' ? 'red' : 'yellow'}>
                    {publication.status}
                  </Badge>
                </span>
              </li>
            ))}
          </ul>
        ) : (
          <EmptyState
            title="Sin registros todavía"
            message="Cuando registres una vista previa o publiques una historia aparecerá aquí. Este registro evita publicar dos veces la misma historia sin confirmarlo."
          />
        )}
        </div>
      </details>

      {publishConfirm && (
        <div
          className="fixed inset-0 z-50 flex items-end sm:items-center justify-center bg-black/70 p-4"
          role="dialog"
          aria-modal="true"
          aria-label="Confirmar publicación en Instagram"
        >
          <div className="w-full max-w-md rounded-2xl border border-card-border bg-card-bg p-5 shadow-2xl">
            <h2 className="font-black uppercase tracking-tight text-lg">
              {publishConfirm.force ? '¿Publicarla otra vez?' : 'Publicar historia'}
            </h2>
            <p className="mt-2 text-sm font-medium text-muted-foreground">
              {publishConfirm.force
                ? 'Esta historia ya se publicó en @reallisiados. Si confirmas, saldrá otra vez y estará visible 24 horas más.'
                : 'Se publicará ahora en @reallisiados y será visible 24 horas.'}
            </p>
            <p className="mt-3 text-sm font-bold break-words">{publishConfirm.story.title}</p>
            <div className="mt-5 flex flex-wrap gap-2 justify-end">
              <button
                type="button"
                onClick={() => setPublishConfirm(null)}
                className="px-4 py-2.5 rounded-xl border border-card-border text-[11px] font-black uppercase tracking-widest hover:bg-muted/10 transition"
              >
                Cancelar
              </button>
              <button
                type="button"
                onClick={handlePublishConfirmed}
                className="px-4 py-2.5 rounded-xl bg-amber-500 text-black text-[11px] font-black uppercase tracking-widest hover:brightness-110 transition"
              >
                {publishConfirm.force ? 'Sí, publicar otra vez' : 'Publicar ahora'}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
