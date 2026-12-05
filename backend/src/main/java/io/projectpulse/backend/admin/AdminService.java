package io.projectpulse.backend.admin;

import io.projectpulse.backend.activity.ActivityRepository;
import io.projectpulse.backend.admin.dto.AdminOrgResponse;
import io.projectpulse.backend.admin.dto.AdminStatsResponse;
import io.projectpulse.backend.admin.dto.AdminUserResponse;
import io.projectpulse.backend.audit.AuditLog;
import io.projectpulse.backend.audit.AuditLogRepository;
import io.projectpulse.backend.audit.AuditService;
import io.projectpulse.backend.blockchain.BlockchainRecordRepository;
import io.projectpulse.backend.common.ResourceNotFoundException;
import io.projectpulse.backend.organization.OrganizationMemberRepository;
import io.projectpulse.backend.organization.OrganizationRepository;
import io.projectpulse.backend.project.ProjectRepository;
import io.projectpulse.backend.user.User;
import io.projectpulse.backend.user.UserRepository;
import io.projectpulse.backend.user.UserStatus;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Service
public class AdminService {

    private final UserRepository userRepository;
    private final OrganizationRepository organizationRepository;
    private final ProjectRepository projectRepository;
    private final ActivityRepository activityRepository;
    private final BlockchainRecordRepository blockchainRecordRepository;
    private final AuditLogRepository auditLogRepository;
    private OrganizationMemberRepository organizationMemberRepository;
    private AuditService auditService;

    public AdminService(UserRepository userRepository,
                        OrganizationRepository organizationRepository,
                        ProjectRepository projectRepository,
                        ActivityRepository activityRepository,
                        BlockchainRecordRepository blockchainRecordRepository,
                        AuditLogRepository auditLogRepository) {
        this.userRepository = userRepository;
        this.organizationRepository = organizationRepository;
        this.projectRepository = projectRepository;
        this.activityRepository = activityRepository;
        this.blockchainRecordRepository = blockchainRecordRepository;
        this.auditLogRepository = auditLogRepository;
    }

    @Autowired(required = false)
    public void setOrganizationMemberRepository(OrganizationMemberRepository organizationMemberRepository) {
        this.organizationMemberRepository = organizationMemberRepository;
    }

    @Autowired(required = false)
    public void setAuditService(AuditService auditService) {
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public AdminStatsResponse getSystemStats() {
        return new AdminStatsResponse(
                userRepository.count(),
                organizationRepository.count(),
                projectRepository.count(),
                activityRepository.count(),
                blockchainRecordRepository.count()
        );
    }

    @Transactional(readOnly = true)
    public List<AdminUserResponse> getAllUsers() {
        return userRepository.findAll().stream().map(u -> new AdminUserResponse(
                u.getId(),
                u.getEmail(),
                u.getFullName(),
                u.getSystemRole(),
                u.getStatus(),
                u.getCreatedAt()
        )).collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<AdminOrgResponse> getAllOrganizations() {
        return organizationRepository.findAll().stream().map(o -> {
            long memberCount = organizationMemberRepository != null
                    ? organizationMemberRepository.countByOrganizationId(o.getId())
                    : 0L;
            return new AdminOrgResponse(
                    o.getId(),
                    o.getName(),
                    o.getSlug(),
                    o.getDescription(),
                    o.getStatus(),
                    o.getOwner() != null ? o.getOwner().getId() : null,
                    o.getOwner() != null ? o.getOwner().getEmail() : null,
                    o.getOwner() != null ? o.getOwner().getFullName() : null,
                    memberCount,
                    o.getCreatedAt()
            );
        }).collect(Collectors.toList());
    }

    @Transactional
    public void updateUserStatus(Long userId, UserStatus status) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + userId));
        user.setStatus(status);
        userRepository.save(user);
        if (auditService != null) {
            auditService.recordAction(null, userId, "ADMIN_USER_STATUS_UPDATED", "USER", userId,
                    "Updated account status to " + status + " for " + user.getEmail(), null);
        }
    }

    @Transactional(readOnly = true)
    public List<AuditLog> getAuditLogs() {
        return auditLogRepository.findTop20ByOrderByCreatedAtDesc();
    }
}
