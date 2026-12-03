package com.artivisi.accountingfinance.service;

import com.artivisi.accountingfinance.TestcontainersConfiguration;
import com.artivisi.accountingfinance.dto.JournalEntryRequest;
import com.artivisi.accountingfinance.entity.FiscalAdjustment;
import com.artivisi.accountingfinance.entity.FiscalAdjustmentTransaction;
import com.artivisi.accountingfinance.entity.Transaction;
import com.artivisi.accountingfinance.enums.FiscalAdjustmentCategory;
import com.artivisi.accountingfinance.enums.FiscalAdjustmentDirection;
import com.artivisi.accountingfinance.enums.FiscalAdjustmentStatus;
import com.artivisi.accountingfinance.enums.FiscalTreatment;
import com.artivisi.accountingfinance.enums.VoidReason;
import com.artivisi.accountingfinance.repository.ChartOfAccountRepository;
import com.artivisi.accountingfinance.repository.FiscalAdjustmentRepository;
import com.artivisi.accountingfinance.service.FiscalAdjustmentLinkService.FlagInput;
import com.artivisi.accountingfinance.service.FiscalAdjustmentLinkService.LinkInput;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Issue #66: adjustment-to-transaction links and the transaction-level koreksi fiskal flag.
 * Reserved test years 2201-2204 (integration DB); each test posts into its own year.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@Transactional
@DisplayName("Fiscal adjustment links and transaction flags")
class FiscalAdjustmentLinkServiceTest {

    private static final String NON_DEDUCTIBLE = "5.8.04";
    private static final String DEDUCTIBLE = "5.8.01";
    private static final String PASAL_WRITE_OFF = "Pasal 6 ayat (1) UU PPh";
    private static final String PASAL_PENALTY = "Pasal 9 ayat (1) huruf k UU PPh";

    @Autowired private FiscalAdjustmentLinkService linkService;
    @Autowired private FiscalAdjustmentDraftService draftService;
    @Autowired private TaxReportDetailService taxReportDetailService;
    @Autowired private TransactionService transactionService;
    @Autowired private TransactionApiService transactionApiService;
    @Autowired private ChartOfAccountRepository accountRepository;
    @Autowired private FiscalAdjustmentRepository adjustmentRepository;
    @Autowired private EntityManager entityManager;

    @Test
    @DisplayName("Linked amount must equal the adjustment amount; only POSTED transactions can be linked; null keeps links, [] clears")
    void linksValidateAndPersist() {
        Transaction a = post(2201, NON_DEDUCTIBLE, "400000");
        Transaction b = post(2201, NON_DEDUCTIBLE, "331042");
        UUID draft = createDraft(2201, NON_DEDUCTIBLE, "10000");

        assertThatThrownBy(() -> linkService.save(adjustment(2201, "731042"),
                List.of(new LinkInput(a.getId(), new BigDecimal("400000")))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Jumlah koreksi 731042 tidak sama dengan jumlah transaksi yang ditautkan 400000");
        assertThatThrownBy(() -> linkService.save(adjustment(2201, "10000"), List.of(new LinkInput(draft, new BigDecimal("10000")))))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("hanya transaksi POSTED yang dapat ditautkan");
        assertThatThrownBy(() -> linkService.save(adjustment(2201, "800000"), List.of(
                new LinkInput(a.getId(), new BigDecimal("400000")), new LinkInput(a.getId(), new BigDecimal("400000")))))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("ditautkan lebih dari sekali");

        FiscalAdjustment saved = linkService.save(adjustment(2201, "731042"), List.of(
                new LinkInput(a.getId(), new BigDecimal("400000")), new LinkInput(b.getId(), new BigDecimal("331042"))));
        flush();

        FiscalAdjustment stored = adjustmentRepository.findById(saved.getId()).orElseThrow();
        assertThat(stored.getLinks()).extracting(l -> l.getTransaction().getTransactionNumber(), FiscalAdjustmentTransaction::getAmount)
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple(a.getTransactionNumber(), new BigDecimal("400000.00")),
                        org.assertj.core.groups.Tuple.tuple(b.getTransactionNumber(), new BigDecimal("331042.00")));
        assertThat(linkService.adjustmentsOf(a.getId())).extracting(l -> l.getFiscalAdjustment().getId()).containsExactly(saved.getId());

        stored.setNotes("diperbarui");
        linkService.save(stored, null);
        flush();
        assertThat(adjustmentRepository.findById(saved.getId()).orElseThrow().getLinks()).hasSize(2);

        FiscalAdjustment unlinked = adjustmentRepository.findById(saved.getId()).orElseThrow();
        linkService.save(unlinked, List.of());
        flush();
        assertThat(adjustmentRepository.findById(saved.getId()).orElseThrow().getLinks()).isEmpty();
        assertThat(linkService.adjustmentsOf(a.getId())).isEmpty();
    }

    @Test
    @DisplayName("Flagged transactions on a deductible account are drafted per account and pasal, linked; confirmed links are not drafted again")
    void flaggedTransactionsDrafted() {
        Transaction writeOff = post(2202, DEDUCTIBLE, "1591500");
        Transaction penaltyA = post(2202, DEDUCTIBLE, "500000");
        Transaction penaltyB = post(2202, DEDUCTIBLE, "231042");
        post(2202, DEDUCTIBLE, "9000000"); // not flagged, stays deductible
        post(2202, NON_DEDUCTIBLE, "100000");

        linkService.setFlag(writeOff.getId(), flag(DEDUCTIBLE, PASAL_WRITE_OFF));
        linkService.setFlag(penaltyA.getId(), flag(DEDUCTIBLE, PASAL_PENALTY));
        linkService.setFlag(penaltyB.getId(), flag(DEDUCTIBLE, PASAL_PENALTY));
        flush();

        var result = draftService.generate(2202);
        flush();

        assertThat(result.flagsCoveredByAccount()).isEmpty();
        assertThat(result.drafts()).extracting(FiscalAdjustment::getAccountCode, FiscalAdjustment::getPasal, d -> d.getAmount().toPlainString())
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple(NON_DEDUCTIBLE, FiscalAdjustmentDraftService.PASAL_NON_DEDUCTIBLE, "100000.00"),
                        org.assertj.core.groups.Tuple.tuple(DEDUCTIBLE, PASAL_WRITE_OFF, "1591500.00"),
                        org.assertj.core.groups.Tuple.tuple(DEDUCTIBLE, PASAL_PENALTY, "731042.00"));
        FiscalAdjustment penalties = byPasal(2202, PASAL_PENALTY);
        assertThat(penalties.getLinks()).extracting(l -> l.getTransaction().getId())
                .containsExactlyInAnyOrder(penaltyA.getId(), penaltyB.getId());
        assertThat(penalties.getStatus()).isEqualTo(FiscalAdjustmentStatus.DRAFT);
        assertThatThrownBy(() -> draftService.confirm(penalties.getId(), new BigDecimal("700000")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("ubah tautannya, bukan jumlahnya");

        draftService.confirm(byPasal(2202, PASAL_WRITE_OFF).getId(), null);
        flush();

        var again = draftService.generate(2202);
        flush();
        assertThat(again.drafts()).extracting(FiscalAdjustment::getPasal)
                .containsExactlyInAnyOrder(FiscalAdjustmentDraftService.PASAL_NON_DEDUCTIBLE, PASAL_PENALTY);
        assertThat(taxReportDetailService.findAdjustmentsByYear(2202)).filteredOn(a -> PASAL_WRITE_OFF.equals(a.getPasal()))
                .singleElement().satisfies(a -> assertThat(a.getStatus()).isEqualTo(FiscalAdjustmentStatus.CONFIRMED));
    }

    @Test
    @DisplayName("Flags are refused on non-deductible accounts and accounts without a journal line; a flag on an account later marked non-deductible is not drafted twice")
    void flagsDoNotDoubleCount() {
        Transaction expense = post(2203, DEDUCTIBLE, "300000");
        Transaction other = post(2203, NON_DEDUCTIBLE, "50000");

        assertThatThrownBy(() -> linkService.setFlag(other.getId(), flag(NON_DEDUCTIBLE, PASAL_PENALTY)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("sudah berperlakuan fiskal NON_DEDUCTIBLE");
        assertThatThrownBy(() -> linkService.setFlag(other.getId(), flag(DEDUCTIBLE, PASAL_PENALTY)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("tidak memiliki jurnal pada akun " + DEDUCTIBLE);
        UUID draft = createDraft(2203, DEDUCTIBLE, "1000");
        assertThatThrownBy(() -> linkService.setFlag(draft, flag(DEDUCTIBLE, PASAL_PENALTY)))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("hanya untuk transaksi POSTED");

        linkService.setFlag(expense.getId(), flag(DEDUCTIBLE, PASAL_PENALTY));
        flush();
        var account = accountRepository.findByAccountCode(DEDUCTIBLE).orElseThrow();
        account.setFiscalTreatment(FiscalTreatment.NON_DEDUCTIBLE);
        flush();

        var result = draftService.generate(2203);

        assertThat(result.flagsCoveredByAccount()).containsExactly(expense.getTransactionNumber() + " " + DEDUCTIBLE + " (akun NON_DEDUCTIBLE)");
        // the account draft carries the 2203 balance of the account once; no transaction draft on top
        assertThat(result.drafts()).filteredOn(d -> DEDUCTIBLE.equals(d.getAccountCode())).singleElement()
                .satisfies(d -> {
                    assertThat(d.getAmount()).isEqualByComparingTo("300000");
                    assertThat(d.getLinks()).isEmpty();
                });
    }

    @Test
    @DisplayName("Voiding a linked transaction puts the adjustment up for review without changing its amount; saving clears the review")
    void voidMarksReview() {
        Transaction a = post(2204, NON_DEDUCTIBLE, "400000");
        Transaction b = post(2204, NON_DEDUCTIBLE, "331042");
        FiscalAdjustment confirmed = linkService.save(adjustment(2204, "731042"), List.of(
                new LinkInput(a.getId(), new BigDecimal("400000")), new LinkInput(b.getId(), new BigDecimal("331042"))));
        flush();

        transactionService.voidTransaction(a.getId(), VoidReason.INPUT_ERROR, "salah input", "test");
        flush();

        FiscalAdjustment flagged = adjustmentRepository.findById(confirmed.getId()).orElseThrow();
        assertThat(flagged.isReviewRequired()).isTrue();
        assertThat(flagged.getReviewReason()).isEqualTo("Transaksi " + a.getTransactionNumber() + " (400000.00) dibatalkan pada " + LocalDate.now());
        assertThat(flagged.getAmount()).isEqualByComparingTo("731042");
        assertThat(flagged.getStatus()).isEqualTo(FiscalAdjustmentStatus.CONFIRMED);

        flagged.setAmount(new BigDecimal("331042"));
        linkService.save(flagged, List.of(new LinkInput(b.getId(), new BigDecimal("331042"))));
        flush();
        FiscalAdjustment reviewed = adjustmentRepository.findById(confirmed.getId()).orElseThrow();
        assertThat(reviewed.isReviewRequired()).isFalse();
        assertThat(reviewed.getLinks()).singleElement().satisfies(l -> assertThat(l.getTransaction().getId()).isEqualTo(b.getId()));
    }

    private FiscalAdjustment byPasal(int year, String pasal) {
        return taxReportDetailService.findAdjustmentsByYear(year).stream().filter(a -> pasal.equals(a.getPasal())).findFirst()
                .orElseThrow(() -> new AssertionError("No adjustment with pasal " + pasal));
    }

    private static FlagInput flag(String accountCode, String pasal) {
        return new FlagInput(accountCode, FiscalAdjustmentCategory.PERMANENT, FiscalAdjustmentDirection.POSITIVE, pasal, null);
    }

    private static FiscalAdjustment adjustment(int year, String amount) {
        FiscalAdjustment adjustment = new FiscalAdjustment();
        adjustment.setYear(year);
        adjustment.setDescription("Sanksi pajak");
        adjustment.setAdjustmentCategory(FiscalAdjustmentCategory.PERMANENT);
        adjustment.setAdjustmentDirection(FiscalAdjustmentDirection.POSITIVE);
        adjustment.setAmount(new BigDecimal(amount));
        adjustment.setAccountCode(NON_DEDUCTIBLE);
        adjustment.setPasal(PASAL_PENALTY);
        return adjustment;
    }

    private Transaction post(int year, String accountCode, String amount) {
        Transaction posted = transactionService.post(createDraft(year, accountCode, amount), "test");
        flush();
        return posted;
    }

    private UUID createDraft(int year, String accountCode, String amount) {
        BigDecimal value = new BigDecimal(amount);
        var account = accountRepository.findByAccountCode(accountCode).orElseThrow();
        var bank = accountRepository.findByAccountCode("1.1.02").orElseThrow();
        return transactionApiService.createJournalEntry(new JournalEntryRequest(LocalDate.of(year, 3, 1), "Beban " + accountCode, null, List.of(
                new JournalEntryRequest.JournalLineRequest(account.getId(), value, BigDecimal.ZERO),
                new JournalEntryRequest.JournalLineRequest(bank.getId(), BigDecimal.ZERO, value))), "test").transactionId();
    }

    private void flush() {
        entityManager.flush();
        entityManager.clear();
    }
}
