package com.sericulture.registration.service.tradermigration;

import com.sericulture.registration.repository.TraderLicenseMigrationRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.*;

/** SR-016: trader add / edit cannot issue an existing licence number to a second licence. */
@ExtendWith(MockitoExtension.class)
class TraderLicenseDuplicateGuardTest {

    @Mock TraderLicenseMigrationRepository repository;

    private static List<Object[]> row(long id, String arn, String name) {
        List<Object[]> l = new ArrayList<>();
        l.add(new Object[]{id, arn, "BBNR0032", name});
        return l;
    }

    @Test
    void add_existingNumberIgnoringCaseAndSpaces_isBlocked() {
        when(repository.activeTradersByKeys(List.of("BBNR0032"))).thenReturn(row(45, "NTL/1", "Aruna Krupa Traders"));

        String msg = new TraderLicenseDuplicateGuard(repository).checkNew(" bbnr 0032");

        assertNotNull(msg);
        assertTrue(msg.contains("Aruna Krupa Traders"));
    }

    @Test
    void add_newNumber_isAllowed() {
        when(repository.activeTradersByKeys(anyCollection())).thenReturn(new ArrayList<>());
        assertNull(new TraderLicenseDuplicateGuard(repository).checkNew("NEW-1"));
    }

    @Test
    void add_blankNumber_isNotChecked() {
        assertNull(new TraderLicenseDuplicateGuard(repository).checkNew("  "));
        verifyNoInteractions(repository);
    }

    @Test
    void edit_numberNotChanged_isNeverBlocked() {
        assertNull(new TraderLicenseDuplicateGuard(repository).checkChange("BBNR0032", "NTL/2", 48L, "bbnr0032"));
        verifyNoInteractions(repository);
    }

    @Test
    void edit_toTheNumberOfAnotherLicence_isBlocked() {
        when(repository.activeTradersByKeys(List.of("BBNR0032"))).thenReturn(row(45, "NTL/1", "Aruna"));
        assertNotNull(new TraderLicenseDuplicateGuard(repository).checkChange("OLD-9", "NTL/2", 48L, "BBNR0032"));
    }

    @Test
    void edit_toTheNumberOfAnotherMarketRowOfTheSameLicence_isAllowed() {
        when(repository.activeTradersByKeys(List.of("BBNR0032"))).thenReturn(row(46, "NTL/2", "Aruna"));
        assertNull(new TraderLicenseDuplicateGuard(repository).checkChange("OLD-9", "NTL/2", 48L, "BBNR0032"));
    }
}
