package com.artivisi.accountingfinance.repository;

import com.artivisi.accountingfinance.entity.FiscalAdjustmentTransaction;
import com.artivisi.accountingfinance.enums.FiscalAdjustmentStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public interface FiscalAdjustmentTransactionRepository extends JpaRepository<FiscalAdjustmentTransaction, UUID> {

    @Query("SELECT l FROM FiscalAdjustmentTransaction l JOIN FETCH l.fiscalAdjustment a "
            + "WHERE l.transaction.id = :transactionId ORDER BY a.year, a.description")
    List<FiscalAdjustmentTransaction> findByTransactionId(@Param("transactionId") UUID transactionId);

    @Query("SELECT DISTINCT l.transaction.id FROM FiscalAdjustmentTransaction l "
            + "WHERE l.fiscalAdjustment.status = :status AND l.transaction.id IN :transactionIds")
    Set<UUID> findLinkedTransactionIds(@Param("status") FiscalAdjustmentStatus status,
                                       @Param("transactionIds") Collection<UUID> transactionIds);
}
