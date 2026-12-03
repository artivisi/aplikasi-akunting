package com.artivisi.accountingfinance.repository;

import com.artivisi.accountingfinance.entity.TaxCheckExplanation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TaxCheckExplanationRepository extends JpaRepository<TaxCheckExplanation, UUID> {

    List<TaxCheckExplanation> findByPeriodYearAndPeriodMonth(Integer periodYear, Integer periodMonth);

    Optional<TaxCheckExplanation> findByPeriodYearAndPeriodMonthAndLineCode(Integer periodYear, Integer periodMonth,
                                                                             String lineCode);
}
