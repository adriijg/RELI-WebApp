package es.adri.demo.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Chequeos automáticos ligeros con la federación (hora peninsular).
 *
 * <p>Nunca se baja la temporada entera: cada chequeo pide como mucho una
 * jornada por competición (~3 peticiones).
 *
 * <ul>
 *   <li><b>Lunes 09:00</b>: resultados de la jornada del fin de semana y
 *       horarios de la siguiente si ya están publicados.</li>
 *   <li><b>Lunes 17:00</b>: reintento solo de lo que devolviera nulo o
 *       incompleto por la mañana.</li>
 *   <li><b>Martes a sábado 09:00</b>: solo lo que siga pendiente, sobre
 *       todo los horarios de la siguiente jornada hasta que aparezcan.
 *       Si ya está todo, no se hace ninguna petición.</li>
 *   <li><b>Domingo: nada automático.</b> La sincronización tras el partido
 *       la pide Adrián a mano desde el panel.</li>
 * </ul>
 *
 * Activo por defecto: se apaga con {@code FFM_SYNC_ENABLED=false}. Las
 * credenciales van por variables de entorno (FFM_USER / FFM_PASS /
 * FFM_DEVICE_ID), nunca en el repo.
 */
@Component
@ConditionalOnProperty(name = "app.ffm.sync-schedule-enabled", havingValue = "true")
public class FfmSyncScheduler {

    private static final Logger log = LoggerFactory.getLogger(FfmSyncScheduler.class);
    private static final String ZONE = "Europe/Madrid";

    private final FfmSyncService ffmSyncService;
    private final AdminAlertService adminAlertService;

    public FfmSyncScheduler(FfmSyncService ffmSyncService, AdminAlertService adminAlertService) {
        this.ffmSyncService = ffmSyncService;
        this.adminAlertService = adminAlertService;
    }

    @Scheduled(cron = "${app.ffm.sync-cron-monday-morning:0 0 9 * * MON}", zone = ZONE)
    public void mondayMorning() {
        run(FfmSyncService.ScheduledCheck.MONDAY_MORNING);
    }

    @Scheduled(cron = "${app.ffm.sync-cron-monday-afternoon:0 0 17 * * MON}", zone = ZONE)
    public void mondayAfternoon() {
        run(FfmSyncService.ScheduledCheck.MONDAY_AFTERNOON);
    }

    @Scheduled(cron = "${app.ffm.sync-cron-daily:0 0 9 * * TUE-SAT}", zone = ZONE)
    public void dailyPending() {
        run(FfmSyncService.ScheduledCheck.DAILY);
    }

    private void run(FfmSyncService.ScheduledCheck check) {
        log.info("Chequeo programado FFM {}: inicio", check);
        try {
            ffmSyncService.syncScheduled(check);
            log.info("Chequeo programado FFM {}: fin", check);
        } catch (Exception e) {
            log.error("Chequeo programado FFM {}: error general", check, e);
            adminAlertService.alert("ffm-scheduler-failure",
                    "Fallo general en el scraping automático de la federación",
                    "El chequeo programado " + check + " falló entero: " + e.getMessage());
        }
    }
}
