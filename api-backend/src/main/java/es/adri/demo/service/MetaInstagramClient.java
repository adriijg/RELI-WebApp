package es.adri.demo.service;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Cliente mínimo de la API de Instagram de Meta (Graph v27).
 *
 * <p>El token de usuario del sistema vive solo en el entorno del servidor
 * ({@code INSTAGRAM_ACCESS_TOKEN}); nunca llega al navegador ni se escribe
 * en logs. Meta no acepta que le subamos el archivo de la imagen: se le
 * pasa una URL pública y son sus servidores quienes la descargan.
 *
 * <p>La prueba dry-run usa solo crear contenedor y consultar su estado, y
 * se para antes del paso que publica. Publicar de verdad es un método
 * aparte ({@link #publishStoryContainer}) que solo llama el botón manual
 * del panel admin tras la confirmación del admin.
 */
@Service
public class MetaInstagramClient {

    private static final Logger log = LoggerFactory.getLogger(MetaInstagramClient.class);

    private final String accessToken;
    private final String userId;
    private final boolean dryRun;
    private final String graphBaseUrl;
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    public MetaInstagramClient(
            @Value("${app.instagram.access-token:}") String accessToken,
            @Value("${app.instagram.user-id:}") String userId,
            @Value("${app.instagram.dry-run:true}") boolean dryRun,
            @Value("${app.instagram.graph-base-url:https://graph.facebook.com/v27.0}") String graphBaseUrl) {
        this(accessToken, userId, dryRun, graphBaseUrl,
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
    }

    MetaInstagramClient(String accessToken, String userId, boolean dryRun,
                        String graphBaseUrl, HttpClient httpClient) {
        this.accessToken = accessToken == null ? "" : accessToken.trim();
        this.userId = userId == null ? "" : userId.trim();
        this.dryRun = dryRun;
        this.graphBaseUrl = graphBaseUrl == null ? "" : graphBaseUrl.replaceAll("/+$", "");
        this.httpClient = httpClient;
    }

    public boolean isDryRun() {
        return dryRun;
    }

    public void requireConfigured() {
        if (accessToken.isBlank() || userId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Instagram no configurado: faltan INSTAGRAM_ACCESS_TOKEN o INSTAGRAM_USER_ID en el entorno del servidor");
        }
    }

    /** Crea el contenedor de historia. No publica nada. */
    public String createStoryContainer(String imageUrl) {
        requireConfigured();
        String body = "media_type=STORIES&image_url="
                + URLEncoder.encode(imageUrl, StandardCharsets.UTF_8);
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(graphBaseUrl + "/" + userId + "/media"))
                .timeout(Duration.ofSeconds(30))
                .header("Authorization", "Bearer " + accessToken)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        JsonNode json = send(request, "crear el contenedor de historia");
        String containerId = json.path("id").asText("");
        if (containerId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Meta no devolvió el identificador del contenedor de historia");
        }
        return containerId;
    }

    /**
     * Publica el contenedor de historia ya listo (FINISHED) y devuelve el
     * identificador del medio publicado. Es el paso que hace visible la
     * historia en @reallisiados durante 24 horas.
     */
    public String publishStoryContainer(String containerId) {
        requireConfigured();
        String body = "creation_id=" + URLEncoder.encode(containerId, StandardCharsets.UTF_8);
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(graphBaseUrl + "/" + userId + "/media_publish"))
                .timeout(Duration.ofSeconds(30))
                .header("Authorization", "Bearer " + accessToken)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        JsonNode json = send(request, "publicar la historia");
        String mediaId = json.path("id").asText("");
        if (mediaId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Meta no devolvió el identificador de la historia publicada");
        }
        return mediaId;
    }

    /** Estado del contenedor: IN_PROGRESS, FINISHED, ERROR o EXPIRED. */
    public String containerStatus(String containerId) {
        requireConfigured();
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(graphBaseUrl + "/" + containerId + "?fields=status_code,status"))
                .timeout(Duration.ofSeconds(30))
                .header("Authorization", "Bearer " + accessToken)
                .GET()
                .build();
        JsonNode json = send(request, "consultar el estado del contenedor");
        String status = json.path("status_code").asText("");
        return status.isBlank() ? "UNKNOWN" : status;
    }

    private JsonNode send(HttpRequest request, String action) {
        HttpResponse<String> response;
        try {
            response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "No se pudo " + action + ": Meta no responde", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "No se pudo " + action + ": petición interrumpida", e);
        }
        JsonNode json;
        try {
            json = objectMapper.readTree(response.body() == null ? "{}" : response.body());
        } catch (Exception e) {
            log.error("Meta devolvió una respuesta no JSON al {}: HTTP {}", action, response.statusCode());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Meta devolvió una respuesta no válida al " + action + " (HTTP " + response.statusCode() + ")");
        }
        if (response.statusCode() / 100 != 2 || json.has("error")) {
            String message = json.path("error").path("message").asText("");
            log.error("Meta rechazó {}: HTTP {} {}", action, response.statusCode(), truncate(message));
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Meta rechazó " + action + " (HTTP " + response.statusCode() + ")"
                            + (message.isBlank() ? "" : ": " + truncate(message)));
        }
        return json;
    }

    private static String truncate(String text) {
        if (text == null) {
            return "";
        }
        String clean = text.replaceAll("\\s+", " ").trim();
        return clean.length() <= 300 ? clean : clean.substring(0, 300);
    }
}
