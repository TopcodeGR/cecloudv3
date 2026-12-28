package gr.cecloud.product;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Optional;

public interface ProductRepository extends JpaRepository<Product, Long>, JpaSpecificationExecutor<Product> {

    Optional<Product> findByIdAndManufacturerId(Long id, Long manufacturerId);

    Optional<Product> findByLegacyIdAndManufacturerId(Long legacyId, Long manufacturerId);

    /** The product in a printed QR code: v2 rows keep their id in v3 unless it was taken. */
    default Optional<Product> findByPrintedId(Long id, Long manufacturerId) {
        return findByIdAndManufacturerId(id, manufacturerId)
                .or(() -> findByLegacyIdAndManufacturerId(id, manufacturerId));
    }

    boolean existsByManufacturerIdAndName(Long manufacturerId, String name);

    boolean existsByManufacturerIdAndNameAndIdNot(Long manufacturerId, String name, Long id);
}
