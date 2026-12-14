package com.cloudcost.aiusage;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class AiAnalyticsWebConfig implements WebMvcConfigurer {
    private final AiAnalyticsAccessInterceptor interceptor;

    public AiAnalyticsWebConfig(AiAnalyticsAccessInterceptor interceptor) {
        this.interceptor = interceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(interceptor).addPathPatterns("/api/v1/ai/analytics/**");
    }
}
