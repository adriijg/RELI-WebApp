package es.adri.demo;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import es.adri.demo.config.JwtService;
import es.adri.demo.model.Role;
import es.adri.demo.model.User;
import es.adri.demo.repository.InstagramAutomationConfigRepository;
import es.adri.demo.repository.InstagramPublicationRepository;
import es.adri.demo.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Fase 1 de Instagram automatizado: interruptor apagado por defecto,
 * registro de vistas previas deduplicado y acceso solo ADMIN.
 * Nada de esto publica en Instagram.
 */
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
        "app.jwt.secret=test-secret-for-instagram-integration-tests-0123456789"
})
class AdminInstagramControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private InstagramPublicationRepository publicationRepository;

    @Autowired
    private InstagramAutomationConfigRepository configRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    @BeforeEach
    void setUp() {
        publicationRepository.deleteAll();
        configRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void statusStartsDisabledAndTogglePersists() throws Exception {
        User admin = createUser("admin", "admin@example.com", Role.ROLE_ADMIN);

        mockMvc.perform(get("/api/admin/instagram/status")
                        .header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.publications").isEmpty());

        mockMvc.perform(put("/api/admin/instagram/enabled")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true));
    }

    @Test
    void registerPreviewDeduplicatesByKey() throws Exception {
        User admin = createUser("admin", "admin@example.com", Role.ROLE_ADMIN);
        String body = "{\"type\":\"PREPARTIDO\",\"dedupeKey\":\"PREPARTIDO:match:42\","
                + "\"matchId\":42,\"jornada\":12,\"title\":\"Prepartido vs Cubrasl F.S.\"}";

        mockMvc.perform(post("/api/admin/instagram/publications/preview")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PREVIEW"))
                .andExpect(jsonPath("$.type").value("PREPARTIDO"));

        // Segunda vez con la misma clave: devuelve el mismo registro, sin duplicar.
        mockMvc.perform(post("/api/admin/instagram/publications/preview")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.dedupeKey").value("PREPARTIDO:match:42"));

        mockMvc.perform(get("/api/admin/instagram/status")
                        .header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.publications.length()").value(1));
    }

    @Test
    void registerPreviewRejectsUnknownType() throws Exception {
        User admin = createUser("admin", "admin@example.com", Role.ROLE_ADMIN);

        mockMvc.perform(post("/api/admin/instagram/publications/preview")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"REEL\",\"dedupeKey\":\"REEL:1\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void statusRejectsUserAndAnonymous() throws Exception {
        User user = createUser("user1", "user1@example.com", Role.ROLE_USER);

        mockMvc.perform(get("/api/admin/instagram/status")
                        .header("Authorization", bearer(user)))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/admin/instagram/status"))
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
