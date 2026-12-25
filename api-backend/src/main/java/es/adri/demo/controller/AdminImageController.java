package es.adri.demo.controller;

import es.adri.demo.dto.ImageUploadResponseDTO;
import es.adri.demo.dto.MessageResponseDTO;
import es.adri.demo.service.ImageStorageService;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Subida/borrado de imágenes del panel admin.
 *
 * <p>Solo rol ADMIN: el navegador ya no sube directo a Supabase Storage
 * con la anon key, así el bucket puede cerrarse a anónimos.
 */
@RestController
@RequestMapping("/api/admin/images")
@PreAuthorize("hasRole('ADMIN')")
public class AdminImageController {

    private final ImageStorageService imageStorageService;

    public AdminImageController(ImageStorageService imageStorageService) {
        this.imageStorageService = imageStorageService;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ImageUploadResponseDTO> upload(@RequestParam("file") MultipartFile file) {
        ImageStorageService.UploadedImage uploaded = imageStorageService.upload(file);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new ImageUploadResponseDTO(uploaded.path(), uploaded.url()));
    }

    @DeleteMapping
    public ResponseEntity<MessageResponseDTO> delete(@RequestParam("path") String path) {
        imageStorageService.delete(path);
        return ResponseEntity.ok(new MessageResponseDTO("Imagen borrada"));
    }
}
