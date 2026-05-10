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
            // Obtener contraseñas de variables de entorno o usar las por defecto (NO RECOMENDADO EN PRODUCCIÓN)
            String superAdminPass = System.getenv("SUPERADMIN_PASSWORD") != null ? System.getenv("SUPERADMIN_PASSWORD") : "hirofis17";
            String adminPass = System.getenv("ADMIN_PASSWORD") != null ? System.getenv("ADMIN_PASSWORD") : "admin123";

            // Asegurar Super Administrador (Raffiki)
            if (!usuarioRepository.findByUsername("raffiki").isPresent()) {
                Usuario superAdmin = new Usuario();
                superAdmin.setUsername("raffiki");
                superAdmin.setPassword(passwordEncoder.encode(superAdminPass));
                superAdmin.setNombreCompleto("Super Administrador");
                superAdmin.setRol("ROLE_SUPER_ADMIN");
                superAdmin.setActivo(true);
                usuarioRepository.save(superAdmin);
                System.out.println(">>> Usuario Super Administrador creado: raffiki");
            }

            // Asegurar Administrador Genérico
            if (!usuarioRepository.findByUsername("admin").isPresent()) {
                Usuario admin = new Usuario();
                admin.setUsername("admin");
                admin.setPassword(passwordEncoder.encode(adminPass));
                admin.setNombreCompleto("Administrador del Restaurante");
                admin.setRol("ROLE_ADMIN");
                admin.setActivo(true);
                usuarioRepository.save(admin);
                System.out.println(">>> Usuario Administrador creado: admin");
            }
        };
    }
}
