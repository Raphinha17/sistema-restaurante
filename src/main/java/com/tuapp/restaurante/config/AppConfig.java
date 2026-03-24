package com.tuapp.restaurante.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Configuración general de la aplicación.
 * Separamos el PasswordEncoder aquí para evitar la dependencia circular:
 *   SecurityConfig → UsuarioService → PasswordEncoder → SecurityConfig
 */
@Configuration
public class AppConfig {

    /**
     * Define el algoritmo de hashing de contraseñas.
     * BCrypt es el estándar de la industria para almacenar contraseñas de forma segura.
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
