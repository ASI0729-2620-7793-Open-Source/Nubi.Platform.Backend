package com.acme.nubi.platform.shared.infrastructure.email;

import com.acme.nubi.platform.shared.application.ports.OutboundEmailService;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Adaptador de Brevo (ex Sendinblue) para el correo transaccional de NUBI.
 *
 * <p>Se usa la API REST con {@link RestClient} en lugar del SDK para no meter
 * dependencias pesadas en un backend con despliegue en plan gratuito.
 */
@Component
public class BrevoEmailAdapter implements OutboundEmailService {

    private static final Logger log = LoggerFactory.getLogger(BrevoEmailAdapter.class);

    private final RestClient restClient;
    private final String apiKey;
    private final String senderEmail;
    private final String senderName;

    public BrevoEmailAdapter(
            @Value("${nubi.brevo.base-url:https://api.brevo.com/v3}") String baseUrl,
            @Value("${nubi.brevo.api-key:}") String apiKey,
            @Value("${nubi.brevo.sender-email:no-reply@nubi.app}") String senderEmail,
            @Value("${nubi.brevo.sender-name:NUBI}") String senderName) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.senderEmail = senderEmail;
        this.senderName = senderName;
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .defaultHeader("api-key", this.apiKey)
                .build();
    }

    @Override
    public boolean isConfigured() {
        return !apiKey.isEmpty();
    }

    @Override
    public boolean send(String toEmail, String toName, String subject, String htmlContent) {
        return post(toEmail, toName, subject, htmlContent, null);
    }

    @Override
    public boolean sendWithAttachment(String toEmail,
                                      String toName,
                                      String subject,
                                      String htmlContent,
                                      byte[] attachment,
                                      String fileName,
                                      String mediaType) {
        Map<String, Object> payload = basePayload(toEmail, toName, subject, htmlContent);
        payload.put("attachment", List.of(Map.of(
                "name", fileName,
                "content", java.util.Base64.getEncoder().encodeToString(attachment),
                "type", mediaType)));
        return post(payload, toEmail);
    }

    private boolean post(String toEmail, String toName, String subject, String htmlContent,
                         Map<String, Object> attachment) {
        Map<String, Object> payload = basePayload(toEmail, toName, subject, htmlContent);
        if (attachment != null) {
            payload.put("attachment", attachment);
        }
        return post(payload, toEmail);
    }

    private Map<String, Object> basePayload(String toEmail, String toName, String subject,
                                            String htmlContent) {
        Map<String, Object> recipient = new HashMap<>();
        recipient.put("email", toEmail);
        // Brevo valida "name is missing in to": solo se envía si hay algo escrito.
        if (toName != null && !toName.isBlank()) {
            recipient.put("name", toName.trim());
        }

        Map<String, Object> payload = new HashMap<>();
        payload.put("sender", Map.of("name", senderName, "email", senderEmail));
        payload.put("to", List.of(recipient));
        payload.put("subject", subject);
        payload.put("htmlContent", htmlContent);
        return payload;
    }

    private boolean post(Map<String, Object> payload, String toEmail) {
        if (!isConfigured()) {
            log.warn("Brevo sin api-key: no se envió el correo a {}", toEmail);
            return false;
        }
        try {
            org.springframework.http.ResponseEntity<String> response = restClient.post()
                    .uri("/smtp/email")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .toEntity(String.class);
            // El body lleva el messageId: con él se puede consultar el estado real de
            // entrega en /v3/smtp/emails/{messageId} cuando el correo "no llega".
            log.info("Brevo aceptó el correo a {} (HTTP {}): {}", toEmail,
                    response.getStatusCode(), response.getBody());
            return true;
        } catch (org.springframework.web.client.RestClientResponseException ex) {
            log.error("Brevo rechazó el correo a {} (HTTP {}): {}",
                    toEmail, ex.getStatusCode(), ex.getResponseBodyAsString());
            return false;
        } catch (RuntimeException ex) {
            log.error("Brevo no responde para {}: {}", toEmail, ex.getMessage());
            return false;
        }
    }
}
