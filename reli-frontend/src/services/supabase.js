// Subida de imágenes del panel admin.
//
// Antes el navegador subía directo a Supabase Storage con la anon key, lo
// que obligaba a dejar el bucket abierto a anónimos. Ahora la imagen va al
// backend (POST /api/admin/images) con el JWT del admin y es el servidor
// quien la guarda en Storage con la service_role key. El bucket ya no
// acepta subidas ni borrados anónimos; la lectura sigue siendo pública.
//
// Validación en cliente como defensa en profundidad (el servidor valida
// además el tipo real por magic bytes). SVG queda fuera: puede llevar
// scripts.
const API_URL = import.meta.env.VITE_API_URL || '/api';

const ALLOWED_TYPES = {
  'image/png': 'png',
  'image/jpeg': 'jpg',
  'image/webp': 'webp',
  'image/gif': 'gif',
};
const MAX_IMAGE_BYTES = 5 * 1024 * 1024;

export async function uploadImageToSupabase(file) {
  if (!ALLOWED_TYPES[file.type]) {
    throw new Error('Formato no permitido: usa PNG, JPG, WEBP o GIF (SVG no)');
  }
  if (file.size > MAX_IMAGE_BYTES) {
    throw new Error('La imagen supera el máximo de 5 MB');
  }

  const token = localStorage.getItem('re-token');
  const formData = new FormData();
  formData.append('file', file);

  const response = await fetch(`${API_URL}/admin/images`, {
    method: 'POST',
    headers: token ? { Authorization: `Bearer ${token}` } : {},
    body: formData,
  });

  const data = await response.json().catch(() => null);
  if (!response.ok) {
    if (response.status === 401) {
      localStorage.removeItem('re-token');
      localStorage.removeItem('re-user');
      window.dispatchEvent(new Event('re-session-expired'));
      throw new Error('Sesión no válida o caducada. Cierra sesión y vuelve a iniciarla.');
    }
    throw new Error(data?.message || `Error subiendo la imagen (${response.status})`);
  }
  return data.url;
}
