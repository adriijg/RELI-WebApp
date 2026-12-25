package es.adri.demo.controller;

import es.adri.demo.dto.InstagramPreviewRequestDTO;
import es.adri.demo.dto.InstagramPublicationDTO;
import es.adri.demo.dto.InstagramStatusDTO;
import es.adri.demo.service.InstagramAutomationService;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Instagram automatizado desde el panel admin (fase 1).
 *
 * Solo estado, interruptor general (apagado por defecto) y registro de
 * vistas previas. Nada de esto publica en Instagram todavía.
 */
@RestController
@RequestMapping("/api/admin/instagram")
@PreAuthorize("hasRole('ADMIN')")
public class AdminInstagramController {

    private final InstagramAutomationService instagramAutomationService;

    public AdminInstagramController(InstagramAutomationService instagramAutomationService) {
        this.instagramAutomationService = instagramAutomationService;
    }

    @GetMapping("/status")
    public InstagramStatusDTO status() {
        return instagramAutomationService.getStatus();
    }

    @PutMapping("/enabled")
    public InstagramStatusDTO setEnabled(@RequestBody Map<String, Boolean> body) {
        return instagramAutomationService.setEnabled(Boolean.TRUE.equals(body.get("enabled")));
    }

    @PostMapping("/publications/preview")
    @ResponseStatus(HttpStatus.CREATED)
    public InstagramPublicationDTO registerPreview(@Valid @RequestBody InstagramPreviewRequestDTO request) {
        return instagramAutomationService.registerPreview(request);
    }
}
