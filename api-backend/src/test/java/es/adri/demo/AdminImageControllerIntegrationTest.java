package es.adri.demo;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import es.adri.demo.config.JwtService;
import es.adri.demo.model.Role;
import es.adri.demo.model.User;
import es.adri.demo.repository.UserRepository;
import es.adri.demo.service.ImageStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:testdb;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false",
        "spring.jpa.open-in-view=false",
        "app.email.enabled=false",
        "app.ffm.sync-schedule-enabled=false",
        "app.jwt.secret=test-secret-test-secret-test-secret-0123456789"
})
class AdminImageControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private ImageStorageService imageStorageService;

    @BeforeEach
    void setUp() {
        userRepository.deleteAll();
        when(imageStorageService.upload(any()))
                .thenReturn(new ImageStorageService.UploadedImage(
                        "123e4567-e89b-12d3-a456-426614174000.png",
                        "https://example.supabase.co/storage/v1/object/public/images/"
                                + "123e4567-e89b-12d3-a456-426614174000.png"));
    }

    private MockMultipartFile png() {
        return new MockMultipartFile("file", "foto.png", "image/png",
                new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A});
    }

    @Test
    void uploadAllowsAdminRole() throws Exception {
        User admin = createUser("admin", "admin@example.com", Role.ROLE_ADMIN);

        mockMvc.perform(multipart("/api/admin/images").file(png())
                        .header("Authorization", bearer(admin)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.url").value(
                        "https://example.supabase.co/storage/v1/object/public/images/"
                                + "123e4567-e89b-12d3-a456-426614174000.png"));
    }

    @Test
    void uploadRejectsUserRole() throws Exception {
        User user = createUser("user1", "user1@example.com", Role.ROLE_USER);

        mockMvc.perform(multipart("/api/admin/images").file(png())
                        .header("Authorization", bearer(user)))
                .andExpect(status().isForbidden());
    }

    @Test
    void uploadRejectsAnonymous() throws Exception {
        mockMvc.perform(multipart("/api/admin/images").file(png()))
                .andExpect(status().isUnauthorized());
    }

    private User createUser(String username, String email, Role role) {
        User user = new User();
        user.setUsername(username);
        user.setEmail(email);
        user.setPassword(passwordEncoder.encode("Password123"));
        user.setRole(role);
        return userRepository.save(user);
    }

    private String bearer(User user) {
        return "Bearer " + jwtService.generateToken(user.getUsername(), user.getRole().name());
    }
}
