package es.adri.demo.dto;

import es.adri.demo.model.InstagramPublication;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class InstagramPublicationDTO {

    private Long id;
    private String type;
    private String status;
    private String dedupeKey;
    private Long matchId;
    private Long seasonId;
    private Integer jornada;
    private String title;
    private String imageUrl;
    private String containerId;
    private String containerStatus;
    private String mediaId;
    private LocalDateTime createdAt;
    private LocalDateTime publishedAt;

    public static InstagramPublicationDTO of(InstagramPublication publication) {
        return new InstagramPublicationDTO(
                publication.getId(),
                publication.getType().name(),
                publication.getStatus().name(),
                publication.getDedupeKey(),
                publication.getMatchId(),
                publication.getSeasonId(),
                publication.getJornada(),
                publication.getTitle(),
                publication.getImageUrl(),
                publication.getContainerId(),
                publication.getContainerStatus(),
                publication.getMediaId(),
                publication.getCreatedAt(),
                publication.getPublishedAt());
    }
}
