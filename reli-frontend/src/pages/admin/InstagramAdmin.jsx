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
  registerInstagramPreview,
  setInstagramEnabled,
  toPage,
} from '../../services/api';
import {
  STORY_TYPES,
  buildClasificacion,
  buildHoyJugamos,
  buildPrepartido,
  buildQuinteto,
  buildResultado,
  pickLastFinishedMatch,
  pickNextMatch,
} from '../../instagram/storyData';
import { downloadStory, drawStory, loadStoryFonts } from '../../instagram/storyRenderer';

function StoryCard({ story, meta, crest, fontsReady, onRegister, registering }) {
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
          <p className="text-[11px] font-bold uppercase tracking-widest text-muted-foreground">{meta?.hint}</p>
        </div>
        <Badge variant={story ? 'green' : 'slate'}>{story ? 'Lista' : 'Sin datos'}</Badge>
      </header>

      {story ? (
        <>
          <canvas
            ref={canvasRef}
            width={1080}
            height={1920}
            className="w-full h-auto block bg-re-rojo"
            aria-label={`Vista previa: ${story.title}`}
          />
          <div className="p-4 space-y-3 mt-auto">
            <p className="text-xs font-medium text-muted-foreground break-words">{story.title}</p>
            <div className="flex flex-wrap gap-2">
              <button
                type="button"
                onClick={() => downloadStory(canvasRef.current, `reli-${story.type.toLowerCase()}.png`)}
                className="px-4 py-2.5 rounded-xl bg-re-rojo text-white text-[11px] font-black uppercase tracking-widest hover:brightness-110 transition"
              >
                Descargar PNG
              </button>
              <button
                type="button"
                disabled={registering}
                onClick={() => onRegister(story)}
                className="px-4 py-2.5 rounded-xl border border-card-border text-[11px] font-black uppercase tracking-widest hover:bg-muted/10 transition disabled:opacity-50"
              >
                Registrar vista previa
              </button>
            </div>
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
  const [finishedMatchId, setFinishedMatchId] = useState('');
  const [competitionId, setCompetitionId] = useState('');
  const [quintetJornada, setQuintetJornada] = useState('');

  const [scorersStats, setScorersStats] = useState([]);
  const [tally, setTally] = useState(null);
  const [standings, setStandings] = useState([]);

  const [crest, setCrest] = useState(null);
  const [fontsReady, setFontsReady] = useState(false);

  const [status, setStatus] = useState(null);
  const [statusError, setStatusError] = useState('');
  const [registering, setRegistering] = useState(false);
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
        if (next) setNextMatchId(String(next.id));
        if (last) {
          setFinishedMatchId(String(last.id));
          if (last.jornada) setQuintetJornada(String(last.jornada));
        }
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
    () => matches.filter((match) => match.status === 'FINISHED' && match.ourGoals != null),
    [matches],
  );
  const nextMatch = matches.find((match) => String(match.id) === nextMatchId) ?? null;
  const finishedMatch = matches.find((match) => String(match.id) === finishedMatchId) ?? null;

  useEffect(() => {
    if (!finishedMatchId) { setScorersStats([]); return; }
    getMatchDetail(finishedMatchId)
      .then((detail) => setScorersStats(detail?.stats ?? []))
      .catch(() => setScorersStats([]));
  }, [finishedMatchId]);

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

  const stories = useMemo(() => {
    const resultado = finishedMatch ? buildResultado(finishedMatch, scorersStats) : null;
    return [
      nextMatch ? buildPrepartido(nextMatch) : null,
      nextMatch ? buildHoyJugamos(nextMatch) : null,
      resultado?.type === 'VICTORIA' ? resultado : null,
      resultado?.type === 'DERROTA_EMPATE' ? resultado : null,
      buildQuinteto({
        seasonId: currentSeason?.id,
        jornada: quintetJornada ? Number(quintetJornada) : null,
        tally,
        players,
      }),
      buildClasificacion({
        competitionId: competitionId ? Number(competitionId) : null,
        jornada: finishedMatch?.jornada ?? null,
        standings,
        nextMatch,
      }),
    ];
  }, [nextMatch, finishedMatch, scorersStats, currentSeason?.id, quintetJornada, tally, players, competitionId, standings]);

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

  if (loading) return <LoadingState label="Cargando historias…" />;

  return (
    <div>
      <PageHeader
        title="Instagram"
        subtitle="Fase 1 en modo prueba: las seis historias de la plantilla B generadas con datos reales de la web. Nada se publica todavía; la automatización junto al scraping llega en las siguientes fases."
      />

      {error && (
        <div className="mb-6 rounded-2xl border border-re-rojo/40 bg-re-rojo/10 px-4 py-3 text-sm font-bold">{error}</div>
      )}

      <section className="mb-8 rounded-2xl border border-card-border bg-card-bg p-5 flex flex-col md:flex-row md:items-center gap-4 justify-between">
        <div>
          <h2 className="font-black uppercase tracking-tight">Automatización</h2>
          <p className="text-sm text-muted-foreground font-medium mt-1 max-w-xl">
            Interruptor general, apagado por defecto. Aunque lo enciendas, en esta fase
            no se publica ni se programa nada: solo queda guardada tu elección.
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
          {status?.enabled ? 'Activada (sin publicar aún)' : 'Desactivada'}
        </button>
      </section>

      <section className="mb-8 grid gap-4 md:grid-cols-2 xl:grid-cols-4">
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
          <span className="text-[11px] font-black uppercase tracking-widest text-muted-foreground">Último resultado</span>
          <select
            value={finishedMatchId}
            onChange={(event) => setFinishedMatchId(event.target.value)}
            className="mt-2 w-full rounded-xl border border-card-border px-3 py-2.5 font-bold text-sm"
          >
            <option value="">Sin resultado</option>
            {finishedMatches.map((match) => (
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
      </section>

      <section className="grid gap-6 sm:grid-cols-2 xl:grid-cols-3">
        {stories.map((story, index) => (
          <StoryCard
            key={STORY_TYPES[index].id}
            story={story}
            meta={STORY_TYPES[index]}
            crest={crest}
            fontsReady={fontsReady}
            onRegister={handleRegister}
            registering={registering}
          />
        ))}
      </section>

      <section className="mt-10">
        <h2 className="font-black uppercase tracking-tight text-lg mb-4">Registro de publicaciones</h2>
        {status?.publications?.length ? (
          <ul className="divide-y divide-card-border rounded-2xl border border-card-border bg-card-bg overflow-hidden">
            {status.publications.map((publication) => (
              <li key={publication.id} className="px-4 py-3 flex flex-wrap items-center gap-3 justify-between">
                <span className="font-bold text-sm">{publication.title || publication.dedupeKey}</span>
                <span className="flex items-center gap-2">
                  <Badge variant="slate">{publication.type}</Badge>
                  <Badge variant={publication.status === 'PUBLISHED' ? 'green' : 'yellow'}>
                    {publication.status}
                  </Badge>
                </span>
              </li>
            ))}
          </ul>
        ) : (
          <EmptyState
            title="Sin registros todavía"
            message="Cuando registres una vista previa aparecerá aquí. En las siguientes fases este registro evitará publicar dos veces la misma historia."
          />
        )}
      </section>
    </div>
  );
}
