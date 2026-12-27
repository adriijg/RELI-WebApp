import assert from 'node:assert/strict';
import test from 'node:test';
import {
  ADMIN_NAV,
  LEGACY_REDIRECTS,
  activeNavPath,
  legacyRedirectTarget,
  partidoTab,
  temporadaLigaTab,
} from './navigation.js';

test('la navegación de primer nivel tiene cuatro huecos', () => {
  assert.deepEqual(
    ADMIN_NAV.map((item) => item.label),
    ['Inicio', 'Partido', 'Instagram', 'Más'],
  );
});

test('cada subpantalla marca su hueco de la barra', () => {
  assert.equal(activeNavPath('/admin'), '/admin');
  assert.equal(activeNavPath('/admin/partido'), '/admin/partido');
  assert.equal(activeNavPath('/admin/instagram'), '/admin/instagram');
  assert.equal(activeNavPath('/admin/mas/configuracion/correos'), '/admin/mas');
});

test('pestañas de Partido y de Temporada y liga con defecto seguro', () => {
  assert.equal(partidoTab('?tab=grupo'), 'grupo');
  assert.equal(partidoTab('?tab=estadisticas'), 'estadisticas');
  assert.equal(partidoTab(''), 'equipo');
  assert.equal(partidoTab('?tab=inventada'), 'equipo');
  assert.equal(temporadaLigaTab('?tab=competiciones'), 'competiciones');
  assert.equal(temporadaLigaTab(''), 'temporadas');
});

test('todas las rutas antiguas redirigen y conservan la query', () => {
  assert.equal(Object.keys(LEGACY_REDIRECTS).length, 10);
  assert.equal(legacyRedirectTarget('partidos', '?edit=42'), '/admin/partido?edit=42');
  assert.equal(legacyRedirectTarget('partidos-grupo'), '/admin/partido?tab=grupo');
  assert.equal(legacyRedirectTarget('estadisticas'), '/admin/partido?tab=estadisticas');
  assert.equal(legacyRedirectTarget('jugadores'), '/admin/mas/jugadores');
  assert.equal(legacyRedirectTarget('noticias'), '/admin/mas/noticias');
  assert.equal(
    legacyRedirectTarget('temporadas'),
    '/admin/mas/configuracion/temporada-y-liga?tab=temporadas',
  );
  assert.equal(
    legacyRedirectTarget('competiciones'),
    '/admin/mas/configuracion/temporada-y-liga?tab=competiciones',
  );
  assert.equal(legacyRedirectTarget('usuarios'), '/admin/mas/configuracion/usuarios');
  assert.equal(legacyRedirectTarget('correos'), '/admin/mas/configuracion/correos');
  assert.equal(legacyRedirectTarget('sincronizacion'), '/admin/mas/configuracion/sincronizacion');
  assert.equal(legacyRedirectTarget('inventada'), null);
});
