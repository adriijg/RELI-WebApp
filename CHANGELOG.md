# Changelog — Real Lisiados WebApp

Todos los cambios notables de este proyecto están documentados en este archivo.
El formato se basa en [Keep a Changelog](https://keepachangelog.com/es-ES/1.1.0/).

**Esquema de versiones:** hasta la `1.12.27` se usó el patrón por fecha
`1.MM.DD` (mes y día de lanzamiento). Ese esquema se rompe al cambiar de
año —enero sería `1.1.x`, que parece anterior a `1.12.x`—, así que desde
la **2.0.0** (2026-12-27) se usa versionado semántico simple:

- **Primer número (mayor) — identidad visual:** la `2.x` es la identidad
  actual de la web. El rediseño de UI que Adrián planea para el próximo
  verano (limpieza y nueva identidad visual) será la **`3.0.0`**.
- **Número del medio (menor) — implementaciones:** funcionalidades
  nuevas, p. ej. `2.1.0` para publicar historias de Instagram.
- **Número de la derecha (parche) — bug fixes:** correcciones, p. ej.
  `2.0.1`, `2.0.2`…

El historial anterior a la 2.0.0 se conserva tal cual, con su numeración
por fecha.

---

## [2.3.0] — 2026-12-27

### 🧭 Panel admin rediseñado: lo semanal a un toque
- **Cuatro secciones** en vez de doce apartados planos: **Inicio**,
  **Partido**, **Instagram** y **Más**. En móvil, barra inferior fija
  con los cuatro huecos; en escritorio, menú lateral corto. Nada se ha
  eliminado: todo lo anterior sigue accesible, reorganizado.
- **Inicio** sustituye al Dashboard de contadores: próximo partido con
  hora y pabellón, botón grande **«Sincronizar con la federación»**,
  botón **«Meter resultado»** del último partido (avisando de que
  meterlo a mano suprime la historia automática de resultado), estado
  de la automatización de Instagram y últimas historias.
- **Partido** agrupa en pestañas Equipo / Grupo / Estadísticas lo que
  antes eran tres apartados (Partidos, Partidos de grupo y
  Estadísticas), reutilizando las pantallas actuales.
- **Instagram compacto:** historias en rejilla (dos columnas en móvil),
  selectores y registro de publicaciones plegados; la pantalla pasa de
  ~7.656 px a ~3.037 px de alto en móvil.
- **Más** agrupa Jugadores y Noticias, y dentro **Configuración**:
  Temporada y liga (temporadas y competiciones en una pantalla con
  pestañas), Sincronización (vista previa e historial), Usuarios y
  Correos.
- **Rutas antiguas redirigidas** a su nuevo sitio conservando la query
  (p. ej. `/admin/partidos?edit=<id>` → `/admin/partido?edit=<id>`),
  para no romper enlaces guardados.
- Incluye el arreglo **2.2.1** anti-retroactivos (PR #23, fusionado
  justo antes). El sistema de publicaciones (feed) pasa a futura
  `2.4.0`.
- Pendiente de verificar en producción: uso real desde el móvil tras
  un partido (sincronizar, meter resultado y publicar una historia).

---

## [2.2.1] — 2026-12-27

### 🐛 Automatización Instagram: nada de historias de partidos pasados
- Borde detectado al encender la automatización en modo prueba el
  2026-12-27 a las 20:45: el primer disparo generó «Nuevo horario» de
  un partido ya jugado ese día (J11, 16:00) porque no existía registro
  previo de ese horario. Quedó en dry-run, inofensivo, pero no debe
  pasar ni reutilizarse.
- **Nuevo horario/horario actualizado, previa y hoy jugamos solo actúan
  para partidos futuros:** un horario de un partido ya jugado o en
  curso no genera historia.
- **Un registro dry-run solo pasa a publicación real si sigue
  vigente** (partido aún futuro, o resultado/clasificación/quinteto de
  la jornada vigente dentro de su ventana). Si está caducado se marca
  `DISCARDED` en la siguiente evaluación y nunca se publica; en
  particular, el dry-run de nuevo horario de la J11 del 2026-12-27
  queda descartado e inofensivo tras desplegar este arreglo.
- Tests de regresión: horario de partido pasado/en curso no dispara,
  dry-run caducado y el caso J11 se descartan sin publicar, y un
  dry-run vigente sí se reutiliza al desactivar el modo prueba.

---

## [2.2.0] — 2026-12-27

### 🤖 Automatización de historias con el scraping
- **Disparadores automáticos** según la definición cerrada con Adrián:
  **nuevo horario** cuando el scraping publique la hora/pabellón del
  próximo partido (y **horario actualizado** si cambia después, la clave
  incluye fecha y pabellón), **previa** 24 h antes, **hoy jugamos** 2 h
  antes, **resultado** en cuanto el scraping detecte el marcador final,
  **clasificación** tras la pasada del lunes con la jornada completa y
  **quinteto** el viernes por la mañana. Se evalúan tras cada
  sincronización FFM y cada 15 minutos (los que dependen de la hora).
- **Si Adrián mete el resultado a mano, no sale automática:** la sube él
  con el botón. El partido queda marcado
  (`matches.result_entered_manually`) y el disparo automático de ese
  partido queda suprimido aunque luego llegue por scraping. La
  sincronización manual de los domingos sigue contando como scraping.
- **Render en servidor:** el backend dibuja las siete historias
  1080×1920 sin navegador (Java2D, mismas fuentes Anton/Archivo Narrow
  y mismo escudo que el panel, reutilizados del panel, sin duplicar binarios), salida JPEG calidad 0.92. Plantilla nueva
  **«Nuevo horario»** también en el panel, con descarga, dry-run y
  publicar como las demás.
- **Seguridad:** nace **apagada** (interruptor en el panel) y en **modo
  prueba** (`INSTAGRAM_DRY_RUN=true`: genera, sube a Supabase, crea el
  contenedor en Meta y registra, sin publicar). Solo publica de verdad
  con el interruptor encendido **y** el dry-run desactivado.
  Anti-duplicado siempre: una historia ya publicada a mano o automática
  no se repite; un intento fallido se reintenta y un dry-run pasa a real
  al desactivar el modo prueba reutilizando su registro.
- **Migración:** `scripts/migrations/2026-12-27-instagram-nuevo-horario.sql`
  recrea la constraint de tipos con `NUEVO_HORARIO` y añade la columna
  de resultado manual. Aplicarla en producción al desplegar.
- El sistema de publicaciones (feed) pasa a futura `2.4.0` (la `2.3.0` es el rediseño del panel admin).
- Pendiente de verificar en producción: observar una jornada en modo
  prueba con el interruptor encendido antes de publicar de verdad.

---

## [2.1.0] — 2026-12-27

### 📸 Publicar historias de verdad desde el panel
- **Botón «Publicar historia»** en cada historia real del panel admin →
  Instagram, junto al de la prueba dry-run. Pide confirmación («Se
  publicará ahora en @reallisiados y será visible 24 horas») y hace el
  flujo completo: JPEG → Supabase (`images/instagram/`) → contenedor de
  historia en Meta → espera a `FINISHED` → `media_publish`. Queda
  registrado en `instagram_publications` como `PUBLISHED` con fecha,
  contenedor, identificador del medio publicado y URL de la imagen.
- **Anti-doble-publicación:** si la misma historia (tipo + partido o
  jornada) ya se publicó, el backend responde 409 sin llamar a Meta y el
  panel pregunta expresamente si se quiere publicar otra vez
  (`force=true`).
- Si Meta deja el contenedor en error, no se publica nada y el intento
  queda registrado como `FAILED`.
- Es publicación **manual**: los disparadores automáticos junto al
  scraping siguen sin montar y el interruptor de automatización sigue
  apagado por defecto. `INSTAGRAM_DRY_RUN=true` protege esa
  automatización futura, no el botón manual con confirmación.
- **Verificado en producción el 2026-12-27 por la tarde:** tras
  desplegar la 2.1.0, Adrián pulsó «Publicar historia» en el panel
  admin y confirmó «funciona!!». Primera historia real publicada desde
  la web en @reallisiados; cadena completa verificada hasta
  `media_publish`.

---

## [2.0.0] — 2026-12-27

Hito: la web del club se conecta con Instagram de verdad. Incluye todo lo
de la `1.12.27` de este mismo día (scraping automático ligero, correos
fiables y prueba dry-run) y el arreglo posterior de la constraint de
estados. A partir de aquí manda el esquema semántico explicado arriba.

### 📸 Automatización de Instagram (arranque)
- **App de Meta creada y cuenta conectada:** app RELI-WebApp en Meta for
  Developers, cuenta @reallisiados vinculada como evaluadora y token de
  usuario del sistema (sin caducidad) guardado en el `.env` del NAS,
  verificado contra la API de Meta (cuenta responde, límite de
  publicación 0/100 en 24 h). Nunca por chat ni en el frontend.
- **Prueba dry-run desplegada en producción:** botón «Probar publicación
  (dry-run)» en el panel admin → Instagram. Exporta la historia como
  JPEG, el backend la sube a Supabase (`images/instagram/`, intermediario
  porque Meta descarga la imagen desde una URL pública, no acepta la
  subida directa del archivo), crea el contenedor de historia en Meta y
  **se para antes de publicar, siempre**. Verificado: despliegue en el
  NAS, backend sano, endpoint protegido (401 sin sesión) y tests
  (backend 108/108, frontend 16/16, CI en verde). **Verificado en
  producción el 2026-12-27 a las 18:36 CET:** Adrián pulsó el botón
  desde el móvil en la historia «Hoy jugamos» (J11 vs Aquí No Hay
  Quien Marque F.S.) y el panel respondió «Prueba correcta: Meta creó
  el contenedor y la imagen le vale. No se ha publicado nada; el
  contenedor caduca en 24 horas. Contenedor en Meta: FINISHED».
  Cadena completa probada: canvas → JPEG → backend en el NAS →
  Supabase (`images/instagram/`) → contenedor de historia en Meta
  `FINISHED`, sin publicar. (El primer intento había fallado al
  guardar el registro por la constraint de estados, ver abajo.)
- **Arreglo de la constraint de estados:** `ddl-auto=update` no actualiza
  check constraints existentes; migración aplicada en producción y
  guardada en
  `scripts/migrations/2026-12-27-instagram-publications-status-dry-run.sql`.
- **Panel admin en escritorio:** la vista previa de historias ya no ocupa
  todo el ancho de la tarjeta (se veía enorme en ordenador); altura
  limitada y ancho 9:16. En móvil, como estaba.
- **Siguientes pasos:** publicar de verdad y disparadores automáticos
  junto al scraping FFM, pendientes del sí de Adrián (interruptor
  apagado hasta entonces); sistema de publicaciones (feed) además de
  historias como futura `2.1.0`.

## [1.12.27] — 2026-12-27

### 📸 Instagram: prueba dry-run contra Meta (sin publicar)
- **Botón «Probar publicación (dry-run)»** en cada historia real del panel admin → Instagram: exporta el canvas como JPEG (Instagram no acepta PNG para publicar), el backend lo sube a Supabase (`images/instagram/`) y crea el contenedor de historia en Meta (`media_type=STORIES`), esperando a que quede `FINISHED`. **Se para antes del paso que publica, siempre**: el cliente de Meta ni siquiera tiene método de publicación, así que en Instagram no aparece nada y el contenedor caduca solo a las 24 horas.
- **Por qué Supabase de intermediario:** la API de Meta no acepta que le subamos el archivo; se le pasa una URL pública y son sus servidores quienes descargan la imagen. Se reutiliza el bucket `images` que ya tiene la web, subiendo desde el backend con la clave de servidor (nunca desde el navegador). La imagen de la prueba queda en una URL pública de Supabase: quien tenga el enlace puede verla, aunque no se publique en Instagram.
- **Configuración:** `INSTAGRAM_ACCESS_TOKEN`, `INSTAGRAM_USER_ID` e `INSTAGRAM_DRY_RUN` en el `.env` del NAS (token de usuario del sistema de la app Meta RELI-WebApp, sin caducidad; nunca por chat ni en el frontend). Sin token o sin ID, el endpoint responde 503 claro y no sube nada. Al desplegar hay que recrear el contenedor backend para que recargue el `env_file` (un `docker restart` no basta).
- **Registro:** cada intento queda en `instagram_publications` con estado `DRY_RUN` (o `FAILED` si Meta/Supabase rechazan), URL de la imagen, ID y estado del contenedor, y sin fecha de publicación. Columnas nuevas vía `ddl-auto=update`.
- **Arreglo tras el primer intento (2026-12-27):** la prueba falló al guardar el registro porque la check constraint `instagram_publications_status_check` de producción era anterior al nuevo estado `DRY_RUN` y `ddl-auto=update` **no actualiza check constraints existentes** (la imagen sí subió a Supabase; no se creó contenedor en Meta ni se publicó nada). Migración aplicada en producción y guardada en `scripts/migrations/2026-12-27-instagram-publications-status-dry-run.sql`: recrea la constraint con todos los estados del enum. Lección: al añadir un valor a un enum, su constraint se migra a mano.
- **Panel en escritorio:** la vista previa ya no ocupa todo el ancho de la tarjeta (en ordenador se veía enorme y obligaba a bajar muchísimo): altura limitada y ancho acorde al formato 9:16, centrada sobre fondo oscuro. En móvil se mantiene como estaba.
- **Verificación:** tests nuevos `InstagramDryRunServiceTest` (4: contenedor creado y `FINISHED` sin publicar, 503 sin configuración sin subir nada, fallo de Meta registrado como `FAILED`, y cliente Meta con Bearer + URL pública sin llamar nunca a publicar); suite backend completa **108/108 en verde**, tests de historias frontend 16/16, build y lint frontend (0 errores; 4 warnings previos ajenos). Sin prueba real contra Meta todavía: eso llega tras fusionar, desplegar y pulsar el botón en el panel.
- **Siguientes pasos:** fusionar y desplegar, recrear el backend en el NAS, pulsar «Probar publicación (dry-run)» en una historia real y comprobar que responde contenedor `FINISHED` sin que aparezca nada en @reallisiados. Después, fase 2: disparadores junto al scraping FFM con el interruptor apagado y el sí de Adrián antes de la primera publicación real.

### 📧 Correos fiables y alertas al admin
- **Verificación de cuentas que no se pierde:** el correo de verificación (y el de recuperación) se envía **después del commit** que guarda el token, con reintentos y resultado comprobado; si SMTP falla tras los reintentos, el token sigue válido, el usuario puede pedir otro correo y se alerta al admin. Reenvíos con **cooldown de 60 s** (`EMAIL_RESEND_COOLDOWN_SECONDS`): el enlace anterior sigue válido y no se bombardea el buzón. Si el correo está desactivado, la API lo dice claro (503) en vez de prometer un correo que nunca llegará, sin revelar si la cuenta existe.
- **Aviso de horario sin flag quemado:** `scheduleNotifiedAt` solo se marca cuando SMTP acepta el correo para **todos** los usuarios verificados; si falla, queda sin marcar, se reintenta en el siguiente chequeo y se alerta al admin. Se guardan la fecha/sede avisadas (`schedule_notified_date/location`, columnas nuevas vía `ddl-auto=update`): si la federación **cambia hora o sede** después, se re-avisa con asunto «Cambio de horario»; sin datos nuevos no se manda nada. Los partidos avisados antes de este cambio adoptan su horario actual sin reenviar a todo el mundo.
- **Sede que llega tarde:** el chequeo automático de horarios ya no se detiene solo con la hora real: sigue chequeando a diario hasta que también haya sede, porque el aviso necesita ambas y si no, no saldría nunca.
- **Alertas solo para el admin** (`AdminAlertService`, una por incidente, no por reintento; se limpian cuando el problema se resuelve): scraping automático que falla, Novanet que rechaza el dispositivo (error 10005 o falta `FFM_DEVICE_ID`), **martes y sigue sin datos** (resultados incompletos u horario/sede sin publicar, evaluado tras el chequeo de ese día) y correos que no salen. Destinatario: `ADMIN_ALERT_EMAIL` si se define; si no, la cuenta del club (`GMAIL_USER`) y los usuarios ADMIN verificados.
- **Verificación:** tests nuevos `EmailReliabilityTest` (12: reintentos/fallo SMTP, token tras commit, cooldown, correo desactivado 503, alerta si no sale, flag solo con SMTP confirmado, sin datos no hay correo, re-aviso ante cambio, sede tardía, adopción legacy sin reenvío y deduplicación de alertas); suite backend completa **104/104 en verde**. Sin correos reales para probar.
- **Siguientes pasos:** comprobar el lunes 28 a las 09:00 la primera ejecución del nuevo flujo en `ffm_sync_runs`; cuando la federación publique el horario del próximo partido, confirmar que el aviso llega y que `schedule_notified_at` se marca solo tras el envío. Opcional: definir `ADMIN_ALERT_EMAIL` en el `.env` del NAS si las alertas deben ir a otra cuenta distinta de la del club. Pendientes RELI conocidos sin cambios: job Python en CI, fase 2 de Instagram ligada a los chequeos.

### ⚽ Scraping automático ligero (una jornada por chequeo)
- **Adiós a la pasada total automática:** antes el programado (lunes/jueves) redescargaba todas las jornadas de cada competición (~52 peticiones). Ahora cada chequeo pide como mucho **una jornada por competición** (~3 peticiones: sesión + login + jornada), y si ya está todo en BD no pide nada.
- **Nuevo flujo (hora peninsular, `Europe/Madrid` explícita en los crons):** lunes 09:00 resultados de la jornada del fin de semana; si la federación devuelve nulo o incompleto, reintento el lunes 17:00 y, si aún faltan, cada mañana de martes a sábado. Los horarios de la siguiente jornada se chequean a diario (martes-sábado 09:00) hasta que estén publicados; en cuanto hay hora real en BD dejan de pedirse. **El domingo no hay nada automático**: la sincronización tras el partido se sigue pidiendo a mano desde el panel.
- **Ventanas de seguridad:** resultados solo dentro de los 4 días siguientes al partido y horarios solo si el próximo partido es en 10 días o menos (parones y fin de temporada no generan peticiones). Si la siguiente jornada aún no existe en BD, el chequeo la crea al traerla.
- **Puerta única educada (`FfmPoliteGate`):** automático, manual por jornada/partido, actas e importación de acta comparten cerrojo (nunca dos trabajos contra Novanet a la vez; el chequeo automático se salta si hay una importación en curso) y pausa de cortesía de 2,5 s + jitter entre peticiones, como ya hacían las actas. La sincronización total manual se queda como estaba, sin pausa (con ella tardaría más de un minuto).
- **Configuración:** desaparece `FFM_SYNC_CRON`; crons ajustables con `FFM_SYNC_CRON_MONDAY_MORNING`, `FFM_SYNC_CRON_MONDAY_AFTERNOON` y `FFM_SYNC_CRON_DAILY`. `FFM_SYNC_ENABLED=false` sigue apagándolo todo.
- **Verificación:** tests nuevos `FfmScheduledSyncTest` (decisiones de chequeo, crons sin domingo con zona Europe/Madrid, puerta compartida/pausa y chequeo que no pide nada si ya está todo); suite backend completa **92/92 en verde**. Sin scraping real contra Novanet para probar.
- **Siguientes pasos:** comprobar el lunes 28 a las 09:00 la primera ejecución del nuevo flujo en `ffm_sync_runs` (resultados de la jornada del finde) y que el chequeo de horarios se detiene solo cuando la federación publique la hora. Pendientes RELI conocidos sin cambios: gestor de correos (contraseña de aplicación de Gmail), job Python en CI, fase 2 de Instagram ligada a estos chequeos.

## [1.12.26] — 2026-12-26

### 📸 Instagram automatizado (fase 1)
- **Motor de historias en modo prueba:** nueva sección **Instagram** en el panel admin con las seis plantillas B «cartel brutalista» (prepartido, hoy jugamos, victoria, derrota/empate, quinteto ideal y clasificación) renderizadas a 1080×1920 en canvas con datos reales de la web (partidos, goleadores del detalle, tally del quinteto y clasificación). Descarga en PNG y registro de vistas previas. **No se publica nada todavía.**
- **Registro e interruptor:** backend con `instagram_publications` (deduplicado por clave) e interruptor general en `instagram_automation_config`, **apagado por defecto**, en `/api/admin/instagram/*` solo ADMIN. Todo `/api/admin/**` queda ahora cerrado a rol ADMIN también en GET.
- **Hoja de ruta:** fases 2 (disparadores junto al scraping FFM) y 3 (cuenta del club y publicación automática) documentadas en `docs/instagram-automatizado.md`. Prerrequisito de la fase 2: `FFM_DEVICE_ID` en el `.env` del NAS.
- **Las seis plantillas siempre visibles:** victoria y derrota/empate tienen ahora selectores independientes filtrados por tipo de resultado. Si aún no existe un caso real de un tipo (p. ej. ninguna derrota/empate), la tarjeta muestra una vista previa de ejemplo claramente marcada —insignia «Ejemplo», aviso en la tarjeta y sello «EJEMPLO · NO PUBLICAR» pintado en la propia imagen— que se puede descargar pero nunca registrar ni publicar. La regla «si faltan datos, no publica» sigue intacta para las historias reales.
- **Verificación:** tests de datos de historias (`npm test`, 16/16), lint/build frontend y test de integración backend del controlador de Instagram en CI.
- **Estado y siguientes pasos documentados:** `docs/instagram-automatizado.md` recoge el estado real a 2026-12-26 (fase 1 desplegada, PR #10 `cfe1e7e` y PR #12 `07b891a`, CD del NAS verificado, interruptor apagado y nada publicado), que las imágenes de fase 1 se generan en el navegador y no se almacenan en servidor (en BD solo el registro para deduplicar; en fase 3 harán falta URLs públicas en el bucket `images` de Supabase), los siguientes pasos en orden (`FFM_DEVICE_ID` en el NAS y prueba real de acta, disparadores junto al scraping, cuenta profesional y publicación automática, decisiones pendientes) y los pendientes RELI conocidos (job Python en CI, gestor de correos, login Google/sync FFM sin probar extremo a extremo, Cloudflare/Cache-Control futuro).

### 🎨 Panel admin
- **Selector de fecha flotante:** el calendario del `DateTimePicker` ahora se abre como capa flotante por encima del formulario, sin empujar los campos de debajo. Se cierra al tocar fuera, con Escape o con Aceptar, se abre hacia arriba si no cabe debajo y no se sale de pantalla en móvil.
- **Selector de fecha y hora propio:** los campos de fecha/hora del panel (fecha de publicación de noticias, fecha de partidos y de partidos de grupo, hora y el editor inline de competición) ya no usan el selector nativo del navegador, que desentonaba con el diseño. Nuevo componente `DateTimePicker` acorde al tema oscuro/rojo del club: calendario en español con el día elegido en rojo y hoy marcado en dorado, navegación de mes, hora y minutos integrados y botones Hoy/Borrar/Aceptar. Mantiene exactamente los mismos formatos de valor (`YYYY-MM-DDTHH:mm`, `YYYY-MM-DD`, `HH:mm`), sin cambios de lógica ni de datos.

## [1.12.25] — 2026-12-25

### 🐛 Corregido
- **Subida de imágenes con clave nueva de Supabase:** las claves `sb_secret_...` no son JWT y Storage las rechaza si van en `Authorization: Bearer` ("Invalid Compact JWS", que salía como error 502 en el panel). Ahora el backend las envía solo en el header `apikey`, como indica Supabase; la legacy `service_role` (JWT) sigue yendo en ambos headers. Los errores de Storage quedan registrados en el log con su código y mensaje.

### 🛡️ Seguridad (P0 auditoría)
- **Cuentas Google:** la contraseña ya no se deriva del `sub` de Google. Las cuentas nuevas/vinculadas solo con Google nacen con contraseña aleatoria y `passwordLoginEnabled=false`; al vincular una cuenta local **no verificada** su contraseña se invalida (pre-hijacking) y las cuentas Google antiguas con contraseña derivada se rotan en el siguiente login con Google. El login con contraseña se rehabilita solo con reset por email o fijándola desde admin. Ya no se loguea el `sub`.
- **Supabase Storage:** la subida de imágenes ya no va directa desde el navegador con la anon key. Ahora pasa por el backend (`POST /api/admin/images`, solo rol ADMIN), que valida tipo real por magic bytes (PNG/JPG/WEBP/GIF, máx. 5 MB, sin SVG) y sube con la `service_role` key del entorno del servidor. Bucket `images` cerrado a anónimos: sin políticas INSERT/DELETE para `anon`, límite 5 MB y MIME solo de imagen; la lectura sigue pública. RLS de tablas ya estaba activado (15/15, sin políticas para `anon`). Requiere `SUPABASE_SERVICE_ROLE_KEY` en el `.env` del NAS; sin ella la subida falla cerrada (503).
- **FFM_DEVICE_ID:** retirado el device-id hardcodeado de código y docs; ahora es obligatorio en el entorno (`.env` del NAS) y se pasa al script Python hijo.

### ⚽ Scraping fail-closed (P0 auditoría)
- Corregido `NameError` por `unicodedata` sin importar en `scripts/ffmadrid_acta.py`, que rompía toda acta con plantilla/goles. Añadidos tests Python (`scripts/tests/`). El job Python en CI queda pendiente de añadir a mano en `.github/workflows/ci.yml` (la GitHub App no tiene permiso de workflows).
- El importador de actas ya no adivina: sin LISIADOS inequívoco, con plantilla insuficiente, jornada distinta o rival que no casa, **no importa nada**. `find_match` ya no devuelve el primer partido de la jornada.
- Listado de actas por jornada: el CodActa sale del bloque de cada partido, no por posición. Sync FFM: 0 partidos/0 nuestros es error, no éxito.
- Importación de acta: lock global (409 si ya hay una), timeout de 120 s con cancelación del proceso y sin transacción BD abierta mientras corre el script.

### 💻 Verificación
- Python: `python -m unittest discover -s scripts/tests` — 5/5.
- Frontend: `npm run build` correcto.
- Backend: tests nuevos `UserServiceGoogleAuthTest`, `ImageStorageServiceTest` y `AdminImageControllerIntegrationTest` (admin puede subir, usuario/anónimo no, tipo y tamaño rechazados); la suite completa corre en CI (sin salida a Maven Central desde el entorno de desarrollo).

## [1.12.13] — 2026-12-13

### ⭐ Quinteto ideal del año
- **Corrección de nombres en el ranking:** algunos jugadores salían como un número (ID de base de datos) en vez de con su nombre. La causa era doble: el backend (`QuintetRankDTO`) solo devolvía `playerId` y votos, y el frontend resolvía el nombre buscando en la lista de convocados de la jornada actual, por lo que quien acumulaba votos de jornadas anteriores sin estar convocado esa semana caía en el fallback con el ID.
  - `QuintetRankDTO` ahora incluye `name`, `nickname` y `position`, con factory `of(Player, votes)`.
  - `QuintetVoteService` resuelve los jugadores del ranking en lote con `findAllById` (antes hacía un `findById` por jugador en el tally de temporada, N+1), tanto en el tally de jornada como en el de temporada.
  - `QuintetPage.jsx` usa `nickname`/`name`/`position` del backend, con la lista local solo como respaldo, y compara IDs como string.
  - Añadido test de regresión `QuintetRankDTOTest`.

### 📧 Correos y notificaciones (Gmail SMTP)
- **Diagnóstico del gestor de correos:** si `EMAIL_ENABLED` no es `true`, `EmailService.send()` retornaba en silencio y el envío parecía caído sin dejar rastro. Añadido `log.warn` en ese retorno para que quede constancia en logs. Revisar en el panel admin el estado de correos (`GET /api/admin/emails/status` y `POST /api/admin/emails/test`): si sale desactivado/no configurado, faltan variables en el `.env` del NAS (`EMAIL_ENABLED`, `GMAIL_USER`, `GMAIL_PASSWORD`); si el test devuelve error 535, la contraseña de aplicación de Gmail está revocada o caducada y hay que regenerarla.

### 💻 Verificación
- Frontend: `npm run build` y `npm run lint` correctos (4 warnings preexistentes).
- Backend: `./mvnw test` con JDK 21 — 66 de 66 tests en verde (incluido `QuintetRankDTOTest`). Desplegar frontend y backend a la vez, porque el front nuevo espera los campos nuevos del ranking (degrada bien si el backend es el antiguo).

## [1.11.16] — 2026-11-16

### 🛡️ Protección de datos manuales
- **Blindaje de partidos manuales (`manual = true`):**
  - Añadido el campo `manual` a las entidades `Match` y `NeutralMatch` y a sus respectivos DTOs.
  - Al crear o editar un partido desde el panel de administración, se marca automáticamente como `manual = true`.
  - La sincronización automática y manual de FFM (`FfmSyncService`) respeta íntegramente los partidos marcados como manuales y **nunca sobrescribe** sus fechas, horarios, sedes o marcadores.
  - Añadido toggle visual e indicador de estado "Manual" en las vistas de administración [MatchesAdmin.jsx](file:///e:/Proyectos/RELI-WebApp/reli-frontend/src/pages/admin/MatchesAdmin.jsx) y [GroupMatchesAdmin.jsx](file:///e:/Proyectos/RELI-WebApp/reli-frontend/src/pages/admin/GroupMatchesAdmin.jsx).

### ⚽ Scraping y actas (FFMadrid / Novanet)
- **Corrección de marcadores cruzados:**
  - Se aisló la extracción de resultados bloque a bloque (`portlet-body body_fed` / `<!--loop de partidos`) en [FfmSyncService.java](file:///e:/Proyectos/RELI-WebApp/api-backend/src/main/java/es/adri/demo/service/FfmSyncService.java) y [scripts/ffmadrid.py](file:///e:/Proyectos/RELI-WebApp/scripts/ffmadrid.py). Evita que un partido sin resultado tome el marcador del siguiente partido de la jornada.
  - Añadido test unitario de regresión (`parseJornadaDoesNotStealScoreFromNextMatch`).
- **Importación segura de actas:**
  - En [scripts/ffmadrid_acta_import.py](file:///e:/Proyectos/RELI-WebApp/scripts/ffmadrid_acta_import.py), se filtra exclusivamente la plantilla del Real Lisiados (código `1000128`), ignorando al rival y casando a los jugadores por nombre y apellidos normalizados.
  - Se preservan las asistencias y los MVPs introducidos manualmente al reimportar el acta federativa.
- **Soporte para verificación de dispositivo (error 10005 Novanet):**
  - Adaptados `FfmSyncService.java`, `FfmActaService.java` y `scripts/ffmadrid.py` para soportar `deviceid` persistente (`FFM_DEVICE_ID`), permitiendo autenticar con dispositivos de confianza del club.

### 📧 Correos y notificaciones (Gmail SMTP)
- **Corrección de credenciales SMTP en despliegue:**
  - Sincronizada la contraseña de aplicación de Gmail (16 caracteres) en `nas-deploy/.env` para evitar caídas de autenticación (`BadCredentials`) en el NAS.
- **Timeouts de conexión SMTP:**
  - Añadidos timeouts de 5000 ms (`connectiontimeout`, `timeout`, `writetimeout`) en [application.properties](file:///e:/Proyectos/RELI-WebApp/api-backend/src/main/resources/application.properties) para evitar hilos bloqueados ante caídas o lentitud de red.
- **Diagnóstico mejorado en panel admin:**
  - En [AdminEmailController.java](file:///e:/Proyectos/RELI-WebApp/api-backend/src/main/java/es/adri/demo/controller/AdminEmailController.java), los endpoints de prueba de correo devuelven el detalle exacto del servidor SMTP (HTTP 502) en lugar de un error interno genérico.

### 💻 Entorno y compilación
- **Soporte en IDEs y null analysis:**
  - Desactivado el análisis estricto de nulos en `.vscode/settings.json` (`"java.compile.nullAnalysis.mode": "disabled"`).
  - Añadidos constructores canónicos explícitos en `Match`, `MatchDTO`, `MatchRequestDTO` y `NeutralMatchDTO` para eliminar cualquier ambigüedad en Eclipse/VS Code.
- **Verificación completa:**
  - Backend: 64 de 64 tests de integración y unitarios pasando en verde (`mvnw test`).
  - Frontend: `npm run build` compilando limpio en 2.5s.
