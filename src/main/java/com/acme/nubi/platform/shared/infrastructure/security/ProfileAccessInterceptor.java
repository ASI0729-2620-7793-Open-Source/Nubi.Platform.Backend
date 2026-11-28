package com.acme.nubi.platform.shared.infrastructure.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

/**
 * Revisa el perfil de la ruta, del parámetro {@code profileId} o del recurso pedido por id. Los
 * endpoints de {@code ProfileController} ya validan el acceso en su servicio.
 */
@Component
public class ProfileAccessInterceptor implements HandlerInterceptor {

    private static final Map<String, String> RESOURCES = Map.of(
            "sosSessionId", "SosSessionPersistenceEntity",
            "calmSessionId", "CalmSessionPersistenceEntity",
            "episodeRecordId", "EpisodeRecord",
            "episodeReportId", "EpisodeReport",
            "helpRequestId", "HelpRequest");

    private final ProfileAccessGuard guard;

    public ProfileAccessInterceptor(ProfileAccessGuard guard) {
        this.guard = guard;
    }

    @Override
    @SuppressWarnings("unchecked")
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod method)
                || method.getBeanType().getSimpleName().equals("ProfileController")) {
            return true;
        }
        Map<String, String> variables = (Map<String, String>) request
                .getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        if (variables != null) {
            variables.forEach((name, value) -> check(request, name, value));
        }
        check(request, "profileId", request.getParameter("profileId"));
        return true;
    }

    private void check(HttpServletRequest request, String name, String value) {
        Long id = parse(value);
        if (id == null) {
            return;
        }
        if (name.equals("profileId")) {
            guard.requireAccess(id);
        } else if (name.equals("recommendationId")) {
            boolean supportNetwork = request.getRequestURI().contains("/support-network/");
            guard.requireAccessToResource(
                    supportNetwork ? "Recommendation" : "RecommendationPersistenceEntity", id);
        } else if (RESOURCES.containsKey(name)) {
            guard.requireAccessToResource(RESOURCES.get(name), id);
        }
    }

    /** Un id mal escrito lo rechaza después el controlador con 400. */
    private static Long parse(String value) {
        try {
            return value == null ? null : Long.valueOf(value);
        } catch (NumberFormatException exception) {
            return null;
        }
    }
}
