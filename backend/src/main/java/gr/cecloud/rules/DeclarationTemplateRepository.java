package gr.cecloud.rules;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DeclarationTemplateRepository extends JpaRepository<DeclarationTemplate, Long> {

    Optional<DeclarationTemplate> findByLegalActIdAndVersion(Short legalActId, int version);

    List<DeclarationTemplate> findByLegalActIdOrderByVersion(Short legalActId);
}
