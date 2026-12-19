package com.techtide.stay.auth;

import com.techtide.stay.auth.AuthDtos.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/** REST endpoints for accounts and tokens. */
@RestController
@RequestMapping("/api/auth")
@Tag(name = "Auth")
public class AuthController {
    private final AuthService service;

    /** @param service authentication service */
    public AuthController(AuthService service) {
        this.service = service;
    }

    /**
     * @param req account and hotel details
     * @return tokens and the new hotel
     */
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a user, their first hotel and an OWNER membership")
    public AuthResponse register(@Valid @RequestBody RegisterRequest req) {
        return service.register(req);
    }

    /**
     * @param req email and password
     * @return tokens and the user's hotels
     */
    @PostMapping("/login")
    @Operation(summary = "Log in with email and password")
    public AuthResponse login(@Valid @RequestBody LoginRequest req) {
        return service.login(req);
    }

    /**
     * @param req the refresh token
     * @return a new token pair
     */
    @PostMapping("/refresh")
    @Operation(summary = "Exchange a refresh token for new tokens")
    public AuthResponse refresh(@Valid @RequestBody RefreshRequest req) {
        return service.refresh(req.refreshToken());
    }

    /**
     * @param userId id of the logged-in user, taken from the access token
     * @return the user's profile and hotels
     */
    @GetMapping("/me")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Current user and their hotels")
    public MeResponse me(@AuthenticationPrincipal UUID userId) {
        return service.me(userId);
    }
}
