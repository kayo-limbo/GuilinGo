package com.guilingo.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {
    private final int planRequestsPerMinute;

    public WebConfig(@Value("${GUILINGO_PLAN_REQUESTS_PER_MINUTE:0}") int planRequestsPerMinute) {
        this.planRequestsPerMinute = planRequestsPerMinute;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        if (planRequestsPerMinute > 0) {
            registry.addInterceptor(new PlanRateLimit(planRequestsPerMinute))
                    .addPathPatterns("/api/v1/trips/plan", "/api/v1/trips/replan");
        }
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOriginPatterns("http://localhost:*", "http://127.0.0.1:*")
                .allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
                .allowedHeaders("*");
    }
}
