package es.adri.demo.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Interruptor general de la automatización de Instagram (fila única, id=1).
 *
 * Nace apagado: en la fase 1 no se publica ni se programa nada, solo se
 * generan vistas previas en el panel. Las fases 2 y 3 consultarán este
 * flag antes de disparar o publicar cualquier historia.
 */
@Entity
@Table(name = "instagram_automation_config")
@Getter
@Setter
@NoArgsConstructor
public class InstagramAutomationConfig extends BaseEntity {

    @Id
    private Long id = 1L;

    @Column(nullable = false)
    private boolean enabled = false;
}
