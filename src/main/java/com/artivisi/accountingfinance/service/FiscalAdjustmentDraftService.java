package com.artivisi.accountingfinance.service;

import com.artivisi.accountingfinance.entity.BenefitInKind;
import com.artivisi.accountingfinance.entity.FiscalAdjustmentTransaction;
import com.artivisi.accountingfinance.entity.TransactionFiscalFlag;
import com.artivisi.accountingfinance.repository.FiscalAdjustmentTransactionRepository;
import com.artivisi.accountingfinance.repository.TransactionFiscalFlagRepository;
import com.artivisi.accountingfinance.entity.ChartOfAccount;
import com.artivisi.accountingfinance.entity.FiscalAdjustment;
import com.artivisi.accountingfinance.entity.JournalEntry;
import com.artivisi.accountingfinance.entity.Transaction;
import com.artivisi.accountingfinance.enums.FiscalAdjustmentCategory;
import com.artivisi.accountingfinance.enums.FiscalAdjustmentDirection;
import com.artivisi.accountingfinance.enums.FiscalAdjustmentSource;
import com.artivisi.accountingfinance.enums.FiscalAdjustmentStatus;
import com.artivisi.accountingfinance.enums.FiscalTreatment;
import com.artivisi.accountingfinance.repository.BenefitInKindRepository;
import com.artivisi.accountingfinance.repository.FiscalAdjustmentRepository;
import com.artivisi.accountingfinance.repository.TransactionRepository;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Month;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Proposes fiscal adjustments from the account flags. Every proposal is a DRAFT that stays out of the
 * fiscal reconciliation until a user confirms it.
 *
 * <p>NON_DEDUCTIBLE: the year's balance of the account. CONDITIONAL: the balance minus the part
 * documented by a benefit-in-kind recipient, which is taxed in that employee's PPh 21.
 * Adjustments already confirmed for the account and year reduce the proposal, so generating again does
 * not count an amount twice. Generating again replaces earlier generated drafts of the year.
 *
 * <p>Flagged transactions (issue #66): posted transactions of the year flagged as koreksi fiskal on a
 * DEDUCTIBLE or unclassified account are drafted grouped by account, pasal, category and direction, each
 * draft linked to its transactions. A transaction already linked to a confirmed adjustment is skipped.
 * A flag on a NON_DEDUCTIBLE or CONDITIONAL account is not drafted, because the account balance draft
 * already includes it; such flags are listed in the result.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class FiscalAdjustmentDraftService {

    static final String PASAL_NON_DEDUCTIBLE = "Pasal 9 ayat (1) UU PPh";
    static final String PASAL_CONDITIONAL = "Pasal 6 dan Pasal 9 UU PPh";

    private final ReportService reportService;
    private final FiscalAdjustmentRepository fiscalAdjustmentRepository;
    private final BenefitInKindRepository benefitInKindRepository;
    private final TransactionRepository transactionRepository;
    private final TransactionFiscalFlagRepository flagRepository;
    private final FiscalAdjustmentTransactionRepository linkRepository;

    @Transactional
    public GenerationResult generate(int year) {
        LocalDate start = LocalDate.of(year, Month.JANUARY, 1);
        LocalDate end = LocalDate.of(year, Month.DECEMBER, 31);

        fiscalAdjustmentRepository.deleteByYearAndStatusAndSource(
                year, FiscalAdjustmentStatus.DRAFT, FiscalAdjustmentSource.GENERATED);
        fiscalAdjustmentRepository.flush();

        Map<String, BigDecimal> documented = documentedBenefitByAccount(start, end);
        Map<String, BigDecimal> confirmed = confirmedNetByAccount(year);

        List<FiscalAdjustment> drafts = new ArrayList<>();
        List<String> unclassified = new ArrayList<>();
        for (var item : reportService.generateIncomeStatementExcludingClosing(start, end).expenseItems()) {
            ChartOfAccount account = item.account();
            if (item.balance().signum() == 0) {
                continue;
            }
            FiscalTreatment treatment = account.getFiscalTreatment();
            if (treatment == null) {
                unclassified.add(account.getAccountCode() + " " + account.getAccountName());
            } else if (treatment != FiscalTreatment.DEDUCTIBLE) {
                BigDecimal benefit = documented.getOrDefault(account.getAccountCode(), BigDecimal.ZERO);
                BigDecimal already = confirmed.getOrDefault(account.getAccountCode(), BigDecimal.ZERO);
                BigDecimal amount = item.balance().subtract(treatment == FiscalTreatment.CONDITIONAL ? benefit : BigDecimal.ZERO)
                        .subtract(already);
                if (amount.signum() > 0) {
                    drafts.add(fiscalAdjustmentRepository.save(
                            toDraft(year, account, treatment, item.balance(), benefit, already, amount)));
                }
            }
        }
        List<String> flagsCoveredByAccount = new ArrayList<>();
        drafts.addAll(draftFlaggedTransactions(year, start, end, flagsCoveredByAccount));
        return new GenerationResult(year, drafts, unclassified,
                transactionRepository.findPostedNumbersWithTagWithoutBenefit(BenefitInKindService.TAG_CODE, start, end),
                flagsCoveredByAccount);
    }

    private record FlagGroup(ChartOfAccount account, String pasal, FiscalAdjustmentCategory category,
                             FiscalAdjustmentDirection direction) {}

    private List<FiscalAdjustment> draftFlaggedTransactions(int year, LocalDate start, LocalDate end,
                                                            List<String> flagsCoveredByAccount) {
        List<TransactionFiscalFlag> flags = flagRepository.findByTransactionDateBetween(start, end).stream()
                .filter(f -> f.getTransaction().isPosted())
                .toList();
        if (flags.isEmpty()) {
            return List.of();
        }
        Set<UUID> alreadyConfirmed = linkRepository.findLinkedTransactionIds(FiscalAdjustmentStatus.CONFIRMED,
                flags.stream().map(f -> f.getTransaction().getId()).collect(Collectors.toSet()));

        Map<FlagGroup, List<TransactionFiscalFlag>> groups = new LinkedHashMap<>();
        for (TransactionFiscalFlag flag : flags) {
            FiscalTreatment treatment = flag.getAccount().getFiscalTreatment();
            if (treatment == FiscalTreatment.NON_DEDUCTIBLE || treatment == FiscalTreatment.CONDITIONAL) {
                flagsCoveredByAccount.add(flag.getTransaction().getTransactionNumber() + " "
                        + flag.getAccount().getAccountCode() + " (akun " + treatment + ")");
            } else if (!alreadyConfirmed.contains(flag.getTransaction().getId())) {
                groups.computeIfAbsent(new FlagGroup(flag.getAccount(), flag.getPasal(),
                        flag.getAdjustmentCategory(), flag.getAdjustmentDirection()), k -> new ArrayList<>()).add(flag);
            }
        }

        List<FiscalAdjustment> drafts = new ArrayList<>();
        groups.forEach((group, members) -> {
            FiscalAdjustment draft = new FiscalAdjustment();
            draft.setYear(year);
            draft.setDescription(group.account().getAccountCode() + " " + group.account().getAccountName()
                    + " (transaksi ditandai)");
            draft.setAdjustmentCategory(group.category());
            draft.setAdjustmentDirection(group.direction());
            draft.setAccountCode(group.account().getAccountCode());
            draft.setPasal(group.pasal());
            draft.setStatus(FiscalAdjustmentStatus.DRAFT);
            draft.setSource(FiscalAdjustmentSource.GENERATED);
            BigDecimal total = BigDecimal.ZERO;
            for (TransactionFiscalFlag flag : members) {
                FiscalAdjustmentTransaction link = new FiscalAdjustmentTransaction();
                link.setFiscalAdjustment(draft);
                link.setTransaction(flag.getTransaction());
                link.setAmount(FiscalAdjustmentLinkService.amountOn(flag.getTransaction(), group.account()));
                draft.getLinks().add(link);
                total = total.add(link.getAmount());
            }
            draft.setAmount(total);
            draft.setNotes("Transaksi yang ditandai koreksi fiskal: " + members.stream()
                    .map(f -> f.getTransaction().getTransactionNumber()).collect(Collectors.joining(", ")) + ".");
            drafts.add(fiscalAdjustmentRepository.save(draft));
        });
        return drafts;
    }

    @Transactional
    public FiscalAdjustment confirm(UUID id, BigDecimal reviewedAmount) {
        FiscalAdjustment adjustment = fiscalAdjustmentRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Koreksi fiskal tidak ditemukan: " + id));
        if (adjustment.getStatus() != FiscalAdjustmentStatus.DRAFT) {
            throw new IllegalStateException("Koreksi fiskal ini sudah dikonfirmasi");
        }
        if (reviewedAmount != null) {
            if (reviewedAmount.signum() <= 0) {
                throw new IllegalArgumentException("Jumlah koreksi harus positif");
            }
            if (!adjustment.getLinks().isEmpty() && reviewedAmount.compareTo(adjustment.getAmount()) != 0) {
                throw new IllegalArgumentException("Koreksi ini tertaut ke transaksi dengan jumlah " + adjustment.getAmount()
                        + "; ubah tautannya, bukan jumlahnya");
            }
            adjustment.setAmount(reviewedAmount);
        }
        adjustment.setStatus(FiscalAdjustmentStatus.CONFIRMED);
        adjustment.setReviewReason(null);
        return fiscalAdjustmentRepository.save(adjustment);
    }

    private FiscalAdjustment toDraft(int year, ChartOfAccount account, FiscalTreatment treatment,
                                     BigDecimal balance, BigDecimal benefit, BigDecimal already, BigDecimal amount) {
        FiscalAdjustment draft = new FiscalAdjustment();
        draft.setYear(year);
        draft.setDescription(account.getAccountCode() + " " + account.getAccountName());
        draft.setAdjustmentCategory(FiscalAdjustmentCategory.PERMANENT);
        draft.setAdjustmentDirection(FiscalAdjustmentDirection.POSITIVE);
        draft.setAmount(amount);
        draft.setAccountCode(account.getAccountCode());
        draft.setStatus(FiscalAdjustmentStatus.DRAFT);
        draft.setSource(FiscalAdjustmentSource.GENERATED);
        if (treatment == FiscalTreatment.CONDITIONAL) {
            draft.setPasal(PASAL_CONDITIONAL);
            draft.setNotes("Akun bersyarat. Saldo " + balance + ", natura dengan penerima " + benefit
                    + ", koreksi terkonfirmasi " + already + ". Periksa syarat pembebanannya sebelum konfirmasi.");
        } else {
            draft.setPasal(PASAL_NON_DEDUCTIBLE);
            draft.setNotes("Akun tidak dapat dikurangkan. Saldo " + balance + ", koreksi terkonfirmasi " + already + ".");
        }
        return draft;
    }

    private Map<String, BigDecimal> confirmedNetByAccount(int year) {
        Map<String, BigDecimal> net = new HashMap<>();
        for (FiscalAdjustment a : fiscalAdjustmentRepository.findByYearAndStatusOrderByAdjustmentCategoryAscDescriptionAsc(
                year, FiscalAdjustmentStatus.CONFIRMED)) {
            if (a.getAccountCode() != null) {
                BigDecimal signed = a.getAdjustmentDirection() == FiscalAdjustmentDirection.POSITIVE
                        ? a.getAmount() : a.getAmount().negate();
                net.merge(a.getAccountCode(), signed, BigDecimal::add);
            }
        }
        return net;
    }

    /**
     * Allocates each transaction's recipient total over its debit lines on conditional accounts, in
     * journal line order. A benefit booked to a deductible account documents nothing on a conditional one.
     */
    private Map<String, BigDecimal> documentedBenefitByAccount(LocalDate start, LocalDate end) {
        Map<Transaction, BigDecimal> perTransaction = new LinkedHashMap<>();
        for (BenefitInKind b : benefitInKindRepository.findPostedBetween(start, end)) {
            perTransaction.merge(b.getTransaction(), b.getAmount(), BigDecimal::add);
        }
        Map<String, BigDecimal> documented = new HashMap<>();
        perTransaction.forEach((transaction, total) -> {
            BigDecimal remaining = total;
            for (JournalEntry entry : transaction.getJournalEntries()) {
                if (entry.getAccount().getFiscalTreatment() == FiscalTreatment.CONDITIONAL
                        && entry.getDebitAmount().signum() > 0 && remaining.signum() > 0) {
                    BigDecimal allocated = remaining.min(entry.getDebitAmount());
                    documented.merge(entry.getAccount().getAccountCode(), allocated, BigDecimal::add);
                    remaining = remaining.subtract(allocated);
                }
            }
        });
        return documented;
    }

    public record GenerationResult(
            int year,
            List<FiscalAdjustment> drafts,
            List<String> unclassifiedAccounts,
            List<String> taggedTransactionsWithoutRecipient,
            List<String> flagsCoveredByAccount
    ) {}
}
