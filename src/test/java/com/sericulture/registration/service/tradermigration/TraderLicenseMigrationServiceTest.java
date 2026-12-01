package com.sericulture.registration.service.tradermigration;

import com.sericulture.registration.model.entity.TraderLicense;
import com.sericulture.registration.model.entity.TraderLicenseMigration;
import com.sericulture.registration.model.entity.TraderLicenseMigrationImport;
import com.sericulture.registration.repository.TraderLicenseMigrationErrorRepository;
import com.sericulture.registration.repository.TraderLicenseMigrationImportRepository;
import com.sericulture.registration.repository.TraderLicenseMigrationRepository;
import com.sericulture.registration.repository.TraderLicenseRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** SR-016: legacy trader licences migrated without re-issue and without duplicates. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TraderLicenseMigrationServiceTest {

    @Mock TraderLicenseMigrationRepository repository;
    @Mock TraderLicenseMigrationImportRepository importRepository;
    @Mock TraderLicenseMigrationErrorRepository errorRepository;
    @Mock TraderLicenseRepository traderLicenseRepository;

    TraderLicenseMigrationService service;
    List<TraderLicenseMigration> savedLinks = new ArrayList<>();
    static final String HEADER = "legacy_licence_number,trader_name,trader_type,licence_issue_date,mobile_number,district,market\n";

    private static List<Object[]> rows(Object[]... r) {
        return new ArrayList<>(Arrays.asList(r));
    }

    @BeforeEach
    void setUp() {
        service = new TraderLicenseMigrationService(repository, importRepository, errorRepository, traderLicenseRepository);
        when(importRepository.save(any())).thenAnswer(i -> { TraderLicenseMigrationImport r = i.getArgument(0); if (r.getTraderLicenseMigrationImportId() == null) r.setTraderLicenseMigrationImportId(7L); return r; });
        when(repository.traderTypes()).thenReturn(rows(new Object[]{20L, "Raw Silk"}, new Object[]{22L, "Dupion"}));
        when(repository.districts()).thenReturn(rows(new Object[]{5L, "Ramanagara", 1L}));
        when(repository.markets()).thenReturn(rows(new Object[]{41L, "Silk Exchange Ramanagara"}));
        when(repository.findByLicenceKeyIn(anyCollection())).thenReturn(new ArrayList<>());
        when(repository.activeTradersByKeys(anyCollection())).thenReturn(new ArrayList<>());
        when(traderLicenseRepository.save(any())).thenAnswer(i -> { TraderLicense t = i.getArgument(0); t.setTraderLicenseId(900L); return t; });
        when(repository.saveAll(anyList())).thenAnswer(i -> { savedLinks.addAll(i.getArgument(0)); return i.getArgument(0); });
    }

    private Map<String, Object> importCsv(String body) {
        return service.importFile("register.csv", (HEADER + body).getBytes(StandardCharsets.UTF_8));
    }

    /** e-Reshme row: id, arn, licence, first, middle, last, mobile, type id, type name, market, date, by, on */
    private static Object[] ereshme(long id, String arn, String licence, String name, String mobile, long type) {
        return new Object[]{id, arn, licence, name, null, null, mobile, type, "Raw Silk", null, null, "market", null};
    }

    @Test
    void missingLicence_isCreatedWithTheOriginalNumber_noNewNumberIssued() {
        Map<String, Object> run = importCsv("BBNR/2019/0045,Sri Lakshmi Silk Traders,Raw Silk,12-06-2019,9845012345,Ramanagara,Silk Exchange Ramanagara\n");

        assertEquals(1, run.get("created"));
        ArgumentCaptor<TraderLicense> c = ArgumentCaptor.forClass(TraderLicense.class);
        verify(traderLicenseRepository).save(c.capture());
        TraderLicense t = c.getValue();
        assertEquals("BBNR/2019/0045", t.getTraderLicenseNumber());
        assertEquals("MIG/BBNR/2019/0045", t.getArnNumber());
        assertEquals(20L, t.getTraderTypeMasterId());
        assertEquals(5L, t.getDistrictId());
        assertEquals(41L, t.getMarketMasterId());
        assertEquals(TraderLicenseMigration.CREATED, savedLinks.get(0).getOutcome());
        assertEquals(900L, savedLinks.get(0).getTraderLicenseId());
    }

    @Test
    void licenceAlreadyInEreshme_isLinkedAndPreserved_nothingCreated() {
        when(repository.activeTradersByKeys(anyCollection())).thenReturn(rows(ereshme(45, "NTL/29-11-24/00005", "BBNR0032", "Aruna Krupa Traders", "8310434841", 20)));

        Map<String, Object> run = importCsv("bbnr 0032,Aruna Krupa Traders,Raw Silk,01-04-2018,8310434841,,\n");

        assertEquals(1, run.get("linked"));
        assertEquals(0, run.get("created"));
        assertEquals(0, run.get("mismatches"));
        verify(traderLicenseRepository, never()).save(any());
        assertEquals(45L, savedLinks.get(0).getTraderLicenseId());
        assertEquals(TraderLicenseMigration.LINKED, savedLinks.get(0).getOutcome());
    }

    @Test
    void linkedWithDifferentNameMobileOrTwoRecords_isReportedAsMismatch() {
        when(repository.activeTradersByKeys(anyCollection())).thenReturn(rows(
                ereshme(45, "NTL/1", "BBNR0032", "Aruna Krupa Traders", "8310434841", 20),
                ereshme(48, "NTL/2", "BBNR0032", "Srinivas", "8310434841", 20)));

        Map<String, Object> run = importCsv("BBNR0032,Lakshmi Traders,Raw Silk,01-04-2018,9000000001,,\n");

        assertEquals(1, run.get("mismatches"));
        String m = savedLinks.get(0).getMismatch();
        assertTrue(m.contains("name"));
        assertTrue(m.contains("mobile"));
        assertTrue(m.contains("2 separate records"));
    }

    @Test
    void reImport_alreadyMigratedLicence_isUnchanged() {
        TraderLicenseMigration done = new TraderLicenseMigration();
        done.setLicenceKey("BBNR/2019/0045");
        when(repository.findByLicenceKeyIn(anyCollection())).thenReturn(List.of(done));

        Map<String, Object> run = importCsv("BBNR/2019/0045,Sri Lakshmi Silk Traders,Raw Silk,12-06-2019,,,\n");

        assertEquals(1, run.get("unchanged"));
        verify(traderLicenseRepository, never()).save(any());
        assertTrue(savedLinks.isEmpty());
    }

    @Test
    void sameLicenceTwiceInFile_secondIsRejected() {
        Map<String, Object> run = importCsv("L-1,A Traders,Raw Silk,01-01-2020,,,\nl- 1,B Traders,Raw Silk,01-01-2020,,,\n");

        assertEquals(1, run.get("created"));
        assertEquals(1, run.get("rejected"));
        verify(traderLicenseRepository, times(1)).save(any());
    }

    @Test
    void badRows_areRejectedWithReasons() {
        Map<String, Object> run = importCsv(
                "L-2,A Traders,Unknown Type,01-01-2020,,,\n"
                        + "L-3,B Traders,Raw Silk,31-02-2020,,,\n"
                        + "L-4,C Traders,Raw Silk,01-01-2020,12345,,\n"
                        + "L-5,D Traders,Raw Silk,01-01-2020,,Mysuru XYZ,\n"
                        + ",E Traders,Raw Silk,01-01-2020,,,\n");

        assertEquals(5, run.get("rejected"));
        verify(traderLicenseRepository, never()).save(any());
    }

    @Test
    void fileWithoutTheRequiredColumns_isRefused() {
        assertThrows(TraderLicenseMigrationService.MigrationException.class,
                () -> service.importFile("x.csv", "name,date\nA,01-01-2020\n".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void verify_reportsDuplicateWhenTwoSeparateLicencesShareTheNumber() {
        when(repository.activeTradersByKeys(anyCollection())).thenReturn(rows(
                ereshme(45, "NTL/1", "BBNR0032", "Aruna", null, 20), ereshme(48, "NTL/2", "BBNR0032", "Srinivas", null, 20)));
        when(repository.findFirstByLicenceKey("BBNR0032")).thenReturn(Optional.empty());

        Map<String, Object> out = service.verify(" bbnr0032 ");

        assertEquals("DUPLICATE", out.get("status"));
        assertEquals(2L, out.get("separateLicences"));
    }

    @Test
    void verify_oneLicenceOnSeveralMarkets_isNotADuplicate() {
        when(repository.activeTradersByKeys(anyCollection())).thenReturn(rows(
                ereshme(60, "NTL/9", "RMG-7", "Raju", null, 20), ereshme(61, "NTL/9", "RMG-7", "Raju", null, 20)));
        when(repository.findFirstByLicenceKey("RMG-7")).thenReturn(Optional.empty());

        assertEquals("IN_ERESHME", service.verify("RMG-7").get("status"));
    }

    @Test
    void verify_unknownLicence_isNotFound() {
        when(repository.findFirstByLicenceKey(anyString())).thenReturn(Optional.empty());
        assertEquals("NOT_FOUND", service.verify("NOPE-1").get("status"));
    }

    @Test
    void parse_keyIgnoresCaseAndSpaces() {
        assertEquals("BBNR/2019/0045", LegacyTraderFile.licenceKey(" bbnr / 2019 / 0045 "));
        assertEquals(LegacyTraderFile.nameKey("K. Ramesh"), LegacyTraderFile.nameKey("K RAMESH"));
        assertNull(LegacyTraderFile.parse(Map.of("legacy_licence_number", "X", "trader_name", "A", "trader_type", "Raw Silk",
                "licence_issue_date", LocalDate.now().plusDays(5).toString()), LocalDate.now()).row());
    }
}
