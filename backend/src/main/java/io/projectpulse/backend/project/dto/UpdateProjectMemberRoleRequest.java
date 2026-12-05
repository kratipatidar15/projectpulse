package io.projectpulse.backend.project.dto;

import io.projectpulse.backend.project.ProjectRole;
import jakarta.validation.constraints.NotNull;

public class UpdateProjectMemberRoleRequest {

    @NotNull(message = "Role is required")
    private ProjectRole role;

    public UpdateProjectMemberRoleRequest() {}

    public UpdateProjectMemberRoleRequest(ProjectRole role) {
        this.role = role;
    }

    public ProjectRole getRole() {
        return role;
    }

    public void setRole(ProjectRole role) {
        this.role = role;
    }
}

