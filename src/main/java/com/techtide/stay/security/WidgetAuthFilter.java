package com.techtide.stay.security;

import com.techtide.stay.hotel.Hotel;
import com.techtide.stay.hotel.HotelRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Arrays;
import java.util.Optional;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Widget key authentication plus dynamic CORS. The key comes from the path
 * ({@code /api/public/widget/{key}/...}) or the {@code X-Widget-Key} header ({@code /api/public/payments/...}).
 * Browser requests are accepted only from the hotel's allowed origins or the platform's hosted origins.
 */
public class WidgetAuthFilter extends OncePerRequestFilter {
    /** Request attribute under which the resolved {@link Hotel} is stored. */
    public static final String HOTEL_ATTRIBUTE = "techtide.widgetHotel";
    private static final String WIDGET_PREFIX = "/api/public/widget/";
    private static final String PAYMENTS_PREFIX = "/api/public/payments/";

    private final HotelRepository hotels;
    private final String[] hostedOrigins;

    /**
     * @param hotels        hotel data access
     * @param hostedOrigins comma-separated origins of the platform's own booking page
     */
    public WidgetAuthFilter(HotelRepository hotels, String hostedOrigins) {
        this.hotels = hotels;
        this.hostedOrigins = hostedOrigins.split("\\s*,\\s*");
    }

    /**
     * @param request current request
     * @return true for every path this filter does not protect
     */
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return !path.startsWith(WIDGET_PREFIX) && !path.startsWith(PAYMENTS_PREFIX);
    }

    /**
     * Resolves the hotel, validates the Origin header, writes CORS headers and answers preflights.
     *
     * @param request  current request
     * @param response current response
     * @param chain    remaining filters
     */
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String origin = request.getHeader("Origin");
        boolean preflight = "OPTIONS".equalsIgnoreCase(request.getMethod());
        String path = request.getRequestURI();
        String key = path.startsWith(WIDGET_PREFIX)
                ? path.substring(WIDGET_PREFIX.length()).split("/", 2)[0]
                : request.getHeader("X-Widget-Key");

        // A preflight for the payment routes cannot carry the custom header yet; the real request is checked.
        if (preflight && path.startsWith(PAYMENTS_PREFIX)) {
            writeCors(response, origin);
            response.setStatus(204);
            return;
        }
        Optional<Hotel> hotel = key == null ? Optional.empty() : hotels.findByWidgetPublicKeyAndIsActiveTrue(key);
        if (hotel.isEmpty()) {
            response.sendError(401, "Invalid widget key");
            return;
        }
        if (origin != null) {
            boolean allowed = hotel.get().getAllowedOrigins().contains(origin)
                    || Arrays.asList(hostedOrigins).contains(origin);
            if (!allowed) {
                response.sendError(403, "Origin not allowed for this hotel");
                return;
            }
            writeCors(response, origin);
        }
        if (preflight) {
            response.setStatus(204);
            return;
        }
        request.setAttribute(HOTEL_ATTRIBUTE, hotel.get());
        chain.doFilter(request, response);
    }

    /**
     * Adds CORS response headers for one origin.
     *
     * @param response current response
     * @param origin   origin to allow, ignored if null
     */
    private void writeCors(HttpServletResponse response, String origin) {
        if (origin == null) {
            return;
        }
        response.setHeader("Access-Control-Allow-Origin", origin);
        response.setHeader("Vary", "Origin");
        response.setHeader("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
        response.setHeader("Access-Control-Allow-Headers", "Content-Type, X-Widget-Key, X-Booking-Token");
        response.setHeader("Access-Control-Max-Age", "600");
    }
}
