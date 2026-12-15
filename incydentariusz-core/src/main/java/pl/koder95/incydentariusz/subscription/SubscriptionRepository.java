package pl.koder95.incydentariusz.subscription;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Subskrypcje kont. */
public interface SubscriptionRepository extends JpaRepository<Subscription, Long> {

  Optional<Subscription> findByUserIdAndTargetTypeAndTargetId(
      Long userId, SubscriptionTarget targetType, long targetId);

  List<Subscription> findByUserIdOrderByCreatedAtDesc(Long userId);

  List<Subscription> findByUserIdAndTargetTypeAndTargetIdIn(
      Long userId, SubscriptionTarget targetType, Collection<Long> targetIds);

  @EntityGraph(attributePaths = "user")
  Optional<Subscription> findByUnsubscribeToken(String unsubscribeToken);

  /** Subskrypcje pasujące do incydentu: jego organizacji, projektu, grupy albo jego samego. */
  @EntityGraph(attributePaths = "user")
  @Query(
      """
      select s from Subscription s
      where (s.targetType = pl.koder95.incydentariusz.subscription.SubscriptionTarget.ORGANIZATION and s.targetId = :organizationId)
         or (s.targetType = pl.koder95.incydentariusz.subscription.SubscriptionTarget.PROJECT and s.targetId = :projectId)
         or (s.targetType = pl.koder95.incydentariusz.subscription.SubscriptionTarget.INCIDENT_GROUP and s.targetId = :groupId)
         or (s.targetType = pl.koder95.incydentariusz.subscription.SubscriptionTarget.INCIDENT and s.targetId = :incidentId)
      """)
  List<Subscription> findMatching(
      @Param("organizationId") long organizationId,
      @Param("projectId") long projectId,
      @Param("groupId") long groupId,
      @Param("incidentId") long incidentId);
}
