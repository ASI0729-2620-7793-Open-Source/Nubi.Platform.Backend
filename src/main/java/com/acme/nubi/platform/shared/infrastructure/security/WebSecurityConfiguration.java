package com.acme.nubi.platform.shared.infrastructure.security;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebSecurityConfiguration implements WebMvcConfigurer {

    private final ProfileAccessInterceptor profileAccess;

    public WebSecurityConfiguration(ProfileAccessInterceptor profileAccess) {
        this.profileAccess = profileAccess;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(profileAccess).addPathPatterns("/api/v1/**");
    }
}
