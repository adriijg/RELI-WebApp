package es.adri.demo.service;

import java.util.concurrent.locks.ReentrantLock;

/**
 * Puerta única y educada hacia la federación (FFM/Novanet).
 *
 * <p>Todo el scraping Java (sincronización automática y manual por jornada,
 * listado/descarga de actas e importación de acta vía script) comparte el
 * mismo cerrojo: nunca hay dos trabajos a la vez contra Novanet desde
 * nuestra IP con las mismas credenciales. Además, entre peticiones se
 * respeta una pausa mínima con un poco de aleatoriedad, igual que ya hacía
 * el servicio de actas, para no aporrear a la federación ni parecer un
 * robot con cadencia fija.
 */
final class FfmPoliteGate {

    /** Pausa mínima entre peticiones a la federación. */
    static final long MIN_GAP_MS = 2500;

    private static final ReentrantLock LOCK = new ReentrantLock();
    private static long lastFfmCall = 0;
    private static long minGapMs = MIN_GAP_MS;

    private FfmPoliteGate() {
    }

    /** Cerrojo compartido (para quien ya trabaja con tryLock/unlock). */
    static ReentrantLock lockObject() {
        return LOCK;
    }

    /** Bloquea hasta que no haya otro trabajo FFM en curso. */
    static void lock() {
        LOCK.lock();
    }

    /**
     * Intenta quedarse la puerta sin esperar.
     *
     * @return {@code false} si ya hay una importación/sincronización en
     *         curso; el llamante debe saltarse este chequeo y esperar al
     *         siguiente en vez de solaparse.
     */
    static boolean tryAcquire() {
        return LOCK.tryLock();
    }

    static void unlock() {
        LOCK.unlock();
    }

    static boolean isBusy() {
        return LOCK.isLocked();
    }

    /**
     * Pausa de cortesía antes de una petición: garantiza al menos
     * {@link #MIN_GAP_MS} (+ jitter de 0,5-2 s) desde la petición anterior,
     * sea de quien sea (actas, automático o manual por jornada).
     */
    static void politePause() {
        long wait;
        synchronized (FfmPoliteGate.class) {
            long jitter = 500 + (long) (Math.random() * 1500);
            wait = Math.max(0, (lastFfmCall + minGapMs + jitter) - System.currentTimeMillis());
        }
        if (wait > 0) {
            try {
                Thread.sleep(wait);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        synchronized (FfmPoliteGate.class) {
            lastFfmCall = System.currentTimeMillis();
        }
    }

    /** Solo para tests: acorta la pausa y reinicia el reloj de la puerta. */
    static void setMinGapForTest(long gapMs) {
        synchronized (FfmPoliteGate.class) {
            minGapMs = gapMs;
            lastFfmCall = 0;
        }
    }
}
