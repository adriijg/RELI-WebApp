/**
 * Datos normalizados para las historias de Instagram (plantilla B brutalista).
 *
 * Funciones puras: convierten lo que ya expone el backend (partidos,
 * detalle con estadísticas, tally del quinteto y clasificación) en el
 * objeto que pinta storyRenderer.js. Sin datos inventados: si falta algo
 * imprescindible, el builder devuelve null y la historia no se genera
 * (seguro de «si faltan datos, no publica» de la hoja de ruta).
 */

export const STORY_TYPES = [
  { id: 'PREPARTIDO', label: 'Prepartido', hint: '24 h antes' },
  { id: 'HOY_JUGAMOS', label: 'Hoy jugamos', hint: '2 h antes' },
  { id: 'VICTORIA', label: 'Victoria', hint: 'Pospartido' },
  { id: 'DERROTA_EMPATE', label: 'Derrota / empate', hint: 'Pospartido' },
  { id: 'QUINTETO', label: 'Quinteto ideal', hint: 'Votos de la afición' },
  { id: 'CLASIFICACION', label: 'Clasificación', hint: 'Tras la jornada' },
];

const DAY_SHORT = ['DOM', 'LUN', 'MAR', 'MIÉ', 'JUE', 'VIE', 'SÁB'];
const MONTH_SHORT = ['ENE', 'FEB', 'MAR', 'ABR', 'MAY', 'JUN', 'JUL', 'AGO', 'SEP', 'OCT', 'NOV', 'DIC'];
const DAY_LONG = ['domingo', 'lunes', 'martes', 'miércoles', 'jueves', 'viernes', 'sábado'];

export function parseMatchDate(value) {
  if (!value) return null;
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? null : date;
}

export function formatTime(date) {
  return `${String(date.getHours()).padStart(2, '0')}:${String(date.getMinutes()).padStart(2, '0')}`;
}

export function formatDayMonth(date) {
  return `${DAY_SHORT[date.getDay()]} ${date.getDate()} ${MONTH_SHORT[date.getMonth()]}`;
}

function matchBase(match) {
  if (!match?.rival) return null;
  const date = parseMatchDate(match.date);
  return {
    matchId: match.id ?? null,
    rival: match.rival,
    home: Boolean(match.home),
    jornada: match.jornada ?? null,
    location: match.location || null,
    date,
    time: date ? formatTime(date) : null,
    dayMonth: date ? formatDayMonth(date) : null,
    dayLong: date ? DAY_LONG[date.getDay()] : null,
  };
}

/** Prepartido: necesita rival y fecha; sin fecha no hay historia. */
export function buildPrepartido(match) {
  const base = matchBase(match);
  if (!base?.date) return null;
  return {
    type: 'PREPARTIDO',
    dedupeKey: `PREPARTIDO:match:${base.matchId}`,
    title: `Prepartido vs ${base.rival}${base.jornada ? ` (J${base.jornada})` : ''}`,
    ...base,
  };
}

/** Hoy jugamos: igual que prepartido, con cuenta atrás en horas si se conoce. */
export function buildHoyJugamos(match, now = new Date()) {
  const base = matchBase(match);
  if (!base?.date) return null;
  const hours = Math.round((base.date.getTime() - now.getTime()) / 3_600_000);
  return {
    type: 'HOY_JUGAMOS',
    dedupeKey: `HOY_JUGAMOS:match:${base.matchId}`,
    title: `Hoy jugamos vs ${base.rival}${base.jornada ? ` (J${base.jornada})` : ''}`,
    hoursToGo: hours > 0 ? hours : null,
    ...base,
  };
}

/** Goleadores desde las estadísticas del detalle del partido. */
export function scorersFromStats(stats = []) {
  return stats
    .filter((stat) => (stat.goals ?? 0) > 0)
    .map((stat) => ({
      name: stat.playerName || 'Jugador',
      goals: stat.goals,
      mvp: Boolean(stat.mvp),
    }))
    .sort((a, b) => b.goals - a.goals || a.name.localeCompare(b.name));
}

/**
 * Pospartido: victoria o derrota/empate según el marcador real.
 * Sin marcador no hay historia.
 */
export function buildResultado(match, stats = []) {
  const base = matchBase(match);
  if (!base || match.ourGoals == null || match.rivalGoals == null) return null;
  const outcome = match.ourGoals > match.rivalGoals
    ? 'win'
    : match.ourGoals < match.rivalGoals
      ? 'loss'
      : 'draw';
  const type = outcome === 'win' ? 'VICTORIA' : 'DERROTA_EMPATE';
  return {
    type,
    outcome,
    dedupeKey: `${type}:match:${base.matchId}`,
    title: `${outcome === 'win' ? 'Victoria' : outcome === 'draw' ? 'Empate' : 'Derrota'} `
      + `${match.ourGoals}-${match.rivalGoals} vs ${base.rival}`,
    ourGoals: match.ourGoals,
    rivalGoals: match.rivalGoals,
    scorers: scorersFromStats(stats),
    ...base,
  };
}

const POSITION_LABELS = {
  PORTERO: 'Portero',
  CIERRE: 'Cierre',
  ALA: 'Ala',
  PIVOT: 'Pívot',
  PÍVOT: 'Pívot',
};

/**
 * Quinteto ideal desde el tally de votos. El MVP es el más votado;
 * dorsal y foto salen de la plantilla de jugadores si están.
 */
export function buildQuinteto({ seasonId, jornada, tally, players = [] }) {
  const quintet = tally?.quintet ?? [];
  if (!seasonId || !jornada || quintet.length === 0) return null;
  const byId = new Map(players.map((player) => [String(player.id), player]));
  const rows = quintet.slice(0, 5).map((rank) => {
    const player = byId.get(String(rank.playerId));
    return {
      name: rank.nickname || rank.name || player?.nickname || player?.name || 'Jugador',
      position: POSITION_LABELS[rank.position] || rank.position || player?.position || '',
      votes: rank.votes ?? 0,
      jerseyNumber: player?.jerseyNumber ?? null,
      photoUrl: player?.photoUrl || null,
    };
  });
  const mvpIndex = rows.reduce(
    (best, row, index) => (row.votes > rows[best].votes ? index : best),
    0,
  );
  return {
    type: 'QUINTETO',
    dedupeKey: `QUINTETO:season:${seasonId}:jornada:${jornada}`,
    title: `Quinteto ideal (J${jornada})`,
    seasonId,
    jornada,
    totalVotes: tally.totalVotes ?? 0,
    players: rows.map((row, index) => ({ ...row, mvp: index === mvpIndex })),
  };
}

/**
 * Clasificación: ventana de 6 filas alrededor de Real Lisiados
 * (o las 6 primeras si no aparece), más la próxima jornada si se conoce.
 */
export function buildClasificacion({ competitionId, jornada, standings = [], nextMatch = null }) {
  if (!competitionId || standings.length === 0) return null;
  const rows = standings.map((row, index) => ({
    position: index + 1,
    teamName: row.teamName,
    points: row.points,
    isUs: Boolean(row.isUs),
  }));
  const ourIndex = rows.findIndex((row) => row.isUs);
  let start = 0;
  if (ourIndex >= 6) start = Math.min(ourIndex - 2, rows.length - 6);
  const windowRows = rows.slice(start, start + 6);
  const next = nextMatch ? matchBase(nextMatch) : null;
  return {
    type: 'CLASIFICACION',
    dedupeKey: `CLASIFICACION:competition:${competitionId}:jornada:${jornada ?? 'actual'}`,
    title: `Clasificación${jornada ? ` tras la J${jornada}` : ''}`,
    competitionId,
    jornada: jornada ?? null,
    rows: windowRows,
    nextMatch: next?.date
      ? {
          rival: next.rival,
          home: next.home,
          jornada: next.jornada,
          dayMonth: next.dayMonth,
          time: next.time,
        }
      : null,
  };
}

/** Próximo partido programado con fecha (para prepartido/hoy). */
export function pickNextMatch(matches = [], now = new Date()) {
  return matches
    .filter((match) => match.status === 'SCHEDULED' && parseMatchDate(match.date))
    .filter((match) => parseMatchDate(match.date) >= now)
    .sort((a, b) => parseMatchDate(a.date) - parseMatchDate(b.date))[0] ?? null;
}

/** Último partido finalizado con marcador (para pospartido). */
export function pickLastFinishedMatch(matches = []) {
  return matches
    .filter((match) => match.status === 'FINISHED' && match.ourGoals != null && match.rivalGoals != null)
    .sort((a, b) => (parseMatchDate(b.date) ?? 0) - (parseMatchDate(a.date) ?? 0))[0] ?? null;
}
