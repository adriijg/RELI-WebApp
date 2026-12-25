package es.adri.demo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Registro de una vista previa generada en el panel (fase 1, sin publicar). */
@Data
@NoArgsConstructor
public class InstagramPreviewRequestDTO {

    @NotBlank
    @Size(max = 32)
    private String type;

    @NotBlank
    @Size(max = 160)
    private String dedupeKey;

    private Long matchId;

    private Long seasonId;

    private Integer jornada;

    @Size(max = 200)
    private String title;
}
