package com.sericulture.registration.model.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;
import java.time.LocalDate;

/**
 * SR-016: one legacy trader licence and the e-Reshme trader_license record it was migrated to (CREATED with the
 * original licence number, or LINKED to the record that already existed). Unique on the normalised licence number.
 */
@Entity
@Table(name = "trader_license_migration")
@Getter
@Setter
@NoArgsConstructor
public class TraderLicenseMigration extends BaseEntity implements Serializable {
    public static final String CREATED = "CREATED";
    public static final String LINKED = "LINKED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "trader_license_migration_id")
    private Long traderLicenseMigrationId;

    @Column(name = "licence_key", nullable = false)
    private String licenceKey;

    @Column(name = "legacy_licence_number", nullable = false)
    private String legacyLicenceNumber;

    @Column(name = "legacy_trader_name")
    private String legacyTraderName;

    @Column(name = "legacy_mobile")
    private String legacyMobile;

    @Column(name = "legacy_trader_type")
    private String legacyTraderType;

    @Column(name = "legacy_issue_date")
    private LocalDate legacyIssueDate;

    @Column(name = "trader_license_id", nullable = false)
    private Long traderLicenseId;

    @Column(name = "outcome", nullable = false)
    private String outcome;

    @Column(name = "mismatch")
    private String mismatch;

    @Column(name = "import_id", nullable = false)
    private Long importId;
}
