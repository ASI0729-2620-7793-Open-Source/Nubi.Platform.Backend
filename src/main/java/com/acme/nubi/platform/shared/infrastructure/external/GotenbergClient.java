package com.acme.nubi.platform.shared.infrastructure.external;

import java.nio.charset.StandardCharsets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

/**
 * Cliente mínimo de Gotenberg: convierte un HTML ya renderizado en PDF con el
 * motor de Chromium (mismas APIs que usa la página del navegador).
 *
 * <p>Todo el HTML llega resuelto desde el servidor (Thymeleaf) y con Chart.js
 * embebido, así que Gotenberg no necesita salir a Internet para pintar los
 * gráficos: solo recibe un documento autónomo.
 */
@Component
public class GotenbergClient {

    private static final Logger log = LoggerFactory.getLogger(GotenbergClient.class);

    private final RestClient restClient;
    private final String baseUrl;
    /** Espera a que Chromium termine de pintar los canvas antes de imprimir. */
    private final String waitDelay;

    public GotenbergClient(
            @Value("${nubi.gotenberg.url:}") String baseUrl,
            @Value("${nubi.report.wait-delay:2s}") String waitDelay) {
        this.baseUrl = baseUrl == null ? "" : baseUrl.trim();
        this.waitDelay = waitDelay;
        this.restClient = baseUrl == null || baseUrl.isBlank()
                ? null
                : RestClient.builder().baseUrl(baseUrl.trim()).build();
    }

    public boolean isConfigured() {
        return restClient != null;
    }

    /**
     * Convierte el HTML en PDF.
     *
     * <p>El HTML siempre se sube como {@code index.html} (Gotenberg decide el
     * motor por la extensión) y el nombre final del PDF se pasa en el campo
     * {@code filename}.
     *
     * @param outputFileName nombre del PDF que devuelve Gotenberg.
     * @throws IllegalStateException si Gotenberg no está configurado o responde con error.
     */
    public byte[] htmlToPdf(String html, String outputFileName) {
        if (!isConfigured()) {
            throw new IllegalStateException("Gotenberg no está configurado (nubi.gotenberg.url)");
        }
        MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("files", new ByteArrayResource(html.getBytes(StandardCharsets.UTF_8)) {
            @Override
            public String getFilename() {
                return "index.html";
            }
        });
        form.add("filename", outputFileName);
        form.add("waitDelay", waitDelay);
        form.add("printBackground", "true");
        form.add("preferCssPageSize", "true");

        try {
            byte[] pdf = restClient.post()
                    .uri("/forms/chromium/convert/html")
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(form)
                    .retrieve()
                    .body(byte[].class);
            if (pdf == null || pdf.length == 0) {
                throw new IllegalStateException("Gotenberg devolvió un PDF vacío");
            }
            log.info("Gotenberg generó {} bytes para {}", pdf.length, outputFileName);
            return pdf;
        } catch (org.springframework.web.client.RestClientResponseException ex) {
            String detail = ex.getResponseBodyAsString();
            log.error("Gotenberg rechazó el HTML (HTTP {}): {}", ex.getStatusCode(), detail);
            throw new IllegalStateException(
                    "Gotenberg devolvió " + ex.getStatusCode() + ": " + detail, ex);
        } catch (org.springframework.web.client.RestClientException ex) {
            // Servicio caudo o inalcanzable (I/O): se traduce a un error controlado.
            log.error("Gotenberg no responde en {}: {}", baseUrl, ex.getMessage());
            throw new IllegalStateException(
                    "No se pudo contactar con Gotenberg en " + baseUrl, ex);
        }
    }
}
