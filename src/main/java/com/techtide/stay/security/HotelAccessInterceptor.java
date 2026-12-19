package com.techtide.stay.security;

import com.techtide.stay.common.ApiException;
import com.techtide.stay.hotel.HotelMember;
import com.techtide.stay.hotel.HotelMemberRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Enforces {@link HotelAccess} on admin controllers. This is the tenant boundary. */
@Component
public class HotelAccessInterceptor implements HandlerInterceptor, WebMvcConfigurer {
    private final HotelMemberRepository members;

    /** @param members membership data access */
    public HotelAccessInterceptor(HotelMemberRepository members) {
        this.members = members;
    }

    /**
     * Registers this interceptor for all admin hotel routes.
     *
     * @param registry Spring MVC interceptor registry
     */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/api/admin/hotels/**");
    }

    /**
     * Checks membership and role before the controller method runs. Fails closed.
     *
     * @param request  current request
     * @param response current response
     * @param handler  matched handler
     * @return true if the request may proceed
     */
    @Override
    @SuppressWarnings("unchecked")
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod method)) {
            return true;
        }
        HotelAccess access = method.getMethodAnnotation(HotelAccess.class);
        if (access == null) {
            access = method.getBeanType().getAnnotation(HotelAccess.class);
        }
        Map<String, String> vars = (Map<String, String>) request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (access == null || vars == null || auth == null || !(auth.getPrincipal() instanceof UUID userId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Access denied");
        }
        UUID hotelId;
        try {
            hotelId = UUID.fromString(vars.get("hotelId"));
        } catch (IllegalArgumentException | NullPointerException e) {
            throw ApiException.badRequest("Invalid hotel id");
        }
        HotelMember member = members.findByHotelIdAndUserId(hotelId, userId)
                .orElseThrow(() -> new ApiException(HttpStatus.FORBIDDEN, "Access denied"));
        // Roles are declared most-privileged first, so a larger ordinal means less access.
        if (member.getRole().ordinal() > access.value().ordinal()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Your role does not allow this action");
        }
        return true;
    }
}
