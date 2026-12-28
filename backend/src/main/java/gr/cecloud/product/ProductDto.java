package gr.cecloud.product;

import gr.cecloud.legalact.LegalAct;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class ProductDto {

    private ProductDto() {
    }

    public record Save(
            @NotBlank @Size(max = 255) String name,
            @NotBlank @Size(max = 40) String legalActCode,
            @Size(max = 2000) String standards,
            @Size(max = 1000) String additionalLegislation) {
    }

    public record LegalActRef(String code, String name, String declarationKind) {
        static LegalActRef of(LegalAct a) {
            return new LegalActRef(a.getCode(), a.getName(), a.getDeclarationKind());
        }
    }

    public record ListItem(Long id, String name, LegalActRef legalAct, String standards, long unitCount,
                           long documentCount, boolean migrated) {
    }

    public record Detail(Long id, Long manufacturerId, String manufacturerName, String name, LegalActRef legalAct,
                         String standards, String additionalLegislation, boolean migrated) {
    }

    /** Filter for the product list (JPA Specification, no nullable JPQL parameters). */
    public record Filter(Long manufacturerId, String q) {
    }
}
