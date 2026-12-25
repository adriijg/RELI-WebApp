import { useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState } from 'react';
import { createPortal } from 'react-dom';

const MONTHS = [
  'enero', 'febrero', 'marzo', 'abril', 'mayo', 'junio',
  'julio', 'agosto', 'septiembre', 'octubre', 'noviembre', 'diciembre',
];
const WEEKDAYS = ['L', 'M', 'X', 'J', 'V', 'S', 'D'];

const pad = (n) => String(n).padStart(2, '0');

function parseValue(value, mode) {
  if (!value || typeof value !== 'string') return null;
  if (mode === 'time') {
    const m = value.match(/^(\d{2}):(\d{2})/);
    return m ? { hour: Number(m[1]), minute: Number(m[2]) } : null;
  }
  const m = value.match(/^(\d{4})-(\d{2})-(\d{2})(?:T(\d{2}):(\d{2}))?/);
  if (!m) return null;
  return {
    year: Number(m[1]),
    month: Number(m[2]) - 1,
    day: Number(m[3]),
    hour: m[4] ? Number(m[4]) : 12,
    minute: m[5] ? Number(m[5]) : 0,
  };
}

function formatValue(parts, mode) {
  if (!parts) return '';
  if (mode === 'time') return `${pad(parts.hour)}:${pad(parts.minute)}`;
  const date = `${parts.year}-${pad(parts.month + 1)}-${pad(parts.day)}`;
  return mode === 'date' ? date : `${date}T${pad(parts.hour)}:${pad(parts.minute)}`;
}

function displayValue(parts, mode) {
  if (!parts) return '';
  if (mode === 'time') return `${pad(parts.hour)}:${pad(parts.minute)}`;
  const d = new Date(parts.year, parts.month, parts.day);
  const label = d.toLocaleDateString('es-ES', {
    weekday: 'short', day: 'numeric', month: 'short', year: 'numeric',
  }).replace(/\./g, '');
  const capitalized = label.charAt(0).toUpperCase() + label.slice(1);
  return mode === 'date'
    ? capitalized
    : `${capitalized} · ${pad(parts.hour)}:${pad(parts.minute)}`;
}

const sameDay = (a, b) => a && b && a.year === b.year && a.month === b.month && a.day === b.day;

/**
 * Selector de fecha/hora propio, acorde al tema del panel.
 * mode: 'datetime' | 'date' | 'time'. El valor mantiene el formato
 * que ya guardaban los inputs nativos (YYYY-MM-DDTHH:mm / YYYY-MM-DD / HH:mm).
 */
export default function DateTimePicker({
  value,
  onChange,
  mode = 'datetime',
  required = false,
  placeholder = 'Elige fecha y hora',
  compact = false,
}) {
  const [open, setOpen] = useState(false);
  const anchorRef = useRef(null);
  const popRef = useRef(null);
  const [pos, setPos] = useState(null);

  // El desplegable flota por encima del formulario (portal + fixed): no empuja
  // los campos de debajo ni queda recortado por el scroll del modal.
  const place = useCallback(() => {
    const anchor = anchorRef.current;
    const pop = popRef.current;
    if (!anchor || !pop) return;
    const rect = anchor.getBoundingClientRect();
    const width = pop.offsetWidth;
    const height = pop.offsetHeight;
    const margin = 8;
    const left = Math.max(margin, Math.min(rect.left, window.innerWidth - width - margin));
    const below = rect.bottom + margin;
    const fitsBelow = below + height <= window.innerHeight - margin;
    const top = fitsBelow
      ? below
      : Math.max(margin, rect.top - height - margin);
    setPos({ top, left });
  }, []);

  useLayoutEffect(() => {
    if (open) place();
  }, [open, place]);

  useEffect(() => {
    if (!open) return undefined;
    const onPointerDown = (e) => {
      if (anchorRef.current?.contains(e.target) || popRef.current?.contains(e.target)) return;
      setOpen(false);
    };
    const onKey = (e) => {
      if (e.key === 'Escape') setOpen(false);
    };
    document.addEventListener('pointerdown', onPointerDown);
    document.addEventListener('keydown', onKey);
    window.addEventListener('resize', place);
    window.addEventListener('scroll', place, true);
    return () => {
      document.removeEventListener('pointerdown', onPointerDown);
      document.removeEventListener('keydown', onKey);
      window.removeEventListener('resize', place);
      window.removeEventListener('scroll', place, true);
    };
  }, [open, place]);
  const parsed = useMemo(() => parseValue(value, mode), [value, mode]);
  const today = useMemo(() => {
    const now = new Date();
    return {
      year: now.getFullYear(), month: now.getMonth(), day: now.getDate(),
      hour: now.getHours(), minute: now.getMinutes(),
    };
  }, []);
  const [view, setView] = useState(() => {
    const base = parsed || today;
    return { year: base.year, month: base.month };
  });

  useEffect(() => {
    if (open && parsed && mode !== 'time') {
      setView({ year: parsed.year, month: parsed.month });
    }
    // Solo al abrir: si el usuario navega meses no queremos saltar de vuelta.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open]);

  const emit = (parts) => onChange(formatValue(parts, mode));

  const pickDay = (dayParts) => {
    const base = parsed || { hour: 12, minute: 0 };
    emit({ ...dayParts, hour: base.hour, minute: base.minute });
    if (mode === 'date') setOpen(false);
  };

  const setTime = (hour, minute) => {
    const base = parsed || today;
    emit({ ...base, hour, minute });
  };

  const moveMonth = (delta) => {
    setView((prev) => {
      const d = new Date(prev.year, prev.month + delta, 1);
      return { year: d.getFullYear(), month: d.getMonth() };
    });
  };

  const cells = useMemo(() => {
    const first = new Date(view.year, view.month, 1);
    const lead = (first.getDay() + 6) % 7; // lunes = 0
    const daysInMonth = new Date(view.year, view.month + 1, 0).getDate();
    const daysPrev = new Date(view.year, view.month, 0).getDate();
    const list = [];
    for (let i = lead - 1; i >= 0; i -= 1) {
      const d = new Date(view.year, view.month - 1, daysPrev - i);
      list.push({ year: d.getFullYear(), month: d.getMonth(), day: d.getDate(), outside: true });
    }
    for (let day = 1; day <= daysInMonth; day += 1) {
      list.push({ year: view.year, month: view.month, day, outside: false });
    }
    while (list.length % 7 !== 0) {
      const d = new Date(view.year, view.month + 1, list.length - lead - daysInMonth + 1);
      list.push({ year: d.getFullYear(), month: d.getMonth(), day: d.getDate(), outside: true });
    }
    return list;
  }, [view]);

  const hours = Array.from({ length: 24 }, (_, i) => i);
  const minutes = Array.from({ length: 60 }, (_, i) => i);
  const selectClass = 'appearance-none bg-card-bg border border-card-border rounded-lg px-2 py-2 text-sm font-black text-foreground text-center focus:outline-none focus:ring-2 focus:ring-re-rojo/40 cursor-pointer';

  return (
    <div ref={anchorRef}>
      <button
        type="button"
        onClick={() => setOpen((v) => !v)}
        aria-expanded={open}
        className={`w-full flex items-center gap-2.5 bg-muted/30 border rounded-xl text-left font-bold transition-all hover:border-re-rojo/40 focus:outline-none focus:ring-2 focus:ring-re-rojo/40 ${
          open ? 'border-re-rojo/60 ring-2 ring-re-rojo/30' : 'border-card-border'
        } ${compact ? 'px-2.5 py-2 text-xs' : 'px-4 py-3 text-sm'}`}
      >
        <svg xmlns="http://www.w3.org/2000/svg" className="h-4 w-4 shrink-0 text-re-rojo" fill="none" viewBox="0 0 24 24" stroke="currentColor">
          <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2.2} d="M8 7V3m8 4V3m-9 8h10M5 21h14a2 2 0 002-2V7a2 2 0 00-2-2H5a2 2 0 00-2 2v12a2 2 0 002 2z" />
        </svg>
        <span className={parsed ? 'text-foreground' : 'text-muted-foreground font-semibold'}>
          {parsed ? displayValue(parsed, mode) : placeholder}
        </span>
        <svg xmlns="http://www.w3.org/2000/svg" className={`h-4 w-4 ml-auto shrink-0 text-muted-foreground transition-transform ${open ? 'rotate-180' : ''}`} fill="none" viewBox="0 0 24 24" stroke="currentColor">
          <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2.5} d="M19 9l-7 7-7-7" />
        </svg>
      </button>

      {open && createPortal(
        <div
          ref={popRef}
          role="dialog"
          aria-label="Selector de fecha y hora"
          style={{
            position: 'fixed',
            top: pos ? pos.top : -9999,
            left: pos ? pos.left : -9999,
            width: 'min(340px, calc(100vw - 16px))',
            maxHeight: 'calc(100dvh - 16px)',
            overflowY: 'auto',
          }}
          className="z-[200] rounded-2xl border border-card-border bg-card-bg shadow-2xl shadow-black/60 p-3.5 space-y-3"
        >
          {mode !== 'time' && (
            <>
              <div className="flex items-center justify-between">
                <button
                  type="button"
                  onClick={() => moveMonth(-1)}
                  aria-label="Mes anterior"
                  className="h-9 w-9 flex items-center justify-center rounded-lg border border-card-border text-muted-foreground hover:text-white hover:bg-re-rojo hover:border-re-rojo transition-all"
                >
                  <svg xmlns="http://www.w3.org/2000/svg" className="h-4 w-4" fill="none" viewBox="0 0 24 24" stroke="currentColor">
                    <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2.5} d="M15 19l-7-7 7-7" />
                  </svg>
                </button>
                <p className="text-sm font-black uppercase tracking-wide">
                  {MONTHS[view.month]} <span className="text-re-rojo">{view.year}</span>
                </p>
                <button
                  type="button"
                  onClick={() => moveMonth(1)}
                  aria-label="Mes siguiente"
                  className="h-9 w-9 flex items-center justify-center rounded-lg border border-card-border text-muted-foreground hover:text-white hover:bg-re-rojo hover:border-re-rojo transition-all"
                >
                  <svg xmlns="http://www.w3.org/2000/svg" className="h-4 w-4" fill="none" viewBox="0 0 24 24" stroke="currentColor">
                    <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2.5} d="M9 5l7 7-7 7" />
                  </svg>
                </button>
              </div>

              <div className="grid grid-cols-7 gap-1 text-center">
                {WEEKDAYS.map((d) => (
                  <span key={d} className="py-1 text-[10px] font-black uppercase tracking-widest text-muted-foreground">
                    {d}
                  </span>
                ))}
                {cells.map((cell) => {
                  const selected = sameDay(cell, parsed);
                  const isToday = sameDay(cell, today);
                  return (
                    <button
                      key={`${cell.year}-${cell.month}-${cell.day}`}
                      type="button"
                      onClick={() => pickDay(cell)}
                      aria-pressed={selected}
                      className={`h-10 rounded-lg text-sm font-bold transition-all ${
                        selected
                          ? 'bg-re-rojo text-white shadow-lg shadow-re-rojo/30 scale-[1.03]'
                          : cell.outside
                            ? 'text-muted-foreground/40 hover:bg-muted/20'
                            : 'text-foreground hover:bg-re-rojo/15 hover:text-re-rojo'
                      } ${isToday && !selected ? 'ring-1 ring-inset ring-re-dorado text-re-dorado' : ''}`}
                    >
                      {cell.day}
                    </button>
                  );
                })}
              </div>
            </>
          )}

          {mode !== 'date' && (
            <div className="flex items-center justify-center gap-2 rounded-xl bg-muted/20 border border-card-border px-3 py-2.5">
              <svg xmlns="http://www.w3.org/2000/svg" className="h-4 w-4 text-re-rojo" fill="none" viewBox="0 0 24 24" stroke="currentColor">
                <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2.2} d="M12 8v4l3 3m6-3a9 9 0 11-18 0 9 9 0 0118 0z" />
              </svg>
              <span className="text-[10px] font-black uppercase tracking-widest text-muted-foreground mr-1">Hora</span>
              <select
                aria-label="Hora"
                value={parsed ? parsed.hour : 12}
                onChange={(e) => setTime(Number(e.target.value), parsed ? parsed.minute : 0)}
                className={selectClass}
              >
                {hours.map((h) => (
                  <option key={h} value={h}>{pad(h)}</option>
                ))}
              </select>
              <span className="font-black text-muted-foreground">:</span>
              <select
                aria-label="Minutos"
                value={parsed ? parsed.minute : 0}
                onChange={(e) => setTime(parsed ? parsed.hour : 12, Number(e.target.value))}
                className={selectClass}
              >
                {minutes.map((m) => (
                  <option key={m} value={m}>{pad(m)}</option>
                ))}
              </select>
            </div>
          )}

          <div className="flex items-center gap-2 pt-0.5">
            <button
              type="button"
              onClick={() => {
                emit(mode === 'time' ? today : { ...today, hour: parsed?.hour ?? today.hour, minute: parsed?.minute ?? today.minute });
                setView({ year: today.year, month: today.month });
              }}
              className="px-3.5 py-2 rounded-lg border border-card-border text-[11px] font-black uppercase tracking-widest text-muted-foreground hover:text-re-dorado hover:border-re-dorado/60 transition-all"
            >
              {mode === 'time' ? 'Ahora' : 'Hoy'}
            </button>
            {!required && parsed && (
              <button
                type="button"
                onClick={() => { onChange(''); setOpen(false); }}
                className="px-3.5 py-2 rounded-lg border border-card-border text-[11px] font-black uppercase tracking-widest text-muted-foreground hover:text-re-rojo hover:border-re-rojo/60 transition-all"
              >
                Borrar
              </button>
            )}
            <button
              type="button"
              onClick={() => setOpen(false)}
              className="ml-auto px-5 py-2 rounded-lg bg-re-rojo text-white text-[11px] font-black uppercase tracking-widest shadow-lg shadow-re-rojo/25 hover:bg-re-rojo/90 transition-all"
            >
              Aceptar
            </button>
          </div>
        </div>,
        document.body,
      )}
    </div>
  );
}
