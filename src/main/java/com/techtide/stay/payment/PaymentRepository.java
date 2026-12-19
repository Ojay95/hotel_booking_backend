package com.techtide.stay.payment;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

/** Data access for {@link Payment}. */
public interface PaymentRepository extends JpaRepository<Payment, UUID> {
    /**
     * @param provider  payment provider
     * @param reference provider's transaction reference
     * @return the payment, row-locked so concurrent deliveries of one webhook are serialised
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Payment p where p.provider = :provider and p.providerReference = :reference")
    Optional<Payment> findForUpdate(PaymentProvider provider, String reference);

    /**
     * @param provider  payment provider
     * @param reference provider's transaction reference
     * @return the payment, without locking
     */
    Optional<Payment> findByProviderAndProviderReference(PaymentProvider provider, String reference);
}
