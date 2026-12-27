package es.adri.demo.service;

import es.adri.demo.model.InstagramPublication;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDateTime;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import org.springframework.stereotype.Component;

/**
 * Render de historias 1080x1920 en servidor (plantilla B «cartel
 * brutalista»), espejo del canvas de storyRenderer.js del panel.
 *
 * <p>La automatización no tiene navegador: cuando el scraping detecta un
 * horario o un resultado, el backend dibuja la historia él solo con
 * Java2D, usando las mismas fuentes (Anton y Archivo Narrow, OFL) y el
 * mismo escudo que el panel, reutilizados del panel vía recursos del pom. Sin
 * navegador headless: en el NAS esto pesa unos pocos MB y tarda
 * milisegundos. Salida JPEG calidad 0.92, como la exportación del panel.
 */
@Component
public class InstagramStoryRenderer {

    public static final int WIDTH = 1080;
    public static final int HEIGHT = 1920;

    private static final Color RED = new Color(0xE4, 0x00, 0x2B);
    private static final Color BLACK = new Color(0x0D, 0x0D, 0x0D);
    private static final Color GOLD = new Color(0xFF, 0xC7, 0x2C);
    private static final Color WHITE = Color.WHITE;
    private static final Color GREY = new Color(0x9A, 0x9A, 0x9A);
    private static final Locale ES = Locale.forLanguageTag("es-ES");
    private static final String[] DAY_SHORT = {"DOM", "LUN", "MAR", "MIÉ", "JUE", "VIE", "SÁB"};
    private static final String[] MONTH_SHORT =
            {"ENE", "FEB", "MAR", "ABR", "MAY", "JUN", "JUL", "AGO", "SEP", "OCT", "NOV", "DIC"};

    private final Font antonBase;
    private final Font narrowBase;
    private final BufferedImage crest;

    public InstagramStoryRenderer() {
        this.antonBase = loadFont("ANTON_TTF_BASE64");
        this.narrowBase = loadFont("ARCHIVO_NARROW_TTF_BASE64");
        this.crest = loadCrest();
    }

    /** Dibuja la historia y la devuelve como JPEG (calidad 0.92). */
    public byte[] renderJpeg(InstagramStoryData data) {
        BufferedImage image = render(data);
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(0.92f);
            try (ImageOutputStream ios = ImageIO.createImageOutputStream(out)) {
                writer.setOutput(ios);
                writer.write(null, new IIOImage(image, null, null), param);
            } finally {
                writer.dispose();
            }
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo generar el JPEG de la historia", e);
        }
    }

    BufferedImage render(InstagramStoryData data) {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                    RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                    RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setColor(data.type() == InstagramPublication.Type.DERROTA_EMPATE
                    ? new Color(0x14, 0x14, 0x14) : RED);
            g.fillRect(0, 0, WIDTH, HEIGHT);
            switch (data.type()) {
                case NUEVO_HORARIO -> drawNuevoHorario(g, data);
                case PREPARTIDO -> drawPrepartido(g, data);
                case HOY_JUGAMOS -> drawHoyJugamos(g, data);
                case VICTORIA, DERROTA_EMPATE -> drawResultado(g, data);
                case QUINTETO -> drawQuinteto(g, data);
                case CLASIFICACION -> drawClasificacion(g, data);
            }
            return image;
        } finally {
            g.dispose();
        }
    }

    // ---------- Piezas comunes (espejo de storyRenderer.js) ----------

    private Font anton(float size) {
        return antonBase.deriveFont(Font.PLAIN, size);
    }

    private Font narrow(float size) {
        return narrowBase.deriveFont(Font.BOLD, size);
    }

    private int textWidth(Graphics2D g, String text) {
        return g.getFontMetrics().stringWidth(text);
    }

    private float fitSize(Graphics2D g, String text, int maxWidth, float startSize,
                          boolean narrowFont, float minSize) {
        float size = startSize;
        g.setFont(narrowFont ? narrow(size) : anton(size));
        while (size > minSize && textWidth(g, text) > maxWidth) {
            size -= 4;
            g.setFont(narrowFont ? narrow(size) : anton(size));
        }
        return size;
    }

    private List<String> wrapLines(Graphics2D g, String text, int maxWidth, int maxLines) {
        List<String> lines = new ArrayList<>();
        String current = "";
        for (String word : text.trim().split("\\s+")) {
            if (word.isEmpty()) {
                continue;
            }
            String candidate = current.isEmpty() ? word : current + " " + word;
            if (textWidth(g, candidate) <= maxWidth || current.isEmpty()) {
                current = candidate;
            } else {
                lines.add(current);
                current = word;
                if (lines.size() == maxLines - 1) {
                    break;
                }
            }
        }
        if (!current.isEmpty() && lines.size() < maxLines) {
            lines.add(current);
        }
        return lines;
    }

    private int drawTracked(Graphics2D g, String text, int x, int y, int tracking) {
        int cursor = x;
        for (int i = 0; i < text.length(); i++) {
            String ch = text.substring(i, i + 1);
            g.drawString(ch, cursor, y);
            cursor += textWidth(g, ch) + tracking;
        }
        return cursor - x - tracking;
    }

    private int trackedWidth(Graphics2D g, String text, int tracking) {
        int width = -tracking;
        for (int i = 0; i < text.length(); i++) {
            width += textWidth(g, text.substring(i, i + 1)) + tracking;
        }
        return width;
    }

    private void drawBand(Graphics2D g, String kicker, List<String> titleLines, boolean inverted) {
        g.setColor(inverted ? RED : BLACK);
        g.fillPolygon(new int[]{0, WIDTH, WIDTH, 0}, new int[]{0, 0, 470, 585}, 4);
        g.setColor(inverted ? BLACK : GOLD);
        g.setFont(narrow(34));
        drawTracked(g, kicker.toUpperCase(ES), 70, 252, 12);
        g.setColor(WHITE);
        for (int i = 0; i < titleLines.size(); i++) {
            String line = titleLines.get(i).toUpperCase(ES);
            float size = fitSize(g, line, 940, 104, false, 28);
            g.setFont(anton(size));
            g.drawString(line, 70, 368 + i * 100);
        }
    }

    private void drawCrest(Graphics2D g, int x, int y, int width, boolean desaturate) {
        if (crest == null) {
            return;
        }
        int height = (int) Math.round(width * (double) crest.getHeight() / crest.getWidth());
        Graphics2D c = (Graphics2D) g.create();
        try {
            c.translate(x + width / 2.0, y + height / 2.0);
            c.rotate(Math.toRadians(4));
            int pad = 24;
            c.setColor(WHITE);
            c.fillRect(-width / 2 - pad, -height / 2 - pad, width + pad * 2, height + pad * 2);
            c.setColor(BLACK);
            c.setStroke(new BasicStroke(10));
            c.drawRect(-width / 2 - pad, -height / 2 - pad, width + pad * 2, height + pad * 2);
            if (desaturate) {
                c.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.55f));
            }
            c.drawImage(crest, -width / 2, -height / 2, width, height, null);
        } finally {
            c.dispose();
        }
    }

    private int drawTeamName(Graphics2D g, String text, int y, int maxWidth,
                             float startSize, boolean outline) {
        String upper = text.toUpperCase(ES);
        float size = fitSize(g, upper, maxWidth, startSize, false, 72);
        g.setFont(anton(size));
        List<String> lines = List.of(upper);
        if (textWidth(g, upper) > maxWidth) {
            size = Math.min(startSize, 118);
            g.setFont(anton(size));
            lines = wrapLines(g, upper, maxWidth, 2);
            int widest = lines.stream().mapToInt(line -> textWidth(g, line)).max().orElse(0);
            if (widest > maxWidth) {
                size = fitSize(g, lines.get(0), maxWidth, size, false, 56);
                g.setFont(anton(size));
                lines = wrapLines(g, upper, maxWidth, 3);
            }
        }
        for (int i = 0; i < lines.size(); i++) {
            int lineY = (int) Math.round(y + i * size * 0.95);
            if (outline) {
                // Contorno sin relleno, como el strokeText del canvas.
                g.setColor(WHITE);
                g.setStroke(new BasicStroke(3));
                java.awt.font.TextLayout layout = new java.awt.font.TextLayout(
                        lines.get(i), g.getFont(), g.getFontRenderContext());
                g.draw(layout.getOutline(
                        java.awt.geom.AffineTransform.getTranslateInstance(70, lineY)));
            } else {
                g.setColor(BLACK);
                g.drawString(lines.get(i), 80, lineY + 10);
                g.setColor(WHITE);
                g.drawString(lines.get(i), 70, lineY);
            }
        }
        return (int) Math.round(y + lines.size() * size * 0.95);
    }

    private void drawVsBar(Graphics2D g, int y) {
        Graphics2D c = (Graphics2D) g.create();
        try {
            c.translate(70, y);
            c.rotate(Math.toRadians(-3));
            c.setColor(GOLD);
            c.fillRect(0, -62, 168, 84);
            c.setColor(BLACK);
            c.setStroke(new BasicStroke(6));
            c.drawRect(0, -62, 168, 84);
            c.setFont(anton(60));
            c.drawString("VS", 34, 4);
        } finally {
            c.dispose();
        }
    }

    private void drawWhen(Graphics2D g, String time, String dayLabel, String sub) {
        g.setColor(BLACK);
        g.fillPolygon(new int[]{0, WIDTH, WIDTH, 0}, new int[]{1560, 1470, HEIGHT, HEIGHT}, 4);
        g.setColor(GOLD);
        float timeSize = fitSize(g, time, 560, 168, false, 28);
        g.setFont(anton(timeSize));
        g.drawString(time, 70, 1690);
        int timeWidth = textWidth(g, time);
        g.setColor(WHITE);
        g.setFont(anton(62));
        g.drawString(dayLabel, 100 + timeWidth, 1690);
        if (sub != null && !sub.isBlank()) {
            g.setFont(narrow(39));
            g.setColor(WHITE);
            List<String> lines = wrapLines(g, sub.toUpperCase(ES), 900, 2);
            for (int i = 0; i < lines.size(); i++) {
                drawTracked(g, lines.get(i), 70, 1762 + i * 54, 6);
            }
        }
    }

    private void drawFooter(Graphics2D g, String left, String right, Color color) {
        g.setFont(narrow(31));
        g.setColor(color);
        drawTracked(g, left.toUpperCase(ES), 70, 1695, 8);
        String rightText = right.toUpperCase(ES);
        int width = trackedWidth(g, rightText, 8);
        drawTracked(g, rightText, WIDTH - 70 - width, 1695, 8);
    }

    private String jornadaKicker(InstagramStoryData data, String suffix) {
        List<String> parts = new ArrayList<>();
        if (data.jornada() != null) {
            parts.add("Jornada " + data.jornada());
        }
        if (suffix != null && !suffix.isBlank()) {
            parts.add(suffix);
        }
        return parts.isEmpty() ? "Real Lisiados" : String.join(" · ", parts);
    }

    static String formatTime(LocalDateTime date) {
        return String.format("%02d:%02d", date.getHour(), date.getMinute());
    }

    static String formatDayMonth(LocalDateTime date) {
        return DAY_SHORT[date.getDayOfWeek().getValue() % 7] + " " + date.getDayOfMonth()
                + " " + MONTH_SHORT[date.getMonthValue() - 1];
    }

    private String whenSub(InstagramStoryData data) {
        List<String> parts = new ArrayList<>();
        if (data.location() != null && !data.location().isBlank()) {
            parts.add(data.location());
        }
        if (data.home()) {
            parts.add("Entrada libre");
        }
        return String.join(" · ", parts);
    }

    // ---------- Tipos de historia ----------

    private void drawNuevoHorario(Graphics2D g, InstagramStoryData data) {
        drawBand(g, jornadaKicker(data, data.home() ? "En casa" : "Fuera"),
                data.scheduleUpdated()
                        ? List.of("Horario", "actualizado")
                        : List.of("Nuevo", "horario"),
                false);
        drawCrest(g, 730, 415, 290, false);
        int y = drawTeamName(g, "Real Lisiados", 790, 640, 164, false);
        drawVsBar(g, y + 66);
        drawTeamName(g, data.rival(), y + 245, 940, 164, true);
        drawWhen(g, formatTime(data.date()), formatDayMonth(data.date()), whenSub(data));
    }

    private void drawPrepartido(Graphics2D g, InstagramStoryData data) {
        String dayLong = data.date().getDayOfWeek().getDisplayName(TextStyle.FULL, ES);
        drawBand(g, jornadaKicker(data, data.home() ? "En casa" : "Fuera"),
                List.of("Este " + dayLong, "se juega"), false);
        drawCrest(g, 730, 415, 290, false);
        int y = drawTeamName(g, "Real Lisiados", 790, 640, 164, false);
        drawVsBar(g, y + 66);
        drawTeamName(g, data.rival(), y + 245, 940, 164, true);
        if (data.jornada() != null) {
            g.setColor(new Color(255, 255, 255, 82));
            g.setFont(anton(380));
            String ghost = String.valueOf(data.jornada());
            g.drawString(ghost, WIDTH - 24 - textWidth(g, ghost), 1500);
        }
        drawWhen(g, formatTime(data.date()), formatDayMonth(data.date()), whenSub(data));
    }

    private void drawHoyJugamos(Graphics2D g, InstagramStoryData data) {
        drawBand(g, jornadaKicker(data, "Hoy"), List.of("Hoy", "jugamos"), false);
        // Franja de peligro amarilla/negra
        Graphics2D c = (Graphics2D) g.create();
        try {
            c.setClip(0, 560, WIDTH, 54);
            for (int x = -80; x < WIDTH + 80; x += 68) {
                c.setColor(GOLD);
                c.fillPolygon(new int[]{x, x + 34, x + 68, x + 34},
                        new int[]{614, 560, 560, 614}, 4);
                c.setColor(BLACK);
                c.fillPolygon(new int[]{x + 34, x + 68, x + 102, x + 68},
                        new int[]{614, 560, 560, 614}, 4);
            }
        } finally {
            c.dispose();
        }
        drawCrest(g, 770, 470, 240, false);
        if (data.hoursToGo() != null && data.hoursToGo() > 0) {
            Graphics2D chip = (Graphics2D) g.create();
            try {
                chip.translate(70, 700);
                chip.rotate(Math.toRadians(-2));
                chip.setFont(anton(66));
                String label = "EN " + data.hoursToGo() + (data.hoursToGo() == 1 ? " HORA" : " HORAS");
                int width = textWidth(chip, label) + 76;
                chip.setColor(WHITE);
                chip.fillRect(0, -76, width, 104);
                chip.setColor(BLACK);
                chip.setStroke(new BasicStroke(7));
                chip.drawRect(0, -76, width, 104);
                chip.drawString("EN ", 38, 0);
                chip.setColor(RED);
                chip.drawString(label.substring(3), 38 + textWidth(chip, "EN "), 0);
            } finally {
                chip.dispose();
            }
        }
        int y = drawTeamName(g, "Real Lisiados", 900, 940, 128, false);
        drawVsBar(g, y + 60);
        drawTeamName(g, data.rival(), y + 230, 940, 118, true);
        drawWhen(g, formatTime(data.date()), "HOY", whenSub(data));
    }

    private void drawResultado(Graphics2D g, InstagramStoryData data) {
        boolean win = data.ourGoals() > data.rivalGoals();
        boolean draw = data.ourGoals().equals(data.rivalGoals());
        List<String> title = List.of(
                win ? "Victoria" : draw ? "Empate" : "Derrota",
                data.home() ? "en casa" : "fuera");
        drawBand(g, jornadaKicker(data, "Final"), title, !win);
        drawCrest(g, 800, 425, 200, !win);
        drawBigScore(g, data, !win);
        if (!data.scorers().isEmpty()) {
            drawScorers(g, data.scorers(), !win);
        }
        if (!win) {
            g.setFont(narrow(42));
            g.setColor(new Color(0xCF, 0xCF, 0xCF));
            drawTracked(g, draw ? "UN PUNTO. A SEGUIR." : "NO SALIÓ. A SEGUIR.", 70, 1560, 8);
            drawTracked(g, "EL DOMINGO, OTRA FINAL.", 70, 1620, 8);
        }
        drawFooter(g, "Real Lisiados", data.rival(), win ? WHITE : GREY);
    }

    private void drawBigScore(Graphics2D g, InstagramStoryData data, boolean dark) {
        String text = data.ourGoals() + "-" + data.rivalGoals();
        float size = fitSize(g, text, 940, 500, false, 200);
        g.setFont(anton(size));
        int x = (WIDTH - textWidth(g, text)) / 2;
        int y = 1030;
        String ours = String.valueOf(data.ourGoals());
        String rivals = String.valueOf(data.rivalGoals());
        if (dark) {
            g.setColor(new Color(0x8F, 0x8F, 0x8F));
            g.setStroke(new BasicStroke(5));
            for (String[] part : new String[][]{{ours, String.valueOf(x)},
                    {rivals, String.valueOf(x + textWidth(g, ours) + textWidth(g, "-"))}}) {
                java.awt.font.TextLayout layout = new java.awt.font.TextLayout(
                        part[0], g.getFont(), g.getFontRenderContext());
                g.draw(layout.getOutline(java.awt.geom.AffineTransform.getTranslateInstance(
                        Integer.parseInt(part[1]), y)));
            }
            g.setColor(RED);
            g.drawString("-", x + textWidth(g, ours), y);
        } else {
            g.setColor(BLACK);
            g.drawString(text, x + 14, y + 14);
            g.setColor(WHITE);
            g.drawString(ours, x, y);
            g.setColor(GOLD);
            g.drawString("-", x + textWidth(g, ours), y);
            g.setColor(WHITE);
            g.drawString(rivals, x + textWidth(g, ours) + textWidth(g, "-"), y);
        }
    }

    private void drawScorers(Graphics2D g, List<InstagramStoryData.Scorer> scorers, boolean dark) {
        int y = 1090;
        List<InstagramStoryData.Scorer> rows = scorers.stream().limit(5).toList();
        for (int i = 0; i < rows.size(); i++) {
            InstagramStoryData.Scorer scorer = rows.get(i);
            Graphics2D c = (Graphics2D) g.create();
            try {
                c.translate(WIDTH / 2.0, y);
                c.rotate(Math.toRadians(i % 2 == 0 ? -1 : 1));
                c.setColor(dark ? new Color(0x23, 0x23, 0x23) : BLACK);
                c.fillRect(-470, -52, 940, 104);
                String label = scorer.goals() > 1 ? "×" + scorer.goals() + " GOLES" : "GOL";
                c.setFont(narrow(32));
                int labelWidth = textWidth(c, label);
                c.setColor(WHITE);
                float nameSize = fitSize(c, scorer.name().toUpperCase(ES),
                        820 - labelWidth, 54, false, 34);
                c.setFont(anton(nameSize));
                c.drawString(scorer.name().toUpperCase(ES), -436, (int) (nameSize * 0.36));
                c.setColor(dark ? GREY : GOLD);
                c.setFont(narrow(32));
                c.drawString(label, 436 - labelWidth, 12);
            } finally {
                c.dispose();
            }
            y += 122;
        }
    }

    private void drawQuinteto(Graphics2D g, InstagramStoryData data) {
        drawBand(g, jornadaKicker(data, "Votos de la afición"),
                List.of("Quinteto", "ideal"), false);
        drawCrest(g, 800, 425, 190, false);
        int y = 700;
        List<InstagramStoryData.QuintetPlayer> players = data.players().stream().limit(5).toList();
        for (int i = 0; i < players.size(); i++) {
            InstagramStoryData.QuintetPlayer player = players.get(i);
            Graphics2D c = (Graphics2D) g.create();
            try {
                c.translate(WIDTH / 2.0, y);
                c.rotate(Math.toRadians(i % 2 == 0 ? -0.6 : 0.6));
                if (player.mvp()) {
                    c.scale(1.02, 1.02);
                }
                c.setColor(player.mvp() ? GOLD : BLACK);
                c.fillRect(-470, -72, 940, 144);
                c.setColor(player.mvp() ? RED : GOLD);
                c.setFont(anton(74));
                String num = player.jerseyNumber() != null ? String.valueOf(player.jerseyNumber()) : "–";
                c.drawString(num, -436 + (104 - textWidth(c, num)) / 2, 26);
                c.setColor(player.mvp() ? WHITE : new Color(0x2A, 0x2A, 0x2A));
                c.fillRect(-300, -46, 92, 92);
                c.setColor(player.mvp() ? BLACK : new Color(0x66, 0x66, 0x66));
                c.setStroke(new BasicStroke(4, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER,
                        10, new float[]{10, 8}, 0));
                c.drawRect(-300, -46, 92, 92);
                c.setColor(player.mvp() ? BLACK : new Color(0xAA, 0xAA, 0xAA));
                c.setFont(narrow(21));
                c.drawString("FOTO", -300 + (92 - textWidth(c, "FOTO")) / 2, 8);
                c.setColor(player.mvp() ? BLACK : WHITE);
                String name = player.mvp() ? player.name() + " ★" : player.name();
                float nameSize = fitSize(c, name.toUpperCase(ES), 620, 58, false, 36);
                c.setFont(anton(nameSize));
                c.drawString(name.toUpperCase(ES), -176, 6);
                c.setColor(player.mvp() ? BLACK : GOLD);
                c.setFont(narrow(29));
                drawTracked(c, (player.mvp() ? "MVP de la jornada"
                        : player.position() == null ? "" : player.position()).toUpperCase(ES),
                        -176, 48, 6);
            } finally {
                c.dispose();
            }
            y += 160;
        }
        drawFooter(g, "Vota en la web", "Cada jornada", WHITE);
    }

    private void drawClasificacion(Graphics2D g, InstagramStoryData data) {
        drawBand(g, data.jornada() != null ? "Tras la jornada " + data.jornada() : "Clasificación",
                List.of("Así va", "la liga"), false);
        drawCrest(g, 800, 425, 190, false);
        int y = 690;
        for (InstagramStoryData.StandingRow row : data.rows().stream().limit(6).toList()) {
            Graphics2D c = (Graphics2D) g.create();
            try {
                c.translate(WIDTH / 2.0, y);
                if (row.isUs()) {
                    c.rotate(Math.toRadians(-1));
                    c.scale(1.02, 1.02);
                    c.setColor(BLACK);
                    c.fillRect(-460, -42, 940, 104);
                }
                c.setColor(row.isUs() ? WHITE : BLACK);
                c.fillRect(-470, -52, 940, 104);
                c.setColor(row.isUs() ? RED : GOLD);
                c.setFont(anton(50));
                c.drawString(String.valueOf(row.position()), -436, 18);
                c.setColor(row.isUs() ? BLACK : WHITE);
                float nameSize = fitSize(c, row.teamName().toUpperCase(ES), 640, 50, false, 32);
                c.setFont(anton(nameSize));
                c.drawString(row.teamName().toUpperCase(ES), -340, 18);
                c.setFont(narrow(38));
                String pts = row.points() + " PTS";
                c.drawString(pts, 436 - textWidth(c, pts), 14);
            } finally {
                c.dispose();
            }
            y += 118;
        }
        if (data.nextMatch() != null) {
            Graphics2D c = (Graphics2D) g.create();
            try {
                c.translate(WIDTH / 2.0, y + 140);
                c.rotate(Math.toRadians(-1));
                c.setColor(GOLD);
                c.fillRect(-470, -110, 940, 220);
                c.setColor(BLACK);
                c.setStroke(new BasicStroke(7));
                c.drawRect(-470, -110, 940, 220);
                c.setFont(narrow(31));
                drawTracked(c, "PRÓXIMA JORNADA"
                        + (data.nextMatch().jornada() != null ? " · " + data.nextMatch().jornada() : ""),
                        -430, -52, 9);
                String vs = ("VS " + data.nextMatch().rival()).toUpperCase(ES);
                float rivalSize = fitSize(c, vs, 860, 66, false, 38);
                c.setFont(anton(rivalSize));
                c.drawString(vs, -430, 22);
                c.setFont(narrow(36));
                drawTracked(c, (formatDayMonth(data.nextMatch().date()) + " · "
                        + formatTime(data.nextMatch().date()) + " · "
                        + (data.nextMatch().home() ? "EN CASA" : "FUERA")).toUpperCase(ES),
                        -430, 78, 5);
            } finally {
                c.dispose();
            }
        }
        drawFooter(g, "Real Lisiados F.S.", "Parla", WHITE);
    }

    /**
     * Las fuentes viven en el frontend (storyFonts.js, base64) y el pom las
     * mete como recurso: una sola copia en el repo para panel y servidor.
     */
    private Font loadFont(String constant) {
        try (InputStream in = getClass().getResourceAsStream("/instagram/storyFonts.js")) {
            if (in == null) {
                return new Font(Font.SANS_SERIF, Font.BOLD, 40);
            }
            String js = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            java.util.regex.Matcher matcher = java.util.regex.Pattern
                    .compile(constant + " = '([^']+)'").matcher(js);
            if (!matcher.find()) {
                return new Font(Font.SANS_SERIF, Font.BOLD, 40);
            }
            byte[] ttf = java.util.Base64.getDecoder().decode(matcher.group(1));
            return Font.createFont(Font.TRUETYPE_FONT, new java.io.ByteArrayInputStream(ttf));
        } catch (IOException | FontFormatException e) {
            return new Font(Font.SANS_SERIF, Font.BOLD, 40);
        }
    }

    private BufferedImage loadCrest() {
        try (InputStream in = getClass().getResourceAsStream("/instagram/reli-badge.png")) {
            return in == null ? null : ImageIO.read(in);
        } catch (IOException e) {
            return null;
        }
    }
}
