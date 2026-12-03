package com.artivisi.accountingfinance.entity;

import com.artivisi.accountingfinance.enums.TaxReferenceType;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** One Coretax list for one masa; a re-import of the masa replaces it. */
@Entity
@Table(name = "tax_reference_imports")
@Getter
@Setter
@NoArgsConstructor
public class TaxReferenceImport {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", updatable = false, nullable = false)
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(name = "ref_type", nullable = false, length = 30)
    private TaxReferenceType refType;

    @Column(name = "period_year", nullable = false)
    private Integer periodYear;

    @Column(name = "period_month", nullable = false)
    private Integer periodMonth;

    @Column(name = "source", nullable = false, length = 50)
    private String source;

    @Column(name = "exported_at")
    private LocalDateTime exportedAt;

    @Column(name = "imported_at", nullable = false)
    private LocalDateTime importedAt;

    @Column(name = "imported_by", nullable = false, length = 100)
    private String importedBy;

    @Column(name = "row_count", nullable = false)
    private Integer rowCount;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "id_document")
    private Document document;

    @Column(name = "file_sha256", length = 64)
    private String fileSha256;

    @OneToMany(mappedBy = "taxReferenceImport", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("rowNo")
    private List<TaxReferenceRow> rows = new ArrayList<>();
}
