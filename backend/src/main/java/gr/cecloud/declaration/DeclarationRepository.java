package gr.cecloud.declaration;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface DeclarationRepository extends JpaRepository<Declaration, Long> {

    Optional<Declaration> findByUnitId(Long unitId);

    boolean existsByUnitId(Long unitId);
}
