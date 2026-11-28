package com.acme.nubi.platform.shared.infrastructure.security;

import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdviceAdapter;

/** Revisa el {@code profileId} que llega dentro del cuerpo al crear un recurso. */
@ControllerAdvice
public class ProfileAccessBodyAdvice extends RequestBodyAdviceAdapter {

    private final ProfileAccessGuard guard;

    public ProfileAccessBodyAdvice(ProfileAccessGuard guard) {
        this.guard = guard;
    }

    @Override
    public boolean supports(MethodParameter parameter, Type targetType,
                            Class<? extends HttpMessageConverter<?>> converterType) {
        return true;
    }

    @Override
    public Object afterBodyRead(Object body, HttpInputMessage message, MethodParameter parameter,
                                Type targetType, Class<? extends HttpMessageConverter<?>> converterType) {
        if (body.getClass().isRecord()) {
            for (RecordComponent component : body.getClass().getRecordComponents()) {
                if (component.getName().equals("profileId")) {
                    guard.requireAccess(read(component, body));
                }
            }
        }
        return body;
    }

    private static Long read(RecordComponent component, Object body) {
        try {
            return (Long) component.getAccessor().invoke(body);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Cannot read profileId", exception);
        }
    }
}
