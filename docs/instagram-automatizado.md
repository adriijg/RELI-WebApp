# Instagram automatizado — hoja de ruta y estado

Acordado el 2026-12-25. La web de Real Lisiados F.S. se interconectará con
una cuenta de Instagram del club para publicar historias sola, sin entrar a
generar nada a mano. Las historias salen de una plantilla madre y de los
datos reales que ya viven en la web y en el scraping de la federación (FFM).

**Estado a 2026-12-26:** fase 1 desplegada en producción y verificada tras
el CD del NAS. PR #10 fusionado (`cfe1e7e`) y arreglo de la tarjeta
derrota/empate PR #12 fusionado (`07b891a`). El interruptor de
automatización sigue **apagado por defecto** y todavía **no se publica
nada** en Instagram.

## Plantilla elegida

Dirección B «cartel brutalista»: bloques rojo/negro con dorado de la corona,
tipografía condensada enorme, cortes diagonales y marcador gigante. Familia
completa aprobada:

- Prepartido (24 h antes)
- Hoy jugamos (2 h antes, con franja de peligro y sello de urgencia)
- Resultado victoria
- Resultado derrota/empate (mismo sistema invertido, sin tono de celebración)
- Quinteto ideal / MVP
- Clasificación + próxima jornada

Probadas con rival, sede y goleadores con nombres muy largos sin romperse.
Zonas seguras para la interfaz de Instagram arriba y abajo.

Descartadas: la dirección editorial minimalista, la retro futsal y el primer
mockup de «Estudio IA» manual. Nada de generar a mano ni cola de aprobación
como flujo principal: automatización total desde la web.

## Fase 1 — Motor de render en modo prueba (desplegada)

- `reli-frontend/src/instagram/storyData.js`: convierte los datos que ya
  expone el backend (partidos, detalle con estadísticas, tally del quinteto
  y clasificación) en el objeto de cada historia. Funciones puras con tests
  (`npm test` en `reli-frontend`). Si falta un dato imprescindible devuelve
  `null` y la historia no se genera: es el seguro de «si faltan datos, no
  publica».
- `reli-frontend/src/instagram/storyRenderer.js`: dibuja las seis plantillas
  en un `<canvas>` a 1080×1920 con el escudo real. Sin IA y sin coste.
- Panel admin → **Instagram** (`/admin/instagram`): vista previa de las seis
  historias con datos reales, descarga en PNG y registro de vistas previas.
  Victoria y derrota/empate tienen selectores independientes por tipo de
  resultado; si aún no existe un caso real de un tipo, la tarjeta enseña un
  ejemplo marcado («EJEMPLO · NO PUBLICAR» en la propia imagen) que se puede
  descargar pero nunca registrar ni publicar.
- Backend: registro de publicaciones (`instagram_publications`, deduplicado
  por `dedupe_key`) e interruptor general
  (`instagram_automation_config`, **apagado por defecto**) en
  `/api/admin/instagram/*`, solo rol ADMIN.

En esta fase **no se publica ni se programa nada** en Instagram. El
interruptor solo guarda la elección; los disparadores y la publicación
llegan en las fases siguientes.

### Dónde se almacenan las imágenes en fase 1

En ningún servidor: las historias se generan en el navegador (canvas) al
abrir el panel y la descarga PNG va al dispositivo de quien la descarga.
En base de datos solo queda el registro de vistas previas/publicaciones
(`instagram_publications`) para deduplicar, no el archivo de imagen.

Para la fase 3 sí hará falta guardar cada imagen con URL pública, porque
Instagram descarga la imagen desde internet para publicarla. Lo previsto es
usar el bucket `images` de Supabase que ya tiene la web, con una carpeta
para Instagram, subiendo desde el backend con la clave de servidor (nunca
desde el navegador con la anon key).

## Siguientes pasos (en orden)

### 1. `FFM_DEVICE_ID` en el NAS y prueba real de scraping

Sigue ausente del `.env` del NAS (comprobado el 2026-12-25: `grep`
devolvió 0), así que la importación de actas falla cerrada y el pospartido
automático no tiene datos. Pasos:

- Obtenerlo autorizando el dispositivo en la intranet Novanet de la FFM o
  copiando el `device_id` de un navegador autorizado. Valorar rotarlo,
  porque el anterior estuvo en el repo.
- Pegarlo solo en el `.env` del NAS (`/volume1/docker/reli-app/.env`),
  nunca por chat.
- Recrear el contenedor backend para que recargue el `env_file` (un
  `docker restart` no basta).
- Probar sync FFM e importación de un acta real de extremo a extremo.

### 2. Fase 2 — Disparadores junto al scraping

- El scraping FFM importa partidos y horarios → se programan prepartido y
  «hoy jugamos».
- El scraping importa el acta con resultado y goleadores → sale el
  pospartido (victoria o derrota según toque).
- Se actualiza la clasificación → historia de clasificación con próxima
  jornada.
- Se cierran los votos del quinteto → historia de quinteto ideal.
- Si un dato cambia (p. ej. la hora), la historia pendiente se regenera
  antes de publicarse.
- El registro de la fase 1 evita publicar dos veces la misma historia
  (deduplicación por clave) y el seguro «si faltan datos, no publica»
  sigue aplicando.

### 3. Fase 3 — Cuenta, almacenamiento público y publicación

- Cuenta de Instagram del club (profesional) conectada para publicar
  historias y publicaciones.
- Almacenamiento público de las imágenes generadas (bucket `images` de
  Supabase, carpeta Instagram, subida desde el backend), porque Instagram
  necesita descargarlas desde una URL pública.
- Publicación automática con el interruptor general como apagado de
  emergencia y el registro como historial de qué salió y cuándo.

### 4. Decisiones pendientes

Ver «Decisiones pendientes» al final: horarios exactos, «Entrada libre»,
tono en derrota, fotos del quinteto y nombre de usuario del club.

## Pendientes RELI conocidos (fuera de Instagram)

- **Job Python en CI:** los tests Python existen pero el job no está en
  `.github/workflows/ci.yml` porque la GitHub App no tiene permiso de
  workflows (403). Hay que pegarlo a mano desde la web de GitHub o conceder
  ese permiso.
- **Gestor de correos sin diagnosticar en producción:** revisar estado en
  el panel admin y variables del `.env` del NAS; si el test SMTP devuelve
  error 535, regenerar la contraseña de aplicación de Gmail. Nunca pedir
  credenciales por chat.
- **Login Google real y sync FFM** sin probar de extremo a extremo.
- **Rendimiento:** Cloudflare + `Cache-Control` en los GET públicos como
  mejora futura si el tráfico crece; la web actual aguanta el tráfico real
  del club desde el NAS.

## Extra futuro: IA

- Generador de imágenes con assets predefinidos (camiseta, escudo), solo
  para el admin, como extra para fondos especiales; el día a día va por
  plantilla con coste cero.
- Financiación prevista: Google AI Pro incluye 10 $/mes en créditos
  Gemini API del Google Developer Program, reclamables en AI Studio tras
  vincular facturación (primer prepago normalmente 5 $). Topes duros: tope
  propio de imágenes/mes, tope de gasto del proyecto por debajo del
  crédito, recarga automática apagada, sin reintentos automáticos y pruebas
  en modo simulado para que probar y desplegar cueste 0 €. El día a día
  por plantilla sigue con coste cero.
- Chatbot del equipo con datos reales (próximo partido, clasificación,
  goleadores, quinteto) como posible pieza posterior.
- Híbrido siempre: la IA genera la escena y la web sobrepone escudo y
  textos reales por plantilla.

## Decisiones pendientes

- Horarios exactos de publicación de cada tipo.
- Si «Entrada libre» es siempre o solo en casa (hoy la plantilla lo pone
  solo en casa).
- Textos y tono en derrota/empate.
- Fotos reales de jugadores para el quinteto o solo dorsal + nombre (hoy:
  dorsal si existe en la plantilla, hueco de foto si no).
- Nombre de usuario de Instagram del club y disponibilidad.
