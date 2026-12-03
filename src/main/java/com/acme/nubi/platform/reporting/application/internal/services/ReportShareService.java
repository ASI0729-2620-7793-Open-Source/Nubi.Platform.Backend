package com.acme.nubi.platform.reporting.application.internal.services;

import com.acme.nubi.platform.profile.application.errors.BusinessError;
import com.acme.nubi.platform.reporting.application.internal.queryservices.ReportQueryService;
import com.acme.nubi.platform.reporting.domain.model.ReportData;
import com.acme.nubi.platform.shared.application.ports.OutboundEmailService;
import com.acme.nubi.platform.shared.application.result.Result;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Comparte el reporte de progreso por correo con el PDF adjunto (Brevo).
 */
@Service
@RequiredArgsConstructor
public class ReportShareService {

    private static final Logger log = LoggerFactory.getLogger(ReportShareService.class);

    private final ReportPdfService pdfService;
    private final ReportQueryService queryService;
    private final OutboundEmailService emailService;

    /** Resultado mínimo del envio, para no exponer el PDF en la respuesta. */
    public record ShareResult(String email, String childName, int windowDays, boolean sent) {
    }

    public Result<ShareResult, BusinessError> share(Long profileId,
                                                    String toEmail,
                                                    String toName,
                                                    int windowDays) {
        if (!emailService.isConfigured()) {
            return Result.failure(BusinessError.conflict(
                    "brevo.not.configured",
                    "El correo no está configurado en el servidor."));
        }

        ReportData report = queryService.build(profileId, windowDays);
        byte[] pdf;
        try {
            pdf = pdfService.render(profileId, windowDays);
        } catch (RuntimeException ex) {
            log.error("No se pudo generar el PDF para el perfil {}: {}",
                    profileId, ex.getMessage());
            return Result.failure(BusinessError.conflict(
                    "report.pdf.failed", "No se pudo generar el reporte en PDF."));
        }

        boolean sent = emailService.sendWithAttachment(
                toEmail,
                toName,
                "Reporte de progreso de " + report.getChildName() + " (NUBI)",
                body(report),
                pdf,
                "reporte-nubi.pdf",
                "application/pdf");

        if (!sent) {
            return Result.failure(BusinessError.conflict(
                    "report.email.failed", "No se pudo enviar el reporte por correo."));
        }
        log.info("Reporte de {} enviado a {}", report.getChildName(), toEmail);
        return Result.success(new ShareResult(
                toEmail, report.getChildName(), report.getWindowDays(), true));
    }

    private static String body(ReportData report) {
        String html = """
                <div style="font-family:Arial,Helvetica,sans-serif;color:#1f2937;
                            max-width:560px;margin:0 auto;padding:24px">
                  <h2 style="color:#2f9e8f;margin:0 0 4px">NUBI</h2>
                  <p style="font-size:18px;margin:0 0 16px">
                    Reporte de progreso de <strong>%s</strong>
                  </p>
                  <p style="font-size:14px;color:#6b7280;margin:0 0 16px">
                    Periodo: %s a %s (%d dias). En el archivo adjunto encontraras
                    el estado de animo, los detonantes sensoriales, la frecuencia de
                    actividades y la evolucion de los registros.
                  </p>
                  <p style="font-size:14px;color:#6b7280;margin:0">
                    Registros de animo: %d &middot; Sesiones SOS: %d &middot;
                    Sesiones de calma: %d &middot; Registros de episodios: %d
                  </p>
                  <p style="font-size:12px;color:#9ca3af;margin-top:24px">
                    Este correo lo envio NUBI porque compartes el cuidado de este perfil.
                  </p>
                </div>
                """;
        return String.format(html,
                report.getChildName(),
                report.getFromDay(),
                report.getToDay(),
                report.getWindowDays(),
                report.getMoodTotal(),
                report.getSosTotal(),
                report.getCalmTotal(),
                report.getRecordsTotal());
    }
}
