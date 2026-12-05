package com.artivisi.accountingfinance.service;

import com.artivisi.accountingfinance.entity.ArchiveDocument;
import com.artivisi.accountingfinance.entity.Invoice;
import com.artivisi.accountingfinance.entity.JournalEntry;
import com.artivisi.accountingfinance.entity.TaxFiling;
import com.artivisi.accountingfinance.entity.Transaction;
import com.artivisi.accountingfinance.repository.BankStatementItemRepository;
import com.artivisi.accountingfinance.repository.InvoiceRepository;
import com.artivisi.accountingfinance.repository.TaxDocumentRepository;
import com.artivisi.accountingfinance.repository.TaxFilingRepository;
import com.artivisi.accountingfinance.repository.TaxInquiryDisclosureRepository;
import com.artivisi.accountingfinance.repository.TaxTransactionDetailRepository;
import com.artivisi.accountingfinance.repository.TransactionRepository;
import com.artivisi.accountingfinance.service.EvidenceQueryService.ContractSummary;
import com.artivisi.accountingfinance.service.EvidenceQueryService.TransactionEvidence;
import com.artivisi.accountingfinance.service.SalesTaxChainService.InvoiceChain;
import com.artivisi.accountingfinance.service.TaxAuditWorkspaceService.FilingView;
import com.artivisi.accountingfinance.service.TaxAuditWorkspaceService.LedgerView;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Tax audit workspace drill-down from one ledger line (issue #51): its invoice, faktur, bupot, contract, evidence,
 * bank line, tax filing, inquiry cases and archive documents. Read-only.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TaxAuditLedgerService {

    private final TransactionRepository transactionRepository;
    private final EvidenceQueryService evidenceQueryService;
    private final InvoiceRepository invoiceRepository;
    private final SalesTaxChainService salesTaxChainService;
    private final TaxFilingService taxFilingService;
    private final TaxFilingRepository taxFilingRepository;
    private final DocumentArchiveService documentArchiveService;
    private final TaxTransactionDetailRepository taxDetailRepository;
    private final BankStatementItemRepository statementItemRepository;
    private final TaxInquiryService taxInquiryService;
    private final TaxInquiryDisclosureRepository disclosureRepository;
    private final TaxDocumentRepository taxDocumentRepository;

    public LedgerView ledger(UUID transactionId, UUID selectedLineId) {
        Transaction t = transactionRepository.findByIdWithJournalEntries(transactionId)
                .orElseThrow(() -> new EntityNotFoundException("Transaksi tidak ditemukan: " + transactionId));
        List<JournalEntry> lines = t.getJournalEntries().stream()
                .sorted(java.util.Comparator.comparing(JournalEntry::getLineOrder)).toList();
        if (selectedLineId != null && lines.stream().noneMatch(j -> j.getId().equals(selectedLineId))) {
            throw new IllegalArgumentException("Baris jurnal " + selectedLineId + " bukan milik transaksi ini");
        }
        TransactionEvidence evidence = evidenceQueryService.evidenceFor(transactionId);

        Map<UUID, Invoice> invoices = new LinkedHashMap<>();
        invoiceRepository.findByTransactionIdsWithContract(List.of(transactionId)).forEach(i -> invoices.put(i.getId(), i));
        if ("INVOICE".equals(t.getSourceDocumentType()) && t.getSourceDocumentId() != null) {
            invoiceRepository.findByIdsWithContract(List.of(t.getSourceDocumentId())).forEach(i -> invoices.putIfAbsent(i.getId(), i));
        }
        List<InvoiceChain> chains = invoices.keySet().stream().map(salesTaxChainService::getChain).toList();

        Map<UUID, ContractSummary> contracts = new LinkedHashMap<>();
        if (t.getContract() != null) {
            contracts.put(t.getContract().getId(), EvidenceQueryService.toSummary(t.getContract()));
        }
        invoices.values().stream().filter(i -> i.getContract() != null)
                .forEach(i -> contracts.putIfAbsent(i.getContract().getId(), EvidenceQueryService.toSummary(i.getContract())));

        Map<UUID, TaxFiling> filings = new LinkedHashMap<>();
        taxFilingService.findOverlapping(t.getTransactionDate(), t.getTransactionDate()).forEach(f -> filings.put(f.getId(), f));
        taxFilingRepository.findByPaymentTransactionId(transactionId).forEach(f -> filings.putIfAbsent(f.getId(), f));

        List<ArchiveDocument> archive = documentArchiveService.forTransaction(transactionId);
        List<UUID> documentIds = new ArrayList<>();
        evidence.files().forEach(f -> documentIds.add(f.documentId()));
        evidence.evidence().stream().filter(e -> e.documentId() != null).forEach(e -> documentIds.add(e.documentId()));
        archive.forEach(a -> documentIds.add(a.getDocument().getId()));

        return new LedgerView(t, lines, selectedLineId, evidence, chains,
                taxDetailRepository.findAllByTransactionIdOrderByTaxTypeAsc(transactionId), List.copyOf(contracts.values()),
                statementItemRepository.findMatchedToTransactions(List.of(transactionId)),
                filings(List.copyOf(filings.values())),
                taxInquiryService.findByTaxFilings(List.copyOf(filings.keySet())), archive,
                documentIds.isEmpty() ? List.of() : disclosureRepository.findByDocumentIds(documentIds));
    }

    /** Filings with their documents (BPE, STP, SP2DK...). */
    List<FilingView> filings(List<TaxFiling> filings) {
        return filings.stream().map(f -> new FilingView(f, taxDocumentRepository.findByFilingId(f.getId()))).toList();
    }
}
