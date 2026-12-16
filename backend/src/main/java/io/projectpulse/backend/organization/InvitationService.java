package io.projectpulse.backend.organization;

import io.projectpulse.backend.audit.AuditService;
import io.projectpulse.backend.common.BadRequestException;
import io.projectpulse.backend.common.ResourceNotFoundException;
import io.projectpulse.backend.common.UnauthorizedException;
import io.projectpulse.backend.organization.dto.InvitationResponse;
import io.projectpulse.backend.organization.dto.InviteMemberRequest;
import io.projectpulse.backend.user.User;
import io.projectpulse.backend.user.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class InvitationService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final long INVITATION_TTL_DAYS = 7;

    private final OrganizationInvitationRepository invitationRepository;
    private final OrganizationRepository organizationRepository;
    private final OrganizationMemberRepository memberRepository;
    private final UserRepository userRepository;
    private final EmailService emailService;
    private AuditService auditService;

    @Value("${FRONTEND_URL:http://localhost:5173}")
    private String frontendUrl;

    public InvitationService(OrganizationInvitationRepository invitationRepository,
                             OrganizationRepository organizationRepository,
                             OrganizationMemberRepository memberRepository,
                             UserRepository userRepository,
                             EmailService emailService) {
        this.invitationRepository = invitationRepository;
        this.organizationRepository = organizationRepository;
        this.memberRepository = memberRepository;
        this.userRepository = userRepository;
        this.emailService = emailService;
    }

    @Autowired(required = false)
    public void setAuditService(AuditService auditService) {
        this.auditService = auditService;
    }

    @Transactional
    public InvitationResponse createAndSendInvitation(Long orgId, InviteMemberRequest request, Long requestingUserId) {
        OrganizationMember requester = memberRepository.findByOrganizationIdAndUserId(orgId, requestingUserId)
                .orElseThrow(() -> new UnauthorizedException("You are not a member of this organization"));

        if (requester.getRole() != OrgRole.ORGANIZATION_OWNER && requester.getRole() != OrgRole.PROJECT_ADMIN) {
            throw new UnauthorizedException("Only organization owners or project administrators can send invitations");
        }
        if (request.getRole() == OrgRole.ORGANIZATION_OWNER && requester.getRole() != OrgRole.ORGANIZATION_OWNER) {
            throw new UnauthorizedException("Only an organization owner can invite another organization owner");
        }

        Organization org = organizationRepository.findById(orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Organization not found"));
        User inviter = requester.getUser();
        String normalizedEmail = request.getEmail().trim().toLowerCase();

        // Check if already a member
        Optional<User> existingUser = userRepository.findByEmail(normalizedEmail);
        if (existingUser.isPresent() && memberRepository.existsByOrganizationIdAndUserId(orgId, existingUser.get().getId())) {
            throw new BadRequestException("This user is already a member of " + org.getName());
        }

        // Prevent duplicate active pending invitation
        Optional<OrganizationInvitation> existingPending = invitationRepository
                .findByOrganizationIdAndEmailAndStatus(orgId, normalizedEmail, InvitationStatus.PENDING);
        if (existingPending.isPresent()) {
            OrganizationInvitation pending = existingPending.get();
            if (pending.getExpiresAt().isAfter(Instant.now())) {
                throw new BadRequestException("A pending invitation already exists for " + normalizedEmail + ". Use Resend if needed.");
            }
            pending.setStatus(InvitationStatus.EXPIRED);
            invitationRepository.save(pending);
        }

        String token = generateSecureToken();
        Instant expiresAt = Instant.now().plus(INVITATION_TTL_DAYS, ChronoUnit.DAYS);
        OrganizationInvitation invitation = new OrganizationInvitation(
                org, inviter, normalizedEmail, request.getRole(), token, expiresAt
        );
        invitation = invitationRepository.save(invitation);

        EmailService.EmailResult emailResult = emailService.sendInvitationEmail(
                normalizedEmail,
                org.getName(),
                inviter.getFullName(),
                inviter.getEmail(),
                request.getRole().name(),
                buildAcceptUrl(token)
        );

        recordAudit(orgId, requestingUserId, "ORG_INVITATION_CREATED", "INVITATION", invitation.getId(),
                "Invited " + normalizedEmail + " as " + request.getRole() + " (emailSent=" + emailResult.sent() + ")");

        return mapToResponse(invitation, emailResult.sent(), emailResult.message());
    }

    @Transactional
    public List<InvitationResponse> listOrganizationInvitations(Long orgId, Long requestingUserId) {
        if (!memberRepository.existsByOrganizationIdAndUserId(orgId, requestingUserId)) {
            throw new UnauthorizedException("Access denied to organization invitations");
        }
        Instant now = Instant.now();
        return invitationRepository.findByOrganizationIdOrderByCreatedAtDesc(orgId).stream()
                .map(inv -> {
                    if (inv.getStatus() == InvitationStatus.PENDING && inv.getExpiresAt().isBefore(now)) {
                        inv.setStatus(InvitationStatus.EXPIRED);
                        invitationRepository.save(inv);
                    }
                    return mapToResponse(inv, false, null);
                })
                .collect(Collectors.toList());
    }

    @Transactional
    public InvitationResponse resendInvitation(Long orgId, Long invitationId, Long requestingUserId) {
        OrganizationMember requester = memberRepository.findByOrganizationIdAndUserId(orgId, requestingUserId)
                .orElseThrow(() -> new UnauthorizedException("Unauthorized"));
        if (requester.getRole() != OrgRole.ORGANIZATION_OWNER && requester.getRole() != OrgRole.PROJECT_ADMIN) {
            throw new UnauthorizedException("Only organization owners or project administrators can resend invitations");
        }

        OrganizationInvitation inv = invitationRepository.findById(invitationId)
                .orElseThrow(() -> new ResourceNotFoundException("Invitation not found"));
        if (!inv.getOrganization().getId().equals(orgId)) {
            throw new UnauthorizedException("Invitation does not belong to this organization");
        }
        if (inv.getStatus() == InvitationStatus.ACCEPTED || inv.getStatus() == InvitationStatus.CANCELLED) {
            throw new BadRequestException("Cannot resend an invitation that is already " + inv.getStatus());
        }

        inv.setToken(generateSecureToken());
        inv.setStatus(InvitationStatus.PENDING);
        inv.setExpiresAt(Instant.now().plus(INVITATION_TTL_DAYS, ChronoUnit.DAYS));
        inv = invitationRepository.save(inv);

        EmailService.EmailResult emailResult = emailService.sendInvitationEmail(
                inv.getEmail(),
                inv.getOrganization().getName(),
                requester.getUser().getFullName(),
                requester.getUser().getEmail(),
                inv.getRole().name(),
                buildAcceptUrl(inv.getToken())
        );

        recordAudit(orgId, requestingUserId, "ORG_INVITATION_RESENT", "INVITATION", inv.getId(),
                "Resent invitation to " + inv.getEmail() + " (emailSent=" + emailResult.sent() + ")");

        return mapToResponse(inv, emailResult.sent(), emailResult.message());
    }

    @Transactional
    public void cancelInvitation(Long orgId, Long invitationId, Long requestingUserId) {
        OrganizationMember requester = memberRepository.findByOrganizationIdAndUserId(orgId, requestingUserId)
                .orElseThrow(() -> new UnauthorizedException("Unauthorized"));
        if (requester.getRole() != OrgRole.ORGANIZATION_OWNER && requester.getRole() != OrgRole.PROJECT_ADMIN) {
            throw new UnauthorizedException("Only organization owners or project administrators can cancel invitations");
        }

        OrganizationInvitation inv = invitationRepository.findById(invitationId)
                .orElseThrow(() -> new ResourceNotFoundException("Invitation not found"));
        if (!inv.getOrganization().getId().equals(orgId)) {
            throw new UnauthorizedException("Invitation does not belong to this organization");
        }
        if (inv.getStatus() == InvitationStatus.ACCEPTED) {
            throw new BadRequestException("Cannot cancel an already accepted invitation");
        }

        inv.setStatus(InvitationStatus.CANCELLED);
        invitationRepository.save(inv);
        recordAudit(orgId, requestingUserId, "ORG_INVITATION_CANCELLED", "INVITATION", inv.getId(),
                "Cancelled invitation for " + inv.getEmail());
    }

    @Transactional
    public InvitationResponse getInvitationByToken(String token) {
        OrganizationInvitation inv = invitationRepository.findByToken(token)
                .orElseThrow(() -> new ResourceNotFoundException("Invitation not found or invalid"));
        if (inv.getStatus() == InvitationStatus.PENDING && inv.getExpiresAt().isBefore(Instant.now())) {
            inv.setStatus(InvitationStatus.EXPIRED);
            invitationRepository.save(inv);
        }
        return mapToResponse(inv, false, null);
    }

    @Transactional
    public InvitationResponse acceptInvitation(String token, Long userId) {
        OrganizationInvitation inv = invitationRepository.findByToken(token)
                .orElseThrow(() -> new ResourceNotFoundException("Invitation not found or invalid"));

        if (inv.getStatus() == InvitationStatus.PENDING && inv.getExpiresAt().isBefore(Instant.now())) {
            inv.setStatus(InvitationStatus.EXPIRED);
            invitationRepository.save(inv);
        }

        if (inv.getStatus() != InvitationStatus.PENDING) {
            throw new BadRequestException("This invitation is " + inv.getStatus().name() + " and cannot be used.");
        }

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        if (!user.getEmail().equalsIgnoreCase(inv.getEmail())) {
            throw new UnauthorizedException("This invitation was sent to " + inv.getEmail()
                    + ". Please sign in with that email address to accept.");
        }

        if (!memberRepository.existsByOrganizationIdAndUserId(inv.getOrganization().getId(), userId)) {
            OrganizationMember member = new OrganizationMember(
                    inv.getOrganization(), user, inv.getRole(), MemberStatus.ACTIVE
            );
            memberRepository.save(member);
        }

        inv.setStatus(InvitationStatus.ACCEPTED);
        inv.setAcceptedAt(Instant.now());
        inv = invitationRepository.save(inv);

        recordAudit(inv.getOrganization().getId(), userId, "ORG_INVITATION_ACCEPTED", "INVITATION", inv.getId(),
                user.getEmail() + " accepted invitation as " + inv.getRole());

        return mapToResponse(inv, false, "Invitation accepted");
    }

    private String buildAcceptUrl(String token) {
        String base = frontendUrl.endsWith("/") ? frontendUrl.substring(0, frontendUrl.length() - 1) : frontendUrl;
        return base + "/accept-invitation?token=" + token;
    }

    private String generateSecureToken() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    private void recordAudit(Long orgId, Long userId, String action, String entityType, Long entityId, String details) {
        if (auditService != null) {
            auditService.recordAction(orgId, userId, action, entityType, entityId, details, null);
        }
    }

    private InvitationResponse mapToResponse(OrganizationInvitation inv, boolean emailSent, String emailMessage) {
        return new InvitationResponse(
                inv.getId(),
                inv.getOrganization().getId(),
                inv.getOrganization().getName(),
                inv.getInvitedBy().getFullName(),
                inv.getInvitedBy().getEmail(),
                inv.getEmail(),
                inv.getRole(),
                inv.getStatus(),
                inv.getExpiresAt(),
                inv.getAcceptedAt(),
                inv.getCreatedAt(),
                emailSent,
                emailMessage
        );
    }
}
