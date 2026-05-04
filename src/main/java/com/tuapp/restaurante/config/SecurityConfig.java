package com.tuapp.restaurante.config;

import com.tuapp.restaurante.services.UsuarioService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private final UsuarioService usuarioService;
    private final PasswordEncoder passwordEncoder;

    public SecurityConfig(UsuarioService usuarioService, PasswordEncoder passwordEncoder) {
        this.usuarioService = usuarioService;
        this.passwordEncoder = passwordEncoder;
    }

    @Bean
    public DaoAuthenticationProvider authenticationProvider() {
        DaoAuthenticationProvider proveedor = new DaoAuthenticationProvider();
        proveedor.setUserDetailsService(usuarioService);
        proveedor.setPasswordEncoder(passwordEncoder);
        return proveedor;
    }

    /** Redirige al usuario según su rol después del login exitoso. */
    @Bean
    public AuthenticationSuccessHandler loginSuccessHandler() {
        return (HttpServletRequest request, HttpServletResponse response, Authentication authentication) -> {
            boolean isAdmin   = authentication.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
            boolean isGerente = authentication.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_GERENTE"));
            boolean isMesero  = authentication.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_MESERO"));
            boolean isCocinero= authentication.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_COCINERO"));

            if (isAdmin || isGerente) {
                response.sendRedirect("/dashboard");
            } else if (isMesero) {
                response.sendRedirect("/pos");
            } else if (isCocinero) {
                response.sendRedirect("/kds");
            } else {
                response.sendRedirect("/pos");
            }
        };
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/login", "/css/**", "/js/**", "/img/**", "/images/**", "/uploads/**", "/webjars/**", "/menu**", "/menu/**").permitAll()
                .requestMatchers("/usuarios/**", "/configuracion/**").hasRole("ADMIN")
                .requestMatchers("/insumos/**", "/proveedores/**", "/categorias/**",
                        "/productos/**", "/recetas/**", "/movimientos/**", "/dashboard",
                        "/clientes/**", "/gastos/**", "/reportes/**")
                    .hasAnyRole("ADMIN", "GERENTE")
                .requestMatchers("/pos/**", "/pos", "/mesas/**", "/caja/**").hasAnyRole("ADMIN", "GERENTE", "EMPLEADO", "MESERO")
                .requestMatchers("/kds/**", "/kds").hasAnyRole("ADMIN", "COCINERO")
                .anyRequest().authenticated()
            )
            .exceptionHandling(ex -> ex.accessDeniedPage("/login?denied=true"))
            .formLogin(form -> form
                .loginPage("/login")
                .loginProcessingUrl("/login")
                .successHandler(loginSuccessHandler())
                .failureUrl("/login?error=true")
                .permitAll()
            )
            .logout(logout -> logout
                .logoutUrl("/logout")
                .logoutSuccessUrl("/login?logout=true")
                .invalidateHttpSession(true)
                .deleteCookies("JSESSIONID")
                .permitAll()
            )
            .authenticationProvider(authenticationProvider());

        return http.build();
    }
}
