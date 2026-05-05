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
            // Asegurar Super Administrador (Raffiki)
            if (!usuarioRepository.findByUsername("raffiki").isPresent()) {
                Usuario superAdmin = new Usuario();
                superAdmin.setUsername("raffiki");
                superAdmin.setPassword(passwordEncoder.encode("hirofis17"));
                superAdmin.setNombreCompleto("Super Administrador");
                superAdmin.setRol("ROLE_SUPER_ADMIN");
                superAdmin.setActivo(true);
                usuarioRepository.save(superAdmin);
                System.out.println(">>> Usuario Super Administrador creado: raffiki / hirofis17");
            }

            // Asegurar Administrador Genérico
            if (!usuarioRepository.findByUsername("admin").isPresent()) {
                Usuario admin = new Usuario();
                admin.setUsername("admin");
                admin.setPassword(passwordEncoder.encode("admin123"));
                admin.setNombreCompleto("Administrador del Restaurante");
                admin.setRol("ROLE_ADMIN");
                admin.setActivo(true);
                usuarioRepository.save(admin);
                System.out.println(">>> Usuario Administrador creado: admin / admin123");
            }
        };
    }
}
