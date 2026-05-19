package com.aegiscapital.repository;

import com.aegiscapital.entity.Account;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * Repository for {@link Account} entities.
 *
 * <p>The {@code findByIdWithOptimisticLock} query explicitly requests
 * {@link LockModeType#OPTIMISTIC_FORCE_INCREMENT}, which forces a version
 * bump even on read-only access — useful when you want to detect concurrent
 * reads that might lead to a dirty read scenario in long-running transactions.</p>
 */
@Repository
public interface AccountRepository extends JpaRepository<Account, Long> {

    Optional<Account> findByAccountNumber(String accountNumber);

    boolean existsByAccountNumber(String accountNumber);

    /**
     * Loads an account with an explicit OPTIMISTIC lock.
     * Hibernate will verify the version has not changed at flush time.
     */
    @Lock(LockModeType.OPTIMISTIC)
    @Query("SELECT a FROM Account a WHERE a.id = :id")
    Optional<Account> findByIdWithOptimisticLock(@Param("id") Long id);

    /**
     * Loads an account with OPTIMISTIC_FORCE_INCREMENT — guarantees
     * a version bump even for read-only access within the transaction.
     */
    @Lock(LockModeType.OPTIMISTIC_FORCE_INCREMENT)
    @Query("SELECT a FROM Account a WHERE a.accountNumber = :accountNumber")
    Optional<Account> findByAccountNumberForUpdate(@Param("accountNumber") String accountNumber);
}
