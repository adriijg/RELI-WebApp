package es.adri.demo.service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/**
 * Subida de imágenes a Supabase Storage desde el servidor.
 *
 * <p>Antes el frontend subía directo con la anon key, lo que obligaba a
 * dejar el bucket abierto a anónimos (INSERT/DELETE para {@code anon}).
 * Ahora la subida pasa por el backend: solo un admin autenticado puede
 * pedirla y es el servidor quien habla con Storage usando la
 * {@code service_role} key, que vive únicamente en el entorno del NAS
 * ({@code SUPABASE_SERVICE_ROLE_KEY}) y nunca llega al navegador.
 */
@Service
public class ImageStorageService {

    private static final Logger log = LoggerFactory.getLogger(ImageStorageService.class);

    static final long MAX_IMAGE_BYTES = 5L * 1024 * 1024;

    private final String supabaseUrl;
    private final String serviceRoleKey;
    private final String bucket;
    private final HttpClient httpClient;

    @Autowired
    public ImageStorageService(
            @Value("${app.supabase.url:}") String supabaseUrl,
            @Value("${app.supabase.service-role-key:}") String serviceRoleKey,
            @Value("${app.supabase.bucket:images}") String bucket) {
        this(supabaseUrl, serviceRoleKey, bucket,
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
    }

    ImageStorageService(String supabaseUrl, String serviceRoleKey, String bucket, HttpClient httpClient) {
        this.supabaseUrl = supabaseUrl == null ? "" : supabaseUrl.replaceAll("/+$", "");
        this.serviceRoleKey = serviceRoleKey == null ? "" : serviceRoleKey.trim();
        this.bucket = bucket == null || bucket.isBlank() ? "images" : bucket.trim();
        this.httpClient = httpClient;
    }

    public record UploadedImage(String path, String url) {
    }

    /** Tipo real detectado por los magic bytes, no por lo que declare el cliente. */
    record ImageType(String contentType, String extension) {
    }

    static ImageType detectImageType(byte[] bytes) {
        if (bytes.length >= 8
                && (bytes[0] & 0xFF) == 0x89 && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G'
                && (bytes[4] & 0xFF) == 0x0D && (bytes[5] & 0xFF) == 0x0A
                && (bytes[6] & 0xFF) == 0x1A && (bytes[7] & 0xFF) == 0x0A) {
            return new ImageType("image/png", "png");
        }
        if (bytes.length >= 3
                && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF) {
            return new ImageType("image/jpeg", "jpg");
        }
        if (bytes.length >= 6
                && bytes[0] == 'G' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == '8'
                && (bytes[4] == '7' || bytes[4] == '9') && bytes[5] == 'a') {
            return new ImageType("image/gif", "gif");
        }
        if (bytes.length >= 12
                && bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P') {
            return new ImageType("image/webp", "webp");
        }
        return null;
    }

    public UploadedImage upload(MultipartFile file) {
        return upload(file, "", false);
    }

    /**
     * Sube un JPEG de historia a {@code instagram/} dentro del bucket.
     * Meta descarga la imagen desde la URL pública resultante: su API no
     * acepta que le subamos el archivo directamente.
     */
    public UploadedImage uploadInstagramStory(MultipartFile file) {
        return upload(file, "instagram/", true);
    }

    /** Igual que {@link #uploadInstagramStory} pero con el JPEG ya en memoria
     *  (render en servidor de la automatización, sin navegador). */
    public UploadedImage uploadInstagramStoryBytes(byte[] jpeg) {
        if (jpeg == null || jpeg.length == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No se ha recibido ninguna imagen");
        }
        if (jpeg.length > MAX_IMAGE_BYTES) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE,
                    "La imagen supera el máximo de 5 MB");
        }
        return uploadBytes(jpeg, "instagram/", true);
    }

    private UploadedImage upload(MultipartFile file, String pathPrefix, boolean requireJpeg) {
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No se ha recibido ninguna imagen");
        }
        if (file.getSize() > MAX_IMAGE_BYTES) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE,
                    "La imagen supera el máximo de 5 MB");
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No se pudo leer la imagen", e);
        }
        return uploadBytes(bytes, pathPrefix, requireJpeg);
    }

    private UploadedImage uploadBytes(byte[] bytes, String pathPrefix, boolean requireJpeg) {
        ImageType type = detectImageType(bytes);
        if (requireJpeg && (type == null || !"image/jpeg".equals(type.contentType()))) {
            throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                    "La historia debe ser JPEG: Instagram no acepta PNG para publicar");
        }
        if (type == null) {
            throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                    "Formato no permitido: usa PNG, JPG, WEBP o GIF (SVG no)");
        }
        requireConfigured();

        String path = pathPrefix + UUID.randomUUID() + "." + type.extension();
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(supabaseUrl + "/storage/v1/object/" + bucket + "/" + path))
                .timeout(Duration.ofSeconds(30))
                .header("Content-Type", type.contentType())
                .header("Cache-Control", "max-age=3600")
                .header("x-upsert", "false")
                .POST(HttpRequest.BodyPublishers.ofByteArray(bytes));
        HttpRequest request = withAuthHeaders(builder).build();
        HttpResponse<String> response = send(request, "subir");
        if (response.statusCode() / 100 != 2) {
            log.error("Supabase Storage rechazó la subida: HTTP {} {}", response.statusCode(), truncate(response.body()));
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Error subiendo la imagen a Storage (HTTP " + response.statusCode() + ")");
        }
        return new UploadedImage(path, publicUrl(path));
    }

    public void delete(String path) {
        if (path == null || !path.matches("[0-9a-fA-F-]{36}\\.(png|jpg|jpeg|webp|gif)")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ruta de imagen no válida");
        }
        requireConfigured();
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(supabaseUrl + "/storage/v1/object/" + bucket + "/" + path))
                .timeout(Duration.ofSeconds(30))
                .DELETE();
        HttpRequest request = withAuthHeaders(builder).build();
        HttpResponse<String> response = send(request, "borrar");
        if (response.statusCode() / 100 != 2) {
            log.error("Supabase Storage rechazó el borrado: HTTP {} {}", response.statusCode(), truncate(response.body()));
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Error borrando la imagen de Storage (HTTP " + response.statusCode() + ")");
        }
    }

    String publicUrl(String path) {
        return supabaseUrl + "/storage/v1/object/public/" + bucket + "/" + path;
    }

    /**
     * Las claves nuevas {@code sb_secret_...} no son JWT: Supabase exige
     * enviarlas solo en el header {@code apikey}; en {@code Authorization:
     * Bearer} Storage las rechaza con "Invalid Compact JWS". La legacy
     * {@code service_role} sí es un JWT y va en ambos headers.
     */
    private HttpRequest.Builder withAuthHeaders(HttpRequest.Builder builder) {
        builder.header("apikey", serviceRoleKey);
        if (!serviceRoleKey.startsWith("sb_")) {
            builder.header("Authorization", "Bearer " + serviceRoleKey);
        }
        return builder;
    }

    private static String truncate(String body) {
        if (body == null) {
            return "";
        }
        String clean = body.replaceAll("\\s+", " ").trim();
        return clean.length() <= 500 ? clean : clean.substring(0, 500);
    }

    private void requireConfigured() {
        if (supabaseUrl.isBlank() || serviceRoleKey.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Subida de imágenes no configurada: falta SUPABASE_SERVICE_ROLE_KEY en el entorno del servidor");
        }
    }

    private HttpResponse<String> send(HttpRequest request, String action) {
        try {
            return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "No se pudo " + action + " la imagen: Storage no responde", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "No se pudo " + action + " la imagen: petición interrumpida", e);
        }
    }
}
