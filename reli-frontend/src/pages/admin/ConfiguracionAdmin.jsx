import { Link } from 'react-router-dom';
import PageHeader from '../../components/admin/PageHeader';

// Configuración dentro de «Más» (2.3.0): lo de una vez al año o de
// diagnóstico, fuera del día a día pero accesible como siempre.
const ITEMS = [
  {
    to: '/admin/mas/configuracion/temporada-y-liga',
    label: 'Temporada y liga',
    hint: 'Temporadas y competiciones con sus códigos de la federación.',
  },
  {
    to: '/admin/mas/configuracion/sincronizacion',
    label: 'Sincronización',
    hint: 'Vista previa, aplicación manual e historial con la federación.',
  },
  {
    to: '/admin/mas/configuracion/usuarios',
    label: 'Usuarios',
    hint: 'Cuentas registradas y permiso de voto.',
  },
  {
    to: '/admin/mas/configuracion/correos',
    label: 'Correos',
    hint: 'Estado del correo y pruebas de envío.',
  },
];

export default function ConfiguracionAdmin() {
  return (
    <div>
      <PageHeader
        title="Configuración"
        subtitle="Lo que se toca una vez al año o cuando algo falla."
      />
      <div className="grid gap-3 sm:grid-cols-2">
        {ITEMS.map((item) => (
          <Link
            key={item.to}
            to={item.to}
            className="card-depth rounded-3xl p-5 transition hover:border-re-rojo/30"
          >
            <span className="flex items-center justify-between gap-3">
              <span className="text-lg font-black uppercase tracking-tight">{item.label}</span>
              <span className="text-re-rojo font-black">→</span>
            </span>
            <span className="mt-1 block text-sm font-medium text-muted-foreground">{item.hint}</span>
          </Link>
        ))}
      </div>
      <Link
        to="/admin/mas"
        className="mt-6 inline-block text-[11px] font-black uppercase tracking-widest text-muted-foreground hover:text-foreground"
      >
        ← Volver a Más
      </Link>
    </div>
  );
}
