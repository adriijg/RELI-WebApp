package es.adri.demo.controller;

import es.adri.demo.dto.InstagramDryRunResponseDTO;
import es.adri.demo.dto.InstagramPublishResponseDTO;
import es.adri.demo.dto.InstagramPreviewRequestDTO;
import es.adri.demo.dto.InstagramPublicationDTO;
import es.adri.demo.dto.InstagramStatusDTO;
import es.adri.demo.service.InstagramAutomationService;
import es.adri.demo.service.InstagramDryRunService;
import es.adri.demo.service.InstagramPublishService;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Instagram desde el panel admin.
 *
 * Estado, interruptor general de automatización (apagado por defecto),
 * registro de vistas previas, prueba dry-run (crea el contenedor en Meta
 * y se para antes de publicar) y publicación manual de una historia con
 * confirmación del admin. La automatización por disparadores del
 * scraping todavía no existe.
 */
@RestController
@RequestMapping("/api/admin/instagram")
@PreAuthorize("hasRole('ADMIN')")
public class AdminInstagramController {

    private final InstagramAutomationService instagramAutomationService;
    private final InstagramDryRunService instagramDryRunService;
    private final InstagramPublishService instagramPublishService;

    public AdminInstagramController(InstagramAutomationService instagramAutomationService,
                                    InstagramDryRunService instagramDryRunService,
                                    InstagramPublishService instagramPublishService) {
        this.instagramAutomationService = instagramAutomationService;
        this.instagramDryRunService = instagramDryRunService;
        this.instagramPublishService = instagramPublishService;
    }

    @GetMapping("/status")
    public InstagramStatusDTO status() {
        return instagramAutomationService.getStatus();
    }

    @PutMapping("/enabled")
    public InstagramStatusDTO setEnabled(@RequestBody Map<String, Boolean> body) {
        return instagramAutomationService.setEnabled(Boolean.TRUE.equals(body.get("enabled")));
    }

    /**
     * Prueba dry-run: sube el JPEG a Supabase, crea el contenedor de
     * historia en Meta y espera a que esté listo. Nunca publica.
     */
    @PostMapping("/publications/dry-run")
    @ResponseStatus(HttpStatus.CREATED)
    public InstagramDryRunResponseDTO dryRun(@RequestParam("file") MultipartFile file,
                                             @RequestParam("type") String type,
                                             @RequestParam(value = "title", required = false) String title,
                                             @RequestParam(value = "matchId", required = false) Long matchId,
                                             @RequestParam(value = "seasonId", required = false) Long seasonId,
                                             @RequestParam(value = "jornada", required = false) Integer jornada) {
        return instagramDryRunService.dryRun(file, type, title, matchId, seasonId, jornada);
    }

    /**
     * Publica la historia de verdad en @reallisiados. Acción manual del
     * admin con confirmación en el panel; si la misma historia ya se
     * publicó responde 409 salvo {@code force=true}.
     */
    @PostMapping("/publications/publish")
    @ResponseStatus(HttpStatus.CREATED)
    public InstagramPublishResponseDTO publish(@RequestParam("file") MultipartFile file,
                                               @RequestParam("type") String type,
                                               @RequestParam(value = "title", required = false) String title,
                                               @RequestParam(value = "matchId", required = false) Long matchId,
                                               @RequestParam(value = "seasonId", required = false) Long seasonId,
                                               @RequestParam(value = "jornada", required = false) Integer jornada,
                                               @RequestParam(value = "dedupeKey", required = false) String dedupeKey,
                                               @RequestParam(value = "force", required = false, defaultValue = "false") boolean force) {
        return instagramPublishService.publish(file, type, title, matchId, seasonId, jornada, dedupeKey, force);
    }

    @PostMapping("/publications/preview")
    @ResponseStatus(HttpStatus.CREATED)
    public InstagramPublicationDTO registerPreview(@Valid @RequestBody InstagramPreviewRequestDTO request) {
        return instagramAutomationService.registerPreview(request);
    }
}
