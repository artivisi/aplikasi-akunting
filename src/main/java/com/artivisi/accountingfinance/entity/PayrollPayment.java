package com.artivisi.accountingfinance.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.ZoneId;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Payment of one liability of a posted payroll run. Whether it counts as paid follows its journal:
 * POSTED is paid, DRAFT is pending, VOID does not count.
 */
@Entity
@Table(name = "payroll_payments")
@Getter
@Setter
@NoArgsConstructor
public class PayrollPayment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", updatable = false, nullable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "id_payroll_run", nullable = false)
    private PayrollRun payrollRun;

    @Enumerated(EnumType.STRING)
    @Column(name = "liability", nullable = false, length = 20)
    private PayrollLiability liability;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, length = 20)
    private PayrollPaymentKind kind;

    @Column(name = "payment_date", nullable = false)
    private LocalDate paymentDate;

    @Column(name = "amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(name = "fee_amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal feeAmount;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "id_bank_account")
    private ChartOfAccount bankAccount;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "id_fee_account")
    private ChartOfAccount feeAccount;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "id_expense_account")
    private ChartOfAccount expenseAccount;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "id_source_transaction")
    private Transaction sourceTransaction;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "id_bank_statement_item")
    private BankStatementItem bankStatementItem;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "id_transaction", nullable = false)
    private Transaction transaction;

    @Column(name = "notes", columnDefinition = "TEXT")
    private String notes;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "created_by", nullable = false, length = 100)
    private String createdBy;

    @PrePersist
    void onCreate() {
        createdAt = LocalDateTime.now(ZoneId.systemDefault());
    }
}
