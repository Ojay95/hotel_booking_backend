package com.techtide.stay.auth;

import com.techtide.stay.auth.AuthDtos.*;
import com.techtide.stay.common.ApiException;
import com.techtide.stay.common.Tokens;
import com.techtide.stay.hotel.*;
import com.techtide.stay.security.JwtService;
import com.techtide.stay.security.JwtService.Type;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Registration, login and token refresh. */
@Service
public class AuthService {
    private final UserRepository users;
    private final HotelRepository hotels;
    private final HotelMemberRepository members;
    private final PasswordEncoder encoder;
    private final JwtService jwt;

    /**
     * @param users   user data access
     * @param hotels  hotel data access
     * @param members membership data access
     * @param encoder BCrypt encoder
     * @param jwt     token issuer
     */
    public AuthService(UserRepository users, HotelRepository hotels, HotelMemberRepository members,
                       PasswordEncoder encoder, JwtService jwt) {
        this.users = users;
        this.hotels = hotels;
        this.members = members;
        this.encoder = encoder;
        this.jwt = jwt;
    }

    /**
     * Creates a user, their first hotel and the OWNER membership in one transaction.
     *
     * @param req registration details
     * @return tokens and the new hotel
     */
    @Transactional
    public AuthResponse register(RegisterRequest req) {
        String email = req.email().toLowerCase(Locale.ROOT);
        if (users.findByEmail(email).isPresent()) {
            throw ApiException.conflict("An account with that email already exists");
        }
        User user = new User();
        user.setEmail(email);
        user.setFullName(req.fullName());
        user.setPasswordHash(encoder.encode(req.password()));
        users.save(user);

        Hotel hotel = new Hotel();
        hotel.setName(req.hotelName());
        hotel.setSlug(uniqueSlug(req.hotelName()));
        hotel.setContactEmail(email);
        hotel.setContactPhone(req.contactPhone());
        hotel.setWidgetPublicKey(Tokens.random("pk_live_"));
        if (req.currency() != null) hotel.setCurrency(req.currency());
        if (req.countryCode() != null) hotel.setCountryCode(req.countryCode());
        if (req.timezone() != null) {
            try {
                hotel.setTimezone(ZoneId.of(req.timezone()).getId());
            } catch (DateTimeException e) {
                throw ApiException.badRequest("Unknown timezone");
            }
        }
        hotels.save(hotel);

        HotelMember member = new HotelMember();
        member.setHotelId(hotel.getId());
        member.setUserId(user.getId());
        member.setRole(MemberRole.OWNER);
        members.save(member);
        return tokens(user.getId());
    }

    /**
     * Checks credentials. Unknown email, wrong password and disabled account all give the same answer.
     *
     * @param req email and password
     * @return tokens and the user's hotels
     */
    public AuthResponse login(LoginRequest req) {
        User user = users.findByEmail(req.email().toLowerCase(Locale.ROOT))
                .filter(User::isActive)
                .filter(u -> encoder.matches(req.password(), u.getPasswordHash()))
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Invalid email or password"));
        return tokens(user.getId());
    }

    /**
     * Exchanges a valid refresh token for a new token pair.
     *
     * @param refreshToken the refresh token
     * @return new tokens and the user's hotels
     */
    public AuthResponse refresh(String refreshToken) {
        UUID id = jwt.verify(refreshToken, Type.REFRESH)
                .filter(u -> users.findById(u).map(User::isActive).orElse(false))
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Invalid refresh token"));
        return tokens(id);
    }

    /**
     * @param userId id of the logged-in user
     * @return the user's profile and hotels
     */
    public MeResponse me(UUID userId) {
        User u = users.findById(userId).orElseThrow(() -> ApiException.notFound("User"));
        return new MeResponse(u.getId(), u.getEmail(), u.getFullName(), summaries(userId));
    }

    /**
     * @param userId user id
     * @return a fresh access/refresh pair plus the user's hotels
     */
    private AuthResponse tokens(UUID userId) {
        return new AuthResponse(jwt.issue(userId, Type.ACCESS), jwt.issue(userId, Type.REFRESH), summaries(userId));
    }

    /**
     * @param userId user id
     * @return summaries of every hotel the user is a member of
     */
    private List<HotelSummary> summaries(UUID userId) {
        return members.findByUserId(userId).stream()
                .map(m -> hotels.findById(m.getHotelId())
                        .map(h -> new HotelSummary(h.getId(), h.getName(), h.getSlug(), m.getRole())).orElseThrow())
                .toList();
    }

    /**
     * @param name hotel name
     * @return a URL slug derived from the name that no other hotel uses
     */
    private String uniqueSlug(String name) {
        String base = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        if (base.isEmpty()) base = "hotel";
        if (base.length() > 100) base = base.substring(0, 100);
        String slug = base;
        while (hotels.existsBySlug(slug)) {
            slug = base + "-" + UUID.randomUUID().toString().substring(0, 6);
        }
        return slug;
    }
}
