package edu.gtu.sptm.config;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Lets the already implemented React frontend call the API from its dev server (NFR-16). */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final SptmProperties properties;

    private final HandlerInterceptor changeHints;

    public WebConfig(SptmProperties properties, @Qualifier("changeHintInterceptor") HandlerInterceptor changeHints) {
        this.properties = properties;
        this.changeHints = changeHints;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(changeHints).addPathPatterns("/api/v1/**").excludePathPatterns("/api/v1/auth/**");
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOrigins(properties.cors().allowedOrigins().toArray(String[]::new))
                .allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                .allowCredentials(true)
                .maxAge(3600);
    }
}
