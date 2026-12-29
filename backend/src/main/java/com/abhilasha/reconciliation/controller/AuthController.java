package com.abhilasha.reconciliation.controller;

import com.abhilasha.reconciliation.security.JwtUtil;
import com.abhilasha.reconciliation.model.User;
import com.abhilasha.reconciliation.repository.UserRepository;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;

    public AuthController(UserRepository userRepository,
                          PasswordEncoder passwordEncoder,
                          JwtUtil jwtUtil) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtUtil = jwtUtil;
    }

    // Register a new user
    @PostMapping("/register")
    public ResponseEntity<Map<String, String>> register(@RequestBody Map<String, String> body) {
        String username = body.get("username");
        String password = body.get("password");

        if (userRepository.findByUsername(username).isPresent()) {
            // 409 Conflict: the username is already taken
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Username already exists"));
        }

        User user = new User();
        user.setUsername(username);
        // Hash the password before saving - never store plain text
        user.setPassword(passwordEncoder.encode(password));
        userRepository.save(user);

        // 201 Created: a new user was saved
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("message", "User registered successfully"));
    }

    // Log in and get a token
    @PostMapping("/login")
    public ResponseEntity<Map<String, String>> login(@RequestBody Map<String, String> body) {
        String username = body.get("username");
        String password = body.get("password");

        Optional<User> userOpt = userRepository.findByUsername(username);

        if (userOpt.isEmpty()) {
            return invalidLogin();
        }

        User user = userOpt.get();

        // Check the given password against the stored hash
        if (!passwordEncoder.matches(password, user.getPassword())) {
            return invalidLogin();
        }

        // Credentials are correct - generate a token
        String token = jwtUtil.generateToken(username);
        return ResponseEntity.ok(Map.of("token", token));
    }

    // 401 Unauthorized, with the same message for a wrong username or a wrong password,
    // so nobody can find out which usernames exist
    private ResponseEntity<Map<String, String>> invalidLogin() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Invalid username or password"));
    }
}
