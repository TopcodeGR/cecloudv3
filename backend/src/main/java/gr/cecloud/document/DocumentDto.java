package gr.cecloud.document;

import gr.cecloud.rules.DocumentCategory;
import gr.cecloud.rules.RuleFiles.Text;

import java.time.Instant;
import java.util.List;

public final class DocumentDto {

    private DocumentDto() {
    }

    /**
     * @param canUpload whether the caller may add documents of this category
     * @param current   false for categories of an older technical-file structure (only kept for old documents)
     */
    public record Category(String code, Text label, String group, String uploadedBy, boolean isPublic,
                           boolean canUpload, boolean current) {
        static Category of(DocumentCategory c, boolean canUpload, boolean current) {
            return new Category(c.getCode(), new Text(c.getLabelEl(), c.getLabelEn()), c.getCategoryGroup(),
                    c.getUploadedBy(), c.isPublic(), canUpload, current);
        }
    }

    public record Item(Long id, String categoryCode, String filename, String contentType, long sizeBytes,
                       Instant uploadedAt, boolean canDelete, boolean migrated) {
    }

    public record TechnicalFile(List<Category> categories, List<Item> documents) {
    }

    public record Download(String filename, String contentType, long size, java.io.InputStream content) {
    }
}
