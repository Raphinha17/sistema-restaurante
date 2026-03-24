package com.tuapp.restaurante.models;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;

/**
 * Entidad JPA que mapea la tabla 'usuario' en PostgreSQL.
 *
 * @Entity    → Indica que esta clase es una entidad gestionada por JPA/Hibernate.
 * @Table     → Especifica el nombre exacto de la tabla en la base de datos.
 * @Data      → Lombok genera getters, setters, equals, hashCode y toString.
 * @NoArgsConstructor / @AllArgsConstructor → Lombok genera constructores.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "usuario")
public class Usuario {

    /**
     * @Id         → Marca el campo como clave primaria.
     * @GeneratedValue → El valor es generado automáticamente por la BD (SERIAL en PostgreSQL).
     */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * @Column → Define propiedades de la columna: nombre, unicidad, nulabilidad.
     * unique = true corresponde al UNIQUE del SQL.
     */
    @NotBlank(message = "El nombre de usuario es obligatorio")
    @Size(min = 3, max = 50, message = "El username debe tener entre 3 y 50 caracteres")
    @Column(name = "username", unique = true, nullable = false, length = 50)
    private String username;

    /**
     * La contraseña se almacenará encriptada con BCrypt (255 chars para el hash).
     */
    @NotBlank(message = "La contraseña es obligatoria")
    @Column(name = "password", nullable = false, length = 255)
    private String password;

    @NotBlank(message = "El nombre completo es obligatorio")
    @Size(max = 150, message = "El nombre no puede exceder 150 caracteres")
    @Column(name = "nombre_completo", nullable = false, length = 150)
    private String nombreCompleto;

    /**
     * Roles posibles: ROLE_ADMIN, ROLE_GERENTE, ROLE_EMPLEADO
     * Spring Security espera el prefijo ROLE_
     */
    @NotBlank(message = "El rol es obligatorio")
    @Column(name = "rol", nullable = false, length = 50)
    private String rol;
}
