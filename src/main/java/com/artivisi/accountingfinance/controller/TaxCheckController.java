package com.artivisi.accountingfinance.controller;

import com.artivisi.accountingfinance.enums.TaxReferenceType;
import com.artivisi.accountingfinance.security.Permission;
import com.artivisi.accountingfinance.service.TaxFilingCheckService;
import com.artivisi.accountingfinance.service.TaxFilingCheckService.LineCode;
import com.artivisi.accountingfinance.service.TaxReferenceService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import static com.artivisi.accountingfinance.controller.ViewConstants.ATTR_CURRENT_PAGE;
import static com.artivisi.accountingfinance.controller.ViewConstants.PAGE_TAX_CHECK;

/** Monthly tax check (issue #67): ledger against SPT Masa figures and Coretax data, per masa. */
@Controller
@RequestMapping("/reports/tax-check")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('" + Permission.TAX_REPORT_VIEW + "')")
public class TaxCheckController {

    private final TaxFilingCheckService taxFilingCheckService;
    private final TaxReferenceService taxReferenceService;

    @GetMapping
    public String show(@RequestParam(required = false) String period, Model model) {
        model.addAttribute(ATTR_CURRENT_PAGE, PAGE_TAX_CHECK);
        model.addAttribute("tolerance", taxFilingCheckService.tolerance());
        model.addAttribute("period", period);
        if (period != null && !period.isBlank()) {
            YearMonth masa = parse(period);
            model.addAttribute("check", taxFilingCheckService.check(masa));
            Map<TaxReferenceType, Object> imports = new LinkedHashMap<>();
            Arrays.stream(TaxReferenceType.values()).forEach(type ->
                    imports.put(type, taxReferenceService.find(type, masa).orElse(null)));
            model.addAttribute("imports", imports);
        }
        return "reports/tax-check";
    }

    @PostMapping("/explanation")
    @PreAuthorize("hasAuthority('" + Permission.TAX_CALENDAR_MANAGE + "')")
    public String explain(@RequestParam String period, @RequestParam LineCode line,
                          @RequestParam(required = false) String explanation, Authentication authentication,
                          RedirectAttributes redirectAttributes) {
        YearMonth masa = parse(period);
        boolean removed = taxFilingCheckService.explain(masa, line, explanation, authentication.getName()) == null;
        redirectAttributes.addFlashAttribute("successMessage",
                (removed ? "Penjelasan dihapus: " : "Penjelasan disimpan: ") + line.getLabel());
        return "redirect:/reports/tax-check?period=" + masa + "#line-" + line.name();
    }

    private static YearMonth parse(String period) {
        try {
            return YearMonth.parse(period);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Masa harus YYYY-MM: " + period, e);
        }
    }
}
