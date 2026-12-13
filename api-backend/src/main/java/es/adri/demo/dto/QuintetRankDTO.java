package es.adri.demo.dto;

import es.adri.demo.model.Player;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class QuintetRankDTO {

    private Long playerId;
    private int votes;
    private String name;
    private String nickname;
    private String position;

    public QuintetRankDTO(Long playerId, int votes) {
        this.playerId = playerId;
        this.votes = votes;
    }

    public static QuintetRankDTO of(Player player, int votes) {
        if (player == null) {
            return new QuintetRankDTO(null, votes);
        }
        return new QuintetRankDTO(
                player.getId(),
                votes,
                player.getName(),
                player.getNickname(),
                player.getPosition() != null ? player.getPosition().name() : null);
    }
}
