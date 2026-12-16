package io.projectpulse.backend.organization;

import io.projectpulse.backend.auth.CurrentUser;
import io.projectpulse.backend.auth.UserPrincipal;
import io.projectpulse.backend.common.ApiResponse;
import io.projectpulse.backend.organization.dto.InvitationResponse;
import io.projectpulse.backend.organization.dto.InviteMemberRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api")
@Tag(name = "Organization Invitations", description = "Email-based organization invitation and acceptance workflow")
public class InvitationController {

    private final InvitationService invitationService;

    public InvitationController(InvitationService invitationService) {
        this.invitationService = invitationService;
    }

    @PostMapping("/organizations/{orgId}/invitations")
    @Operation(summary = "Create an organization invitation and send invitation email")
    public ResponseEntity<ApiResponse<InvitationResponse>> sendInvitation(
            @PathVariable Long orgId,
            @Valid @RequestBody InviteMemberRequest request,
            @CurrentUser UserPrincipal principal) {
        InvitationResponse response = invitationService.createAndSendInvitation(orgId, request, principal.getId());
        String msg = response.isEmailSent()
                ? "Invitation email sent to " + response.getEmail()
                : "Invitation created (PENDING), but email was not sent: " + response.getEmailMessage();
        return ResponseEntity.ok(ApiResponse.success(msg, response));
    }

    @GetMapping("/organizations/{orgId}/invitations")
    @Operation(summary = "List all invitations for an organization")
    public ResponseEntity<ApiResponse<List<InvitationResponse>>> listInvitations(
            @PathVariable Long orgId,
            @CurrentUser UserPrincipal principal) {
        List<InvitationResponse> list = invitationService.listOrganizationInvitations(orgId, principal.getId());
        return ResponseEntity.ok(ApiResponse.success(list));
    }

    @PostMapping("/organizations/{orgId}/invitations/{invitationId}/resend")
    @Operation(summary = "Resend a pending or expired organization invitation")
    public ResponseEntity<ApiResponse<InvitationResponse>> resendInvitation(
            @PathVariable Long orgId,
            @PathVariable Long invitationId,
            @CurrentUser UserPrincipal principal) {
        InvitationResponse response = invitationService.resendInvitation(orgId, invitationId, principal.getId());
        String msg = response.isEmailSent()
                ? "Invitation email resent to " + response.getEmail()
                : "Invitation updated, but email was not sent: " + response.getEmailMessage();
        return ResponseEntity.ok(ApiResponse.success(msg, response));
    }

    @DeleteMapping("/organizations/{orgId}/invitations/{invitationId}")
    @Operation(summary = "Cancel a pending organization invitation")
    public ResponseEntity<ApiResponse<Void>> cancelInvitation(
            @PathVariable Long orgId,
            @PathVariable Long invitationId,
            @CurrentUser UserPrincipal principal) {
        invitationService.cancelInvitation(orgId, invitationId, principal.getId());
        return ResponseEntity.ok(ApiResponse.success("Invitation cancelled", null));
    }

    @GetMapping("/invitations/{token}")
    @Operation(summary = "Publicly preview an invitation by its token before accepting")
    public ResponseEntity<ApiResponse<InvitationResponse>> previewInvitation(@PathVariable String token) {
        InvitationResponse response = invitationService.getInvitationByToken(token);
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @PostMapping("/invitations/{token}/accept")
    @Operation(summary = "Accept an organization invitation as the authenticated user")
    public ResponseEntity<ApiResponse<InvitationResponse>> acceptInvitation(
            @PathVariable String token,
            @CurrentUser UserPrincipal principal) {
        InvitationResponse response = invitationService.acceptInvitation(token, principal.getId());
        return ResponseEntity.ok(ApiResponse.success("Joined " + response.getOrganizationName() + " successfully", response));
    }
}
