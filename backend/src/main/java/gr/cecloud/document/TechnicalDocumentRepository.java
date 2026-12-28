package gr.cecloud.document;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TechnicalDocumentRepository extends JpaRepository<TechnicalDocument, Long> {

    List<TechnicalDocument> findByProductIdOrderByCategorySortOrderAscOriginalFilenameAsc(Long productId);
}
