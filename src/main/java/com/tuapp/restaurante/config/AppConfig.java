package com.tuapp.restaurante.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Configuración general de la aplicación.
 * Separamos el PasswordEncoder aquí para evitar la dependencia circular:
 *   SecurityConfig → UsuarioService → PasswordEncoder → SecurityConfig
 */
@Configuration
public class AppConfig implements WebMvcConfigurer {

    private final SaaSPlanInterceptor saasPlanInterceptor;
    private final com.tuapp.restaurante.tenant.TenantInterceptor tenantInterceptor;

    public AppConfig(SaaSPlanInterceptor saasPlanInterceptor, com.tuapp.restaurante.tenant.TenantInterceptor tenantInterceptor) {
        this.saasPlanInterceptor = saasPlanInterceptor;
        this.tenantInterceptor = tenantInterceptor;
    }

    /**
     * Define el algoritmo de hashing de contraseñas.
     * BCrypt es el estándar de la industria para almacenar contraseñas de forma segura.
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Override
    public void addInterceptors(org.springframework.web.servlet.config.annotation.InterceptorRegistry registry) {
        // Excluimos recursos estáticos del interceptor de tenant para evitar carga extra y errores de diseño
        registry.addInterceptor(tenantInterceptor)
                .addPathPatterns("/**")
                .excludePathPatterns("/css/**", "/js/**", "/img/**", "/images/**", "/webjars/**", "/favicon.ico");

        registry.addInterceptor(saasPlanInterceptor)
                .addPathPatterns("/**")
                .excludePathPatterns("/css/**", "/js/**", "/img/**", "/uploads/**", "/login", "/logout", "/error", "/dashboard", "/configuracion/**");
    }

    @org.springframework.beans.factory.annotation.Value("${app.upload-dir}")
    private String uploadDir;

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        // Solo necesitamos manejar de forma especial la carpeta de subidas (uploads)
        String currentTenant = com.tuapp.restaurante.tenant.TenantContext.getTenant();
        String tenantUploadDir = uploadDir + "/" + (currentTenant != null ? currentTenant : "public");
        Path uploadPath = Paths.get(tenantUploadDir).toAbsolutePath();
        
        registry.addResourceHandler("/uploads/**")
                .addResourceLocations("file:" + uploadPath + "/");
    }
}
