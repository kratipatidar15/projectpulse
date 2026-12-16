package io.projectpulse.backend.organization;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;

@Service
public class EmailService {

    private static final Logger logger = LoggerFactory.getLogger(EmailService.class);

    @Value("${RESEND_API_KEY:}")
    private String resendApiKey;

    @Value("${EMAIL_FROM:ProjectPulse <onboarding@resend.dev>}")
    private String emailFrom;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(8))
            .build();

    private final ObjectMapper objectMapper;

    public EmailService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public boolean isConfigured() {
        return resendApiKey != null && !resendApiKey.isBlank();
    }

    public EmailResult sendInvitationEmail(String toEmail,
                                           String organizationName,
                                           String inviterName,
                                           String inviterEmail,
                                           String role,
                                           String acceptUrl) {
        if (!isConfigured()) {
            logger.warn("Email provider not configured (RESEND_API_KEY missing). Invitation email to {} was NOT sent.", toEmail);
            return new EmailResult(false, "Email provider not configured on server (RESEND_API_KEY missing).");
        }

        try {
            String subject = "You're invited to join " + organizationName + " on ProjectPulse";
            String html = """
                    <div style="font-family: Arial, sans-serif; max-width: 560px; margin: 0 auto; padding: 24px; border: 1px solid #e2e8f0; border-radius: 10px;">
                      <h2 style="color: #4f46e5; margin-top: 0;">ProjectPulse Invitation</h2>
                      <p>Hello,</p>
                      <p><strong>%s</strong> (%s) has invited you to join the <strong>%s</strong> workspace on <strong>ProjectPulse</strong> as <strong>%s</strong>.</p>
                      <p style="margin: 24px 0;">
                        <a href="%s" style="background: #4f46e5; color: #ffffff; padding: 12px 22px; text-decoration: none; border-radius: 6px; font-weight: bold; display: inline-block;">
                          Accept Invitation
                        </a>
                      </p>
                      <p style="font-size: 13px; color: #475569;">If the button does not work, copy and paste this link into your browser:<br/>
                      <a href="%s">%s</a></p>
                      <p style="font-size: 12px; color: #64748b; margin-top: 24px;">This invitation expires in 7 days and can only be used once.</p>
                    </div>
                    """.formatted(
                    escapeHtml(inviterName),
                    escapeHtml(inviterEmail),
                    escapeHtml(organizationName),
                    escapeHtml(role),
                    acceptUrl,
                    acceptUrl,
                    acceptUrl
            );

            Map<String, Object> body = Map.of(
                    "from", emailFrom,
                    "to", List.of(toEmail),
                    "subject", subject,
                    "html", html
            );

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create("https://api.resend.com/emails"))
                    .header("Authorization", "Bearer " + resendApiKey.trim())
                    .header("Content-Type", "application/json")
                    .timeout(Duration.ofSeconds(10))
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                logger.info("Invitation email sent successfully to {} for organization {}", toEmail, organizationName);
                return new EmailResult(true, "Invitation email sent to " + toEmail);
            }
            logger.error("Resend API error (HTTP {}): {}", response.statusCode(), response.body());
            return new EmailResult(false, "Email provider returned HTTP " + response.statusCode());
        } catch (Exception ex) {
            logger.error("Failed to send invitation email to {}: {}", toEmail, ex.getMessage());
            return new EmailResult(false, "Failed to send email: " + ex.getMessage());
        }
    }

    private String escapeHtml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    public record EmailResult(boolean sent, String message) {}
}
