package com.acme.nubi.platform.reporting.interfaces.rest;

import com.acme.nubi.platform.reporting.application.internal.services.ReportPdfService;
import com.acme.nubi.platform.reporting.application.internal.services.ReportShareService;
import com.acme.nubi.platform.reporting.domain.model.ReportData;
import com.acme.nubi.platform.reporting.application.internal.queryservices.ReportQueryService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Reportes de progreso del perfil (gráficos Chart.js -> PDF con Gotenberg).
 *
 * <p>El acceso al {@code profileId} de la ruta lo valida el
 * {@code ProfileAccessInterceptor} común a todos los controladores.
 */
@RestController
@RequestMapping("/api/v1/profiles/{profileId}/reports")
@RequiredArgsConstructor
public class ReportController {

    private final ReportQueryService queryService;
    private final ReportPdfService pdfService;
    private final ReportShareService shareService;

    /** Vista previa de los datos agregados, en JSON. */
    @GetMapping
    public ResponseEntity<ReportData> preview(
            @PathVariable Long profileId,
            @RequestParam(defaultValue = "30") int days) {
        return ResponseEntity.ok(queryService.build(profileId, days));
    }

    /** Descarga del reporte en PDF con los cuatro gráficos. */
    @GetMapping("/pdf")
    public ResponseEntity<?> download(@PathVariable Long profileId,
                                      @RequestParam(defaultValue = "30") int days) {
        byte[] pdf;
        try {
            pdf = pdfService.render(profileId, days);
        } catch (IllegalStateException ex) {
            // Gotenberg apagado o devolviendo error: se explica en vez de un 500 opaco.
            org.springframework.http.ProblemDetail detail = org.springframework.http.ProblemDetail
                    .forStatus(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE);
            detail.setTitle("Servicio de PDF no disponible");
            detail.setDetail(ex.getMessage());
            detail.setProperty("code", "report.pdf.unavailable");
            return ResponseEntity.status(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE)
                    .body(detail);
        }
        String filename = "reporte-nubi-" + profileId + ".pdf";
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(filename).build()
                                .toString())
                .contentLength(pdf.length)
                .body(pdf);
    }

    /** Envía el PDF por correo a la dirección indicada. */
    @PostMapping("/share")
    public ResponseEntity<?> share(@PathVariable Long profileId,
                                   @Valid @RequestBody ShareReportRequest request) {
        return com.acme.nubi.platform.profile.infrastructure.web.ResultHttpResponse.ok(
                shareService.share(profileId, request.email(), request.name(), request.days()));
    }

    /** true si Gotenberg y Chart.js están listos para generar el PDF. */
    @GetMapping("/status")
    public ResponseEntity<java.util.Map<String, Object>> status() {
        return ResponseEntity.ok(pdfService.status());
    }

    /** Petición de envío del reporte por correo. */
    public record ShareReportRequest(
            @NotBlank @Email String email,
            @Size(max = 120) String name,
            @NotNull @Positive Integer days) {
    }
}
