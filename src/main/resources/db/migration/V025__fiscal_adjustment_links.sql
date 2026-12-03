-- Issue #66: fiscal adjustments linked to their source transactions; transaction-level koreksi fiskal flag.

-- Amount each transaction contributes to an adjustment. When an adjustment has links, its amount
-- equals the sum of the link amounts (enforced by the service).
CREATE TABLE fiscal_adjustment_transactions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    id_fiscal_adjustment UUID NOT NULL REFERENCES fiscal_adjustments(id) ON DELETE CASCADE,
    id_transaction UUID NOT NULL REFERENCES transactions(id),
    amount DECIMAL(15, 2) NOT NULL,
    CONSTRAINT chk_fat_amount CHECK (amount > 0),
    CONSTRAINT uk_fat_adjustment_transaction UNIQUE (id_fiscal_adjustment, id_transaction)
);
CREATE INDEX idx_fat_transaction ON fiscal_adjustment_transactions(id_transaction);

-- Set when a linked transaction is voided; the amount is never changed automatically.
-- Cleared when the adjustment is saved or confirmed again.
ALTER TABLE fiscal_adjustments ADD COLUMN review_reason TEXT;

-- A posted transaction whose amount on one account is a fiscal correction, on an account that is
-- otherwise deductible. POST /api/fiscal-adjustments/generate drafts these grouped by account and pasal.
CREATE TABLE transaction_fiscal_flags (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    id_transaction UUID NOT NULL REFERENCES transactions(id),
    id_account UUID NOT NULL REFERENCES chart_of_accounts(id),
    adjustment_category VARCHAR(20) NOT NULL,
    adjustment_direction VARCHAR(20) NOT NULL,
    pasal VARCHAR(50) NOT NULL,
    notes TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_tff_category CHECK (adjustment_category IN ('PERMANENT', 'TEMPORARY')),
    CONSTRAINT chk_tff_direction CHECK (adjustment_direction IN ('POSITIVE', 'NEGATIVE')),
    CONSTRAINT uk_tff_transaction_account UNIQUE (id_transaction, id_account)
);
