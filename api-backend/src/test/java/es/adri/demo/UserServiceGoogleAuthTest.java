package es.adri.demo;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import es.adri.demo.config.JwtService;
import es.adri.demo.dto.LoginRequestDTO;
import es.adri.demo.model.Role;
import es.adri.demo.model.User;
import es.adri.demo.repository.EmailTokenRepository;
import es.adri.demo.repository.EventRepository;
import es.adri.demo.repository.QuintetVoteRepository;
import es.adri.demo.repository.UserRepository;
import es.adri.demo.service.EmailTokenService;
import es.adri.demo.service.UserService;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;

class UserServiceGoogleAuthTest {

    private UserRepository users;
    private RestTemplate rest;
    private UserService service;
    private final PasswordEncoder encoder = new BCryptPasswordEncoder();

    @BeforeEach
    void setUp() {
        users = mock(UserRepository.class);
        rest = mock(RestTemplate.class);
        JwtService jwt = mock(JwtService.class);
        when(jwt.generateToken(anyString(), anyString())).thenReturn("jwt");
        service = new UserService(users, encoder, jwt, mock(EmailTokenService.class), rest,
                mock(QuintetVoteRepository.class), mock(EmailTokenRepository.class),
                mock(EventRepository.class));
        ReflectionTestUtils.setField(service, "googleClientId", "client-id");
        ReflectionTestUtils.setField(service, "emailEnabled", true);
        when(users.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        when(rest.getForEntity(anyString(), eq(Map.class))).thenReturn(ResponseEntity.ok(Map.of(
                "aud", "client-id", "sub", "12345", "email", "a@b.es",
                "email_verified", "true", "name", "Adri Test")));
    }

    private User user(String password, Boolean verified) {
        User u = new User();
        u.setUsername("adri");
        u.setEmail("a@b.es");
        u.setPassword(encoder.encode(password));
        u.setRole(Role.ROLE_USER);
        u.setEmailVerified(verified);
        return u;
    }

    @Test
    void googleNuevoSinPasswordDerivableNiLoginPassword() {
        when(users.findByGoogleId("12345")).thenReturn(Optional.empty());
        when(users.findByEmail("a@b.es")).thenReturn(Optional.empty());
        service.googleLogin("token");
        var captor = org.mockito.ArgumentCaptor.forClass(User.class);
        verify(users).save(captor.capture());
        User saved = captor.getValue();
        assertFalse(encoder.matches("google_12345", saved.getPassword()));
        assertEquals(Boolean.FALSE, saved.getPasswordLoginEnabled());
    }

    @Test
    void vincularCuentaNoVerificadaInvalidaSuPassword() {
        User local = user("Password123", false);
        when(users.findByGoogleId("12345")).thenReturn(Optional.empty());
        when(users.findByEmail("a@b.es")).thenReturn(Optional.of(local));
        service.googleLogin("token");
        assertFalse(encoder.matches("Password123", local.getPassword()));
        assertEquals(Boolean.FALSE, local.getPasswordLoginEnabled());
        assertEquals(Boolean.TRUE, local.getEmailVerified());
    }

    @Test
    void cuentaGoogleAntiguaRotaPasswordDerivada() {
        User old = user("google_12345", true);
        old.setGoogleId("12345");
        when(users.findByGoogleId("12345")).thenReturn(Optional.of(old));
        service.googleLogin("token");
        assertFalse(encoder.matches("google_12345", old.getPassword()));
        assertEquals(Boolean.FALSE, old.getPasswordLoginEnabled());
    }

    @Test
    void loginPasswordRechazadoSiDeshabilitado() {
        User u = user("Password123", true);
        u.setPasswordLoginEnabled(false);
        when(users.findByUsername("adri")).thenReturn(Optional.of(u));
        LoginRequestDTO dto = new LoginRequestDTO();
        dto.setIdentifier("adri");
        dto.setPassword("Password123");
        assertThrows(ResponseStatusException.class, () -> service.loginUser(dto));
    }
}
