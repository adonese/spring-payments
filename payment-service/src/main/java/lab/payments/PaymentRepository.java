package lab.payments;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

interface PaymentRepository extends JpaRepository<Payment, UUID> {
    // The unique index arbitrates simultaneous requests, even across multiple API instances.
    @Transactional
    @Modifying
    @Query(value = """
            INSERT INTO payments (id, idempotency_key, merchant_reference, amount, currency, status)
            VALUES (:id, :key, :reference, :amount, :currency, 'CREATED')
            ON CONFLICT (idempotency_key) DO NOTHING
            """, nativeQuery = true)
    int reserve(UUID id, String key, String reference, long amount, String currency);

    Optional<Payment> findByIdempotencyKey(String key);

    @Transactional
    @Modifying
    @Query(value = """
            UPDATE payments SET session_id = :sessionId, redirect_url = :url, status = 'PENDING'
            WHERE id = :id AND status = 'CREATED'
            """, nativeQuery = true)
    int attachSession(UUID id, UUID sessionId, String url);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Payment p where p.id = :id")
    Optional<Payment> lockById(UUID id);
}
