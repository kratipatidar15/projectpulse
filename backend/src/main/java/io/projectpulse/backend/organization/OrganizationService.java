package io.projectpulse.backend.organization;

import io.projectpulse.backend.audit.AuditService;
import io.projectpulse.backend.common.BadRequestException;
import io.projectpulse.backend.common.ResourceNotFoundException;
import io.projectpulse.backend.common.UnauthorizedException;
import io.projectpulse.backend.organization.dto.*;
import io.projectpulse.backend.project.ProjectMember;
import io.projectpulse.backend.project.ProjectMemberRepository;
import io.projectpulse.backend.user.SystemRole;
import io.projectpulse.backend.user.User;
import io.projectpulse.backend.user.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class OrganizationService {

    private final OrganizationRepository organizationRepository;
    private final OrganizationMemberRepository memberRepository;
    private final UserRepository userRepository;
    private ProjectMemberRepository projectMemberRepository;
    private AuditService auditService;

    public OrganizationService(OrganizationRepository organizationRepository,
                               OrganizationMemberRepository memberRepository,
                               UserRepository userRepository) {
        this.organizationRepository = organizationRepository;
        this.memberRepository = memberRepository;
        this.userRepository = userRepository;
    }

    @Autowired(required = false)
    public void setProjectMemberRepository(ProjectMemberRepository projectMemberRepository) {
        this.projectMemberRepository = projectMemberRepository;
    }

    @Autowired(required = false)
    public void setAuditService(AuditService auditService) {
        this.auditService = auditService;
    }

    @Transactional
    public OrgResponse createOrganization(CreateOrgRequest request, Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + userId));

        String slug = generateSlug(request.getName());
        Organization org = new Organization(request.getName().trim(), slug, request.getDescription(), user);
        org = organizationRepository.save(org);

        OrganizationMember member = new OrganizationMember(org, user, OrgRole.ORGANIZATION_OWNER, MemberStatus.ACTIVE);
        memberRepository.save(member);

        recordAudit(org.getId(), userId, "ORG_CREATED", "ORGANIZATION", org.getId(), "Created organization " + org.getName());
        return mapToResponse(org, OrgRole.ORGANIZATION_OWNER, 1L);
    }

    @Transactional(readOnly = true)
    public List<OrgResponse> getUserOrganizations(Long userId) {
        List<OrganizationMember> memberships = memberRepository.findAllByUserIdWithOrg(userId);
        return memberships.stream().map(m -> {
            Organization org = m.getOrganization();
            long count = memberRepository.countByOrganizationId(org.getId());
            return mapToResponse(org, m.getRole(), count);
        }).collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public OrgResponse getOrganizationById(Long orgId, Long userId) {
        Organization org = organizationRepository.findById(orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Organization not found with ID: " + orgId));

        OrganizationMember member = memberRepository.findByOrganizationIdAndUserId(orgId, userId)
                .orElseThrow(() -> new UnauthorizedException("You are not a member of this organization"));

        long count = memberRepository.countByOrganizationId(orgId);
        return mapToResponse(org, member.getRole(), count);
    }

    @Transactional
    public OrgResponse updateOrganization(Long orgId, UpdateOrgRequest request, Long requestingUserId) {
        Organization org = organizationRepository.findById(orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Organization not found with ID: " + orgId));

        OrganizationMember requester = memberRepository.findByOrganizationIdAndUserId(orgId, requestingUserId)
                .orElseThrow(() -> new UnauthorizedException("You are not a member of this organization"));

        if (requester.getRole() != OrgRole.ORGANIZATION_OWNER) {
            throw new UnauthorizedException("Only organization owners can update organization details");
        }

        if (request.getName() != null && !request.getName().isBlank()) {
            org.setName(request.getName().trim());
        }
        if (request.getDescription() != null) {
            org.setDescription(request.getDescription().trim());
        }
        org = organizationRepository.save(org);

        long count = memberRepository.countByOrganizationId(orgId);
        recordAudit(orgId, requestingUserId, "ORG_UPDATED", "ORGANIZATION", orgId, "Updated organization " + org.getName());
        return mapToResponse(org, requester.getRole(), count);
    }

    @Transactional(readOnly = true)
    public List<OrgMemberResponse> getOrganizationMembers(Long orgId, Long userId) {
        if (!memberRepository.existsByOrganizationIdAndUserId(orgId, userId)) {
            User user = userRepository.findById(userId).orElseThrow();
            if (user.getSystemRole() != SystemRole.PLATFORM_ADMIN) {
                throw new UnauthorizedException("Access denied to organization members");
            }
        }

        return memberRepository.findByOrganizationId(orgId).stream().map(this::mapToMemberResponse)
                .collect(Collectors.toList());
    }

    @Transactional
    public OrgMemberResponse inviteMember(Long orgId, InviteMemberRequest request, Long requestingUserId) {
        OrganizationMember requester = memberRepository.findByOrganizationIdAndUserId(orgId, requestingUserId)
                .orElseThrow(() -> new UnauthorizedException("You are not authorized to invite members to this organization"));

        if (requester.getRole() != OrgRole.ORGANIZATION_OWNER && requester.getRole() != OrgRole.PROJECT_ADMIN) {
            throw new UnauthorizedException("Only organization owners or project administrators can invite members");
        }

        if (request.getRole() == OrgRole.ORGANIZATION_OWNER && requester.getRole() != OrgRole.ORGANIZATION_OWNER) {
            throw new UnauthorizedException("Only an organization owner can assign the ORGANIZATION_OWNER role");
        }

        Organization org = organizationRepository.findById(orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Organization not found"));

        String normalizedEmail = request.getEmail().trim().toLowerCase();
        User targetUser = userRepository.findByEmail(normalizedEmail)
                .orElseGet(() -> {
                    User newUser = new User(
                            normalizedEmail,
                            "", // Pending invite until user registers and sets password
                            normalizedEmail.split("@")[0],
                            SystemRole.MEMBER
                    );
                    return userRepository.save(newUser);
                });

        Optional<OrganizationMember> existing = memberRepository.findByOrganizationIdAndUserId(orgId, targetUser.getId());
        if (existing.isPresent()) {
            throw new BadRequestException("User is already a member of this organization");
        }

        MemberStatus initialStatus = (targetUser.getPasswordHash() == null || targetUser.getPasswordHash().isBlank())
                ? MemberStatus.INVITED
                : MemberStatus.ACTIVE;

        OrganizationMember newMember = new OrganizationMember(
                org,
                targetUser,
                request.getRole(),
                initialStatus
        );
        newMember = memberRepository.save(newMember);

        recordAudit(orgId, requestingUserId, "ORG_MEMBER_INVITED", "USER", targetUser.getId(),
                "Invited " + targetUser.getEmail() + " as " + request.getRole());

        return mapToMemberResponse(newMember);
    }

    @Transactional
    public OrgMemberResponse updateMemberRole(Long orgId, Long targetUserId, OrgRole newRole, Long requestingUserId) {
        OrganizationMember requester = memberRepository.findByOrganizationIdAndUserId(orgId, requestingUserId)
                .orElseThrow(() -> new UnauthorizedException("Unauthorized"));

        if (requester.getRole() != OrgRole.ORGANIZATION_OWNER) {
            throw new UnauthorizedException("Only organization owners can change member roles");
        }

        OrganizationMember target = memberRepository.findByOrganizationIdAndUserId(orgId, targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Member not found"));

        if (target.getRole() == OrgRole.ORGANIZATION_OWNER && newRole != OrgRole.ORGANIZATION_OWNER) {
            throw new BadRequestException("Cannot demote the organization owner");
        }

        target.setRole(newRole);
        target = memberRepository.save(target);

        recordAudit(orgId, requestingUserId, "ORG_MEMBER_ROLE_CHANGED", "USER", targetUserId,
                "Updated role to " + newRole + " for " + target.getUser().getEmail());

        return mapToMemberResponse(target);
    }

    @Transactional
    public void removeMember(Long orgId, Long targetUserId, Long requestingUserId) {
        OrganizationMember requester = memberRepository.findByOrganizationIdAndUserId(orgId, requestingUserId)
                .orElseThrow(() -> new UnauthorizedException("Unauthorized"));

        if (requester.getRole() != OrgRole.ORGANIZATION_OWNER) {
            throw new UnauthorizedException("Only organization owners can remove members");
        }

        OrganizationMember target = memberRepository.findByOrganizationIdAndUserId(orgId, targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Member not found"));

        if (target.getRole() == OrgRole.ORGANIZATION_OWNER) {
            throw new BadRequestException("Cannot remove the organization owner");
        }

        // Remove user's project memberships within this organization as well
        if (projectMemberRepository != null) {
            List<ProjectMember> projectMemberships = projectMemberRepository.findByUserAndOrganization(targetUserId, orgId);
            if (!projectMemberships.isEmpty()) {
                projectMemberRepository.deleteAll(projectMemberships);
            }
        }

        String removedEmail = target.getUser().getEmail();
        memberRepository.delete(target);
        recordAudit(orgId, requestingUserId, "ORG_MEMBER_REMOVED", "USER", targetUserId, "Removed member " + removedEmail);
    }

    public OrganizationMember requireMembership(Long orgId, Long userId) {
        return memberRepository.findByOrganizationIdAndUserId(orgId, userId)
                .orElseThrow(() -> new UnauthorizedException("You are not a member of organization ID: " + orgId));
    }

    private void recordAudit(Long orgId, Long userId, String action, String entityType, Long entityId, String details) {
        if (auditService != null) {
            auditService.recordAction(orgId, userId, action, entityType, entityId, details, null);
        }
    }

    private OrgMemberResponse mapToMemberResponse(OrganizationMember m) {
        return new OrgMemberResponse(
                m.getId(),
                m.getUser().getId(),
                m.getUser().getEmail(),
                m.getUser().getFullName(),
                m.getRole(),
                m.getStatus(),
                m.getJoinedAt()
        );
    }

    private OrgResponse mapToResponse(Organization org, OrgRole role, long memberCount) {
        return new OrgResponse(
                org.getId(),
                org.getName(),
                org.getSlug(),
                org.getDescription(),
                org.getOwner().getId(),
                org.getOwner().getFullName(),
                role,
                memberCount,
                org.getCreatedAt()
        );
    }

    private String generateSlug(String baseName) {
        String clean = baseName.toLowerCase().replaceAll("[^a-z0-9]", "-").replaceAll("-+", "-");
        if (clean.startsWith("-")) clean = clean.substring(1);
        if (clean.endsWith("-")) clean = clean.substring(0, clean.length() - 1);
        if (clean.isEmpty()) clean = "org";

        String candidate = clean;
        int count = 1;
        while (organizationRepository.existsBySlug(candidate)) {
            candidate = clean + "-" + count;
            count++;
        }
        return candidate;
    }
}
