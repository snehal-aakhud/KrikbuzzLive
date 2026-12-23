package com.krikbuzzlive.controller;

import com.krikbuzzlive.dto.AuthResponse;
import com.krikbuzzlive.dto.LoginRequest;
import com.krikbuzzlive.dto.SignupRequest;
import com.krikbuzzlive.dto.UserDto;
import com.krikbuzzlive.security.UserPrincipal;
import com.krikbuzzlive.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/signup")
    public ResponseEntity<AuthResponse> signup(@Valid @RequestBody SignupRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.signup(request));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        return ResponseEntity.ok(authService.login(request));
    }

    @GetMapping("/me")
    public ResponseEntity<UserDto> me(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(new UserDto(
            principal.getId(), principal.getEmail(), principal.getName(), principal.getRole().name()));
    }
}
