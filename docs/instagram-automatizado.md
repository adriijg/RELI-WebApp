# Instagram automatizado — hoja de ruta y estado

Acordado el 2026-12-25. La web de Real Lisiados F.S. se interconectará con
una cuenta de Instagram del club para publicar historias sola, sin entrar a
generar nada a mano. Las historias salen de una plantilla madre y de los
datos reales que ya viven en la web y en el scraping de la federación (FFM).

**Estado a 2026-12-27:** fase 1 desplegada en producción y verificada tras
el CD del NAS. La automatización por disparadores (**2.2.0**) está
montada en rama/PR, pendiente de fusionar y desplegar; nace **apagada y
en modo prueba**, así que desplegarla no publica nada solo. La cuenta del club ya es profesional, está conectada a la
app Meta «RELI-WebApp» (caso de uso de Instagram, inicio de sesión
unificado) y el token de usuario del sistema —sin caducidad— vive solo en
el `.env` del NAS; verificado contra la API que @reallisiados responde.
La prueba dry-run (abajo) está fusionada, desplegada y **verificada en
producción el 2026-12-27 a las 18:36 CET**: contenedor de historia en
Meta `FINISHED` sin publicar nada. El botón manual de publicar historia
de verdad (**2.1.0**) está desplegado y **verificado en producción el
2026-12-27 por la tarde**: Adrián pulsó «Publicar historia», confirmó
«funciona!!» y salió la primera historia real desde la web en
@reallisiados, con la cadena completa verificada hasta `media_publish`.

## Plantilla elegida

Dirección B «cartel brutalista»: bloques rojo/negro con dorado de la corona,
tipografía condensada enorme, cortes diagonales y marcador gigante. Familia
completa aprobada:

- Nuevo horario (al publicarse la hora/pabellón; horario actualizado si cambia)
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

Para publicar sí hace falta guardar cada imagen con URL pública, porque
Instagram descarga la imagen desde internet para publicarla. Se usa el
bucket `images` de Supabase que ya tiene la web, carpeta `instagram/`,
subiendo desde el backend con la clave de servidor (nunca desde el
navegador con la anon key).

## Prueba dry-run contra Meta (verificada en producción, sin publicar)

Botón **«Probar publicación (dry-run)»** en cada historia real del panel.
El flujo, en lenguaje normal:

1. La historia se dibuja en el navegador (canvas 1080×1920, no HTML/CSS) y
   se exporta como **JPEG** — Instagram no acepta PNG para publicar.
2. El backend sube ese JPEG a Supabase (`images/instagram/`). Supabase es
   el intermediario porque la API de Meta **no acepta que le subamos el
   archivo**: se le pasa una URL pública y son sus servidores quienes
   descargan la imagen. Servirla desde el NAS expondría la casa y
   dependería de su conexión; Supabase ya aloja las imágenes de la web.
   Ojo: la imagen queda en una URL pública; quien tenga el enlace puede
   verla aunque no se publique en Instagram.
3. El backend crea el contenedor de historia en Meta
   (`POST /{ig-user-id}/media`, `media_type=STORIES`, Graph v27, token
   solo desde el entorno) y consulta su estado hasta `FINISHED`, `ERROR`
   o timeout acotado.
4. **Ahí se para.** El servicio dry-run nunca llama al paso que publica,
   aunque `INSTAGRAM_DRY_RUN` sea false. El contenedor caduca solo a las
   24 horas y en Instagram no aparece nada. Verificado en producción el
   2026-12-27 18:36 con la historia «Hoy jugamos» de la J11.
5. El intento queda registrado en `instagram_publications` con estado
   `DRY_RUN` (o `FAILED`), URL de la imagen, ID y estado del contenedor,
   sin fecha de publicación.

Configuración en el `.env` del NAS: `INSTAGRAM_ACCESS_TOKEN`,
`INSTAGRAM_USER_ID`, `INSTAGRAM_DRY_RUN=true`. Sin token o sin ID el
endpoint responde 503 y no sube nada. Tras desplegar hay que **recrear**
el contenedor backend para que recargue el `env_file`.

Ojo con la base de datos: Hibernate (`ddl-auto=update`) crea columnas
nuevas, pero **no actualiza las check constraints que ya existen**. El
primer intento de dry-run (2026-12-27) falló al insertar con estado
`DRY_RUN` porque la constraint de producción era anterior a ese valor del
enum. Se arregló recreando la constraint con la migración
`scripts/migrations/2026-12-27-instagram-publications-status-dry-run.sql`
(aplicada en producción ese mismo día). Al añadir un valor a un enum,
su constraint se migra a mano.

En escritorio la vista previa del panel ya no ocupa todo el ancho de la
tarjeta: altura limitada y ancho 9:16, para no tener que bajar media
pantalla por historia. En móvil se mantiene como estaba.

## Publicar una historia de verdad (2.1.0, manual)

Botón **«Publicar historia»** en cada historia real del panel admin →
Instagram, junto al de la prueba dry-run. Cómo funciona:

1. El panel pide confirmación expresa: «Se publicará ahora en
   @reallisiados y será visible 24 horas». Sin ese sí no se envía nada.
2. Mismo flujo que el dry-run (JPEG → Supabase `images/instagram/` →
   contenedor en Meta → espera a `FINISHED`) y, solo si el contenedor
   está listo, el backend llama a
   `POST /{ig-user-id}/media_publish` con el `creation_id`. Si Meta deja
   el contenedor en error, no se publica nada y el intento queda
   registrado como `FAILED`.
3. El registro queda en `instagram_publications` como `PUBLISHED`, con
   fecha de publicación, contenedor, identificador del medio publicado
   (`media_id`) y URL de la imagen.
4. **Anti-doble-publicación:** si la misma historia (misma clave, p. ej.
   `HOY_JUGAMOS:match:16`) ya consta como `PUBLISHED`, el backend
   responde **409** sin subir nada ni llamar a Meta. El panel pregunta
   «¿Publicarla otra vez?» y solo repite si el admin lo confirma
   (`force=true`).
5. Endpoint: `POST /api/admin/instagram/publications/publish`, solo rol
   ADMIN. Sin token/ID en el entorno responde 503 y no sube nada.

Es publicación **manual**, historia a historia. `INSTAGRAM_DRY_RUN=true`
en el `.env` protege la automatización futura (disparadores del
scraping), que sigue sin montar y con el interruptor apagado por
defecto; no bloquea este botón, porque detrás hay un admin confirmando
en pantalla. **Verificado en producción el 2026-12-27 por la tarde:**
tras desplegar la 2.1.0, Adrián pulsó «Publicar historia» en el panel
admin y confirmó «funciona!!»; primera historia real publicada desde
la web en @reallisiados.

## Automatización con el scraping (2.2.0)

Definición cerrada con Adrián el 2026-12-27. En lenguaje normal:

- **Nuevo horario:** cuando el scraping publique por primera vez la hora
  y el pabellón del próximo partido, historia con día, hora y pabellón.
  Si la federación lo cambia después, sale otra de **horario
  actualizado** (la clave de deduplicación incluye fecha/hora y
  pabellón, así que un cambio es una historia nueva y el mismo horario
  no se repite).
- **Previa:** 24 horas antes del partido con horario confirmado.
- **Hoy jugamos:** 2 horas antes.
- **Resultado:** en cuanto el scraping detecte el marcador final, con
  goleadores si ya están en las estadísticas. **Excepción expresa de
  Adrián: si mete el resultado a mano en la web, no se sube automática;
  la sube él con el botón.** Al guardar un resultado desde el panel, el
  partido queda marcado (`matches.result_entered_manually`) y el disparo
  automático de ese partido queda suprimido para siempre, aunque luego
  el scraping traiga el mismo resultado. Su sincronización manual de los
  domingos sigue contando como scraping: los datos vienen de la
  federación, no tecleados.
- **Clasificación:** tras la pasada del lunes, solo con la jornada
  completa (nuestro partido y todos los neutros con resultado); margen
  hasta el miércoles si el lunes faltaban datos.
- **Quinteto:** viernes por la mañana (desde las 09:00), con el tally
  de votos de la última jornada jugada.

Cómo se evalúa: tras cada sincronización FFM (nuevo horario y resultado
dependen de datos recién traídos) y cada 15 minutos
(`InstagramAutomationScheduler`, hora Europe/Madrid) para los
disparadores que dependen de la hora. Cada disparo comprueba
interruptor, modo prueba y anti-duplicado antes de actuar, y registra el
intento en `instagram_publications` con clave `AUTO:<historia>`. Si
Adrián ya publicó esa historia a mano, la automatización la salta. Un
intento `FAILED` se reintenta en la siguiente evaluación; un registro
en dry-run pasa a publicación real al desactivar el modo prueba,
reutilizando la misma fila, **solo si sigue vigente** (2.2.1).

**Regla anti-retroactivos (2.2.1):** nuevo horario/horario actualizado,
previa y hoy jugamos solo actúan para partidos futuros; un horario de
un partido ya jugado o en curso no genera historia. Borde real: al
encender el modo prueba el 2026-12-27 a las 20:45 salió el «Nuevo
horario» de la J11 jugada ese día a las 16:00 porque no había registro
previo. Además, un registro dry-run caducado (partido ya pasado o
fuera de la ventana de su tipo: nuevo horario 14 días, previa 24 h,
hoy jugamos 2 h, resultado 4 días, clasificación 5 días, quinteto
7 días) se marca `DISCARDED` en la siguiente evaluación y nunca se
publica al desactivar el dry-run; ese registro de la J11 queda así
descartado e inofensivo.

### Render en servidor

La automatización no tiene navegador: el backend dibuja las siete
historias 1080×1920 él solo con Java2D
(`InstagramStoryRenderer`), replicando la plantilla B del canvas con las
mismas fuentes (Anton y Archivo Narrow, licencia OFL) y el mismo escudo,
reutilizados del frontend vía recursos del pom, sin duplicar binarios en el repo. Se eligió
Java2D frente a un navegador headless porque en el NAS pesa unos pocos
MB, no añade contenedores ni dependencias y tarda milisegundos; la
salida es JPEG calidad 0.92, igual que la exportación del panel. El
flujo después es el ya verificado: JPEG → Supabase `images/instagram/`
→ contenedor en Meta → `FINISHED` → (solo sin modo prueba)
`media_publish`.

### Cómo encenderla (tras desplegar la 2.2.0)

1. Aplicar la migración
   `scripts/migrations/2026-12-27-instagram-nuevo-horario.sql` en
   producción (constraint de tipos con `NUEVO_HORARIO` y columna de
   resultado manual). Hibernate crea la columna, pero no actualiza
   check constraints existentes.
2. En el panel admin → Instagram, encender el interruptor. Como
   `INSTAGRAM_DRY_RUN=true` sigue en el `.env`, queda en **modo
   prueba**: genera las historias, las sube a Supabase, crea el
   contenedor en Meta y las deja registradas en el panel, **sin
   publicar nada**.
3. Observar una jornada entera en modo prueba y revisar en el registro
   del panel que cada historia salió cuando tocaba y con los datos
   correctos.
4. Para publicar de verdad: poner `INSTAGRAM_DRY_RUN=false` en el
   `.env` del NAS y **recrear** el contenedor backend (un `restart` no
   recarga el `env_file`). Desde ese momento, con el interruptor
   encendido, las historias se publican solas. Apagar el interruptor
   en el panel es el apagado de emergencia.


## Siguientes pasos (en orden)

### 1. Dry-run verificado ✅ y primera publicación real

- ✅ PR #16 fusionado y desplegado en el NAS el 2026-12-27; backend
  recreado con el token cargado del `.env`.
- ✅ Constraint de estados migrada en producción (ver nota de arriba).
- ✅ **Verificado el 2026-12-27 a las 18:36 CET:** Adrián pulsó
  «Probar publicación (dry-run)» desde el móvil en la historia
  «Hoy jugamos» (J11 vs Aquí No Hay Quien Marque F.S.) y el panel
  respondió «Prueba correcta: Meta creó el contenedor y la imagen le
  vale. No se ha publicado nada; el contenedor caduca en 24 horas.
  Contenedor en Meta: FINISHED». Cadena completa probada en
  producción: canvas → JPEG → backend en el NAS → Supabase
  (`images/instagram/`) → contenedor de historia en Meta `FINISHED`,
  sin publicar.
- ✅ Botón «Publicar historia» (2.1.0, PR #20) fusionado y desplegado
  el 2026-12-27; Adrián pulsó la primera publicación real esa tarde y
  confirmó «funciona!!». Primera historia real desde la web en
  @reallisiados, cadena verificada hasta `media_publish`.
- `FFM_DEVICE_ID` ya está en el `.env` del NAS desde el 2026-12-26/27 y el
  scraping quedó restablecido; queda la confirmación automática del lunes.

### 2. Fase 2 — Disparadores automáticos junto al scraping (2.2.0)

Montada según la definición cerrada de arriba: nuevo horario, previa
24 h, hoy jugamos 2 h, resultado del scraping (suprimido si Adrián lo
mete a mano), clasificación el lunes y quinteto el viernes. Pendiente:
fusionar, desplegar, aplicar la migración y observar una jornada en
modo prueba antes de desactivar el dry-run. El sistema de
publicaciones (feed), además de historias, queda como futura `2.4.0`
(la `2.3.0` es el rediseño del panel admin: Inicio, Partido,
Instagram y Más, con el estado de la automatización y las últimas
historias también en Inicio, y la pantalla de Instagram compacta
con selectores y registro plegados).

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

- ~~Horarios exactos de publicación de cada tipo.~~ Cerrados el
  2026-12-27 en la definición de la 2.2.0 (arriba).
- Si «Entrada libre» es siempre o solo en casa (hoy la plantilla lo pone
  solo en casa).
- Textos y tono en derrota/empate.
- Fotos reales de jugadores para el quinteto o solo dorsal + nombre (hoy:
  dorsal si existe en la plantilla, hueco de foto si no).
- Nombre de usuario de Instagram del club y disponibilidad.
