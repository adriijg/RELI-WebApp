package es.adri.demo.service;

import es.adri.demo.dto.InstagramPublishResponseDTO;
import es.adri.demo.model.InstagramPublication;
import es.adri.demo.repository.InstagramPublicationRepository;
import java.time.LocalDateTime;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/**
 * Publicación manual de una historia de Instagram desde el panel admin.
 *
 * <p>Flujo completo: el JPEG se sube a Supabase Storage (Meta descarga la
 * imagen desde una URL pública, no acepta la subida directa del archivo),
 * se crea el contenedor de historia en Meta, se espera a que esté listo
 * (FINISHED) y solo entonces se llama a {@code media_publish}.
 *
 * <p>Es una acción manual explícita de un admin, con confirmación en
 * pantalla, así que publica aunque {@code INSTAGRAM_DRY_RUN} sea true:
 * ese flag protege la automatización futura (disparadores del scraping,
 * todavía apagados y sin montar), no este botón.
 *
 * <p>Anti-doble-publicación: si ya existe una publicación PUBLISHED de la
 * misma historia (misma clave, p. ej. {@code HOY_JUGAMOS:match:16}) se
 * responde 409 sin llamar a Meta, salvo que la petición traiga
 * {@code force=true} tras la segunda confirmación en el panel.
 */
@Service
public class InstagramPublishService {

    static final int MAX_POLLS = 15;
    static final long POLL_DELAY_MS = 2_000;

    private final ImageStorageService imageStorageService;
    private final MetaInstagramClient metaClient;
    private final InstagramPublicationRepository publicationRepository;
    private final Sleeper sleeper;

    @FunctionalInterface
    interface Sleeper {
        void sleep(long millis) throws InterruptedException;
    }

    @Autowired
    public InstagramPublishService(ImageStorageService imageStorageService,
                                   MetaInstagramClient metaClient,
                                   InstagramPublicationRepository publicationRepository) {
        this(imageStorageService, metaClient, publicationRepository, Thread::sleep);
    }

    InstagramPublishService(ImageStorageService imageStorageService,
                            MetaInstagramClient metaClient,
                            InstagramPublicationRepository publicationRepository,
                            Sleeper sleeper) {
        this.imageStorageService = imageStorageService;
        this.metaClient = metaClient;
        this.publicationRepository = publicationRepository;
        this.sleeper = sleeper;
    }

    public InstagramPublishResponseDTO publish(MultipartFile file, String type, String title,
                                               Long matchId, Long seasonId, Integer jornada,
                                               String dedupeKey, boolean force) {
        InstagramPublication.Type publicationType;
        try {
            publicationType = InstagramPublication.Type.valueOf(
                    type == null ? "" : type.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Tipo de publicación no válido: " + type);
        }
        // Antes de subir nada: si Meta no está configurado, 503 claro.
        metaClient.requireConfigured();

        String storyKey = storyKey(publicationType, matchId, seasonId, jornada, dedupeKey);
        String publishPrefix = "PUBLISH:" + storyKey + ":";
        if (!force && publicationRepository.existsByDedupeKeyStartingWithAndStatus(
                publishPrefix, InstagramPublication.Status.PUBLISHED)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Esta historia ya se publicó en Instagram. "
                            + "Si quieres publicarla otra vez, confírmalo en el panel.");
        }

        ImageStorageService.UploadedImage uploaded = imageStorageService.uploadInstagramStory(file);

        InstagramPublication publication = new InstagramPublication();
        publication.setType(publicationType);
        publication.setStatus(InstagramPublication.Status.SCHEDULED);
        publication.setDedupeKey(publishPrefix + UUID.randomUUID());
        publication.setMatchId(matchId);
        publication.setSeasonId(seasonId);
        publication.setJornada(jornada);
        publication.setTitle(title == null || title.isBlank() ? "Historia de Instagram" : title.trim());
        publication.setImageUrl(uploaded.url());
        publication = publicationRepository.save(publication);

        try {
            String containerId = metaClient.createStoryContainer(uploaded.url());
            publication.setContainerId(containerId);
            String containerStatus = pollUntilReady(containerId);
            publication.setContainerStatus(containerStatus);
            if (!"FINISHED".equals(containerStatus)) {
                publication.setStatus(InstagramPublication.Status.FAILED);
                publicationRepository.save(publication);
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                        "Meta dejó el contenedor de historia en estado " + containerStatus
                                + ". No se ha publicado nada.");
            }
            String mediaId = metaClient.publishStoryContainer(containerId);
            publication.setMediaId(mediaId);
            publication.setStatus(InstagramPublication.Status.PUBLISHED);
            publication.setPublishedAt(LocalDateTime.now());
            publicationRepository.save(publication);
            return new InstagramPublishResponseDTO(
                    publication.getId(), publicationType.name(), publication.getStatus().name(),
                    true, uploaded.url(), containerId, containerStatus, mediaId,
                    publication.getPublishedAt(),
                    "Historia publicada en @reallisiados. Será visible durante 24 horas.");
        } catch (ResponseStatusException ex) {
            if (publication.getStatus() != InstagramPublication.Status.FAILED
                    && publication.getStatus() != InstagramPublication.Status.PUBLISHED) {
                publication.setStatus(InstagramPublication.Status.FAILED);
                publicationRepository.save(publication);
            }
            throw ex;
        }
    }

    /**
     * Clave de la historia para el anti-duplicado. El panel manda la suya
     * (p. ej. {@code HOY_JUGAMOS:match:16} o
     * {@code QUINTETO:season:3:jornada:12}); si no llega, se deriva del
     * tipo y del partido/temporada/jornada.
     */
    private String storyKey(InstagramPublication.Type type, Long matchId, Long seasonId,
                            Integer jornada, String dedupeKey) {
        if (dedupeKey != null && !dedupeKey.isBlank()) {
            return dedupeKey.trim();
        }
        if (matchId != null) {
            return type.name() + ":match:" + matchId;
        }
        return type.name() + ":season:" + seasonId + ":jornada:" + jornada;
    }

    private String pollUntilReady(String containerId) {
        String status = "IN_PROGRESS";
        for (int attempt = 0; attempt < MAX_POLLS; attempt++) {
            status = metaClient.containerStatus(containerId);
            if (!"IN_PROGRESS".equals(status)) {
                return status;
            }
            if (attempt < MAX_POLLS - 1) {
                try {
                    sleeper.sleep(POLL_DELAY_MS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return status;
                }
            }
        }
        return status;
    }
}
