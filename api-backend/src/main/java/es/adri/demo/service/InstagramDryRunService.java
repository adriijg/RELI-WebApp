package es.adri.demo.service;

import es.adri.demo.dto.InstagramDryRunResponseDTO;
import es.adri.demo.model.InstagramPublication;
import es.adri.demo.repository.InstagramPublicationRepository;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/**
 * Prueba dry-run de publicación de historias.
 *
 * <p>Flujo completo menos el último paso: el JPEG se sube a Supabase
 * Storage (Meta descarga la imagen desde una URL pública, no acepta la
 * subida directa del archivo), se crea el contenedor de historia en Meta
 * y se espera a que Meta lo deje listo (FINISHED). Ahí se para: este
 * servicio nunca llama al paso que publica, aunque
 * {@code INSTAGRAM_DRY_RUN} sea false. Publicar de verdad es el botón
 * manual aparte ({@link InstagramPublishService}).
 * El contenedor caduca solo a las 24 horas y en Instagram no aparece nada.
 */
@Service
public class InstagramDryRunService {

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
    public InstagramDryRunService(ImageStorageService imageStorageService,
                                  MetaInstagramClient metaClient,
                                  InstagramPublicationRepository publicationRepository) {
        this(imageStorageService, metaClient, publicationRepository, Thread::sleep);
    }

    InstagramDryRunService(ImageStorageService imageStorageService,
                           MetaInstagramClient metaClient,
                           InstagramPublicationRepository publicationRepository,
                           Sleeper sleeper) {
        this.imageStorageService = imageStorageService;
        this.metaClient = metaClient;
        this.publicationRepository = publicationRepository;
        this.sleeper = sleeper;
    }

    public InstagramDryRunResponseDTO dryRun(MultipartFile file, String type, String title,
                                            Long matchId, Long seasonId, Integer jornada) {
        InstagramPublication.Type publicationType;
        try {
            publicationType = InstagramPublication.Type.valueOf(
                    type == null ? "" : type.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Tipo de publicación no válido: " + type);
        }
        // Antes de subir nada: si Meta no está configurado, 503 claro.
        metaClient.requireConfigured();

        ImageStorageService.UploadedImage uploaded = imageStorageService.uploadInstagramStory(file);

        InstagramPublication publication = new InstagramPublication();
        publication.setType(publicationType);
        publication.setStatus(InstagramPublication.Status.DRY_RUN);
        publication.setDedupeKey("DRYRUN:" + publicationType.name() + ":" + UUID.randomUUID());
        publication.setMatchId(matchId);
        publication.setSeasonId(seasonId);
        publication.setJornada(jornada);
        publication.setTitle(title == null || title.isBlank() ? "Prueba dry-run" : title.trim());
        publication.setImageUrl(uploaded.url());
        publication = publicationRepository.save(publication);

        try {
            String containerId = metaClient.createStoryContainer(uploaded.url());
            publication.setContainerId(containerId);
            String containerStatus = pollUntilReady(containerId);
            publication.setContainerStatus(containerStatus);
            if ("ERROR".equals(containerStatus) || "EXPIRED".equals(containerStatus)) {
                publication.setStatus(InstagramPublication.Status.FAILED);
                publicationRepository.save(publication);
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                        "Meta dejó el contenedor de historia en estado " + containerStatus
                                + ". No se ha publicado nada.");
            }
            publicationRepository.save(publication);
            return new InstagramDryRunResponseDTO(
                    publication.getId(), publicationType.name(), publication.getStatus().name(),
                    true, false, uploaded.url(), containerId, containerStatus,
                    "Prueba correcta: Meta creó el contenedor y la imagen le vale. "
                            + "No se ha publicado nada; el contenedor caduca en 24 horas.");
        } catch (ResponseStatusException ex) {
            if (publication.getStatus() != InstagramPublication.Status.FAILED) {
                publication.setStatus(InstagramPublication.Status.FAILED);
                publicationRepository.save(publication);
            }
            throw ex;
        }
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
