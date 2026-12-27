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
 * Interruptor y registro de la automatización de Instagram.
 *
 * El interruptor nace apagado. Con él encendido, el motor
 * ({@link InstagramAutomationEngine}) genera las historias de los
 * disparadores; si además {@code INSTAGRAM_DRY_RUN} sigue activo, se
 * queda en modo prueba y no publica nada.
 */
@Service
public class InstagramAutomationService {

    private final InstagramAutomationConfigRepository configRepository;
    private final InstagramPublicationRepository publicationRepository;
    private final MetaInstagramClient metaClient;

    public InstagramAutomationService(InstagramAutomationConfigRepository configRepository,
                                      InstagramPublicationRepository publicationRepository,
                                      MetaInstagramClient metaClient) {
        this.configRepository = configRepository;
        this.publicationRepository = publicationRepository;
        this.metaClient = metaClient;
    }

    @Transactional
    public InstagramStatusDTO getStatus() {
        return new InstagramStatusDTO(
                config().isEnabled(),
                metaClient.isDryRun(),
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
