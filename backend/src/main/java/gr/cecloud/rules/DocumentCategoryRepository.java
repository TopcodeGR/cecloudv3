package gr.cecloud.rules;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DocumentCategoryRepository extends JpaRepository<DocumentCategory, Long> {

    List<DocumentCategory> findByStructureIdOrderBySortOrder(Long structureId);

    Optional<DocumentCategory> findByStructureIdAndCode(Long structureId, String code);
}
