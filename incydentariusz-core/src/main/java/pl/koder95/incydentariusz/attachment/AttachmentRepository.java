package pl.koder95.incydentariusz.attachment;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Dostęp do danych załączników. */
interface AttachmentRepository extends JpaRepository<Attachment, Long> {

  /** Załączniki organizacji od najnowszych; pusty tekst i {@code null} nie zawężają listy. */
  @Query(
      value =
          """
          select a from Attachment a
          join fetch a.incident i join fetch i.ownerOrganization left join fetch i.author
          left join fetch a.author
          where i.ownerOrganization.id = :organizationId
            and (:incidentId is null or i.id = :incidentId)
            and (:text = '' or locate(lower(:text), lower(a.fileName)) > 0
              or locate(lower(:text), lower(i.publicId)) > 0)
          order by a.createdAt desc, a.id desc
          """,
      countQuery =
          """
          select count(a) from Attachment a join a.incident i
          where i.ownerOrganization.id = :organizationId
            and (:incidentId is null or i.id = :incidentId)
            and (:text = '' or locate(lower(:text), lower(a.fileName)) > 0
              or locate(lower(:text), lower(i.publicId)) > 0)
          """)
  Page<Attachment> search(
      @Param("organizationId") Long organizationId,
      @Param("incidentId") Long incidentId,
      @Param("text") String text,
      Pageable pageable);

  @Query(
      """
      select a from Attachment a
      join fetch a.incident i join fetch i.ownerOrganization left join fetch i.author
      where a.id = :id and i.ownerOrganization.id = :organizationId
      """)
  Optional<Attachment> findInOrganization(
      @Param("id") Long id, @Param("organizationId") Long organizationId);

  boolean existsByIncidentId(Long incidentId);

  long countByIncidentOwnerOrganizationId(Long organizationId);

  @Query("select a.storageName from Attachment a where a.incident.id = :incidentId")
  List<String> storageNames(@Param("incidentId") Long incidentId);

  @Query("select a.storageName from Attachment a where a.storageName in :names")
  Set<String> known(@Param("names") Collection<String> names);
}
