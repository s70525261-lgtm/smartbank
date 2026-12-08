package com.fayaz.smartbank.enterprise;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.orm.jpa.support.OpenEntityManagerInViewFilter;

/** Open lazy-read sessions after authentication, but not before public enrollment/cancel scope selection. */
@Configuration
public class TenantPersistenceConfig {
    @Bean
    FilterRegistrationBean<OpenEntityManagerInViewFilter> tenantReadSession(){
        OpenEntityManagerInViewFilter filter=new OpenEntityManagerInViewFilter(){
            @Override protected boolean shouldNotFilter(HttpServletRequest request){
                String uri=request.getRequestURI();
                return uri.startsWith("/api/auth/")||uri.startsWith("/api/public/")||!uri.startsWith("/api/");
            }
        };
        var registration=new FilterRegistrationBean<>(filter);
        registration.setOrder(0);
        return registration;
    }
}
