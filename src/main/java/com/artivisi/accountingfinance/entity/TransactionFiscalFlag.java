package com.artivisi.accountingfinance.entity;

import com.artivisi.accountingfinance.enums.FiscalAdjustmentCategory;
import com.artivisi.accountingfinance.enums.FiscalAdjustmentDirection;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Marks a posted transaction's amount on one account as a fiscal correction (koreksi fiskal), for an
 * account that is deductible apart from a few transactions. The amount is the transaction's net debit
 * on the account, read from its journal lines when drafts are generated.
 */
@Entity
@Table(name = "transaction_fiscal_flags")
@Getter
@Setter
@NoArgsConstructor
public class TransactionFiscalFlag extends TimestampedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "id_transaction", nullable = false)
    private Transaction transaction;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "id_account", nullable = false)
    private ChartOfAccount account;

    @Enumerated(EnumType.STRING)
    @Column(name = "adjustment_category", nullable = false, length = 20)
    private FiscalAdjustmentCategory adjustmentCategory;

    @Enumerated(EnumType.STRING)
    @Column(name = "adjustment_direction", nullable = false, length = 20)
    private FiscalAdjustmentDirection adjustmentDirection;

    @Column(name = "pasal", nullable = false, length = 50)
    private String pasal;

    @Column(name = "notes", columnDefinition = "TEXT")
    private String notes;
}
