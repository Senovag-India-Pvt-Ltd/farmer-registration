package com.sericulture.registration.service.tradermigration;

import com.sericulture.registration.model.entity.TraderLicense;
import com.sericulture.registration.model.entity.TraderLicenseMigration;
import com.sericulture.registration.model.entity.TraderLicenseMigrationError;
import com.sericulture.registration.model.entity.TraderLicenseMigrationImport;
import com.sericulture.registration.repository.TraderLicenseMigrationErrorRepository;
import com.sericulture.registration.repository.TraderLicenseMigrationImportRepository;
import com.sericulture.registration.repository.TraderLicenseMigrationRepository;
import com.sericulture.registration.repository.TraderLicenseRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;

/**
 * SR-016: migration of the legacy trader licence register into e-Reshme, without re-issuing licences and without
 * duplicates.
 *
 * Each legacy licence is matched on its normalised licence number (upper case, no spaces):
 * - already migrated by an earlier import  -> UNCHANGED, nothing done;
 * - already in trader_license             -> LINKED: the existing record and licence number are preserved, nothing is
 *                                            created; differences in name / mobile / type are reported as a mismatch;
 * - not in e-Reshme                        -> CREATED in trader_license with the ORIGINAL licence number (no new number,
 *                                            the trader serial counter is not touched), ARN "MIG/<licence>";
 * - repeated in the same file / invalid    -> rejected with the reason.
 * The licence key is UNIQUE in trader_license_migration, so the same licence can never be migrated twice.
 */
@Service
@Slf4j
public class TraderLicenseMigrationService {

    static final int MAX_ROWS = 20_000;
    static final int IN_CHUNK = 1000;
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    private final TraderLicenseMigrationRepository repository;
    private final TraderLicenseMigrationImportRepository importRepository;
    private final TraderLicenseMigrationErrorRepository errorRepository;
    private final TraderLicenseRepository traderLicenseRepository;

    public TraderLicenseMigrationService(TraderLicenseMigrationRepository repository,
                                         TraderLicenseMigrationImportRepository importRepository,
                                         TraderLicenseMigrationErrorRepository errorRepository,
                                         TraderLicenseRepository traderLicenseRepository) {
        this.repository = repository;
        this.importRepository = importRepository;
        this.errorRepository = errorRepository;
        this.traderLicenseRepository = traderLicenseRepository;
    }

    public static class MigrationException extends RuntimeException {
        public MigrationException(String message) {
            super(message);
        }
    }

    // ------------------------------------------------------------------ import

    @Transactional
    public Map<String, Object> importFile(String fileName, byte[] bytes) {
        LegacyTraderFile.Sheet sheet;
        try {
            sheet = LegacyTraderFile.read(fileName, bytes, MAX_ROWS);
        } catch (LegacyTraderFile.FileFormatException e) {
            throw new MigrationException(e.getMessage());
        }
        List<String> missing = LegacyTraderFile.REQUIRED.stream().filter(c -> !sheet.headerKeys().contains(c)).toList();
        if (!missing.isEmpty()) {
            throw new MigrationException("The file does not follow the template. Missing column(s): " + String.join(", ", missing)
                    + ". Download the template and use the same column names.");
        }
        if (sheet.rows().isEmpty()) throw new MigrationException("The file has no data rows.");

        TraderLicenseMigrationImport run = new TraderLicenseMigrationImport();
        run.setFileName(fileName);
        run.setStatus(TraderLicenseMigrationImport.COMPLETED);
        run.setActive(true);
        run = importRepository.save(run);
        Long runId = run.getTraderLicenseMigrationImportId();

        // ---- parse, reject bad rows and rows repeated in the file
        LocalDate today = LocalDate.now(IST);
        List<TraderLicenseMigrationError> errors = new ArrayList<>();
        Map<String, Integer> seen = new HashMap<>();
        List<Object[]> good = new ArrayList<>(); // {rowNumber, Parsed}
        for (LegacyTraderFile.Row row : sheet.rows()) {
            LegacyTraderFile.Outcome o = LegacyTraderFile.parse(row.values(), today);
            String licence = o.ok() ? o.row().licenceNumber() : row.values().get("legacy_licence_number");
            if (!o.ok()) {
                errors.add(error(runId, row.number(), licence, String.join(" ", o.errors())));
                continue;
            }
            Integer first = seen.putIfAbsent(o.row().licenceKey(), row.number());
            if (first != null) {
                errors.add(error(runId, row.number(), licence, "Licence " + licence + " is repeated in this file (first on row " + first + ")."));
                continue;
            }
            good.add(new Object[]{row.number(), o.row()});
        }

        // ---- masters (in bulk)
        Map<String, Long> types = new HashMap<>();
        for (Object[] t : repository.traderTypes()) {
            types.put(LegacyTraderFile.nameKey(str(t[1])), num(t[0]));
            types.put(String.valueOf(num(t[0])), num(t[0]));
        }
        Map<String, Long[]> districts = new HashMap<>();
        for (Object[] d : repository.districts()) districts.put(LegacyTraderFile.nameKey(str(d[1])), new Long[]{num(d[0]), num(d[2])});
        Map<String, Long> markets = new HashMap<>();
        for (Object[] m : repository.markets()) markets.put(LegacyTraderFile.nameKey(str(m[1])), num(m[0]));

        // ---- what is already migrated / already in e-Reshme
        List<String> keys = good.stream().map(g -> ((LegacyTraderFile.Parsed) g[1]).licenceKey()).toList();
        Set<String> migrated = new HashSet<>();
        Map<String, List<Object[]>> existing = new HashMap<>();
        for (int i = 0; i < keys.size(); i += IN_CHUNK) {
            List<String> part = keys.subList(i, Math.min(keys.size(), i + IN_CHUNK));
            repository.findByLicenceKeyIn(part).forEach(m -> migrated.add(m.getLicenceKey()));
            for (Object[] t : repository.activeTradersByKeys(part)) {
                existing.computeIfAbsent(LegacyTraderFile.licenceKey(str(t[2])), k -> new ArrayList<>()).add(t);
            }
        }

        int created = 0, linked = 0, unchanged = 0, mismatches = 0;
        List<TraderLicenseMigration> links = new ArrayList<>();
        for (Object[] g : good) {
            int rowNumber = (Integer) g[0];
            LegacyTraderFile.Parsed p = (LegacyTraderFile.Parsed) g[1];
            if (migrated.contains(p.licenceKey())) {
                unchanged++;
                continue;
            }
            Long typeId = resolveType(types, p.traderType());
            if (typeId == null) {
                errors.add(error(runId, rowNumber, p.licenceNumber(), "Trader type '" + p.traderType() + "' is not in the trader type master."));
                continue;
            }
            Long[] district = null;
            if (p.district() != null) {
                district = districts.get(LegacyTraderFile.nameKey(p.district()));
                if (district == null) {
                    errors.add(error(runId, rowNumber, p.licenceNumber(), "District '" + p.district() + "' is not in the district master."));
                    continue;
                }
            }
            Long marketId = null;
            if (p.market() != null) {
                marketId = markets.get(LegacyTraderFile.nameKey(p.market()));
                if (marketId == null) {
                    errors.add(error(runId, rowNumber, p.licenceNumber(), "Market '" + p.market() + "' is not in the market master."));
                    continue;
                }
            }

            TraderLicenseMigration m = new TraderLicenseMigration();
            m.setLicenceKey(p.licenceKey());
            m.setLegacyLicenceNumber(p.licenceNumber());
            m.setLegacyTraderName(p.traderName());
            m.setLegacyMobile(p.mobile());
            m.setLegacyTraderType(p.traderType());
            m.setLegacyIssueDate(p.issueDate());
            m.setImportId(runId);
            m.setActive(true);

            List<Object[]> inERreshme = existing.get(p.licenceKey());
            if (inERreshme != null && !inERreshme.isEmpty()) {
                // preserved: link to the existing record, create nothing
                Object[] first = inERreshme.get(0);
                m.setTraderLicenseId(num(first[0]));
                m.setOutcome(TraderLicenseMigration.LINKED);
                String mismatch = mismatch(p, typeId, inERreshme);
                m.setMismatch(mismatch);
                linked++;
                if (mismatch != null) mismatches++;
            } else {
                TraderLicense t = new TraderLicense();
                t.setTraderLicenseNumber(p.licenceNumber()); // the ORIGINAL licence number - never re-issued
                t.setArnNumber(truncate("MIG/" + p.licenceKey(), 100));
                t.setTraderTypeMasterId(typeId);
                t.setFirstName(p.traderName());
                t.setFatherName(p.fatherName());
                t.setMobileNumber(p.mobile());
                t.setAddress(p.address());
                if (district != null) {
                    t.setDistrictId(district[0]);
                    t.setStateId(district[1]);
                }
                t.setMarketMasterId(marketId);
                t.setApplicationDate(Date.from(p.issueDate().atStartOfDay(IST).toInstant()));
                t.setLicenseFee(p.licenceFee() == null ? null : p.licenceFee().doubleValue());
                t.setLicenseChallanNumber(p.challanNumber());
                t.setGstNumber(p.gstNumber());
                t.setPremisesDescription(p.premises());
                t.setSilkType(p.silkType());
                t.setActive(true);
                t = traderLicenseRepository.save(t);
                m.setTraderLicenseId(t.getTraderLicenseId());
                m.setOutcome(TraderLicenseMigration.CREATED);
                created++;
            }
            links.add(m);
        }
        repository.saveAll(links);
        errorRepository.saveAll(errors);

        run.setTotalRows(sheet.rows().size());
        run.setCreatedRows(created);
        run.setLinkedRows(linked);
        run.setUnchangedRows(unchanged);
        run.setMismatchRows(mismatches);
        run.setRejectedRows(errors.size());
        String msg = created + " created with their original licence number, " + linked + " already in e-Reshme (preserved), "
                + unchanged + " migrated earlier (unchanged), " + errors.size() + " rejected"
                + (mismatches > 0 ? "; " + mismatches + " with differences to check." : ".");
        run.setMessage(msg);
        importRepository.save(run);
        log.info("SR-016 trader migration import {} ({}): {}", runId, fileName, msg);
        return importView(run);
    }

    /** Differences between the legacy licence and the e-Reshme record(s); null when they agree. */
    static String mismatch(LegacyTraderFile.Parsed p, Long typeId, List<Object[]> rows) {
        List<String> diffs = new ArrayList<>();
        Object[] r = rows.get(0);
        String eName = String.join(" ", Arrays.asList(str(r[3]), str(r[4]), str(r[5])).stream().filter(Objects::nonNull).toList());
        if (!LegacyTraderFile.nameKey(p.traderName()).equals(LegacyTraderFile.nameKey(eName))) {
            diffs.add("name: legacy '" + p.traderName() + "' / e-Reshme '" + eName + "'");
        }
        String eMobile = str(r[6]);
        if (p.mobile() != null && eMobile != null && !p.mobile().equals(eMobile.replaceAll("\\D", ""))) {
            diffs.add("mobile: legacy " + p.mobile() + " / e-Reshme " + eMobile);
        }
        Long eType = num(r[7]);
        if (typeId != null && eType != null && !typeId.equals(eType)) {
            diffs.add("type: legacy '" + p.traderType() + "' / e-Reshme '" + str(r[8]) + "'");
        }
        long arns = rows.stream().map(x -> str(x[1]) == null ? "id" + num(x[0]) : str(x[1])).distinct().count();
        if (arns > 1) diffs.add("licence is held by " + arns + " separate records in e-Reshme (duplicate)");
        return diffs.isEmpty() ? null : String.join("; ", diffs);
    }

    private static Long resolveType(Map<String, Long> types, String value) {
        if (value == null) return null;
        Long byName = types.get(LegacyTraderFile.nameKey(value));
        return byName != null ? byName : types.get(value.trim());
    }

    // ------------------------------------------------------------------ verify / reports

    /** Everything known about one licence number: e-Reshme record(s), migration record, duplicate status. */
    public Map<String, Object> verify(String licenceNumber) {
        String key = LegacyTraderFile.licenceKey(licenceNumber);
        if (key == null || key.isEmpty()) throw new MigrationException("Enter the trader licence number.");
        List<Object[]> rows = repository.activeTradersByKeys(List.of(key));
        TraderLicenseMigration m = repository.findFirstByLicenceKey(key).orElse(null);

        List<Map<String, Object>> records = rows.stream().map(TraderLicenseMigrationService::traderView).collect(Collectors.toList());
        long licences = rows.stream().map(x -> str(x[1]) == null ? "id" + num(x[0]) : str(x[1])).distinct().count();

        String status;
        if (rows.isEmpty()) status = m == null ? "NOT_FOUND" : "MIGRATED_RECORD_MISSING";
        else if (licences > 1) status = "DUPLICATE";
        else if (m == null) status = "IN_ERESHME";
        else if (m.getMismatch() != null) status = "MIGRATED_WITH_DIFFERENCES";
        else status = TraderLicenseMigration.CREATED.equals(m.getOutcome()) ? "MIGRATED_CREATED" : "MIGRATED_LINKED";

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("licenceNumber", licenceNumber.trim());
        out.put("licenceKey", key);
        out.put("status", status);
        out.put("separateLicences", licences);
        out.put("records", records);
        out.put("migration", m == null ? null : migrationView(m));
        return out;
    }

    public List<Map<String, Object>> duplicates() {
        List<Object[]> dup = repository.duplicateKeys();
        List<String> keys = dup.stream().map(d -> str(d[0])).toList();
        Map<String, List<Object[]>> byKey = new HashMap<>();
        for (int i = 0; i < keys.size(); i += IN_CHUNK) {
            for (Object[] t : repository.activeTradersByKeys(keys.subList(i, Math.min(keys.size(), i + IN_CHUNK)))) {
                byKey.computeIfAbsent(LegacyTraderFile.licenceKey(str(t[2])), k -> new ArrayList<>()).add(t);
            }
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object[] d : dup) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("licenceKey", str(d[0]));
            m.put("records", num(d[1]));
            m.put("separateLicences", num(d[2]));
            m.put("traders", byKey.getOrDefault(str(d[0]), List.of()).stream().map(TraderLicenseMigrationService::traderView).toList());
            out.add(m);
        }
        return out;
    }

    public List<Map<String, Object>> history() {
        return importRepository.findTop50ByActiveOrderByTraderLicenseMigrationImportIdDesc(true).stream()
                .map(TraderLicenseMigrationService::importView).toList();
    }

    public List<Map<String, Object>> errors(Long importId) {
        return errorRepository.findTop1000ByImportIdOrderByRowNumberInFileAsc(importId).stream().map(e -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("row", e.getRowNumberInFile());
            m.put("licenceNumber", e.getLegacyLicenceNumber());
            m.put("message", e.getMessage());
            return m;
        }).toList();
    }

    // ------------------------------------------------------------------ views / helpers

    static Map<String, Object> traderView(Object[] t) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("traderLicenseId", num(t[0]));
        m.put("arnNumber", str(t[1]));
        m.put("traderLicenseNumber", str(t[2]));
        m.put("traderName", String.join(" ", Arrays.asList(str(t[3]), str(t[4]), str(t[5])).stream().filter(Objects::nonNull).toList()));
        m.put("mobileNumber", str(t[6]));
        m.put("traderTypeName", str(t[8]));
        m.put("marketName", str(t[9]));
        m.put("issueDate", date(t[10]));
        m.put("createdBy", str(t[11]));
        m.put("createdOn", date(t[12]));
        m.put("migratedRecord", str(t[1]) != null && str(t[1]).startsWith("MIG/"));
        return m;
    }

    private static Map<String, Object> migrationView(TraderLicenseMigration m) {
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("outcome", m.getOutcome());
        v.put("traderLicenseId", m.getTraderLicenseId());
        v.put("legacyLicenceNumber", m.getLegacyLicenceNumber());
        v.put("legacyTraderName", m.getLegacyTraderName());
        v.put("legacyMobile", m.getLegacyMobile());
        v.put("legacyTraderType", m.getLegacyTraderType());
        v.put("legacyIssueDate", m.getLegacyIssueDate());
        v.put("mismatch", m.getMismatch());
        v.put("importId", m.getImportId());
        return v;
    }

    static Map<String, Object> importView(TraderLicenseMigrationImport r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("importId", r.getTraderLicenseMigrationImportId());
        m.put("fileName", r.getFileName());
        m.put("status", r.getStatus());
        m.put("totalRows", r.getTotalRows());
        m.put("created", r.getCreatedRows());
        m.put("linked", r.getLinkedRows());
        m.put("unchanged", r.getUnchangedRows());
        m.put("mismatches", r.getMismatchRows());
        m.put("rejected", r.getRejectedRows());
        m.put("message", r.getMessage());
        m.put("runAt", r.getRunAt());
        return m;
    }

    private static TraderLicenseMigrationError error(Long runId, int row, String licence, String message) {
        TraderLicenseMigrationError e = new TraderLicenseMigrationError();
        e.setImportId(runId);
        e.setRowNumberInFile(row);
        e.setLegacyLicenceNumber(truncate(licence, 100));
        e.setMessage(truncate(message, 1000));
        return e;
    }

    private static String truncate(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }

    static LocalDate date(Object o) {
        if (o == null) return null;
        if (o instanceof LocalDate d) return d;
        if (o instanceof java.sql.Date d) return d.toLocalDate();
        if (o instanceof java.sql.Timestamp t) return t.toLocalDateTime().toLocalDate();
        if (o instanceof java.util.Date d) return new java.sql.Date(d.getTime()).toLocalDate();
        try {
            return LocalDate.parse(o.toString().substring(0, 10));
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static Long num(Object o) {
        if (o instanceof Number n) return n.longValue();
        if (o == null) return null;
        try {
            return Long.valueOf(o.toString().trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String str(Object o) {
        if (o == null) return null;
        String s = o.toString().trim();
        return s.isEmpty() ? null : s;
    }
}
