package com.artivisi.accountingfinance.controller;

import com.artivisi.accountingfinance.enums.FiscalAdjustmentCategory;
import com.artivisi.accountingfinance.enums.FiscalAdjustmentDirection;
import com.artivisi.accountingfinance.security.Permission;
import com.artivisi.accountingfinance.service.FiscalAdjustmentLinkService;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.UUID;

/**
 * Koreksi fiskal flag on the transaction detail page (issue #66). The flag feeds the fiscal
 * reconciliation, so writes require the fiscal period permission.
 */
@Controller
@RequestMapping("/transactions/{transactionId}/fiscal-flags")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('" + Permission.FISCAL_PERIOD_MANAGE + "')")
public class TransactionFiscalFlagController {

    private static final String ATTR_SUCCESS = "successMessage";
    private static final String ATTR_ERROR = "fiscalFlagError";

    private final FiscalAdjustmentLinkService fiscalAdjustmentLinkService;

    @PostMapping
    public String set(@PathVariable UUID transactionId,
                      @RequestParam String accountCode,
                      @RequestParam FiscalAdjustmentCategory adjustmentCategory,
                      @RequestParam FiscalAdjustmentDirection adjustmentDirection,
                      @RequestParam String pasal,
                      @RequestParam(required = false) String notes,
                      RedirectAttributes redirectAttributes) {
        try {
            fiscalAdjustmentLinkService.setFlag(transactionId, new FiscalAdjustmentLinkService.FlagInput(
                    accountCode, adjustmentCategory, adjustmentDirection, pasal, notes));
            redirectAttributes.addFlashAttribute(ATTR_SUCCESS, "Transaksi ditandai koreksi fiskal pada akun " + accountCode);
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirectAttributes.addFlashAttribute(ATTR_ERROR, e.getMessage());
        }
        return redirect(transactionId);
    }

    @PostMapping("/delete")
    public String delete(@PathVariable UUID transactionId,
                         @RequestParam String accountCode,
                         RedirectAttributes redirectAttributes) {
        try {
            fiscalAdjustmentLinkService.deleteFlag(transactionId, accountCode);
            redirectAttributes.addFlashAttribute(ATTR_SUCCESS, "Tanda koreksi fiskal pada akun " + accountCode + " dihapus");
        } catch (IllegalArgumentException | EntityNotFoundException e) {
            redirectAttributes.addFlashAttribute(ATTR_ERROR, e.getMessage());
        }
        return redirect(transactionId);
    }

    private String redirect(UUID transactionId) {
        return "redirect:/transactions/" + transactionId;
    }
}
