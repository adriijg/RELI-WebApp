package es.adri.demo.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Registro de publicaciones de Instagram generadas desde la web.
 *
 * Se registran vistas previas (PREVIEW), pruebas dry-run (DRY_RUN) y
 * publicaciones reales (PUBLISHED) del panel admin. El registro permite
 * deduplicar por {@code dedupeKey} para no publicar dos veces la misma
 * historia, también cuando lleguen los disparadores del scraping.
 */
@Entity
@Table(name = "instagram_publications",
        uniqueConstraints = @UniqueConstraint(name = "uq_instagram_publications_dedupe", columnNames = "dedupe_key"))
@Getter
@Setter
@NoArgsConstructor
public class InstagramPublication extends BaseEntity {

    public enum Type {
        NUEVO_HORARIO, PREPARTIDO, HOY_JUGAMOS, VICTORIA, DERROTA_EMPATE, QUINTETO, CLASIFICACION
    }

    public enum Status {
        PREVIEW, DRY_RUN, SCHEDULED, PUBLISHED, DISCARDED, FAILED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private Type type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private Status status = Status.PREVIEW;

    /** Clave de deduplicación, p. ej. "PREPARTIDO:match:42" o "QUINTETO:season:3:jornada:12". */
    @Column(name = "dedupe_key", nullable = false, length = 160)
    private String dedupeKey;

    private Long matchId;

    private Long seasonId;

    private Integer jornada;

    /** Título legible para el panel, p. ej. "Prepartido vs Cubrasl F.S. (J12)". */
    @Column(length = 200)
    private String title;

    /** URL pública en Supabase desde la que Meta descarga la imagen. */
    @Column(length = 500)
    private String imageUrl;

    /** Contenedor de medios creado en Meta (aún sin publicar en dry-run). */
    @Column(length = 64)
    private String containerId;

    /** Último estado del contenedor según Meta: IN_PROGRESS, FINISHED, ERROR... */
    @Column(length = 32)
    private String containerStatus;

    /** Identificador del medio publicado que devuelve Meta al publicar. */
    @Column(length = 64)
    private String mediaId;

    private LocalDateTime publishedAt;
}
