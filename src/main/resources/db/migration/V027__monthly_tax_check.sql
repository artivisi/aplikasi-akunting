-- #67: monthly tax check, SPT Masa and Coretax data against the ledger.
-- 1. tax_filings: type PPH25 (masa installment); tax_filing_lines holds the figures reported per SPT line.
-- 2. chart_of_accounts.self_test_role PREPAID_PPH25 (asset): the prepaid PPh 25 account.
-- 3. tax_reference_imports / tax_reference_rows: lists exported from Coretax (faktur keluaran, faktur masukan,
--    bupot received, taxpayer ledger) per type and masa. A re-import replaces the masa; rows keep the raw input.

ALTER TABLE tax_filings DROP CONSTRAINT chk_tax_filing_type;
ALTER TABLE tax_filings ADD CONSTRAINT chk_tax_filing_type
    CHECK (tax_type IN ('PPN', 'PPH21', 'PPH23_UNIFIKASI', 'PPH_BADAN', 'PPH25'));

CREATE TABLE tax_filing_lines (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    id_tax_filing  UUID NOT NULL REFERENCES tax_filings(id) ON DELETE CASCADE,
    line_key       VARCHAR(50) NOT NULL,
    amount         NUMERIC(19, 2) NOT NULL,
    CONSTRAINT uk_tax_filing_line UNIQUE (id_tax_filing, line_key)
);

ALTER TABLE chart_of_accounts DROP CONSTRAINT chk_coa_self_test_role;
ALTER TABLE chart_of_accounts ADD CONSTRAINT chk_coa_self_test_role CHECK (
    self_test_role IS NULL
    OR (is_header = FALSE AND (
        (self_test_role IN ('SERVICE_PPH23', 'RENT_PPH42', 'OTHER_EXPENSE') AND account_type = 'EXPENSE')
        OR (self_test_role IN ('NON_OPERATING_ASSET', 'PREPAID_PPH25') AND account_type = 'ASSET'))));

CREATE TABLE tax_reference_imports (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    ref_type      VARCHAR(30) NOT NULL,
    period_year   INTEGER NOT NULL,
    period_month  INTEGER NOT NULL,
    source        VARCHAR(50) NOT NULL,
    exported_at   TIMESTAMP,
    imported_at   TIMESTAMP NOT NULL,
    imported_by   VARCHAR(100) NOT NULL,
    row_count     INTEGER NOT NULL,
    id_document   UUID REFERENCES documents(id),
    file_sha256   VARCHAR(64),
    CONSTRAINT chk_tax_reference_type CHECK (ref_type IN ('FAKTUR_KELUARAN', 'FAKTUR_MASUKAN', 'BUPOT_DITERIMA', 'BUKU_BESAR')),
    CONSTRAINT chk_tax_reference_month CHECK (period_month BETWEEN 1 AND 12),
    CONSTRAINT uk_tax_reference_period UNIQUE (ref_type, period_year, period_month)
);

CREATE TABLE tax_reference_rows (
    id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    id_import  UUID NOT NULL REFERENCES tax_reference_imports(id) ON DELETE CASCADE,
    row_no     INTEGER NOT NULL,
    data       JSONB NOT NULL,
    raw        JSONB,
    CONSTRAINT uk_tax_reference_row UNIQUE (id_import, row_no)
);

-- 4. One explanation per masa and check line (timing differences: faktur date vs revenue date, foreign client).
CREATE TABLE tax_check_explanations (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    period_year   INTEGER NOT NULL,
    period_month  INTEGER NOT NULL,
    line_code     VARCHAR(30) NOT NULL,
    explanation   TEXT NOT NULL,
    updated_at    TIMESTAMP NOT NULL,
    updated_by    VARCHAR(100) NOT NULL,
    CONSTRAINT chk_tax_check_explanation_month CHECK (period_month BETWEEN 1 AND 12),
    CONSTRAINT uk_tax_check_explanation UNIQUE (period_year, period_month, line_code)
);
