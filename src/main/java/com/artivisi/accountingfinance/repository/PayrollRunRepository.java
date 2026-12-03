package com.artivisi.accountingfinance.repository;

import com.artivisi.accountingfinance.entity.PayrollRun;
import com.artivisi.accountingfinance.entity.PayrollStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface PayrollRunRepository extends JpaRepository<PayrollRun, UUID> {

    Optional<PayrollRun> findByPayrollPeriod(String payrollPeriod);

    /** Serializes payments of one run, so two concurrent payments cannot both pass the outstanding check. */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM PayrollRun p WHERE p.id = :id")
    Optional<PayrollRun> findByIdForUpdate(@Param("id") UUID id);

    List<PayrollRun> findByStatusOrderByPayrollPeriodDesc(PayrollStatus status);

    boolean existsByPayrollPeriod(String payrollPeriod);

    List<PayrollRun> findByStatusAndPeriodEndBeforeOrderByPayrollPeriod(PayrollStatus status, java.time.LocalDate date);

    Page<PayrollRun> findByStatus(PayrollStatus status, Pageable pageable);

    @Query("SELECT p FROM PayrollRun p WHERE " +
           "(:status IS NULL OR p.status = :status) " +
           "ORDER BY p.payrollPeriod DESC")
    Page<PayrollRun> findByStatusOptional(@Param("status") PayrollStatus status, Pageable pageable);

    @Query("SELECT p FROM PayrollRun p WHERE p.payrollPeriod LIKE CONCAT(:year, '-%') " +
           "AND (:status IS NULL OR p.status = :status) " +
           "ORDER BY p.payrollPeriod DESC")
    Page<PayrollRun> findByYearAndStatusOptional(@Param("year") String year,
                                                 @Param("status") PayrollStatus status,
                                                 Pageable pageable);

    @Query("SELECT p FROM PayrollRun p ORDER BY p.payrollPeriod DESC")
    Page<PayrollRun> findAllOrderByPeriodDesc(Pageable pageable);
}
