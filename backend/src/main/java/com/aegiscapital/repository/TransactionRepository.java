package com.aegiscapital.repository;

import com.aegiscapital.entity.Transaction;
import com.aegiscapital.entity.TransactionType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Repository for the immutable {@link Transaction} audit ledger.
 */
@Repository
public interface TransactionRepository extends JpaRepository<Transaction, Long> {

    /** Full history for a given account (both source and target sides). */
    @Query("""
            SELECT t FROM Transaction t
            WHERE t.sourceAccount.id = :accountId
               OR t.targetAccount.id = :accountId
            ORDER BY t.timestamp DESC
            """)
    Page<Transaction> findAllByAccountId(@Param("accountId") Long accountId, Pageable pageable);

    /** Non-paginated history list (use only for small result sets / exports). */
    @Query("""
            SELECT t FROM Transaction t
            WHERE t.sourceAccount.id = :accountId
               OR t.targetAccount.id = :accountId
            ORDER BY t.timestamp DESC
            """)
    List<Transaction> findAllByAccountIdList(@Param("accountId") Long accountId);

    /** Filter by operation type for reporting. */
    List<Transaction> findBySourceAccountIdAndType(Long accountId, TransactionType type);

    /** Date-range query used by compliance reports. */
    @Query("""
            SELECT t FROM Transaction t
            WHERE (t.sourceAccount.id = :accountId OR t.targetAccount.id = :accountId)
              AND t.timestamp BETWEEN :from AND :to
            ORDER BY t.timestamp DESC
            """)
    List<Transaction> findByAccountIdAndDateRange(
            @Param("accountId") Long accountId,
            @Param("from")      LocalDateTime from,
            @Param("to")        LocalDateTime to);
}
