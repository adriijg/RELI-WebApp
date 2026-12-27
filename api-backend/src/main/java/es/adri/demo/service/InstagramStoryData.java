package es.adri.demo.service;

import es.adri.demo.model.InstagramPublication;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Datos normalizados de una historia para el render en servidor.
 * Es el espejo de lo que storyData.js prepara para el canvas del panel:
 * mismos tipos, mismos textos y misma clave de deduplicación.
 */
public record InstagramStoryData(
        InstagramPublication.Type type,
        String title,
        String dedupeKey,
        Long matchId,
        Long seasonId,
        Integer jornada,
        String rival,
        boolean home,
        LocalDateTime date,
        String location,
        Integer ourGoals,
        Integer rivalGoals,
        List<Scorer> scorers,
        List<StandingRow> rows,
        NextMatch nextMatch,
        List<QuintetPlayer> players,
        Integer hoursToGo,
        boolean scheduleUpdated) {

    public record Scorer(String name, int goals) {
    }

    public record StandingRow(int position, String teamName, int points, boolean isUs) {
    }

    public record NextMatch(String rival, boolean home, Integer jornada, LocalDateTime date) {
    }

    public record QuintetPlayer(String name, String position, Integer jerseyNumber, boolean mvp) {
    }

    public static Builder builder(InstagramPublication.Type type, String title, String dedupeKey) {
        return new Builder(type, title, dedupeKey);
    }

    public static final class Builder {
        private final InstagramPublication.Type type;
        private final String title;
        private final String dedupeKey;
        private Long matchId;
        private Long seasonId;
        private Integer jornada;
        private String rival;
        private boolean home;
        private LocalDateTime date;
        private String location;
        private Integer ourGoals;
        private Integer rivalGoals;
        private List<Scorer> scorers = List.of();
        private List<StandingRow> rows = List.of();
        private NextMatch nextMatch;
        private List<QuintetPlayer> players = List.of();
        private Integer hoursToGo;
        private boolean scheduleUpdated;

        private Builder(InstagramPublication.Type type, String title, String dedupeKey) {
            this.type = type;
            this.title = title;
            this.dedupeKey = dedupeKey;
        }

        public Builder matchId(Long v) { this.matchId = v; return this; }
        public Builder seasonId(Long v) { this.seasonId = v; return this; }
        public Builder jornada(Integer v) { this.jornada = v; return this; }
        public Builder rival(String v) { this.rival = v; return this; }
        public Builder home(boolean v) { this.home = v; return this; }
        public Builder date(LocalDateTime v) { this.date = v; return this; }
        public Builder location(String v) { this.location = v; return this; }
        public Builder score(Integer ours, Integer rivals) { this.ourGoals = ours; this.rivalGoals = rivals; return this; }
        public Builder scorers(List<Scorer> v) { this.scorers = v == null ? List.of() : v; return this; }
        public Builder rows(List<StandingRow> v) { this.rows = v == null ? List.of() : v; return this; }
        public Builder nextMatch(NextMatch v) { this.nextMatch = v; return this; }
        public Builder players(List<QuintetPlayer> v) { this.players = v == null ? List.of() : v; return this; }
        public Builder hoursToGo(Integer v) { this.hoursToGo = v; return this; }
        public Builder scheduleUpdated(boolean v) { this.scheduleUpdated = v; return this; }

        public InstagramStoryData build() {
            return new InstagramStoryData(type, title, dedupeKey, matchId, seasonId, jornada,
                    rival, home, date, location, ourGoals, rivalGoals, scorers, rows,
                    nextMatch, players, hoursToGo, scheduleUpdated);
        }
    }
}
