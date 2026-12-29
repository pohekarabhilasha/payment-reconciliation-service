package com.abhilasha.reconciliation.controller;

import com.abhilasha.reconciliation.model.User;
import com.abhilasha.reconciliation.repository.UserRepository;
import com.abhilasha.reconciliation.security.JwtUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AuthControllerTest {

    private final UserRepository users = mock(UserRepository.class);
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    private AuthController controller;

    @BeforeEach
    void setUp() {
        controller = new AuthController(users, encoder, new JwtUtil("test-only-secret-that-is-long-enough-123"));
        User demo = new User();
        demo.setUsername("demo");
        demo.setPassword(encoder.encode("demo123"));
        when(users.findByUsername("demo")).thenReturn(Optional.of(demo));
        when(users.findByUsername("nobody")).thenReturn(Optional.empty());
    }

    @Test
    void rightPassword_returns200WithToken() {
        ResponseEntity<Map<String, String>> response = controller.login(Map.of("username", "demo", "password", "demo123"));

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody().get("token"));
    }

    @Test
    void wrongPassword_returns401() {
        ResponseEntity<Map<String, String>> response = controller.login(Map.of("username", "demo", "password", "wrong"));

        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
        assertEquals("Invalid username or password", response.getBody().get("error"));
    }

    @Test
    void unknownUser_returnsTheSame401() {
        ResponseEntity<Map<String, String>> response = controller.login(Map.of("username", "nobody", "password", "x"));

        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
        assertEquals("Invalid username or password", response.getBody().get("error"));
    }

    @Test
    void takenUsername_returns409() {
        ResponseEntity<Map<String, String>> response = controller.register(Map.of("username", "demo", "password", "x"));

        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
    }

    @Test
    void newUser_returns201() {
        ResponseEntity<Map<String, String>> response = controller.register(Map.of("username", "nobody", "password", "pass123"));

        assertEquals(HttpStatus.CREATED, response.getStatusCode());
    }
}
