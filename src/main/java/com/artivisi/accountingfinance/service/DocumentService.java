package com.artivisi.accountingfinance.service;

import com.artivisi.accountingfinance.entity.Document;
import com.artivisi.accountingfinance.entity.Invoice;
import com.artivisi.accountingfinance.entity.JournalEntry;
import com.artivisi.accountingfinance.entity.Transaction;
import com.artivisi.accountingfinance.enums.EvidenceType;
import com.artivisi.accountingfinance.repository.BankStatementArchiveRepository;
import com.artivisi.accountingfinance.repository.ContractRepository;
import com.artivisi.accountingfinance.repository.DocumentRepository;
import com.artivisi.accountingfinance.repository.InvoiceRepository;
import com.artivisi.accountingfinance.repository.JournalEntryRepository;
import com.artivisi.accountingfinance.repository.TaxDocumentRepository;
import com.artivisi.accountingfinance.repository.TransactionRepository;
import com.artivisi.accountingfinance.security.LogSanitizer;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class DocumentService {

    private final DocumentRepository documentRepository;
    private final DocumentStorageService storageService;
    private final TransactionRepository transactionRepository;
    private final JournalEntryRepository journalEntryRepository;
    private final InvoiceRepository invoiceRepository;
    private final TaxDocumentRepository taxDocumentRepository;
    private final BankStatementArchiveRepository statementArchiveRepository;
    private final ContractRepository contractRepository;

    public Document findById(UUID id) {
        return documentRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Document not found with id: " + id));
    }

    public List<Document> findByTransactionId(UUID transactionId) {
        return documentRepository.findByTransactionIdOrderByCreatedAtDesc(transactionId);
    }

    public List<Document> findByJournalEntryId(UUID journalEntryId) {
        return documentRepository.findByJournalEntryIdOrderByCreatedAtDesc(journalEntryId);
    }

    public List<Document> findByInvoiceId(UUID invoiceId) {
        return documentRepository.findByInvoiceIdOrderByCreatedAtDesc(invoiceId);
    }

    public long countByTransactionId(UUID transactionId) {
        return documentRepository.countByTransactionId(transactionId);
    }

    @Transactional(rollbackFor = IOException.class)
    public Document uploadForTransaction(UUID transactionId, MultipartFile file, String uploadedBy) throws IOException {
        return storeForTransaction(transactionId, file, uploadedBy, null);
    }

    /** evidenceType null leaves the file unclassified: it then satisfies no evidence requirement. */
    @Transactional(rollbackFor = IOException.class)
    public Document uploadForTransaction(UUID transactionId, MultipartFile file, String uploadedBy,
                                         EvidenceType evidenceType) throws IOException {
        return storeForTransaction(transactionId, file, uploadedBy, evidenceType);
    }

    private Document storeForTransaction(UUID transactionId, MultipartFile file, String uploadedBy,
                                         EvidenceType evidenceType) throws IOException {
        Transaction transaction = transactionRepository.findById(transactionId)
                .orElseThrow(() -> new EntityNotFoundException("Transaction not found with id: " + transactionId));

        Document document = createDocument(file, uploadedBy);
        document.setTransaction(transaction);
        document.setEvidenceType(evidenceType);

        Document saved = documentRepository.save(document);
        log.info("Uploaded document {} for transaction {}",
                LogSanitizer.sanitize(saved.getId().toString()),
                LogSanitizer.sanitize(transactionId.toString()));
        return saved;
    }

    @Transactional(rollbackFor = IOException.class)
    public Document uploadForJournalEntry(UUID journalEntryId, MultipartFile file, String uploadedBy) throws IOException {
        JournalEntry journalEntry = journalEntryRepository.findById(journalEntryId)
                .orElseThrow(() -> new EntityNotFoundException("Journal entry not found with id: " + journalEntryId));

        Document document = createDocument(file, uploadedBy);
        document.setJournalEntry(journalEntry);

        Document saved = documentRepository.save(document);
        log.info("Uploaded document {} for journal entry {}",
                LogSanitizer.sanitize(saved.getId().toString()),
                LogSanitizer.sanitize(journalEntryId.toString()));
        return saved;
    }

    @Transactional(rollbackFor = IOException.class)
    public Document uploadForInvoice(UUID invoiceId, MultipartFile file, String uploadedBy) throws IOException {
        Invoice invoice = invoiceRepository.findById(invoiceId)
                .orElseThrow(() -> new EntityNotFoundException("Invoice not found with id: " + invoiceId));

        Document document = createDocument(file, uploadedBy);
        document.setInvoice(invoice);

        Document saved = documentRepository.save(document);
        log.info("Uploaded document {} for invoice {}",
                LogSanitizer.sanitize(saved.getId().toString()),
                LogSanitizer.sanitize(invoiceId.toString()));
        return saved;
    }

    /**
     * Stores a file with no owning transaction, journal entry, or invoice. Used by
     * the tax filing register, which links documents through its own tax_documents
     * metadata table rather than through a foreign key on this row.
     */
    @Transactional(rollbackFor = IOException.class)
    public Document upload(MultipartFile file, String uploadedBy) throws IOException {
        Document saved = documentRepository.save(createDocument(file, uploadedBy));
        log.info("Uploaded standalone document {}", LogSanitizer.sanitize(saved.getId().toString()));
        return saved;
    }

    @Transactional(rollbackFor = IOException.class)
    public void delete(UUID id) throws IOException {
        Document document = findById(id);

        // A soft-deleted row is invisible to @SQLRestriction, which would leave any
        // tax_documents record pointing at it unresolvable. Unlink there first.
        long taxLinks = taxDocumentRepository.countByDocumentId(id);
        if (taxLinks > 0) {
            throw new IllegalStateException("Dokumen terikat pada register pelaporan pajak; "
                    + "hapus melalui DELETE /api/tax-filings/{id}/documents/{docId}");
        }

        if (statementArchiveRepository.countByDocumentId(id) > 0) {
            throw new IllegalStateException("Dokumen adalah arsip rekening koran; hapus melalui arsip rekening koran "
                    + "setelah masa simpan berakhir");
        }
        if (contractRepository.countByDocumentId(id) > 0) {
            throw new IllegalStateException("Dokumen ini milik register kontrak; ganti melalui halaman kontrak");
        }

        // Delete file from storage
        storageService.delete(document.getStoragePath());

        // Soft delete the record
        document.softDelete();
        documentRepository.save(document);

        log.info("Deleted document {}", LogSanitizer.sanitize(id.toString()));
    }

    /** Sets or clears what a file proves. */
    @Transactional
    public Document classify(UUID id, EvidenceType evidenceType) {
        Document document = findById(id);
        if (statementArchiveRepository.countByDocumentId(id) > 0 || contractRepository.countByDocumentId(id) > 0) {
            throw new IllegalStateException("Jenis dokumen arsip rekening koran atau kontrak tidak dapat diubah");
        }
        document.setEvidenceType(evidenceType);
        return documentRepository.save(document);
    }

    public Resource loadAsResource(UUID id) {
        Document document = findById(id);
        return storageService.loadAsResource(document.getStoragePath());
    }

    private Document createDocument(MultipartFile file, String uploadedBy) throws IOException {
        // Validate and store file
        storageService.validateFile(file);
        String storagePath = storageService.store(file);
        String checksum = storageService.calculateChecksum(file);

        // Create document record
        Document document = new Document();
        document.setFilename(storagePath.substring(storagePath.lastIndexOf('/') + 1));
        document.setOriginalFilename(file.getOriginalFilename());
        document.setContentType(file.getContentType());
        document.setFileSize(file.getSize());
        document.setStoragePath(storagePath);
        document.setChecksumSha256(checksum);
        document.setUploadedBy(uploadedBy);

        return document;
    }

    @Transactional(rollbackFor = IOException.class)
    public Document saveFromBytes(byte[] bytes, String filename, String contentType, String uploadedBy) throws IOException {
        return storeBytes(bytes, filename, contentType, uploadedBy, null);
    }

    /** As {@link #saveFromBytes(byte[], String, String, String)}, with the content type checked against permittedTypes. */
    @Transactional(rollbackFor = IOException.class)
    public Document saveFromBytes(byte[] bytes, String filename, String contentType, String uploadedBy,
                                  java.util.Collection<String> permittedTypes) throws IOException {
        return storeBytes(bytes, filename, contentType, uploadedBy, permittedTypes);
    }

    private Document storeBytes(byte[] bytes, String filename, String contentType, String uploadedBy,
                                java.util.Collection<String> permittedTypes) throws IOException {
        String storagePath = permittedTypes == null
                ? storageService.storeFromBytes(bytes, filename, contentType)
                : storageService.storeFromBytes(bytes, filename, contentType, permittedTypes);
        String checksum = storageService.calculateChecksumFromBytes(bytes);

        Document document = new Document();
        document.setFilename(storagePath.substring(storagePath.lastIndexOf('/') + 1));
        document.setOriginalFilename(filename);
        document.setContentType(contentType);
        document.setFileSize((long) bytes.length);
        document.setStoragePath(storagePath);
        document.setChecksumSha256(checksum);
        document.setUploadedBy(uploadedBy);

        Document saved = documentRepository.save(document);
        log.info("Saved document {} from bytes", saved.getId());
        return saved;
    }
}
