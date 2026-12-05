package io.projectpulse.backend.project;

import io.projectpulse.backend.audit.AuditService;
import io.projectpulse.backend.common.BadRequestException;
import io.projectpulse.backend.common.ResourceNotFoundException;
import io.projectpulse.backend.common.UnauthorizedException;
import io.projectpulse.backend.organization.OrgRole;
import io.projectpulse.backend.organization.Organization;
import io.projectpulse.backend.organization.OrganizationMember;
import io.projectpulse.backend.organization.OrganizationMemberRepository;
import io.projectpulse.backend.organization.OrganizationRepository;
import io.projectpulse.backend.project.dto.*;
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
public class ProjectService {

    private final ProjectRepository projectRepository;
    private final ProjectMemberRepository projectMemberRepository;
    private final OrganizationRepository organizationRepository;
    private final OrganizationMemberRepository orgMemberRepository;
    private final UserRepository userRepository;
    private AuditService auditService;

    public ProjectService(ProjectRepository projectRepository,
                          ProjectMemberRepository projectMemberRepository,
                          OrganizationRepository organizationRepository,
                          OrganizationMemberRepository orgMemberRepository,
                          UserRepository userRepository) {
        this.projectRepository = projectRepository;
        this.projectMemberRepository = projectMemberRepository;
        this.organizationRepository = organizationRepository;
        this.orgMemberRepository = orgMemberRepository;
        this.userRepository = userRepository;
    }

    @Autowired(required = false)
    public void setAuditService(AuditService auditService) {
        this.auditService = auditService;
    }

    @Transactional
    public ProjectResponse createProject(CreateProjectRequest request, Long userId) {
        Organization org = organizationRepository.findById(request.getOrganizationId())
                .orElseThrow(() -> new ResourceNotFoundException("Organization not found"));

        OrganizationMember orgMember = orgMemberRepository.findByOrganizationIdAndUserId(org.getId(), userId)
                .orElseThrow(() -> new UnauthorizedException("You are not a member of this organization"));

        if (orgMember.getRole() != OrgRole.ORGANIZATION_OWNER && orgMember.getRole() != OrgRole.PROJECT_ADMIN) {
            throw new UnauthorizedException("Only organization owners or project administrators can create projects");
        }

        String key = request.getKeyIdentifier().trim().toUpperCase();
        if (projectRepository.existsByOrganizationIdAndKeyIdentifier(org.getId(), key)) {
            throw new BadRequestException("A project with key '" + key + "' already exists in this organization");
        }

        User creator = userRepository.findById(userId).orElseThrow();
        Project project = new Project(org, request.getName().trim(), key, request.getDescription(), creator);
        project = projectRepository.save(project);

        ProjectMember member = new ProjectMember(project, creator, ProjectRole.PROJECT_ADMIN);
        projectMemberRepository.save(member);

        recordAudit(org.getId(), userId, "PROJECT_CREATED", "PROJECT", project.getId(),
                "Created project " + project.getName() + " (" + key + ")");

        return mapToResponse(project, ProjectRole.PROJECT_ADMIN, 1L);
    }

    @Transactional(readOnly = true)
    public List<ProjectResponse> getOrganizationProjects(Long orgId, Long userId) {
        User user = userRepository.findById(userId).orElseThrow();
        boolean isPlatformAdmin = user.getSystemRole() == SystemRole.PLATFORM_ADMIN;

        Optional<OrganizationMember> orgMemberOpt = orgMemberRepository.findByOrganizationIdAndUserId(orgId, userId);
        if (orgMemberOpt.isEmpty() && !isPlatformAdmin) {
            throw new UnauthorizedException("You do not belong to this organization");
        }

        boolean isOrgPrivileged = isPlatformAdmin || (orgMemberOpt.isPresent()
                && (orgMemberOpt.get().getRole() == OrgRole.ORGANIZATION_OWNER || orgMemberOpt.get().getRole() == OrgRole.PROJECT_ADMIN));

        if (isOrgPrivileged) {
            return projectRepository.findByOrganizationId(orgId).stream().map(p -> {
                Optional<ProjectMember> pm = projectMemberRepository.findByProjectIdAndUserId(p.getId(), userId);
                ProjectRole role = pm.map(ProjectMember::getRole).orElse(ProjectRole.PROJECT_ADMIN);
                long memberCount = projectMemberRepository.countByProjectId(p.getId());
                return mapToResponse(p, role, memberCount);
            }).collect(Collectors.toList());
        }

        // Regular MEMBER or VIEWER only sees projects explicitly assigned to them
        return projectMemberRepository.findByUserAndOrganization(userId, orgId).stream()
                .map(pm -> {
                    Project p = pm.getProject();
                    long memberCount = projectMemberRepository.countByProjectId(p.getId());
                    return mapToResponse(p, pm.getRole(), memberCount);
                })
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public ProjectResponse getProjectById(Long projectId, Long userId) {
        Project project = projectRepository.findById(projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found with ID: " + projectId));

        validateProjectAccess(project, userId);

        ProjectRole role = resolveEffectiveRole(project, userId);
        long memberCount = projectMemberRepository.countByProjectId(projectId);

        return mapToResponse(project, role, memberCount);
    }

    @Transactional
    public ProjectResponse updateProject(Long projectId, UpdateProjectRequest request, Long userId) {
        Project project = projectRepository.findById(projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found"));

        validateProjectAdminAccess(project, userId);

        if (request.getName() != null && !request.getName().isBlank()) {
            project.setName(request.getName().trim());
        }
        if (request.getDescription() != null) {
            project.setDescription(request.getDescription().trim());
        }
        if (request.getStatus() != null) {
            project.setStatus(request.getStatus());
        }

        project = projectRepository.save(project);
        long memberCount = projectMemberRepository.countByProjectId(projectId);
        recordAudit(project.getOrganization().getId(), userId, "PROJECT_UPDATED", "PROJECT", projectId,
                "Updated project " + project.getName());
        return mapToResponse(project, ProjectRole.PROJECT_ADMIN, memberCount);
    }

    @Transactional
    public void archiveProject(Long projectId, Long userId) {
        Project project = projectRepository.findById(projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found"));

        validateProjectAdminAccess(project, userId);
        project.setStatus(ProjectStatus.ARCHIVED);
        projectRepository.save(project);
        recordAudit(project.getOrganization().getId(), userId, "PROJECT_ARCHIVED", "PROJECT", projectId,
                "Archived project " + project.getName());
    }

    @Transactional
    public void deleteProject(Long projectId, Long userId) {
        Project project = projectRepository.findById(projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found"));

        validateProjectAdminAccess(project, userId);
        Long orgId = project.getOrganization().getId();
        String name = project.getName();
        projectRepository.delete(project);
        recordAudit(orgId, userId, "PROJECT_DELETED", "PROJECT", projectId, "Deleted project " + name);
    }

    @Transactional(readOnly = true)
    public List<ProjectMemberResponse> getProjectMembers(Long projectId, Long userId) {
        Project project = projectRepository.findById(projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found"));

        validateProjectAccess(project, userId);

        return projectMemberRepository.findByProjectId(projectId).stream().map(pm -> new ProjectMemberResponse(
                pm.getId(),
                pm.getUser().getId(),
                pm.getUser().getEmail(),
                pm.getUser().getFullName(),
                pm.getRole(),
                pm.getAddedAt()
        )).collect(Collectors.toList());
    }

    @Transactional
    public ProjectMemberResponse addProjectMember(Long projectId, AddProjectMemberRequest request, Long requestingUserId) {
        Project project = projectRepository.findById(projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found"));

        validateProjectAdminAccess(project, requestingUserId);

        if (!orgMemberRepository.existsByOrganizationIdAndUserId(project.getOrganization().getId(), request.getUserId())) {
            throw new BadRequestException("Target user must be a member of the organization before joining the project");
        }

        if (projectMemberRepository.existsByProjectIdAndUserId(projectId, request.getUserId())) {
            throw new BadRequestException("User is already a member of this project");
        }

        User user = userRepository.findById(request.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        ProjectMember member = new ProjectMember(project, user, request.getRole());
        member = projectMemberRepository.save(member);

        recordAudit(project.getOrganization().getId(), requestingUserId, "PROJECT_MEMBER_ADDED", "PROJECT", projectId,
                "Added " + user.getEmail() + " to project as " + request.getRole());

        return new ProjectMemberResponse(
                member.getId(),
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                member.getRole(),
                member.getAddedAt()
        );
    }

    @Transactional
    public ProjectMemberResponse updateProjectMemberRole(Long projectId, Long targetUserId, ProjectRole role, Long requestingUserId) {
        Project project = projectRepository.findById(projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found"));

        validateProjectAdminAccess(project, requestingUserId);

        ProjectMember member = projectMemberRepository.findByProjectIdAndUserId(projectId, targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Project member not found"));

        member.setRole(role);
        member = projectMemberRepository.save(member);

        recordAudit(project.getOrganization().getId(), requestingUserId, "PROJECT_MEMBER_ROLE_CHANGED", "PROJECT", projectId,
                "Updated role to " + role + " for user " + targetUserId);

        return new ProjectMemberResponse(
                member.getId(),
                member.getUser().getId(),
                member.getUser().getEmail(),
                member.getUser().getFullName(),
                member.getRole(),
                member.getAddedAt()
        );
    }

    @Transactional
    public void removeProjectMember(Long projectId, Long targetUserId, Long requestingUserId) {
        Project project = projectRepository.findById(projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found"));

        validateProjectAdminAccess(project, requestingUserId);

        ProjectMember member = projectMemberRepository.findByProjectIdAndUserId(projectId, targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Project member not found"));

        projectMemberRepository.delete(member);
        recordAudit(project.getOrganization().getId(), requestingUserId, "PROJECT_MEMBER_REMOVED", "PROJECT", projectId,
                "Removed user " + targetUserId + " from project");
    }

    public void validateProjectAccess(Project project, Long userId) {
        User user = userRepository.findById(userId).orElseThrow();
        if (user.getSystemRole() == SystemRole.PLATFORM_ADMIN) {
            return;
        }

        Optional<OrganizationMember> om = orgMemberRepository.findByOrganizationIdAndUserId(project.getOrganization().getId(), userId);
        if (om.isPresent() && (om.get().getRole() == OrgRole.ORGANIZATION_OWNER || om.get().getRole() == OrgRole.PROJECT_ADMIN)) {
            return;
        }

        if (!projectMemberRepository.existsByProjectIdAndUserId(project.getId(), userId)) {
            throw new UnauthorizedException("You do not have permission to access project: " + project.getName());
        }
    }

    public void validateProjectWriteAccess(Project project, Long userId) {
        User user = userRepository.findById(userId).orElseThrow();
        if (user.getSystemRole() == SystemRole.PLATFORM_ADMIN) {
            return;
        }

        Optional<OrganizationMember> om = orgMemberRepository.findByOrganizationIdAndUserId(project.getOrganization().getId(), userId);
        if (om.isPresent() && (om.get().getRole() == OrgRole.ORGANIZATION_OWNER || om.get().getRole() == OrgRole.PROJECT_ADMIN)) {
            return;
        }

        ProjectMember pm = projectMemberRepository.findByProjectIdAndUserId(project.getId(), userId)
                .orElseThrow(() -> new UnauthorizedException("You do not have permission to access project: " + project.getName()));

        if (pm.getRole() == ProjectRole.VIEWER) {
            throw new UnauthorizedException("Read-only VIEWER members cannot modify or submit data to project: " + project.getName());
        }
    }

    public void validateProjectAdminAccess(Project project, Long userId) {
        User user = userRepository.findById(userId).orElseThrow();
        if (user.getSystemRole() == SystemRole.PLATFORM_ADMIN) {
            return;
        }

        Optional<OrganizationMember> om = orgMemberRepository.findByOrganizationIdAndUserId(project.getOrganization().getId(), userId);
        if (om.isPresent() && (om.get().getRole() == OrgRole.ORGANIZATION_OWNER || om.get().getRole() == OrgRole.PROJECT_ADMIN)) {
            return;
        }

        Optional<ProjectMember> pm = projectMemberRepository.findByProjectIdAndUserId(project.getId(), userId);
        if (pm.isEmpty() || pm.get().getRole() != ProjectRole.PROJECT_ADMIN) {
            throw new UnauthorizedException("Project administrator privileges required");
        }
    }

    private ProjectRole resolveEffectiveRole(Project project, Long userId) {
        Optional<ProjectMember> pm = projectMemberRepository.findByProjectIdAndUserId(project.getId(), userId);
        if (pm.isPresent()) {
            return pm.get().getRole();
        }
        Optional<OrganizationMember> om = orgMemberRepository.findByOrganizationIdAndUserId(project.getOrganization().getId(), userId);
        if (om.isPresent() && (om.get().getRole() == OrgRole.ORGANIZATION_OWNER || om.get().getRole() == OrgRole.PROJECT_ADMIN)) {
            return ProjectRole.PROJECT_ADMIN;
        }
        return null;
    }

    private void recordAudit(Long orgId, Long userId, String action, String entityType, Long entityId, String details) {
        if (auditService != null) {
            auditService.recordAction(orgId, userId, action, entityType, entityId, details, null);
        }
    }

    private ProjectResponse mapToResponse(Project project, ProjectRole role, long memberCount) {
        return new ProjectResponse(
                project.getId(),
                project.getOrganization().getId(),
                project.getOrganization().getName(),
                project.getName(),
                project.getKeyIdentifier(),
                project.getDescription(),
                project.getStatus(),
                project.getCreatedBy().getId(),
                project.getCreatedBy().getFullName(),
                role,
                memberCount,
                project.getCreatedAt(),
                project.getUpdatedAt()
        );
    }
}
