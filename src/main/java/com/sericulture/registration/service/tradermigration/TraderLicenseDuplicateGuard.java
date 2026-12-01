package com.sericulture.registration.service.tradermigration;

import com.sericulture.registration.repository.TraderLicenseMigrationRepository;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;

/**
 * SR-016: stops a trader licence number from being issued to a second, separate licence. Rows of ONE licence (one per
 * market, saved together with the same ARN) are not duplicates. Licence numbers compare upper case without spaces.
 */
@Component
public class TraderLicenseDuplicateGuard {

    private final TraderLicenseMigrationRepository repository;

    public TraderLicenseDuplicateGuard(TraderLicenseMigrationRepository repository) {
        this.repository = repository;
    }

    /** For "add": message when an active trader already holds the licence number, else null. */
    public String checkNew(String licenceNumber) {
        String key = LegacyTraderFile.licenceKey(licenceNumber);
        if (key == null || key.isEmpty()) return null;
        List<Object[]> rows = repository.activeTradersByKeys(List.of(key));
        if (rows.isEmpty()) return null;
        return message(licenceNumber, rows.get(0));
    }

    /**
     * For "edit": only when the licence number is being changed. Message when the new number belongs to a different
     * licence (another ARN), else null. Editing a record without changing its number is never blocked.
     */
    public String checkChange(String currentLicenceNumber, String currentArn, Long traderLicenseId, String newLicenceNumber) {
        String newKey = LegacyTraderFile.licenceKey(newLicenceNumber);
        if (newKey == null || newKey.isEmpty()) return null;
        if (newKey.equals(LegacyTraderFile.licenceKey(currentLicenceNumber))) return null;
        for (Object[] r : repository.activeTradersByKeys(List.of(newKey))) {
            Long id = r[0] instanceof Number n ? n.longValue() : null;
            String arn = r[1] == null ? null : r[1].toString().trim();
            boolean sameLicence = Objects.equals(id, traderLicenseId) || (currentArn != null && currentArn.trim().equals(arn));
            if (!sameLicence) return message(newLicenceNumber, r);
        }
        return null;
    }

    private static String message(String licence, Object[] r) {
        String name = r[3] == null ? "another trader" : r[3].toString().trim();
        return "Trader licence " + licence.trim() + " already exists (" + name
                + (r[1] == null ? "" : ", ARN " + r[1].toString().trim()) + "). A licence number cannot be issued twice.";
    }
}
