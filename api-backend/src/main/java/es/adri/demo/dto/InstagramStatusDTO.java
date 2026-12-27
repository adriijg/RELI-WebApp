package es.adri.demo.dto;

import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Estado de la automatización de Instagram para el panel admin. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class InstagramStatusDTO {

    /** Interruptor general. Apagado por defecto: nada se publica solo. */
    private boolean enabled;

    /** Modo prueba de la automatización (INSTAGRAM_DRY_RUN). */
    private boolean dryRun;

    /** Últimas publicaciones registradas (vistas previas, dry-run, reales). */
    private List<InstagramPublicationDTO> publications;
}
