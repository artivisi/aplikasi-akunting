package com.artivisi.accountingfinance.controller;

import com.artivisi.accountingfinance.entity.BankStatementItem;
import com.artivisi.accountingfinance.entity.PayrollLiability;
import com.artivisi.accountingfinance.entity.PayrollRun;
import com.artivisi.accountingfinance.repository.ChartOfAccountRepository;
import com.artivisi.accountingfinance.repository.TransactionRepository;
import com.artivisi.accountingfinance.security.Permission;
import com.artivisi.accountingfinance.service.BankReconciliationService;
import com.artivisi.accountingfinance.service.PayrollPaymentService;
import com.artivisi.accountingfinance.service.PayrollPaymentService.PaymentResult;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.security.Principal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Payments of posted payroll runs (#63): from the run page, by reclassifying salary booked outside payroll,
 * and from an unmatched bank statement line.
 */
@Controller
@RequestMapping("/payroll")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('" + Permission.PAYROLL_POST + "')")
public class PayrollPaymentController {

    private static final String ATTR_SUCCESS = "successMessage";
    private static final String ATTR_ERROR = "errorMessage";
    private static final String ATTR_CURRENT_PAGE = "currentPage";

    private final PayrollPaymentService payrollPaymentService;
    private final BankReconciliationService bankReconciliationService;
    private final ChartOfAccountRepository chartOfAccountRepository;
    private final TransactionRepository transactionRepository;

    @PostMapping("/{id}/payments")
    public String pay(@PathVariable UUID id,
                      @RequestParam PayrollLiability liability,
                      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate paymentDate,
                      @RequestParam String bankAccountCode,
                      @RequestParam BigDecimal amount,
                      @RequestParam BigDecimal feeAmount,
                      @RequestParam(required = false) String feeAccountCode,
                      @RequestParam(required = false) String notes,
                      @RequestParam(required = false) Boolean autoPost,
                      Principal principal,
                      RedirectAttributes redirectAttributes) {
        try {
            PaymentResult result = payrollPaymentService.pay(id, new PayrollPaymentService.PaymentInput(
                    liability, paymentDate, bankAccountCode, amount, feeAmount, blankToNull(feeAccountCode),
                    blankToNull(notes), Boolean.TRUE.equals(autoPost)), principal.getName());
            redirectAttributes.addFlashAttribute(ATTR_SUCCESS, message(result));
        } catch (IllegalArgumentException | IllegalStateException | EntityNotFoundException e) {
            redirectAttributes.addFlashAttribute(ATTR_ERROR, e.getMessage());
        }
        return paymentsSection(id);
    }

    @PostMapping("/{id}/payments/{paymentId}/delete")
    public String delete(@PathVariable UUID id, @PathVariable UUID paymentId, RedirectAttributes redirectAttributes) {
        try {
            payrollPaymentService.deletePending(id, paymentId);
            redirectAttributes.addFlashAttribute(ATTR_SUCCESS, "Pembayaran yang belum diposting dihapus");
        } catch (IllegalArgumentException | IllegalStateException | EntityNotFoundException e) {
            redirectAttributes.addFlashAttribute(ATTR_ERROR, e.getMessage());
        }
        return paymentsSection(id);
    }

    // ==================== Reclassify ====================

    @GetMapping("/payments/reclassify")
    public String reclassifyForm(@RequestParam UUID transactionId, Model model) {
        model.addAttribute("source", transactionRepository.findById(transactionId)
                .orElseThrow(() -> new EntityNotFoundException("Transaksi tidak ditemukan: " + transactionId)));
        model.addAttribute("expenseAccounts", payrollPaymentService.reclassifiableAccounts(transactionId));
        model.addAttribute("earlier", payrollPaymentService.reclassificationsOf(transactionId));
        addRunChoices(model);
        return "payroll/payment-reclassify";
    }

    @PostMapping("/payments/reclassify")
    public String reclassify(@RequestParam UUID transactionId,
                             @RequestParam UUID runId,
                             @RequestParam PayrollLiability liability,
                             @RequestParam BigDecimal amount,
                             @RequestParam(required = false) String expenseAccountCode,
                             @RequestParam(required = false) String notes,
                             @RequestParam(required = false) Boolean autoPost,
                             Principal principal,
                             RedirectAttributes redirectAttributes) {
        try {
            PaymentResult result = payrollPaymentService.reclassify(runId, new PayrollPaymentService.ReclassifyInput(
                    transactionId, liability, amount, blankToNull(expenseAccountCode), blankToNull(notes),
                    Boolean.TRUE.equals(autoPost)), principal.getName());
            redirectAttributes.addFlashAttribute(ATTR_SUCCESS, message(result));
            return paymentsSection(runId);
        } catch (IllegalArgumentException | IllegalStateException | EntityNotFoundException e) {
            redirectAttributes.addFlashAttribute(ATTR_ERROR, e.getMessage());
            return "redirect:/payroll/payments/reclassify?transactionId=" + transactionId;
        }
    }

    // ==================== Bank statement line ====================

    @GetMapping("/payments/from-bank-line")
    @PreAuthorize("hasAuthority('" + Permission.PAYROLL_POST + "') and hasAuthority('"
            + Permission.BANK_RECONCILIATION_MATCH + "')")
    public String bankLineForm(@RequestParam UUID reconciliationId, @RequestParam UUID itemId, Model model) {
        BankStatementItem item = bankReconciliationService.findUnmatchedItem(reconciliationId, itemId);
        model.addAttribute("item", item);
        model.addAttribute("reconciliationId", reconciliationId);
        model.addAttribute("feeAccounts", chartOfAccountRepository.findExpenseAccounts());
        addRunChoices(model);
        return "payroll/payment-bank-line";
    }

    @PostMapping("/payments/from-bank-line")
    @PreAuthorize("hasAuthority('" + Permission.PAYROLL_POST + "') and hasAuthority('"
            + Permission.BANK_RECONCILIATION_MATCH + "')")
    public String fromBankLine(@RequestParam UUID reconciliationId,
                               @RequestParam UUID itemId,
                               @RequestParam UUID runId,
                               @RequestParam PayrollLiability liability,
                               @RequestParam BigDecimal feeAmount,
                               @RequestParam(required = false) String feeAccountCode,
                               @RequestParam(required = false) String notes,
                               @RequestParam(required = false) Boolean autoPost,
                               Principal principal,
                               RedirectAttributes redirectAttributes) {
        try {
            PaymentResult result = payrollPaymentService.payFromBankLine(runId, new PayrollPaymentService.BankLineInput(
                    reconciliationId, itemId, liability, feeAmount, blankToNull(feeAccountCode), blankToNull(notes),
                    Boolean.TRUE.equals(autoPost)), principal.getName());
            redirectAttributes.addFlashAttribute(ATTR_SUCCESS, message(result));
            return "redirect:/bank-reconciliation/reconciliations/" + reconciliationId;
        } catch (IllegalArgumentException | IllegalStateException | EntityNotFoundException e) {
            redirectAttributes.addFlashAttribute(ATTR_ERROR, e.getMessage());
            return "redirect:/payroll/payments/from-bank-line?reconciliationId=" + reconciliationId + "&itemId=" + itemId;
        }
    }

    // ==================== Helpers ====================

    private void addRunChoices(Model model) {
        List<PayrollRun> runs = payrollPaymentService.postedRuns();
        model.addAttribute("runPayments", runs.stream().map(payrollPaymentService::summarize).toList());
        model.addAttribute("liabilities", PayrollLiability.values());
        model.addAttribute(ATTR_CURRENT_PAGE, "payroll");
    }

    private static String message(PaymentResult result) {
        var payment = result.payment();
        String state = switch (payment.getTransaction().getStatus()) {
            case POSTED -> "diposting";
            case DRAFT -> "dibuat sebagai draft; posting transaksinya agar terhitung dibayar";
            case VOID -> "dibatalkan";
        };
        return (result.created() ? "Pembayaran " : "Mutasi ini sudah tercatat sebagai pembayaran ")
                + payment.getLiability().getLabel() + " payroll " + payment.getPayrollRun().getPayrollPeriod()
                + " " + state;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String paymentsSection(UUID runId) {
        return "redirect:/payroll/" + runId + "#payments-section";
    }
}
