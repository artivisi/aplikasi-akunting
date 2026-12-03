-- #63: payments of a posted payroll run's liabilities (net pay, BPJS, PPh 21).
-- A PAYMENT books DR liability / CR bank (+ DR fee account); a RECLASSIFY moves salary booked outside
-- payroll onto the liability: DR liability / CR the expense account debited by the source journal.
-- Paid / pending status follows the journal (POSTED / DRAFT); a void journal no longer counts and a
-- deleted draft removes the row.
CREATE TABLE payroll_payments (
    id                     UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    id_payroll_run         UUID NOT NULL REFERENCES payroll_runs(id),
    liability              VARCHAR(20) NOT NULL,
    kind                   VARCHAR(20) NOT NULL,
    payment_date           DATE NOT NULL,
    amount                 NUMERIC(19, 2) NOT NULL,
    fee_amount             NUMERIC(19, 2) NOT NULL,
    id_bank_account        UUID REFERENCES chart_of_accounts(id),
    id_fee_account         UUID REFERENCES chart_of_accounts(id),
    id_expense_account     UUID REFERENCES chart_of_accounts(id),
    id_source_transaction  UUID REFERENCES transactions(id),
    id_bank_statement_item UUID REFERENCES bank_statement_items(id),
    id_transaction         UUID NOT NULL REFERENCES transactions(id) ON DELETE CASCADE,
    notes                  TEXT,
    created_at             TIMESTAMP NOT NULL,
    created_by             VARCHAR(100) NOT NULL,
    CONSTRAINT chk_payroll_payment_liability CHECK (liability IN ('NET_PAY', 'BPJS', 'PPH21')),
    CONSTRAINT chk_payroll_payment_amount CHECK (amount > 0 AND fee_amount >= 0),
    CONSTRAINT chk_payroll_payment_fee_account CHECK (fee_amount = 0 OR id_fee_account IS NOT NULL),
    CONSTRAINT chk_payroll_payment_kind CHECK (
        (kind = 'PAYMENT' AND id_bank_account IS NOT NULL AND id_source_transaction IS NULL
            AND id_expense_account IS NULL)
        OR (kind = 'RECLASSIFY' AND id_source_transaction IS NOT NULL AND id_expense_account IS NOT NULL
            AND id_bank_account IS NULL AND fee_amount = 0 AND id_bank_statement_item IS NULL))
);

CREATE UNIQUE INDEX uk_payroll_payment_transaction ON payroll_payments(id_transaction);
-- One bank line backs at most one payment.
CREATE UNIQUE INDEX uk_payroll_payment_bank_item ON payroll_payments(id_bank_statement_item)
    WHERE id_bank_statement_item IS NOT NULL;
CREATE INDEX idx_payroll_payment_run ON payroll_payments(id_payroll_run);
CREATE INDEX idx_payroll_payment_source ON payroll_payments(id_source_transaction);
