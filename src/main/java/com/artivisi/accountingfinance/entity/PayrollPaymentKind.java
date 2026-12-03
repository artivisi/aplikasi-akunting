package com.artivisi.accountingfinance.entity;

public enum PayrollPaymentKind {
    /** DR liability / CR bank, plus DR fee account when a fee is charged. */
    PAYMENT,
    /** DR liability / CR expense: a salary payment booked to the expense account outside payroll. */
    RECLASSIFY
}
