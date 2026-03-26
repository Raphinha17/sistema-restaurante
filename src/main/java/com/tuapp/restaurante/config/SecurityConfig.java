package com.tuapp.restaurante.config;

import com.tuapp.restaurante.services.UsuarioService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Configuración central de Spring Security.
 *
 * @Configuration → Fuente de definiciones de @Bean.
 * @EnableWebSecurity → Activa la seguridad web de Spring.
 * @RequiredArgsConstructor → Inyección por constructor (Lombok).
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {


    public SecurityConfig(UsuarioService usuarioService, PasswordEncoder passwordEncoder) {
        this.usuarioService = usuarioService;
        this.passwordEncoder = passwordEncoder;
    }

    private final UsuarioService usuarioService;
    private final PasswordEncoder passwordEncoder;

    /**
     * DaoAuthenticationProvider conecta Spring Security con nuestro
     * UsuarioService (UserDetailsService) y el PasswordEncoder.
     * Es el mecanismo que valida username + password en el login.
     */
    @Bean
    public DaoAuthenticationProvider authenticationProvider() {
        DaoAuthenticationProvider proveedor = new DaoAuthenticationProvider();
        proveedor.setUserDetailsService(usuarioService); // ¿cómo cargar usuario de BD?
        proveedor.setPasswordEncoder(passwordEncoder); // inyectado desde AppConfig
        return proveedor;
    }

    /**
     * SecurityFilterChain define las REGLAS de seguridad HTTP:
     * - Qué rutas son públicas
     * - Qué rutas requieren autenticación
     * - Cómo es el formulario de login
     * - Cómo funciona el logout
     */
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {

        http
                // Configuración de autorización de rutas
                .authorizeHttpRequests(auth -> auth
                        // Rutas PÚBLICAS
                        .requestMatchers("/login", "/css/**", "/js/**", "/images/**", "/webjars/**").permitAll()

                        // Usuarios y Configuración: Solo ADMIN
                        .requestMatchers("/usuarios/**", "/configuracion/**").hasRole("ADMIN")

                        // Operaciones Generales (Inventario, Recetas, Categorías, Proveedores): ADMIN o GERENTE
                        .requestMatchers("/insumos/**", "/proveedores/**", "/categorias/**",
                                "/productos/**", "/recetas/**", "/movimientos/**", "/dashboard/**", "/clientes/**", "/gastos/**")
                        .hasAnyRole("ADMIN", "GERENTE")

                        // Punto de Venta y Mesas:
                        .requestMatchers("/pos/**", "/mesas/**", "/caja/**").hasAnyRole("ADMIN", "GERENTE", "EMPLEADO", "MESERO")

                        // KDS Cocina:
                        .requestMatchers("/kds/**").hasAnyRole("ADMIN", "COCINERO")

                        // CUALQUIER otra ruta requiere autenticación
                        .anyRequest().authenticated())
                // Manejo de acceso denegado (ej: Empleado entrando a Insumos)
                .exceptionHandling(ex -> ex.accessDeniedPage("/pos?error=acceso-denegado"))

                // Configuración del formulario de login personalizado
                .formLogin(form -> form
                        .loginPage("/login") // URL de nuestra vista de login
                        .loginProcessingUrl("/login") // URL donde se envía el formulario (POST)
                        .defaultSuccessUrl("/dashboard", true) // Redirige tras login exitoso
                        .failureUrl("/login?error=true") // Redirige si falla el login
                        .permitAll())

                // Configuración del logout
                .logout(logout -> logout
                        .logoutUrl("/logout")
                        .logoutSuccessUrl("/login?logout=true")
                        .invalidateHttpSession(true) // Invalida la sesión HTTP
                        .deleteCookies("JSESSIONID") // Elimina la cookie de sesión
                        .permitAll())

                // Proveedor de autenticación personalizado
                .authenticationProvider(authenticationProvider());

        return http.build();
    }
}
