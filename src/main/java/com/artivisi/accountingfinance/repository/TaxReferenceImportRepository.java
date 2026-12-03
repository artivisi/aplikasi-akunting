package com.artivisi.accountingfinance.repository;

import com.artivisi.accountingfinance.entity.TaxReferenceImport;
import com.artivisi.accountingfinance.enums.TaxReferenceType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface TaxReferenceImportRepository extends JpaRepository<TaxReferenceImport, UUID> {

    @Query("SELECT DISTINCT i FROM TaxReferenceImport i LEFT JOIN FETCH i.rows "
            + "WHERE i.refType = :type AND i.periodYear = :year AND i.periodMonth = :month")
    Optional<TaxReferenceImport> findWithRows(@Param("type") TaxReferenceType type,
                                              @Param("year") int year, @Param("month") int month);

    /** Imports of the type from a masa onwards; monthIndex = year * 12 + month. */
    @Query("SELECT DISTINCT i FROM TaxReferenceImport i LEFT JOIN FETCH i.rows "
            + "WHERE i.refType = :type AND (i.periodYear * 12 + i.periodMonth) >= :fromIndex")
    java.util.List<TaxReferenceImport> findFrom(@Param("type") TaxReferenceType type, @Param("fromIndex") int fromIndex);
}
