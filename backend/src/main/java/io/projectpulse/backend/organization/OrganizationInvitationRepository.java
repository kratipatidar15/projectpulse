package io.projectpulse.backend.organization;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface OrganizationInvitationRepository extends JpaRepository<OrganizationInvitation, Long> {
    Optional<OrganizationInvitation> findByToken(String token);
    List<OrganizationInvitation> findByOrganizationIdOrderByCreatedAtDesc(Long organizationId);
    Optional<OrganizationInvitation> findByOrganizationIdAndEmailAndStatus(Long organizationId, String email, InvitationStatus status);
}
