const API_URL = import.meta.env.VITE_API_URL || '/api';

const getToken = () => localStorage.getItem('re-token');

const handleResponse = async (response) => {
    if (response.status === 204) return null;

    const contentType = response.headers.get('content-type') || '';
    let data = null;
    if (contentType.includes('application/json')) {
        data = await response.json().catch(() => null);
    } else {
        const text = await response.text().catch(() => '');
        data = text === '' ? null : text;
    }

    if (!response.ok) {
        let message;
        if (typeof data === 'string') {
            message = data || `Error del servidor (${response.status})`;
        } else {
            message = data?.message || data?.error || `Error del servidor (${response.status})`;
            const fieldErrors = data?.fieldErrors || data?.validationErrors;
            if (fieldErrors && typeof fieldErrors === 'object') {
                message = Object.values(fieldErrors).join('. ');
            }
        }
        if (response.status === 401) {
            message = 'Sesión no válida o caducada. Cierra sesión y vuelve a iniciarla.';
            localStorage.removeItem('re-token');
            localStorage.removeItem('re-user');
            window.dispatchEvent(new Event('re-session-expired'));
        } else if (response.status === 403) {
            message = data?.message || 'No tienes permisos para esta acción (se requiere rol ADMIN).';
        }
        const error = new Error(message);
        error.status = response.status;
        error.data = data;
        throw error;
    }

    return data;
};

async function apiFetch(path, { method = 'GET', body, params, auth = true } = {}) {
    const url = new URL(`${API_URL}${path}`, window.location.origin);
    if (params) {
        Object.entries(params).forEach(([key, value]) => {
            if (value !== undefined && value !== null && value !== '') {
                url.searchParams.set(key, value);
            }
        });
    }

    const headers = { Accept: 'application/json' };
    if (body !== undefined) headers['Content-Type'] = 'application/json';
    if (auth) {
        const token = getToken();
        if (token) headers.Authorization = `Bearer ${token}`;
    }

    const response = await fetch(url, {
        method,
        headers,
        body: body !== undefined ? JSON.stringify(body) : undefined,
    });

    return handleResponse(response);
}

export const toPage = (data) => {
    if (Array.isArray(data)) {
        return { content: data, page: 0, size: data.length, totalElements: data.length, totalPages: 1, last: true };
    }
    return {
        content: data?.content ?? [],
        page: data?.page ?? 0,
        size: data?.size ?? 10,
        totalElements: data?.totalElements ?? data?.content?.length ?? 0,
        totalPages: data?.totalPages ?? 1,
        last: data?.last ?? true,
    };
};

/* ---------- Auth ---------- */
export const loginUser = (credentials) =>
    apiFetch('/users/login', { method: 'POST', body: credentials, auth: false });
export const googleLogin = (idToken) =>
    apiFetch('/auth/google', { method: 'POST', body: { idToken }, auth: false });

export const registerUser = (userData) =>
    apiFetch('/users/register', { method: 'POST', body: userData, auth: false });
export const verifyEmail = (token) => apiFetch('/users/verify-email', { params: { token }, auth: false });
export const resendVerification = (email) => apiFetch('/users/verify-email/resend', { method: 'POST', body: { email }, auth: false });
export const requestPasswordReset = (email) => apiFetch('/users/password-reset/request', { method: 'POST', body: { email }, auth: false });
export const confirmPasswordReset = (token, password) => apiFetch('/users/password-reset/confirm', { method: 'POST', body: { token, password }, auth: false });

export const sendContactMessage = (payload) =>
    apiFetch('/contact', { method: 'POST', body: payload, auth: false });

export const saveQuintetVote = (body) => apiFetch('/quintet/votes', { method: 'POST', body });
export const getMyQuintetVote = (seasonId, jornada) => apiFetch('/quintet/me', { params: { seasonId, jornada } });
export const deleteQuintetVote = (seasonId, jornada) => apiFetch('/quintet/me', { method: 'DELETE', params: { seasonId, jornada } });
export const getQuintetTally = (seasonId, jornada) => apiFetch('/quintet/tally', { params: { seasonId, jornada }, auth: false });
export const getQuintetBallots = (seasonId, jornada) => apiFetch('/quintet/ballots', { params: { seasonId, jornada } });
export const getQuintetSeasonTally = (seasonId) => apiFetch('/quintet/season-tally', { params: { seasonId }, auth: false });
export const getQuintetStatus = (seasonId, jornada) => apiFetch('/quintet/status', { params: { seasonId, jornada }, auth: false });
export const openQuintet = (seasonId, jornada) => apiFetch('/quintet/open', { method: 'POST', params: { seasonId, jornada } });
export const closeQuintet = (seasonId, jornada) => apiFetch('/quintet/close', { method: 'POST', params: { seasonId, jornada } });

/* ---------- Partidos ---------- */
export const getMatches = (params) => apiFetch('/matches', { params });
export const getNextMatch = () => apiFetch('/matches/next', { auth: false });
export const getMatch = (id) => apiFetch(`/matches/${id}`);
export const getMatchDetail = (id) => apiFetch(`/matches/${id}/detail`);
export const getMatchesByCompetition = (competitionId) => apiFetch(`/matches/competition/${competitionId}`);
export const createMatch = (body) => apiFetch('/matches', { method: 'POST', body });
export const updateMatch = (id, body) => apiFetch(`/matches/${id}`, { method: 'PUT', body });
export const deleteMatch = (id) => apiFetch(`/matches/${id}`, { method: 'DELETE' });

/* ---------- Noticias / Eventos ---------- */
export const getEvents = (params) => apiFetch('/events', { params });
export const getEvent = (id) => apiFetch(`/events/${id}`);
export const createEvent = (body) => apiFetch('/events', { method: 'POST', body });
export const updateEvent = (id, body) => apiFetch(`/events/${id}`, { method: 'PUT', body });
export const deleteEvent = (id) => apiFetch(`/events/${id}`, { method: 'DELETE' });

/* ---------- Jugadores ---------- */
export const getPlayers = (params) => apiFetch('/players', { params });
export const getAllPlayers = () => apiFetch('/players/all');
export const getPlayerSeasonStats = (params) => apiFetch('/players/season-stats', { params });
export const getPlayerMatchStats = (playerId, seasonId) => apiFetch(`/players/${playerId}/match-stats`, { params: { seasonId } });
export const createPlayer = (body) => apiFetch('/players', { method: 'POST', body });
export const updatePlayer = (id, body) => apiFetch(`/players/${id}`, { method: 'PUT', body });
export const deletePlayer = (id) => apiFetch(`/players/${id}`, { method: 'DELETE' });

/* ---------- Roster por temporada ---------- */
export const getPlayerSeasons = (params) => apiFetch('/player-seasons', { params });
export const getRosterBySeason = (seasonId) => apiFetch('/player-seasons', { params: { seasonId } });
export const assignPlayerToSeason = (body) => apiFetch('/player-seasons', { method: 'POST', body });
export const unassignPlayerFromSeason = (seasonId, playerId) => apiFetch(`/player-seasons/${seasonId}/${playerId}`, { method: 'DELETE' });
export const scrapeMatchActa = (matchId) => apiFetch(`/admin/scrape/match/${matchId}/acta`, { method: 'POST' });

/* ---------- Temporadas ---------- */
export const getSeasons = (params) => apiFetch('/seasons', { params });
export const createSeason = (body) => apiFetch('/seasons', { method: 'POST', body });
export const updateSeason = (id, body) => apiFetch(`/seasons/${id}`, { method: 'PUT', body });
export const deleteSeason = (id) => apiFetch(`/seasons/${id}`, { method: 'DELETE' });

/* ---------- Competiciones ---------- */
export const getCompetitions = (params) => apiFetch('/competitions', { params });
export const createCompetition = (body) => apiFetch('/competitions', { method: 'POST', body });
export const updateCompetition = (id, body) => apiFetch(`/competitions/${id}`, { method: 'PUT', body });
export const deleteCompetition = (id) => apiFetch(`/competitions/${id}`, { method: 'DELETE' });
export const getFfmSyncRuns = () => apiFetch('/admin/sync/ffm/runs');
export const getEmailStatus = () => apiFetch('/admin/emails/status');
export const sendTestEmail = (to) => apiFetch('/admin/emails/test', { method: 'POST', body: { to } });
export const sendNextMatchTestEmail = (competitionId, to) =>
  apiFetch('/admin/emails/next-match-test', { method: 'POST', params: { competitionId }, body: { to } });
export const resendMatchNotice = (matchId) =>
  apiFetch(`/admin/emails/match/${matchId}/notify`, { method: 'POST' });
export const resendVerificationEmail = (email) =>
  apiFetch('/admin/emails/verification/resend', { method: 'POST', body: { to: email } });
export const fetchEmailPreviewHtml = async (type, competitionId) => {
  const token = localStorage.getItem('re-token');
  const url = new URL(`${API_URL}/admin/emails/preview`, window.location.origin);
  url.searchParams.set('type', type);
  if (type === 'match' && competitionId) url.searchParams.set('competitionId', competitionId);
  const response = await fetch(url, {
    headers: { ...(token ? { Authorization: `Bearer ${token}` } : {}) },
  });
  if (!response.ok) throw new Error(`No se pudo cargar la vista previa (${response.status})`);
  return response.text();
};

export const previewFfmSync = (competitionId) =>
  apiFetch('/admin/sync/ffm/preview', { method: 'POST', params: { competitionId } });
export const applyFfmSync = (competitionId) =>
  apiFetch('/admin/sync/ffm/apply', { method: 'POST', params: { competitionId } });
export const syncJornadaResults = (competitionId, jornada) =>
  apiFetch('/admin/sync/ffm/results/jornada', { method: 'POST', params: { competitionId, jornada } });
export const syncMatchResult = (matchId) =>
  apiFetch(`/admin/sync/ffm/results/match/${matchId}`, { method: 'POST' });
export const getStandings = (competitionId, jornada) => {
  const params = {};
  if (jornada != null) params.jornada = jornada;
  return apiFetch(`/competitions/${competitionId}/standings`, { params });
};

/* ---------- Partidos neutros (otros equipos) ---------- */
export const getNeutralMatches = (competitionId, jornada) => {
  const params = { competitionId };
  if (jornada != null) params.jornada = jornada;
  return apiFetch('/neutral-matches', { params });
};
export const saveNeutralMatch = (body) => apiFetch('/neutral-matches', { method: 'POST', body });
export const updateNeutralMatch = (id, body) => apiFetch(`/neutral-matches/${id}`, { method: 'PUT', body });
export const deleteNeutralMatch = (id) => apiFetch(`/neutral-matches/${id}`, { method: 'DELETE' });

/* ---------- Actas FFM (admin) ---------- */
export const fetchActaHtml = (codacta, expectedHome, expectedAway) =>
  apiFetch(`/admin/ffm-actas/${codacta}`, { params: { expectedHome, expectedAway } });
export const fetchActaPdf = async (codacta) => {
  const token = getToken();
  const url = new URL(`${API_URL}/admin/ffm-actas/${codacta}/pdf`, window.location.origin);
  const response = await fetch(url, {
    headers: { ...(token ? { Authorization: `Bearer ${token}` } : {}) },
  });
  if (!response.ok) {
    const text = await response.text().catch(() => '');
    let message = `No se pudo descargar el acta (${response.status})`;
    try {
      const data = JSON.parse(text);
      if (data?.message) message = data.message;
    } catch { if (text) message = text; }
    const error = new Error(message);
    error.status = response.status;
    throw error;
  }
  return response.blob();
};

/* ---------- Estadísticas ---------- */
export const getStats = (params) => apiFetch('/stats', { params });
export const createStat = (body) => apiFetch('/stats', { method: 'POST', body });
export const updateStat = (id, body) => apiFetch(`/stats/${id}`, { method: 'PUT', body });
export const deleteStat = (id) => apiFetch(`/stats/${id}`, { method: 'DELETE' });

/* ---------- Usuarios ---------- */
export const getUsers = (params) => apiFetch('/users', { params });
export const updateUser = (id, body) => apiFetch(`/users/${id}`, { method: 'PUT', body });
export const deleteUser = (id) => apiFetch(`/users/${id}`, { method: 'DELETE' });

/* ---------- Instagram (registro, interruptor, dry-run y publicar) ---------- */
export const getInstagramStatus = () => apiFetch('/admin/instagram/status');
export const setInstagramEnabled = (enabled) =>
  apiFetch('/admin/instagram/enabled', { method: 'PUT', body: { enabled } });
export const registerInstagramPreview = (body) =>
  apiFetch('/admin/instagram/publications/preview', { method: 'POST', body });

/**
 * Prueba dry-run: envía el JPEG de la historia al backend, que lo sube a
 * Supabase y crea el contenedor en Meta sin publicar nada.
 */
export async function dryRunInstagramStory({ blob, type, title, matchId, seasonId, jornada }) {
    const form = new FormData();
    form.append('file', blob, `reli-${type.toLowerCase()}.jpg`);
    form.append('type', type);
    if (title) form.append('title', title);
    if (matchId != null) form.append('matchId', String(matchId));
    if (seasonId != null) form.append('seasonId', String(seasonId));
    if (jornada != null) form.append('jornada', String(jornada));
    const headers = { Accept: 'application/json' };
    const token = getToken();
    if (token) headers.Authorization = `Bearer ${token}`;
    const response = await fetch(new URL(`${API_URL}/admin/instagram/publications/dry-run`, window.location.origin), {
        method: 'POST',
        headers,
        body: form,
    });
    return handleResponse(response);
}

/**
 * Publica la historia de verdad en @reallisiados. El backend sube el JPEG
 * a Supabase, crea el contenedor en Meta, espera a que esté listo y llama
 * a media_publish. Si la misma historia ya se publicó responde 409 salvo
 * force=true (segunda confirmación en el panel).
 */
export async function publishInstagramStory({ blob, type, title, matchId, seasonId, jornada, dedupeKey, force = false }) {
    const form = new FormData();
    form.append('file', blob, `reli-${type.toLowerCase()}.jpg`);
    form.append('type', type);
    if (title) form.append('title', title);
    if (matchId != null) form.append('matchId', String(matchId));
    if (seasonId != null) form.append('seasonId', String(seasonId));
    if (jornada != null) form.append('jornada', String(jornada));
    if (dedupeKey) form.append('dedupeKey', dedupeKey);
    form.append('force', String(Boolean(force)));
    const headers = { Accept: 'application/json' };
    const token = getToken();
    if (token) headers.Authorization = `Bearer ${token}`;
    const response = await fetch(new URL(`${API_URL}/admin/instagram/publications/publish`, window.location.origin), {
        method: 'POST',
        headers,
        body: form,
    });
    return handleResponse(response);
}
