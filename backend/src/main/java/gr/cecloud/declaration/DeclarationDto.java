package gr.cecloud.declaration;

import gr.cecloud.rules.RuleFiles.Text;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public final class DeclarationDto {

    private DeclarationDto() {
    }

    /** An input the UI generates from the template's field declarations. */
    public record FormField(String code, String type, boolean required, Integer maxLength, Text label) {
    }

    public record TemplateInfo(String legalActCode, String legalActName, String declarationKind, int version,
                               LocalDate validFrom, LocalDate validTo, Text title, List<FormField> fields) {
    }

    public record Detail(
            Long unitId,
            Long productId,
            String productName,
            String serialNumber,
            String typeDesignation,
            LocalDate issueDate,
            LocalDate productionDate,
            String signatoryName,
            String signaturePlace,
            String beneficiaryName,
            Map<String, String> fields,
            TemplateInfo template,
            boolean migrated) {
    }

    public record Save(
            @NotNull LocalDate issueDate,
            @NotNull LocalDate productionDate,
            @Size(max = 255) String signatoryName,
            @Size(max = 255) String signaturePlace,
            @Size(max = 1000) String beneficiaryName,
            Map<String, String> fields) {
    }
}
