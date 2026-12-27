package es.adri.demo.service;

import java.time.LocalDateTime;
import java.time.ZoneId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Reloj de la automatización de Instagram: cada 15 minutos evalúa los
 * disparadores que dependen de la hora (previa 24 h, hoy jugamos 2 h,
 * quinteto el viernes por la mañana, clasificación tras el lunes).
 * Los que dependen de datos nuevos (nuevo horario, resultado) también
 * se evalúan justo después de cada sincronización FFM.
 *
 * <p>Con el interruptor apagado la evaluación no hace nada; en modo
 * prueba genera y registra sin publicar.
 */
@Component
public class InstagramAutomationScheduler {

    private static final Logger log = LoggerFactory.getLogger(InstagramAutomationScheduler.class);
    private static final ZoneId MADRID = ZoneId.of("Europe/Madrid");

    private final InstagramAutomationEngine engine;

    public InstagramAutomationScheduler(InstagramAutomationEngine engine) {
        this.engine = engine;
    }

    @Scheduled(cron = "${app.instagram.automation-cron:0 */15 * * * *}", zone = "Europe/Madrid")
    public void evaluate() {
        try {
            int acted = engine.evaluate(LocalDateTime.now(MADRID));
            if (acted > 0) {
                log.info("Automatización Instagram: {} historia(s) generada(s)", acted);
            }
        } catch (Exception e) {
            log.error("Automatización Instagram: fallo en la evaluación programada", e);
        }
    }
}
