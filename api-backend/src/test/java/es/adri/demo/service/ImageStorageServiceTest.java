package es.adri.demo.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

class ImageStorageServiceTest {

    private static final byte[] PNG = new byte[]{
            (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0};
    private static final byte[] JPEG = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x00};
    private static final byte[] GIF = "GIF89a".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] WEBP = new byte[]{
            'R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'E', 'B', 'P'};

    @Test
    void detectsRealImageTypesByMagicBytes() {
        assertEquals("image/png", ImageStorageService.detectImageType(PNG).contentType());
        assertEquals("image/jpeg", ImageStorageService.detectImageType(JPEG).contentType());
        assertEquals("image/gif", ImageStorageService.detectImageType(GIF).contentType());
        assertEquals("image/webp", ImageStorageService.detectImageType(WEBP).contentType());
    }

    @Test
    void rejectsSvgAndTextEvenIfDeclaredAsImage() {
        ImageStorageService service = new ImageStorageService(
                "https://example.supabase.co", "service-key", "images", mock(HttpClient.class));
        MockMultipartFile svg = new MockMultipartFile("file", "x.png", "image/png",
                "<svg onload=alert(1)>".getBytes(StandardCharsets.UTF_8));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.upload(svg));
        assertEquals(HttpStatus.UNSUPPORTED_MEDIA_TYPE, ex.getStatusCode());
        assertNull(ImageStorageService.detectImageType("<svg/>".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void rejectsOversizedImage() {
        ImageStorageService service = new ImageStorageService(
                "https://example.supabase.co", "service-key", "images", mock(HttpClient.class));
        byte[] big = new byte[5 * 1024 * 1024 + 1];
        System.arraycopy(PNG, 0, big, 0, PNG.length);
        MockMultipartFile file = new MockMultipartFile("file", "big.png", "image/png", big);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.upload(file));
        assertEquals(HttpStatus.PAYLOAD_TOO_LARGE, ex.getStatusCode());
    }

    @Test
    void failsClosedWithoutServiceRoleKey() {
        ImageStorageService service = new ImageStorageService(
                "https://example.supabase.co", "", "images", mock(HttpClient.class));
        MockMultipartFile file = new MockMultipartFile("file", "a.png", "image/png", PNG);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.upload(file));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, ex.getStatusCode());
    }

    @Test
    @SuppressWarnings("unchecked")
    void uploadsWithServiceRoleAndReturnsPublicUrl() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(200);
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(response);

        ImageStorageService service = new ImageStorageService(
                "https://example.supabase.co", "service-key", "images", httpClient);
        MockMultipartFile file = new MockMultipartFile("file", "foto.png", "image/png", PNG);

        ImageStorageService.UploadedImage uploaded = service.upload(file);
        assertTrue(uploaded.path().endsWith(".png"));
        assertEquals("https://example.supabase.co/storage/v1/object/public/images/" + uploaded.path(),
                uploaded.url());
    }

    @Test
    @SuppressWarnings("unchecked")
    void secretKeyGoesOnlyInApikeyHeader() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(200);
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(response);

        ImageStorageService service = new ImageStorageService(
                "https://example.supabase.co", "sb_secret_fake", "images", httpClient);
        service.upload(new MockMultipartFile("file", "foto.png", "image/png", PNG));

        ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(httpClient).send(captor.capture(), any(HttpResponse.BodyHandler.class));
        HttpRequest sent = captor.getValue();
        assertEquals("sb_secret_fake", sent.headers().firstValue("apikey").orElse(""));
        assertTrue(sent.headers().firstValue("Authorization").isEmpty(),
                "sb_secret_ no es un JWT: no debe ir en Authorization Bearer");
    }

    @Test
    @SuppressWarnings("unchecked")
    void legacyServiceRoleJwtGoesInBothHeaders() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(200);
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(response);

        ImageStorageService service = new ImageStorageService(
                "https://example.supabase.co", "eyJhbGciOiJIUzI1NiJ9.fake.fake", "images", httpClient);
        service.upload(new MockMultipartFile("file", "foto.png", "image/png", PNG));

        ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(httpClient).send(captor.capture(), any(HttpResponse.BodyHandler.class));
        HttpRequest sent = captor.getValue();
        assertEquals("eyJhbGciOiJIUzI1NiJ9.fake.fake", sent.headers().firstValue("apikey").orElse(""));
        assertEquals("Bearer eyJhbGciOiJIUzI1NiJ9.fake.fake",
                sent.headers().firstValue("Authorization").orElse(""));
    }

    @Test
    void deleteRejectsTraversalPaths() {
        ImageStorageService service = new ImageStorageService(
                "https://example.supabase.co", "service-key", "images", mock(HttpClient.class));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.delete("../secret.png"));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
    }
}
