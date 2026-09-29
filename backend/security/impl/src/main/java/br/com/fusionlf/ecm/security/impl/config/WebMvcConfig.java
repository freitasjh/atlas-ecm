package br.com.fusionlf.ecm.security.impl.config;

import br.com.fusionlf.ecm.security.impl.interceptor.MustChangePasswordInterceptor;
import br.com.fusionlf.ecm.security.impl.interceptor.PermissionInterceptor;
import br.com.fusionlf.ecm.security.impl.interceptor.TenantContextInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    private final PermissionInterceptor hasPermissionInterceptor;
    private final MustChangePasswordInterceptor mustChangePasswordInterceptor;
    private final TenantContextInterceptor tenantContextInterceptor;

    public WebMvcConfig(PermissionInterceptor hasPermissionInterceptor,
                        MustChangePasswordInterceptor mustChangePasswordInterceptor,
                        TenantContextInterceptor tenantContextInterceptor) {
        this.hasPermissionInterceptor = hasPermissionInterceptor;
        this.mustChangePasswordInterceptor = mustChangePasswordInterceptor;
        this.tenantContextInterceptor = tenantContextInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(hasPermissionInterceptor);
        registry.addInterceptor(tenantContextInterceptor);
        registry.addInterceptor(mustChangePasswordInterceptor);
    }
}
