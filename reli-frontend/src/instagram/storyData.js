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
  { id: 'NUEVO_HORARIO', label: 'Nuevo horario', hint: 'Al publicarse la hora' },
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

/** Nuevo horario: día, hora y pabellón del próximo partido. Sin fecha
 *  con hora real y sin pabellón no hay historia. La clave incluye fecha
 *  y pabellón: si el horario cambia, es una historia nueva. */
export function buildNuevoHorario(match, { updated = false } = {}) {
  const base = matchBase(match);
  if (!base?.date || !base.location) return null;
  if (base.date.getHours() === 0 && base.date.getMinutes() === 0) return null;
  return {
    type: 'NUEVO_HORARIO',
    dedupeKey: `NUEVO_HORARIO:match:${base.matchId}:${match.date}|${base.location.trim()}`,
    title: `${updated ? 'Horario actualizado' : 'Nuevo horario'} vs ${base.rival}`
      + `${base.jornada ? ` (J${base.jornada})` : ''}`,
    scheduleUpdated: updated,
    ...base,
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

/** Tipo de resultado de un partido jugado: 'win' | 'loss' | 'draw' | null. */
export function resultOutcome(match) {
  if (!match || match.ourGoals == null || match.rivalGoals == null) return null;
  if (match.ourGoals > match.rivalGoals) return 'win';
  if (match.ourGoals < match.rivalGoals) return 'loss';
  return 'draw';
}

/**
 * Último partido finalizado de un tipo concreto, para que victoria y
 * derrota/empate tengan cada una su propio selector en el panel.
 * kind: 'win' (solo victorias) o 'notWin' (derrotas y empates).
 */
export function pickLastResultMatch(matches = [], kind) {
  return matches
    .filter((match) => match.status === 'FINISHED' && resultOutcome(match) != null)
    .filter((match) => (kind === 'win'
      ? resultOutcome(match) === 'win'
      : resultOutcome(match) !== 'win'))
    .sort((a, b) => (parseMatchDate(b.date) ?? 0) - (parseMatchDate(a.date) ?? 0))[0] ?? null;
}

const EXAMPLE_MATCH = {
  id: null,
  rival: 'Rival de ejemplo',
  home: true,
  date: '2027-01-11T17:10:00',
  location: 'Pabellón de ejemplo',
  status: 'SCHEDULED',
  jornada: 12,
};

/**
 * Vista previa de ejemplo de una plantilla, para que las seis tarjetas se
 * puedan ver y descargar siempre en modo prueba aunque aún no exista un
 * caso real de ese tipo (p. ej. ninguna derrota/empate en la base de datos).
 *
 * El ejemplo va marcado (isExample, publishable=false, título y clave con
 * EJEMPLO y sello «EJEMPLO» pintado en la propia imagen): es solo para ver
 * la plantilla, nunca se registra ni se publica. La regla «si faltan datos,
 * no publica» sigue intacta para las historias reales.
 *
 * Para pospartido se reutiliza el partido dado invirtiendo el marcador si
 * hace falta, para que la plantilla enseñada sea la pedida.
 */
export function buildEjemplo(type, { match = null, stats = [] } = {}) {
  let story = null;
  if (type === 'NUEVO_HORARIO' || type === 'PREPARTIDO' || type === 'HOY_JUGAMOS') {
    const source = match?.rival && parseMatchDate(match.date) ? match : EXAMPLE_MATCH;
    story = type === 'NUEVO_HORARIO'
      ? buildNuevoHorario({ ...source, location: source.location || EXAMPLE_MATCH.location })
      : type === 'PREPARTIDO'
        ? buildPrepartido(source)
        : buildHoyJugamos(source, new Date(parseMatchDate(source.date).getTime() - 2 * 3_600_000));
  } else if (type === 'VICTORIA' || type === 'DERROTA_EMPATE') {
    const base = match?.rival ? match : { ...EXAMPLE_MATCH, status: 'FINISHED' };
    const our = base.ourGoals ?? 3;
    const rival = base.rivalGoals ?? 1;
    const wantsWin = type === 'VICTORIA';
    const alreadyFits = wantsWin ? our > rival : our <= rival;
    const exampleMatch = alreadyFits
      ? { ...base, ourGoals: our, rivalGoals: rival }
      : { ...base, ourGoals: rival, rivalGoals: our === rival ? rival + 1 : our };
    story = buildResultado(exampleMatch, alreadyFits ? stats : []);
  } else if (type === 'QUINTETO') {
    story = {
      type: 'QUINTETO',
      seasonId: null,
      jornada: 12,
      totalVotes: 40,
      players: [
        { name: 'Jugador ejemplo 1', position: 'Portero', votes: 12, jerseyNumber: 1, photoUrl: null, mvp: false },
        { name: 'Jugador ejemplo 2', position: 'Cierre', votes: 18, jerseyNumber: 4, photoUrl: null, mvp: true },
        { name: 'Jugador ejemplo 3', position: 'Ala', votes: 9, jerseyNumber: 7, photoUrl: null, mvp: false },
        { name: 'Jugador ejemplo 4', position: 'Ala', votes: 8, jerseyNumber: 9, photoUrl: null, mvp: false },
        { name: 'Jugador ejemplo 5', position: 'Pívot', votes: 7, jerseyNumber: 10, photoUrl: null, mvp: false },
      ],
    };
  } else if (type === 'CLASIFICACION') {
    story = {
      type: 'CLASIFICACION',
      competitionId: null,
      jornada: 12,
      rows: [
        { position: 1, teamName: 'Equipo ejemplo A', points: 30, isUs: false },
        { position: 2, teamName: 'Real Lisiados', points: 27, isUs: true },
        { position: 3, teamName: 'Equipo ejemplo B', points: 25, isUs: false },
        { position: 4, teamName: 'Equipo ejemplo C', points: 21, isUs: false },
        { position: 5, teamName: 'Equipo ejemplo D', points: 18, isUs: false },
        { position: 6, teamName: 'Equipo ejemplo E', points: 15, isUs: false },
      ],
      nextMatch: {
        rival: EXAMPLE_MATCH.rival,
        home: true,
        jornada: 13,
        dayMonth: formatDayMonth(parseMatchDate(EXAMPLE_MATCH.date)),
        time: formatTime(parseMatchDate(EXAMPLE_MATCH.date)),
      },
    };
  }
  if (!story) return null;
  return {
    ...story,
    matchId: null,
    isExample: true,
    publishable: false,
    dedupeKey: `EJEMPLO:${type}`,
    title: `Ejemplo · ${story.title ?? STORY_TYPES.find((item) => item.id === type)?.label ?? type}`,
  };
}
