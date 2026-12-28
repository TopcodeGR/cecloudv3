package gr.cecloud.legalact;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface LegalActRepository extends JpaRepository<LegalAct, Short> {

    Optional<LegalAct> findByCode(String code);

    List<LegalAct> findAllByOrderBySortOrder();
}
