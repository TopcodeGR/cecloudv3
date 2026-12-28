package gr.cecloud.unit;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public final class UnitDto {

    private UnitDto() {
    }

    public record Row(Long id, String serialNumber, String typeDesignation, boolean hasDeclaration,
                      LocalDate declarationIssueDate, boolean migrated) {
    }

    /** Legacy "Αλλαγή τύπου και αριθμού σειράς". */
    public record Save(@NotBlank @Size(max = 255) String serialNumber, @Size(max = 1000) String typeDesignation) {
    }

    /** Legacy "Ποσότητα προς δέσμευση". */
    public record Batch(@NotNull Integer count) {
    }
}
