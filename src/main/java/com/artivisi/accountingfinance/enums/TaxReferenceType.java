package com.artivisi.accountingfinance.enums;

import java.util.Arrays;
import java.util.List;

/**
 * Lists exported from Coretax for the monthly tax check (issue #67). {@link #requiredFields} must be present in
 * every row; {@link #dateField} must fall in the imported masa.
 */
public enum TaxReferenceType {
    FAKTUR_KELUARAN("faktur-keluaran", "Faktur keluaran", "tanggalFaktur",
            List.of("nomorFaktur", "tanggalFaktur", "kodeTransaksi", "dpp", "ppn", "status"),
            List.of("dpp", "dppNilaiLain", "ppn", "ppnbm")),
    FAKTUR_MASUKAN("faktur-masukan", "Faktur masukan", "tanggalFaktur",
            List.of("nomorFaktur", "tanggalFaktur", "kodeTransaksi", "dpp", "ppn", "status"),
            List.of("dpp", "dppNilaiLain", "ppn", "ppnbm")),
    BUPOT_DITERIMA("bupot-diterima", "Bukti potong diterima", "tanggalBupot",
            List.of("nomorBupot", "tanggalBupot", "npwpPemotong", "jenisPajak", "dpp", "pph", "status"),
            List.of("dpp", "tarif", "pph")),
    BUKU_BESAR("buku-besar", "Buku besar wajib pajak", "transactionDate",
            List.of("transactionDate", "accountingTypeCode", "amount", "periodCode", "revenueCode", "paymentCode"),
            List.of("amount", "amountLeft"));

    private final String slug;
    private final String label;
    private final String dateField;
    private final List<String> requiredFields;
    private final List<String> numericFields;

    TaxReferenceType(String slug, String label, String dateField, List<String> requiredFields, List<String> numericFields) {
        this.slug = slug;
        this.label = label;
        this.dateField = dateField;
        this.requiredFields = requiredFields;
        this.numericFields = numericFields;
    }

    public String getSlug() {
        return slug;
    }

    public String getLabel() {
        return label;
    }

    public String getDateField() {
        return dateField;
    }

    public List<String> getRequiredFields() {
        return List.copyOf(requiredFields);
    }

    public List<String> getNumericFields() {
        return List.copyOf(numericFields);
    }

    public static TaxReferenceType fromSlug(String slug) {
        return Arrays.stream(values()).filter(t -> t.slug.equals(slug)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Jenis data Coretax tidak dikenal: " + slug
                        + " (faktur-keluaran, faktur-masukan, bupot-diterima, buku-besar)"));
    }
}
