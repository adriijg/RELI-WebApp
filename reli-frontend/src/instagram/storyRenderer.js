/**
 * Motor de render de historias 1080x1920 (plantilla B «cartel brutalista»).
 *
 * Dibuja en un <canvas> la misma familia aprobada en el mockup
 * (docs/instagram-automatizado.md): bloques rojo/negro con dorado,
 * tipografía condensada enorme y cortes diagonales. Sin IA y sin coste:
 * los textos salen de los datos reales que prepara storyData.js.
 */

export const STORY_WIDTH = 1080;
export const STORY_HEIGHT = 1920;

const RED = '#E4002B';
const BLACK = '#0D0D0D';
const GOLD = '#FFC72C';
const WHITE = '#FFFFFF';
const GREY = '#9A9A9A';

const ANTON = 'Anton, "Arial Narrow", sans-serif';
const NARROW = '"Archivo Narrow", "Arial Narrow", sans-serif';

let fontsPromise = null;

/** Carga Anton y Archivo Narrow incrustadas en el bundle, una sola vez. */
export function loadStoryFonts() {
  if (!fontsPromise) {
    fontsPromise = (async () => {
      try {
        const { ANTON_TTF_BASE64, ARCHIVO_NARROW_TTF_BASE64 } = await import('./storyFonts.js');
        const anton = new FontFace('Anton', `url(data:font/ttf;base64,${ANTON_TTF_BASE64})`);
        const archivo = new FontFace(
          'Archivo Narrow',
          `url(data:font/ttf;base64,${ARCHIVO_NARROW_TTF_BASE64})`,
          { weight: '600 700' },
        );
        await Promise.all([anton.load(), archivo.load()]);
        document.fonts.add(anton);
        document.fonts.add(archivo);
      } catch {
        // Si la fuente incrustada fallara, se pinta con la condensada del sistema.
      }
    })();
  }
  return fontsPromise;
}

function setFont(ctx, size, family = ANTON, weight = 400) {
  ctx.font = `${weight} ${size}px ${family}`;
}

/** Reduce el tamaño hasta que el texto cabe en maxWidth. Devuelve el tamaño usado. */
function fitSize(ctx, text, maxWidth, startSize, family = ANTON, weight = 400, minSize = 28) {
  let size = startSize;
  setFont(ctx, size, family, weight);
  while (size > minSize && ctx.measureText(text).width > maxWidth) {
    size -= 4;
    setFont(ctx, size, family, weight);
  }
  return size;
}

/** Parte un texto en líneas que caben en maxWidth (máx. maxLines). */
function wrapLines(ctx, text, maxWidth, maxLines = 3) {
  const words = String(text).split(/\s+/).filter(Boolean);
  const lines = [];
  let current = '';
  for (const word of words) {
    const candidate = current ? `${current} ${word}` : word;
    if (ctx.measureText(candidate).width <= maxWidth || !current) {
      current = candidate;
    } else {
      lines.push(current);
      current = word;
      if (lines.length === maxLines - 1) break;
    }
  }
  if (current && lines.length < maxLines) lines.push(current);
  return lines;
}

function drawBand(ctx, { kicker, titleLines, inverted = false }) {
  ctx.fillStyle = inverted ? RED : BLACK;
  ctx.beginPath();
  ctx.moveTo(0, 0);
  ctx.lineTo(STORY_WIDTH, 0);
  ctx.lineTo(STORY_WIDTH, 470);
  ctx.lineTo(0, 585);
  ctx.closePath();
  ctx.fill();

  ctx.fillStyle = inverted ? BLACK : GOLD;
  setFont(ctx, 34, NARROW, 700);
  ctx.textBaseline = 'alphabetic';
  drawTracked(ctx, kicker.toUpperCase(), 70, 252, 12);

  ctx.fillStyle = WHITE;
  titleLines.forEach((line, index) => {
    const size = fitSize(ctx, line.toUpperCase(), 940, 104);
    setFont(ctx, size);
    ctx.fillText(line.toUpperCase(), 70, 368 + index * 100);
  });
}

/** Texto con tracking manual (canvas no tiene letter-spacing fiable). */
function drawTracked(ctx, text, x, y, tracking) {
  let cursor = x;
  for (const char of text) {
    ctx.fillText(char, cursor, y);
    cursor += ctx.measureText(char).width + tracking;
  }
  return cursor - x - tracking;
}

function drawCrest(ctx, crest, { x = 730, y = 430, width = 290, desaturate = false } = {}) {
  if (!crest) return;
  const height = width * (crest.naturalHeight / crest.naturalWidth || 1);
  ctx.save();
  ctx.translate(x + width / 2, y + height / 2);
  ctx.rotate((4 * Math.PI) / 180);
  ctx.fillStyle = WHITE;
  ctx.strokeStyle = BLACK;
  ctx.lineWidth = 10;
  const pad = 24;
  ctx.fillRect(-width / 2 - pad, -height / 2 - pad, width + pad * 2, height + pad * 2);
  ctx.strokeRect(-width / 2 - pad, -height / 2 - pad, width + pad * 2, height + pad * 2);
  if (desaturate) ctx.filter = 'grayscale(0.55)';
  ctx.drawImage(crest, -width / 2, -height / 2, width, height);
  ctx.restore();
}

function drawTeamName(ctx, text, { x = 70, y, maxWidth = 940, startSize = 164, outline = false }) {
  const upper = text.toUpperCase();
  // Primero intenta en una línea; si no cabe, parte en dos y reduce.
  let size = fitSize(ctx, upper, maxWidth, startSize, ANTON, 400, 72);
  setFont(ctx, size);
  let lines = [upper];
  if (ctx.measureText(upper).width > maxWidth) {
    size = Math.min(startSize, 118);
    setFont(ctx, size);
    lines = wrapLines(ctx, upper, maxWidth, 2);
    const widest = Math.max(...lines.map((line) => ctx.measureText(line).width));
    if (widest > maxWidth) {
      size = fitSize(ctx, lines[0], maxWidth, size, ANTON, 400, 56);
      setFont(ctx, size);
      lines = wrapLines(ctx, upper, maxWidth, 3);
    }
  }
  lines.forEach((line, index) => {
    const lineY = y + index * size * 0.95;
    if (outline) {
      ctx.strokeStyle = WHITE;
      ctx.lineWidth = 4;
      ctx.strokeText(line, x, lineY);
    } else {
      ctx.fillStyle = BLACK;
      ctx.fillText(line, x + 10, lineY + 10);
      ctx.fillStyle = WHITE;
      ctx.fillText(line, x, lineY);
    }
  });
  return y + lines.length * size * 0.95;
}

function drawVsBar(ctx, y) {
  ctx.save();
  ctx.translate(70, y);
  ctx.rotate((-3 * Math.PI) / 180);
  ctx.fillStyle = GOLD;
  ctx.strokeStyle = BLACK;
  ctx.lineWidth = 6;
  ctx.fillRect(0, -62, 168, 84);
  ctx.strokeRect(0, -62, 168, 84);
  ctx.fillStyle = BLACK;
  setFont(ctx, 60);
  ctx.fillText('VS', 34, 4);
  ctx.restore();
}

function drawWhen(ctx, { time, dayLabel, sub }) {
  ctx.fillStyle = BLACK;
  ctx.beginPath();
  ctx.moveTo(0, 1560);
  ctx.lineTo(STORY_WIDTH, 1470);
  ctx.lineTo(STORY_WIDTH, STORY_HEIGHT);
  ctx.lineTo(0, STORY_HEIGHT);
  ctx.closePath();
  ctx.fill();

  ctx.fillStyle = GOLD;
  const timeSize = fitSize(ctx, time, 560, 168);
  setFont(ctx, timeSize);
  ctx.fillText(time, 70, 1690);
  const timeWidth = ctx.measureText(time).width;
  ctx.fillStyle = WHITE;
  setFont(ctx, 62);
  ctx.fillText(dayLabel, 100 + timeWidth, 1690);

  if (sub) {
    setFont(ctx, 39, NARROW, 700);
    ctx.fillStyle = WHITE;
    const lines = wrapLines(ctx, sub.toUpperCase(), 900, 2);
    lines.forEach((line, index) => {
      drawTracked(ctx, line, 70, 1762 + index * 54, 6);
    });
  }
}

function drawFooter(ctx, left, right, color = WHITE) {
  setFont(ctx, 31, NARROW, 700);
  ctx.fillStyle = color;
  drawTracked(ctx, left.toUpperCase(), 70, 1695, 8);
  const rightText = right.toUpperCase();
  const width = [...rightText].reduce((sum, char) => sum + ctx.measureText(char).width + 8, -8);
  drawTracked(ctx, rightText, STORY_WIDTH - 70 - width, 1695, 8);
}

function drawScorers(ctx, scorers, { dark = false } = {}) {
  const rows = scorers.slice(0, 5);
  let y = 1090;
  rows.forEach((scorer, index) => {
    ctx.save();
    ctx.translate(STORY_WIDTH / 2, y);
    ctx.rotate(((index % 2 === 0 ? -1 : 1) * Math.PI) / 180);
    ctx.fillStyle = dark ? '#232323' : BLACK;
    ctx.fillRect(-470, -52, 940, 104);
    const label = scorer.goals > 1 ? `×${scorer.goals} GOLES` : 'GOL';
    setFont(ctx, 32, NARROW, 700);
    const labelWidth = ctx.measureText(label).width;
    ctx.fillStyle = WHITE;
    const nameSize = fitSize(ctx, scorer.name.toUpperCase(), 820 - labelWidth, 54, ANTON, 400, 34);
    setFont(ctx, nameSize);
    ctx.fillText(scorer.name.toUpperCase(), -436, nameSize * 0.36);
    ctx.fillStyle = dark ? GREY : GOLD;
    setFont(ctx, 32, NARROW, 700);
    ctx.fillText(label, 436 - labelWidth, 12);
    ctx.restore();
    y += 122;
  });
  return y;
}

function drawBigScore(ctx, data, { dark = false } = {}) {
  const text = `${data.ourGoals}-${data.rivalGoals}`;
  const size = fitSize(ctx, text, 940, 500, ANTON, 400, 200);
  setFont(ctx, size);
  const totalWidth = ctx.measureText(text).width;
  const x = (STORY_WIDTH - totalWidth) / 2;
  const y = 1030;
  const [ours, rivals] = text.split('-');
  if (dark) {
    ctx.strokeStyle = '#8F8F8F';
    ctx.lineWidth = 5;
    ctx.strokeText(ours, x, y);
    const oursWidth = ctx.measureText(ours).width;
    ctx.fillStyle = RED;
    ctx.fillText('-', x + oursWidth, y);
    const dashWidth = ctx.measureText('-').width;
    ctx.strokeText(rivals, x + oursWidth + dashWidth, y);
  } else {
    ctx.fillStyle = BLACK;
    ctx.fillText(text, x + 14, y + 14);
    ctx.fillStyle = WHITE;
    ctx.fillText(ours, x, y);
    const oursWidth = ctx.measureText(ours).width;
    ctx.fillStyle = GOLD;
    ctx.fillText('-', x + oursWidth, y);
    const dashWidth = ctx.measureText('-').width;
    ctx.fillStyle = WHITE;
    ctx.fillText(rivals, x + oursWidth + dashWidth, y);
  }
}

function jornadaKicker(data, suffix) {
  const parts = [];
  if (data.jornada) parts.push(`Jornada ${data.jornada}`);
  if (suffix) parts.push(suffix);
  return parts.join(' · ') || suffix || 'Real Lisiados';
}

function drawNuevoHorario(ctx, data, crest) {
  drawBand(ctx, {
    kicker: jornadaKicker(data, data.home ? 'En casa' : 'Fuera'),
    titleLines: data.scheduleUpdated ? ['Horario', 'actualizado'] : ['Nuevo', 'horario'],
  });
  drawCrest(ctx, crest, { y: 415 });
  let y = drawTeamName(ctx, 'Real Lisiados', { y: 790, maxWidth: 640 });
  drawVsBar(ctx, y + 66);
  y = drawTeamName(ctx, data.rival, { y: y + 245, outline: true });
  drawWhen(ctx, {
    time: data.time,
    dayLabel: data.dayMonth,
    sub: [data.location, data.home ? 'Entrada libre' : null].filter(Boolean).join(' · '),
  });
}

function drawPrepartido(ctx, data, crest) {
  drawBand(ctx, {
    kicker: jornadaKicker(data, data.home ? 'En casa' : 'Fuera'),
    titleLines: [`Este ${data.dayLong || 'día'}`, 'se juega'],
  });
  drawCrest(ctx, crest, { y: 415 });
  let y = drawTeamName(ctx, 'Real Lisiados', { y: 790, maxWidth: 640 });
  drawVsBar(ctx, y + 66);
  y = drawTeamName(ctx, data.rival, { y: y + 245, outline: true });
  if (data.jornada) {
    ctx.strokeStyle = 'rgba(255,255,255,0.32)';
    ctx.lineWidth = 3;
    setFont(ctx, 380);
    const ghost = String(data.jornada);
    ctx.strokeText(ghost, STORY_WIDTH - 24 - ctx.measureText(ghost).width, 1500);
  }
  drawWhen(ctx, {
    time: data.time,
    dayLabel: data.dayMonth,
    sub: [data.location, data.home ? 'Entrada libre' : null].filter(Boolean).join(' · '),
  });
}

function drawHoyJugamos(ctx, data, crest) {
  drawBand(ctx, {
    kicker: jornadaKicker(data, 'Hoy'),
    titleLines: ['Hoy', 'jugamos'],
  });
  // Franja de peligro amarilla/negra
  ctx.save();
  ctx.beginPath();
  ctx.rect(0, 560, STORY_WIDTH, 54);
  ctx.clip();
  for (let x = -80; x < STORY_WIDTH + 80; x += 68) {
    ctx.fillStyle = GOLD;
    ctx.beginPath();
    ctx.moveTo(x, 614);
    ctx.lineTo(x + 34, 560);
    ctx.lineTo(x + 68, 560);
    ctx.lineTo(x + 34, 614);
    ctx.closePath();
    ctx.fill();
    ctx.fillStyle = BLACK;
    ctx.beginPath();
    ctx.moveTo(x + 34, 614);
    ctx.lineTo(x + 68, 560);
    ctx.lineTo(x + 102, 560);
    ctx.lineTo(x + 68, 614);
    ctx.closePath();
    ctx.fill();
  }
  ctx.restore();

  drawCrest(ctx, crest, { x: 770, y: 470, width: 240 });
  if (data.hoursToGo) {
    ctx.save();
    ctx.translate(70, 700);
    ctx.rotate((-2 * Math.PI) / 180);
    setFont(ctx, 66);
    const label = `EN ${data.hoursToGo} ${data.hoursToGo === 1 ? 'HORA' : 'HORAS'}`;
    const width = ctx.measureText(label).width + 76;
    ctx.fillStyle = WHITE;
    ctx.strokeStyle = BLACK;
    ctx.lineWidth = 7;
    ctx.fillRect(0, -76, width, 104);
    ctx.strokeRect(0, -76, width, 104);
    ctx.fillStyle = BLACK;
    ctx.fillText('EN ', 38, 0);
    ctx.fillStyle = RED;
    ctx.fillText(label.slice(3), 38 + ctx.measureText('EN ').width, 0);
    ctx.restore();
  }
  let y = drawTeamName(ctx, 'Real Lisiados', { y: 900, maxWidth: 940, startSize: 128 });
  drawVsBar(ctx, y + 60);
  drawTeamName(ctx, data.rival, { y: y + 230, outline: true, startSize: 118 });
  drawWhen(ctx, {
    time: data.time,
    dayLabel: 'HOY',
    sub: [data.location, data.home ? 'Entrada libre' : null].filter(Boolean).join(' · '),
  });
}

function drawResultado(ctx, data, crest) {
  const win = data.outcome === 'win';
  const draw = data.outcome === 'draw';
  const title = win
    ? ['Victoria', data.home ? 'en casa' : 'fuera']
    : draw
      ? ['Empate', data.home ? 'en casa' : 'fuera']
      : ['Derrota', data.home ? 'en casa' : 'fuera'];
  drawBand(ctx, {
    kicker: jornadaKicker(data, 'Final'),
    titleLines: title,
    inverted: !win,
  });
  drawCrest(ctx, crest, { x: 800, y: 425, width: 200, desaturate: !win });
  drawBigScore(ctx, data, { dark: !win });
  if (data.scorers.length > 0) {
    drawScorers(ctx, data.scorers, { dark: !win });
  }
  if (!win) {
    setFont(ctx, 42, NARROW, 700);
    ctx.fillStyle = '#CFCFCF';
    drawTracked(ctx, draw ? 'UN PUNTO. A SEGUIR.' : 'NO SALIÓ. A SEGUIR.', 70, 1560, 8);
    drawTracked(ctx, 'EL DOMINGO, OTRA FINAL.', 70, 1620, 8);
  }
  drawFooter(ctx, 'Real Lisiados', data.rival, win ? WHITE : GREY);
}

function drawQuinteto(ctx, data, crest) {
  drawBand(ctx, {
    kicker: jornadaKicker(data, 'Votos de la afición'),
    titleLines: ['Quinteto', 'ideal'],
  });
  drawCrest(ctx, crest, { x: 800, y: 425, width: 190 });
  let y = 700;
  data.players.forEach((player, index) => {
    ctx.save();
    ctx.translate(STORY_WIDTH / 2, y);
    ctx.rotate(((index % 2 === 0 ? -0.6 : 0.6) * Math.PI) / 180);
    if (player.mvp) ctx.scale(1.02, 1.02);
    ctx.fillStyle = player.mvp ? GOLD : BLACK;
    ctx.fillRect(-470, -72, 940, 144);
    // Dorsal
    ctx.fillStyle = player.mvp ? RED : GOLD;
    setFont(ctx, 74);
    const num = player.jerseyNumber != null ? String(player.jerseyNumber) : '–';
    ctx.fillText(num, -436 + (104 - ctx.measureText(num).width) / 2, 26);
    // Hueco de foto / foto real
    ctx.fillStyle = player.mvp ? WHITE : '#2A2A2A';
    ctx.strokeStyle = player.mvp ? BLACK : '#666666';
    ctx.lineWidth = 4;
    ctx.setLineDash([10, 8]);
    ctx.fillRect(-300, -46, 92, 92);
    ctx.strokeRect(-300, -46, 92, 92);
    ctx.setLineDash([]);
    ctx.fillStyle = player.mvp ? BLACK : '#AAAAAA';
    setFont(ctx, 21, NARROW, 700);
    ctx.fillText('FOTO', -300 + (92 - ctx.measureText('FOTO').width) / 2, 8);
    // Nombre y posición
    ctx.fillStyle = player.mvp ? BLACK : WHITE;
    const name = player.mvp ? `${player.name} ★` : player.name;
    const nameSize = fitSize(ctx, name.toUpperCase(), 620, 58, ANTON, 400, 36);
    setFont(ctx, nameSize);
    ctx.fillText(name.toUpperCase(), -176, 6);
    ctx.fillStyle = player.mvp ? BLACK : GOLD;
    setFont(ctx, 29, NARROW, 700);
    drawTracked(
      ctx,
      (player.mvp ? 'MVP de la jornada' : player.position || '').toUpperCase(),
      -176,
      48,
      6,
    );
    ctx.restore();
    y += 160;
  });
  drawFooter(ctx, 'Vota en la web', 'Cada jornada');
}

function drawClasificacion(ctx, data, crest) {
  drawBand(ctx, {
    kicker: data.jornada ? `Tras la jornada ${data.jornada}` : 'Clasificación',
    titleLines: ['Así va', 'la liga'],
  });
  drawCrest(ctx, crest, { x: 800, y: 425, width: 190 });
  let y = 690;
  data.rows.forEach((row) => {
    ctx.save();
    ctx.translate(STORY_WIDTH / 2, y);
    if (row.isUs) {
      ctx.rotate((-1 * Math.PI) / 180);
      ctx.scale(1.02, 1.02);
      ctx.fillStyle = BLACK;
      ctx.fillRect(-460, -42, 940, 104);
    }
    ctx.fillStyle = row.isUs ? WHITE : BLACK;
    ctx.fillRect(-470, -52, 940, 104);
    ctx.fillStyle = row.isUs ? RED : GOLD;
    setFont(ctx, 50);
    ctx.fillText(String(row.position), -436, 18);
    ctx.fillStyle = row.isUs ? BLACK : WHITE;
    const nameSize = fitSize(ctx, row.teamName.toUpperCase(), 640, 50, ANTON, 400, 32);
    setFont(ctx, nameSize);
    ctx.fillText(row.teamName.toUpperCase(), -340, 18);
    ctx.fillStyle = row.isUs ? BLACK : WHITE;
    setFont(ctx, 38, NARROW, 700);
    const pts = `${row.points} PTS`;
    ctx.fillText(pts, 436 - ctx.measureText(pts).width, 14);
    ctx.restore();
    y += 118;
  });

  if (data.nextMatch) {
    const nextY = y + 30;
    ctx.save();
    ctx.translate(STORY_WIDTH / 2, nextY + 110);
    ctx.rotate((-1 * Math.PI) / 180);
    ctx.fillStyle = GOLD;
    ctx.strokeStyle = BLACK;
    ctx.lineWidth = 7;
    ctx.fillRect(-470, -110, 940, 220);
    ctx.strokeRect(-470, -110, 940, 220);
    ctx.fillStyle = BLACK;
    setFont(ctx, 31, NARROW, 700);
    drawTracked(
      ctx,
      `PRÓXIMA JORNADA${data.nextMatch.jornada ? ` · ${data.nextMatch.jornada}` : ''}`,
      -430,
      -52,
      9,
    );
    const rivalSize = fitSize(ctx, `VS ${data.nextMatch.rival}`.toUpperCase(), 860, 66, ANTON, 400, 38);
    setFont(ctx, rivalSize);
    ctx.fillText(`VS ${data.nextMatch.rival}`.toUpperCase(), -430, 22);
    setFont(ctx, 36, NARROW, 700);
    drawTracked(
      ctx,
      `${data.nextMatch.dayMonth} · ${data.nextMatch.time} · ${data.nextMatch.home ? 'EN CASA' : 'FUERA'}`,
      -430,
      78,
      5,
    );
    ctx.restore();
  }
  drawFooter(ctx, 'Real Lisiados F.S.', 'Parla');
}

const DRAWERS = {
  NUEVO_HORARIO: drawNuevoHorario,
  PREPARTIDO: drawPrepartido,
  HOY_JUGAMOS: drawHoyJugamos,
  VICTORIA: drawResultado,
  DERROTA_EMPATE: drawResultado,
  QUINTETO: drawQuinteto,
  CLASIFICACION: drawClasificacion,
};

/**
 * Sello de ejemplo: banda dorada inclinada bien visible en la propia imagen,
 * para que una vista previa de plantilla nunca se confunda con una historia
 * real, ni siquiera descargada.
 */
function drawExampleStamp(ctx) {
  ctx.save();
  ctx.translate(STORY_WIDTH / 2, 1690);
  ctx.rotate((-2 * Math.PI) / 180);
  ctx.fillStyle = GOLD;
  ctx.strokeStyle = BLACK;
  ctx.lineWidth = 8;
  ctx.fillRect(-470, -58, 940, 116);
  ctx.strokeRect(-470, -58, 940, 116);
  ctx.fillStyle = BLACK;
  setFont(ctx, 56);
  const label = 'EJEMPLO · NO PUBLICAR';
  ctx.fillText(label, -ctx.measureText(label).width / 2, 20);
  ctx.restore();
}

/**
 * Pinta la historia en el canvas (1080x1920). `crest` es un HTMLImageElement
 * ya cargado o null. Devuelve false si el tipo no existe.
 */
export function drawStory(canvas, data, crest = null) {
  const drawer = DRAWERS[data?.type];
  if (!drawer) return false;
  canvas.width = STORY_WIDTH;
  canvas.height = STORY_HEIGHT;
  const ctx = canvas.getContext('2d');
  ctx.fillStyle = data.type === 'DERROTA_EMPATE' ? '#141414' : RED;
  ctx.fillRect(0, 0, STORY_WIDTH, STORY_HEIGHT);
  ctx.textBaseline = 'alphabetic';
  drawer(ctx, data, crest);
  if (data.isExample) drawExampleStamp(ctx);
  return true;
}

/** Descarga el canvas como PNG con el nombre dado. */
export function downloadStory(canvas, filename) {
  canvas.toBlob((blob) => {
    if (!blob) return;
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = filename;
    link.click();
    URL.revokeObjectURL(url);
  }, 'image/png');
}

/**
 * Exporta el canvas como JPEG (Instagram no acepta PNG para publicar).
 * Devuelve una Promise<Blob> para enviarlo al backend en la prueba dry-run.
 */
export function storyToJpegBlob(canvas, quality = 0.92) {
  return new Promise((resolve, reject) => {
    if (!canvas) {
      reject(new Error('No hay vista previa que exportar'));
      return;
    }
    canvas.toBlob((blob) => {
      if (blob) resolve(blob);
      else reject(new Error('No se pudo generar el JPEG de la historia'));
    }, 'image/jpeg', quality);
  });
}
