import { useSearchParams } from 'react-router-dom';
import PageHeader from '../../components/admin/PageHeader';
import { PARTIDO_TABS, partidoTab } from '../../admin/navigation';
import MatchesAdmin from './MatchesAdmin';
import GroupMatchesAdmin from './GroupMatchesAdmin';
import StatsAdmin from './StatsAdmin';

// Sección «Partido» (2.3.0): una sola pantalla con pestañas en vez de
// tres apartados sueltos (equipo, grupo y estadísticas).
export default function PartidoAdmin() {
  const [searchParams, setSearchParams] = useSearchParams();
  const tab = partidoTab(searchParams.toString());

  const selectTab = (id) => {
    const next = new URLSearchParams(searchParams);
    if (id === 'equipo') next.delete('tab');
    else next.set('tab', id);
    setSearchParams(next);
  };

  return (
    <div>
      <PageHeader
        title="Partido"
        subtitle="Tu equipo, los resultados del grupo y las estadísticas de la jornada, en un solo sitio."
      />
      <div className="mb-6 flex gap-2" role="tablist" aria-label="Apartados de partido">
        {PARTIDO_TABS.map((item) => (
          <button
            key={item.id}
            type="button"
            role="tab"
            aria-selected={tab === item.id}
            onClick={() => selectTab(item.id)}
            className={`flex-1 sm:flex-none rounded-2xl px-5 py-3.5 text-[11px] font-black uppercase tracking-widest transition ${
              tab === item.id
                ? 'bg-re-rojo text-white shadow-lg shadow-re-rojo/20'
                : 'border border-card-border hover:bg-muted/10'
            }`}
          >
            {item.label}
          </button>
        ))}
      </div>

      {tab === 'equipo' && <MatchesAdmin embedded />}
      {tab === 'grupo' && <GroupMatchesAdmin embedded />}
      {tab === 'estadisticas' && <StatsAdmin embedded />}
    </div>
  );
}
