package com.acme.nubi.platform.reporting.application.internal.services;

import com.acme.nubi.platform.reporting.application.internal.queryservices.ReportQueryService;
import com.acme.nubi.platform.reporting.domain.model.ReportData;
import com.acme.nubi.platform.shared.infrastructure.external.GotenbergClient;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.springframework.util.StreamUtils;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;

/**
 * Genera el PDF del reporte de progreso: Thymeleaf monta el HTML con los datos
 * ya agregados y Chart.js embebido, y Gotenberg lo imprime con Chromium.
 *
 * <p>Chart.js va dentro del documento (no se pide a un CDN) para que Gotenberg
 * no necesite salir a Internet y el resultado sea reproducible.
 */
@Service
public class ReportPdfService {

    private static final Logger log = LoggerFactory.getLogger(ReportPdfService.class);

    private static final String TEMPLATE = "report";

    private final ReportQueryService queryService;
    private final TemplateEngine templateEngine;
    private final GotenbergClient gotenberg;
    private final String currency;

    private String chartJs = "";

    public ReportPdfService(ReportQueryService queryService,
                            TemplateEngine templateEngine,
                            GotenbergClient gotenberg,
                            @Value("${nubi.report.currency:PEN}") String currency) {
        this.queryService = queryService;
        this.templateEngine = templateEngine;
        this.gotenberg = gotenberg;
        this.currency = currency;
    }

    @PostConstruct
    void loadChartJs() {
        try (InputStream stream = new ClassPathResource("static/vendor/chart.umd.js")
                .getInputStream()) {
            chartJs = StreamUtils.copyToString(stream, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            // Sin Chart.js no hay graficas: se avisa y la plantilla queda vacia.
            log.error("No se pudo leer chart.umd.js: {}", ex.getMessage());
            chartJs = "";
        }
    }

    /** Renderiza el reporte completo y lo devuelve como PDF. */
    public byte[] render(Long profileId, int windowDays) {
        ReportData report = queryService.build(profileId, windowDays);
        String html = renderHtml(report);
        return gotenberg.htmlToPdf(html, fileName(report));
    }

    /** Solo el HTML: util para depurar la plantilla sin levantar Gotenberg. */
    public String renderHtml(ReportData report) {
        Context context = new Context(Locale.forLanguageTag("es"));
        context.setVariable("report", report);
        context.setVariable("currency", currency);
        context.setVariable("chartJs", chartJs);
        context.setVariable("emotionColors", emotionColors());
        context.setVariable("activityColor", "#7c6cf0");
        context.setVariable("lineColor", "#2f9e8f");
        return templateEngine.process(TEMPLATE, context);
    }

    /** true si la plantilla y Chart.js están listos y Gotenberg está configurado. */
    public boolean isReady() {
        return gotenberg.isConfigured() && !chartJs.isEmpty();
    }

    /** Estado para el endpoint {@code /reports/status}. */
    public java.util.Map<String, Object> status() {
        java.util.Map<String, Object> status = new java.util.LinkedHashMap<>();
        status.put("ready", isReady());
        status.put("chartJsLoaded", !chartJs.isEmpty());
        status.put("gotenberg", gotenberg.isConfigured());
        return status;
    }

    private static String fileName(ReportData report) {
        String name = report.getChildName() == null ? "reporte" : report.getChildName();
        String safe = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-");
        return "reporte-nubi-" + safe + "-" + report.getToDay().replace("/", "") + ".pdf";
    }

    private static Map<String, String> emotionColors() {
        Map<String, String> colors = new LinkedHashMap<>();
        colors.put("Calma", "#2f9e8f");
        colors.put("Inquieto", "#f2c14e");
        colors.put("Alterado", "#f08a5d");
        colors.put("Crisis", "#e05252");
        return colors;
    }
}
