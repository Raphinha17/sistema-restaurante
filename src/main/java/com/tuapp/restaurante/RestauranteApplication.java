package com.tuapp.restaurante;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Clase principal de arranque de la aplicación Spring Boot.
 * 
 * @SpringBootApplication activa el auto-escaneo de componentes,
 *                        la auto-configuración y el soporte
 *                        para @Configuration.
 */
@SpringBootApplication
public class RestauranteApplication {

    public static void main(String[] args) {
        SpringApplication.run(RestauranteApplication.class, args);
    }

}
