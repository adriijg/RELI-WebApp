import { Link, useSearchParams } from 'react-router-dom';
import PageHeader from '../../components/admin/PageHeader';
import { TEMPORADA_LIGA_TABS, temporadaLigaTab } from '../../admin/navigation';
import SeasonsAdmin from './SeasonsAdmin';
import CompetitionsAdmin from './CompetitionsAdmin';

// «Temporada y liga» (2.3.0): temporadas y competiciones en una sola
// pantalla con pestañas, porque se configuran juntas una vez al año.
export default function TemporadaLigaAdmin() {
  const [searchParams, setSearchParams] = useSearchParams();
  const tab = temporadaLigaTab(searchParams.toString());

  const selectTab = (id) => {
    const next = new URLSearchParams(searchParams);
    if (id === 'temporadas') next.delete('tab');
    else next.set('tab', id);
    setSearchParams(next);
  };

  return (
    <div>
      <PageHeader
        title="Temporada y liga"
        subtitle="La temporada en curso y las competiciones con sus códigos de la federación."
      />
      <div className="mb-6 flex gap-2" role="tablist" aria-label="Temporada y liga">
        {TEMPORADA_LIGA_TABS.map((item) => (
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

      {tab === 'temporadas' ? <SeasonsAdmin embedded /> : <CompetitionsAdmin embedded />}

      <Link
        to="/admin/mas/configuracion"
        className="mt-6 inline-block text-[11px] font-black uppercase tracking-widest text-muted-foreground hover:text-foreground"
      >
        ← Volver a Configuración
      </Link>
    </div>
  );
}
