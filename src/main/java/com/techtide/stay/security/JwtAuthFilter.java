package com.techtide.stay.security;

import com.techtide.stay.auth.User;
import com.techtide.stay.auth.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/** Reads {@code Authorization: Bearer ...} and, if valid, puts the user's id into the security context. */
public class JwtAuthFilter extends OncePerRequestFilter {
    private final JwtService jwt;
    private final UserRepository users;

    /**
     * @param jwt   token verifier
     * @param users used to reject tokens of deactivated users
     */
    public JwtAuthFilter(JwtService jwt, UserRepository users) {
        this.jwt = jwt;
        this.users = users;
    }

    /**
     * Authenticates the request when a valid access token for an active user is present.
     *
     * @param request  current request
     * @param response current response
     * @param chain    remaining filters
     */
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            jwt.verify(header.substring(7), JwtService.Type.ACCESS)
                    .filter(id -> users.findById(id).map(User::isActive).orElse(false))
                    .ifPresent(id -> SecurityContextHolder.getContext().setAuthentication(
                            UsernamePasswordAuthenticationToken.authenticated(id, null, List.of())));
        }
        chain.doFilter(request, response);
    }
}
