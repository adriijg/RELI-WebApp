import assert from 'node:assert/strict';
import { describe, it } from 'node:test';
import {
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
  scorersFromStats,
} from './storyData.js';

const nextMatch = {
  id: 42,
  rival: 'Cubrasl F.S.',
  home: true,
  date: '2027-01-11T17:10:00',
  location: 'Pabellón Nido',
  status: 'SCHEDULED',
  jornada: 12,
};

describe('buildPrepartido / buildHoyJugamos', () => {
  it('rellena rival, hora y clave de deduplicación', () => {
    const story = buildPrepartido(nextMatch);
    assert.equal(story.type, 'PREPARTIDO');
    assert.equal(story.dedupeKey, 'PREPARTIDO:match:42');
    assert.equal(story.time, '17:10');
    assert.equal(story.dayLong, 'lunes');
  });

  it('sin fecha no genera historia (si faltan datos, no publica)', () => {
    assert.equal(buildPrepartido({ ...nextMatch, date: null }), null);
    assert.equal(buildHoyJugamos({ ...nextMatch, rival: '' }), null);
  });

  it('hoy jugamos calcula las horas que faltan', () => {
    const story = buildHoyJugamos(nextMatch, new Date('2027-01-11T15:10:00'));
    assert.equal(story.hoursToGo, 2);
  });
});

describe('buildNuevoHorario', () => {
  it('rellena día, hora, pabellón y clave con fecha y pabellón', () => {
    const story = buildNuevoHorario(nextMatch);
    assert.equal(story.type, 'NUEVO_HORARIO');
    assert.equal(story.time, '17:10');
    assert.equal(story.location, 'Pabellón Nido');
    assert.equal(story.dedupeKey, 'NUEVO_HORARIO:match:42:2027-01-11T17:10:00|Pabellón Nido');
    assert.equal(story.scheduleUpdated, false);
  });

  it('si el horario cambia, la clave cambia y se marca actualizado', () => {
    const changed = buildNuevoHorario(
      { ...nextMatch, date: '2027-01-11T19:00:00' },
      { updated: true },
    );
    assert.notEqual(changed.dedupeKey, buildNuevoHorario(nextMatch).dedupeKey);
    assert.equal(changed.scheduleUpdated, true);
    assert.match(changed.title, /^Horario actualizado/);
  });

  it('sin hora real o sin pabellón no genera historia', () => {
    assert.equal(buildNuevoHorario({ ...nextMatch, date: '2027-01-11T00:00:00' }), null);
    assert.equal(buildNuevoHorario({ ...nextMatch, location: '' }), null);
    assert.equal(buildNuevoHorario({ ...nextMatch, date: null }), null);
  });
});

describe('buildResultado', () => {
  it('victoria con goleadores ordenados por goles', () => {
    const story = buildResultado(
      { ...nextMatch, status: 'FINISHED', ourGoals: 3, rivalGoals: 1 },
      [
        { playerName: 'Sara', goals: 1 },
        { playerName: 'Zipi JR', goals: 2 },
        { playerName: 'José', goals: 0 },
      ],
    );
    assert.equal(story.type, 'VICTORIA');
    assert.deepEqual(story.scorers.map((s) => s.name), ['Zipi JR', 'Sara']);
  });

  it('derrota y empate van a la plantilla sobria', () => {
    assert.equal(
      buildResultado({ ...nextMatch, ourGoals: 2, rivalGoals: 4 }).type,
      'DERROTA_EMPATE',
    );
    const draw = buildResultado({ ...nextMatch, ourGoals: 2, rivalGoals: 2 });
    assert.equal(draw.type, 'DERROTA_EMPATE');
    assert.equal(draw.outcome, 'draw');
  });

  it('sin marcador no genera historia', () => {
    assert.equal(buildResultado({ ...nextMatch, ourGoals: null, rivalGoals: null }), null);
  });
});

describe('scorersFromStats', () => {
  it('descarta a quien no marcó', () => {
    assert.deepEqual(scorersFromStats([{ playerName: 'José', goals: 0 }]), []);
  });
});

describe('buildQuinteto', () => {
  it('marca MVP al más votado y cruza dorsal/foto de la plantilla', () => {
    const story = buildQuinteto({
      seasonId: 3,
      jornada: 12,
      tally: {
        totalVotes: 40,
        quintet: [
          { playerId: 1, name: 'José', position: 'PORTERO', votes: 10 },
          { playerId: 2, name: 'Sara', nickname: 'Sara', position: 'ALA', votes: 18 },
        ],
      },
      players: [{ id: 2, jerseyNumber: 9, photoUrl: 'https://example.com/sara.png' }],
    });
    assert.equal(story.dedupeKey, 'QUINTETO:season:3:jornada:12');
    assert.equal(story.players[1].mvp, true);
    assert.equal(story.players[1].jerseyNumber, 9);
    assert.equal(story.players[0].position, 'Portero');
  });

  it('sin votos no genera historia', () => {
    assert.equal(buildQuinteto({ seasonId: 3, jornada: 12, tally: { quintet: [] } }), null);
  });
});

describe('buildClasificacion', () => {
  it('ventana de 6 alrededor de Real Lisiados si va abajo', () => {
    const standings = Array.from({ length: 10 }, (_, i) => ({
      teamName: i === 8 ? 'Real Lisiados' : `Equipo ${i + 1}`,
      points: 30 - i,
      isUs: i === 8,
    }));
    const story = buildClasificacion({ competitionId: 5, jornada: 12, standings });
    assert.equal(story.rows.length, 6);
    assert.ok(story.rows.some((row) => row.isUs && row.position === 9));
  });

  it('sin clasificación no genera historia', () => {
    assert.equal(buildClasificacion({ competitionId: 5, standings: [] }), null);
  });
});

describe('pickNextMatch / pickLastFinishedMatch', () => {
  it('elige el próximo programado y el último finalizado con marcador', () => {
    const matches = [
      { ...nextMatch, id: 1, date: '2027-01-18T12:30:00' },
      { ...nextMatch, id: 2, date: '2027-01-11T17:10:00' },
      { ...nextMatch, id: 3, status: 'FINISHED', date: '2027-01-04T17:10:00', ourGoals: 3, rivalGoals: 1 },
      { ...nextMatch, id: 4, status: 'FINISHED', date: '2026-12-20T17:10:00', ourGoals: 0, rivalGoals: 2 },
    ];
    assert.equal(pickNextMatch(matches, new Date('2027-01-10T00:00:00')).id, 2);
    assert.equal(pickLastFinishedMatch(matches).id, 3);
  });
});

describe('pickLastResultMatch', () => {
  const matches = [
    { ...nextMatch, id: 1, status: 'FINISHED', date: '2027-01-04T17:10:00', ourGoals: 3, rivalGoals: 1 },
    { ...nextMatch, id: 2, status: 'FINISHED', date: '2026-12-20T17:10:00', ourGoals: 0, rivalGoals: 2 },
    { ...nextMatch, id: 3, status: 'FINISHED', date: '2026-12-27T17:10:00', ourGoals: 2, rivalGoals: 2 },
  ];

  it('victoria y derrota/empate se eligen por separado', () => {
    assert.equal(pickLastResultMatch(matches, 'win').id, 1);
    assert.equal(pickLastResultMatch(matches, 'notWin').id, 3);
  });

  it('sin ningún caso de ese tipo devuelve null (toca ejemplo)', () => {
    assert.equal(pickLastResultMatch([matches[0]], 'notWin'), null);
  });
});

describe('buildEjemplo', () => {
  it('derrota/empate de ejemplo invirtiendo una victoria real, marcado y no publicable', () => {
    const story = buildEjemplo('DERROTA_EMPATE', {
      match: { ...nextMatch, status: 'FINISHED', ourGoals: 3, rivalGoals: 1 },
    });
    assert.equal(story.type, 'DERROTA_EMPATE');
    assert.equal(story.outcome, 'loss');
    assert.equal(story.ourGoals, 1);
    assert.equal(story.rivalGoals, 3);
    assert.equal(story.isExample, true);
    assert.equal(story.publishable, false);
    assert.equal(story.matchId, null);
    assert.equal(story.dedupeKey, 'EJEMPLO:DERROTA_EMPATE');
    assert.match(story.title, /^Ejemplo ·/);
  });

  it('las siete plantillas tienen ejemplo aunque no haya datos', () => {
    for (const type of ['NUEVO_HORARIO', 'PREPARTIDO', 'HOY_JUGAMOS', 'VICTORIA', 'DERROTA_EMPATE', 'QUINTETO', 'CLASIFICACION']) {
      const story = buildEjemplo(type);
      assert.equal(story.type, type);
      assert.equal(story.isExample, true);
      assert.equal(story.publishable, false);
    }
  });
});
