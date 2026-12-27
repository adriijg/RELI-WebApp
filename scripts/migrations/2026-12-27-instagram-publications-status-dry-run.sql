-- Migración 2026-12-27: la constraint de estados de instagram_publications
-- no incluía DRY_RUN (valor nuevo del enum de la prueba dry-run de Instagram).
-- Hibernate con ddl-auto=update crea columnas nuevas, pero NO actualiza las
-- check constraints que ya existen: al añadir un valor a un enum hay que
-- recrear su constraint a mano con una migración como esta.
--
-- Aplicada en producción el 2026-12-27 tras el primer intento de dry-run,
-- que falló al insertar con status=DRY_RUN (la imagen sí subió a Supabase;
-- no se creó contenedor en Meta ni se publicó nada).
-- Idempotente: se puede ejecutar más de una vez sin efecto secundario.

BEGIN;

ALTER TABLE public.instagram_publications
    DROP CONSTRAINT IF EXISTS instagram_publications_status_check;

ALTER TABLE public.instagram_publications
    ADD CONSTRAINT instagram_publications_status_check
    CHECK (status IN ('PREVIEW', 'DRY_RUN', 'SCHEDULED', 'PUBLISHED', 'DISCARDED', 'FAILED'));

COMMIT;
