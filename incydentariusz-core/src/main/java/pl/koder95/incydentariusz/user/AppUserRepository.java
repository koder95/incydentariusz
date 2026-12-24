package pl.koder95.incydentariusz.user;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** Dostęp do kont użytkowników. */
public interface AppUserRepository extends JpaRepository<AppUser, Long> {

  Optional<AppUser> findByEmail(String email);

  Optional<AppUser> findByServiceOwnerTrue();

  /** Konta bez usuniętych, od najstarszego. */
  List<AppUser> findByDeletedAtIsNullOrderByCreatedAtAscIdAsc();
}
