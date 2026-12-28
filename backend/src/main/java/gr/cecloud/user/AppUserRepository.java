package gr.cecloud.user;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

public interface AppUserRepository extends JpaRepository<AppUser, Long> {

    /** Usernames are matched case-insensitively (legacy lower-cased the input but matched exactly: bug B6). */
    @Query("select u from AppUser u where lower(u.username) = lower(:username)")
    Optional<AppUser> findByUsernameIgnoreCase(String username);

    boolean existsByRole(String role);

    Optional<AppUser> findByManufacturerId(Long manufacturerId);

    boolean existsByIdAndEnabledTrue(Long id);
}
