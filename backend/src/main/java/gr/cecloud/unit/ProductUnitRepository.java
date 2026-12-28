package gr.cecloud.unit;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ProductUnitRepository extends JpaRepository<ProductUnit, Long> {

    Optional<ProductUnit> findByIdAndProductId(Long id, Long productId);

    Optional<ProductUnit> findByLegacyIdAndProductId(Long legacyId, Long productId);

    /** The unit in a printed QR code: v2 rows keep their id in v3 unless it was taken. */
    default Optional<ProductUnit> findByPrintedId(Long id, Long productId) {
        return findByIdAndProductId(id, productId).or(() -> findByLegacyIdAndProductId(id, productId));
    }

    List<ProductUnit> findByProductIdOrderById(Long productId);

    boolean existsByProductIdAndSerialNumberAndIdNot(Long productId, String serialNumber, Long id);
}
