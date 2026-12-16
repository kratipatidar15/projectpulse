package io.projectpulse.backend.organization.dto;

import io.projectpulse.backend.organization.InvitationStatus;
import io.projectpulse.backend.organization.OrgRole;
import java.time.Instant;

public class InvitationResponse {
    private Long id;
    private Long organizationId;
    private String organizationName;
    private String invitedByName;
    private String invitedByEmail;
    private String email;
    private OrgRole role;
    private InvitationStatus status;
    private Instant expiresAt;
    private Instant acceptedAt;
    private Instant createdAt;
    private boolean emailSent;
    private String emailMessage;

    public InvitationResponse() {}

    public InvitationResponse(Long id, Long organizationId, String organizationName, String invitedByName,
                              String invitedByEmail, String email, OrgRole role, InvitationStatus status,
                              Instant expiresAt, Instant acceptedAt, Instant createdAt,
                              boolean emailSent, String emailMessage) {
        this.id = id;
        this.organizationId = organizationId;
        this.organizationName = organizationName;
        this.invitedByName = invitedByName;
        this.invitedByEmail = invitedByEmail;
        this.email = email;
        this.role = role;
        this.status = status;
        this.expiresAt = expiresAt;
        this.acceptedAt = acceptedAt;
        this.createdAt = createdAt;
        this.emailSent = emailSent;
        this.emailMessage = emailMessage;
    }

    public Long getId() { return id; }
    public Long getOrganizationId() { return organizationId; }
    public String getOrganizationName() { return organizationName; }
    public String getInvitedByName() { return invitedByName; }
    public String getInvitedByEmail() { return invitedByEmail; }
    public String getEmail() { return email; }
    public OrgRole getRole() { return role; }
    public InvitationStatus getStatus() { return status; }
    public Instant getExpiresAt() { return expiresAt; }
    public Instant getAcceptedAt() { return acceptedAt; }
    public Instant getCreatedAt() { return createdAt; }
    public boolean isEmailSent() { return emailSent; }
    public String getEmailMessage() { return emailMessage; }
}
