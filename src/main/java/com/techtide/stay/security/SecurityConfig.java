package com.techtide.stay.security;

import com.techtide.stay.auth.UserRepository;
import com.techtide.stay.hotel.HotelRepository;
import jakarta.servlet.DispatcherType;
import java.util.Arrays;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

/** Spring Security 6 configuration: stateless, JWT for admin routes, custom filters for public routes. */
@Configuration
public class SecurityConfig {
    /**
     * Builds the single security filter chain for the application.
     *
     * @param http          security builder
     * @param jwt           token verifier
     * @param users         user data access
     * @param hotels        hotel data access
     * @param hostedOrigins origins of the hosted booking page
     * @param adminOrigins  origins of the admin dashboard
     * @param rlEnabled     whether rate limiting is on
     * @param login         login limit per minute
     * @param hold          hold limit per minute
     * @param search        search limit per minute
     * @return the configured chain
     */
    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http, JwtService jwt, UserRepository users, HotelRepository hotels,
            @Value("${app.hosted-origins}") String hostedOrigins,
            @Value("${app.admin-origins}") String adminOrigins,
            @Value("${app.rate-limit.enabled}") boolean rlEnabled,
            @Value("${app.rate-limit.login-per-minute}") int login,
            @Value("${app.rate-limit.hold-per-minute}") int hold,
            @Value("${app.rate-limit.search-per-minute}") int search) throws Exception {
        CorsConfiguration cors = new CorsConfiguration();
        cors.setAllowedOrigins(Arrays.asList(adminOrigins.split("\\s*,\\s*")));
        cors.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        cors.setAllowedHeaders(List.of("Authorization", "Content-Type"));
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/auth/**", cors);
        source.registerCorsConfiguration("/api/admin/**", cors);

        return http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(e -> e.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .authorizeHttpRequests(a -> a
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers("/api/auth/register", "/api/auth/login", "/api/auth/refresh").permitAll()
                        .requestMatchers("/api/public/**", "/api/webhooks/**").permitAll()
                        .requestMatchers("/v3/api-docs/**", "/v3/api-docs.yaml", "/swagger-ui.html", "/swagger-ui/**").permitAll()
                        .requestMatchers("/actuator/health").permitAll()
                        .anyRequest().authenticated())
                .addFilterBefore(new CorsFilter(source), UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(new RateLimitFilter(rlEnabled, login, hold, search), UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(new WidgetAuthFilter(hotels, hostedOrigins), UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(new JwtAuthFilter(jwt, users), UsernamePasswordAuthenticationFilter.class)
                .build();
    }

    /** @return the BCrypt encoder used for user passwords */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /** @return an empty user-details service, which stops Spring Boot generating a default user and password */
    @Bean
    public UserDetailsService userDetailsService() {
        return username -> {
            throw new UsernameNotFoundException(username);
        };
    }
}
