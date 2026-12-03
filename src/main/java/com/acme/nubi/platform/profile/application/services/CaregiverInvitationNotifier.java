package com.acme.nubi.platform.profile.application.services;

import com.acme.nubi.platform.profile.application.dto.ProfileResponses.CaregiverResponse;
import com.acme.nubi.platform.profile.domain.model.aggregates.NeurodivergentProfile;
import com.acme.nubi.platform.shared.application.ports.OutboundEmailService;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Notifica por correo la invitación de un cuidador, con el enlace de registro
 * de la cuenta afiliada al perfil del niño.
 *
 * <p>El envío es <em>best effort</em>: si Brevo falla, la invitación ya quedó
 * guardada y solo se registra el aviso, para no revertir el caso de uso.
 */
@Service
@RequiredArgsConstructor
public class CaregiverInvitationNotifier {

    private static final Logger log = LoggerFactory.getLogger(CaregiverInvitationNotifier.class);

    private final OutboundEmailService emailService;

    @Value("${nubi.frontend.base-url:http://localhost:4200}")
    private String frontendBaseUrl;

    public void notify(NeurodivergentProfile profile,
                       CaregiverResponse caregiver,
                       String roleLabel,
                       String plainToken) {
        if (!emailService.isConfigured()) {
            log.warn("Brevo sin api-key: no se envió la invitación a {}",
                    caregiver.invitedEmail());
            return;
        }

        String registrationUrl = registrationUrl(profile, plainToken);
        boolean sent = emailService.send(
                caregiver.invitedEmail(),
                caregiver.invitedEmail(),
                "Te invitaron a cuidar a " + profile.displayName() + " en NUBI",
                body(profile, caregiver, roleLabel, registrationUrl));

        if (!sent) {
            log.warn("La invitación a {} quedó guardada pero el correo no salió",
                    caregiver.invitedEmail());
        }
    }

    /** Enlace directo al registro, con el token de invitación de un solo uso. */
    String registrationUrl(NeurodivergentProfile profile, String plainToken) {
        String base = frontendBaseUrl.endsWith("/")
                ? frontendBaseUrl.substring(0, frontendBaseUrl.length() - 1)
                : frontendBaseUrl;
        return base + "/afiliado/registro"
                + "?token=" + encode(plainToken);
    }

    private static String encode(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    private static String body(NeurodivergentProfile profile,
                               CaregiverResponse caregiver,
                               String roleLabel,
                               String registrationUrl) {
        return String.format("""
                <div style="font-family:Arial,Helvetica,sans-serif;color:#1f2937;
                            max-width:560px;margin:0 auto;padding:24px">
                  <h2 style="color:#2f9e8f;margin:0 0 4px">NUBI</h2>
                  <p style="font-size:18px;margin:0 0 16px">
                    <strong>%s</strong> te invitó a acompañar a
                    <strong>%s</strong> como <strong>%s</strong>.
                  </p>
                  <p style="font-size:14px;color:#6b7280;margin:0 0 20px">
                    Crea tu cuenta (o entra con este correo) para aceptar la
                    invitación y ver la información del perfil:
                  </p>
                  <p style="text-align:center;margin:0 0 20px">
                    <a href="%s"
                       style="background:#2f9e8f;color:#ffffff;text-decoration:none;
                              padding:12px 22px;border-radius:8px;font-weight:700;
                              display:inline-block">
                      Crear mi cuenta
                    </a>
                  </p>
                  <p style="font-size:12px;color:#9ca3af;word-break:break-all">
                    Si el botón no funciona, copia este enlace: %s
                  </p>
                  <p style="font-size:12px;color:#9ca3af;margin-top:24px">
                    Este correo se envió porque %s te registró como cuidador.
                    Si no esperabas este mensaje, puedes ignorarlo.
                  </p>
                </div>
                """,
                safe(caregiver.invitedEmail()),
                profile.displayName(),
                roleLabel,
                registrationUrl,
                registrationUrl,
                safe(caregiver.invitedEmail()));
    }

    private static String safe(String text) {
        return text == null ? "" : text;
    }
}
