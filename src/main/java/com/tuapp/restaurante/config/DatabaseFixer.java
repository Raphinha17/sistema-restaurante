package com.tuapp.restaurante.config;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class DatabaseFixer {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @PostConstruct
    public void fixDatabase() {
        try {
            // Intentar añadir la columna 'estado' a 'venta_detalles' si no existe
            jdbcTemplate.execute("ALTER TABLE venta_detalles ADD COLUMN IF NOT EXISTS estado VARCHAR(50) DEFAULT 'PENDIENTE' NOT NULL;");
            System.out.println("SQL: Columna 'estado' verificada/añadida correctamente.");
        } catch (Exception e) {
            System.err.println("SQL Error: " + e.getMessage());
        }
    }
}
