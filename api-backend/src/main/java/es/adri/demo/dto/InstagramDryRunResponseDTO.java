package es.adri.demo.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Resultado de la prueba dry-run: contenedor creado, nada publicado. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class InstagramDryRunResponseDTO {

    private Long publicationId;
    private String type;
    private String status;
    private boolean dryRun;
    private boolean published;
    private String imageUrl;
    private String containerId;
    private String containerStatus;
    private String message;
}
