package com.techtide.stay.auth;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Data access for {@link User}. */
public interface UserRepository extends JpaRepository<User, UUID> {
    /**
     * @param email lowercase email address
     * @return the user with that email, if any
     */
    Optional<User> findByEmail(String email);
}
