package es.adri.demo.service;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Ejecuta una acción cuando la transacción actual haya hecho commit.
 * <p>
 * Para correos que dependen de datos recién guardados (token de verificación,
 * horario de un partido): enviar antes del commit puede entregar un enlace
 * cuyo token aún no existe en BD, o avisar de un cambio que luego hace
 * rollback. Sin transacción activa, ejecuta al momento.
 */
final class AfterCommit {

    private AfterCommit() {
    }

    static void run(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()
                && TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }
}
