package io.projectpulse.backend.organization.dto;

import io.projectpulse.backend.organization.OrgRole;
import jakarta.validation.constraints.NotNull;

public class UpdateOrgMemberRoleRequest {

    @NotNull(message = "Role is required")
    private OrgRole role;

    public UpdateOrgMemberRoleRequest() {}

    public UpdateOrgMemberRoleRequest(OrgRole role) {
        this.role = role;
    }

    public OrgRole getRole() {
        return role;
    }

    public void setRole(OrgRole role) {
        this.role = role;
    }
}

