// Navegación del panel admin (2.3.0): cuatro secciones de primer nivel.
// Lo semanal (Inicio, Partido, Instagram) a un toque; el resto vive en
// «Más» y su Configuración. Nada de lo anterior se elimina: las rutas
// antiguas redirigen a su nuevo sitio (LEGACY_REDIRECTS).

export const ADMIN_NAV = [
  { to: '/admin', label: 'Inicio', icon: 'home', end: true },
  { to: '/admin/partido', label: 'Partido', icon: 'ball' },
  { to: '/admin/instagram', label: 'Instagram', icon: 'camera' },
  { to: '/admin/mas', label: 'Más', icon: 'dots' },
];

// Qué hueco de la barra marca cada ruta (también las subpantallas).
export function activeNavPath(pathname) {
  if (pathname === '/admin' || pathname === '/admin/') return '/admin';
  if (pathname.startsWith('/admin/partido')) return '/admin/partido';
  if (pathname.startsWith('/admin/instagram')) return '/admin/instagram';
  if (pathname.startsWith('/admin/mas')) return '/admin/mas';
  return '/admin';
}

export const PARTIDO_TABS = [
  { id: 'equipo', label: 'Equipo' },
  { id: 'grupo', label: 'Grupo' },
  { id: 'estadisticas', label: 'Estadísticas' },
];

export function partidoTab(search) {
  const tab = new URLSearchParams(search || '').get('tab');
  return PARTIDO_TABS.some((item) => item.id === tab) ? tab : 'equipo';
}

export const TEMPORADA_LIGA_TABS = [
  { id: 'temporadas', label: 'Temporadas' },
  { id: 'competiciones', label: 'Competiciones' },
];

export function temporadaLigaTab(search) {
  const tab = new URLSearchParams(search || '').get('tab');
  return TEMPORADA_LIGA_TABS.some((item) => item.id === tab) ? tab : 'temporadas';
}

// Rutas del panel anterior (2.2.0) y su destino en la estructura nueva.
// Se conserva la query (p. ej. ?edit=<id> al abrir un partido).
export const LEGACY_REDIRECTS = {
  partidos: '/admin/partido',
  'partidos-grupo': '/admin/partido?tab=grupo',
  estadisticas: '/admin/partido?tab=estadisticas',
  noticias: '/admin/mas/noticias',
  jugadores: '/admin/mas/jugadores',
  temporadas: '/admin/mas/configuracion/temporada-y-liga?tab=temporadas',
  competiciones: '/admin/mas/configuracion/temporada-y-liga?tab=competiciones',
  usuarios: '/admin/mas/configuracion/usuarios',
  correos: '/admin/mas/configuracion/correos',
  sincronizacion: '/admin/mas/configuracion/sincronizacion',
};

export function legacyRedirectTarget(legacyPath, search = '') {
  const target = LEGACY_REDIRECTS[legacyPath];
  if (!target) return null;
  if (!search) return target;
  const query = search.startsWith('?') ? search.slice(1) : search;
  if (!query) return target;
  return `${target}${target.includes('?') ? '&' : '?'}${query}`;
}
