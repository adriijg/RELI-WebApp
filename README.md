<div align="center">

  <img src="reli-frontend/src/assets/reli-badge.png" alt="Real Lisiados Escudo" width="130" />

  # Real Lisiados FS — WebApp Oficial

  **Plataforma integral de gestión deportiva, estadísticas avanzadas, actas federativas y comunidad para el club Real Lisiados Fútbol Sala.**

  [![Version](https://img.shields.io/badge/version-v2.3.0-E21D2C.svg?style=for-the-badge)](CHANGELOG.md)
  [![Build Status](https://img.shields.io/badge/build-passing-brightgreen.svg?style=for-the-badge)](https://github.com/tu-usuario/RELI-WebApp/actions)
  [![Coverage](https://img.shields.io/badge/tests-64%2F64%20passed-success.svg?style=for-the-badge)](api-backend/src/test)
  [![License](https://img.shields.io/badge/license-All%20Rights%20Reserved-red.svg?style=for-the-badge)](#-licencia-y-derechos-de-autor)

  [🌐 Ver Web en Producción](https://reallisiados.duckdns.org/) • [📋 Ver Changelog](CHANGELOG.md) • [🚀 Próximas Mejoras](PROXIMAS_MEJORAS.md)

</div>

---

## 📑 Tabla de Contenidos

- [🎯 Visión General](#-visión-general)
- [🏷️ Estado del Proyecto y Versionado](#-estado-del-proyecto-y-versionado)
- [⚡ Características Principales](#-características-principales)
- [🏗️ Arquitectura y Tecnologías](#-arquitectura-y-tecnologías)
- [📁 Estructura del Repositorio](#-estructura-del-repositorio)
- [🚀 Puesta en Marcha Local](#-puesta-en-marcha-local)
  - [Prerrequisitos](#prerrequisitos)
  - [Variables de Entorno](#variables-de-entorno)
  - [Backend (Spring Boot)](#1-backend-api-spring-boot)
  - [Frontend (React + Vite)](#2-frontend-spa-react--vite)
  - [Scripts de Scraping (Python)](#3-scripts-de-scraping-python)
- [🚢 Despliegue y CI/CD](#-despliegue-y-cicd)
- [🤝 Contribución](#-contribución)
- [🔒 Licencia y Derechos de Autor](#-licencia-y-derechos-de-autor)

---

## 🎯 Visión General

**RELI-WebApp** es la solución tecnológica oficial del club **Real Lisiados FS**. Diseñada para cubrir todo el ciclo de vida del club: desde la sincronización automática de partidos y actas con la **Federación de Fútbol de Madrid (FFM / Novanet)**, hasta la interacción directa con la afición mediante votaciones de quintetos ideales, cobertura de noticias, perfiles de jugadores y notificaciones automáticas por correo electrónico de horarios confirmados.

---

## 🏷️ Estado del Proyecto y Versionado

Hasta la `v1.12.27` el proyecto siguió un esquema por fecha en formato
**`1.MM.DD`** (mes y día de la entrega). Ese esquema se rompe al cambiar
de año —enero sería `1.1.x`, que parece anterior a `1.12.x`—, así que
desde la **`v2.0.0`** (27 de diciembre de 2026) se usa **versionado
semántico simple**:

* **Primer número (mayor) — identidad visual:** la `2.x` es la identidad
  actual; el rediseño de UI previsto para el próximo verano será la
  **`3.0.0`**.
* **Número del medio (menor) — implementaciones:** funcionalidades
  nuevas, p. ej. `2.1.0` para el sistema de publicaciones de Instagram.
* **Número de la derecha (parche) — bug fixes:** correcciones, p. ej.
  `2.0.1`, `2.0.2`…

### 📌 Versión Actual: `v2.3.0` (27 de Diciembre de 2026)

| Versión | Fecha | Estado | Hitos Clave |
| :--- | :--- | :--- | :--- |
| **`v2.3.0`** | 27/12/2026 | **Pendiente de desplegar** | Panel admin rediseñado: Inicio, Partido, Instagram y Más (barra inferior en móvil), sincronizar y meter resultado a un toque, Instagram compacto y rutas antiguas redirigidas. Nada eliminado. |
| **`v2.2.1`** | 27/12/2026 | **Pendiente de desplegar** | Bug fix de la automatización Instagram: nuevo horario/previa/hoy jugamos solo para partidos futuros y dry-runs caducados descartados sin publicar (borde de la J11 al encender el modo prueba). |
| **`v2.2.0`** | 27/12/2026 | **Producción (modo prueba)** | Automatización de historias de Instagram con el scraping: nuevo horario, previa 24 h, hoy jugamos 2 h, resultado del scraping (si se mete a mano no sale automática), clasificación el lunes y quinteto el viernes. Render en servidor sin navegador. Nace apagada y en modo prueba. |
| **`v2.1.0`** | 27/12/2026 | **Producción** | Publicar historias de Instagram de verdad desde el panel admin, con confirmación y anti-doble-publicación (409 + repetir expreso). Verificado en producción el 2026-12-27. |
| **`v2.0.0`** | 27/12/2026 | **Producción** | Salto a versionado semántico. Automatización de Instagram: app de Meta creada, @reallisiados conectado con token verificado y prueba dry-run desplegada en el panel admin (crea el contenedor en Meta sin publicar; pendiente confirmar la llamada real reintentando el botón). Scraping automático ligero por jornada, correos fiables con alertas al admin y vista previa de historias acotada en escritorio. |
| **`v1.12.27`** | 27/12/2026 | Desplegado | Última versión del esquema por fecha: scraping automático ligero, correos fiables y prueba dry-run de Instagram. |
| **`v1.12.13`** | 13/12/2026 | Desplegado | Corrección de nombres en el ranking del quinteto ideal del año (el backend devuelve nombre/apodo/posición; antes salía el ID de jugadores no convocados esa jornada) y aviso en logs si el envío de correos está desactivado. |
| **`v1.11.16`** | 16/11/2026 | **Producción** | Blindaje de partidos manuales (`manual=true`), corrección de scraping por tarjetas aisladas, actas federativas sin cruce de rivales, sincronización SMTP de Gmail y timeouts. |
| **`v1.11.15`** | 15/11/2026 | Desplegado | Soporte multitorneo/copas, partidos de fase de grupos, formato horario español y refuerzo de seguridad en Nginx. |
| **`v1.10.24`** | 24/10/2026 | Desplegado | Votaciones de quinteto de la jornada, panel de administración con preview de correos e integración con Supabase Storage. |
| **`v1.10.16`** | 16/10/2026 | Desplegado | Sistema de notificaciones por email, registro con verificación y recuperación de contraseña. |

> Consulta el historial exhaustivo y los cambios detallados en [CHANGELOG.md](CHANGELOG.md).

---

## ⚡ Características Principales

### ⚽ Competición y Calendario Inteligente
- **Sincronización Federativa (FFM / Novanet):** Scraper manual (por jornada, por partido o total) y chequeos automáticos ligeros de una sola jornada: lunes 09:00 resultados del fin de semana (reintento lunes 17:00 si faltan datos) y horarios de la siguiente jornada chequeados a diario de martes a sábado hasta que la federación los publique. Domingo sin nada automático. Todo el scraping comparte cerrojo y pausa de cortesía para no aporrear a la federación.
- **Protección de Ediciones Manuales (`manual=true`):** Los partidos creados o editados manualmente por los administradores nunca son sobrescritos por el scraper.
- **Aislamiento de Marcadores:** Extracción de resultados bloque por bloque de tarjeta federativa, evitando contaminaciones entre partidos concurrentes.
- **Actas Oficiales Detalladas:** Asignación individualizada de goles, minutos, amonestaciones y asistencias exclusivamente a jugadores del club, conservando MVPs y asistencias manuales.

### ⭐ Quinteto de la Jornada (Fan Zone)
- Votación interactiva para que los aficionados elijan su alineación ideal (1 Portero, 1 Cierre, 2 Alas y 1 Pívot).
- Restricción de 1 voto por usuario autenticado por cada jornada disputada.
- Computación de resultados en vivo y podio de MVPs de la temporada.
- Ranking del quinteto ideal del año con nombre, apodo y posición resueltos desde el backend para todos los jugadores con votos, estén o no convocados en la jornada actual.

### 👥 Plantilla y Analítica Deportiva
- Perfiles de jugadores con dorsales históricos, posición, biografía y foto oficial.
- Estadísticas agregadas por temporada y competición: goles, asistencias, tarjetas amarillas/rojas, partidos jugados y ratio de victorias.

### 📧 Notificaciones Automatizadas (Gmail SMTP)
- Aviso automático a todos los usuarios verificados tan pronto como la Federación fija la hora y el campo de juego.
- Emails transaccionales con plantilla responsive HTML y escudo corporativo embebido (verificación de cuenta, cambio de contraseña, avisos de partidos).
- Si el envío está desactivado (`EMAIL_ENABLED` distinto de `true` en el `.env`), queda registrado un aviso en logs y la API lo dice claro (503) al pedir verificación/recuperación; el estado y la prueba SMTP se comprueban desde el panel de administración.
- **Fiabilidad:** verificación/recuperación se envían tras guardar el token (commit), con reintentos, cooldown de reenvío de 60 s y alerta al admin si SMTP falla (el token sigue válido). El aviso de horario del próximo partido solo se marca como enviado cuando SMTP lo acepta para todos los verificados; si la federación cambia hora o sede se re-avisa, y sin datos nuevos del scraping no se manda nada. El chequeo de horarios sigue a diario hasta que haya hora **y sede**.
- **Alertas al admin** (una por incidente): scraping automático que falla, dispositivo Novanet rechazado (10005), martes sin datos y correos que no salen. Van a `ADMIN_ALERT_EMAIL` si se define; si no, a la cuenta del club y a los ADMIN verificados.

### 🎛️ Panel de Administración Integral (Backoffice)
- Gestión completa (CRUD) de Temporadas, Competiciones (Liga y Copas), Partidos, Plantilla, Noticias y Usuarios.
- Monitor de sincronización con la Federación y centro de pruebas SMTP con previsualización en vivo.

---

## 🏗️ Arquitectura y Tecnologías

El sistema utiliza una arquitectura desacoplada y contenerizada, desplegada en infraestructura de alta disponibilidad:

```mermaid
graph LR
    subgraph Cliente ["Cliente / Navegador"]
        SPA["React 19 SPA (Vite)"]
    end

    subgraph Servidor ["Servidor Synology NAS / Docker"]
        NGINX["Nginx Reverse Proxy"]
        BACKEND["API Backend (Spring Boot 3 / Java 21)"]
        SCRIPTS["Scripts Scraper (Python 3)"]
    end

    subgraph Externo ["Servicios Externos"]
        SUPABASE[("Supabase PostgreSQL")]
        STORAGE["Supabase Bucket (Imágenes)"]
        GMAIL["Gmail SMTP Server"]
        FFM["Federación FFM (Novanet)"]
    end

    SPA -->|HTTPS / REST| NGINX
    NGINX -->|HTTP :8080| BACKEND
    BACKEND -->|JPA / JDBC| SUPABASE
    BACKEND -->|JavaMail| GMAIL
    BACKEND -.->|ProcessBuilder / HTTP| SCRIPTS
    SCRIPTS -->|Scraping| FFM
    BACKEND -->|REST| FFM
    SPA -.->|CDN Imágenes| STORAGE
```

### Stack Técnico

| Capa | Tecnologías |
| :--- | :--- |
| **Frontend** | React 19, Vite 8, Tailwind CSS, Heroicons, Framer Motion |
| **Backend** | Java 21 (LTS), Spring Boot, Spring Security (JWT HS256), Spring Data JPA, Hibernate, Caffeine Cache |
| **Base de Datos** | PostgreSQL (Supabase Transaction Pooler con SSL) |
| **Automatización** | Python 3, Requests, BeautifulSoup / Regex Scrapers |
| **Email** | JavaMailSender, Angus Mail, Gmail SMTP con TLS |
| **Contenedores y CI/CD** | Docker, Docker Compose, GitHub Actions, GHCR (GitHub Container Registry) |

---

## 📁 Estructura del Repositorio

```text
RELI-WebApp/
├── api-backend/               # Servicio REST en Spring Boot (Java 21)
│   ├── src/main/java/         # Código fuente (Controllers, Services, Models, DTOs, Security)
│   ├── src/main/resources/    # application.properties, plantillas de correo y assets
│   ├── src/test/              # Suite de 64 tests de integración y unitarios
│   ├── pom.xml                # Gestión de dependencias Maven
│   └── Dockerfile             # Imagen multi-stage en Eclipse Temurin 21 Alpine
├── reli-frontend/             # Aplicación SPA en React 19 + Vite 8
│   ├── src/components/        # Componentes UI (Admin, Layout, Tarjetas, Modales)
│   ├── src/pages/             # Vistas de usuario y panel de administración
│   ├── src/services/api.js    # Capa de consumo del API REST
│   └── Dockerfile             # Nginx Alpine sirviendo el bundle optimizado
├── scripts/                   # Automatizaciones de scraping federativo (FFM / Novanet)
│   ├── ffmadrid.py            # Scraper de jornadas, campos, horarios y resultados
│   ├── ffmadrid_acta.py       # Descarga del acta oficial
│   └── ffmadrid_acta_import.py# Importador de estadísticas a la base de datos
├── nas-deploy/                # Manifiestos de despliegue para Synology NAS DSM
├── .github/workflows/         # Pipelines de CI (Test/Lint) y CD (Build/Deploy a GHCR)
├── docs/                      # Documentación (Instagram automatizado, hoja de ruta y fases)
├── CHANGELOG.md               # Registro histórico de versiones
└── PROXIMAS_MEJORAS.md        # Backlog técnico priorizado
```

---

## 🚀 Puesta en Marcha Local

### Prerrequisitos
- **Java 21 JDK** (recomendado Eclipse Temurin u OpenJDK).
- **Node.js 20+** y `npm`.
- **Python 3.10+** (para los scripts de federación).
- **Git**.

---

### Variables de Entorno

Crea tu archivo `.env` tomando como referencia `api-backend/.env.example`:

```bash
# Copia la plantilla en backend y frontend
cp api-backend/.env.example api-backend/.env
```

Configura en `api-backend/.env` tus credenciales:
```properties
DB_PASSWORD=tu_password_supabase
JWT_SECRET=tu_secreto_seguro_de_al_menos_32_caracteres
EMAIL_ENABLED=true
GMAIL_USER=tu_correo@gmail.com
GMAIL_PASSWORD=xxxx xxxx xxxx xxxx   # Contraseña de aplicación de 16 caracteres
FFM_USER=tu_usuario_ffm
FFM_PASS=tu_clave_ffm
FFM_DEVICE_ID=<device-id-autorizado-en-novanet>
FRONTEND_URL=http://localhost:5173
```

---

### 1. Backend API (Spring Boot)

```bash
cd api-backend

# Ejecutar la suite completa de pruebas
./mvnw clean test

# Arrancar el servidor de desarrollo
./mvnw spring-boot:run
```
> La API estará disponible en `http://localhost:8080/api` y la documentación Swagger en `http://localhost:8080/swagger-ui.html`.

---

### 2. Frontend SPA (React + Vite)

```bash
cd reli-frontend

# Instalar dependencias
npm install

# Compilar para verificar TypeScript / JSX
npm run build

# Arrancar el entorno de desarrollo con Hot Reload
npm run dev
```
> Abre tu navegador en `http://localhost:5173`.

---

### 3. Scripts de Scraping (Python)

```bash
cd scripts
pip install -r requirements.txt

# Probar la lectura de una jornada federativa concreta
python ffmadrid.py --jornada 1
```

---

## 🚢 Despliegue y CI/CD

El proyecto utiliza un pipeline continuo automatizado en **GitHub Actions**:

1. **Integración Continua (`ci.yml`):**
   - Ejecución obligatoria de la suite de 64 pruebas unitarias e integradas con Maven.
   - Linting de ESLint y comprobación de build de producción con Vite.
2. **Entrega Continua (`cd.yml`):**
   - Empaquetado automático de imágenes Docker multi-arquitectura.
   - Publicación directa en **GHCR** (`ghcr.io/adriijg/reli-backend` y `reli-frontend`).
   - Notificación y despliegue automatizado en el **NAS Synology** mediante Docker Compose.

---

## 🤝 Contribución

1. Haz un fork del repositorio.
2. Crea una rama descriptiva para tu cambio:
   ```bash
   git checkout -b feature/nueva-funcionalidad
   ```
3. Realiza tus commits siguiendo la convención de [Conventional Commits](https://www.conventionalcommits.org/):
   ```bash
   git commit -m "feat: añadir filtro por temporada en calendario"
   ```
4. Sube tu rama y abre un Pull Request hacia la rama `develop`:
   ```bash
   git push origin feature/nueva-funcionalidad
   ```

---

## 🔒 Licencia y Derechos de Autor

**Copyright © 2026 Adrián Junquera / Real Lisiados FS. Todos los derechos reservados.**

Este proyecto, su código fuente, arquitectura, diseño y elementos gráficos son de **propiedad exclusiva**. Queda prohibida su copia, redistribución, modificación o explotación comercial o privada por terceros sin el consentimiento expreso y por escrito del autor.

---

<div align="center">
  <sub>Desarrollado con ❤️ y pasión por el fútbol sala para el <strong>Real Lisiados FS</strong>.</sub>
</div>

---

## Seguridad — Supabase / NAS

- **RLS activado** en todas las tablas públicas (15/15, sin políticas):
  la anon key del bundle no puede leer/escribir datos vía PostgREST.
- **Bucket de imágenes `images` cerrado a anónimos:** sin políticas
  INSERT/DELETE para `anon`, límite de 5 MB y MIME solo de imagen
  (PNG/JPG/WEBP/GIF). La lectura sigue siendo pública (URLs
  `/storage/v1/object/public/images/...`).
- **Subida solo desde backend:** el panel admin sube con
  `POST /api/admin/images` (JWT con rol ADMIN); el servidor valida el
  tipo real por magic bytes y guarda en Storage con la `service_role`
  key. Esa clave vive solo en el `.env` del NAS
  (`SUPABASE_SERVICE_ROLE_KEY`, ver `api-backend/.env.example`): jamás
  en el frontend ni en el repo. Sin ella la subida falla cerrada (503).
- **NAS `.env`:** definir `FFM_DEVICE_ID` con el device-id autorizado en
  Novanet; ya no hay valor por defecto en el código y el scraping fallará
  cerrado si falta. Valorar rotar/autorizar un device-id nuevo, porque el
  anterior estuvo en el repo.
- **CI:** el job Python de `.github/workflows/ci.yml` está pendiente de
  añadir a mano (la GitHub App no tiene permiso de workflows).
