package com.acme.nubi.platform.reporting.application.internal.services;

import static org.assertj.core.api.Assertions.assertThat;

import com.acme.nubi.platform.reporting.domain.model.ReportData;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.util.StreamUtils;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

/**
 * Verifica que la plantilla del reporte se pinta y lleva los cuatro gráficos
 * de Chart.js, sin necesidad de levantar Gotenberg.
 */
class ReportTemplateTest {

    @Test
    void rendersFourChartsWithData() {
        String html = render("window.__CHART_OK__ = true;");

        assertThat(html)
                .contains("window.__CHART_OK__ = true;")
                .contains("Mateo")
                .contains("chart-emotions", "chart-sensory", "chart-activities", "chart-evolution")
                .contains("new Chart(document.getElementById('chart-emotions')")
                .contains("new Chart(document.getElementById('chart-sensory')")
                .contains("new Chart(document.getElementById('chart-activities')")
                .contains("new Chart(document.getElementById('chart-evolution')")
                // Los datos llegan ya serializados por Thymeleaf (th:inline="javascript").
                .doesNotContain("/*[[")
                .contains("Calma")
                .contains("Auditivo");
    }

    @Test
    void shipsChartJsInTheClasspath() throws Exception {
        try (InputStream stream = getClass().getResourceAsStream("/static/vendor/chart.umd.js")) {
            assertThat(stream).isNotNull();
            String source = StreamUtils.copyToString(stream, StandardCharsets.UTF_8);
            assertThat(source).contains("Chart").hasSizeGreaterThan(100_000);
        }
    }

    private static String render(String chartJs) {
        ClassPathTemplateEngine engine = new ClassPathTemplateEngine();
        Context context = new Context();
        context.setVariable("report", sample());
        context.setVariable("currency", "PEN");
        context.setVariable("chartJs", chartJs);
        context.setVariable("emotionColors", Map.of("Calma", "#2f9e8f"));
        context.setVariable("activityColor", "#7c6cf0");
        context.setVariable("lineColor", "#2f9e8f");
        return engine.process("report", context);
    }

    /** TemplateEngine con resolver de classpath apuntando a {@code templates/}. */
    private static final class ClassPathTemplateEngine extends SpringTemplateEngine {
        private ClassPathTemplateEngine() {
            ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
            resolver.setTemplateMode(TemplateMode.HTML);
            resolver.setPrefix("templates/");
            resolver.setSuffix(".html");
            setTemplateResolver(resolver);
        }
    }

    private static ReportData sample() {
        Map<String, Long> emotions = new LinkedHashMap<>();
        emotions.put("Calma", 5L);
        emotions.put("Inquieto", 3L);
        emotions.put("Alterado", 1L);
        emotions.put("Crisis", 0L);

        Map<String, Long> sensory = new LinkedHashMap<>();
        sensory.put("Auditivo", 4L);
        sensory.put("Visual", 2L);

        Map<String, Long> activities = new LinkedHashMap<>();
        activities.put("Sed", 7L);

        Map<String, Long> evolution = new LinkedHashMap<>();
        evolution.put("01/12", 2L);
        evolution.put("02/12", 1L);

        return new ReportData(1L, "Mateo", 30, "03/11", "02/12",
                "02/12/2026 12:00", emotions, sensory, activities, evolution,
                9L, 6L, 4L, 3L);
    }
}
