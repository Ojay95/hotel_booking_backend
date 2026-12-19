package com.techtide.stay.auth;

import com.techtide.stay.hotel.MemberRole;
import jakarta.validation.constraints.*;
import java.util.List;
import java.util.UUID;

/** Request and response bodies for authentication endpoints. */
public final class AuthDtos {
    /** Holder class, not instantiable. */
    private AuthDtos() {}

    /** New account plus its first hotel. */
    public record RegisterRequest(
            @NotBlank @Email @Size(max = 255) String email,
            @NotBlank @Size(min = 8, max = 72) String password,
            @NotBlank @Size(max = 255) String fullName,
            @NotBlank @Size(max = 255) String hotelName,
            @NotBlank @Size(max = 64) String contactPhone,
            @Pattern(regexp = "[A-Z]{3}") String currency,
            String timezone,
            @Pattern(regexp = "[A-Z]{2}") String countryCode) {}

    /** Login credentials. */
    public record LoginRequest(@NotBlank String email, @NotBlank String password) {}

    /** A refresh token to exchange for new tokens. */
    public record RefreshRequest(@NotBlank String refreshToken) {}

    /** A hotel the user belongs to. */
    public record HotelSummary(UUID id, String name, String slug, MemberRole role) {}

    /** Tokens plus the user's hotels. */
    public record AuthResponse(String accessToken, String refreshToken, List<HotelSummary> hotels) {}

    /** The logged-in user's profile. */
    public record MeResponse(UUID id, String email, String fullName, List<HotelSummary> hotels) {}
}
