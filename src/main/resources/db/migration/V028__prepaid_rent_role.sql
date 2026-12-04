-- Monthly tax check (issue #67), line PPH4A2_SEWA: rent of land/buildings paid in advance is booked on an asset
-- account; the role marks that account so the check reads rent at payment, not at the monthly amortisation.
ALTER TABLE chart_of_accounts DROP CONSTRAINT chk_coa_self_test_role;
ALTER TABLE chart_of_accounts ADD CONSTRAINT chk_coa_self_test_role CHECK (
    self_test_role IS NULL
    OR (is_header = FALSE AND (
        (self_test_role IN ('SERVICE_PPH23', 'RENT_PPH42', 'OTHER_EXPENSE') AND account_type = 'EXPENSE')
        OR (self_test_role IN ('NON_OPERATING_ASSET', 'PREPAID_PPH25', 'PREPAID_RENT_PPH42') AND account_type = 'ASSET'))));
