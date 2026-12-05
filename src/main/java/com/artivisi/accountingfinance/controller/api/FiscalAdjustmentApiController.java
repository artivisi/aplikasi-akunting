package com.artivisi.accountingfinance.controller.api;

import com.artivisi.accountingfinance.security.LogSanitizer;
import com.artivisi.accountingfinance.entity.FiscalAdjustmentTransaction;
import com.artivisi.accountingfinance.entity.Transaction;
import com.artivisi.accountingfinance.entity.TransactionFiscalFlag;
import com.artivisi.accountingfinance.enums.TransactionStatus;
import com.artivisi.accountingfinance.service.FiscalAdjustmentLinkService;
import com.artivisi.accountingfinance.entity.FiscalAdjustment;
import com.artivisi.accountingfinance.entity.FiscalLossCarryforward;
import com.artivisi.accountingfinance.enums.FiscalAdjustmentCategory;
import com.artivisi.accountingfinance.enums.FiscalAdjustmentDirection;
import com.artivisi.accountingfinance.enums.FiscalAdjustmentSource;
import com.artivisi.accountingfinance.enums.FiscalAdjustmentStatus;
import com.artivisi.accountingfinance.service.FiscalAdjustmentDraftService;
import com.artivisi.accountingfinance.service.SptTahunanExportService;
import com.artivisi.accountingfinance.service.SptTahunanExportService.LossCarryforwardReport;
import com.artivisi.accountingfinance.service.TaxReportDetailService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/fiscal-adjustments")
@Tag(name = "Fiscal Adjustments", description = "CRUD for fiscal adjustment entries (koreksi fiskal)")
@PreAuthorize("hasAuthority('SCOPE_tax-export:read')")
@RequiredArgsConstructor
@Slf4j
public class FiscalAdjustmentApiController {

    private final TaxReportDetailService taxReportDetailService;
    private final SptTahunanExportService sptTahunanExportService;
    private final FiscalAdjustmentDraftService fiscalAdjustmentDraftService;
    private final FiscalAdjustmentLinkService fiscalAdjustmentLinkService;

    @GetMapping
    @Operation(summary = "List fiscal adjustments by year, drafts and confirmed; filter with status",
            description = "Each adjustment carries its linked source transactions and reviewRequired/reviewReason, "
                    + "set when a linked transaction was voided.")
    @ApiResponse(responseCode = "200", description = "List of adjustments")
    public ResponseEntity<List<FiscalAdjustmentResponse>> list(
            @RequestParam int year,
            @RequestParam(required = false) FiscalAdjustmentStatus status) {
        List<FiscalAdjustmentResponse> responses = taxReportDetailService
                .findAdjustmentsByYear(year)
                .stream()
                .filter(a -> status == null || a.getStatus() == status)
                .map(FiscalAdjustmentResponse::from)
                .toList();
        return ResponseEntity.ok(responses);
    }

    @PostMapping("/generate")
    @PreAuthorize("hasAuthority('SCOPE_tax-export:write')")
    @Operation(summary = "Generate DRAFT adjustments from account fiscal treatment and flagged transactions; replaces generated drafts of the year",
            description = "Account drafts: NON_DEDUCTIBLE and CONDITIONAL account balances minus confirmed adjustments. "
                    + "Transaction drafts: transactions flagged on other accounts, grouped by account, pasal, category and "
                    + "direction, linked to the transactions; a transaction already linked to a confirmed adjustment is skipped. "
                    + "Flags on NON_DEDUCTIBLE/CONDITIONAL accounts are not drafted twice and are listed in flagsCoveredByAccount.")
    @ApiResponse(responseCode = "200", description = "Drafts, unclassified accounts with a balance, NATURA-tagged transactions without a recipient, flags covered by the account draft")
    public ResponseEntity<GenerationResponse> generate(@RequestParam int year) {
        log.info("API: Generate fiscal adjustment drafts - year={}", year);
        return ResponseEntity.ok(GenerationResponse.from(fiscalAdjustmentDraftService.generate(year)));
    }

    @PostMapping("/{id}/confirm")
    @PreAuthorize("hasAuthority('SCOPE_tax-export:write')")
    @Operation(summary = "Confirm a DRAFT adjustment so it enters the fiscal reconciliation; edit it first with PUT")
    @ApiResponse(responseCode = "200", description = "Adjustment confirmed")
    @ApiResponse(responseCode = "404", description = "Adjustment not found")
    @ApiResponse(responseCode = "409", description = "Adjustment is already confirmed")
    public ResponseEntity<FiscalAdjustmentResponse> confirm(@PathVariable UUID id) {
        log.info("API: Confirm fiscal adjustment - id={}", id);
        return ResponseEntity.ok(FiscalAdjustmentResponse.from(fiscalAdjustmentDraftService.confirm(id, null)));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('SCOPE_tax-export:write')")
    @Operation(summary = "Create a fiscal adjustment",
            description = "Optional links[{transactionId, amount}] to POSTED source transactions; "
                    + "with links, amount must equal the sum of the link amounts.")
    @ApiResponse(responseCode = "201", description = "Adjustment created")
    @ApiResponse(responseCode = "400", description = "Validation failed, link to a non-POSTED transaction, or amount differs from the links")
    public ResponseEntity<FiscalAdjustmentResponse> create(
            @Valid @RequestBody FiscalAdjustmentRequest request) {
        log.info("API: Create fiscal adjustment - year={}, description={}", request.year(), request.description());

        FiscalAdjustment entity = toEntity(request);
        FiscalAdjustment saved = fiscalAdjustmentLinkService.save(entity, toLinks(request.links()));

        log.info("API: Fiscal adjustment created - id={}", saved.getId());
        return ResponseEntity.status(HttpStatus.CREATED).body(FiscalAdjustmentResponse.from(saved));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('SCOPE_tax-export:write')")
    @Operation(summary = "Update a fiscal adjustment",
            description = "Full replace of the fields. links omitted (null) keeps the stored links; [] removes them. "
                    + "Saving clears reviewRequired.")
    @ApiResponse(responseCode = "200", description = "Adjustment updated")
    @ApiResponse(responseCode = "400", description = "Validation failed, link to a non-POSTED transaction, or amount differs from the links")
    @ApiResponse(responseCode = "404", description = "Adjustment not found")
    public ResponseEntity<FiscalAdjustmentResponse> update(
            @PathVariable UUID id,
            @Valid @RequestBody FiscalAdjustmentRequest request) {
        log.info("API: Update fiscal adjustment - id={}", id);

        FiscalAdjustment existing = taxReportDetailService.findAdjustmentById(id);
        if (existing == null) {
            return ResponseEntity.notFound().build();
        }

        existing.setYear(request.year());
        existing.setDescription(request.description());
        existing.setAdjustmentCategory(request.adjustmentCategory());
        existing.setAdjustmentDirection(request.adjustmentDirection());
        existing.setAmount(request.amount());
        existing.setAccountCode(request.accountCode());
        existing.setPasal(request.pasal());
        existing.setNotes(request.notes());

        FiscalAdjustment saved = fiscalAdjustmentLinkService.save(existing, toLinks(request.links()));

        log.info("API: Fiscal adjustment updated - id={}", saved.getId());
        return ResponseEntity.ok(FiscalAdjustmentResponse.from(saved));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('SCOPE_tax-export:write')")
    @Operation(summary = "Delete a fiscal adjustment")
    @ApiResponse(responseCode = "204", description = "Adjustment deleted")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        log.info("API: Delete fiscal adjustment - id={}", id);

        taxReportDetailService.deleteAdjustment(id);

        log.info("API: Fiscal adjustment deleted - id={}", id);
        return ResponseEntity.noContent().build();
    }

    // ==================== TRANSACTION FLAGS ====================

    @GetMapping("/transaction-flags")
    @Operation(summary = "List transactions flagged as koreksi fiskal in a year, with the amount on the flagged account")
    @ApiResponse(responseCode = "200", description = "Flagged transactions")
    public ResponseEntity<List<TransactionFlagResponse>> listFlags(@RequestParam int year) {
        return ResponseEntity.ok(fiscalAdjustmentLinkService.flagsInYear(year).stream()
                .map(TransactionFlagResponse::from).toList());
    }

    @PutMapping("/transaction-flags/{transactionId}")
    @PreAuthorize("hasAuthority('SCOPE_tax-export:write')")
    @Operation(summary = "Flag a POSTED transaction's amount on one account as koreksi fiskal",
            description = "Creates or replaces the flag for (transaction, accountCode). The account must not be NON_DEDUCTIBLE "
                    + "or CONDITIONAL (its balance is already corrected per account), and the transaction must have journal "
                    + "lines on it. POST /generate drafts the flags.")
    @ApiResponse(responseCode = "200", description = "Flag stored")
    @ApiResponse(responseCode = "400", description = "Missing field, unknown account, account already non-deductible, or no journal line on the account")
    @ApiResponse(responseCode = "404", description = "Transaction not found")
    @ApiResponse(responseCode = "409", description = "Transaction is not POSTED")
    public ResponseEntity<TransactionFlagResponse> setFlag(@PathVariable UUID transactionId,
                                                           @Valid @RequestBody TransactionFlagRequest request) {
        log.info("API: Flag transaction for fiscal adjustment - transactionId={}, account={}", transactionId, request.accountCode());
        return ResponseEntity.ok(TransactionFlagResponse.from(fiscalAdjustmentLinkService.setFlag(transactionId,
                new FiscalAdjustmentLinkService.FlagInput(request.accountCode(), request.adjustmentCategory(),
                        request.adjustmentDirection(), request.pasal(), request.notes()))));
    }

    @DeleteMapping("/transaction-flags/{transactionId}")
    @PreAuthorize("hasAuthority('SCOPE_tax-export:write')")
    @Operation(summary = "Remove the koreksi fiskal flag of a transaction on an account")
    @ApiResponse(responseCode = "204", description = "Flag removed")
    @ApiResponse(responseCode = "404", description = "No flag for this transaction and account")
    public ResponseEntity<Void> deleteFlag(@PathVariable UUID transactionId, @RequestParam String accountCode) {
        log.info("API: Remove fiscal flag - transactionId={}, account={}", transactionId, LogSanitizer.sanitize(accountCode));
        fiscalAdjustmentLinkService.deleteFlag(transactionId, accountCode);
        return ResponseEntity.noContent().build();
    }

    // ==================== LOSS CARRYFORWARD ====================

    @GetMapping("/loss-carryforward")
    @Operation(summary = "List fiscal loss carryforwards with active balances for a year")
    @ApiResponse(responseCode = "200", description = "Loss carryforward report")
    public ResponseEntity<LossCarryforwardReport> getLossCarryforward(@RequestParam int year) {
        return ResponseEntity.ok(sptTahunanExportService.generateLossCarryforward(year));
    }

    @PostMapping("/loss-carryforward")
    @PreAuthorize("hasAuthority('SCOPE_tax-export:write')")
    @Operation(summary = "Create a fiscal loss carryforward entry")
    @ApiResponse(responseCode = "201", description = "Loss carryforward created")
    public ResponseEntity<LossCarryforwardResponse> createLossCarryforward(
            @Valid @RequestBody LossCarryforwardRequest request) {
        log.info("API: Create loss carryforward - originYear={}, amount={}", request.originYear(), request.originalAmount());

        FiscalLossCarryforward entity = new FiscalLossCarryforward();
        entity.setOriginYear(request.originYear());
        entity.setOriginalAmount(request.originalAmount());
        entity.setNotes(request.notes());

        FiscalLossCarryforward saved = sptTahunanExportService.saveLossCarryforward(entity);

        log.info("API: Loss carryforward created - id={}", saved.getId());
        return ResponseEntity.status(HttpStatus.CREATED).body(LossCarryforwardResponse.from(saved));
    }

    @DeleteMapping("/loss-carryforward/{id}")
    @PreAuthorize("hasAuthority('SCOPE_tax-export:write')")
    @Operation(summary = "Delete a fiscal loss carryforward entry")
    @ApiResponse(responseCode = "204", description = "Loss carryforward deleted")
    public ResponseEntity<Void> deleteLossCarryforward(@PathVariable UUID id) {
        log.info("API: Delete loss carryforward - id={}", id);
        sptTahunanExportService.deleteLossCarryforward(id);
        log.info("API: Loss carryforward deleted - id={}", id);
        return ResponseEntity.noContent().build();
    }

    // ==================== HELPERS ====================

    private FiscalAdjustment toEntity(FiscalAdjustmentRequest request) {
        FiscalAdjustment entity = new FiscalAdjustment();
        entity.setYear(request.year());
        entity.setDescription(request.description());
        entity.setAdjustmentCategory(request.adjustmentCategory());
        entity.setAdjustmentDirection(request.adjustmentDirection());
        entity.setAmount(request.amount());
        entity.setAccountCode(request.accountCode());
        entity.setPasal(request.pasal());
        entity.setNotes(request.notes());
        return entity;
    }

    private static List<FiscalAdjustmentLinkService.LinkInput> toLinks(List<LinkRequest> links) {
        return links == null ? null : links.stream()
                .map(l -> new FiscalAdjustmentLinkService.LinkInput(l.transactionId(), l.amount())).toList();
    }

    public record LinkRequest(
            @NotNull(message = "transactionId wajib diisi") UUID transactionId,
            @NotNull(message = "Jumlah tautan wajib diisi") @Positive(message = "Jumlah tautan harus positif") BigDecimal amount
    ) {}

    public record TransactionFlagRequest(
            @NotBlank(message = "Kode akun wajib diisi") String accountCode,
            @NotNull(message = "Kategori koreksi wajib diisi") FiscalAdjustmentCategory adjustmentCategory,
            @NotNull(message = "Arah koreksi wajib diisi") FiscalAdjustmentDirection adjustmentDirection,
            @NotBlank(message = "Pasal wajib diisi") String pasal,
            String notes
    ) {}

    public record TransactionFlagResponse(
            UUID transactionId,
            String transactionNumber,
            LocalDate transactionDate,
            String transactionDescription,
            TransactionStatus transactionStatus,
            String accountCode,
            String accountName,
            BigDecimal amount,
            FiscalAdjustmentCategory adjustmentCategory,
            FiscalAdjustmentDirection adjustmentDirection,
            String pasal,
            String notes
    ) {
        static TransactionFlagResponse from(TransactionFiscalFlag flag) {
            Transaction t = flag.getTransaction();
            return new TransactionFlagResponse(t.getId(), t.getTransactionNumber(), t.getTransactionDate(),
                    t.getDescription(), t.getStatus(), flag.getAccount().getAccountCode(), flag.getAccount().getAccountName(),
                    FiscalAdjustmentLinkService.amountOn(t, flag.getAccount()), flag.getAdjustmentCategory(),
                    flag.getAdjustmentDirection(), flag.getPasal(), flag.getNotes());
        }
    }

    public record LinkResponse(
            UUID transactionId,
            String transactionNumber,
            @Schema(description = "Journal numbers of the transaction without the line suffix, e.g. JE-2026-1315")
            List<String> journalNumbers,
            LocalDate transactionDate,
            String description,
            BigDecimal amount,
            TransactionStatus status
    ) {
        static LinkResponse from(FiscalAdjustmentTransaction link) {
            Transaction t = link.getTransaction();
            return new LinkResponse(t.getId(), t.getTransactionNumber(), t.journalNumbers(), t.getTransactionDate(),
                    t.getDescription(), link.getAmount(), t.getStatus());
        }
    }

    public record FiscalAdjustmentRequest(
            @NotNull(message = "Tahun wajib diisi")
            Integer year,

            @NotBlank(message = "Deskripsi wajib diisi")
            String description,

            @NotNull(message = "Kategori koreksi wajib diisi")
            FiscalAdjustmentCategory adjustmentCategory,

            @NotNull(message = "Arah koreksi wajib diisi")
            FiscalAdjustmentDirection adjustmentDirection,

            @NotNull(message = "Jumlah wajib diisi")
            @Positive(message = "Jumlah harus positif")
            BigDecimal amount,

            String accountCode,
            String pasal,
            String notes,

            /** Source transactions. Omitted keeps stored links on update; [] removes them. */
            List<@Valid LinkRequest> links
    ) {}

    public record LossCarryforwardRequest(
            @NotNull(message = "Tahun asal rugi wajib diisi")
            Integer originYear,

            @NotNull(message = "Jumlah rugi wajib diisi")
            @Positive(message = "Jumlah rugi harus positif")
            BigDecimal originalAmount,

            String notes
    ) {}

    public record LossCarryforwardResponse(
            UUID id,
            int originYear,
            BigDecimal originalAmount,
            BigDecimal usedAmount,
            BigDecimal remainingAmount,
            int expiryYear,
            String notes
    ) {
        public static LossCarryforwardResponse from(FiscalLossCarryforward entity) {
            return new LossCarryforwardResponse(
                    entity.getId(),
                    entity.getOriginYear(),
                    entity.getOriginalAmount(),
                    entity.getUsedAmount(),
                    entity.getRemainingAmount(),
                    entity.getExpiryYear(),
                    entity.getNotes()
            );
        }
    }

    public record FiscalAdjustmentResponse(
            UUID id,
            int year,
            String description,
            FiscalAdjustmentCategory adjustmentCategory,
            FiscalAdjustmentDirection adjustmentDirection,
            BigDecimal amount,
            String accountCode,
            String pasal,
            String notes,
            FiscalAdjustmentStatus status,
            FiscalAdjustmentSource source,
            boolean reviewRequired,
            String reviewReason,
            List<LinkResponse> links
    ) {
        public static FiscalAdjustmentResponse from(FiscalAdjustment entity) {
            return new FiscalAdjustmentResponse(
                    entity.getId(),
                    entity.getYear(),
                    entity.getDescription(),
                    entity.getAdjustmentCategory(),
                    entity.getAdjustmentDirection(),
                    entity.getAmount(),
                    entity.getAccountCode(),
                    entity.getPasal(),
                    entity.getNotes(),
                    entity.getStatus(),
                    entity.getSource(),
                    entity.isReviewRequired(),
                    entity.getReviewReason(),
                    entity.getLinks().stream().map(LinkResponse::from).toList()
            );
        }
    }

    public record GenerationResponse(
            int year,
            List<FiscalAdjustmentResponse> drafts,
            List<String> unclassifiedAccounts,
            List<String> taggedTransactionsWithoutRecipient,
            List<String> flagsCoveredByAccount
    ) {
        static GenerationResponse from(FiscalAdjustmentDraftService.GenerationResult result) {
            return new GenerationResponse(
                    result.year(),
                    result.drafts().stream().map(FiscalAdjustmentResponse::from).toList(),
                    result.unclassifiedAccounts(),
                    result.taggedTransactionsWithoutRecipient(),
                    result.flagsCoveredByAccount()
            );
        }
    }
}
