package es.adri.demo.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import es.adri.demo.dto.InstagramPublishResponseDTO;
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

class InstagramPublishServiceTest {

    private static final byte[] JPEG = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x00};
    private static final String IMAGE_URL =
            "https://example.supabase.co/storage/v1/object/public/images/instagram/abc.jpg";

    private MockMultipartFile jpeg() {
        return new MockMultipartFile("file", "historia.jpg", "image/jpeg", JPEG);
    }

    private InstagramPublicationRepository repositorySaving(List<InstagramPublication> saved,
                                                            boolean alreadyPublished) {
        InstagramPublicationRepository repository = mock(InstagramPublicationRepository.class);
        when(repository.existsByDedupeKeyStartingWithAndStatus(anyString(),
                eq(InstagramPublication.Status.PUBLISHED))).thenReturn(alreadyPublished);
        when(repository.save(any(InstagramPublication.class))).thenAnswer(invocation -> {
            InstagramPublication publication = invocation.getArgument(0);
            if (publication.getId() == null) {
                publication.setId(9L);
            }
            saved.add(publication);
            return publication;
        });
        return repository;
    }

    private ImageStorageService storageOk() {
        ImageStorageService storage = mock(ImageStorageService.class);
        when(storage.uploadInstagramStory(any()))
                .thenReturn(new ImageStorageService.UploadedImage("instagram/abc.jpg", IMAGE_URL));
        return storage;
    }

    @Test
    void publishRunsFullFlowAndRecordsPublished() {
        MetaInstagramClient meta = mock(MetaInstagramClient.class);
        when(meta.createStoryContainer(IMAGE_URL)).thenReturn("container-1");
        when(meta.containerStatus("container-1")).thenReturn("IN_PROGRESS", "FINISHED");
        when(meta.publishStoryContainer("container-1")).thenReturn("media-55");
        List<InstagramPublication> saved = new ArrayList<>();

        InstagramPublishService service = new InstagramPublishService(
                storageOk(), meta, repositorySaving(saved, false), millis -> { });
        InstagramPublishResponseDTO result = service.publish(
                jpeg(), "HOY_JUGAMOS", "Hoy jugamos vs Rival (J11)",
                16L, 2L, 11, "HOY_JUGAMOS:match:16", false);

        assertTrue(result.isPublished());
        assertEquals("PUBLISHED", result.getStatus());
        assertEquals("media-55", result.getMediaId());
        assertEquals("container-1", result.getContainerId());
        assertEquals(IMAGE_URL, result.getImageUrl());
        assertNotNull(result.getPublishedAt());
        InstagramPublication last = saved.get(saved.size() - 1);
        assertEquals(InstagramPublication.Status.PUBLISHED, last.getStatus());
        assertEquals("media-55", last.getMediaId());
        assertNotNull(last.getPublishedAt());
        assertTrue(last.getDedupeKey().startsWith("PUBLISH:HOY_JUGAMOS:match:16:"),
                last.getDedupeKey());
        verify(meta).publishStoryContainer("container-1");
    }

    @Test
    void publishDoesNotCallMediaPublishWhenContainerErrors() {
        MetaInstagramClient meta = mock(MetaInstagramClient.class);
        when(meta.createStoryContainer(IMAGE_URL)).thenReturn("container-2");
        when(meta.containerStatus("container-2")).thenReturn("ERROR");
        List<InstagramPublication> saved = new ArrayList<>();

        InstagramPublishService service = new InstagramPublishService(
                storageOk(), meta, repositorySaving(saved, false), millis -> { });
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.publish(jpeg(), "VICTORIA", "t", 42L, 3L, 12,
                        "VICTORIA:match:42", false));

        assertEquals(HttpStatus.BAD_GATEWAY, ex.getStatusCode());
        verify(meta, never()).publishStoryContainer(anyString());
        assertEquals(InstagramPublication.Status.FAILED, saved.get(saved.size() - 1).getStatus());
    }

    @Test
    void publishReturns409WhenAlreadyPublishedWithoutForce() {
        ImageStorageService storage = storageOk();
        MetaInstagramClient meta = mock(MetaInstagramClient.class);
        List<InstagramPublication> saved = new ArrayList<>();

        InstagramPublishService service = new InstagramPublishService(
                storage, meta, repositorySaving(saved, true), millis -> { });
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.publish(jpeg(), "HOY_JUGAMOS", "t", 16L, 2L, 11,
                        "HOY_JUGAMOS:match:16", false));

        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
        verify(storage, never()).uploadInstagramStory(any());
        verify(meta, never()).createStoryContainer(anyString());
        verify(meta, never()).publishStoryContainer(anyString());
        assertTrue(saved.isEmpty(), "sin registro nuevo: no se ha intentado nada");
    }

    @Test
    void publishWithForceRepeatsEvenIfAlreadyPublished() {
        MetaInstagramClient meta = mock(MetaInstagramClient.class);
        when(meta.createStoryContainer(IMAGE_URL)).thenReturn("container-3");
        when(meta.containerStatus("container-3")).thenReturn("FINISHED");
        when(meta.publishStoryContainer("container-3")).thenReturn("media-56");
        List<InstagramPublication> saved = new ArrayList<>();

        InstagramPublishService service = new InstagramPublishService(
                storageOk(), meta, repositorySaving(saved, true), millis -> { });
        InstagramPublishResponseDTO result = service.publish(
                jpeg(), "HOY_JUGAMOS", "t", 16L, 2L, 11, "HOY_JUGAMOS:match:16", true);

        assertTrue(result.isPublished());
        assertEquals("media-56", result.getMediaId());
        verify(meta).publishStoryContainer("container-3");
    }

    @Test
    @SuppressWarnings("unchecked")
    void metaClientPublishesContainerViaMediaPublish() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> published = mock(HttpResponse.class);
        when(published.statusCode()).thenReturn(200);
        when(published.body()).thenReturn("{\"id\":\"media-99\"}");
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(published);

        MetaInstagramClient meta = new MetaInstagramClient(
                "token-de-prueba", "17841454420376611", true,
                "https://graph.facebook.com/v27.0", httpClient);
        assertEquals("media-99", meta.publishStoryContainer("container-7"));

        ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(httpClient).send(captor.capture(), any(HttpResponse.BodyHandler.class));
        HttpRequest request = captor.getValue();
        assertEquals("https://graph.facebook.com/v27.0/17841454420376611/media_publish",
                request.uri().toString());
        assertEquals("Bearer token-de-prueba",
                request.headers().firstValue("Authorization").orElse(""));
        assertTrue(readBody(request).contains("creation_id=container-7"));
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
