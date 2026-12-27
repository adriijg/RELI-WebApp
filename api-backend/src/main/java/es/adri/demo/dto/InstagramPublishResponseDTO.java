package es.adri.demo.dto;

import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Resultado de publicar una historia de verdad en Instagram. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class InstagramPublishResponseDTO {

    private Long publicationId;
    private String type;
    private String status;
    private boolean published;
    private String imageUrl;
    private String containerId;
    private String containerStatus;
    /** Identificador del medio publicado que devuelve Meta. */
    private String mediaId;
    private LocalDateTime publishedAt;
    private String message;
}
