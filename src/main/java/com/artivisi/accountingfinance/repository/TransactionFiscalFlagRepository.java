package com.artivisi.accountingfinance.repository;

import com.artivisi.accountingfinance.entity.TransactionFiscalFlag;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TransactionFiscalFlagRepository extends JpaRepository<TransactionFiscalFlag, UUID> {

    @Query("SELECT f FROM TransactionFiscalFlag f JOIN FETCH f.transaction t JOIN FETCH f.account "
            + "WHERE t.transactionDate BETWEEN :start AND :end ORDER BY t.transactionDate, t.transactionNumber")
    List<TransactionFiscalFlag> findByTransactionDateBetween(@Param("start") LocalDate start, @Param("end") LocalDate end);

    @Query("SELECT f FROM TransactionFiscalFlag f JOIN FETCH f.account WHERE f.transaction.id = :transactionId "
            + "ORDER BY f.account.accountCode")
    List<TransactionFiscalFlag> findByTransactionId(@Param("transactionId") UUID transactionId);

    Optional<TransactionFiscalFlag> findByTransactionIdAndAccountId(UUID transactionId, UUID accountId);
}
