package com.techtide.stay.security;

import com.techtide.stay.hotel.MemberRole;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Requires the logged-in user to be a member of the {@code hotelId} in the request path,
 * with at least the given role. A method-level annotation overrides a class-level one.
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
public @interface HotelAccess {
    /** @return the least privileged role that is allowed through */
    MemberRole value() default MemberRole.FRONT_DESK;
}
