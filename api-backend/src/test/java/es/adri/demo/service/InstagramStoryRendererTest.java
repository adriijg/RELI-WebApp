package es.adri.demo.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import es.adri.demo.model.InstagramPublication;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.time.LocalDateTime;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/**
 * Render en servidor: cada tipo de historia sale como JPEG 1080x1920
 * válido sin navegador, con la plantilla B del panel.
 */
class InstagramStoryRendererTest {

    private final InstagramStoryRenderer renderer = new InstagramStoryRenderer();
    private static final LocalDateTime DATE = LocalDateTime.of(2027, 1, 3, 17, 10);

    private List<InstagramStoryData> allTypes() {
        return List.of(
                InstagramStoryData.builder(InstagramPublication.Type.NUEVO_HORARIO, "t", "k")
                        .rival("Rival F.S.").home(true).date(DATE)
                        .location("Pabellón Cantueña").jornada(12).build(),
                InstagramStoryData.builder(InstagramPublication.Type.PREPARTIDO, "t", "k")
                        .rival("Rival F.S.").home(true).date(DATE)
                        .location("Pabellón Cantueña").jornada(12).build(),
                InstagramStoryData.builder(InstagramPublication.Type.HOY_JUGAMOS, "t", "k")
                        .rival("Rival F.S.").home(true).date(DATE)
                        .location("Pabellón Cantueña").jornada(12).hoursToGo(2).build(),
                InstagramStoryData.builder(InstagramPublication.Type.VICTORIA, "t", "k")
                        .rival("Rival F.S.").home(true).date(DATE).jornada(11).score(5, 2)
                        .scorers(List.of(new InstagramStoryData.Scorer("Jugador 1", 2))).build(),
                InstagramStoryData.builder(InstagramPublication.Type.DERROTA_EMPATE, "t", "k")
                        .rival("Rival F.S.").home(false).date(DATE).jornada(11).score(2, 4)
                        .scorers(List.of()).build(),
                InstagramStoryData.builder(InstagramPublication.Type.CLASIFICACION, "t", "k")
                        .jornada(11)
                        .rows(List.of(
                                new InstagramStoryData.StandingRow(1, "Equipo A", 30, false),
                                new InstagramStoryData.StandingRow(2, "Real Lisiados", 27, true)))
                        .nextMatch(new InstagramStoryData.NextMatch("Rival F.S.", true, 12, DATE))
                        .build(),
                InstagramStoryData.builder(InstagramPublication.Type.QUINTETO, "t", "k")
                        .jornada(11)
                        .players(List.of(
                                new InstagramStoryData.QuintetPlayer("Jugador 1", "Portero", 1, false),
                                new InstagramStoryData.QuintetPlayer("Jugador 2", "Cierre", 4, true),
                                new InstagramStoryData.QuintetPlayer("Jugador 3", "Ala", 7, false),
                                new InstagramStoryData.QuintetPlayer("Jugador 4", "Ala", 9, false),
                                new InstagramStoryData.QuintetPlayer("Jugador 5", "Pívot", 10, false)))
                        .build());
    }

    @Test
    void everyTypeRendersValidJpeg1080x1920() throws Exception {
        for (InstagramStoryData data : allTypes()) {
            byte[] jpeg = renderer.renderJpeg(data);
            // Magic bytes JPEG: Instagram no acepta PNG para publicar.
            assertEquals((byte) 0xFF, jpeg[0], data.type().name());
            assertEquals((byte) 0xD8, jpeg[1], data.type().name());
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(jpeg));
            assertEquals(1080, image.getWidth(), data.type().name());
            assertEquals(1920, image.getHeight(), data.type().name());
            assertTrue(jpeg.length > 20_000, data.type() + " demasiado pequeña: " + jpeg.length);
        }
    }
}
