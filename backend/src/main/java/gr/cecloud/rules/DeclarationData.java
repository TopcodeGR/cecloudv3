package gr.cecloud.rules;

import java.time.LocalDate;
import java.util.Map;

/**
 * Everything a declaration template can print, assembled by the declaration service. Section kinds read only
 * from this record, so rendering never touches entities or the database.
 */
public record DeclarationData(
        String businessName,
        String street,
        String streetNumber,
        String city,
        String postalCode,
        String productName,
        String legalActName,
        String additionalLegislation,
        String standards,
        String typeDesignation,
        String serialNumber,
        LocalDate issueDate,
        String signatoryName,
        String signaturePlace,
        Map<String, String> fields,
        String logoDataUri,
        String signatureDataUri,
        String compilerStampDataUri) {
}
