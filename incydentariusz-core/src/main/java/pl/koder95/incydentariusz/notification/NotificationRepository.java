package pl.koder95.incydentariusz.notification;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pl.koder95.incydentariusz.subscription.NotificationChannel;

/** Powiadomienia kont. */
public interface NotificationRepository extends JpaRepository<Notification, Long> {

  @EntityGraph(attributePaths = "incident")
  Page<Notification> findByUserIdOrderByCreatedAtDescIdDesc(Long userId, Pageable pageable);

  long countByUserIdAndReadAtIsNull(Long userId);

  @EntityGraph(attributePaths = "incident")
  Optional<Notification> findByIdAndUserId(Long id, Long userId);

  @Modifying
  @Query("update Notification n set n.readAt = :now where n.user.id = :userId and n.readAt is null")
  int markAllRead(@Param("userId") Long userId, @Param("now") Instant now);

  /** Konta, które mają powiadomienia czekające na dzienne podsumowanie. */
  @Query(
      "select distinct n.user.id from Notification n"
          + " where n.channel = :channel and n.digestedAt is null")
  List<Long> findUsersAwaitingDigest(@Param("channel") NotificationChannel channel);

  @EntityGraph(attributePaths = {"incident", "user"})
  List<Notification> findByUserIdAndChannelAndDigestedAtIsNullOrderByCreatedAtAsc(
      Long userId, NotificationChannel channel);
}
