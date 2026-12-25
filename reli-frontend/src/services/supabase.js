import { createClient } from '@supabase/supabase-js';

const supabaseUrl = import.meta.env.VITE_SUPABASE_URL;
const supabaseAnonKey = import.meta.env.VITE_SUPABASE_ANON_KEY;
const defaultBucket = import.meta.env.VITE_SUPABASE_BUCKET || 'images';

// Validación en cliente (defensa en profundidad; la barrera real debe ser
// la política RLS/Storage de Supabase, ver README > Seguridad).
// SVG queda fuera a propósito: puede llevar scripts.
const ALLOWED_TYPES = {
  'image/png': 'png',
  'image/jpeg': 'jpg',
  'image/webp': 'webp',
  'image/gif': 'gif',
};
const MAX_IMAGE_BYTES = 5 * 1024 * 1024;

export const supabase = supabaseUrl && supabaseAnonKey
  ? createClient(supabaseUrl, supabaseAnonKey)
  : null;

export async function uploadImageToSupabase(file, bucket = defaultBucket) {
  if (!supabase) {
    throw new Error('Supabase no está configurado: faltan VITE_SUPABASE_URL o VITE_SUPABASE_ANON_KEY en .env');
  }
  const extension = ALLOWED_TYPES[file.type];
  if (!extension) {
    throw new Error('Formato no permitido: usa PNG, JPG, WEBP o GIF (SVG no)');
  }
  if (file.size > MAX_IMAGE_BYTES) {
    throw new Error('La imagen supera el máximo de 5 MB');
  }

  const path = `${crypto.randomUUID()}.${extension}`;

  const { error } = await supabase.storage
    .from(bucket)
    .upload(path, file, {
      cacheControl: '3600',
      upsert: false,
      contentType: file.type,
    });

  if (error) {
    throw new Error(`Error subiendo la imagen: ${error.message}`);
  }

  const { data } = supabase.storage.from(bucket).getPublicUrl(path);
  return data.publicUrl;
}
