package es.adri.demo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import es.adri.demo.dto.QuintetRankDTO;
import es.adri.demo.model.Player;
import es.adri.demo.model.Position;
import org.junit.jupiter.api.Test;

/**
 * Regresión: el quinteto del año mostraba el ID en vez del nombre porque el
 * ranking solo llevaba playerId y el front lo resolvía contra los convocados
 * del partido actual.
 */
class QuintetRankDTOTest {

    @Test
    void rankLlevaNombreApodoYPosicion() {
        Player player = new Player();
        player.setId(42L);
        player.setName("Adrián");
        player.setNickname("Adri");
        player.setPosition(Position.ALA);

        QuintetRankDTO row = QuintetRankDTO.of(player, 7);

        assertEquals(42L, row.getPlayerId());
        assertEquals(7, row.getVotes());
        assertEquals("Adrián", row.getName());
        assertEquals("Adri", row.getNickname());
        assertEquals("ALA", row.getPosition());
    }

    @Test
    void jugadorBorradoNoRompeElRanking() {
        QuintetRankDTO row = new QuintetRankDTO(99L, 3);
        assertEquals(99L, row.getPlayerId());
        assertNull(row.getName());
    }
}
