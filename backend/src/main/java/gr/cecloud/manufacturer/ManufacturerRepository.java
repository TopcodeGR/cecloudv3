package gr.cecloud.manufacturer;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;
import java.util.UUID;

public interface ManufacturerRepository extends JpaRepository<Manufacturer, Long> {

    @Query("select m.termsAccepted from Manufacturer m where m.id = :id")
    Optional<Boolean> termsAccepted(Long id);

    default boolean isTermsAccepted(Long id) {
        return termsAccepted(id).orElse(true);
    }

    Optional<Manufacturer> findByPublicId(UUID publicId);

    @Query("select m from Manufacturer m where m.id = (select u.manufacturerId from AppUser u where u.legacyId = :userId)")
    Optional<Manufacturer> findByLegacyUserId(UUID userId);

    /** The manufacturer in a printed QR code: its public id, or its v2 user id when it was already in v3. */
    default Optional<Manufacturer> findByPrintedId(UUID id) {
        return findByPublicId(id).or(() -> findByLegacyUserId(id));
    }
}
