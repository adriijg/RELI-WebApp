package es.adri.demo.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@Entity
@Table(name = "matches", indexes = {
        @Index(name = "idx_match_date_status", columnList = "date, status"),
        @Index(name = "idx_match_competition", columnList = "competition_id")
})
public class Match extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String rival;

    // true = local (aparecemos primero), false = visitante (el rival aparece primero)
    @Column(nullable = false)
    private boolean home = true;

    private LocalDateTime date;

    private String location;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private MatchStatus status = MatchStatus.SCHEDULED;

    private Integer ourGoals = 0;
    private Integer rivalGoals = 0;

    private Integer jornada;

    // Fecha en la que se aviso por email del horario confirmado (null = sin avisar).
    // Solo se marca cuando SMTP acepta el correo, nunca al encolarlo.
    private LocalDateTime scheduleNotifiedAt;

    // Fecha/hora y sede que se avisaron: si la federacion las cambia despues,
    // el aviso se repite con los datos nuevos; si no cambian, no se repite.
    private LocalDateTime scheduleNotifiedDate;

    private String scheduleNotifiedLocation;

    @Enumerated(EnumType.STRING)
    @Column(length = 30)
    private MatchPhase phase;

    @Column(name = "group_name", length = 60)
    private String groupName;

    @Column(nullable = false, columnDefinition = "boolean default false")
    private boolean manual = false;

    // El resultado lo tecleó Adrián en la web (no vino del scraping): la
    // historia automática de resultado no debe salir, la sube él a mano.
    // Una vez marcado no se desmarca aunque luego llegue por scraping.
    @Column(nullable = false, columnDefinition = "boolean default false")
    private boolean resultEnteredManually = false;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "competition_id", nullable = false)
    private Competition competition;

    public Match(Long id, String rival, boolean home, LocalDateTime date, String location, MatchStatus status,
                 Integer ourGoals, Integer rivalGoals, Integer jornada, LocalDateTime scheduleNotifiedAt,
                 MatchPhase phase, String groupName, boolean manual, Competition competition) {
        this.id = id;
        this.rival = rival;
        this.home = home;
        this.date = date;
        this.location = location;
        this.status = status != null ? status : MatchStatus.SCHEDULED;
        this.ourGoals = ourGoals;
        this.rivalGoals = rivalGoals;
        this.jornada = jornada;
        this.scheduleNotifiedAt = scheduleNotifiedAt;
        this.phase = phase;
        this.groupName = groupName;
        this.manual = manual;
        this.competition = competition;
    }

    public Match(Long id, String rival, boolean home, LocalDateTime date, String location, MatchStatus status,
                 Integer ourGoals, Integer rivalGoals, Integer jornada, LocalDateTime scheduleNotifiedAt,
                 Competition competition) {
        this(id, rival, home, date, location, status, ourGoals, rivalGoals, jornada, scheduleNotifiedAt,
                null, null, false, competition);
    }

    public Match(Long id, String rival, boolean home, LocalDateTime date, String location, MatchStatus status,
                 Integer ourGoals, Integer rivalGoals, Integer jornada, LocalDateTime scheduleNotifiedAt,
                 MatchPhase phase, String groupName, Competition competition) {
        this(id, rival, home, date, location, status, ourGoals, rivalGoals, jornada, scheduleNotifiedAt,
                phase, groupName, false, competition);
    }
}
