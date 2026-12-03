package com.artivisi.accountingfinance.repository;

import com.artivisi.accountingfinance.entity.PayrollPayment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PayrollPaymentRepository extends JpaRepository<PayrollPayment, UUID> {

    @Query("SELECT p FROM PayrollPayment p JOIN FETCH p.transaction t "
            + "WHERE p.payrollRun.id = :runId ORDER BY p.paymentDate, p.createdAt")
    List<PayrollPayment> findByRunId(@Param("runId") UUID runId);

    @Query("SELECT p FROM PayrollPayment p JOIN FETCH p.transaction t JOIN FETCH p.payrollRun "
            + "WHERE p.sourceTransaction.id = :sourceId")
    List<PayrollPayment> findBySourceTransactionId(@Param("sourceId") UUID sourceId);

    @Query("SELECT p FROM PayrollPayment p JOIN FETCH p.transaction t JOIN FETCH p.payrollRun "
            + "WHERE p.bankStatementItem.id = :itemId")
    Optional<PayrollPayment> findByBankStatementItemId(@Param("itemId") UUID itemId);

    @Query("SELECT p FROM PayrollPayment p JOIN FETCH p.payrollRun WHERE p.transaction.id = :transactionId")
    Optional<PayrollPayment> findByTransactionId(@Param("transactionId") UUID transactionId);
}
