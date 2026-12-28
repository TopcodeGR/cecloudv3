package gr.cecloud.manufacturer;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public final class ManufacturerDto {

    private ManufacturerDto() {
    }

    /** Business profile edited by the administrator (legacy account create/update). */
    public record Save(
            @NotBlank @Size(max = 255) String businessName,
            @Size(max = 255) String vatNumber,
            @Size(max = 255) String taxOffice,
            @Size(max = 255) String country,
            @Size(max = 255) String city,
            @Size(max = 255) String postalCode,
            @Size(max = 255) String street,
            @Size(max = 255) String streetNumber,
            @Size(max = 255) String phone,
            @NotNull @Pattern(regexp = "el|en") String language) {
    }

    public record Detail(
            Long id,
            UUID publicId,
            String businessName,
            String vatNumber,
            String taxOffice,
            String country,
            String city,
            String postalCode,
            String street,
            String streetNumber,
            String phone,
            String language,
            boolean hasLogo,
            boolean hasSignature,
            boolean termsAccepted,
            Instant termsAcceptedAt,
            Long userId,
            String username,
            boolean migrated) {
    }

    /**
     * A row of the administrator's client list: a client login and/or its business profile. Legacy data has
     * logins without a profile and one profile without a login, so either side may be missing.
     */
    public record ClientRow(
            Long userId,
            String username,
            boolean locked,
            Long manufacturerId,
            String businessName,
            String vatNumber,
            Boolean termsAccepted,
            long productCount) {
    }

    /** Declaration defaults: place of signature + template field values by field code. */
    public record Defaults(@Size(max = 255) String signaturePlace, Map<String, @Size(max = 1000) String> fields) {
    }

    static Detail detail(Manufacturer m, Long userId, String username) {
        return new Detail(m.getId(), m.getPublicId(), m.getBusinessName(), m.getVatNumber(), m.getTaxOffice(),
                m.getCountry(), m.getCity(), m.getPostalCode(), m.getStreet(), m.getStreetNumber(), m.getPhone(),
                m.getLanguage(), m.getLogoKey() != null, m.getSignatureKey() != null, m.isTermsAccepted(),
                m.getTermsAcceptedAt(), userId, username, m.getLegacyId() != null);
    }
}
