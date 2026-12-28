package gr.cecloud.rules;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DossierStructureRepository extends JpaRepository<DossierStructure, Long> {

    Optional<DossierStructure> findByCodeAndVersion(String code, int version);

    List<DossierStructure> findByCodeOrderByVersion(String code);
}
