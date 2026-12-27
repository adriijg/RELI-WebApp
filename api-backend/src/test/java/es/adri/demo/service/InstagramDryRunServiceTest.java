package es.adri.demo.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import es.adri.demo.dto.InstagramDryRunResponseDTO;
import es.adri.demo.model.InstagramPublication;
import es.adri.demo.repository.InstagramPublicationRepository;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

class InstagramDryRunServiceTest {

    private static final byte[] JPEG = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x00};
    private static final String IMAGE_URL =
            "https://example.supabase.co/storage/v1/object/public/images/instagram/abc.jpg";

    private MockMultipartFile jpeg() {
        return new MockMultipartFile("file", "historia.jpg", "image/jpeg", JPEG);
    }

    private InstagramPublicationRepository repositorySaving(List<InstagramPublication> saved) {
        InstagramPublicationRepository repository = mock(InstagramPublicationRepository.class);
        when(repository.save(any(InstagramPublication.class))).thenAnswer(invocation -> {
            InstagramPublication publication = invocation.getArgument(0);
            if (publication.getId() == null) {
                publication.setId(7L);
            }
            saved.add(publication);
            return publication;
        });
        return repository;
    }

    @Test
    void dryRunCreatesContainerWaitsFinishedAndNeverPublishes() {
        ImageStorageService storage = mock(ImageStorageService.class);
        when(storage.uploadInstagramStory(any()))
                .thenReturn(new ImageStorageService.UploadedImage("instagram/abc.jpg", IMAGE_URL));
        MetaInstagramClient meta = mock(MetaInstagramClient.class);
        when(meta.createStoryContainer(IMAGE_URL)).thenReturn("container-1");
        when(meta.containerStatus("container-1")).thenReturn("IN_PROGRESS", "FINISHED");
        List<InstagramPublication> saved = new ArrayList<>();

        InstagramDryRunService service = new InstagramDryRunService(
                storage, meta, repositorySaving(saved), millis -> { });
        InstagramDryRunResponseDTO result = service.dryRun(
                jpeg(), "VICTORIA", "Victoria vs Rival (J12)", 42L, 3L, 12);

        assertTrue(result.isDryRun());
        assertFalse(result.isPublished(), "el dry-run nunca publica");
        assertEquals("FINISHED", result.getContainerStatus());
        assertEquals("container-1", result.getContainerId());
        assertEquals(IMAGE_URL, result.getImageUrl());
        InstagramPublication last = saved.get(saved.size() - 1);
        assertEquals(InstagramPublication.Status.DRY_RUN, last.getStatus());
        assertNull(last.getPublishedAt(), "sin fecha de publicación: no ha salido nada");
        // El cliente de Meta ni siquiera tiene método de publicación.
        assertTrue(java.util.Arrays.stream(MetaInstagramClient.class.getDeclaredMethods())
                        .noneMatch(method -> method.getName().toLowerCase().contains("publish")),
                "MetaInstagramClient no debe poder publicar");
    }

    @Test
    void dryRunFailsClosedWithoutMetaConfiguration() {
        ImageStorageService storage = mock(ImageStorageService.class);
        MetaInstagramClient meta = new MetaInstagramClient("", "", true,
                "https://graph.facebook.com/v27.0", mock(HttpClient.class));
        InstagramDryRunService service = new InstagramDryRunService(
                storage, meta, repositorySaving(new ArrayList<>()), millis -> { });

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.dryRun(jpeg(), "VICTORIA", "t", null, null, null));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, ex.getStatusCode());
        verify(storage, never()).uploadInstagramStory(any());
    }

    @Test
    void dryRunRecordsFailureWhenMetaRejectsContainer() {
        ImageStorageService storage = mock(ImageStorageService.class);
        when(storage.uploadInstagramStory(any()))
                .thenReturn(new ImageStorageService.UploadedImage("instagram/abc.jpg", IMAGE_URL));
        MetaInstagramClient meta = mock(MetaInstagramClient.class);
        when(meta.createStoryContainer(IMAGE_URL)).thenThrow(new ResponseStatusException(
                HttpStatus.BAD_GATEWAY, "Meta rechazó crear el contenedor de historia (HTTP 400)"));
        List<InstagramPublication> saved = new ArrayList<>();

        InstagramDryRunService service = new InstagramDryRunService(
                storage, meta, repositorySaving(saved), millis -> { });
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.dryRun(jpeg(), "PREPARTIDO", "t", null, null, null));

        assertEquals(HttpStatus.BAD_GATEWAY, ex.getStatusCode());
        assertEquals(InstagramPublication.Status.FAILED, saved.get(saved.size() - 1).getStatus());
    }

    @Test
    @SuppressWarnings("unchecked")
    void metaClientCreatesStoryContainerWithBearerAndPublicImageUrl() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> created = mock(HttpResponse.class);
        when(created.statusCode()).thenReturn(200);
        when(created.body()).thenReturn("{\"id\":\"container-9\"}");
        HttpResponse<String> status = mock(HttpResponse.class);
        when(status.statusCode()).thenReturn(200);
        when(status.body()).thenReturn("{\"status_code\":\"FINISHED\",\"status\":\"Finished\"}");
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(created, status);

        MetaInstagramClient meta = new MetaInstagramClient(
                "token-de-prueba", "17841454420376611", false,
                "https://graph.facebook.com/v27.0", httpClient);
        assertEquals("container-9", meta.createStoryContainer(IMAGE_URL));
        assertEquals("FINISHED", meta.containerStatus("container-9"));

        ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(httpClient, org.mockito.Mockito.times(2))
                .send(captor.capture(), any(HttpResponse.BodyHandler.class));
        HttpRequest create = captor.getAllValues().get(0);
        assertEquals("https://graph.facebook.com/v27.0/17841454420376611/media",
                create.uri().toString());
        assertEquals("Bearer token-de-prueba",
                create.headers().firstValue("Authorization").orElse(""));
        String body = readBody(create);
        assertTrue(body.contains("media_type=STORIES"), body);
        assertTrue(body.contains("image_url="), body);
        assertFalse(create.uri().toString().contains("media_publish"));
        assertFalse(captor.getAllValues().get(1).uri().toString().contains("media_publish"));
    }

    private String readBody(HttpRequest request) throws Exception {
        var publisher = request.bodyPublisher().orElseThrow();
        var subscriber = new java.util.concurrent.Flow.Subscriber<java.nio.ByteBuffer>() {
            final StringBuilder out = new StringBuilder();
            @Override public void onSubscribe(java.util.concurrent.Flow.Subscription s) { s.request(Long.MAX_VALUE); }
            @Override public void onNext(java.nio.ByteBuffer item) {
                out.append(StandardCharsets.UTF_8.decode(item));
            }
            @Override public void onError(Throwable t) { }
            @Override public void onComplete() { }
        };
        publisher.subscribe(subscriber);
        return subscriber.out.toString();
    }
}
