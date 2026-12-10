package pl.koder95.incydentariusz.user;

import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface EmailVerificationRepository extends JpaRepository<EmailVerification, String> {

  @EntityGraph(attributePaths = "user")
  Optional<EmailVerification> findByTokenHash(String tokenHash);

  Optional<EmailVerification> findFirstByUserIdOrderByCreatedAtDesc(Long userId);

  @Modifying
  @Query("delete from EmailVerification v where v.user.id = :userId")
  void deleteByUserId(Long userId);
}
