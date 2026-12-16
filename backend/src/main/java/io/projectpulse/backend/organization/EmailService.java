package io.projectpulse.backend.organization;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Properties;

@Service
public class EmailService {

    private static final Logger logger = LoggerFactory.getLogger(EmailService.class);

    @Value("${SMTP_HOST:smtp.gmail.com}")
    private String smtpHost;

    @Value("${SMTP_PORT:587}")
    private int smtpPort;

    @Value("${SMTP_USERNAME:}")
    private String smtpUsername;

    @Value("${SMTP_PASSWORD:}")
    private String smtpPassword;

    @Value("${BREVO_API_KEY:}")
    private String brevoApiKey;

    @Value("${RESEND_API_KEY:}")
    private String resendApiKey;

    @Value("${EMAIL_FROM:}")
    private String emailFrom;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(8))
            .build();

    private final ObjectMapper objectMapper;

    public EmailService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public boolean isBrevoConfigured() {
        return brevoApiKey != null && !brevoApiKey.isBlank()
                && emailFrom != null && !emailFrom.isBlank();
    }

    public boolean isSmtpConfigured() {
        return smtpUsername != null && !smtpUsername.isBlank()
                && smtpPassword != null && !smtpPassword.isBlank();
    }

    public boolean isResendConfigured() {
        return resendApiKey != null && !resendApiKey.isBlank();
    }

    public boolean isConfigured() {
        return isBrevoConfigured() || isResendConfigured() || isSmtpConfigured();
    }

    public EmailResult sendInvitationEmail(String toEmail,
                                           String organizationName,
                                           String inviterName,
                                           String inviterEmail,
                                           String role,
                                           String acceptUrl) {
        if (!isConfigured()) {
            logger.warn("Email provider not configured (BREVO_API_KEY/RESEND_API_KEY/SMTP missing). Invitation email to {} was NOT sent.", toEmail);
            return new EmailResult(false, "Email provider not configured on server (set BREVO_API_KEY & EMAIL_FROM).");
        }

        String subject = "You're invited to join " + organizationName + " on ProjectPulse";
        String html = buildInvitationHtml(inviterName, inviterEmail, organizationName, role, acceptUrl);

        if (isBrevoConfigured()) {
            return sendViaBrevo(toEmail, subject, html);
        }
        if (isResendConfigured()) {
            return sendViaResend(toEmail, subject, html);
        }
        return sendViaSmtp(toEmail, subject, html);
    }

    private EmailResult sendViaBrevo(String toEmail, String subject, String html) {
        try {
            String rawFrom = emailFrom.trim();
            String senderEmail = rawFrom;
            String senderName = "ProjectPulse";
            if (rawFrom.contains("<") && rawFrom.contains(">")) {
                int lt = rawFrom.indexOf('<');
                int gt = rawFrom.indexOf('>');
                senderName = rawFrom.substring(0, lt).trim();
                senderEmail = rawFrom.substring(lt + 1, gt).trim();
            }

            Map<String, Object> body = Map.of(
                    "sender", Map.of("name", senderName.isEmpty() ? "ProjectPulse" : senderName, "email", senderEmail),
                    "to", List.of(Map.of("email", toEmail)),
                    "subject", subject,
                    "htmlContent", html
            );

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create("https://api.brevo.com/v3/smtp/email"))
                    .header("api-key", brevoApiKey.trim())
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .timeout(Duration.ofSeconds(10))
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                logger.info("Invitation email sent via Brevo HTTPS API to {}", toEmail);
                return new EmailResult(true, "Invitation email sent to " + toEmail);
            }
            logger.error("Brevo API error (HTTP {}): {}", response.statusCode(), response.body());
            return new EmailResult(false, "Brevo API returned HTTP " + response.statusCode());
        } catch (Exception ex) {
            logger.error("Brevo email delivery failed for {}: {}", toEmail, ex.getMessage());
            return new EmailResult(false, "Brevo email delivery failed: " + ex.getMessage());
        }
    }

    private EmailResult sendViaSmtp(String toEmail, String subject, String html) {
        try {
            JavaMailSenderImpl mailSender = new JavaMailSenderImpl();
            mailSender.setHost(smtpHost.trim());
            mailSender.setPort(smtpPort);
            mailSender.setUsername(smtpUsername.trim());
            mailSender.setPassword(smtpPassword.trim());

            Properties props = mailSender.getJavaMailProperties();
            props.put("mail.transport.protocol", "smtp");
            props.put("mail.smtp.auth", "true");
            props.put("mail.smtp.starttls.enable", "true");
            props.put("mail.smtp.connectiontimeout", "8000");
            props.put("mail.smtp.timeout", "8000");
            props.put("mail.smtp.writetimeout", "8000");

            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            String fromAddress = (emailFrom != null && !emailFrom.isBlank())
                    ? emailFrom.trim()
                    : smtpUsername.trim();
            helper.setFrom(fromAddress);
            helper.setTo(toEmail);
            helper.setSubject(subject);
            helper.setText(html, true);

            mailSender.send(message);
            logger.info("Invitation email sent via SMTP to {}", toEmail);
            return new EmailResult(true, "Invitation email sent to " + toEmail);
        } catch (Exception ex) {
            logger.error("SMTP email delivery failed for {}: {}", toEmail, ex.getMessage());
            return new EmailResult(false, "SMTP email delivery failed: " + ex.getMessage());
        }
    }

    private EmailResult sendViaResend(String toEmail, String subject, String html) {
        try {
            String fromAddress = (emailFrom != null && !emailFrom.isBlank())
                    ? emailFrom.trim()
                    : "ProjectPulse <onboarding@resend.dev>";

            Map<String, Object> body = Map.of(
                    "from", fromAddress,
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
                logger.info("Invitation email sent via Resend to {}", toEmail);
                return new EmailResult(true, "Invitation email sent to " + toEmail);
            }
            logger.error("Resend API error (HTTP {}): {}", response.statusCode(), response.body());
            return new EmailResult(false, "Email provider returned HTTP " + response.statusCode());
        } catch (Exception ex) {
            logger.error("Resend email delivery failed for {}: {}", toEmail, ex.getMessage());
            return new EmailResult(false, "Email delivery failed: " + ex.getMessage());
        }
    }

    private String buildInvitationHtml(String inviterName, String inviterEmail, String organizationName, String role, String acceptUrl) {
        return """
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
    }

    private String escapeHtml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    public record EmailResult(boolean sent, String message) {}
}
