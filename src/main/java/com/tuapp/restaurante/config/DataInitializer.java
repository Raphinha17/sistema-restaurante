package com.tuapp.restaurante.config;

import com.tuapp.restaurante.models.Usuario;
import com.tuapp.restaurante.repositories.UsuarioRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration
public class DataInitializer {

    @Bean
    public CommandLineRunner initData(UsuarioRepository usuarioRepository, PasswordEncoder passwordEncoder) {
        return args -> {
            if (usuarioRepository.count() == 0) {
                Usuario admin = new Usuario();
                admin.setUsername("admin");
                admin.setPassword(passwordEncoder.encode("hirofis17"));
                admin.setNombreCompleto("Administrador del Sistema");
                admin.setRol("ROLE_ADMIN");
                admin.setActivo(true);
                
                usuarioRepository.save(admin);
                System.out.println(">>> Usuario administrador creado por defecto: admin / hirofis17");
            } else {
                System.out.println(">>> La base de datos ya contiene usuarios. No se creó el administrador por defecto.");
            }
        };
    }
}
