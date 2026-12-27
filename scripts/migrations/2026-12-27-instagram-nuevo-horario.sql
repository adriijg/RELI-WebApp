-- Migración 2026-12-27 (2.2.0): nuevo tipo de historia NUEVO_HORARIO y
-- marca de resultado introducido a mano.
--
-- Hibernate con ddl-auto=update crea la columna nueva
-- matches.result_entered_manually, pero NO actualiza las check
-- constraints que ya existen: al añadir NUEVO_HORARIO al enum de tipos
-- hay que recrear su constraint a mano (misma lección que con DRY_RUN).
-- Idempotente: se puede ejecutar más de una vez sin efecto secundario.
-- Aplicar en producción antes o justo después de desplegar la 2.2.0.

BEGIN;

ALTER TABLE public.instagram_publications
    DROP CONSTRAINT IF EXISTS instagram_publications_type_check;

ALTER TABLE public.instagram_publications
    ADD CONSTRAINT instagram_publications_type_check
    CHECK (type IN ('NUEVO_HORARIO', 'PREPARTIDO', 'HOY_JUGAMOS', 'VICTORIA',
                    'DERROTA_EMPATE', 'QUINTETO', 'CLASIFICACION'));

ALTER TABLE public.matches
    ADD COLUMN IF NOT EXISTS result_entered_manually boolean NOT NULL DEFAULT false;

COMMIT;
