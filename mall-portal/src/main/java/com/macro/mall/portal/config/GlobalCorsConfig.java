package com.macro.mall.portal.config;

import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

@Configuration
public class GlobalCorsConfig {

    private final List<String> allowedOrigins;

    public GlobalCorsConfig(@Value("${mall.cors.allowed-origins}") List<String> allowedOrigins) {
        if (allowedOrigins == null || allowedOrigins.isEmpty()
                || allowedOrigins.stream().anyMatch(origin -> origin == null
                || origin.isBlank() || "*".equals(origin.trim()))) {
            throw new IllegalArgumentException(
                    "mall.cors.allowed-origins must contain explicit origins");
        }
        this.allowedOrigins = allowedOrigins.stream().map(String::trim).toList();
    }

    @Bean
    public CorsFilter corsFilter() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(allowedOrigins);
        config.setAllowCredentials(true);
        config.setAllowedHeaders(List.of(
                "Authorization", "Content-Type", "Accept", "Last-Event-ID",
                "X-Requested-With", "source-client"));
        config.setAllowedMethods(List.of(
                "GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setExposedHeaders(List.of("Retry-After"));
        config.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return new CorsFilter(source);
    }
}
