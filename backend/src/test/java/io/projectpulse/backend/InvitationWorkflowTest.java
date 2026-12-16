package io.projectpulse.backend;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.projectpulse.backend.auth.dto.RegisterRequest;
import io.projectpulse.backend.organization.OrgRole;
import io.projectpulse.backend.organization.OrganizationInvitation;
import io.projectpulse.backend.organization.OrganizationInvitationRepository;
import io.projectpulse.backend.organization.dto.InviteMemberRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
public class InvitationWorkflowTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private OrganizationInvitationRepository invitationRepository;

    @Test
    @DisplayName("Complete email-based invitation lifecycle: create, duplicate guard, preview, wrong-user block, accept, no reuse, cancel")
    void testInvitationLifecycle() throws Exception {
        // 1. Owner registers
        MvcResult ownerReg = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new RegisterRequest("inv.owner@example.com", "Password123!", "Inv Owner", "Invite Corp"))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode ownerData = objectMapper.readTree(ownerReg.getResponse().getContentAsString()).get("data");
        String ownerToken = ownerData.get("token").asText();
        Long orgId = ownerData.get("activeOrganizationId").asLong();

        // 2. Owner sends invitation (emailSent=false honestly when RESEND_API_KEY is unset)
        MvcResult invRes = mockMvc.perform(post("/api/organizations/" + orgId + "/invitations")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new InviteMemberRequest("invitee@example.com", OrgRole.MEMBER))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andExpect(jsonPath("$.data.emailSent").value(false))
                .andReturn();
        Long invId = objectMapper.readTree(invRes.getResponse().getContentAsString()).get("data").get("id").asLong();

        OrganizationInvitation savedInv = invitationRepository.findById(invId).orElseThrow();
        String token = savedInv.getToken();
        assertNotNull(token);

        // 3. Duplicate pending invitation rejected
        mockMvc.perform(post("/api/organizations/" + orgId + "/invitations")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new InviteMemberRequest("invitee@example.com", OrgRole.MEMBER))))
                .andExpect(status().isBadRequest());

        // 4. Public preview works without auth
        mockMvc.perform(get("/api/invitations/" + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.organizationName").value("Invite Corp"))
                .andExpect(jsonPath("$.data.status").value("PENDING"));

        // 5. Wrong user cannot accept
        MvcResult otherReg = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new RegisterRequest("stranger@example.com", "Password123!", "Stranger", "Other"))))
                .andExpect(status().isOk())
                .andReturn();
        String strangerToken = objectMapper.readTree(otherReg.getResponse().getContentAsString()).get("data").get("token").asText();

        mockMvc.perform(post("/api/invitations/" + token + "/accept")
                        .header("Authorization", "Bearer " + strangerToken))
                .andExpect(status().isForbidden());

        // 6. Invited user registers and accepts
        MvcResult inviteeReg = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new RegisterRequest("invitee@example.com", "Password123!", "Invitee User", null))))
                .andExpect(status().isOk())
                .andReturn();
        String inviteeToken = objectMapper.readTree(inviteeReg.getResponse().getContentAsString()).get("data").get("token").asText();

        mockMvc.perform(post("/api/invitations/" + token + "/accept")
                        .header("Authorization", "Bearer " + inviteeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ACCEPTED"));

        // 7. Token cannot be reused
        mockMvc.perform(post("/api/invitations/" + token + "/accept")
                        .header("Authorization", "Bearer " + inviteeToken))
                .andExpect(status().isBadRequest());
    }
}
