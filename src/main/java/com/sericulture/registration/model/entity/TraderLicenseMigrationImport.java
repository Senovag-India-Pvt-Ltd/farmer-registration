package com.sericulture.registration.model.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;
import java.util.Date;

/** SR-016: one import run of the legacy trader licence register. Table: db-scripts/ddl/trader_license_migration.sql */
@Entity
@Table(name = "trader_license_migration_import")
@Getter
@Setter
@NoArgsConstructor
public class TraderLicenseMigrationImport extends BaseEntity implements Serializable {
    public static final String COMPLETED = "COMPLETED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "trader_license_migration_import_id")
    private Long traderLicenseMigrationImportId;

    @Column(name = "file_name")
    private String fileName;

    @Column(name = "status", nullable = false)
    private String status;

    @Column(name = "total_rows", nullable = false)
    private Integer totalRows = 0;

    @Column(name = "created_rows", nullable = false)
    private Integer createdRows = 0;

    @Column(name = "linked_rows", nullable = false)
    private Integer linkedRows = 0;

    @Column(name = "unchanged_rows", nullable = false)
    private Integer unchangedRows = 0;

    @Column(name = "mismatch_rows", nullable = false)
    private Integer mismatchRows = 0;

    @Column(name = "rejected_rows", nullable = false)
    private Integer rejectedRows = 0;

    @Column(name = "message")
    private String message;

    /** CREATED_DATE is mapped (read-only here) so the history can show when each run happened. */
    @Column(name = "CREATED_DATE", insertable = false, updatable = false)
    private Date runAt;
}
