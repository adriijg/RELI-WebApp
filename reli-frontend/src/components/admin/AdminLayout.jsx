import { Link, NavLink, Outlet, useLocation } from 'react-router-dom';
import { useApp } from '../../context/AppContext';
import { ADMIN_NAV, activeNavPath } from '../../admin/navigation';
import logo from '../../assets/reli-badge.png';
import ThemeToggle from '../ThemeToggle';

function Icon({ name, className = 'w-5 h-5' }) {
  const paths = {
    home: 'M3 12l9-9 9 9M5 10v10a1 1 0 001 1h3v-6h6v6h3a1 1 0 001-1V10',
    ball: 'M12 22c5.523 0 10-4.477 10-10S17.523 2 12 2 2 6.477 2 12s4.477 10 10 10zM9 8l-2 4h4l-1 4 4-6h-3l2-4-4 2z',
    camera: 'M3 9a2 2 0 012-2h.93a2 2 0 001.664-.89l.812-1.22A2 2 0 0110.07 4h3.86a2 2 0 011.664.89l.812 1.22A2 2 0 0018.07 7H19a2 2 0 012 2v9a2 2 0 01-2 2H5a2 2 0 01-2-2V9zM15 13a3 3 0 11-6 0 3 3 0 016 0z',
    dots: 'M5 12h.01M12 12h.01M19 12h.01',
  };
  return (
    <svg xmlns="http://www.w3.org/2000/svg" className={className} fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={1.8} aria-hidden="true">
      <path strokeLinecap="round" strokeLinejoin="round" d={paths[name]} />
    </svg>
  );
}

export default function AdminLayout() {
  const { user, theme, toggleTheme, handleLogout } = useApp();
  const { pathname } = useLocation();
  const active = activeNavPath(pathname);

  return (
    <div className="min-h-screen bg-background text-foreground flex">
      {/* Menú lateral corto en escritorio */}
      <aside className="hidden lg:flex w-60 shrink-0 flex-col bg-re-azul-oscuro border-r border-white/5 fixed inset-y-0 left-0 z-30">
        <Link to="/" className="flex items-center gap-3 px-5 py-6 border-b border-white/10">
          <img src={logo} alt="RELI" className="h-10 w-auto" />
          <div className="leading-none">
            <p className="font-black text-sm tracking-tighter text-white">PANEL ADMIN</p>
            <p className="text-[10px] font-bold text-re-dorado tracking-widest uppercase mt-1">Real Lisiados F.C.</p>
          </div>
        </Link>

        <nav className="flex-1 py-4 px-3 space-y-1" aria-label="Secciones del panel">
          {ADMIN_NAV.map((item) => (
            <NavLink
              key={item.to}
              to={item.to}
              end={item.end}
              className={`flex items-center gap-3 px-3 py-3.5 rounded-xl text-sm font-black tracking-tight transition-all ${
                active === item.to
                  ? 'bg-re-rojo text-white shadow-lg shadow-re-rojo/30'
                  : 'text-white/60 hover:text-white hover:bg-white/5'
              }`}
            >
              <Icon name={item.icon} className="w-5 h-5 shrink-0" />
              <span className="uppercase tracking-wider text-[11px]">{item.label}</span>
            </NavLink>
          ))}
        </nav>

        <div className="p-4 border-t border-white/10 space-y-2">
          <Link
            to="/"
            className="flex items-center gap-2 px-3 py-2.5 rounded-xl text-white/60 hover:text-white hover:bg-white/5 text-[11px] font-black uppercase tracking-widest transition-all"
          >
            ← Ver la web
          </Link>
          <button
            type="button"
            onClick={handleLogout}
            className="w-full flex items-center gap-2 px-3 py-2.5 rounded-xl text-re-rojo hover:bg-re-rojo/10 text-[11px] font-black uppercase tracking-widest transition-all"
          >
            Cerrar sesión
          </button>
        </div>
      </aside>

      <div className="flex-1 lg:pl-60 min-w-0 flex flex-col">
        <header className="sticky top-0 z-20 bg-card-bg/90 backdrop-blur border-b border-card-border">
          <div className="flex items-center justify-between gap-4 px-4 md:px-8 py-3">
            <Link to="/admin" className="flex items-center gap-2.5 lg:hidden">
              <img src={logo} alt="RELI" className="h-8 w-auto" />
              <span className="font-black text-sm tracking-tighter uppercase">Panel admin</span>
            </Link>
            <div className="hidden lg:block">
              <p className="text-[10px] font-black uppercase tracking-widest text-re-rojo">Gestión del club</p>
              <p className="font-black text-sm tracking-tight text-muted-foreground">Lo semanal, a un toque</p>
            </div>

            <div className="flex items-center gap-3">
              <ThemeToggle
                theme={theme}
                onToggle={toggleTheme}
                className="text-foreground border-card-border hover:bg-muted/10"
              />
              <div className="flex items-center gap-2 bg-re-rojo/10 border border-re-rojo/20 rounded-full pl-1.5 pr-4 py-1.5">
                <span className="w-7 h-7 rounded-full bg-re-rojo text-white font-black text-xs flex items-center justify-center">
                  {(user?.username || 'A').charAt(0).toUpperCase()}
                </span>
                <div className="leading-none hidden sm:block">
                  <p className="font-black text-[11px] tracking-tight">{user?.username}</p>
                  <p className="text-[9px] font-bold text-re-rojo uppercase tracking-widest mt-0.5">Panel</p>
                </div>
              </div>
            </div>
          </div>
        </header>

        <main className="flex-1 p-4 md:p-8 pb-28 lg:pb-8">
          <Outlet />
        </main>
      </div>

      {/* Barra inferior en móvil: los cuatro huecos, siempre a mano */}
      <nav
        className="lg:hidden fixed inset-x-0 bottom-0 z-40 border-t border-card-border bg-card-bg/95 backdrop-blur"
        aria-label="Secciones del panel"
      >
        <div className="grid grid-cols-4">
          {ADMIN_NAV.map((item) => (
            <NavLink
              key={item.to}
              to={item.to}
              end={item.end}
              className={`flex flex-col items-center gap-1 py-2.5 text-[10px] font-black uppercase tracking-widest transition-colors ${
                active === item.to ? 'text-re-rojo' : 'text-muted-foreground'
              }`}
            >
              <Icon name={item.icon} className="w-6 h-6" />
              {item.label}
            </NavLink>
          ))}
        </div>
        <div className="h-[env(safe-area-inset-bottom)]" />
      </nav>
    </div>
  );
}
