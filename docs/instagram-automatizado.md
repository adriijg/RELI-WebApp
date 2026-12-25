# Instagram automatizado — hoja de ruta y estado

Acordado el 2026-12-25. La web de Real Lisiados F.S. se interconectará con
una cuenta de Instagram del club para publicar historias sola, sin entrar a
generar nada a mano. Las historias salen de una plantilla madre y de los
datos reales que ya viven en la web y en el scraping de la federación (FFM).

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

## Fase 1 — Motor de render en modo prueba (implementada)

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

## Fase 2 — Disparadores junto al scraping (pendiente)

- El scraping FFM importa partidos y horarios → se programan prepartido y
  «hoy jugamos».
- El scraping importa el acta con resultado y goleadores → sale el
  pospartido (victoria o derrota según toque).
- Se actualiza la clasificación → historia de clasificación con próxima
  jornada.
- Se cierran los votos del quinteto → historia de quinteto ideal.
- Si un dato cambia (p. ej. la hora), la historia pendiente se regenera
  antes de publicarse.
- El registro de la fase 1 evita publicar dos veces la misma historia.

### Prerrequisito

`FFM_DEVICE_ID` debe estar en el `.env` del NAS: sin él el scraping de
actas falla cerrado y el pospartido automático no tiene datos. Se obtiene
autorizando el dispositivo en la intranet Novanet de la FFM o copiando el
`device_id` de un navegador autorizado; se pega solo en el `.env` del NAS,
nunca por chat. Valorar rotarlo porque el anterior estuvo en el repo.

## Fase 3 — Cuenta y publicación automática (pendiente)

- Cuenta de Instagram del club (profesional) conectada para publicar
  historias y publicaciones.
- Publicación automática con el interruptor general como apagado de
  emergencia y el registro como historial de qué salió y cuándo.

## Extra futuro: IA

- Generador de imágenes con assets predefinidos (camiseta, escudo), solo
  para el admin, como extra para fondos especiales; el día a día va por
  plantilla con coste cero.
- Financiación prevista: los créditos mensuales de Gemini API incluidos en
  la suscripción Google AI Pro, con tope propio de imágenes/mes, tope de
  gasto del proyecto, recarga automática apagada y pruebas en modo simulado
  para que probar y desplegar cueste 0 €.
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
