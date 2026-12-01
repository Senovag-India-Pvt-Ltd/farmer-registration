package com.sericulture.registration.model.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;

/** SR-016: a rejected row of a legacy trader register import. */
@Entity
@Table(name = "trader_license_migration_error")
@Getter
@Setter
@NoArgsConstructor
public class TraderLicenseMigrationError implements Serializable {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "trader_license_migration_error_id")
    private Long traderLicenseMigrationErrorId;

    @Column(name = "import_id", nullable = false)
    private Long importId;

    @Column(name = "row_number_in_file", nullable = false)
    private Integer rowNumberInFile;

    @Column(name = "legacy_licence_number")
    private String legacyLicenceNumber;

    @Column(name = "message", nullable = false)
    private String message;
}
