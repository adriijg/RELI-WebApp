import { useCallback, useEffect, useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import PageHeader from '../../components/admin/PageHeader';
import Badge from '../../components/admin/Badge';
import LoadingState from '../../components/admin/LoadingState';
import {
  applyFfmSync,
  getCompetitions,
  getInstagramStatus,
  getMatches,
  toPage,
} from '../../services/api';
import { pickNextMatch } from '../../instagram/storyData';
import { formatDate, formatTime } from '../../utils/format';

// Inicio del panel (2.3.0): todo lo del domingo en una pantalla.
// Próximo partido, sincronizar con la federación, meter el resultado,
// estado de la automatización de Instagram y últimas historias.

function automationLabel(status) {
  if (!status) return { text: 'Sin datos', variant: 'slate' };
  if (!status.enabled) return { text: 'Apagada', variant: 'slate' };
  return status.dryRun
    ? { text: 'Encendida · modo prueba', variant: 'yellow' }
    : { text: 'Encendida · publica de verdad', variant: 'green' };
}

export default function Dashboard() {
  const [matches, setMatches] = useState([]);
  const [competition, setCompetition] = useState(null);
  const [instagram, setInstagram] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [syncing, setSyncing] = useState(false);
  const [syncMessage, setSyncMessage] = useState('');

  const load = useCallback(async () => {
    const [matchesData, competitionsData, instagramData] = await Promise.all([
      getMatches({ page: 0, size: 200, sortBy: 'date', direction: 'desc' }),
      getCompetitions({ size: 200 }).catch(() => []),
      getInstagramStatus().catch(() => null),
    ]);
    const competitionList = toPage(competitionsData).content;
    setMatches(toPage(matchesData).content);
    setCompetition(
      competitionList.find((item) => item.ffmCompeticion && item.ffmGrupo && item.ffmTemporada)
        || competitionList.find((item) => item.ffmCompeticion)
        || null,
    );
    setInstagram(instagramData);
  }, []);

  useEffect(() => {
    let cancelled = false;
    load()
      .catch((err) => { if (!cancelled) setError(err?.message || 'Error al cargar el inicio'); })
      .finally(() => { if (!cancelled) setLoading(false); });
    return () => { cancelled = true; };
  }, [load]);

  const nextMatch = useMemo(() => pickNextMatch(matches), [matches]);
  // Último partido ya jugado (o recién jugado sin resultado): el de
  // «Meter resultado». Si ya tiene marcador, se enseña para corregirlo.
  const lastPlayed = useMemo(() => {
    const now = new Date();
    return matches
      .filter((match) => match.date && new Date(match.date) <= now)
      .sort((a, b) => new Date(b.date) - new Date(a.date))[0] ?? null;
  }, [matches]);
  const lastHasScore = lastPlayed?.status === 'FINISHED'
    && lastPlayed.ourGoals != null && lastPlayed.rivalGoals != null;

  const handleSync = async () => {
    if (!competition) return;
    setSyncing(true);
    setSyncMessage('');
    setError('');
    try {
      const result = await applyFfmSync(competition.id);
      setSyncMessage(
        `Sincronizado con la federación: ${result?.created ?? 0} nuevos, `
        + `${result?.updated ?? 0} cambios, ${result?.unchanged ?? 0} igual.`,
      );
      await load();
    } catch (err) {
      setError(err?.message || 'No se pudo sincronizar con la federación');
    } finally {
      setSyncing(false);
    }
  };

  if (loading) return <LoadingState label="Cargando inicio…" />;

  const automation = automationLabel(instagram);
  const publications = instagram?.publications?.slice(0, 5) ?? [];

  return (
    <div>
      <PageHeader
        title="Inicio"
        subtitle="Lo de cada semana a un toque: sincronizar, meter el resultado y vigilar Instagram."
      />

      {error && (
        <div className="mb-6 rounded-2xl border border-re-rojo/40 bg-re-rojo/10 px-4 py-3 text-sm font-bold">{error}</div>
      )}
      {syncMessage && (
        <div className="mb-6 rounded-2xl border border-emerald-500/40 bg-emerald-500/10 px-4 py-3 text-sm font-bold">{syncMessage}</div>
      )}

      <div className="grid gap-4 lg:grid-cols-2">
        <section className="card-depth rounded-3xl p-5 sm:p-6">
          <p className="text-[11px] font-black uppercase tracking-widest text-re-dorado">Próximo partido</p>
          {nextMatch ? (
            <>
              <h2 className="mt-2 text-2xl font-black uppercase tracking-tight">
                {nextMatch.home ? 'Real Lisiados' : nextMatch.rival}
                <span className="text-re-rojo"> vs </span>
                {nextMatch.home ? nextMatch.rival : 'Real Lisiados'}
              </h2>
              <p className="mt-2 text-sm font-bold text-muted-foreground">
                {nextMatch.jornada ? `Jornada ${nextMatch.jornada} · ` : ''}
                {formatDate(nextMatch.date)}
                {formatTime(nextMatch.date) ? ` · ${formatTime(nextMatch.date)}` : ''}
                {nextMatch.location ? ` · ${nextMatch.location}` : ' · Pabellón por confirmar'}
              </p>
            </>
          ) : (
            <p className="mt-2 text-sm font-bold text-muted-foreground">
              No hay próximo partido con fecha. Cuando la federación publique el horario aparecerá aquí.
            </p>
          )}
          <div className="mt-5 flex flex-wrap gap-3">
            <button
              type="button"
              onClick={handleSync}
              disabled={!competition || syncing}
              className="flex-1 min-w-[220px] rounded-2xl bg-re-rojo px-6 py-4 text-sm font-black uppercase tracking-widest text-white shadow-lg shadow-re-rojo/20 transition hover:bg-re-rojo/90 disabled:opacity-40"
            >
              {syncing ? 'Sincronizando…' : '⟳ Sincronizar con la federación'}
            </button>
            <Link
              to="/admin/mas/configuracion/sincronizacion"
              className="rounded-2xl border border-card-border px-5 py-4 text-[11px] font-black uppercase tracking-widest hover:bg-muted/10 transition"
            >
              Vista previa e historial
            </Link>
          </div>
          {!competition && (
            <p className="mt-3 text-xs font-bold text-orange-500">
              Ninguna competición tiene configurados los identificadores FFM.
              Ponlos en Más → Configuración → Temporada y liga.
            </p>
          )}
        </section>

        <section className="card-depth rounded-3xl p-5 sm:p-6">
          <p className="text-[11px] font-black uppercase tracking-widest text-re-dorado">Último partido</p>
          {lastPlayed ? (
            <>
              <h2 className="mt-2 text-2xl font-black uppercase tracking-tight">
                vs {lastPlayed.rival}
                {lastHasScore && (
                  <span className="text-re-rojo"> · {lastPlayed.ourGoals}-{lastPlayed.rivalGoals}</span>
                )}
              </h2>
              <p className="mt-2 text-sm font-bold text-muted-foreground">
                {lastPlayed.jornada ? `Jornada ${lastPlayed.jornada} · ` : ''}
                {formatDate(lastPlayed.date)}
                {lastHasScore ? ' · Resultado guardado' : ' · Sin resultado todavía'}
              </p>
              <Link
                to={`/admin/partido?edit=${lastPlayed.id}`}
                className="mt-5 block rounded-2xl bg-re-rojo px-6 py-4 text-center text-sm font-black uppercase tracking-widest text-white shadow-lg shadow-re-rojo/20 transition hover:bg-re-rojo/90"
              >
                {lastHasScore ? 'Corregir resultado' : 'Meter resultado'}
              </Link>
              <p className="mt-3 text-xs font-bold text-muted-foreground">
                Si metes el resultado a mano, la historia automática de resultado no se
                sube: la publicas tú desde Instagram cuando quieras.
              </p>
            </>
          ) : (
            <p className="mt-2 text-sm font-bold text-muted-foreground">Todavía no hay partidos jugados.</p>
          )}
        </section>

        <section className="card-depth rounded-3xl p-5 sm:p-6 lg:col-span-2">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div>
              <p className="text-[11px] font-black uppercase tracking-widest text-re-dorado">Instagram</p>
              <h2 className="mt-1 text-xl font-black uppercase tracking-tight">Automatización de historias</h2>
            </div>
            <Badge variant={automation.variant}>{automation.text}</Badge>
          </div>

          {publications.length > 0 ? (
            <ul className="mt-4 divide-y divide-card-border">
              {publications.map((publication) => (
                <li key={publication.id} className="flex flex-wrap items-center justify-between gap-2 py-2.5">
                  <span className="text-sm font-bold">{publication.title || publication.dedupeKey}</span>
                  <Badge variant={publication.status === 'PUBLISHED' ? 'green' : publication.status === 'FAILED' ? 'red' : 'yellow'}>
                    {publication.status}
                  </Badge>
                </li>
              ))}
            </ul>
          ) : (
            <p className="mt-4 text-sm font-bold text-muted-foreground">
              Todavía no hay historias registradas.
            </p>
          )}

          <Link
            to="/admin/instagram"
            className="mt-5 inline-block rounded-2xl border border-card-border px-5 py-3.5 text-[11px] font-black uppercase tracking-widest hover:bg-muted/10 transition"
          >
            Abrir Instagram →
          </Link>
        </section>
      </div>
    </div>
  );
}
