package es.adri.demo.service;

import es.adri.demo.dto.InstagramPreviewRequestDTO;
import es.adri.demo.dto.InstagramPublicationDTO;
import es.adri.demo.dto.InstagramStatusDTO;
import es.adri.demo.model.InstagramAutomationConfig;
import es.adri.demo.model.InstagramPublication;
import es.adri.demo.repository.InstagramAutomationConfigRepository;
import es.adri.demo.repository.InstagramPublicationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Automatización de Instagram (fase 1: registro e interruptor).
 *
 * Todavía no publica ni programa nada: solo guarda el interruptor general
 * (apagado por defecto) y el registro de vistas previas generadas en el
 * panel, deduplicado por clave. Los disparadores del scraping (fase 2) y
 * la publicación automática (fase 3) se apoyarán en este registro.
 */
@Service
public class InstagramAutomationService {

    private final InstagramAutomationConfigRepository configRepository;
    private final InstagramPublicationRepository publicationRepository;

    public InstagramAutomationService(InstagramAutomationConfigRepository configRepository,
                                      InstagramPublicationRepository publicationRepository) {
        this.configRepository = configRepository;
        this.publicationRepository = publicationRepository;
    }

    @Transactional
    public InstagramStatusDTO getStatus() {
        return new InstagramStatusDTO(
                config().isEnabled(),
                publicationRepository.findTop50ByOrderByCreatedAtDesc().stream()
                        .map(InstagramPublicationDTO::of)
                        .toList());
    }

    @Transactional
    public InstagramStatusDTO setEnabled(boolean enabled) {
        InstagramAutomationConfig config = config();
        config.setEnabled(enabled);
        configRepository.save(config);
        return getStatus();
    }

    /**
     * Registra una vista previa generada en el panel. Si la clave ya
     * existía devuelve el registro anterior sin duplicar: es la misma
     * deduplicación que usarán los disparadores automáticos.
     */
    @Transactional
    public InstagramPublicationDTO registerPreview(InstagramPreviewRequestDTO request) {
        InstagramPublication.Type type;
        try {
            type = InstagramPublication.Type.valueOf(request.getType().trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Tipo de publicación no válido: " + request.getType());
        }

        return publicationRepository.findByDedupeKey(request.getDedupeKey().trim())
                .map(InstagramPublicationDTO::of)
                .orElseGet(() -> {
                    InstagramPublication publication = new InstagramPublication();
                    publication.setType(type);
                    publication.setStatus(InstagramPublication.Status.PREVIEW);
                    publication.setDedupeKey(request.getDedupeKey().trim());
                    publication.setMatchId(request.getMatchId());
                    publication.setSeasonId(request.getSeasonId());
                    publication.setJornada(request.getJornada());
                    publication.setTitle(request.getTitle());
                    return InstagramPublicationDTO.of(publicationRepository.save(publication));
                });
    }

    private InstagramAutomationConfig config() {
        return configRepository.findById(1L)
                .orElseGet(() -> configRepository.save(new InstagramAutomationConfig()));
    }
}
