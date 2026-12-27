import { Link } from 'react-router-dom';
import PageHeader from '../../components/admin/PageHeader';

// Sección «Más» (2.3.0): lo que no es de cada semana, agrupado y sin
// estorbar en la barra principal. Nada se ha eliminado.
const ITEMS = [
  {
    to: '/admin/mas/jugadores',
    label: 'Jugadores',
    hint: 'Plantilla por temporada: dorsales, posiciones y fotos.',
  },
  {
    to: '/admin/mas/noticias',
    label: 'Noticias',
    hint: 'Noticias de portada de la web.',
  },
  {
    to: '/admin/mas/configuracion',
    label: 'Configuración',
    hint: 'Temporada y liga, usuarios, correos y sincronización.',
  },
  {
    to: '/',
    label: 'Ver la web',
    hint: 'Salir del panel a la página pública del club.',
  },
];

export default function MasAdmin() {
  return (
    <div>
      <PageHeader
        title="Más"
        subtitle="Lo que se toca de vez en cuando, junto y sin estorbar lo semanal."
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
    </div>
  );
}
