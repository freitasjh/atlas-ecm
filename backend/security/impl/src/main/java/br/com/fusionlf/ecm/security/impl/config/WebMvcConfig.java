package br.com.fusionlf.ecm.security.impl.config;

import br.com.fusionlf.ecm.security.impl.interceptor.PermissionInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    private final PermissionInterceptor hasPermissionInterceptor;

    public WebMvcConfig(PermissionInterceptor hasPermissionInterceptor) {
        this.hasPermissionInterceptor = hasPermissionInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(hasPermissionInterceptor);
    }
}
