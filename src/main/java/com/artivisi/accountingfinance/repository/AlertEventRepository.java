package com.artivisi.accountingfinance.repository;

import com.artivisi.accountingfinance.entity.AlertEvent;
import com.artivisi.accountingfinance.enums.AlertSeverity;
import com.artivisi.accountingfinance.enums.AlertType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AlertEventRepository extends JpaRepository<AlertEvent, UUID> {

    /** Open events: neither acknowledged nor resolved. At most one per rule (uk_alert_events_open_rule). */
    @Query("SELECT e FROM AlertEvent e JOIN FETCH e.alertRule " +
            "WHERE e.acknowledgedAt IS NULL AND e.resolvedAt IS NULL ORDER BY e.lastSeenAt DESC")
    List<AlertEvent> findOpen();

    @Query("SELECT COUNT(e) FROM AlertEvent e WHERE e.acknowledgedAt IS NULL AND e.resolvedAt IS NULL")
    long countOpen();

    @Query("SELECT e FROM AlertEvent e WHERE e.alertRule.id = :ruleId AND e.acknowledgedAt IS NULL AND e.resolvedAt IS NULL")
    Optional<AlertEvent> findOpenByRuleId(@Param("ruleId") UUID ruleId);

    @Query("SELECT e FROM AlertEvent e JOIN FETCH e.alertRule r WHERE " +
            "(:alertType IS NULL OR r.alertType = :alertType) AND " +
            "(:severity IS NULL OR e.severity = :severity) AND " +
            "(:acknowledged IS NULL OR (:acknowledged = true AND e.acknowledgedAt IS NOT NULL) OR (:acknowledged = false AND e.acknowledgedAt IS NULL)) " +
            "ORDER BY e.triggeredAt DESC")
    Page<AlertEvent> findByFilters(
            @Param("alertType") AlertType alertType,
            @Param("severity") AlertSeverity severity,
            @Param("acknowledged") Boolean acknowledged,
            Pageable pageable);
}
