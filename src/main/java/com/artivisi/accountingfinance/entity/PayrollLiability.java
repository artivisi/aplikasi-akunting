package com.artivisi.accountingfinance.entity;

/**
 * A liability a posted payroll run credits. {@link #formula} matches the credit line of the payroll template
 * that books it, which gives the liability account.
 */
public enum PayrollLiability {
    NET_PAY("Gaji bersih", "^netPay$"),
    BPJS("BPJS", "^totalBpjs"),
    PPH21("PPh 21", "^pph21$");

    private final String label;
    private final String formula;

    PayrollLiability(String label, String formula) {
        this.label = label;
        this.formula = formula;
    }

    public String getLabel() {
        return label;
    }

    public String getFormula() {
        return formula;
    }
}
